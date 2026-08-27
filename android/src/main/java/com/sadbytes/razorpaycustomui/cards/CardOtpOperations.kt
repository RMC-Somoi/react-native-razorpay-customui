package com.sadbytes.razorpaycustomui.cards

import com.razorpay.BaseRazorpay
import com.sadbytes.razorpaycustomui.dispatch.OperationHandler
import com.sadbytes.razorpaycustomui.dispatch.OperationPayload
import com.sadbytes.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationException
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import com.sadbytes.razorpaycustomui.lifecycle.SettlementTarget
import com.sadbytes.razorpaycustomui.lifecycle.TimeoutCancellation
import com.sadbytes.razorpaycustomui.payments.filterPublicPaymentData
import com.sadbytes.razorpaycustomui.sdk.CardOtpBooleanResult
import com.sadbytes.razorpaycustomui.sdk.CardOtpSubmitResult
import com.sadbytes.razorpaycustomui.sdk.PaymentCallbackData
import com.sadbytes.razorpaycustomui.sdk.PaymentResult
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import org.json.JSONObject

class CardOtpOperations(
  private val SDKOwner: RazorpaySdkOwner,
  private val interactiveOperations: InteractiveOperationCoordinator,
  timeoutScheduler: NativeOperationTimeoutScheduler,
  timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
  private val machine = CardOtpStateMachine(
    SDKOwner,
    interactiveOperations,
    timeoutScheduler,
    timeoutMillis,
  )

  fun handlers(): Map<String, OperationHandler> = mapOf(
    OPERATION_CHECK_ELIGIBILITY to OperationHandler(machine::checkEligibility),
    OPERATION_DATA to OperationHandler(machine::data),
    OPERATION_SUBMIT to OperationHandler(machine::submit),
    OPERATION_RESEND to OperationHandler(machine::resend),
    OPERATION_REDIRECT to OperationHandler(machine::redirect),
    OPERATION_CANCEL to OperationHandler(machine::cancel),
  )

  companion object {
    const val OPERATION_CHECK_ELIGIBILITY = "cards.otp.checkEligibility.v1"
    const val OPERATION_DATA = "cards.otp.getData.v1"
    const val OPERATION_SUBMIT = "cards.otp.submit.v1"
    const val OPERATION_RESEND = "cards.otp.resend.v1"
    const val OPERATION_REDIRECT = "cards.otp.redirect.v1"
    const val OPERATION_CANCEL = "cards.otp.cancel.v1"
    const val DEFAULT_TIMEOUT_MILLIS = 60_000L
  }
}

private class CardOtpStateMachine(
  private val SDKOwner: RazorpaySdkOwner,
  private val interactiveOperations: InteractiveOperationCoordinator,
  private val timeoutScheduler: NativeOperationTimeoutScheduler,
  private val timeoutMillis: Long,
) {
  private val lock = Any()
  private var state: State = State.Idle
  private var pendingOperation: PendingOperation? = null

  fun checkEligibility(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val options = OperationPayload.requireObject(payload, "options")
    val session = synchronized(lock) {
      when (state) {
        State.Idle -> null
        else -> throw invalidState()
      }
    } ?: startSession(settlement)

    if (!session.claimed) return

    val SDK = try {
      SDKOwner.acquire(keyId)
    } catch (error: NativeOperationException) {
      clearPendingOperation(session.id, settlement)
      session.finish()
      throw error
    } catch (_: Exception) {
      clearPendingOperation(session.id, settlement)
      session.finish()
      throw sdkException()
    }

    val checking = synchronized(lock) {
      State.CheckingEligibility(session.id, session.flowSettlement, SDK, keyId).also {
        state = it
        startPendingDeadlineLocked(session.id, settlement)
      }
    }

    try {
      SDK.getCardsFlow(JSONObject(options.toString()), object : CardOtpBooleanResult {
        override fun onResult(success: Boolean) {
          val shouldFinish = synchronized(lock) {
            if (state !== checking) return@synchronized null
            clearPendingOperationLocked(session.id, settlement)
            state = if (success) {
              State.Eligible(session.id, session.flowSettlement, SDK, keyId)
            } else {
              State.Idle
            }
            !success
          }

          if (shouldFinish == null) return
          settlement.resolve(JSONObject().put("isNativeOtpEnabled", success).toString())
          if (shouldFinish) session.finish()
        }
      })
    } catch (_: Exception) {
      val ownsState = synchronized(lock) {
        if (state !== checking) return@synchronized false
        state = State.Idle
        clearPendingOperationLocked(session.id, settlement)
        true
      }
      if (ownsState) session.finish()
      throw sdkException()
    }
  }

  fun data(payload: JSONObject, settlement: Settlement) {
    val keyId = requireFollowUpKey(payload)
    val generating = synchronized(lock) {
      val active = state as? State.Eligible ?: throw invalidState()
      active.requireOwner(keyId)
      State.GeneratingOtp(active.sessionId, active.flowSettlement, active.SDK, active.ownerKeyId).also {
        state = it
        startPendingDeadlineLocked(active.sessionId, settlement)
      }
    }

    try {
      generating.SDK.getCardOtpData(object : CardOtpBooleanResult {
        override fun onResult(success: Boolean) {
          val ownsState = synchronized(lock) {
            if (state !== generating) return@synchronized false
            clearPendingOperationLocked(generating.sessionId, settlement)
            state = if (success) {
              State.OtpGenerated(
                generating.sessionId,
                generating.flowSettlement,
                generating.SDK,
                generating.ownerKeyId,
              )
            } else {
              State.Eligible(
                generating.sessionId,
                generating.flowSettlement,
                generating.SDK,
                generating.ownerKeyId,
              )
            }
            true
          }
          if (!ownsState) return
          if (success) {
            settlement.resolve(JSONObject().put("otpGenerateResponse", true).toString())
          } else {
            settlement.reject(otpFailure("Razorpay could not generate a native card OTP."))
          }
        }
      })
    } catch (_: Exception) {
      synchronized(lock) {
        if (state !== generating) return@synchronized
        state = State.Eligible(
          generating.sessionId,
          generating.flowSettlement,
          generating.SDK,
          generating.ownerKeyId,
        )
        clearPendingOperationLocked(generating.sessionId, settlement)
      }
      throw sdkException()
    }
  }

  fun resend(payload: JSONObject, settlement: Settlement) {
    val keyId = requireFollowUpKey(payload)
    val resending = synchronized(lock) {
      val active = state as? State.OtpGenerated ?: throw invalidState()
      active.requireOwner(keyId)
      State.ResendingOtp(active.sessionId, active.flowSettlement, active.SDK, active.ownerKeyId).also {
        state = it
        startPendingDeadlineLocked(active.sessionId, settlement)
      }
    }

    try {
      resending.SDK.resendOtp(object : CardOtpBooleanResult {
        override fun onResult(success: Boolean) {
          val ownsState = synchronized(lock) {
            if (state !== resending) return@synchronized false
            clearPendingOperationLocked(resending.sessionId, settlement)
            state = State.OtpGenerated(
              resending.sessionId,
              resending.flowSettlement,
              resending.SDK,
              resending.ownerKeyId,
            )
            true
          }
          if (!ownsState) return
          if (success) {
            settlement.resolve(JSONObject().put("otpResendResponse", true).toString())
          } else {
            settlement.reject(otpFailure("Razorpay could not resend the native card OTP."))
          }
        }
      })
    } catch (_: Exception) {
      synchronized(lock) {
        if (state !== resending) return@synchronized
        state = State.OtpGenerated(
          resending.sessionId,
          resending.flowSettlement,
          resending.SDK,
          resending.ownerKeyId,
        )
        clearPendingOperationLocked(resending.sessionId, settlement)
      }
      throw sdkException()
    }
  }

  fun submit(payload: JSONObject, settlement: Settlement) {
    OperationPayload.requireOnlyFields(payload, "keyId", "otp")
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val otp = OperationPayload.requireNonBlankString(payload, "otp")
    val submitting = synchronized(lock) {
      val active = state as? State.OtpGenerated ?: throw invalidState()
      active.requireOwner(keyId)
      State.SubmittingOtp(active.sessionId, active.flowSettlement, active.SDK, active.ownerKeyId).also {
        state = it
        startPendingDeadlineLocked(active.sessionId, settlement)
      }
    }

    try {
      submitting.SDK.submitOtp(otp, object : CardOtpSubmitResult {
        override fun onOtpRejected() {
          val ownsState = synchronized(lock) {
            if (state !== submitting) return@synchronized false
            clearPendingOperationLocked(submitting.sessionId, settlement)
            state = State.OtpGenerated(
              submitting.sessionId,
              submitting.flowSettlement,
              submitting.SDK,
              submitting.ownerKeyId,
            )
            true
          }
          if (ownsState) {
            settlement.reject(otpFailure("Razorpay rejected the native card OTP."))
          }
        }

        override fun onPaymentSuccess(data: PaymentCallbackData) {
          val ownsState = finishSubmitting(submitting, settlement)
          if (!ownsState) return
          try {
            if (data.paymentId.isNullOrBlank()) {
              settlement.reject(invalidPaymentResponse())
            } else {
              settlement.resolve(JSONObject().put("onOtpSubmitError", false).toString())
            }
          } finally {
            submitting.flowSettlement.resolve("{}")
          }
        }

        override fun onPaymentFailure(code: Int, description: String?, data: JSONObject) {
          val ownsState = finishSubmitting(submitting, settlement)
          if (!ownsState) return
          try {
            val error = try {
              paymentFailure(code, description, data)
            } catch (_: Exception) {
              paymentFailureWithoutDetails(code, description)
            }
            settlement.reject(error)
          } finally {
            submitting.flowSettlement.resolve("{}")
          }
        }
      })
    } catch (_: Exception) {
      synchronized(lock) {
        if (state !== submitting) return@synchronized
        state = State.OtpGenerated(
          submitting.sessionId,
          submitting.flowSettlement,
          submitting.SDK,
          submitting.ownerKeyId,
        )
        clearPendingOperationLocked(submitting.sessionId, settlement)
      }
      throw sdkException()
    }
  }

  fun redirect(payload: JSONObject, settlement: Settlement) {
    val keyId = requireFollowUpKey(payload)
    val redirecting = synchronized(lock) {
      val active = state as? ActiveState ?: throw invalidState()
      if (active is State.Redirecting) throw invalidState()
      active.requireOwner(keyId)
      rejectPendingOperationLocked(active.sessionId, terminalOperationError())
      State.Redirecting(active).also {
        state = it
        startPendingDeadlineLocked(active.sessionId, settlement)
      }
    }
    try {
      redirecting.SDK.redirectToBankPage(object : PaymentResult {
        override fun onSuccess(data: PaymentCallbackData) {
          val ownsState = finishRedirecting(redirecting, settlement)
          if (!ownsState) return
          try {
            if (data.paymentId.isNullOrBlank()) {
              settlement.reject(invalidPaymentResponse())
            } else {
              settlement.resolve(JSONObject().put("success", true).toString())
            }
          } finally {
            redirecting.flowSettlement.resolve("{}")
          }
        }

        override fun onFailure(code: Int, description: String?, data: JSONObject) {
          val ownsState = finishRedirecting(redirecting, settlement)
          if (!ownsState) return
          try {
            val error = try {
              paymentFailure(code, description, data)
            } catch (_: Exception) {
              paymentFailureWithoutDetails(code, description)
            }
            settlement.reject(error)
          } finally {
            redirecting.flowSettlement.resolve("{}")
          }
        }
      })
    } catch (_: Exception) {
      val ownsState = synchronized(lock) {
        if (state !== redirecting) return@synchronized false
        state = State.Idle
        clearPendingOperationLocked(redirecting.sessionId, settlement)
        true
      }
      if (ownsState) redirecting.flowSettlement.resolve("{}")
      throw sdkException()
    }
  }

  fun cancel(payload: JSONObject, settlement: Settlement) {
    val keyId = requireFollowUpKey(payload)
    val active = synchronized(lock) {
      val current = state as? ActiveState ?: throw invalidState()
      current.requireOwner(keyId)
      state = State.Idle
      rejectPendingOperationLocked(current.sessionId, cancelledError())
      current
    }
    settlement.resolve(JSONObject().put("success", true).toString())
    active.flowSettlement.resolve("{}")
  }

  private fun startSession(currentSettlement: Settlement): StartedSession {
    val sessionId = Any()
    synchronized(lock) { pendingOperation = PendingOperation(sessionId, currentSettlement) }
    val flowSettlement = Settlement.once(object : SettlementTarget {
      override fun resolve(value: String) = Unit

      override fun reject(error: NativeError) {
        val pending = synchronized(lock) {
          val current = state
          if (current is ActiveState && current.sessionId === sessionId) {
            state = State.Idle
          }
          pendingOperation
            ?.takeIf { it.sessionId === sessionId }
            ?.also {
              pendingOperation = null
              it.cancelTimeout()
            }
        }
        pending?.settlement?.reject(error)
      }
    })
    return StartedSession(
      id = sessionId,
      flowSettlement = flowSettlement,
      claimed = interactiveOperations.claim(flowSettlement),
    )
  }

  private fun clearPendingOperation(sessionId: Any, settlement: Settlement) {
    synchronized(lock) { clearPendingOperationLocked(sessionId, settlement) }
  }

  private fun clearPendingOperationLocked(sessionId: Any, settlement: Settlement) {
    val pending = pendingOperation
    if (pending?.sessionId === sessionId && pending.settlement === settlement) {
      pendingOperation = null
      pending.cancelTimeout()
    }
  }

  private fun rejectPendingOperationLocked(sessionId: Any, error: NativeError) {
    pendingOperation
      ?.takeIf { it.sessionId === sessionId }
      ?.also {
        pendingOperation = null
        it.cancelTimeout()
      }
      ?.settlement
      ?.reject(error)
  }

  private fun startPendingDeadlineLocked(sessionId: Any, settlement: Settlement) {
    val pending = PendingOperation(sessionId, settlement)
    pendingOperation = pending
    val cancellation = timeoutScheduler.schedule(timeoutMillis) {
      onPendingTimeout(pending)
    }
    pending.timeoutCancellation = cancellation
    if (pendingOperation !== pending) cancellation.cancel()
  }

  private fun onPendingTimeout(pending: PendingOperation) {
    val active = synchronized(lock) {
      if (pendingOperation !== pending) return@synchronized null
      val current = state as? ActiveState
      if (current?.sessionId !== pending.sessionId) return@synchronized null
      pendingOperation = null
      pending.cancelTimeout()
      state = State.Idle
      current
    } ?: return

    try {
      pending.settlement.reject(timeoutError())
    } finally {
      active.flowSettlement.resolve("{}")
    }
  }

  private fun finishSubmitting(submitting: State.SubmittingOtp, settlement: Settlement): Boolean =
    synchronized(lock) {
      if (state !== submitting) return@synchronized false
      state = State.Idle
      clearPendingOperationLocked(submitting.sessionId, settlement)
      true
    }

  private fun finishRedirecting(redirecting: State.Redirecting, settlement: Settlement): Boolean =
    synchronized(lock) {
      if (state !== redirecting) return@synchronized false
      state = State.Idle
      clearPendingOperationLocked(redirecting.sessionId, settlement)
      true
    }

  private fun requireFollowUpKey(payload: JSONObject): String {
    OperationPayload.requireOnlyFields(payload, "keyId")
    return OperationPayload.requireNonBlankString(payload, "keyId")
  }

  private fun ActiveState.requireOwner(keyId: String) {
    if (ownerKeyId != keyId) throw invalidState()
  }

  private fun invalidState() = NativeOperationException(
    NativeError(
      code = "E_INVALID_STATE",
      message = "The native card OTP flow is not in the required state.",
    ),
  )

  private fun otpFailure(message: String) = NativeError(
    code = "E_OTP_FAILED",
    message = message,
  )

  private fun cancelledError() = NativeError(
    code = "E_CANCELLED",
    message = "The native card OTP flow was cancelled.",
  )

  private fun terminalOperationError() = NativeError(
    code = "E_CANCELLED",
    message = "The pending native card OTP operation was superseded by redirect.",
  )

  private fun sdkException() = NativeOperationException(
    NativeError(
      code = "E_SDK",
      message = "The Android native card OTP operation failed.",
    ),
  )

  private fun invalidPaymentResponse() = NativeError(
    code = "E_SDK",
    message = "Razorpay returned an invalid payment response.",
  )

  private fun paymentFailure(code: Int, description: String?, data: JSONObject): NativeError {
    val failure = paymentFailureWithoutDetails(code, description)
    return failure.copy(
      details = JSONObject()
        .put("sdkCode", code)
        .put("data", filterPublicPaymentData(data)),
    )
  }

  private fun paymentFailureWithoutDetails(code: Int, description: String?): NativeError {
    val cancelled = code == BaseRazorpay.PAYMENT_CANCELED ||
      description?.contains(CANCELLED_BY_USER, ignoreCase = true) == true ||
      description?.contains(CANCELED_BY_USER, ignoreCase = true) == true
    return NativeError(
      code = if (cancelled) "E_CANCELLED" else "E_PAYMENT_FAILED",
      message = if (cancelled) {
        "The payment was cancelled."
      } else {
        "Razorpay could not complete the payment."
      },
    )
  }

  private fun timeoutError() = NativeError(
    code = "E_SDK",
    message = "The Razorpay SDK operation timed out.",
  )

  private data class StartedSession(
    val id: Any,
    val flowSettlement: Settlement,
    val claimed: Boolean,
  ) {
    fun finish() {
      flowSettlement.resolve("{}")
    }
  }

  private class PendingOperation(
    val sessionId: Any,
    val settlement: Settlement,
  ) {
    var timeoutCancellation: TimeoutCancellation? = null

    fun cancelTimeout() {
      timeoutCancellation?.cancel()
      timeoutCancellation = null
    }
  }

  companion object {
    private const val CANCELLED_BY_USER = "cancelled by user"
    private const val CANCELED_BY_USER = "canceled by user"
  }
}

private sealed interface State {
  data object Idle : State
  data class CheckingEligibility(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
    override val ownerKeyId: String,
  ) : State, ActiveState

  data class Eligible(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
    override val ownerKeyId: String,
  ) : State, ActiveState

  data class GeneratingOtp(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
    override val ownerKeyId: String,
  ) : State, ActiveState

  data class OtpGenerated(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
    override val ownerKeyId: String,
  ) : State, ActiveState

  data class ResendingOtp(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
    override val ownerKeyId: String,
  ) : State, ActiveState

  data class SubmittingOtp(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
    override val ownerKeyId: String,
  ) : State, ActiveState

  data class Redirecting(
    val previousState: ActiveState,
  ) : State, ActiveState {
    override val sessionId: Any = previousState.sessionId
    override val flowSettlement: Settlement = previousState.flowSettlement
    override val SDK: RazorpaySdk = previousState.SDK
    override val ownerKeyId: String = previousState.ownerKeyId
  }
}

private sealed interface ActiveState : State {
  val sessionId: Any
  val flowSettlement: Settlement
  val SDK: RazorpaySdk
  val ownerKeyId: String
}

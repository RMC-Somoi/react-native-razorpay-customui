package com.sadbytes.razorpaycustomui.cards

import com.sadbytes.razorpaycustomui.dispatch.OperationHandler
import com.sadbytes.razorpaycustomui.dispatch.OperationPayload
import com.sadbytes.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationException
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import com.sadbytes.razorpaycustomui.lifecycle.SettlementTarget
import com.sadbytes.razorpaycustomui.sdk.CardOtpBooleanResult
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import org.json.JSONObject

class CardOtpOperations(
  private val SDKOwner: RazorpaySdkOwner,
  private val interactiveOperations: InteractiveOperationCoordinator,
) {
  private val machine = CardOtpStateMachine(
    SDKOwner,
    interactiveOperations,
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
  }
}

private class CardOtpStateMachine(
  private val SDKOwner: RazorpaySdkOwner,
  private val interactiveOperations: InteractiveOperationCoordinator,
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
      State.CheckingEligibility(session.id, session.flowSettlement, SDK).also {
        state = it
        pendingOperation = PendingOperation(session.id, settlement)
      }
    }

    try {
      SDK.getCardsFlow(JSONObject(options.toString()), object : CardOtpBooleanResult {
        override fun onResult(success: Boolean) {
          val shouldFinish = synchronized(lock) {
            if (state !== checking) return@synchronized null
            clearPendingOperationLocked(session.id, settlement)
            state = if (success) {
              State.Eligible(session.id, session.flowSettlement, SDK)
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
    requireFollowUpPayload(payload)
    val generating = synchronized(lock) {
      val active = state as? State.Eligible ?: throw invalidState()
      State.GeneratingOtp(active.sessionId, active.flowSettlement, active.SDK).also {
        state = it
        pendingOperation = PendingOperation(active.sessionId, settlement)
      }
    }

    try {
      generating.SDK.getCardOtpData(object : CardOtpBooleanResult {
        override fun onResult(success: Boolean) {
          val ownsState = synchronized(lock) {
            if (state !== generating) return@synchronized false
            clearPendingOperationLocked(generating.sessionId, settlement)
            state = if (success) {
              State.OtpGenerated(generating.sessionId, generating.flowSettlement, generating.SDK)
            } else {
              State.Eligible(generating.sessionId, generating.flowSettlement, generating.SDK)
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
        state = State.Eligible(generating.sessionId, generating.flowSettlement, generating.SDK)
        clearPendingOperationLocked(generating.sessionId, settlement)
      }
      throw sdkException()
    }
  }

  fun resend(payload: JSONObject, settlement: Settlement) {
    requireFollowUpPayload(payload)
    val resending = synchronized(lock) {
      val active = state as? State.OtpGenerated ?: throw invalidState()
      State.ResendingOtp(active.sessionId, active.flowSettlement, active.SDK).also {
        state = it
        pendingOperation = PendingOperation(active.sessionId, settlement)
      }
    }

    try {
      resending.SDK.resendOtp(object : CardOtpBooleanResult {
        override fun onResult(success: Boolean) {
          val ownsState = synchronized(lock) {
            if (state !== resending) return@synchronized false
            clearPendingOperationLocked(resending.sessionId, settlement)
            state = State.OtpGenerated(resending.sessionId, resending.flowSettlement, resending.SDK)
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
        state = State.OtpGenerated(resending.sessionId, resending.flowSettlement, resending.SDK)
        clearPendingOperationLocked(resending.sessionId, settlement)
      }
      throw sdkException()
    }
  }

  fun submit(payload: JSONObject, settlement: Settlement) {
    val otp = OperationPayload.requireNonBlankString(payload, "otp")
    val submitting = synchronized(lock) {
      val active = state as? State.OtpGenerated ?: throw invalidState()
      State.SubmittingOtp(active.sessionId, active.flowSettlement, active.SDK).also {
        state = it
        pendingOperation = PendingOperation(active.sessionId, settlement)
      }
    }

    try {
      submitting.SDK.submitOtp(otp, object : CardOtpBooleanResult {
        override fun onResult(success: Boolean) {
          val shouldFinish = synchronized(lock) {
            if (state !== submitting) return@synchronized null
            clearPendingOperationLocked(submitting.sessionId, settlement)
            state = if (success) {
              State.Idle
            } else {
              State.OtpGenerated(submitting.sessionId, submitting.flowSettlement, submitting.SDK)
            }
            success
          }
          if (shouldFinish == null) return
          if (success) {
            settlement.resolve(JSONObject().put("onOtpSubmitError", false).toString())
          } else {
            settlement.reject(otpFailure("Razorpay rejected the native card OTP."))
          }
          if (shouldFinish) submitting.flowSettlement.resolve("{}")
        }
      })
    } catch (_: Exception) {
      synchronized(lock) {
        if (state !== submitting) return@synchronized
        state = State.OtpGenerated(submitting.sessionId, submitting.flowSettlement, submitting.SDK)
        clearPendingOperationLocked(submitting.sessionId, settlement)
      }
      throw sdkException()
    }
  }

  fun redirect(payload: JSONObject, settlement: Settlement) {
    requireFollowUpPayload(payload)
    val redirecting = synchronized(lock) {
      val active = state as? ActiveState ?: throw invalidState()
      rejectPendingOperationLocked(active.sessionId, terminalOperationError())
      State.Redirecting(active).also {
        state = it
        pendingOperation = PendingOperation(active.sessionId, settlement)
      }
    }
    try {
      redirecting.SDK.redirectToBankPage()
      val completed = synchronized(lock) {
        if (state !== redirecting) return@synchronized false
        state = State.Idle
        clearPendingOperationLocked(redirecting.sessionId, settlement)
        true
      }
      if (!completed) return
      settlement.resolve(JSONObject().put("success", true).toString())
      redirecting.flowSettlement.resolve("{}")
    } catch (_: Exception) {
      synchronized(lock) {
        if (state !== redirecting) return@synchronized
        state = redirecting.previousState
        clearPendingOperationLocked(redirecting.sessionId, settlement)
      }
      throw sdkException()
    }
  }

  fun cancel(payload: JSONObject, settlement: Settlement) {
    requireFollowUpPayload(payload)
    val active = synchronized(lock) {
      val current = state as? ActiveState ?: throw invalidState()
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
            ?.also { pendingOperation = null }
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
    }
  }

  private fun rejectPendingOperationLocked(sessionId: Any, error: NativeError) {
    pendingOperation
      ?.takeIf { it.sessionId === sessionId }
      ?.also { pendingOperation = null }
      ?.settlement
      ?.reject(error)
  }

  private fun requireFollowUpPayload(payload: JSONObject) {
    if (payload.length() == 0) return
    OperationPayload.requireOnlyFields(payload, "keyId")
    OperationPayload.requireNonBlankString(payload, "keyId")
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

  private data class StartedSession(
    val id: Any,
    val flowSettlement: Settlement,
    val claimed: Boolean,
  ) {
    fun finish() {
      flowSettlement.resolve("{}")
    }
  }

  private data class PendingOperation(
    val sessionId: Any,
    val settlement: Settlement,
  )
}

private sealed interface State {
  data object Idle : State
  data class CheckingEligibility(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
  ) : State, ActiveState

  data class Eligible(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
  ) : State, ActiveState

  data class GeneratingOtp(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
  ) : State, ActiveState

  data class OtpGenerated(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
  ) : State, ActiveState

  data class ResendingOtp(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
  ) : State, ActiveState

  data class SubmittingOtp(
    override val sessionId: Any,
    override val flowSettlement: Settlement,
    override val SDK: RazorpaySdk,
  ) : State, ActiveState

  data class Redirecting(
    val previousState: ActiveState,
  ) : State, ActiveState {
    override val sessionId: Any = previousState.sessionId
    override val flowSettlement: Settlement = previousState.flowSettlement
    override val SDK: RazorpaySdk = previousState.SDK
  }
}

private sealed interface ActiveState : State {
  val sessionId: Any
  val flowSettlement: Settlement
  val SDK: RazorpaySdk
}

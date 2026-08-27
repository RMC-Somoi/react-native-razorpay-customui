package com.sadbytes.razorpaycustomui.upiturbo

import android.app.Activity
import android.content.Intent
import com.sadbytes.razorpaycustomui.dispatch.OperationHandler
import com.sadbytes.razorpaycustomui.dispatch.OperationPayload
import com.sadbytes.razorpaycustomui.host.NativeAdapterError
import com.sadbytes.razorpaycustomui.host.NativeJsonResultCallback
import com.sadbytes.razorpaycustomui.host.NativePaymentResultCallback
import com.sadbytes.razorpaycustomui.host.UpiTurboHostAdapter
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationException
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import com.sadbytes.razorpaycustomui.lifecycle.TimedOperation
import com.sadbytes.razorpaycustomui.payments.adapterPaymentFailure
import com.sadbytes.razorpaycustomui.payments.paymentSuccessEnvelope
import com.sadbytes.razorpaycustomui.sdk.PaymentCallbackData
import org.json.JSONObject

class UpiTurboOperations(
  private val adapter: UpiTurboHostAdapter?,
  private val timeoutScheduler: NativeOperationTimeoutScheduler,
  private val interactiveOperations: InteractiveOperationCoordinator,
  private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
  private val lock = Any()
  private val adapterLifecycleLock = Any()
  private var session: Session = Session.Uninitialized
  private var pending: TimedOperation? = null
  private var hostAvailable = false
  private var activityAttached = false
  private var hostGeneration = 0L
  private var invalidated = false
  private var adapterDestroyed = false

  fun handlers(): Map<String, OperationHandler> = mapOf(
    OPERATION_INITIALIZE to OperationHandler(::initialize),
    OPERATION_UPDATE_SESSION to OperationHandler(::updateSession),
    OPERATION_ACCOUNTS to OperationHandler(::accounts),
    OPERATION_BALANCE to OperationHandler(::balance),
    OPERATION_PIN to OperationHandler(::pin),
    OPERATION_TPV to OperationHandler(::tpv),
    OPERATION_MANDATES to OperationHandler(::mandates),
    OPERATION_PAYMENT_SUBMIT to OperationHandler(::submitPayment),
    OPERATION_CLEAR to OperationHandler(::clear),
    OPERATION_DESTROY to OperationHandler(::destroy),
  )

  fun onHostResumed(activity: Activity) {
    val generation = synchronized(lock) {
      if (invalidated) return
      hostGeneration += 1
      hostGeneration
    }

    synchronized(adapterLifecycleLock) {
      val shouldAttach = synchronized(lock) {
        !invalidated && hostGeneration == generation
      }
      if (!shouldAttach) return

      val attached = try {
        adapter?.attachActivity(activity)
        true
      } catch (_: Exception) {
        false
      }
      val kept = synchronized(lock) {
        if (invalidated || hostGeneration != generation) {
          false
        } else {
          hostAvailable = attached
          activityAttached = attached && adapter != null
          true
        }
      }
      if (adapter != null && (!attached || !kept)) adapter.detachActivitySafely()
    }
  }

  fun onHostDestroyed() {
    var shouldDetach = false
    val active = synchronized(lock) {
      if (!invalidated) {
        hostGeneration += 1
        hostAvailable = false
        session = Session.Uninitialized
        shouldDetach = activityAttached
        activityAttached = false
      }
      pending.also { pending = null }
    }
    active?.reject(unavailable())
    if (shouldDetach) {
      synchronized(adapterLifecycleLock) {
        adapter?.detachActivitySafely()
      }
    }
  }

  fun invalidate() {
    var shouldDetach = false
    var shouldDestroy = false
    val active = synchronized(lock) {
      if (!invalidated) {
        invalidated = true
        hostGeneration += 1
        hostAvailable = false
        session = Session.Uninitialized
        shouldDetach = activityAttached
        activityAttached = false
        shouldDestroy = true
      }
      pending.also { pending = null }
    }
    active?.reject(unavailable())
    synchronized(adapterLifecycleLock) {
      if (shouldDetach) adapter?.detachActivitySafely()
      if (shouldDestroy) destroyAdapterOnce()
    }
  }

  fun onActivityResult(
    activity: Activity,
    requestCode: Int,
    resultCode: Int,
    data: Intent?,
  ) {
    val generation = synchronized(lock) {
      if (!hostAvailable || invalidated) return
      hostGeneration
    }
    synchronized(adapterLifecycleLock) {
      val shouldForward = synchronized(lock) {
        hostAvailable && !invalidated && hostGeneration == generation
      }
      if (shouldForward) {
        try {
          adapter?.onActivityResult(activity, requestCode, resultCode, data)
        } catch (_: Exception) {
          // Result forwarding cannot fail another native Activity listener.
        }
      }
    }
  }

  private fun initialize(payload: JSONObject, settlement: Settlement) {
    val current = adapter ?: throw unavailableException()
    if (!isAvailable()) throw unavailableException()
    rejectUnsupportedEnvelopeFields(payload, allowOptions = false)
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val token = OperationPayload.requireNonBlankString(payload, "sessionToken")
    val options = fieldsExcept(payload, "keyId", "sessionToken")
    val operation = begin(settlement, keyId, initialize = true)

    try {
      current.initialize(token, JSONObject(options.toString()), successOnlyCallback(operation) {
        session = Session.Initialized(keyId)
      })
    } catch (_: Exception) {
      operation.reject(sdkFailure("initialize UPI Turbo"))
    }
  }

  private fun updateSession(payload: JSONObject, settlement: Settlement) {
    val current = adapter ?: throw unavailableException()
    if (!isAvailable()) throw unavailableException()
    rejectUnsupportedEnvelopeFields(payload, allowOptions = false)
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val token = OperationPayload.requireNonBlankString(payload, "sessionToken")
    OperationPayload.requireOnlyFields(payload, "keyId", "sessionToken")
    val operation = begin(settlement, keyId)

    try {
      current.updateSession(token, successOnlyCallback(operation))
    } catch (_: Exception) {
      operation.reject(sdkFailure("update the UPI Turbo session"))
    }
  }

  private fun accounts(payload: JSONObject, settlement: Settlement) {
    dataOperation(
      payload,
      settlement,
      "accounts",
      mapOf(
        "getLinked" to emptySet(),
        "getLinkedBank" to emptySet(),
        "link" to setOf("account"),
        "linkWithUi" to emptySet(),
        "manage" to emptySet(),
        "prefetch" to emptySet(),
        "prefetchWithUi" to emptySet(),
        "delink" to setOf("account"),
      ),
    ) { action, options, callback -> accounts(action, options, callback) }
  }

  private fun balance(payload: JSONObject, settlement: Settlement) {
    val current = adapter ?: throw unavailableException()
    if (!isAvailable()) throw unavailableException()
    rejectUnsupportedEnvelopeFields(payload, allowOptions = false)
    if (payload.has("action")) throw invalidArgument()
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    OperationPayload.requireObject(payload, "account")
    validateKnownObjectFields(payload)
    val options = fieldsExcept(payload, "keyId")
    val operation = begin(settlement, keyId)

    try {
      current.balance("get", JSONObject(options.toString()), dataCallback(operation))
    } catch (_: Exception) {
      operation.reject(sdkFailure("run UPI Turbo balance"))
    }
  }

  private fun pin(payload: JSONObject, settlement: Settlement) {
    dataOperation(
      payload,
      settlement,
      "PIN",
      mapOf(
        "setWithUi" to setOf("account"),
        "reset" to setOf("account"),
        "change" to setOf("account"),
      ),
    ) { action, options, callback ->
      pin(action, options, callback)
    }
  }

  private fun tpv(payload: JSONObject, settlement: Settlement) {
    dataOperation(
      payload,
      settlement,
      "TPV",
      mapOf(
        "configure" to setOf("bankAccount"),
        "link" to setOf("bankAccount"),
        "linkWithUi" to setOf("bankAccount"),
      ),
    ) { action, options, callback ->
      tpv(action, options, callback)
    }
  }

  private fun mandates(payload: JSONObject, settlement: Settlement) {
    dataOperation(
      payload,
      settlement,
      "mandates",
      mapOf(
        "create" to setOf("requestBody"),
        "get" to emptySet(),
        "list" to emptySet(),
        "update" to emptySet(),
        "manage" to emptySet(),
      ),
    ) { action, options, callback -> mandates(action, options, callback) }
  }

  private fun dataOperation(
    payload: JSONObject,
    settlement: Settlement,
    capability: String,
    requiredFieldsByAction: Map<String, Set<String>>,
    call: UpiTurboHostAdapter.(String, JSONObject, NativeJsonResultCallback) -> Unit,
  ) {
    val current = adapter ?: throw unavailableException()
    if (!isAvailable()) throw unavailableException()
    rejectUnsupportedEnvelopeFields(payload, allowOptions = false)
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val action = requireAction(payload, requiredFieldsByAction)
    validateKnownObjectFields(payload)
    val options = fieldsExcept(payload, "keyId", "action")
    val operation = begin(settlement, keyId)

    try {
      current.call(action, JSONObject(options.toString()), dataCallback(operation))
    } catch (_: Exception) {
      operation.reject(sdkFailure("run UPI Turbo $capability"))
    }
  }

  private fun submitPayment(payload: JSONObject, settlement: Settlement) {
    val current = adapter ?: throw unavailableException()
    if (!isAvailable()) throw unavailableException()
    rejectUnsupportedEnvelopeFields(payload, allowOptions = true)
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val options = OperationPayload.requireObject(payload, "options")
    val operation = beginInteractive(settlement, keyId) ?: return

    try {
      current.submitPayment(JSONObject(options.toString()), object : NativePaymentResultCallback {
        override fun onSuccess(data: PaymentCallbackData) {
          val envelope = paymentSuccessEnvelope(data)
          if (envelope == null) {
            operation.reject(sdkFailure("complete the UPI Turbo payment"))
            return
          }
          operation.resolve(envelope.toString())
        }

        override fun onFailure(error: NativeAdapterError) {
          operation.reject(adapterPaymentFailure(error))
        }
      })
    } catch (_: Exception) {
      operation.reject(sdkFailure("submit the UPI Turbo payment"))
    }
  }

  private fun clear(payload: JSONObject, settlement: Settlement) {
    val keyId = requireNonBlankKeyOnly(payload)
    val current = adapter ?: throw unavailableException()
    if (!isAvailable()) throw unavailableException()
    val operation = begin(settlement, keyId)

    try {
      current.clear(successOnlyCallback(operation) {
        session = Session.Uninitialized
      })
    } catch (_: Exception) {
      operation.reject(sdkFailure("clear UPI Turbo"))
    }
  }

  private fun destroy(payload: JSONObject, settlement: Settlement) {
    val keyId = requireNonBlankKeyOnly(payload)
    adapter ?: throw unavailableException()
    var shouldDetach = false
    synchronized(lock) {
      if (invalidated || !hostAvailable) throw unavailableException()
      requireOwnerLocked(keyId)
      if (pending != null) throw busy()
      invalidated = true
      hostGeneration += 1
      hostAvailable = false
      session = Session.Uninitialized
      shouldDetach = activityAttached
      activityAttached = false
    }
    synchronized(adapterLifecycleLock) {
      if (shouldDetach) adapter.detachActivitySafely()
      destroyAdapterOnce()
    }
    settlement.resolve(JSONObject().put("success", true).toString())
  }

  private fun begin(
    settlement: Settlement,
    keyId: String,
    initialize: Boolean = false,
  ): TimedOperation = synchronized(lock) {
    if (invalidated || !hostAvailable) throw unavailableException()
    requireCanBeginLocked(keyId, initialize)
    try {
      createTimedOperationLocked(settlement)
    } catch (error: Exception) {
      if (initialize) session = Session.Uninitialized
      throw error
    }
  }

  private fun beginInteractive(settlement: Settlement, keyId: String): TimedOperation? = synchronized(lock) {
    requireCanBeginLocked(keyId, initialize = false)
    if (!interactiveOperations.claim(settlement)) return@synchronized null
    createTimedOperationLocked(settlement)
  }

  private fun requireCanBeginLocked(keyId: String, initialize: Boolean) {
    if (invalidated || !hostAvailable) throw unavailableException()
    if (initialize) {
      when (val current = session) {
        Session.Uninitialized -> Unit
        is Session.Initializing -> {
          if (current.ownerKeyId != keyId) throw invalidState()
          throw busy()
        }
        is Session.Initialized -> throw invalidState()
      }
    } else {
      requireOwnerLocked(keyId)
    }
    if (pending != null) throw busy()
    if (initialize) session = Session.Initializing(keyId)
  }

  private fun requireOwnerLocked(keyId: String) {
    val current = session
    if (current.ownerKeyId != keyId) throw invalidState()
    if (current !is Session.Initialized && pending == null) throw invalidState()
  }

  private fun createTimedOperationLocked(settlement: Settlement): TimedOperation {
    lateinit var operation: TimedOperation
    operation = TimedOperation(
      settlement,
      timeoutScheduler,
      timeoutMillis,
      onFinished = {
        synchronized(lock) {
          if (pending === operation) {
            pending = null
            if (session is Session.Initializing) session = Session.Uninitialized
          }
        }
      },
    )
    pending = operation
    return operation
  }

  private fun successOnlyCallback(
    operation: TimedOperation,
    beforeResolve: () -> Unit = {},
  ) = object : NativeJsonResultCallback {
    override fun onSuccess(data: JSONObject) {
      val ownsOperation = synchronized(lock) {
        if (pending !== operation) {
          false
        } else {
          beforeResolve()
          true
        }
      }
      if (ownsOperation) operation.resolve(JSONObject().put("success", true).toString())
    }

    override fun onFailure(error: NativeAdapterError) {
      operation.reject(sdkFailure("complete the UPI Turbo operation"))
    }
  }

  private fun dataCallback(operation: TimedOperation) = object : NativeJsonResultCallback {
    override fun onSuccess(data: JSONObject) {
      operation.resolve(
        JSONObject()
          .put("data", filterPublicUpiTurboData(data))
          .toString(),
      )
    }

    override fun onFailure(error: NativeAdapterError) {
      operation.reject(sdkFailure("complete the UPI Turbo operation"))
    }
  }

  private fun requireAction(payload: JSONObject, requiredFieldsByAction: Map<String, Set<String>>): String {
    val action = OperationPayload.requireNonBlankString(payload, "action")
    val requiredFields = requiredFieldsByAction[action] ?: throw invalidArgument()
    requiredFields.forEach { OperationPayload.requireObject(payload, it) }
    return action
  }

  private fun validateKnownObjectFields(payload: JSONObject) {
    KNOWN_OBJECT_FIELDS.forEach { field ->
      OperationPayload.optionalObject(payload, field)
    }
  }

  private fun requireNonBlankKeyOnly(payload: JSONObject): String {
    OperationPayload.requireOnlyFields(payload, "keyId")
    return OperationPayload.requireNonBlankString(payload, "keyId")
  }

  private fun rejectUnsupportedEnvelopeFields(payload: JSONObject, allowOptions: Boolean) {
    if (payload.has("adapterId") || payload.has("token")) throw invalidArgument()
    if (!allowOptions && payload.has("options")) throw invalidArgument()
  }

  private fun fieldsExcept(payload: JSONObject, vararg excludedFields: String): JSONObject {
    val excluded = excludedFields.toSet()
    val fields = JSONObject()
    payload.keys().forEach { key ->
      if (key !in excluded) fields.put(key, payload.opt(key))
    }
    return fields
  }

  private fun invalidArgument() = NativeOperationException(
    NativeError(
      code = "E_INVALID_ARGUMENT",
      message = "The operation payload is invalid.",
    ),
  )

  private fun invalidState() = NativeOperationException(
    NativeError(
      code = "E_INVALID_STATE",
      message = "UPI Turbo must be initialized before this operation.",
    ),
  )

  private fun busy() = NativeOperationException(
    NativeError(
      code = "E_BUSY",
      message = "Another UPI Turbo operation is already active.",
    ),
  )

  private fun unavailableException() = NativeOperationException(unavailable())

  private fun isAvailable(): Boolean = synchronized(lock) { hostAvailable && !invalidated }

  private fun unavailable() = NativeError(
    code = "E_UNAVAILABLE",
    message = "UPI Turbo is unavailable on this Android host.",
  )

  private fun sdkFailure(action: String) = NativeError(
    code = "E_SDK",
    message = "Razorpay could not $action.",
  )

  companion object {
    const val OPERATION_INITIALIZE = "upiTurbo.initialize.v1"
    const val OPERATION_UPDATE_SESSION = "upiTurbo.updateSession.v1"
    const val OPERATION_ACCOUNTS = "upiTurbo.accounts.v1"
    const val OPERATION_BALANCE = "upiTurbo.balance.v1"
    const val OPERATION_PIN = "upiTurbo.pin.v1"
    const val OPERATION_TPV = "upiTurbo.tpv.v1"
    const val OPERATION_MANDATES = "upiTurbo.mandates.v1"
    const val OPERATION_PAYMENT_SUBMIT = "upiTurbo.payments.submit.v1"
    const val OPERATION_CLEAR = "upiTurbo.clear.v1"
    const val OPERATION_DESTROY = "upiTurbo.destroy.v1"
    const val DEFAULT_TIMEOUT_MILLIS = 10_000L

    private val KNOWN_OBJECT_FIELDS = setOf(
      "account",
      "autopayUi",
      "bankAccount",
      "card",
      "mandate",
      "requestBody",
    )
  }

  private fun destroyAdapterOnce() {
    val shouldDestroy = synchronized(lock) {
      if (adapter == null || adapterDestroyed) {
        false
      } else {
        adapterDestroyed = true
        true
      }
    }
    if (shouldDestroy) adapter?.destroySafely()
  }

  private sealed interface Session {
    val ownerKeyId: String?

    data object Uninitialized : Session {
      override val ownerKeyId: String? = null
    }

    data class Initializing(
      override val ownerKeyId: String,
    ) : Session

    data class Initialized(
      override val ownerKeyId: String,
    ) : Session
  }
}

private val publicUpiTurboDataKeys = setOf(
  "balance",
  "configured",
  "linked",
  "mandate",
  "operation",
  "pin",
  "status",
)

/**
 * UPI Turbo results are opaque plugin dictionaries. Expose only the semantic
 * fields the public contract currently exercises, and keep payment metadata
 * policy out of this capability.
 */
private fun filterPublicUpiTurboData(data: JSONObject): JSONObject = JSONObject().also { filtered ->
  data.keys().forEach { key ->
    if (key in publicUpiTurboDataKeys) {
      val value = data.opt(key)
      if (value == JSONObject.NULL || value is Boolean || value is Number || value is String) {
        filtered.put(key, value)
      }
    }
  }
}

private fun UpiTurboHostAdapter.destroySafely() {
  try {
    destroy()
  } catch (_: Exception) {
    // Host adapters may wrap optional gated SDKs; teardown still clears bridge state.
  }
}

private fun UpiTurboHostAdapter.detachActivitySafely() {
  try {
    detachActivity()
  } catch (_: Exception) {
    // The bridge still releases its Activity reference if adapter cleanup fails.
  }
}

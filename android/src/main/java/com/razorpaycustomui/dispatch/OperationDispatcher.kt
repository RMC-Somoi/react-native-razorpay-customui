package com.razorpaycustomui.dispatch

import com.razorpaycustomui.lifecycle.NativeError
import com.razorpaycustomui.lifecycle.NativeOperationException
import com.razorpaycustomui.lifecycle.Settlement
import com.razorpaycustomui.lifecycle.SettlementTarget
import org.json.JSONObject

fun interface OperationHandler {
  fun invoke(payload: JSONObject, settlement: Settlement)
}

class OperationDispatcher(
  private val handlers: Map<String, OperationHandler>,
) {
  fun dispatch(operation: String, payloadJson: String, target: SettlementTarget) {
    val settlement = Settlement.once(target)
    val handler = handlers[operation]
    if (handler == null) {
      settlement.reject(
        NativeError(
          code = "E_NOT_IMPLEMENTED",
          message = "The Android operation is not implemented.",
        ),
      )
      return
    }

    val payload = try {
      StrictJsonObjectParser.parse(payloadJson)
    } catch (_: Exception) {
      settlement.reject(
        NativeError(
          code = "E_INVALID_ARGUMENT",
          message = "The operation payload must be one valid JSON object.",
        ),
      )
      return
    }

    try {
      handler.invoke(payload, settlement)
    } catch (error: NativeOperationException) {
      settlement.reject(error.nativeError)
    } catch (_: Exception) {
      settlement.reject(
        NativeError(
          code = "E_SDK",
          message = "The Android SDK operation failed.",
        ),
      )
    }
  }
}

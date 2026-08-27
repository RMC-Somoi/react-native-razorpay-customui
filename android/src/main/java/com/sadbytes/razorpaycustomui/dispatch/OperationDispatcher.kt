package com.sadbytes.razorpaycustomui.dispatch

import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationException
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import com.sadbytes.razorpaycustomui.lifecycle.SettlementTarget
import org.json.JSONArray
import org.json.JSONObject

fun interface OperationHandler {
  fun invoke(payload: JSONObject, settlement: Settlement)
}

internal fun mergeUniqueOperationHandlers(
  vararg handlerMaps: Map<String, OperationHandler>,
): Map<String, OperationHandler> = buildMap {
  handlerMaps.forEach { handlers ->
    handlers.forEach { (operation, handler) ->
      check(operation !in this) {
        "Duplicate Android operation handler: $operation"
      }
      put(operation, handler)
    }
  }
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

    if (payload.containsProhibitedSecretKey()) {
      settlement.reject(
        NativeError(
          code = "E_INVALID_ARGUMENT",
          message = "The operation payload contains a prohibited field.",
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

private fun JSONObject.containsProhibitedSecretKey(): Boolean {
  keys().forEach { key ->
    if (key.canonicalKey().isProhibitedSecretKey() || opt(key).containsProhibitedSecretKey()) {
      return true
    }
  }
  return false
}

private fun Any?.containsProhibitedSecretKey(): Boolean = when (this) {
  is JSONObject -> containsProhibitedSecretKey()
  is JSONArray -> (0 until length()).any { opt(it).containsProhibitedSecretKey() }
  else -> false
}

private fun String.canonicalKey(): String =
  lowercase().replace(Regex("[^a-z0-9]"), "")

private fun String.isProhibitedSecretKey(): Boolean =
  endsWith("keysecret") || endsWith("secretkey")

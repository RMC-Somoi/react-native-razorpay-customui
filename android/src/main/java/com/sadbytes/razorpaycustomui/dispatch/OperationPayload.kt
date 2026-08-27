package com.sadbytes.razorpaycustomui.dispatch

import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationException
import org.json.JSONObject

internal object OperationPayload {
  fun requireNonBlankString(payload: JSONObject, field: String): String {
    val value = payload.opt(field)
    if (value !is String || value.isBlank()) throw invalidArgument()
    return value
  }

  fun requireObject(payload: JSONObject, field: String): JSONObject =
    payload.opt(field) as? JSONObject ?: throw invalidArgument()

  fun optionalObject(payload: JSONObject, field: String): JSONObject? {
    if (!payload.has(field)) return null
    return payload.opt(field) as? JSONObject ?: throw invalidArgument()
  }

  fun requireOnlyFields(payload: JSONObject, vararg fields: String) {
    val allowed = fields.toSet()
    payload.keys().forEach { field ->
      if (field !in allowed) throw invalidArgument()
    }
  }

  private fun invalidArgument() = NativeOperationException(
    NativeError(
      code = "E_INVALID_ARGUMENT",
      message = "The operation payload is invalid.",
    ),
  )
}

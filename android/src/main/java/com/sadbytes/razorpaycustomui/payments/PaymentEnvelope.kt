package com.sadbytes.razorpaycustomui.payments

import com.sadbytes.razorpaycustomui.host.NativeAdapterError
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.sdk.PaymentCallbackData
import org.json.JSONArray
import org.json.JSONObject

internal fun paymentSuccessEnvelope(data: PaymentCallbackData): JSONObject? {
  val paymentId = data.paymentId?.takeIf(String::isNotBlank) ?: return null
  val envelope = JSONObject()
    .put("paymentId", paymentId)
    .put("data", filterPublicPaymentData(data.data))
  data.orderId?.takeIf(String::isNotBlank)?.let { envelope.put("orderId", it) }
  data.signature?.takeIf(String::isNotBlank)?.let { envelope.put("signature", it) }
  return envelope
}

internal fun adapterPaymentFailure(error: NativeAdapterError): NativeError =
  if (error.isCancellation()) {
    NativeError(
      code = "E_CANCELLED",
      message = "The payment was cancelled.",
    )
  } else {
    NativeError(
      code = "E_PAYMENT_FAILED",
      message = "Razorpay could not complete the payment.",
    )
  }

/**
 * Copies only documented, non-sensitive payment and plugin metadata.
 * Unknown keys stay native by default, including inside nested objects and arrays.
 */
internal fun filterPublicPaymentData(data: JSONObject): JSONObject {
  return redactAllowlistedObject(data)
}

private val publicPaymentDataKeys = setOf(
  "accountid",
  "accounttype",
  "action",
  "amount",
  "authorized",
  "balance",
  "bank",
  "bankcode",
  "bankname",
  "captured",
  "code",
  "createdat",
  "currency",
  "errorcode",
  "fee",
  "flow",
  "id",
  "ifsc",
  "issuer",
  "mandateid",
  "maskedaccountnumber",
  "method",
  "mode",
  "network",
  "operation",
  "orderid",
  "paymentid",
  "reason",
  "refundid",
  "refunded",
  "refundstatus",
  "source",
  "status",
  "step",
  "success",
  "tax",
  "type",
  "wallet",
)

private val publicPaymentContainerKeys = setOf(
  "card",
  "data",
  "events",
  "items",
  "metadata",
  "results",
)

private val publicPaymentMixedKeys = setOf("attempts")

private fun redactAllowlistedObject(data: JSONObject): JSONObject = JSONObject().also { redacted ->
  data.keys().forEach { key ->
    val canonical = canonicalPaymentKey(key)
    val value = when (canonical) {
      in publicPaymentContainerKeys -> redactAllowlistedContainer(data.opt(key))
      in publicPaymentMixedKeys -> redactAllowlistedScalar(data.opt(key))
        ?: redactAllowlistedContainer(data.opt(key))
      in publicPaymentDataKeys -> redactAllowlistedScalar(data.opt(key))
      else -> null
    }
    value?.let { redacted.put(key, it) }
  }
}

private fun redactAllowlistedContainer(value: Any?): Any? = when (value) {
  is JSONObject -> redactAllowlistedObject(value)
  is JSONArray -> JSONArray().also { redacted ->
    for (index in 0 until value.length()) {
      redactAllowlistedContainer(value.opt(index))?.let { redacted.put(it) }
    }
  }
  else -> null
}

private fun redactAllowlistedScalar(value: Any?): Any? = when (value) {
  JSONObject.NULL, is Boolean, is Number, is String -> value
  else -> null
}

private fun canonicalPaymentKey(key: String): String =
  key.lowercase().replace(Regex("[^a-z0-9]"), "")

private fun NativeAdapterError.isCancellation(): Boolean =
  code == "E_CANCELLED"

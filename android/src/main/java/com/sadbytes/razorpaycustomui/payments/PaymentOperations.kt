package com.sadbytes.razorpaycustomui.payments

import com.razorpay.BaseRazorpay
import com.sadbytes.razorpaycustomui.dispatch.OperationHandler
import com.sadbytes.razorpaycustomui.dispatch.OperationPayload
import com.sadbytes.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import com.sadbytes.razorpaycustomui.sdk.PaymentCallbackData
import com.sadbytes.razorpaycustomui.sdk.PaymentResult
import org.json.JSONObject

class PaymentOperations(
  private val SDKOwner: RazorpaySdkOwner,
  private val interactiveOperations: InteractiveOperationCoordinator,
) {
  fun handlers(): Map<String, OperationHandler> = mapOf(
    OPERATION_PAYMENT_SUBMIT to OperationHandler(::submit),
  )

  private fun submit(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val options = OperationPayload.requireObject(payload, "options")
    if (!interactiveOperations.claim(settlement)) return

    val SDK = SDKOwner.acquire(keyId)
    SDK.submit(options, object : PaymentResult {
      override fun onSuccess(data: PaymentCallbackData) {
        val envelope = paymentSuccessEnvelope(data)
        if (envelope == null) {
          settlement.reject(paymentFailure())
          return
        }
        settlement.resolve(envelope.toString())
      }

      override fun onFailure(code: Int, description: String?, data: JSONObject) {
        val cancelled = code == BaseRazorpay.PAYMENT_CANCELED ||
          description?.contains(CANCELLED_BY_USER, ignoreCase = true) == true ||
          description?.contains(CANCELED_BY_USER, ignoreCase = true) == true
        val details = JSONObject()
          .put("sdkCode", code)
          .put("data", filterPublicPaymentData(data))
        settlement.reject(
          NativeError(
            code = if (cancelled) "E_CANCELLED" else "E_PAYMENT_FAILED",
            message = if (cancelled) {
              "The payment was cancelled."
            } else {
              "Razorpay could not complete the payment."
            },
            details = details,
          ),
        )
      }
    })
  }

  private fun paymentFailure() = NativeError(
    code = "E_SDK",
    message = "Razorpay returned an invalid payment response.",
  )

  companion object {
    const val OPERATION_PAYMENT_SUBMIT = "payments.submit.v1"
    private const val CANCELLED_BY_USER = "cancelled by user"
    private const val CANCELED_BY_USER = "canceled by user"
  }
}

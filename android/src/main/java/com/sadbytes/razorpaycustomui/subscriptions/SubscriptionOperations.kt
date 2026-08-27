package com.sadbytes.razorpaycustomui.subscriptions

import com.sadbytes.razorpaycustomui.dispatch.OperationHandler
import com.sadbytes.razorpaycustomui.dispatch.OperationPayload
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationException
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import com.sadbytes.razorpaycustomui.sdk.SubscriptionAmountResult
import org.json.JSONObject

class SubscriptionOperations(
  private val SDKOwner: RazorpaySdkOwner,
  private val timeoutScheduler: NativeOperationTimeoutScheduler,
  private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
  fun handlers(): Map<String, OperationHandler> = mapOf(
    OPERATION_GET_AMOUNT to OperationHandler(::getAmount),
  )

  private fun getAmount(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    if (payload.has("options")) throw invalidArgument()
    val subscriptionId = OperationPayload.requireNonBlankString(payload, "subscriptionId")
    val lease = SDKOwner.acquireNonInteractive(keyId)
    val SDK = lease.sdk
    val operation = lease.createTimedOperation(
      settlement,
      timeoutScheduler,
      timeoutMillis,
    ) ?: return

    try {
      val invoked = lease.invokeSdk {
        SDK.getSubscriptionAmount(subscriptionId, object : SubscriptionAmountResult {
          override fun onSuccess(amount: Long) {
            lease.complete {
              operation.resolve(JSONObject().put("amount", amount.toString()).toString())
            }
          }

          override fun onFailure() {
            lease.complete { operation.reject(sdkFailure()) }
          }
        })
      }
      if (!invoked) return
    } catch (_: Exception) {
      lease.complete { operation.reject(sdkFailure()) }
    }
  }

  private fun invalidArgument() = NativeOperationException(
    NativeError(
      code = "E_INVALID_ARGUMENT",
      message = "The operation payload is invalid.",
    ),
  )

  private fun sdkFailure() = NativeError(
    code = "E_SDK",
    message = "Razorpay could not return the subscription amount.",
  )

  companion object {
    const val OPERATION_GET_AMOUNT = "subscriptions.getAmount.v1"
    const val DEFAULT_TIMEOUT_MILLIS = 10_000L
  }
}

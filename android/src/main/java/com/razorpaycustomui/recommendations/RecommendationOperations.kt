package com.razorpaycustomui.recommendations

import com.razorpaycustomui.dispatch.OperationHandler
import com.razorpaycustomui.dispatch.OperationPayload
import com.razorpaycustomui.lifecycle.NativeError
import com.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.razorpaycustomui.lifecycle.Settlement
import com.razorpaycustomui.lifecycle.TimedOperation
import com.razorpaycustomui.sdk.JsonObjectResult
import org.json.JSONObject

class RecommendationOperations(
  private val SDKOwner: RazorpaySdkOwner,
  private val timeoutScheduler: NativeOperationTimeoutScheduler,
  private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
  fun handlers(): Map<String, OperationHandler> = mapOf(
    OPERATION_GET_RECOMMENDATIONS to OperationHandler(::getRecommendations),
  )

  private fun getRecommendations(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val options = OperationPayload.requireObject(payload, "options")
    val SDK = SDKOwner.acquireNonInteractive(keyId)
    val operation = TimedOperation(
      settlement,
      timeoutScheduler,
      timeoutMillis,
      onFinished = SDK::releaseSafely,
    )

    try {
      SDK.getRecommendedInstruments(JSONObject(options.toString()), object : JsonObjectResult {
        override fun onSuccess(data: JSONObject) {
          operation.resolve(JSONObject().put("data", JSONObject(data.toString())).toString())
        }

        override fun onFailure() {
          operation.reject(sdkFailure())
        }
      })
    } catch (_: Exception) {
      operation.reject(sdkFailure())
    }
  }

  private fun sdkFailure() = NativeError(
    code = "E_SDK",
    message = "Razorpay could not return recommended instruments.",
  )

  companion object {
    const val OPERATION_GET_RECOMMENDATIONS = "recommendations.get.v1"
    const val DEFAULT_TIMEOUT_MILLIS = 10_000L
  }
}

private fun com.razorpaycustomui.sdk.RazorpaySdk.releaseSafely() {
  try {
    release()
  } catch (_: Exception) {
    // Drop the operation's reference even when best-effort SDK reset fails.
  }
}

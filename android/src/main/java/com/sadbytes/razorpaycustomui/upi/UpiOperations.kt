package com.sadbytes.razorpaycustomui.upi

import com.sadbytes.razorpaycustomui.dispatch.OperationHandler
import com.sadbytes.razorpaycustomui.dispatch.OperationPayload
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import com.sadbytes.razorpaycustomui.lifecycle.TimedOperation
import com.sadbytes.razorpaycustomui.sdk.BooleanResult
import com.sadbytes.razorpaycustomui.sdk.VpaValidationResult
import org.json.JSONObject

class UpiOperations(
  private val SDKOwner: RazorpaySdkOwner,
  private val timeoutScheduler: NativeOperationTimeoutScheduler,
  private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
  fun handlers(): Map<String, OperationHandler> = mapOf(
    OPERATION_VALIDATE_VPA to OperationHandler(::validateVpa),
    OPERATION_IS_USER_REGISTERED_ON_GPAY to OperationHandler(::isUserRegisteredOnGPay),
  )

  private fun validateVpa(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val vpa = OperationPayload.requireNonBlankString(payload, "vpa")
    val SDK = SDKOwner.acquireNonInteractive(keyId)
    val operation = TimedOperation(
      settlement,
      timeoutScheduler,
      timeoutMillis,
      onFinished = SDK::releaseSafely,
    )

    try {
      SDK.validateVpa(vpa, object : VpaValidationResult {
        override fun onSuccess(data: JSONObject) {
          val isValid = try {
            isValidVpaResponse(data)
          } catch (_: Exception) {
            operation.reject(sdkFailure("validate the VPA"))
            return
          }
          operation.resolve(
            JSONObject()
              .put("isValid", isValid)
              .put("data", JSONObject().put("success", isValid))
              .toString(),
          )
        }

        override fun onFailure() {
          operation.reject(sdkFailure("validate the VPA"))
        }
      })
    } catch (_: Exception) {
      operation.reject(sdkFailure("validate the VPA"))
    }
  }

  private fun isUserRegisteredOnGPay(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val mobileNumber = OperationPayload.requireNonBlankString(payload, "mobileNumber")
    val SDK = SDKOwner.acquireNonInteractive(keyId)
    val operation = TimedOperation(
      settlement,
      timeoutScheduler,
      timeoutMillis,
      onFinished = SDK::releaseSafely,
    )

    try {
      SDK.isUserRegisteredOnGPay(mobileNumber, BooleanResult { registered ->
        operation.resolve(JSONObject().put("isRegistered", registered).toString())
      })
    } catch (_: Exception) {
      operation.reject(sdkFailure("check GPay registration"))
    }
  }

  private fun sdkFailure(action: String) = NativeError(
    code = "E_SDK",
    message = "Razorpay could not $action.",
  )

  private fun isValidVpaResponse(data: JSONObject): Boolean {
    val success = data.opt("success")
    if (success !is Boolean) throw IllegalArgumentException("Missing Android VPA success field.")
    return success
  }

  companion object {
    const val OPERATION_VALIDATE_VPA = "upi.validateVpa.v1"
    const val OPERATION_IS_USER_REGISTERED_ON_GPAY = "upi.isUserRegisteredOnGPay.v1"
    const val DEFAULT_TIMEOUT_MILLIS = 10_000L
  }
}

private fun com.sadbytes.razorpaycustomui.sdk.RazorpaySdk.releaseSafely() {
  try {
    release()
  } catch (_: Exception) {
    // Drop the operation's reference even when best-effort SDK reset fails.
  }
}

package com.sadbytes.razorpaycustomui.upi

import com.sadbytes.razorpaycustomui.dispatch.OperationHandler
import com.sadbytes.razorpaycustomui.dispatch.OperationPayload
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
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
    val lease = SDKOwner.acquireNonInteractive(keyId)
    val SDK = lease.sdk
    val operation = lease.createTimedOperation(
      settlement,
      timeoutScheduler,
      timeoutMillis,
    ) ?: return

    try {
      val invoked = lease.invokeSdk {
        SDK.validateVpa(vpa, object : VpaValidationResult {
          override fun onSuccess(data: JSONObject) {
            lease.complete {
              val isValid = try {
                isValidVpaResponse(data)
              } catch (_: Exception) {
                operation.reject(sdkFailure("validate the VPA"))
                return@complete
              }
              operation.resolve(
                JSONObject()
                  .put("isValid", isValid)
                  .put("data", JSONObject().put("success", isValid))
                  .toString(),
              )
            }
          }

          override fun onFailure() {
            lease.complete { operation.reject(sdkFailure("validate the VPA")) }
          }
        })
      }
      if (!invoked) return
    } catch (_: Exception) {
      lease.complete { operation.reject(sdkFailure("validate the VPA")) }
    }
  }

  private fun isUserRegisteredOnGPay(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val mobileNumber = OperationPayload.requireNonBlankString(payload, "mobileNumber")
    val lease = SDKOwner.acquireNonInteractive(keyId)
    val SDK = lease.sdk
    val operation = lease.createTimedOperation(
      settlement,
      timeoutScheduler,
      timeoutMillis,
    ) ?: return

    try {
      val invoked = lease.invokeSdk {
        SDK.isUserRegisteredOnGPay(mobileNumber, BooleanResult { registered ->
          lease.complete {
            operation.resolve(JSONObject().put("isRegistered", registered).toString())
          }
        })
      }
      if (!invoked) return
    } catch (_: Exception) {
      lease.complete { operation.reject(sdkFailure("check GPay registration")) }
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

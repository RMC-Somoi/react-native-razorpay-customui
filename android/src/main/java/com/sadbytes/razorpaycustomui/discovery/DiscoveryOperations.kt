package com.sadbytes.razorpaycustomui.discovery

import android.content.Context
import com.razorpay.BaseRazorpay
import com.sadbytes.razorpaycustomui.dispatch.OperationHandler
import com.sadbytes.razorpaycustomui.dispatch.OperationPayload
import com.sadbytes.razorpaycustomui.dispatch.StrictJsonObjectParser
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationException
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import com.sadbytes.razorpaycustomui.lifecycle.TimedOperation
import com.sadbytes.razorpaycustomui.sdk.PaymentMethodsResult
import org.json.JSONArray
import org.json.JSONObject

data class NativeUpiApp(
  val appName: String?,
  val packageName: String?,
  val iconBase64: String?,
  val appLogo: String?,
)

fun interface UpiAppDiscovery {
  fun getApps(recurring: Boolean, callback: (List<NativeUpiApp>) -> Unit)
}

class AndroidUpiAppDiscovery(
  private val context: Context,
) : UpiAppDiscovery {
  override fun getApps(recurring: Boolean, callback: (List<NativeUpiApp>) -> Unit) {
    val receiver = { apps: List<com.razorpay.ApplicationDetails>? ->
      callback(
        apps.orEmpty().map { app ->
          NativeUpiApp(
            appName = app.appName,
            packageName = app.packageName,
            iconBase64 = app.iconBase64,
            appLogo = app.appLogoUrl,
          )
        },
      )
    }
    if (recurring) {
      BaseRazorpay.getAppsWhichSupportAutoPayIntent(context, receiver)
    } else {
      BaseRazorpay.getAppsWhichSupportUpi(context, receiver)
    }
  }
}

class DiscoveryOperations(
  private val SDKOwner: RazorpaySdkOwner,
  private val upiAppDiscovery: UpiAppDiscovery,
  private val timeoutScheduler: NativeOperationTimeoutScheduler,
  private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
  fun handlers(): Map<String, OperationHandler> = mapOf(
    OPERATION_PAYMENT_METHODS to OperationHandler(::getPaymentMethods),
    OPERATION_UPI_APPS to OperationHandler(::getUpiApps),
    OPERATION_CARD_VALIDATION to OperationHandler(::validateCard),
  )

  private fun getPaymentMethods(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val lease = SDKOwner.acquireNonInteractive(keyId)
    val SDK = lease.sdk
    val options = JSONObject(payload.toString()).apply { remove("keyId") }
      .takeIf { it.length() > 0 }
    val operation = lease.createTimedOperation(
      settlement,
      timeoutScheduler,
      timeoutMillis,
    ) ?: return

    try {
      val invoked = lease.invokeSdk {
        SDK.getPaymentMethods(options, object : PaymentMethodsResult {
          override fun onSuccess(methodsJson: String) {
            lease.complete {
              val json = try {
                StrictJsonObjectParser.parse(methodsJson).toString()
              } catch (_: Exception) {
                operation.reject(sdkFailure("payment methods"))
                return@complete
              }
              operation.resolve(json)
            }
          }

          override fun onFailure() {
            lease.complete { operation.reject(sdkFailure("payment methods")) }
          }
        })
      }
      if (!invoked) return
    } catch (_: Exception) {
      lease.complete { operation.reject(sdkFailure("payment methods")) }
    }
  }

  private fun getUpiApps(payload: JSONObject, settlement: Settlement) {
    OperationPayload.requireNonBlankString(payload, "keyId")
    val recurring = optionalBoolean(payload, "recurring") ?: false
    val operation = TimedOperation(
      settlement,
      timeoutScheduler,
      timeoutMillis,
    )

    try {
      upiAppDiscovery.getApps(recurring) { apps ->
        val result = JSONArray()
        apps.forEach { app ->
          result.put(
            JSONObject().apply {
              app.appName?.let { put("appName", it) }
              app.packageName?.let { put("packageName", it) }
              app.iconBase64?.let { put("iconBase64", it) }
              app.appLogo?.let { put("appLogo", it) }
            },
          )
        }
        operation.resolve(result.toString())
      }
    } catch (_: Exception) {
      operation.reject(sdkFailure("UPI app discovery"))
    }
  }

  private fun validateCard(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val cardNumber = OperationPayload.requireNonBlankString(payload, "cardNumber")
    val lease = SDKOwner.acquireNonInteractive(keyId)
    lease.executeSynchronously(
      settlement,
      invoke = { SDK -> SDK.validateCard(cardNumber) },
    ) { validation ->
      val result = JSONObject().put("isValid", validation.isValid)
      validation.network?.let { result.put("network", it) }
      validation.expectedLength?.let { result.put("expectedLength", it) }
      settlement.resolve(result.toString())
    }
  }

  private fun optionalBoolean(payload: JSONObject, field: String): Boolean? {
    if (!payload.has(field)) return null
    val value = payload.opt(field)
    if (value !is Boolean) throw invalidArgument()
    return value
  }

  private fun invalidArgument() = NativeOperationException(
    NativeError(
      code = "E_INVALID_ARGUMENT",
      message = "The operation payload is invalid.",
    ),
  )

  private fun sdkFailure(capability: String) = NativeError(
    code = "E_SDK",
    message = "Razorpay could not return $capability.",
  )

  companion object {
    const val OPERATION_PAYMENT_METHODS = "paymentMethods.get.v1"
    const val OPERATION_UPI_APPS = "upi.getApps.v1"
    const val OPERATION_CARD_VALIDATION = "cards.validate.v1"
    const val DEFAULT_TIMEOUT_MILLIS = 10_000L
  }
}

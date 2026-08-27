package com.sadbytes.razorpaycustomui.wallets

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.razorpay.BaseRazorpay
import com.sadbytes.razorpaycustomui.dispatch.OperationHandler
import com.sadbytes.razorpaycustomui.dispatch.OperationPayload
import com.sadbytes.razorpaycustomui.host.AmazonPayHostAdapter
import com.sadbytes.razorpaycustomui.host.NativeAdapterError
import com.sadbytes.razorpaycustomui.host.NativePaymentResultCallback
import com.sadbytes.razorpaycustomui.lifecycle.ActivityAwareAdapterLifecycle
import com.sadbytes.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationException
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import com.sadbytes.razorpaycustomui.lifecycle.TimedOperation
import com.sadbytes.razorpaycustomui.payments.adapterPaymentFailure
import com.sadbytes.razorpaycustomui.payments.paymentSuccessEnvelope
import com.sadbytes.razorpaycustomui.sdk.PaymentCallbackData
import org.json.JSONObject

fun interface CredInstallationChecker {
  fun isInstalled(): Boolean
}

class AndroidCredInstallationChecker(
  private val context: Context,
) : CredInstallationChecker {
  override fun isInstalled(): Boolean = BaseRazorpay.isCredAppInstalled(context)
}

class WalletOperations(
  private val credInstallationChecker: CredInstallationChecker,
  private val amazonPayAdapter: AmazonPayHostAdapter? = null,
  private val timeoutScheduler: NativeOperationTimeoutScheduler? = null,
  private val interactiveOperations: InteractiveOperationCoordinator,
  private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
  private val lock = Any()
  private val adapterLifecycle = ActivityAwareAdapterLifecycle(
    amazonPayAdapter,
    amazonPayAdapter?.let { adapter -> { adapter.destroy() } },
  )
  private var pendingAmazonPay: TimedOperation? = null
  private var invalidated = false

  fun handlers(): Map<String, OperationHandler> = mapOf(
    OPERATION_IS_CRED_INSTALLED to OperationHandler(::isCredInstalled),
    OPERATION_PAY_WITH_AMAZON_PAY to OperationHandler(::payWithAmazonPay),
  )

  fun onHostResumed(activity: Activity) {
    adapterLifecycle.onHostResumed(activity)
  }

  fun onHostDestroyed() {
    adapterLifecycle.onHostDestroyed {
      val active = synchronized(lock) {
        pendingAmazonPay.also { pendingAmazonPay = null }
      }
      active?.reject(
        NativeError(
          code = "E_UNAVAILABLE",
          message = "Amazon Pay is unavailable because the Android host was destroyed.",
        ),
      )
    }
  }

  fun onActivityResult(
    activity: Activity,
    requestCode: Int,
    resultCode: Int,
    data: Intent?,
  ) {
    adapterLifecycle.onActivityResult(activity, requestCode, resultCode, data)
  }

  fun invalidate() {
    adapterLifecycle.invalidate {
      val active = synchronized(lock) {
        invalidated = true
        pendingAmazonPay.also { pendingAmazonPay = null }
      }
      active?.reject(
        NativeError(
          code = "E_UNAVAILABLE",
          message = "Amazon Pay is unavailable because the React Native bridge was invalidated.",
        ),
      )
    }
  }

  private fun isCredInstalled(payload: JSONObject, settlement: Settlement) {
    if (payload.length() != 0) {
      OperationPayload.requireOnlyFields(payload, "keyId")
      OperationPayload.requireNonBlankString(payload, "keyId")
    }

    try {
      settlement.resolve(
        JSONObject()
          .put("isInstalled", credInstallationChecker.isInstalled())
          .toString(),
      )
    } catch (_: Exception) {
      settlement.reject(
        NativeError(
          code = "E_SDK",
          message = "Razorpay could not check whether CRED is installed.",
        ),
      )
    }
  }

  private fun payWithAmazonPay(payload: JSONObject, settlement: Settlement) {
    val adapter = amazonPayAdapter ?: throw unavailable("Amazon Pay")
    val scheduler = timeoutScheduler ?: throw unavailable("Amazon Pay")
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val options = OperationPayload.requireObject(payload, "options")
    if (!interactiveOperations.claim(settlement)) return
    val operation = synchronized(lock) {
      if (invalidated || !adapterLifecycle.isAvailable()) throw unavailable("Amazon Pay")
      if (pendingAmazonPay != null) {
        throw NativeOperationException(
          NativeError(
            code = "E_BUSY",
            message = "Another Amazon Pay operation is already active.",
          ),
        )
      }
      TimedOperation(
        settlement,
        scheduler,
        timeoutMillis,
        onFinished = {
          synchronized(lock) { pendingAmazonPay = null }
        },
      ).also { pendingAmazonPay = it }
    }

    try {
      adapter.pay(keyId, JSONObject(options.toString()), object : NativePaymentResultCallback {
        override fun onSuccess(data: PaymentCallbackData) {
          val envelope = paymentSuccessEnvelope(data)
          if (envelope == null) {
            operation.reject(
              NativeError(
                code = "E_SDK",
                message = "Razorpay returned an invalid Amazon Pay response.",
              ),
            )
            return
          }
          operation.resolve(envelope.toString())
        }

        override fun onFailure(error: NativeAdapterError) {
          operation.reject(adapterPaymentFailure(error))
        }
      })
    } catch (_: Exception) {
      operation.reject(
        NativeError(
          code = "E_SDK",
          message = "Razorpay could not start Amazon Pay.",
        ),
      )
    }
  }

  private fun unavailable(capability: String) = NativeOperationException(
    NativeError(
      code = "E_UNAVAILABLE",
      message = "$capability is unavailable on this Android host.",
    ),
  )

  companion object {
    const val OPERATION_IS_CRED_INSTALLED = "wallets.isCredInstalled.v1"
    const val OPERATION_PAY_WITH_AMAZON_PAY = "wallets.payWithAmazonPay.v1"
    const val DEFAULT_TIMEOUT_MILLIS = 10_000L
  }
}

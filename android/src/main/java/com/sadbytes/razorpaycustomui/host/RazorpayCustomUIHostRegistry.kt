package com.sadbytes.razorpaycustomui.host

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.sadbytes.razorpaycustomui.sdk.PaymentCallbackData
import org.json.JSONObject

data class NativeAdapterError(
  val code: String,
  val message: String,
  val data: JSONObject = JSONObject(),
)

interface NativeJsonResultCallback {
  fun onSuccess(data: JSONObject)

  fun onFailure(error: NativeAdapterError)
}

interface NativePaymentResultCallback {
  fun onSuccess(data: PaymentCallbackData)

  fun onFailure(error: NativeAdapterError)
}

interface AndroidActivityAwareHostAdapter {
  fun attachActivity(activity: Activity) = Unit

  fun detachActivity() = Unit

  fun onActivityResult(
    activity: Activity,
    requestCode: Int,
    resultCode: Int,
    data: Intent?,
  ) = Unit
}

interface AmazonPayHostAdapter : AndroidActivityAwareHostAdapter {
  fun pay(options: JSONObject, callback: NativePaymentResultCallback)

  fun pay(keyId: String, options: JSONObject, callback: NativePaymentResultCallback) {
    pay(options, callback)
  }

  fun destroy() = Unit
}

interface UpiTurboHostAdapter : AndroidActivityAwareHostAdapter {
  fun initialize(token: String, options: JSONObject, callback: NativeJsonResultCallback)

  fun updateSession(token: String, callback: NativeJsonResultCallback)

  fun accounts(action: String, options: JSONObject, callback: NativeJsonResultCallback)

  fun balance(action: String, options: JSONObject, callback: NativeJsonResultCallback)

  fun pin(action: String, options: JSONObject, callback: NativeJsonResultCallback)

  fun tpv(action: String, options: JSONObject, callback: NativeJsonResultCallback)

  fun mandates(action: String, options: JSONObject, callback: NativeJsonResultCallback)

  fun submitPayment(options: JSONObject, callback: NativePaymentResultCallback)

  fun clear(callback: NativeJsonResultCallback)

  fun destroy()
}

data class NativeHostAdapters(
  val amazonPay: AmazonPayHostAdapter? = null,
  val upiTurbo: UpiTurboHostAdapter? = null,
)

fun interface RazorpayCustomUIHostAdapterFactory {
  fun create(applicationContext: Context): NativeHostAdapters
}

object RazorpayCustomUIHostRegistry {
  @Volatile
  private var factory: RazorpayCustomUIHostAdapterFactory? = null

  fun register(factory: RazorpayCustomUIHostAdapterFactory) {
    this.factory = factory
  }

  fun clear() {
    factory = null
  }

  fun createAdapters(applicationContext: Context): NativeHostAdapters =
    factory?.create(applicationContext) ?: NativeHostAdapters()
}

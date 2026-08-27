package com.sadbytes.razorpaycustomui.sdk

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.view.ViewGroup
import android.webkit.WebView
import com.razorpay.BaseRazorpay
import com.razorpay.CardsFlowCallback
import com.razorpay.GpayRegisteredListener
import com.razorpay.PaymentData
import com.razorpay.PaymentMethodsCallback
import com.razorpay.PaymentResultWithDataListener
import com.razorpay.Razorpay
import com.razorpay.RecommendedInstrumentsCallback
import com.razorpay.SubscriptionAmountCallback
import com.razorpay.ValidateVpaCallback
import org.json.JSONObject

interface PaymentMethodsResult {
  fun onSuccess(methodsJson: String)

  fun onFailure()
}

data class CardValidationResult(
  val isValid: Boolean,
  val network: String?,
  val expectedLength: Int?,
)

data class PaymentCallbackData(
  val paymentId: String?,
  val orderId: String?,
  val signature: String?,
  val data: JSONObject,
)

interface PaymentResult {
  fun onSuccess(data: PaymentCallbackData)

  fun onFailure(code: Int, description: String?, data: JSONObject)
}

interface CardOtpBooleanResult {
  fun onResult(success: Boolean)
}

interface CardOtpSubmitResult {
  /** The SDK accepted the request but requires another OTP attempt. */
  fun onOtpRejected()

  /** The pinned Android SDK reports terminal OTP success through its payment listener. */
  fun onPaymentSuccess(data: PaymentCallbackData)

  fun onPaymentFailure(code: Int, description: String?, data: JSONObject)
}

interface VpaValidationResult {
  fun onSuccess(data: JSONObject)

  fun onFailure()
}

fun interface BooleanResult {
  fun onResult(value: Boolean)
}

interface JsonObjectResult {
  fun onSuccess(data: JSONObject)

  fun onFailure()
}

interface SubscriptionAmountResult {
  fun onSuccess(amount: Long)

  fun onFailure()
}

interface RazorpaySdk {
  fun changeKeyId(keyId: String)

  fun getPaymentMethods(options: JSONObject?, result: PaymentMethodsResult)

  fun validateCard(cardNumber: String): CardValidationResult

  fun validateVpa(vpa: String, result: VpaValidationResult) {
    throw UnsupportedOperationException("VPA validation is unavailable.")
  }

  fun isUserRegisteredOnGPay(mobileNumber: String, result: BooleanResult) {
    throw UnsupportedOperationException("GPay registration lookup is unavailable.")
  }

  fun getRecommendedInstruments(options: JSONObject, result: JsonObjectResult) {
    throw UnsupportedOperationException("Recommended instruments are unavailable.")
  }

  fun getSubscriptionAmount(subscriptionId: String, result: SubscriptionAmountResult) {
    throw UnsupportedOperationException("Subscription amount lookup is unavailable.")
  }

  fun getBankLogoUrl(bank: String): String? {
    throw UnsupportedOperationException("Bank logo lookup is unavailable.")
  }

  fun getWalletLogoUrl(wallet: String): String? {
    throw UnsupportedOperationException("Wallet logo lookup is unavailable.")
  }

  fun getWalletSquareLogoUrl(wallet: String): String? {
    throw UnsupportedOperationException("Wallet square logo lookup is unavailable.")
  }

  fun submit(options: JSONObject, result: PaymentResult) {
    throw UnsupportedOperationException("Payment submission is unavailable.")
  }

  fun getCardsFlow(options: JSONObject, result: CardOtpBooleanResult) {
    throw UnsupportedOperationException("Native card OTP eligibility is unavailable.")
  }

  fun getCardOtpData(result: CardOtpBooleanResult) {
    throw UnsupportedOperationException("Native card OTP data is unavailable.")
  }

  fun resendOtp(result: CardOtpBooleanResult) {
    throw UnsupportedOperationException("Native card OTP resend is unavailable.")
  }

  fun submitOtp(otp: String, result: CardOtpSubmitResult) {
    throw UnsupportedOperationException("Native card OTP submit is unavailable.")
  }

  /** Starts bank navigation and reports the later terminal payment result. */
  fun redirectToBankPage(result: PaymentResult) {
    throw UnsupportedOperationException("Native card OTP redirect is unavailable.")
  }

  fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) = Unit

  fun release()
}

fun interface RazorpaySdkFactory {
  fun create(activity: Activity, keyId: String): RazorpaySdk

  fun createNonInteractive(activity: Activity, keyId: String): RazorpaySdk =
    create(activity, keyId)
}

class AndroidRazorpaySdkFactory : RazorpaySdkFactory {
  override fun create(activity: Activity, keyId: String): RazorpaySdk =
    AndroidRazorpaySdk.interactive(
      activity,
      PaymentResultForwardingRazorpay(activity, keyId),
    )

  override fun createNonInteractive(activity: Activity, keyId: String): RazorpaySdk =
    AndroidRazorpaySdk.nonInteractive(
      activity,
      PaymentResultForwardingRazorpay(activity, keyId),
    )
}

/** Exposes the protected listener required by Custom UI's separate card OTP calls. */
private class PaymentResultForwardingRazorpay(
  activity: Activity,
  keyId: String,
) : Razorpay(activity, keyId) {
  fun installPaymentResultListener(listener: PaymentResultWithDataListener?) {
    paymentResultWithDataListener = listener
  }
}

private class AndroidRazorpaySdk(
  private val activity: Activity,
  private val razorpay: PaymentResultForwardingRazorpay,
  private val paymentWebView: WebView?,
  private val paymentDialog: Dialog?,
) : RazorpaySdk {
  private var paymentResult: PaymentResult? = null

  override fun changeKeyId(keyId: String) {
    razorpay.changeApiKey(keyId)
  }

  override fun getPaymentMethods(options: JSONObject?, result: PaymentMethodsResult) {
    val callback = object : PaymentMethodsCallback {
      override fun onPaymentMethodsReceived(methodsJson: String) {
        result.onSuccess(methodsJson)
      }

      override fun onError(error: String) {
        result.onFailure()
      }
    }
    if (options == null) {
      razorpay.getPaymentMethods(callback)
    } else {
      razorpay.getPaymentMethods(options, callback)
    }
  }

  override fun validateCard(cardNumber: String): CardValidationResult {
    val network = razorpay.getCardNetwork(cardNumber).takeIf { it.isNotBlank() }
    val expectedLength = network
      ?.let(razorpay::getCardNetworkLength)
      ?.takeIf { it > 0 }
    return CardValidationResult(
      isValid = razorpay.isValidCardNumber(cardNumber),
      network = network,
      expectedLength = expectedLength,
    )
  }

  override fun validateVpa(vpa: String, result: VpaValidationResult) {
    razorpay.isValidVpa(vpa, object : ValidateVpaCallback {
      override fun onResponse(data: JSONObject?) {
        result.onSuccess(data ?: JSONObject())
      }

      override fun onFailure() {
        result.onFailure()
      }
    })
  }

  override fun isUserRegisteredOnGPay(mobileNumber: String, result: BooleanResult) {
    razorpay.isUserRegisteredOnGpay(activity, mobileNumber, object : GpayRegisteredListener {
      override fun isUserRegistered(registered: Boolean) {
        result.onResult(registered)
      }
    })
  }

  override fun getRecommendedInstruments(options: JSONObject, result: JsonObjectResult) {
    razorpay.getRecommendedInstruments(options, object : RecommendedInstrumentsCallback {
      override fun onRecommendedInstrumentsReceived(data: JSONObject?) {
        result.onSuccess(data ?: JSONObject())
      }

      override fun onError(error: String?) {
        result.onFailure()
      }
    })
  }

  override fun getSubscriptionAmount(subscriptionId: String, result: SubscriptionAmountResult) {
    razorpay.getSubscriptionAmount(subscriptionId, object : SubscriptionAmountCallback {
      override fun onSubscriptionAmountReceived(amount: Long) {
        result.onSuccess(amount)
      }

      override fun onError(error: String?) {
        result.onFailure()
      }
    })
  }

  override fun getBankLogoUrl(bank: String): String? =
    razorpay.getBankLogoUrl(bank)?.takeIf(String::isNotBlank)

  override fun getWalletLogoUrl(wallet: String): String? =
    razorpay.getWalletLogoUrl(wallet)?.takeIf(String::isNotBlank)

  override fun getWalletSquareLogoUrl(wallet: String): String? =
    razorpay.getWalletSqLogoUrl(wallet)?.takeIf(String::isNotBlank)

  override fun submit(options: JSONObject, result: PaymentResult) {
    paymentResult = result
    showPaymentDialog()
    razorpay.submit(options, paymentResultListener(result))
  }

  private fun paymentResultListener(result: PaymentResult) = object : PaymentResultWithDataListener {
    override fun onPaymentSuccess(paymentId: String?, paymentData: PaymentData?) {
      try {
        result.onSuccess(
          PaymentCallbackData(
            paymentId = paymentId,
            orderId = paymentData?.orderId,
            signature = paymentData?.signature,
            data = paymentData?.data ?: JSONObject(),
          ),
        )
      } catch (_: Exception) {
        result.onFailure(BaseRazorpay.PARSING_ERROR, null, JSONObject())
      }
    }

    override fun onPaymentError(code: Int, description: String?, paymentData: PaymentData?) {
      val data = try {
        paymentData?.data ?: JSONObject()
      } catch (_: Exception) {
        JSONObject()
      }
      result.onFailure(code, description, data)
    }
  }

  override fun getCardsFlow(options: JSONObject, result: CardOtpBooleanResult) {
    razorpay.getCardsFlow(options, object : CardsFlowCallback {
      override fun isNativeOtpEnabled(enabled: Boolean) {
        result.onResult(enabled)
      }

      override fun otpGenerateResponse(success: Boolean) = Unit

      override fun otpResendResponse(success: Boolean) = Unit

      override fun onOtpSubmitError(hasError: Boolean) = Unit
    })
  }

  override fun getCardOtpData(result: CardOtpBooleanResult) {
    razorpay.getCardOtpData(object : CardsFlowCallback {
      override fun isNativeOtpEnabled(enabled: Boolean) = Unit

      override fun otpGenerateResponse(success: Boolean) {
        result.onResult(success)
      }

      override fun otpResendResponse(success: Boolean) = Unit

      override fun onOtpSubmitError(hasError: Boolean) = Unit
    })
  }

  override fun resendOtp(result: CardOtpBooleanResult) {
    razorpay.otpResend(object : CardsFlowCallback {
      override fun isNativeOtpEnabled(enabled: Boolean) = Unit

      override fun otpGenerateResponse(success: Boolean) = Unit

      override fun otpResendResponse(success: Boolean) {
        result.onResult(success)
      }

      override fun onOtpSubmitError(hasError: Boolean) = Unit
    })
  }

  override fun submitOtp(otp: String, result: CardOtpSubmitResult) {
    val terminalPayment = object : PaymentResult {
      override fun onSuccess(data: PaymentCallbackData) {
        result.onPaymentSuccess(data)
      }

      override fun onFailure(code: Int, description: String?, data: JSONObject) {
        result.onPaymentFailure(code, description, data)
      }
    }
    paymentResult = terminalPayment
    razorpay.installPaymentResultListener(paymentResultListener(terminalPayment))
    razorpay.otpSubmit(otp, object : CardsFlowCallback {
      override fun isNativeOtpEnabled(enabled: Boolean) = Unit

      override fun otpGenerateResponse(success: Boolean) = Unit

      override fun otpResendResponse(success: Boolean) = Unit

      override fun onOtpSubmitError(hasError: Boolean) {
        if (hasError) result.onOtpRejected()
      }
    })
  }

  override fun redirectToBankPage(result: PaymentResult) {
    paymentResult = result
    razorpay.installPaymentResultListener(paymentResultListener(result))
    showPaymentDialog()
    razorpay.redirectToBankPage()
  }

  private fun showPaymentDialog() {
    paymentDialog?.show()
    paymentDialog?.window?.setLayout(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.MATCH_PARENT,
    )
  }

  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    razorpay.onActivityResult(requestCode, resultCode, data)
  }

  override fun release() {
    paymentResult = null
    razorpay.installPaymentResultListener(null)
    paymentDialog?.setOnCancelListener(null)
    paymentDialog?.dismiss()
    paymentWebView?.let { webView ->
      (webView.parent as? ViewGroup)?.removeView(webView)
      webView.stopLoading()
      webView.destroy()
    }
    razorpay.reset()
  }

  companion object {
    fun interactive(activity: Activity, razorpay: PaymentResultForwardingRazorpay): AndroidRazorpaySdk {
      val webView = WebView(activity)
      val dialog = Dialog(activity, android.R.style.Theme_DeviceDefault_Light_NoActionBar).apply {
        setContentView(webView)
      }
      return AndroidRazorpaySdk(activity, razorpay, webView, dialog).also { SDK ->
        razorpay.setWebView(webView)
        dialog.setOnCancelListener {
          razorpay.onBackPressed()
          SDK.paymentResult?.onFailure(
            BaseRazorpay.PAYMENT_CANCELED,
            "Payment cancelled by user.",
            JSONObject(),
          )
        }
      }
    }

    fun nonInteractive(activity: Activity, razorpay: PaymentResultForwardingRazorpay): AndroidRazorpaySdk =
      AndroidRazorpaySdk(activity, razorpay, null, null)
  }
}

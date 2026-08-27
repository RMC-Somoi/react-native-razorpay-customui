package com.sadbytes.razorpaycustomui

import android.app.Activity
import android.content.Intent
import com.facebook.react.bridge.ActivityEventListener
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.LifecycleEventListener
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.module.annotations.ReactModule
import com.sadbytes.razorpaycustomui.assets.AssetOperations
import com.sadbytes.razorpaycustomui.cards.CardOtpOperations
import com.sadbytes.razorpaycustomui.dispatch.OperationDispatcher
import com.sadbytes.razorpaycustomui.dispatch.OperationHandler
import com.sadbytes.razorpaycustomui.dispatch.mergeUniqueOperationHandlers
import com.sadbytes.razorpaycustomui.discovery.AndroidUpiAppDiscovery
import com.sadbytes.razorpaycustomui.discovery.DiscoveryOperations
import com.sadbytes.razorpaycustomui.discovery.MainThreadOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.host.RazorpayCustomUIHostRegistry
import com.sadbytes.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.sadbytes.razorpaycustomui.lifecycle.MainThreadNativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.SettlementTarget
import com.sadbytes.razorpaycustomui.payments.PaymentOperations
import com.sadbytes.razorpaycustomui.recommendations.RecommendationOperations
import com.sadbytes.razorpaycustomui.sdk.AndroidRazorpaySdkFactory
import com.sadbytes.razorpaycustomui.subscriptions.SubscriptionOperations
import com.sadbytes.razorpaycustomui.upi.UpiOperations
import com.sadbytes.razorpaycustomui.upiturbo.UpiTurboOperations
import com.sadbytes.razorpaycustomui.wallets.AndroidCredInstallationChecker
import com.sadbytes.razorpaycustomui.wallets.WalletOperations
import org.json.JSONObject

@ReactModule(name = RazorpayCustomUIModule.NAME)
class RazorpayCustomUIModule(reactContext: ReactApplicationContext) :
  NativeRazorpayCustomUISpec(reactContext), LifecycleEventListener, ActivityEventListener {

  private val sdkOwner = RazorpaySdkOwner(
    { reactApplicationContext.getCurrentActivity() },
    AndroidRazorpaySdkFactory(),
  )
  private val interactiveOperations = InteractiveOperationCoordinator(
    sdkOwner::releaseInteractiveSdk,
  )
  private val timeoutScheduler = MainThreadNativeOperationTimeoutScheduler()
  private val hostAdapters = RazorpayCustomUIHostRegistry.createAdapters(
    reactApplicationContext.applicationContext,
  )
  private val upiTurboOperations = UpiTurboOperations(
    hostAdapters.upiTurbo,
    timeoutScheduler,
    interactiveOperations = interactiveOperations,
  )
  private val walletOperations = WalletOperations(
    AndroidCredInstallationChecker(reactApplicationContext.applicationContext),
    hostAdapters.amazonPay,
    timeoutScheduler,
    interactiveOperations = interactiveOperations,
  )
  private val dispatcher = OperationDispatcher(
    mergeUniqueOperationHandlers(
      mapOf(
        OPERATION_SDK_VERSIONS to OperationHandler { _, settlement ->
          settlement.resolve(
            """{"android":"${BuildConfig.RAZORPAY_CUSTOM_UI_SDK_VERSION}","ios":null}""",
          )
        },
      ),
      DiscoveryOperations(
        sdkOwner,
        AndroidUpiAppDiscovery(reactApplicationContext.applicationContext),
        MainThreadOperationTimeoutScheduler(),
      ).handlers(),
      PaymentOperations(
        sdkOwner,
        interactiveOperations,
      ).handlers(),
      CardOtpOperations(
        sdkOwner,
        interactiveOperations,
        timeoutScheduler,
      ).handlers(),
      UpiOperations(
        sdkOwner,
        timeoutScheduler,
      ).handlers(),
      RecommendationOperations(
        sdkOwner,
        timeoutScheduler,
      ).handlers(),
      SubscriptionOperations(
        sdkOwner,
        timeoutScheduler,
      ).handlers(),
      AssetOperations(
        sdkOwner,
      ).handlers(),
      walletOperations.handlers(),
      upiTurboOperations.handlers(),
    ),
  )

  init {
    reactContext.addLifecycleEventListener(this)
    reactContext.addActivityEventListener(this)
    attachCurrentActivity()
  }

  override fun invoke(operation: String, payloadJson: String, promise: Promise) {
    reactApplicationContext.runOnUiQueueThread {
      dispatcher.dispatch(operation, payloadJson, PromiseSettlementTarget(promise))
    }
  }

  override fun onHostResume() {
    attachCurrentActivity()
  }

  override fun onHostPause() = Unit

  override fun onHostDestroy() {
    try {
      try {
        try {
          walletOperations.onHostDestroyed()
        } finally {
          upiTurboOperations.onHostDestroyed()
        }
      } finally {
        interactiveOperations.onHostDestroyed()
      }
    } finally {
      sdkOwner.onHostDestroyed()
    }
  }

  override fun onActivityResult(
    activity: Activity,
    requestCode: Int,
    resultCode: Int,
    data: Intent?,
  ) {
    try {
      sdkOwner.onActivityResult(requestCode, resultCode, data)
    } finally {
      walletOperations.onActivityResult(activity, requestCode, resultCode, data)
      upiTurboOperations.onActivityResult(activity, requestCode, resultCode, data)
    }
  }

  override fun onNewIntent(intent: Intent) = Unit

  override fun invalidate() {
    try {
      reactApplicationContext.removeLifecycleEventListener(this)
      reactApplicationContext.removeActivityEventListener(this)
      try {
        try {
          walletOperations.invalidate()
        } finally {
          upiTurboOperations.invalidate()
        }
      } finally {
        interactiveOperations.invalidate()
      }
    } finally {
      try {
        sdkOwner.invalidate()
      } finally {
        super.invalidate()
      }
    }
  }

  private fun attachCurrentActivity() {
    val activity = reactApplicationContext.getCurrentActivity() ?: return
    walletOperations.onHostResumed(activity)
    upiTurboOperations.onHostResumed(activity)
  }

  companion object {
    const val NAME = NativeRazorpayCustomUISpec.NAME
    private const val OPERATION_SDK_VERSIONS = "sdk.getVersions.v1"
  }
}

private class PromiseSettlementTarget(
  private val promise: Promise,
) : SettlementTarget {
  override fun resolve(value: String) {
    promise.resolve(value)
  }

  override fun reject(error: NativeError) {
    val details = error.details
    if (details == null) {
      promise.reject(error.code, error.message)
    } else {
      promise.reject(error.code, error.message, Arguments.makeNativeMap(details.toMap()))
    }
  }
}

private fun JSONObject.toMap(): Map<String, Any?> = buildMap {
  keys().forEach { key -> put(key, opt(key).toBridgeValue()) }
}

private fun Any?.toBridgeValue(): Any? = when (this) {
  JSONObject.NULL -> null
  is JSONObject -> toMap()
  is org.json.JSONArray -> (0 until length()).map { opt(it).toBridgeValue() }
  else -> this
}

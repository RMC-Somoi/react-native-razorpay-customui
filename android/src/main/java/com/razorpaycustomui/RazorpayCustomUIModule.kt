package com.razorpaycustomui

import com.facebook.react.bridge.LifecycleEventListener
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.module.annotations.ReactModule
import com.razorpaycustomui.dispatch.OperationDispatcher
import com.razorpaycustomui.dispatch.OperationHandler
import com.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.razorpaycustomui.lifecycle.NativeError
import com.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.razorpaycustomui.lifecycle.SettlementTarget
import com.razorpaycustomui.sdk.AndroidRazorpaySdkFactory

@ReactModule(name = RazorpayCustomUIModule.NAME)
class RazorpayCustomUIModule(reactContext: ReactApplicationContext) :
  NativeRazorpayCustomUISpec(reactContext), LifecycleEventListener {

  private val sdkOwner = RazorpaySdkOwner(
    { reactApplicationContext.getCurrentActivity() },
    AndroidRazorpaySdkFactory(),
  )
  private val interactiveOperations = InteractiveOperationCoordinator()
  private val dispatcher = OperationDispatcher(
    mapOf(
      OPERATION_SDK_VERSIONS to OperationHandler { _, settlement ->
        settlement.resolve("""{"android":"$ANDROID_SDK_VERSION","ios":null}""")
      },
    ),
  )

  init {
    reactContext.addLifecycleEventListener(this)
  }

  override fun invoke(operation: String, payloadJson: String, promise: Promise) {
    dispatcher.dispatch(operation, payloadJson, PromiseSettlementTarget(promise))
  }

  override fun onHostResume() = Unit

  override fun onHostPause() = Unit

  override fun onHostDestroy() {
    try {
      interactiveOperations.onHostDestroyed()
    } finally {
      sdkOwner.onHostDestroyed()
    }
  }

  override fun invalidate() {
    try {
      reactApplicationContext.removeLifecycleEventListener(this)
      interactiveOperations.invalidate()
    } finally {
      try {
        sdkOwner.invalidate()
      } finally {
        super.invalidate()
      }
    }
  }

  companion object {
    const val NAME = NativeRazorpayCustomUISpec.NAME
    private const val ANDROID_SDK_VERSION = "3.10.15"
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
    promise.reject(error.code, error.message)
  }
}

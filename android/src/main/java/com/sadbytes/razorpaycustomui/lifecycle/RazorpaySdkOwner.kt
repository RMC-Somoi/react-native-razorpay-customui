package com.sadbytes.razorpaycustomui.lifecycle

import android.app.Activity
import android.content.Intent
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdkFactory
import java.util.IdentityHashMap

class RazorpaySdkOwner(
  private val currentActivity: () -> Activity?,
  private val sdkFactory: RazorpaySdkFactory,
) {
  private var activity: Activity? = null
  private var sdk: RazorpaySdk? = null
  private val nonInteractiveSdks = IdentityHashMap<RazorpaySdk, Unit>()
  private var invalidated = false

  @Synchronized
  fun acquireNonInteractive(keyId: String): RazorpaySdk {
    val host = requireActiveActivity()
    return sdkFactory.createNonInteractive(host, keyId).also {
      nonInteractiveSdks[it] = Unit
    }
  }

  @Synchronized
  fun acquire(keyId: String): RazorpaySdk {
    val host = requireActiveActivity()

    val owned = sdk
    if (owned != null && activity === host) {
      owned.changeKeyId(keyId)
      return owned
    }

    releaseOwnedSdk()
    return sdkFactory.create(host, keyId).also {
      activity = host
      sdk = it
    }
  }

  @Synchronized
  fun invalidate() {
    invalidated = true
    releaseOwnedSdk()
    releaseAllNonInteractiveSdks()
  }

  @Synchronized
  fun onHostDestroyed() {
    releaseOwnedSdk()
    releaseAllNonInteractiveSdks()
  }

  @Synchronized
  fun releaseInteractiveSdk() {
    releaseOwnedSdk()
  }

  @Synchronized
  fun releaseNonInteractiveSdk(sdk: RazorpaySdk) {
    if (nonInteractiveSdks.remove(sdk) == null) return
    releaseSdkSafely(sdk)
  }

  @Synchronized
  fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    sdk?.onActivityResult(requestCode, resultCode, data)
  }

  private fun releaseOwnedSdk() {
    val owned = sdk
    sdk = null
    activity = null
    owned?.let(::releaseSdkSafely)
  }

  private fun releaseAllNonInteractiveSdks() {
    val owned = nonInteractiveSdks.keys.toList()
    nonInteractiveSdks.clear()
    owned.forEach(::releaseSdkSafely)
  }

  private fun releaseSdkSafely(sdk: RazorpaySdk) {
    try {
      sdk.release()
    } catch (_: Exception) {
      // Ownership is still dropped if the SDK's best-effort reset fails.
    }
  }

  private fun requireActiveActivity(): Activity {
    val host = currentActivity()
    if (invalidated || host == null || host.isFinishing || host.isDestroyed) {
      releaseOwnedSdk()
      releaseAllNonInteractiveSdks()
      throw NativeOperationException(
        NativeError(
          code = "E_UNAVAILABLE",
          message = "An active Android Activity is required.",
        ),
      )
    }
    return host
  }
}

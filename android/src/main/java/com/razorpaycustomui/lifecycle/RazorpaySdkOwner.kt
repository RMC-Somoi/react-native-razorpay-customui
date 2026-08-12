package com.razorpaycustomui.lifecycle

import android.app.Activity
import com.razorpaycustomui.sdk.RazorpaySdk
import com.razorpaycustomui.sdk.RazorpaySdkFactory

class RazorpaySdkOwner(
  private val currentActivity: () -> Activity?,
  private val sdkFactory: RazorpaySdkFactory,
) {
  private var activity: Activity? = null
  private var sdk: RazorpaySdk? = null
  private var invalidated = false

  @Synchronized
  fun acquire(keyId: String): RazorpaySdk {
    val host = currentActivity()
    if (invalidated || host == null || host.isFinishing || host.isDestroyed) {
      releaseOwnedSdk()
      throw NativeOperationException(
        NativeError(
          code = "E_UNAVAILABLE",
          message = "An active Android Activity is required.",
        ),
      )
    }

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
  }

  @Synchronized
  fun onHostDestroyed() {
    releaseOwnedSdk()
  }

  private fun releaseOwnedSdk() {
    val owned = sdk
    sdk = null
    activity = null
    try {
      owned?.release()
    } catch (_: Exception) {
      // References must still be dropped if the SDK's best-effort reset fails.
    }
  }
}

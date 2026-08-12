package com.razorpaycustomui.sdk

import android.app.Activity
import com.razorpay.Razorpay

interface RazorpaySdk {
  fun changeKeyId(keyId: String)

  fun release()
}

fun interface RazorpaySdkFactory {
  fun create(activity: Activity, keyId: String): RazorpaySdk
}

class AndroidRazorpaySdkFactory : RazorpaySdkFactory {
  override fun create(activity: Activity, keyId: String): RazorpaySdk =
    AndroidRazorpaySdk(Razorpay(activity, keyId))
}

private class AndroidRazorpaySdk(
  private val razorpay: Razorpay,
) : RazorpaySdk {
  override fun changeKeyId(keyId: String) {
    razorpay.changeApiKey(keyId)
  }

  override fun release() {
    razorpay.reset()
  }
}

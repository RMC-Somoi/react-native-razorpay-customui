package com.razorpaycustomui

import com.facebook.react.bridge.ReactApplicationContext

class RazorpayCustomuiModule(reactContext: ReactApplicationContext) :
  NativeRazorpayCustomuiSpec(reactContext) {

  override fun multiply(a: Double, b: Double): Double {
    return a * b
  }

  companion object {
    const val NAME = NativeRazorpayCustomuiSpec.NAME
  }
}

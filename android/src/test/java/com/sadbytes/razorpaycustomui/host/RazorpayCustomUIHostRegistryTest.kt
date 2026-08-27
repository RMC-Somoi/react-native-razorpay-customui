package com.sadbytes.razorpaycustomui.host

import android.content.Context
import org.junit.Assert.assertSame
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito.mock

class RazorpayCustomUIHostRegistryTest {
  @Test
  fun `registry snapshots adapters so replacement does not disturb active bridge`() {
    val context = mock(Context::class.java)
    val firstAmazon = EmptyAmazonPayAdapter()
    val firstTurbo = EmptyUpiTurboAdapter()
    val secondAmazon = EmptyAmazonPayAdapter()
    val secondTurbo = EmptyUpiTurboAdapter()

    try {
      RazorpayCustomUIHostRegistry.register(
        RazorpayCustomUIHostAdapterFactory { NativeHostAdapters(firstAmazon, firstTurbo) },
      )
      val firstSnapshot = RazorpayCustomUIHostRegistry.createAdapters(context)
      RazorpayCustomUIHostRegistry.register(
        RazorpayCustomUIHostAdapterFactory { NativeHostAdapters(secondAmazon, secondTurbo) },
      )
      val secondSnapshot = RazorpayCustomUIHostRegistry.createAdapters(context)

      assertSame(firstAmazon, firstSnapshot.amazonPay)
      assertSame(firstTurbo, firstSnapshot.upiTurbo)
      assertSame(secondAmazon, secondSnapshot.amazonPay)
      assertSame(secondTurbo, secondSnapshot.upiTurbo)
    } finally {
      RazorpayCustomUIHostRegistry.clear()
    }
  }

  @Test
  fun `missing registration returns empty adapters`() {
    RazorpayCustomUIHostRegistry.clear()

    val adapters = RazorpayCustomUIHostRegistry.createAdapters(mock(Context::class.java))

    assertNull(adapters.amazonPay)
    assertNull(adapters.upiTurbo)
  }
}

private class EmptyAmazonPayAdapter : AmazonPayHostAdapter {
  override fun pay(options: org.json.JSONObject, callback: NativePaymentResultCallback) = Unit
}

private class EmptyUpiTurboAdapter : UpiTurboHostAdapter {
  override fun initialize(
    token: String,
    options: org.json.JSONObject,
    callback: NativeJsonResultCallback,
  ) = Unit

  override fun updateSession(token: String, callback: NativeJsonResultCallback) = Unit

  override fun accounts(
    action: String,
    options: org.json.JSONObject,
    callback: NativeJsonResultCallback,
  ) = Unit

  override fun balance(
    action: String,
    options: org.json.JSONObject,
    callback: NativeJsonResultCallback,
  ) = Unit

  override fun pin(
    action: String,
    options: org.json.JSONObject,
    callback: NativeJsonResultCallback,
  ) = Unit

  override fun tpv(
    action: String,
    options: org.json.JSONObject,
    callback: NativeJsonResultCallback,
  ) = Unit

  override fun mandates(
    action: String,
    options: org.json.JSONObject,
    callback: NativeJsonResultCallback,
  ) = Unit

  override fun submitPayment(
    options: org.json.JSONObject,
    callback: NativePaymentResultCallback,
  ) = Unit

  override fun clear(callback: NativeJsonResultCallback) = Unit

  override fun destroy() = Unit
}

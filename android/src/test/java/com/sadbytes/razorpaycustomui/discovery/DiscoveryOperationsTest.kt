package com.sadbytes.razorpaycustomui.discovery

import android.app.Activity
import com.sadbytes.razorpaycustomui.dispatch.OperationDispatcher
import com.sadbytes.razorpaycustomui.dispatch.RecordingTarget
import com.sadbytes.razorpaycustomui.dispatch.StrictJsonObjectParser
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.TimeoutCancellation
import com.sadbytes.razorpaycustomui.sdk.CardValidationResult
import com.sadbytes.razorpaycustomui.sdk.PaymentMethodsResult
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdkFactory
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class DiscoveryOperationsTest {
  @Test
  fun `payment methods pass options without key and preserve unknown fields`() {
    val SDK = FakeDiscoverySdk().apply {
      methodsJson = """{"card":true,"new_method":{"enabled":true}}"""
    }
    val target = dispatch(
      DiscoveryOperations.OPERATION_PAYMENT_METHODS,
      """{"keyId":"rzp_test_key","currency":"INR"}""",
      SDK,
    )

    assertEquals("INR", SDK.paymentOptions?.getString("currency"))
    assertEquals(false, SDK.paymentOptions?.has("keyId"))
    val methods = JSONObject(target.value!!)
    assertEquals(true, methods.getBoolean("card"))
    assertEquals(true, methods.getJSONObject("new_method").getBoolean("enabled"))
    assertEquals(1, SDK.releaseCount)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `synchronous payment callback defers release until the SDK method returns`() {
    val SDK = FakeDiscoverySdk().apply {
      assertReleaseDeferredAfterCallback = true
    }

    val target = dispatch(
      DiscoveryOperations.OPERATION_PAYMENT_METHODS,
      """{"keyId":"rzp_test_key"}""",
      SDK,
    )

    assertEquals("{}", target.value)
    assertNull(target.error)
    assertEquals(1, SDK.releaseCount)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `payment methods accept a maximum-size SDK response`() {
    val SDK = FakeDiscoverySdk().apply {
      methodsJson = jsonObjectWithLength(StrictJsonObjectParser.MAX_SOURCE_LENGTH)
    }

    val target = dispatch(
      DiscoveryOperations.OPERATION_PAYMENT_METHODS,
      """{"keyId":"rzp_test_key"}""",
      SDK,
    )

    assertEquals(StrictJsonObjectParser.MAX_SOURCE_LENGTH, target.value?.length)
    assertNull(target.error)
    assertEquals(1, SDK.releaseCount)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `payment methods map oversized SDK responses to SDK failure`() {
    val SDK = FakeDiscoverySdk().apply {
      methodsJson = jsonObjectWithLength(StrictJsonObjectParser.MAX_SOURCE_LENGTH + 1)
    }

    val target = dispatch(
      DiscoveryOperations.OPERATION_PAYMENT_METHODS,
      """{"keyId":"rzp_test_key"}""",
      SDK,
    )

    assertEquals("E_SDK", target.error?.code)
    assertNull(target.value)
    assertEquals(1, SDK.releaseCount)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `payment methods map deeply nested SDK responses to SDK failure`() {
    val SDK = FakeDiscoverySdk().apply {
      methodsJson = nestedArrayPayload(10_000)
    }

    val target = dispatch(
      DiscoveryOperations.OPERATION_PAYMENT_METHODS,
      """{"keyId":"rzp_test_key"}""",
      SDK,
    )

    assertEquals("E_SDK", target.error?.code)
    assertNull(target.value)
    assertEquals(1, SDK.releaseCount)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `UPI discovery selects recurring API and returns exact ApplicationDetails fields`() {
    val upi = FakeUpiDiscovery(
      listOf(
        NativeUpiApp(
          appName = "PhonePe",
          packageName = "com.phonepe.app",
          iconBase64 = "AAAA",
          appLogo = "https://cdn.example/phonepe.png",
        ),
      ),
    )
    val target = dispatch(
      DiscoveryOperations.OPERATION_UPI_APPS,
      """{"keyId":"rzp_test_key","recurring":true}""",
      FakeDiscoverySdk(),
      upi,
    )

    assertEquals(true, upi.lastRecurring)
    val app = JSONArray(target.value!!).getJSONObject(0)
    assertEquals("PhonePe", app.getString("appName"))
    assertEquals("com.phonepe.app", app.getString("packageName"))
    assertEquals("AAAA", app.getString("iconBase64"))
    assertEquals("https://cdn.example/phonepe.png", app.getString("appLogo"))
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `card validation returns available network metadata and releases SDK`() {
    val SDK = FakeDiscoverySdk().apply {
      cardValidation = CardValidationResult(true, "visa", 16)
    }
    val target = dispatch(
      DiscoveryOperations.OPERATION_CARD_VALIDATION,
      """{"keyId":"rzp_test_key","cardNumber":"4111111111111111"}""",
      SDK,
    )

    val validation = JSONObject(target.value!!)
    assertEquals(true, validation.getBoolean("isValid"))
    assertEquals("visa", validation.getString("network"))
    assertEquals(16, validation.getInt("expectedLength"))
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `async SDK calls time out once and ignore late callbacks`() {
    val scheduler = FakeTimeoutScheduler()
    val SDK = FakeDiscoverySdk().apply { holdPaymentCallback = true }
    val target = dispatch(
      DiscoveryOperations.OPERATION_PAYMENT_METHODS,
      """{"keyId":"rzp_test_key"}""",
      SDK,
      scheduler = scheduler,
    )

    scheduler.fire()
    SDK.paymentResult?.onSuccess("{}")

    assertEquals("E_SDK", target.error?.code)
    assertNull(target.value)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `host destruction rejects pending payment methods and fences late callback`() {
    val (owner, SDK, target) = pendingPaymentMethods()

    owner.onHostDestroyed()

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertNull(target.value)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)

    SDK.paymentResult?.onSuccess("{}")

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertNull(target.value)
    assertEquals(1, SDK.releaseCount)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `invalidation rejects pending payment methods and fences late callback`() {
    val (owner, SDK, target) = pendingPaymentMethods()

    owner.invalidate()

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertNull(target.value)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)

    SDK.paymentResult?.onSuccess("{}")

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertNull(target.value)
    assertEquals(1, SDK.releaseCount)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `normal payment callback unregisters SDK before host destruction`() {
    val (owner, SDK, target) = pendingPaymentMethods()

    SDK.paymentResult?.onSuccess("{}")
    assertEquals(1, SDK.releaseCount)
    assertEquals(1, target.settlementCount)

    owner.onHostDestroyed()

    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `invalid operation fields reject without touching SDK`() {
    val SDK = FakeDiscoverySdk()
    val target = dispatch(
      DiscoveryOperations.OPERATION_CARD_VALIDATION,
      """{"keyId":"rzp_test_key","cardNumber":""}""",
      SDK,
    )

    assertEquals("E_INVALID_ARGUMENT", target.error?.code)
    assertEquals(0, SDK.validateCalls)
    assertEquals(1, target.settlementCount)
  }

  private fun dispatch(
    operation: String,
    payload: String,
    SDK: FakeDiscoverySdk,
    upi: FakeUpiDiscovery = FakeUpiDiscovery(emptyList()),
    scheduler: FakeTimeoutScheduler = FakeTimeoutScheduler(),
  ): RecordingTarget {
    val activity = mock(Activity::class.java).also {
      `when`(it.isFinishing).thenReturn(false)
      `when`(it.isDestroyed).thenReturn(false)
    }
    val owner = RazorpaySdkOwner(
      currentActivity = { activity },
      sdkFactory = RazorpaySdkFactory { _, _ -> SDK },
    )
    val target = RecordingTarget()
    OperationDispatcher(
      DiscoveryOperations(owner, upi, scheduler).handlers(),
    ).dispatch(operation, payload, target)
    return target
  }

  private fun pendingPaymentMethods(): Triple<RazorpaySdkOwner, FakeDiscoverySdk, RecordingTarget> {
    val activity = mock(Activity::class.java).also {
      `when`(it.isFinishing).thenReturn(false)
      `when`(it.isDestroyed).thenReturn(false)
    }
    val SDK = FakeDiscoverySdk().apply { holdPaymentCallback = true }
    val owner = RazorpaySdkOwner(
      currentActivity = { activity },
      sdkFactory = RazorpaySdkFactory { _, _ -> SDK },
    )
    val target = RecordingTarget()
    OperationDispatcher(
      DiscoveryOperations(owner, FakeUpiDiscovery(emptyList()), FakeTimeoutScheduler()).handlers(),
    ).dispatch(
      DiscoveryOperations.OPERATION_PAYMENT_METHODS,
      """{"keyId":"rzp_test_key"}""",
      target,
    )
    return Triple(owner, SDK, target)
  }

  private fun jsonObjectWithLength(length: Int): String {
    val prefix = "{\"padding\":\""
    val suffix = "\"}"
    return prefix + "a".repeat(length - prefix.length - suffix.length) + suffix
  }

  private fun nestedArrayPayload(containerDepth: Int): String {
    val arrayDepth = containerDepth - 1
    return "{\"value\":" + "[".repeat(arrayDepth) + "null" + "]".repeat(arrayDepth) + "}"
  }
}

private class FakeDiscoverySdk : RazorpaySdk {
  var methodsJson = "{}"
  var paymentOptions: JSONObject? = null
  var paymentResult: PaymentMethodsResult? = null
  var holdPaymentCallback = false
  var assertReleaseDeferredAfterCallback = false
  var cardValidation = CardValidationResult(false, null, null)
  var validateCalls = 0
  var releaseCount = 0

  override fun changeKeyId(keyId: String) = Unit

  override fun getPaymentMethods(options: JSONObject?, result: PaymentMethodsResult) {
    paymentOptions = options
    paymentResult = result
    if (!holdPaymentCallback) {
      result.onSuccess(methodsJson)
      if (assertReleaseDeferredAfterCallback) assertEquals(0, releaseCount)
    }
  }

  override fun validateCard(cardNumber: String): CardValidationResult {
    validateCalls += 1
    return cardValidation
  }

  override fun release() {
    releaseCount += 1
  }
}

private class FakeUpiDiscovery(
  private val apps: List<NativeUpiApp>,
) : UpiAppDiscovery {
  var lastRecurring: Boolean? = null

  override fun getApps(recurring: Boolean, callback: (List<NativeUpiApp>) -> Unit) {
    lastRecurring = recurring
    callback(apps)
  }
}

private class FakeTimeoutScheduler : NativeOperationTimeoutScheduler {
  private var action: (() -> Unit)? = null

  override fun schedule(delayMillis: Long, action: () -> Unit): TimeoutCancellation {
    this.action = action
    return TimeoutCancellation { this.action = null }
  }

  fun fire() {
    action?.invoke()
  }
}

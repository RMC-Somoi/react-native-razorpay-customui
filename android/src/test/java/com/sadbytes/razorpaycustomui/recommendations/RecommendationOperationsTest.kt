package com.sadbytes.razorpaycustomui.recommendations

import android.app.Activity
import com.sadbytes.razorpaycustomui.dispatch.OperationDispatcher
import com.sadbytes.razorpaycustomui.dispatch.RecordingTarget
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.TimeoutCancellation
import com.sadbytes.razorpaycustomui.sdk.CardValidationResult
import com.sadbytes.razorpaycustomui.sdk.JsonObjectResult
import com.sadbytes.razorpaycustomui.sdk.PaymentMethodsResult
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdkFactory
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class RecommendationOperationsTest {
  @Test
  fun `recommendations pass options and return exact data envelope`() {
    val SDK = FakeRecommendationSdk().apply {
      response = JSONObject("""{"instrument":"upi","rank":1}""")
    }
    val target = dispatch(
      """{"keyId":"rzp_test_key","options":{"amount":50000,"currency":"INR"}}""",
      SDK,
    )

    assertEquals(50000, SDK.options?.getInt("amount"))
    val value = JSONObject(target.value!!)
    assertEquals("upi", value.getJSONObject("data").getString("instrument"))
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `recommendation timeout settles once and releases SDK`() {
    val scheduler = FakeTimeoutScheduler()
    val SDK = FakeRecommendationSdk().apply { hold = true }
    val target = dispatch("""{"keyId":"rzp_test_key","options":{}}""", SDK, scheduler)

    scheduler.fire()
    SDK.result?.onSuccess(JSONObject("""{"late":true}"""))

    assertEquals("E_SDK", target.error?.code)
    assertNull(target.value)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `recommendations require options object`() {
    listOf(
      """{"keyId":"rzp_test_key"}""",
      """{"keyId":"rzp_test_key","options":"not-object"}""",
    ).forEach { payload ->
      val SDK = FakeRecommendationSdk()
      val target = dispatch(payload, SDK)

      assertEquals("E_INVALID_ARGUMENT", target.error?.code)
      assertNull(target.value)
      assertNull(SDK.options)
      assertEquals(0, SDK.releaseCount)
    }
  }

  private fun dispatch(
    payload: String,
    SDK: FakeRecommendationSdk,
    scheduler: FakeTimeoutScheduler = FakeTimeoutScheduler(),
  ): RecordingTarget {
    val activity = mock(Activity::class.java).also {
      `when`(it.isFinishing).thenReturn(false)
      `when`(it.isDestroyed).thenReturn(false)
    }
    val owner = RazorpaySdkOwner({ activity }, RazorpaySdkFactory { _, _ -> SDK })
    val target = RecordingTarget()
    OperationDispatcher(RecommendationOperations(owner, scheduler).handlers())
      .dispatch(RecommendationOperations.OPERATION_GET_RECOMMENDATIONS, payload, target)
    return target
  }
}

private class FakeRecommendationSdk : RazorpaySdk {
  var options: JSONObject? = null
  var response = JSONObject()
  var result: JsonObjectResult? = null
  var hold = false
  var releaseCount = 0

  override fun changeKeyId(keyId: String) = Unit

  override fun getPaymentMethods(options: JSONObject?, result: PaymentMethodsResult) = Unit

  override fun validateCard(cardNumber: String): CardValidationResult =
    CardValidationResult(false, null, null)

  override fun getRecommendedInstruments(options: JSONObject, result: JsonObjectResult) {
    this.options = options
    this.result = result
    if (!hold) result.onSuccess(response)
  }

  override fun release() {
    releaseCount += 1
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

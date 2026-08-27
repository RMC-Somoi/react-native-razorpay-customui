package com.sadbytes.razorpaycustomui.subscriptions

import android.app.Activity
import com.sadbytes.razorpaycustomui.dispatch.OperationDispatcher
import com.sadbytes.razorpaycustomui.dispatch.RecordingTarget
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.TimeoutCancellation
import com.sadbytes.razorpaycustomui.sdk.CardValidationResult
import com.sadbytes.razorpaycustomui.sdk.PaymentMethodsResult
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdkFactory
import com.sadbytes.razorpaycustomui.sdk.SubscriptionAmountResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class SubscriptionOperationsTest {
  @Test
  fun `subscription amount returns amount as string`() {
    val SDK = FakeSubscriptionSdk().apply { amount = 1234567890123L }
    val target = dispatch("""{"keyId":"rzp_test_key","subscriptionId":"sub_123"}""", SDK)

    val value = JSONObject(target.value!!)
    assertEquals("1234567890123", value.getString("amount"))
    assertEquals("sub_123", SDK.subscriptionId)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `subscription amount timeout ignores late callback`() {
    val scheduler = FakeTimeoutScheduler()
    val SDK = FakeSubscriptionSdk().apply { hold = true }
    val target = dispatch("""{"keyId":"rzp_test_key","subscriptionId":"sub_123"}""", SDK, scheduler)

    scheduler.fire()
    SDK.result?.onSuccess(10L)

    assertEquals("E_SDK", target.error?.code)
    assertNull(target.value)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `subscription amount rejects options payload on Android`() {
    val SDK = FakeSubscriptionSdk()
    val target = dispatch(
      """{"keyId":"rzp_test_key","options":{"subscription_id":"sub_123"}}""",
      SDK,
    )

    assertEquals("E_INVALID_ARGUMENT", target.error?.code)
    assertNull(target.value)
    assertNull(SDK.subscriptionId)
    assertEquals(0, SDK.releaseCount)
  }

  private fun dispatch(
    payload: String,
    SDK: FakeSubscriptionSdk,
    scheduler: FakeTimeoutScheduler = FakeTimeoutScheduler(),
  ): RecordingTarget {
    val activity = mock(Activity::class.java).also {
      `when`(it.isFinishing).thenReturn(false)
      `when`(it.isDestroyed).thenReturn(false)
    }
    val owner = RazorpaySdkOwner({ activity }, RazorpaySdkFactory { _, _ -> SDK })
    val target = RecordingTarget()
    OperationDispatcher(SubscriptionOperations(owner, scheduler).handlers())
      .dispatch(SubscriptionOperations.OPERATION_GET_AMOUNT, payload, target)
    return target
  }
}

private class FakeSubscriptionSdk : RazorpaySdk {
  var subscriptionId: String? = null
  var amount = 0L
  var result: SubscriptionAmountResult? = null
  var hold = false
  var releaseCount = 0

  override fun changeKeyId(keyId: String) = Unit

  override fun getPaymentMethods(options: JSONObject?, result: PaymentMethodsResult) = Unit

  override fun validateCard(cardNumber: String): CardValidationResult =
    CardValidationResult(false, null, null)

  override fun getSubscriptionAmount(subscriptionId: String, result: SubscriptionAmountResult) {
    this.subscriptionId = subscriptionId
    this.result = result
    if (!hold) result.onSuccess(amount)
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

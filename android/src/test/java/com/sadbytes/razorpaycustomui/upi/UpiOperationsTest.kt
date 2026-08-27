package com.sadbytes.razorpaycustomui.upi

import android.app.Activity
import com.sadbytes.razorpaycustomui.dispatch.OperationDispatcher
import com.sadbytes.razorpaycustomui.dispatch.RecordingTarget
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.TimeoutCancellation
import com.sadbytes.razorpaycustomui.sdk.BooleanResult
import com.sadbytes.razorpaycustomui.sdk.CardValidationResult
import com.sadbytes.razorpaycustomui.sdk.PaymentMethodsResult
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdkFactory
import com.sadbytes.razorpaycustomui.sdk.VpaValidationResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class UpiOperationsTest {
  @Test
  fun `validate VPA returns only non-identifying status data and releases SDK`() {
    val SDK = FakeUpiSdk().apply {
      vpaResponse = JSONObject("""{"success":true,"name":"A Customer","vpa":"redacted@upi"}""")
    }
    val target = dispatch(
      UpiOperations.OPERATION_VALIDATE_VPA,
      """{"keyId":"rzp_test_key","vpa":"customer@upi"}""",
      SDK,
    )

    val value = JSONObject(target.value!!)
    assertEquals(true, value.getBoolean("isValid"))
    assertEquals(true, value.getJSONObject("data").getBoolean("success"))
    assertEquals(1, value.getJSONObject("data").length())
    assertEquals(false, target.value!!.contains("A Customer"))
    assertEquals(false, target.value!!.contains("redacted@upi"))
    assertEquals("customer@upi", SDK.vpa)
    assertEquals(1, SDK.releaseCount)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `validate VPA failure is redacted and exactly once after late success`() {
    val scheduler = FakeNativeTimeoutScheduler()
    val SDK = FakeUpiSdk().apply { holdVpa = true }
    val target = dispatch(
      UpiOperations.OPERATION_VALIDATE_VPA,
      """{"keyId":"rzp_test_key","vpa":"customer@upi"}""",
      SDK,
      scheduler,
    )

    scheduler.fire()
    SDK.vpaResult?.onSuccess(JSONObject("""{"success":true,"vpa":"customer@upi"}"""))

    assertEquals("E_SDK", target.error?.code)
    assertNull(target.error?.details)
    assertNull(target.value)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `validate VPA rejects SDK response without explicit success boolean`() {
    val SDK = FakeUpiSdk().apply {
      vpaResponse = JSONObject("""{"valid":true,"vpa":"customer@upi"}""")
    }
    val target = dispatch(
      UpiOperations.OPERATION_VALIDATE_VPA,
      """{"keyId":"rzp_test_key","vpa":"customer@upi"}""",
      SDK,
    )

    assertEquals("E_SDK", target.error?.code)
    assertNull(target.value)
    assertEquals(1, SDK.releaseCount)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `GPay registration returns exact boolean envelope`() {
    val SDK = FakeUpiSdk().apply { gpayRegistered = true }
    val target = dispatch(
      UpiOperations.OPERATION_IS_USER_REGISTERED_ON_GPAY,
      """{"keyId":"rzp_test_key","mobileNumber":"9999999999"}""",
      SDK,
    )

    val value = JSONObject(target.value!!)
    assertEquals(true, value.getBoolean("isRegistered"))
    assertEquals("9999999999", SDK.mobileNumber)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `invalid VPA payload rejects before SDK call`() {
    val SDK = FakeUpiSdk()
    val target = dispatch(
      UpiOperations.OPERATION_VALIDATE_VPA,
      """{"keyId":"rzp_test_key","vpa":""}""",
      SDK,
    )

    assertEquals("E_INVALID_ARGUMENT", target.error?.code)
    assertEquals(0, SDK.validateVpaCalls)
  }

  private fun dispatch(
    operation: String,
    payload: String,
    SDK: FakeUpiSdk,
    scheduler: FakeNativeTimeoutScheduler = FakeNativeTimeoutScheduler(),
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
    OperationDispatcher(UpiOperations(owner, scheduler).handlers()).dispatch(operation, payload, target)
    return target
  }
}

private class FakeUpiSdk : RazorpaySdk {
  var vpa: String? = null
  var mobileNumber: String? = null
  var vpaResponse = JSONObject("""{"success":false}""")
  var vpaResult: VpaValidationResult? = null
  var holdVpa = false
  var gpayRegistered = false
  var validateVpaCalls = 0
  var releaseCount = 0

  override fun changeKeyId(keyId: String) = Unit

  override fun getPaymentMethods(options: JSONObject?, result: PaymentMethodsResult) = Unit

  override fun validateCard(cardNumber: String): CardValidationResult =
    CardValidationResult(false, null, null)

  override fun validateVpa(vpa: String, result: VpaValidationResult) {
    validateVpaCalls += 1
    this.vpa = vpa
    vpaResult = result
    if (!holdVpa) result.onSuccess(vpaResponse)
  }

  override fun isUserRegisteredOnGPay(mobileNumber: String, result: BooleanResult) {
    this.mobileNumber = mobileNumber
    result.onResult(gpayRegistered)
  }

  override fun release() {
    releaseCount += 1
  }
}

private class FakeNativeTimeoutScheduler : NativeOperationTimeoutScheduler {
  private var action: (() -> Unit)? = null

  override fun schedule(delayMillis: Long, action: () -> Unit): TimeoutCancellation {
    this.action = action
    return TimeoutCancellation { this.action = null }
  }

  fun fire() {
    action?.invoke()
  }
}

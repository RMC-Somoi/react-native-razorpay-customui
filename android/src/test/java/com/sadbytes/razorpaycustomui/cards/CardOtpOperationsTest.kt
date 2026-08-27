package com.sadbytes.razorpaycustomui.cards

import android.app.Activity
import com.sadbytes.razorpaycustomui.dispatch.OperationDispatcher
import com.sadbytes.razorpaycustomui.dispatch.RecordingTarget
import com.sadbytes.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.sdk.CardOtpBooleanResult
import com.sadbytes.razorpaycustomui.sdk.CardValidationResult
import com.sadbytes.razorpaycustomui.sdk.PaymentMethodsResult
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdkFactory
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock

class CardOtpOperationsTest {
  @Test
  fun `eligibility starts a single interactive OTP session and keeps SDK until terminal action`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)

    val eligible = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )

    assertEquals(true, JSONObject(eligible.value!!).getBoolean("isNativeOtpEnabled"))
    assertEquals("card", SDK.cardsFlowOptions?.getString("method"))
    assertFalse(SDK.cardsFlowOptions!!.has("keyId"))
    assertEquals(0, SDK.releaseCount)

    val busy = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"5555555555554444"}"""),
    )
    assertEquals("E_INVALID_STATE", busy.error?.code)

    val redirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, "{}")
    assertEquals(true, JSONObject(redirect.value!!).getBoolean("success"))
    assertEquals(1, SDK.redirectCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `rejects invalid ordering predictably without touching the SDK`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)

    val data = harness.dispatch(CardOtpOperations.OPERATION_DATA, "{}")
    val submit = harness.dispatch(CardOtpOperations.OPERATION_SUBMIT, """{"otp":"123456"}""")
    val resend = harness.dispatch(CardOtpOperations.OPERATION_RESEND, "{}")

    assertEquals("E_INVALID_STATE", data.error?.code)
    assertEquals("E_INVALID_STATE", submit.error?.code)
    assertEquals("E_INVALID_STATE", resend.error?.code)
    assertEquals(0, SDK.getOtpDataCalls)
    assertEquals(0, SDK.submitOtpCalls)
    assertEquals(0, SDK.resendCalls)
  }

  @Test
  fun `blank key-only follow-up payload is rejected before touching the SDK`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)
    harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )

    val target = harness.dispatch(
      CardOtpOperations.OPERATION_DATA,
      """{"keyId":" "}""",
    )

    assertEquals("E_INVALID_ARGUMENT", target.error?.code)
    assertEquals(0, SDK.getOtpDataCalls)
  }

  @Test
  fun `generates resends and submits OTP without echoing OTP in errors`() {
    val SDK = FakeCardOtpSdk().apply {
      submitSuccess = false
    }
    val harness = Harness(SDK)

    harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )
    val data = harness.dispatch(CardOtpOperations.OPERATION_DATA, "{}")
    val resend = harness.dispatch(CardOtpOperations.OPERATION_RESEND, "{}")
    val failedSubmit = harness.dispatch(
      CardOtpOperations.OPERATION_SUBMIT,
      """{"otp":"123456"}""",
    )

    assertEquals(true, JSONObject(data.value!!).getBoolean("otpGenerateResponse"))
    assertEquals(true, JSONObject(resend.value!!).getBoolean("otpResendResponse"))
    assertEquals("E_OTP_FAILED", failedSubmit.error?.code)
    assertFalse(failedSubmit.error!!.message.contains("123456"))
    assertNull(failedSubmit.error!!.details)
    assertEquals(1, SDK.submitOtpCalls)
    assertEquals(true, SDK.submittedOtpHadExpectedShape)
    assertEquals(0, SDK.releaseCount)

    SDK.submitSuccess = true
    val retry = harness.dispatch(CardOtpOperations.OPERATION_SUBMIT, """{"otp":"654321"}""")

    assertEquals(false, JSONObject(retry.value!!).getBoolean("onOtpSubmitError"))
    assertEquals(2, SDK.submitOtpCalls)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `ineligible card flow resolves and releases the interactive slot`() {
    val SDK = FakeCardOtpSdk().apply {
      eligible = false
    }
    val harness = Harness(SDK)

    val ineligible = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4000000000000002"}"""),
    )
    SDK.eligible = true
    val next = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )

    assertEquals(false, JSONObject(ineligible.value!!).getBoolean("isNativeOtpEnabled"))
    assertEquals(1, SDK.releaseCount)
    assertEquals(2, SDK.cardsFlowCalls)
    assertEquals(true, JSONObject(next.value!!).getBoolean("isNativeOtpEnabled"))
  }

  @Test
  fun `cancel settles with cancellation and releases SDK exactly once`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)
    harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )

    val cancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, "{}")
    val afterCancel = harness.dispatch(CardOtpOperations.OPERATION_DATA, "{}")

    assertEquals(true, JSONObject(cancel.value!!).getBoolean("success"))
    assertEquals(1, cancel.settlementCount)
    assertEquals(1, SDK.releaseCount)
    assertEquals("E_INVALID_STATE", afterCancel.error?.code)
  }

  @Test
  fun `host destroy rejects pending OTP callback and releases SDK`() {
    val SDK = FakeCardOtpSdk().apply {
      holdEligibility = true
    }
    val harness = Harness(SDK)
    val pending = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )

    harness.coordinator.onHostDestroyed()
    SDK.eligibilityCallback!!.onResult(true)

    assertEquals("E_UNAVAILABLE", pending.error?.code)
    assertEquals(1, pending.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `late callback from cancelled flow cannot mutate a newer flow in the same state`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)

    val first = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )
    val firstCallback = SDK.eligibilityCallback!!
    harness.dispatch(CardOtpOperations.OPERATION_CANCEL, "{}")

    SDK.holdEligibility = true
    val second = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"5555555555554444"}"""),
    )
    val secondCallback = SDK.eligibilityCallback!!

    firstCallback.onResult(false)

    assertEquals(1, first.settlementCount)
    assertEquals(0, second.settlementCount)

    secondCallback.onResult(true)
    val secondCancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, "{}")

    assertEquals(true, JSONObject(second.value!!).getBoolean("isNativeOtpEnabled"))
    assertEquals(true, JSONObject(secondCancel.value!!).getBoolean("success"))
    assertEquals(1, second.settlementCount)
    assertEquals(2, SDK.releaseCount)
  }

  @Test
  fun `cancel settles a pending OTP generation once and its late callback cannot mutate the replacement`() {
    val SDK = FakeCardOtpSdk().apply {
      holdOtpData = true
    }
    val harness = Harness(SDK)
    harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )
    val firstData = harness.dispatch(CardOtpOperations.OPERATION_DATA, "{}")
    val firstDataCallback = SDK.otpDataCallback!!

    harness.dispatch(CardOtpOperations.OPERATION_CANCEL, "{}")
    harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"5555555555554444"}"""),
    )
    val secondData = harness.dispatch(CardOtpOperations.OPERATION_DATA, "{}")
    val secondDataCallback = SDK.otpDataCallback!!

    firstDataCallback.onResult(true)

    assertEquals("E_CANCELLED", firstData.error?.code)
    assertEquals(1, firstData.settlementCount)
    assertEquals(0, secondData.settlementCount)

    secondDataCallback.onResult(true)
    val secondCancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, "{}")

    assertEquals(true, JSONObject(secondData.value!!).getBoolean("otpGenerateResponse"))
    assertEquals(true, JSONObject(secondCancel.value!!).getBoolean("success"))
    assertEquals(1, secondData.settlementCount)
    assertEquals(2, SDK.releaseCount)
  }

  @Test
  fun `duplicate callback after terminal completion is ignored`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)
    val eligibility = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )
    val callback = SDK.eligibilityCallback!!

    harness.dispatch(CardOtpOperations.OPERATION_CANCEL, "{}")
    callback.onResult(false)

    assertEquals(1, eligibility.settlementCount)
    assertEquals(true, JSONObject(eligibility.value!!).getBoolean("isNativeOtpEnabled"))
    assertEquals(1, SDK.releaseCount)
    assertEquals("E_INVALID_STATE", harness.dispatch(CardOtpOperations.OPERATION_DATA, "{}").error?.code)
  }

  @Test
  fun `callback after host destroy cannot mutate or settle a newer pending flow`() {
    val SDK = FakeCardOtpSdk().apply {
      holdEligibility = true
    }
    val harness = Harness(SDK)
    val first = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )
    val firstCallback = SDK.eligibilityCallback!!

    harness.coordinator.onHostDestroyed()
    val second = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"5555555555554444"}"""),
    )
    val secondCallback = SDK.eligibilityCallback!!

    firstCallback.onResult(true)

    assertEquals("E_UNAVAILABLE", first.error?.code)
    assertEquals(1, first.settlementCount)
    assertEquals(0, second.settlementCount)

    secondCallback.onResult(true)
    val secondCancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, "{}")

    assertEquals(true, JSONObject(second.value!!).getBoolean("isNativeOtpEnabled"))
    assertEquals(true, JSONObject(secondCancel.value!!).getBoolean("success"))
    assertEquals(1, second.settlementCount)
    assertEquals(2, SDK.releaseCount)
  }

  @Test
  fun `busy coordinator rejection reaches the current OTP operation promise`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)
    val blocker = RecordingTarget()

    harness.coordinator.claim(com.sadbytes.razorpaycustomui.lifecycle.Settlement.once(blocker))

    val target = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )

    assertEquals("E_BUSY", target.error?.code)
    assertEquals(0, SDK.cardsFlowCalls)
  }

  private fun payload(optionsJson: String) =
    """{"keyId":"rzp_test_key","options":$optionsJson}"""
}

private class Harness(
  SDK: FakeCardOtpSdk,
) {
  private val owner = RazorpaySdkOwner(
    currentActivity = { activeActivity() },
    sdkFactory = RazorpaySdkFactory { _, _ -> SDK },
  )
  val coordinator = InteractiveOperationCoordinator(owner::releaseInteractiveSdk)
  private val dispatcher = OperationDispatcher(
    CardOtpOperations(owner, coordinator).handlers(),
  )

  fun dispatch(operation: String, payload: String): RecordingTarget =
    RecordingTarget().also { target ->
      dispatcher.dispatch(operation, payload, target)
    }
}

private class FakeCardOtpSdk : RazorpaySdk {
  var eligible = true
  var otpDataSuccess = true
  var resendSuccess = true
  var submitSuccess = true
  var holdEligibility = false
  var holdOtpData = false
  var eligibilityCallback: CardOtpBooleanResult? = null
  var otpDataCallback: CardOtpBooleanResult? = null
  var cardsFlowOptions: JSONObject? = null
  var cardsFlowCalls = 0
  var getOtpDataCalls = 0
  var resendCalls = 0
  var submitOtpCalls = 0
  var redirectCount = 0
  var releaseCount = 0
  var submittedOtpHadExpectedShape = false

  override fun changeKeyId(keyId: String) = Unit

  override fun getPaymentMethods(options: JSONObject?, result: PaymentMethodsResult) = Unit

  override fun validateCard(cardNumber: String) = CardValidationResult(false, null, null)

  override fun getCardsFlow(options: JSONObject, result: CardOtpBooleanResult) {
    cardsFlowCalls += 1
    cardsFlowOptions = JSONObject(options.toString())
    eligibilityCallback = result
    if (!holdEligibility) result.onResult(eligible)
  }

  override fun getCardOtpData(result: CardOtpBooleanResult) {
    getOtpDataCalls += 1
    otpDataCallback = result
    if (!holdOtpData) result.onResult(otpDataSuccess)
  }

  override fun resendOtp(result: CardOtpBooleanResult) {
    resendCalls += 1
    result.onResult(resendSuccess)
  }

  override fun submitOtp(otp: String, result: CardOtpBooleanResult) {
    submitOtpCalls += 1
    submittedOtpHadExpectedShape = otp.length == 6
    result.onResult(submitSuccess)
  }

  override fun redirectToBankPage() {
    redirectCount += 1
  }

  override fun release() {
    releaseCount += 1
  }
}

private fun activeActivity(): Activity = mock(Activity::class.java).also {
  `when`(it.isFinishing).thenReturn(false)
  `when`(it.isDestroyed).thenReturn(false)
}

package com.sadbytes.razorpaycustomui.cards

import android.app.Activity
import com.sadbytes.razorpaycustomui.dispatch.OperationDispatcher
import com.sadbytes.razorpaycustomui.dispatch.RecordingTarget
import com.sadbytes.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.TimeoutCancellation
import com.sadbytes.razorpaycustomui.sdk.CardOtpBooleanResult
import com.sadbytes.razorpaycustomui.sdk.CardOtpSubmitResult
import com.sadbytes.razorpaycustomui.sdk.CardValidationResult
import com.sadbytes.razorpaycustomui.sdk.PaymentCallbackData
import com.sadbytes.razorpaycustomui.sdk.PaymentMethodsResult
import com.sadbytes.razorpaycustomui.sdk.PaymentResult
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
  fun `redirect keeps the interactive session alive until a terminal result`() {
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

    val redirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey())
    assertEquals(0, redirect.settlementCount)
    assertEquals(1, SDK.redirectCount)
    assertEquals(0, SDK.releaseCount)
    assertEquals(true, harness.scheduler.hasPending)

    val competing = RecordingTarget()
    harness.coordinator.claim(com.sadbytes.razorpaycustomui.lifecycle.Settlement.once(competing))
    assertEquals("E_BUSY", competing.error?.code)
  }

  @Test
  fun `redirect settles and releases exactly once from terminal payment success`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)
    harness.startEligibleFlow()
    val redirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey())
    val callback = SDK.redirectResult!!

    callback.onSuccess(
      PaymentCallbackData(
        paymentId = "pay_redirect",
        orderId = "order_redirect",
        signature = "signature_redirect",
        data = JSONObject("""{"status":"authorized"}"""),
      ),
    )
    callback.onFailure(2, "late failure", JSONObject())
    callback.onSuccess(PaymentCallbackData("pay_late", null, null, JSONObject()))
    harness.scheduler.fire()

    assertEquals(true, JSONObject(redirect.value!!).getBoolean("success"))
    assertEquals(1, redirect.settlementCount)
    assertEquals(1, SDK.releaseCount)
    assertFalse(harness.scheduler.hasPending)
  }

  @Test
  fun `redirect listener handles a synchronous terminal callback before the SDK call returns`() {
    val SDK = FakeCardOtpSdk().apply { completeRedirectSynchronously = true }
    val harness = Harness(SDK)
    harness.startEligibleFlow()

    val redirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey())

    assertEquals(true, JSONObject(redirect.value!!).getBoolean("success"))
    assertEquals(1, redirect.settlementCount)
    assertEquals(1, SDK.releaseCount)
    assertFalse(harness.scheduler.hasPending)
  }

  @Test
  fun `terminal redirect failure redacts SDK data and releases exactly once`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)
    harness.startEligibleFlow()
    val redirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey())
    val callback = SDK.redirectResult!!

    callback.onFailure(
      2,
      "gateway leaked customer@example.com",
      JSONObject(
        """{"status":"failed","contact":"9999999999","cvv":"123","metadata":{"token":"secret","reason":"declined"}}""",
      ),
    )
    callback.onSuccess(PaymentCallbackData("pay_late", null, null, JSONObject()))

    assertEquals("E_PAYMENT_FAILED", redirect.error?.code)
    assertEquals("Razorpay could not complete the payment.", redirect.error?.message)
    assertFalse(redirect.error!!.message.contains("customer@example.com"))
    val details = redirect.error!!.details!!
    assertEquals(2, details.getInt("sdkCode"))
    assertEquals("failed", details.getJSONObject("data").getString("status"))
    assertFalse(details.toString().contains("9999999999"))
    assertFalse(details.toString().contains("123"))
    assertFalse(details.toString().contains("secret"))
    assertEquals(1, redirect.settlementCount)
    assertEquals(1, SDK.releaseCount)
    assertFalse(harness.scheduler.hasPending)
  }

  @Test
  fun `rejects invalid ordering predictably without touching the SDK`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)

    val data = harness.dispatch(CardOtpOperations.OPERATION_DATA, withKey())
    val submit = harness.dispatch(CardOtpOperations.OPERATION_SUBMIT, withKey("""{"otp":"123456"}"""))
    val resend = harness.dispatch(CardOtpOperations.OPERATION_RESEND, withKey())

    assertEquals("E_INVALID_STATE", data.error?.code)
    assertEquals("E_INVALID_STATE", submit.error?.code)
    assertEquals("E_INVALID_STATE", resend.error?.code)
    assertEquals(0, SDK.getOtpDataCalls)
    assertEquals(0, SDK.submitOtpCalls)
    assertEquals(0, SDK.resendCalls)
  }

  @Test
  fun `missing or blank follow-up key is rejected before touching the SDK`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)
    harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )

    val missing = harness.dispatch(CardOtpOperations.OPERATION_DATA, "{}")
    val blank = harness.dispatch(
      CardOtpOperations.OPERATION_DATA,
      """{"keyId":" "}""",
    )

    assertEquals("E_INVALID_ARGUMENT", missing.error?.code)
    assertEquals("E_INVALID_ARGUMENT", blank.error?.code)
    assertEquals(0, SDK.getOtpDataCalls)
  }

  @Test
  fun `generates resends and settles submit from the terminal payment callback`() {
    val SDK = FakeCardOtpSdk().apply {
      rejectSubmittedOtp = true
    }
    val harness = Harness(SDK)

    harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )
    val data = harness.dispatch(CardOtpOperations.OPERATION_DATA, withKey())
    val resend = harness.dispatch(CardOtpOperations.OPERATION_RESEND, withKey())
    val failedSubmit = harness.dispatch(
      CardOtpOperations.OPERATION_SUBMIT,
      withKey("""{"otp":"123456"}"""),
    )

    assertEquals(true, JSONObject(data.value!!).getBoolean("otpGenerateResponse"))
    assertEquals(true, JSONObject(resend.value!!).getBoolean("otpResendResponse"))
    assertEquals("E_OTP_FAILED", failedSubmit.error?.code)
    assertFalse(failedSubmit.error!!.message.contains("123456"))
    assertNull(failedSubmit.error!!.details)
    assertEquals(1, SDK.submitOtpCalls)
    assertEquals(true, SDK.submittedOtpHadExpectedShape)
    assertEquals(0, SDK.releaseCount)

    SDK.rejectSubmittedOtp = false
    val retry = harness.dispatch(CardOtpOperations.OPERATION_SUBMIT, withKey("""{"otp":"654321"}"""))

    assertEquals(false, JSONObject(retry.value!!).getBoolean("onOtpSubmitError"))
    assertEquals(2, SDK.submitOtpCalls)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `submit waits for payment completion and ignores duplicate terminal callbacks`() {
    val SDK = FakeCardOtpSdk().apply { holdSubmit = true }
    val harness = Harness(SDK)
    harness.startGeneratedOtpFlow()

    val submit = harness.dispatch(CardOtpOperations.OPERATION_SUBMIT, withKey("""{"otp":"123456"}"""))

    assertEquals(0, submit.settlementCount)
    assertEquals(0, SDK.releaseCount)

    SDK.submitCallback!!.onPaymentSuccess(
      PaymentCallbackData(
        paymentId = "pay_terminal",
        orderId = "order_terminal",
        signature = "signature_terminal",
        data = JSONObject("""{"status":"authorized"}"""),
      ),
    )
    SDK.submitCallback!!.onPaymentFailure(2, "late failure", JSONObject())
    SDK.submitCallback!!.onOtpRejected()
    harness.scheduler.fire()

    assertEquals(false, JSONObject(submit.value!!).getBoolean("onOtpSubmitError"))
    assertEquals(1, submit.settlementCount)
    assertEquals(1, SDK.releaseCount)
    assertFalse(harness.scheduler.hasPending)
  }

  @Test
  fun `terminal submit failure redacts sensitive SDK data and releases the session`() {
    val SDK = FakeCardOtpSdk().apply { holdSubmit = true }
    val harness = Harness(SDK)
    harness.startGeneratedOtpFlow()
    val submit = harness.dispatch(CardOtpOperations.OPERATION_SUBMIT, withKey("""{"otp":"123456"}"""))

    SDK.submitCallback!!.onPaymentFailure(
      2,
      "gateway leaked customer@example.com",
      JSONObject(
        """{"status":"failed","contact":"9999999999","cvv":"123","metadata":{"token":"secret","reason":"declined"}}""",
      ),
    )

    assertEquals("E_PAYMENT_FAILED", submit.error?.code)
    assertEquals("Razorpay could not complete the payment.", submit.error?.message)
    assertFalse(submit.error!!.message.contains("customer@example.com"))
    val details = submit.error!!.details!!
    assertEquals(2, details.getInt("sdkCode"))
    assertEquals("failed", details.getJSONObject("data").getString("status"))
    assertFalse(details.toString().contains("9999999999"))
    assertFalse(details.toString().contains("123"))
    assertFalse(details.toString().contains("secret"))
    assertEquals(1, submit.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `eligibility timeout releases ownership and ignores its late callback`() {
    val SDK = FakeCardOtpSdk().apply { holdEligibility = true }
    val harness = Harness(SDK)
    val pending = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"4111111111111111"}"""),
    )
    val lateCallback = SDK.eligibilityCallback!!

    harness.scheduler.fire()
    lateCallback.onResult(true)

    assertTimedOutOnce(pending, SDK)
    SDK.holdEligibility = false
    val replacement = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"5555555555554444"}"""),
    )
    assertEquals(true, JSONObject(replacement.value!!).getBoolean("isNativeOtpEnabled"))
  }

  @Test
  fun `OTP generation timeout releases ownership and ignores its late callback`() {
    val SDK = FakeCardOtpSdk().apply { holdOtpData = true }
    val harness = Harness(SDK)
    harness.startEligibleFlow()
    val pending = harness.dispatch(CardOtpOperations.OPERATION_DATA, withKey())
    val lateCallback = SDK.otpDataCallback!!

    harness.scheduler.fire()
    lateCallback.onResult(true)

    assertTimedOutOnce(pending, SDK)
  }

  @Test
  fun `OTP resend timeout releases ownership and ignores its late callback`() {
    val SDK = FakeCardOtpSdk().apply { holdResend = true }
    val harness = Harness(SDK)
    harness.startGeneratedOtpFlow()
    val pending = harness.dispatch(CardOtpOperations.OPERATION_RESEND, withKey())
    val lateCallback = SDK.resendCallback!!

    harness.scheduler.fire()
    lateCallback.onResult(true)

    assertTimedOutOnce(pending, SDK)
  }

  @Test
  fun `OTP submit timeout releases ownership and ignores late SDK outcomes`() {
    val SDK = FakeCardOtpSdk().apply { holdSubmit = true }
    val harness = Harness(SDK)
    harness.startGeneratedOtpFlow()
    val pending = harness.dispatch(CardOtpOperations.OPERATION_SUBMIT, withKey("""{"otp":"123456"}"""))
    val lateCallback = SDK.submitCallback!!

    harness.scheduler.fire()
    lateCallback.onPaymentSuccess(
      PaymentCallbackData("pay_late", null, null, JSONObject()),
    )
    lateCallback.onOtpRejected()

    assertTimedOutOnce(pending, SDK)
  }

  @Test
  fun `redirect timeout releases ownership and ignores late payment callbacks`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)
    harness.startEligibleFlow()
    val redirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey())
    val lateCallback = SDK.redirectResult!!

    harness.scheduler.fire()
    lateCallback.onSuccess(PaymentCallbackData("pay_late", null, null, JSONObject()))
    lateCallback.onFailure(2, "late failure", JSONObject())

    assertTimedOutOnce(redirect, SDK)
    assertFalse(harness.scheduler.hasPending)
  }

  @Test
  fun `redirect throw terminates a superseded pending phase instead of restoring orphan state`() {
    val SDK = FakeCardOtpSdk().apply {
      holdOtpData = true
      throwOnRedirect = true
    }
    val harness = Harness(SDK)
    harness.startEligibleFlow()
    val data = harness.dispatch(CardOtpOperations.OPERATION_DATA, withKey())
    val lateCallback = SDK.otpDataCallback!!

    val redirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey())
    lateCallback.onResult(true)

    assertEquals("E_CANCELLED", data.error?.code)
    assertEquals(1, data.settlementCount)
    assertEquals("E_SDK", redirect.error?.code)
    assertEquals(1, redirect.settlementCount)
    assertEquals(1, SDK.releaseCount)
    assertFalse(harness.scheduler.hasPending)

    SDK.holdOtpData = false
    SDK.throwOnRedirect = false
    val replacement = harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"5555555555554444"}"""),
    )
    assertEquals(true, JSONObject(replacement.value!!).getBoolean("isNativeOtpEnabled"))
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

    val cancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey())
    val afterCancel = harness.dispatch(CardOtpOperations.OPERATION_DATA, withKey())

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
  fun `host destroy rejects a pending redirect and ignores its late callback`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)
    harness.startEligibleFlow()
    val redirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey())
    val lateCallback = SDK.redirectResult!!

    harness.coordinator.onHostDestroyed()
    lateCallback.onSuccess(PaymentCallbackData("pay_late", null, null, JSONObject()))

    assertEquals("E_UNAVAILABLE", redirect.error?.code)
    assertEquals(1, redirect.settlementCount)
    assertEquals(1, SDK.releaseCount)
    assertFalse(harness.scheduler.hasPending)
  }

  @Test
  fun `bridge invalidation rejects a pending redirect and ignores its late callback`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)
    harness.startEligibleFlow()
    val redirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey())
    val lateCallback = SDK.redirectResult!!

    harness.coordinator.invalidate()
    lateCallback.onFailure(2, "late failure", JSONObject())

    assertEquals("E_UNAVAILABLE", redirect.error?.code)
    assertEquals(1, redirect.settlementCount)
    assertEquals(1, SDK.releaseCount)
    assertFalse(harness.scheduler.hasPending)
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
    harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey())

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
    val secondCancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey())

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
    val firstData = harness.dispatch(CardOtpOperations.OPERATION_DATA, withKey())
    val firstDataCallback = SDK.otpDataCallback!!

    harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey())
    harness.dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      payload("""{"method":"card","card[number]":"5555555555554444"}"""),
    )
    val secondData = harness.dispatch(CardOtpOperations.OPERATION_DATA, withKey())
    val secondDataCallback = SDK.otpDataCallback!!

    firstDataCallback.onResult(true)

    assertEquals("E_CANCELLED", firstData.error?.code)
    assertEquals(1, firstData.settlementCount)
    assertEquals(0, secondData.settlementCount)

    secondDataCallback.onResult(true)
    val secondCancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey())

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

    harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey())
    callback.onResult(false)

    assertEquals(1, eligibility.settlementCount)
    assertEquals(true, JSONObject(eligibility.value!!).getBoolean("isNativeOtpEnabled"))
    assertEquals(1, SDK.releaseCount)
    assertEquals("E_INVALID_STATE", harness.dispatch(CardOtpOperations.OPERATION_DATA, withKey()).error?.code)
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
    val secondCancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey())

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

  @Test
  fun `different key cannot access OTP phases and the owner key remains usable`() {
    val SDK = FakeCardOtpSdk().apply { rejectSubmittedOtp = true }
    val harness = Harness(SDK)
    harness.startEligibleFlow()

    val foreignData = harness.dispatch(CardOtpOperations.OPERATION_DATA, withKey(keyId = OTHER_KEY))
    assertForeignKeyRejected(foreignData)
    assertEquals(0, SDK.getOtpDataCalls)

    val data = harness.dispatch(CardOtpOperations.OPERATION_DATA, withKey())
    assertEquals(true, JSONObject(data.value!!).getBoolean("otpGenerateResponse"))

    val foreignResend = harness.dispatch(CardOtpOperations.OPERATION_RESEND, withKey(keyId = OTHER_KEY))
    assertForeignKeyRejected(foreignResend)
    assertEquals(0, SDK.resendCalls)

    val resend = harness.dispatch(CardOtpOperations.OPERATION_RESEND, withKey())
    assertEquals(true, JSONObject(resend.value!!).getBoolean("otpResendResponse"))

    val foreignSubmit = harness.dispatch(
      CardOtpOperations.OPERATION_SUBMIT,
      withKey("""{"otp":"123456"}""", OTHER_KEY),
    )
    assertForeignKeyRejected(foreignSubmit)
    assertEquals(0, SDK.submitOtpCalls)

    val submit = harness.dispatch(
      CardOtpOperations.OPERATION_SUBMIT,
      withKey("""{"otp":"123456"}"""),
    )
    assertEquals("E_OTP_FAILED", submit.error?.code)

    val foreignRedirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey(keyId = OTHER_KEY))
    val foreignCancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey(keyId = OTHER_KEY))

    assertForeignKeyRejected(foreignRedirect)
    assertForeignKeyRejected(foreignCancel)
    assertEquals(0, SDK.redirectCount)
    assertEquals(0, SDK.releaseCount)

    val cancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey())
    assertEquals(true, JSONObject(cancel.value!!).getBoolean("success"))
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `different key cannot interrupt a pending OTP operation`() {
    val SDK = FakeCardOtpSdk().apply { holdResend = true }
    val harness = Harness(SDK)
    harness.startGeneratedOtpFlow()
    val ownerResend = harness.dispatch(CardOtpOperations.OPERATION_RESEND, withKey())

    val foreignRedirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey(keyId = OTHER_KEY))
    val foreignCancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey(keyId = OTHER_KEY))

    assertForeignKeyRejected(foreignRedirect)
    assertForeignKeyRejected(foreignCancel)
    assertEquals(0, ownerResend.settlementCount)
    assertEquals(0, SDK.redirectCount)
    assertEquals(0, SDK.releaseCount)
    assertEquals(true, harness.scheduler.hasPending)

    val ownerCancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey())
    assertEquals(true, JSONObject(ownerCancel.value!!).getBoolean("success"))
    assertEquals("E_CANCELLED", ownerResend.error?.code)
    assertEquals(1, ownerResend.settlementCount)
    assertEquals(1, SDK.releaseCount)
    assertEquals(false, harness.scheduler.hasPending)
  }

  @Test
  fun `redirect keeps its listener and ownership when another key or redirect interrupts`() {
    val SDK = FakeCardOtpSdk()
    val harness = Harness(SDK)
    harness.startEligibleFlow()
    val redirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey())
    val ownerCallback = SDK.redirectResult!!

    val foreignRedirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey(keyId = OTHER_KEY))
    val foreignCancel = harness.dispatch(CardOtpOperations.OPERATION_CANCEL, withKey(keyId = OTHER_KEY))
    val repeatedRedirect = harness.dispatch(CardOtpOperations.OPERATION_REDIRECT, withKey())

    assertForeignKeyRejected(foreignRedirect)
    assertForeignKeyRejected(foreignCancel)
    assertEquals("E_INVALID_STATE", repeatedRedirect.error?.code)
    assertEquals(0, redirect.settlementCount)
    assertEquals(1, SDK.redirectCount)
    assertEquals(0, SDK.releaseCount)
    assertEquals(ownerCallback, SDK.redirectResult)

    ownerCallback.onSuccess(PaymentCallbackData("pay_owner", null, null, JSONObject()))

    assertEquals(true, JSONObject(redirect.value!!).getBoolean("success"))
    assertEquals(1, redirect.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  private fun payload(optionsJson: String) =
    """{"keyId":"rzp_test_key","options":$optionsJson}"""

  private fun withKey(payload: String = "{}", keyId: String = OWNER_KEY): String =
    JSONObject(payload).put("keyId", keyId).toString()

  private fun assertForeignKeyRejected(target: RecordingTarget) {
    assertEquals("E_INVALID_STATE", target.error?.code)
    assertEquals("The native card OTP flow is not in the required state.", target.error?.message)
    assertNull(target.error?.details)
    assertEquals(1, target.settlementCount)
  }

  private fun assertTimedOutOnce(target: RecordingTarget, SDK: FakeCardOtpSdk) {
    assertEquals("E_SDK", target.error?.code)
    assertEquals("The Razorpay SDK operation timed out.", target.error?.message)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  companion object {
    private const val OWNER_KEY = "rzp_test_key"
    private const val OTHER_KEY = "rzp_test_other"
  }
}

private class Harness(
  SDK: FakeCardOtpSdk,
  val scheduler: FakeTimeoutScheduler = FakeTimeoutScheduler(),
) {
  private val owner = RazorpaySdkOwner(
    currentActivity = { activeActivity() },
    sdkFactory = RazorpaySdkFactory { _, _ -> SDK },
  )
  val coordinator = InteractiveOperationCoordinator(owner::releaseInteractiveSdk)
  private val dispatcher = OperationDispatcher(
    CardOtpOperations(owner, coordinator, scheduler, timeoutMillis = 1).handlers(),
  )

  fun dispatch(operation: String, payload: String): RecordingTarget =
    RecordingTarget().also { target ->
      dispatcher.dispatch(operation, payload, target)
    }

  fun startEligibleFlow() {
    val eligibility = dispatch(
      CardOtpOperations.OPERATION_CHECK_ELIGIBILITY,
      """{"keyId":"rzp_test_key","options":{"method":"card"}}""",
    )
    assertEquals(true, JSONObject(eligibility.value!!).getBoolean("isNativeOtpEnabled"))
  }

  fun startGeneratedOtpFlow() {
    startEligibleFlow()
    val data = dispatch(
      CardOtpOperations.OPERATION_DATA,
      """{"keyId":"rzp_test_key"}""",
    )
    assertEquals(true, JSONObject(data.value!!).getBoolean("otpGenerateResponse"))
  }
}

private class FakeCardOtpSdk : RazorpaySdk {
  var eligible = true
  var otpDataSuccess = true
  var resendSuccess = true
  var rejectSubmittedOtp = false
  var holdEligibility = false
  var holdOtpData = false
  var holdResend = false
  var holdSubmit = false
  var throwOnRedirect = false
  var completeRedirectSynchronously = false
  var eligibilityCallback: CardOtpBooleanResult? = null
  var otpDataCallback: CardOtpBooleanResult? = null
  var resendCallback: CardOtpBooleanResult? = null
  var submitCallback: CardOtpSubmitResult? = null
  var redirectResult: PaymentResult? = null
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
    resendCallback = result
    if (!holdResend) result.onResult(resendSuccess)
  }

  override fun submitOtp(otp: String, result: CardOtpSubmitResult) {
    submitOtpCalls += 1
    submittedOtpHadExpectedShape = otp.length == 6
    submitCallback = result
    if (holdSubmit) return
    if (rejectSubmittedOtp) {
      result.onOtpRejected()
    } else {
      result.onPaymentSuccess(
        PaymentCallbackData(
          paymentId = "pay_otp",
          orderId = "order_otp",
          signature = "signature_otp",
          data = JSONObject("""{"status":"authorized"}"""),
        ),
      )
    }
  }

  override fun redirectToBankPage(result: PaymentResult) {
    redirectCount += 1
    redirectResult = result
    if (throwOnRedirect) error("sensitive redirect fixture")
    if (completeRedirectSynchronously) {
      result.onSuccess(PaymentCallbackData("pay_redirect", null, null, JSONObject()))
    }
  }

  override fun release() {
    releaseCount += 1
  }
}

private class FakeTimeoutScheduler : NativeOperationTimeoutScheduler {
  private var scheduled: Scheduled? = null
  val hasPending: Boolean
    get() = scheduled != null

  override fun schedule(delayMillis: Long, action: () -> Unit): TimeoutCancellation {
    val next = Scheduled(action)
    scheduled = next
    return TimeoutCancellation {
      if (scheduled === next) scheduled = null
    }
  }

  fun fire() {
    val current = scheduled ?: return
    scheduled = null
    current.action()
  }

  private class Scheduled(val action: () -> Unit)
}

private fun activeActivity(): Activity = mock(Activity::class.java).also {
  `when`(it.isFinishing).thenReturn(false)
  `when`(it.isDestroyed).thenReturn(false)
}

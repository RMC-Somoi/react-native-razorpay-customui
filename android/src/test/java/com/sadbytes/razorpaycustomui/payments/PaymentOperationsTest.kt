package com.sadbytes.razorpaycustomui.payments

import android.app.Activity
import com.sadbytes.razorpaycustomui.dispatch.OperationDispatcher
import com.sadbytes.razorpaycustomui.dispatch.RecordingTarget
import com.sadbytes.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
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

class PaymentOperationsTest {
  @Test
  fun `forwards direct method and recurring options without the key envelope`() {
    val fixtures = listOf(
      """{"method":"card","card[number]":"4111111111111111"}""",
      """{"method":"netbanking","bank":"HDFC"}""",
      """{"method":"wallet","wallet":"payzapp"}""",
      """{"method":"upi","_[flow]":"intent","upi_app_package_name":"com.phonepe.app"}""",
      """{"method":"upi","recurring":true,"customer_id":"cust_123"}""",
    )

    fixtures.forEach { optionsJson ->
      val SDK = FakePaymentSdk()
      val target = dispatch(optionsJson, SDK)

      assertEquals(JSONObject(optionsJson).toString(), SDK.options?.toString())
      assertFalse(SDK.options!!.has("keyId"))
      assertEquals(1, target.settlementCount)
      assertEquals(1, SDK.releaseCount)
    }
  }

  @Test
  fun `builds the exact PaymentData envelope and redacts sensitive callback fields`() {
    val SDK = FakePaymentSdk().apply {
      success = PaymentCallbackData(
        paymentId = "pay_123",
        orderId = "order_123",
        signature = "signature",
        data = JSONObject(
          """{"contact":"9000000000","method":"upi","metadata":{"token":"secret","status":"authorized"},"vpa":"customer@bank"}""",
        ),
      )
    }

    val target = dispatch("""{"method":"upi"}""", SDK)
    val envelope = JSONObject(target.value!!)

    assertEquals("pay_123", envelope.getString("paymentId"))
    assertEquals("order_123", envelope.getString("orderId"))
    assertEquals("signature", envelope.getString("signature"))
    assertEquals("upi", envelope.getJSONObject("data").getString("method"))
    assertEquals("authorized", envelope.getJSONObject("data").getJSONObject("metadata").getString("status"))
    assertFalse(envelope.getJSONObject("data").has("contact"))
    assertFalse(envelope.getJSONObject("data").has("vpa"))
    assertFalse(envelope.getJSONObject("data").getJSONObject("metadata").has("token"))
  }

  @Test
  fun `payment data allowlist produces the TypeScript contract fixture`() {
    val SDK = FakePaymentSdk().apply {
      success = PaymentCallbackData(
        paymentId = "pay_123",
        orderId = "order_123",
        signature = "signature_secret",
        data = JSONObject(
          """{
            "method":"upi",
            "status":"captured",
            "customer_contact":"9000000000",
            "UPI-VPA":"customer@upi",
            "session.token":"secret",
            "session_data":"secret",
            "cardholderName":"A Customer",
            "customer-name":"A Customer",
            "customerEmail":"customer@example.com",
            "PAN":"4111111111111111",
            "c.v.v":"123",
            "expiry_month":"12",
            "expiryYear":"2030",
            "signature":"raw_signature",
            "unknownNativeField":"must_not_cross",
            "card":"4111111111111111",
            "data":"4111111111111111",
            "events":[
              "4111111111111111",
              {"status":"authorized","metadata":{"status":"verified","token":"secret"},"otp":"123456","unknown":"drop"},
              [{"reason":"declined","account-number":"1234"}]
            ],
            "metadata":{"status":"authorized","token":"secret"}
          }""".trimIndent(),
        ),
      )
    }

    val envelope = JSONObject(dispatch("""{"method":"upi"}""", SDK).value!!)
    val data = envelope.getJSONObject("data")
    val expected = checkNotNull(
      javaClass.getResourceAsStream("/fixtures/payment-success-redacted.json"),
    ).bufferedReader().use { JSONObject(it.readText()) }

    assertEquals(expected.toString(), envelope.toString())

    assertEquals("signature_secret", envelope.getString("signature"))
    assertEquals("upi", data.getString("method"))
    assertEquals("captured", data.getString("status"))
    assertFalse(data.has("customer_contact"))
    assertFalse(data.has("UPI-VPA"))
    assertFalse(data.has("session.token"))
    assertFalse(data.has("session_data"))
    assertFalse(data.has("cardholderName"))
    assertFalse(data.has("customer-name"))
    assertFalse(data.has("customerEmail"))
    assertFalse(data.has("PAN"))
    assertFalse(data.has("c.v.v"))
    assertFalse(data.has("expiry_month"))
    assertFalse(data.has("expiryYear"))
    assertFalse(data.has("signature"))
    assertFalse(data.has("unknownNativeField"))
    assertFalse(data.has("card"))
    assertFalse(data.has("data"))
    assertEquals("authorized", data.getJSONObject("metadata").getString("status"))
    assertFalse(data.getJSONObject("metadata").has("token"))
    assertEquals(2, data.getJSONArray("events").length())
    val firstEvent = data.getJSONArray("events").getJSONObject(0)
    assertEquals("authorized", firstEvent.getString("status"))
    assertEquals("verified", firstEvent.getJSONObject("metadata").getString("status"))
    assertFalse(firstEvent.getJSONObject("metadata").has("token"))
    assertFalse(firstEvent.has("otp"))
    assertFalse(firstEvent.has("unknown"))
    val nestedEvent = data.getJSONArray("events").getJSONArray(1).getJSONObject(0)
    assertEquals("declined", nestedEvent.getString("reason"))
    assertFalse(nestedEvent.has("account-number"))
  }

  @Test
  fun `maps cancellation and redacts structured SDK failure details`() {
    val SDK = FakePaymentSdk().apply {
      failure = Triple(
        0,
        "Payment cancelled",
        JSONObject("""{"email":"customer@example.com","reason":"dismissed"}"""),
      )
    }

    val target = dispatch("""{"method":"upi"}""", SDK)

    assertEquals("E_CANCELLED", target.error?.code)
    assertEquals(0, target.error?.details?.getInt("sdkCode"))
    assertEquals("dismissed", target.error?.details?.getJSONObject("data")?.getString("reason"))
    assertFalse(target.error!!.details!!.getJSONObject("data").has("email"))
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `maps payment failure and rejects invalid success or request envelopes`() {
    val failedSDK = FakePaymentSdk().apply {
      failure = Triple(5, "bank declined", JSONObject("""{"reason":"declined"}"""))
    }
    val failed = dispatch("""{"method":"netbanking","bank":"HDFC"}""", failedSDK)
    assertEquals("E_PAYMENT_FAILED", failed.error?.code)
    assertEquals("declined", failed.error?.details?.getJSONObject("data")?.getString("reason"))

    val invalidSDK = FakePaymentSdk().apply {
      success = successData().copy(paymentId = null)
    }
    val invalid = dispatch("""{"method":"upi"}""", invalidSDK)
    assertEquals("E_SDK", invalid.error?.code)
    assertEquals(1, invalid.settlementCount)

    val untouchedSDK = FakePaymentSdk()
    val owner = RazorpaySdkOwner(
      { activeActivity() },
      RazorpaySdkFactory { _, _ -> untouchedSDK },
    )
    val target = RecordingTarget()
    OperationDispatcher(
      PaymentOperations(owner, InteractiveOperationCoordinator()).handlers(),
    ).dispatch(
      PaymentOperations.OPERATION_PAYMENT_SUBMIT,
      """{"keyId":"rzp_test_key"}""",
      target,
    )
    assertEquals("E_INVALID_ARGUMENT", target.error?.code)
    assertNull(untouchedSDK.options)
  }

  @Test
  fun `rejects concurrent submission then accepts another after terminal cleanup`() {
    val activity = activeActivity()
    val SDK = FakePaymentSdk().apply { holdCallback = true }
    val owner = RazorpaySdkOwner({ activity }, RazorpaySdkFactory { _, _ -> SDK })
    val coordinator = InteractiveOperationCoordinator(owner::releaseInteractiveSdk)
    val dispatcher = OperationDispatcher(PaymentOperations(owner, coordinator).handlers())
    val first = RecordingTarget()
    val busy = RecordingTarget()

    dispatcher.dispatch(
      PaymentOperations.OPERATION_PAYMENT_SUBMIT,
      payload("""{"method":"upi"}"""),
      first,
    )
    dispatcher.dispatch(
      PaymentOperations.OPERATION_PAYMENT_SUBMIT,
      payload("""{"method":"wallet","wallet":"payzapp"}"""),
      busy,
    )

    assertEquals("E_BUSY", busy.error?.code)
    assertEquals(0, first.settlementCount)
    SDK.paymentResult!!.onSuccess(successData())
    assertEquals(1, first.settlementCount)
    assertEquals(1, SDK.releaseCount)

    val next = RecordingTarget()
    SDK.holdCallback = false
    dispatcher.dispatch(
      PaymentOperations.OPERATION_PAYMENT_SUBMIT,
      payload("""{"method":"netbanking","bank":"HDFC"}"""),
      next,
    )
    assertEquals(1, next.settlementCount)
  }

  @Test
  fun `synchronous and duplicate callbacks settle and release exactly once`() {
    val duplicateSDK = FakePaymentSdk().apply { duplicateCallback = true }
    val duplicate = dispatch("""{"method":"upi"}""", duplicateSDK)
    assertEquals(1, duplicate.settlementCount)
    assertNull(duplicate.error)
    assertEquals(1, duplicateSDK.releaseCount)

    val throwingSDK = FakePaymentSdk().apply { throwOnSubmit = true }
    val throwing = dispatch("""{"method":"upi"}""", throwingSDK)
    assertEquals("E_SDK", throwing.error?.code)
    assertEquals(1, throwing.settlementCount)
    assertEquals(1, throwingSDK.releaseCount)
  }

  private fun dispatch(optionsJson: String, SDK: FakePaymentSdk): RecordingTarget {
    val owner = RazorpaySdkOwner(
      { activeActivity() },
      RazorpaySdkFactory { _, _ -> SDK },
    )
    val coordinator = InteractiveOperationCoordinator(owner::releaseInteractiveSdk)
    return RecordingTarget().also { target ->
      OperationDispatcher(PaymentOperations(owner, coordinator).handlers()).dispatch(
        PaymentOperations.OPERATION_PAYMENT_SUBMIT,
        payload(optionsJson),
        target,
      )
    }
  }

  private fun payload(optionsJson: String) =
    """{"keyId":"rzp_test_key","options":$optionsJson}"""

  private fun activeActivity(): Activity = mock(Activity::class.java).also {
    `when`(it.isFinishing).thenReturn(false)
    `when`(it.isDestroyed).thenReturn(false)
  }
}

private fun successData() = PaymentCallbackData(
  paymentId = "pay_123",
  orderId = "order_123",
  signature = "signature",
  data = JSONObject("""{"method":"upi"}"""),
)

private class FakePaymentSdk : RazorpaySdk {
  var options: JSONObject? = null
  var paymentResult: PaymentResult? = null
  var success: PaymentCallbackData = successData()
  var failure: Triple<Int, String?, JSONObject>? = null
  var holdCallback = false
  var duplicateCallback = false
  var throwOnSubmit = false
  var releaseCount = 0

  override fun changeKeyId(keyId: String) = Unit

  override fun getPaymentMethods(options: JSONObject?, result: PaymentMethodsResult) = Unit

  override fun validateCard(cardNumber: String) = CardValidationResult(false, null, null)

  override fun submit(options: JSONObject, result: PaymentResult) {
    this.options = JSONObject(options.toString())
    paymentResult = result
    if (throwOnSubmit) error("sensitive synchronous fixture")
    if (holdCallback) return
    val failed = failure
    if (failed == null) {
      result.onSuccess(success)
      if (duplicateCallback) result.onFailure(5, "late failure", JSONObject())
    } else {
      result.onFailure(failed.first, failed.second, failed.third)
    }
  }

  override fun release() {
    releaseCount += 1
  }
}

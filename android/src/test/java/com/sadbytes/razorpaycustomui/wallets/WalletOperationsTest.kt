package com.sadbytes.razorpaycustomui.wallets

import com.sadbytes.razorpaycustomui.dispatch.OperationDispatcher
import com.sadbytes.razorpaycustomui.dispatch.RecordingTarget
import com.sadbytes.razorpaycustomui.host.AmazonPayHostAdapter
import com.sadbytes.razorpaycustomui.host.NativeAdapterError
import com.sadbytes.razorpaycustomui.host.NativePaymentResultCallback
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import com.sadbytes.razorpaycustomui.lifecycle.TimeoutCancellation
import com.sadbytes.razorpaycustomui.sdk.PaymentCallbackData
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WalletOperationsTest {
  @Test
  fun `CRED installation returns exact boolean envelope`() {
    val target = dispatch("""{}""", checker = { true })

    val value = JSONObject(target.value!!)
    assertEquals(true, value.getBoolean("isInstalled"))
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `CRED installation accepts keyId-only payload for shared client envelopes`() {
    val target = dispatch("""{"keyId":"rzp_test_key"}""", checker = { false })

    val value = JSONObject(target.value!!)
    assertEquals(false, value.getBoolean("isInstalled"))
  }

  @Test
  fun `CRED installation rejects unrelated fields`() {
    val target = dispatch("""{"unexpected":true}""", checker = { error("must not check") })

    assertEquals("E_INVALID_ARGUMENT", target.error?.code)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `CRED installation rejects blank keyId without calling the checker`() {
    var calls = 0
    val target = dispatch("""{"keyId":" "}""", checker = {
      calls += 1
      true
    })

    assertEquals("E_INVALID_ARGUMENT", target.error?.code)
    assertEquals(0, calls)
  }

  @Test
  fun `Amazon Pay missing adapter rejects unavailable`() {
    val target = dispatch(
      """{"options":{}}""",
      { true },
      amazonPayAdapter = null,
    )

    assertEquals("E_UNAVAILABLE", target.error?.code)
  }

  @Test
  fun `Amazon Pay requires options object and returns redacted payment envelope`() {
    val adapter = FakeAmazonPayAdapter().apply {
      success = PaymentCallbackData(
        paymentId = "pay_amazon",
        orderId = "order_amazon",
        signature = "signature_secret",
        data = JSONObject("""{"wallet":"amazonpay","contact":"9999999999","metadata":{"token":"secret","status":"authorized"}}"""),
      )
    }
    val target = dispatch("""{"options":{"amount":1000}}""", { true }, adapter)
    val invalid = dispatch("""{"options":"bad"}""", { true }, adapter)

    val value = JSONObject(target.value!!)
    assertEquals("pay_amazon", value.getString("paymentId"))
    assertEquals("order_amazon", value.getString("orderId"))
    assertEquals("signature_secret", value.getString("signature"))
    assertEquals("amazonpay", value.getJSONObject("data").getString("wallet"))
    assertEquals(false, value.getJSONObject("data").has("contact"))
    assertEquals(false, value.getJSONObject("data").getJSONObject("metadata").has("token"))
    assertEquals("authorized", value.getJSONObject("data").getJSONObject("metadata").getString("status"))
    assertEquals("E_INVALID_ARGUMENT", invalid.error?.code)
  }

  @Test
  fun `Amazon Pay timeout and late callback settle once`() {
    val scheduler = FakeTimeoutScheduler()
    val adapter = FakeAmazonPayAdapter().apply { hold = true }
    val target = dispatch("""{"options":{}}""", { true }, adapter, scheduler)

    scheduler.fire()
    adapter.callback?.onSuccess(PaymentCallbackData("pay_late", null, null, JSONObject()))

    assertEquals("E_SDK", target.error?.code)
    assertNull(target.value)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `Amazon Pay adapter errors map to fixed public errors without raw details`() {
    val failed = dispatch(
      """{"options":{}}""",
      { true },
      FakeAmazonPayAdapter().apply {
        error = NativeAdapterError(
          code = "HOST_SECRET",
          message = "raw host message",
          data = JSONObject("""{"contact":"9999999999"}"""),
        )
      },
    )
    val cancelled = dispatch(
      """{"options":{}}""",
      { true },
      FakeAmazonPayAdapter().apply {
        error = NativeAdapterError(
          code = "E_CANCELLED",
          message = "adapter raw cancel message",
          data = JSONObject("""{"token":"secret"}"""),
        )
      },
    )
    val rawMessageCancelled = dispatch(
      """{"options":{}}""",
      { true },
      FakeAmazonPayAdapter().apply {
        error = NativeAdapterError(
          code = "HOST_CANCEL",
          message = "user cancelled in host",
          data = JSONObject(),
        )
      },
    )

    assertEquals("E_PAYMENT_FAILED", failed.error?.code)
    assertEquals("Razorpay could not complete the payment.", failed.error?.message)
    assertNull(failed.error?.details)
    assertEquals("E_CANCELLED", cancelled.error?.code)
    assertEquals("The payment was cancelled.", cancelled.error?.message)
    assertNull(cancelled.error?.details)
    assertEquals("E_PAYMENT_FAILED", rawMessageCancelled.error?.code)
  }

  @Test
  fun `Amazon Pay host teardown rejects pending unavailable`() {
    val adapter = FakeAmazonPayAdapter().apply { hold = true }
    val operations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    val dispatcher = OperationDispatcher(operations.handlers())
    val target = RecordingTarget()
    dispatcher.dispatch(WalletOperations.OPERATION_PAY_WITH_AMAZON_PAY, """{"options":{}}""", target)

    operations.onHostDestroyed()
    operations.onHostDestroyed()
    adapter.callback?.onSuccess(PaymentCallbackData("pay_late", null, null, JSONObject()))
    val afterDestroy = RecordingTarget()
    dispatcher.dispatch(WalletOperations.OPERATION_PAY_WITH_AMAZON_PAY, """{"options":{}}""", afterDestroy)

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertNull(target.value)
    assertEquals(1, target.settlementCount)
    assertEquals("E_UNAVAILABLE", afterDestroy.error?.code)
    assertEquals(1, adapter.destroyCount)
  }

  @Test
  fun `Amazon Pay shares interactive ownership with normal payment flows`() {
    val coordinator = InteractiveOperationCoordinator()
    val normalPayment = Settlement.once(RecordingTarget())
    assertEquals(true, coordinator.claim(normalPayment))
    val adapter = FakeAmazonPayAdapter()
    val blockedAmazonPay = RecordingTarget()
    OperationDispatcher(
      WalletOperations({ true }, adapter, FakeTimeoutScheduler(), interactiveOperations = coordinator).handlers(),
    ).dispatch(WalletOperations.OPERATION_PAY_WITH_AMAZON_PAY, """{"options":{}}""", blockedAmazonPay)

    assertEquals("E_BUSY", blockedAmazonPay.error?.code)
    assertNull(adapter.callback)

    normalPayment.resolve("{}")
    adapter.hold = true
    val amazonPay = RecordingTarget()
    OperationDispatcher(
      WalletOperations({ true }, adapter, FakeTimeoutScheduler(), interactiveOperations = coordinator).handlers(),
    ).dispatch(WalletOperations.OPERATION_PAY_WITH_AMAZON_PAY, """{"options":{}}""", amazonPay)
    val blockedNormalPayment = RecordingTarget()
    coordinator.claim(Settlement.once(blockedNormalPayment))

    assertEquals("E_BUSY", blockedNormalPayment.error?.code)
  }

  @Test
  fun `Amazon Pay releases shared ownership on every terminal path`() {
    listOf("success", "failure", "throw", "timeout", "host teardown").forEach { terminalPath ->
      val coordinator = InteractiveOperationCoordinator()
      val scheduler = FakeTimeoutScheduler()
      val adapter = FakeAmazonPayAdapter().apply {
        hold = terminalPath in setOf("timeout", "host teardown")
        throwOnPay = terminalPath == "throw"
        if (terminalPath == "failure") {
          error = NativeAdapterError("FAILED", "failed", JSONObject())
        }
      }
      val operations = WalletOperations(
        { true },
        adapter,
        scheduler,
        interactiveOperations = coordinator,
      )
      val payment = RecordingTarget()
      OperationDispatcher(operations.handlers()).dispatch(
        WalletOperations.OPERATION_PAY_WITH_AMAZON_PAY,
        """{"options":{}}""",
        payment,
      )

      when (terminalPath) {
        "timeout" -> scheduler.fire()
        "host teardown" -> operations.onHostDestroyed()
      }

      val next = RecordingTarget()
      assertEquals(terminalPath, true, coordinator.claim(Settlement.once(next)))
      assertNull(terminalPath, next.error)
      assertEquals(terminalPath, 1, payment.settlementCount)
    }
  }

  private fun dispatch(
    payload: String,
    checker: CredInstallationChecker,
    amazonPayAdapter: AmazonPayHostAdapter? = FakeAmazonPayAdapter(),
    scheduler: FakeTimeoutScheduler = FakeTimeoutScheduler(),
  ): RecordingTarget {
    val target = RecordingTarget()
    OperationDispatcher(
      WalletOperations(
        checker,
        amazonPayAdapter,
        scheduler,
        InteractiveOperationCoordinator(),
      ).handlers(),
    )
      .dispatch(
        if (payload.contains("options")) {
          WalletOperations.OPERATION_PAY_WITH_AMAZON_PAY
        } else {
          WalletOperations.OPERATION_IS_CRED_INSTALLED
        },
        payload,
        target,
      )
    return target
  }
}

private class FakeAmazonPayAdapter : AmazonPayHostAdapter {
  var callback: NativePaymentResultCallback? = null
  var success = PaymentCallbackData("pay_amazon", null, null, JSONObject())
  var error: NativeAdapterError? = null
  var hold = false
  var throwOnPay = false
  var destroyCount = 0

  override fun pay(options: JSONObject, callback: NativePaymentResultCallback) {
    this.callback = callback
    if (throwOnPay) error("sensitive payment fixture")
    if (hold) return
    val failure = error
    if (failure == null) {
      callback.onSuccess(success)
    } else {
      callback.onFailure(failure)
    }
  }

  override fun destroy() {
    destroyCount += 1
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

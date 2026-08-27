package com.sadbytes.razorpaycustomui.wallets

import android.app.Activity
import android.content.Intent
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
import org.junit.Assert.assertSame
import org.junit.Test
import org.mockito.Mockito.mock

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
  fun `Amazon Pay stays unavailable until an Activity attaches`() {
    val adapter = FakeAmazonPayAdapter()
    val operations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    val target = RecordingTarget()

    OperationDispatcher(operations.handlers()).dispatchAmazonPay("""{"options":{}}""", target)

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertNull(adapter.callback)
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
  fun `Amazon Pay timeout permits retry and ignores the old callback`() {
    val scheduler = FakeTimeoutScheduler()
    val adapter = FakeAmazonPayAdapter().apply { hold = true }
    val operations = WalletOperations(
      { true },
      adapter,
      scheduler,
      InteractiveOperationCoordinator(),
    )
    operations.onHostResumed(mock(Activity::class.java))
    val dispatcher = OperationDispatcher(operations.handlers())
    val first = RecordingTarget()
    dispatcher.dispatchAmazonPay("""{"options":{}}""", first)
    val oldCallback = adapter.callback

    scheduler.fire()
    adapter.hold = false
    val retry = RecordingTarget()
    dispatcher.dispatchAmazonPay("""{"options":{"amount":200}}""", retry)
    oldCallback?.onSuccess(PaymentCallbackData("pay_late", null, null, JSONObject()))

    assertEquals("E_SDK", first.error?.code)
    assertEquals("pay_amazon", JSONObject(retry.value!!).getString("paymentId"))
    assertEquals(1, first.settlementCount)
    assertEquals(1, retry.settlementCount)
    assertEquals(0, adapter.destroyCount)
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
  fun `Amazon Pay reattaches after host recreation and forwards Activity results`() {
    val firstActivity = mock(Activity::class.java)
    val secondActivity = mock(Activity::class.java)
    val resultData = mock(Intent::class.java)
    val adapter = FakeAmazonPayAdapter().apply { hold = true }
    val operations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    val dispatcher = OperationDispatcher(operations.handlers())
    operations.onHostResumed(firstActivity)
    val target = RecordingTarget()
    dispatcher.dispatchAmazonPay("""{"options":{}}""", target)
    val oldCallback = adapter.callback

    operations.onHostDestroyed()
    operations.onHostDestroyed()
    val beforeResume = RecordingTarget()
    dispatcher.dispatchAmazonPay("""{"options":{}}""", beforeResume)
    operations.onHostResumed(secondActivity)
    operations.onActivityResult(secondActivity, 41, 42, resultData)
    adapter.hold = false
    val afterResume = RecordingTarget()
    dispatcher.dispatchAmazonPay("""{"options":{}}""", afterResume)
    oldCallback?.onSuccess(PaymentCallbackData("pay_late", null, null, JSONObject()))

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertNull(target.value)
    assertEquals(1, target.settlementCount)
    assertEquals("E_UNAVAILABLE", beforeResume.error?.code)
    assertEquals("pay_amazon", JSONObject(afterResume.value!!).getString("paymentId"))
    assertEquals(listOf(firstActivity, secondActivity), adapter.attachedActivities)
    assertEquals(1, adapter.detachCount)
    assertEquals(1, adapter.activityResultCount)
    assertSame(secondActivity, adapter.resultActivity)
    assertSame(resultData, adapter.resultData)
    assertEquals(0, adapter.destroyCount)
  }

  @Test
  fun `Amazon Pay ignores duplicate resumes for the same Activity`() {
    val activity = mock(Activity::class.java)
    val adapter = FakeAmazonPayAdapter()
    val operations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )

    operations.onHostResumed(activity)
    operations.onHostResumed(activity)
    operations.onActivityResult(activity, 41, 42, null)

    assertEquals(listOf(activity), adapter.attachedActivities)
    assertEquals(0, adapter.detachCount)
    assertEquals(1, adapter.activityResultCount)
  }

  @Test
  fun `Amazon Pay detaches the old Activity before attaching its replacement`() {
    val firstActivity = mock(Activity::class.java)
    val secondActivity = mock(Activity::class.java)
    val adapter = FakeAmazonPayAdapter()
    val operations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )

    operations.onHostResumed(firstActivity)
    operations.onHostResumed(secondActivity)
    operations.onActivityResult(firstActivity, 41, 42, null)
    operations.onActivityResult(secondActivity, 41, 42, null)

    assertEquals(listOf(firstActivity, DETACH, secondActivity), adapter.lifecycleEvents)
    assertEquals(1, adapter.detachCount)
    assertEquals(1, adapter.activityResultCount)
    assertSame(secondActivity, adapter.resultActivity)
  }

  @Test
  fun `Amazon Pay failed replacement stays unavailable and can retry`() {
    val firstActivity = mock(Activity::class.java)
    val secondActivity = mock(Activity::class.java)
    val adapter = FakeAmazonPayAdapter()
    val operations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    val dispatcher = OperationDispatcher(operations.handlers())
    operations.onHostResumed(firstActivity)
    adapter.failAttachFor = secondActivity

    operations.onHostResumed(secondActivity)
    val unavailable = RecordingTarget()
    dispatcher.dispatchAmazonPay("""{"options":{}}""", unavailable)
    adapter.failAttachFor = null
    operations.onHostResumed(secondActivity)
    val retry = RecordingTarget()
    dispatcher.dispatchAmazonPay("""{"options":{}}""", retry)

    assertEquals("E_UNAVAILABLE", unavailable.error?.code)
    assertEquals("pay_amazon", JSONObject(retry.value!!).getString("paymentId"))
    assertEquals(
      listOf(firstActivity, DETACH, secondActivity, DETACH, secondActivity),
      adapter.lifecycleEvents,
    )
  }

  @Test
  fun `Amazon Pay host loss during replacement detach prevents stale attach`() {
    val firstActivity = mock(Activity::class.java)
    val secondActivity = mock(Activity::class.java)
    val adapter = FakeAmazonPayAdapter()
    val operations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    operations.onHostResumed(firstActivity)
    adapter.onDetach = {
      adapter.onDetach = null
      operations.onHostDestroyed()
    }

    operations.onHostResumed(secondActivity)
    val unavailable = RecordingTarget()
    OperationDispatcher(operations.handlers()).dispatchAmazonPay("""{"options":{}}""", unavailable)

    assertEquals("E_UNAVAILABLE", unavailable.error?.code)
    assertEquals(listOf(firstActivity, DETACH), adapter.lifecycleEvents)
  }

  @Test
  fun `Amazon Pay keeps the newest replacement when attach is superseded`() {
    val firstActivity = mock(Activity::class.java)
    val secondActivity = mock(Activity::class.java)
    val adapter = FakeAmazonPayAdapter()
    lateinit var operations: WalletOperations
    adapter.onAttach = {
      adapter.onAttach = null
      operations.onHostResumed(secondActivity)
    }
    operations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )

    operations.onHostResumed(firstActivity)
    operations.onActivityResult(secondActivity, 41, 42, null)

    assertEquals(listOf(firstActivity, DETACH, secondActivity), adapter.lifecycleEvents)
    assertEquals(1, adapter.activityResultCount)
    assertSame(secondActivity, adapter.resultActivity)
  }

  @Test
  fun `Amazon Pay bridge invalidation destroys once and cannot reattach`() {
    val activity = mock(Activity::class.java)
    val adapter = FakeAmazonPayAdapter()
    val operations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    val dispatcher = OperationDispatcher(operations.handlers())
    operations.onHostResumed(activity)

    operations.invalidate()
    operations.invalidate()
    operations.onHostResumed(mock(Activity::class.java))
    operations.onActivityResult(activity, 1, 2, null)
    val afterInvalidate = RecordingTarget()
    dispatcher.dispatchAmazonPay("""{"options":{}}""", afterInvalidate)

    assertEquals("E_UNAVAILABLE", afterInvalidate.error?.code)
    assertEquals(1, adapter.attachedActivities.size)
    assertEquals(1, adapter.detachCount)
    assertEquals(0, adapter.activityResultCount)
    assertEquals(1, adapter.destroyCount)
  }

  @Test
  fun `Amazon Pay detaches a stale Activity when invalidation wins during attach`() {
    val activity = mock(Activity::class.java)
    val adapter = FakeAmazonPayAdapter()
    lateinit var operations: WalletOperations
    adapter.onAttach = { operations.invalidate() }
    operations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )

    operations.onHostResumed(activity)
    val unavailable = RecordingTarget()
    OperationDispatcher(operations.handlers()).dispatchAmazonPay("""{"options":{}}""", unavailable)

    assertEquals("E_UNAVAILABLE", unavailable.error?.code)
    assertEquals(1, adapter.detachCount)
    assertEquals(1, adapter.destroyCount)
    assertEquals(listOf(activity, DETACH, DESTROY), adapter.lifecycleEvents)
  }

  @Test
  fun `Amazon Pay forwards keyId through the compatible pay overload`() {
    val adapter = FakeAmazonPayAdapter()

    val target = dispatch("""{"options":{}}""", { true }, adapter)

    assertEquals("rzp_test_key", adapter.keyId)
    assertEquals("pay_amazon", JSONObject(target.value!!).getString("paymentId"))
  }

  @Test
  fun `Amazon Pay shares interactive ownership with normal payment flows`() {
    val coordinator = InteractiveOperationCoordinator()
    val normalPayment = Settlement.once(RecordingTarget())
    assertEquals(true, coordinator.claim(normalPayment))
    val adapter = FakeAmazonPayAdapter()
    val blockedAmazonPay = RecordingTarget()
    val blockedOperations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      interactiveOperations = coordinator,
    )
    blockedOperations.onHostResumed(mock(Activity::class.java))
    OperationDispatcher(blockedOperations.handlers())
      .dispatchAmazonPay("""{"options":{}}""", blockedAmazonPay)

    assertEquals("E_BUSY", blockedAmazonPay.error?.code)
    assertNull(adapter.callback)

    normalPayment.resolve("{}")
    adapter.hold = true
    val amazonPay = RecordingTarget()
    val activeOperations = WalletOperations(
      { true },
      adapter,
      FakeTimeoutScheduler(),
      interactiveOperations = coordinator,
    )
    activeOperations.onHostResumed(mock(Activity::class.java))
    OperationDispatcher(activeOperations.handlers()).dispatchAmazonPay("""{"options":{}}""", amazonPay)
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
      operations.onHostResumed(mock(Activity::class.java))
      val payment = RecordingTarget()
      OperationDispatcher(operations.handlers()).dispatchAmazonPay("""{"options":{}}""", payment)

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
    val operations = WalletOperations(
      checker,
      amazonPayAdapter,
      scheduler,
      InteractiveOperationCoordinator(),
    )
    operations.onHostResumed(mock(Activity::class.java))
    val dispatcher = OperationDispatcher(operations.handlers())
    if (payload.contains("options")) {
      dispatcher.dispatchAmazonPay(payload, target)
    } else {
      dispatcher.dispatch(WalletOperations.OPERATION_IS_CRED_INSTALLED, payload, target)
    }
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
  var keyId: String? = null
  val attachedActivities = mutableListOf<Activity>()
  var detachCount = 0
  var activityResultCount = 0
  var resultActivity: Activity? = null
  var resultData: Intent? = null
  var onAttach: (() -> Unit)? = null
  var onDetach: (() -> Unit)? = null
  var failAttachFor: Activity? = null
  val lifecycleEvents = mutableListOf<Any>()

  override fun attachActivity(activity: Activity) {
    attachedActivities += activity
    lifecycleEvents += activity
    onAttach?.invoke()
    if (failAttachFor === activity) error("attach failed")
  }

  override fun detachActivity() {
    detachCount += 1
    lifecycleEvents += DETACH
    onDetach?.invoke()
  }

  override fun onActivityResult(
    activity: Activity,
    requestCode: Int,
    resultCode: Int,
    data: Intent?,
  ) {
    activityResultCount += 1
    resultActivity = activity
    resultData = data
  }

  override fun pay(keyId: String, options: JSONObject, callback: NativePaymentResultCallback) {
    this.keyId = keyId
    pay(options, callback)
  }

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
    lifecycleEvents += DESTROY
  }
}

private const val DETACH = "detach"
private const val DESTROY = "destroy"

private fun OperationDispatcher.dispatchAmazonPay(payload: String, target: RecordingTarget) {
  dispatch(
    WalletOperations.OPERATION_PAY_WITH_AMAZON_PAY,
    JSONObject(payload).put("keyId", "rzp_test_key").toString(),
    target,
  )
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

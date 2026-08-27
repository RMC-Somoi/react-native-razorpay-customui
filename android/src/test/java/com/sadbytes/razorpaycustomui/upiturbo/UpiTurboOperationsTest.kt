package com.sadbytes.razorpaycustomui.upiturbo

import android.app.Activity
import android.content.Intent
import com.sadbytes.razorpaycustomui.dispatch.OperationDispatcher
import com.sadbytes.razorpaycustomui.dispatch.RecordingTarget
import com.sadbytes.razorpaycustomui.host.NativeAdapterError
import com.sadbytes.razorpaycustomui.host.NativeJsonResultCallback
import com.sadbytes.razorpaycustomui.host.NativePaymentResultCallback
import com.sadbytes.razorpaycustomui.host.UpiTurboHostAdapter
import com.sadbytes.razorpaycustomui.lifecycle.NativeOperationTimeoutScheduler
import com.sadbytes.razorpaycustomui.lifecycle.InteractiveOperationCoordinator
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import com.sadbytes.razorpaycustomui.lifecycle.TimeoutCancellation
import com.sadbytes.razorpaycustomui.sdk.PaymentCallbackData
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.mockito.Mockito.mock

class UpiTurboOperationsTest {
  @Test
  fun `missing adapter rejects unavailable`() {
    val target = dispatch(
      null,
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token"}""",
    )

    assertEquals("E_UNAVAILABLE", target.error?.code)
  }

  @Test
  fun `initialize stays unavailable until an Activity attaches`() {
    val adapter = FakeUpiTurboAdapter()
    val operations = UpiTurboOperations(
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    val target = RecordingTarget()

    OperationDispatcher(operations.handlers()).dispatchWithKey(
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token"}""",
      target,
    )

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertEquals(0, adapter.callCount)
  }

  @Test
  fun `initialize is required once before other operations`() {
    val adapter = FakeUpiTurboAdapter()
    val bridge = TurboBridge(adapter)
    val beforeInitialize = bridge.dispatch(
      adapter,
      UpiTurboOperations.OPERATION_ACCOUNTS,
      """{"action":"getLinked"}""",
    )
    val initialized = bridge.dispatch(
      adapter,
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token","customerId":"cust_123"}""",
    )
    val duplicateInitialize = bridge.dispatch(
      adapter,
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token_2"}""",
    )

    assertEquals("E_INVALID_STATE", beforeInitialize.error?.code)
    assertEquals(true, JSONObject(initialized.value!!).getBoolean("success"))
    assertEquals("session_token", adapter.token)
    assertEquals("cust_123", adapter.options?.getString("customerId"))
    assertEquals("E_INVALID_STATE", duplicateInitialize.error?.code)
  }

  @Test
  fun `rejects adapter id and legacy token or options envelopes`() {
    val adapter = FakeUpiTurboAdapter()
    val bridge = TurboBridge(adapter)
    val adapterId = bridge.dispatch(
      adapter,
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"adapterId":"host","sessionToken":"session_token"}""",
    )
    val legacyToken = bridge.dispatch(
      adapter,
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"token":"session_token"}""",
    )
    val nestedOptions = bridge.dispatch(
      adapter,
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token","options":{}}""",
    )

    assertEquals("E_INVALID_ARGUMENT", adapterId.error?.code)
    assertEquals("E_INVALID_ARGUMENT", legacyToken.error?.code)
    assertEquals("E_INVALID_ARGUMENT", nestedOptions.error?.code)
  }

  @Test
  fun `semantic action operations validate actions and return data`() {
    val adapter = FakeUpiTurboAdapter()
    val bridge = TurboBridge(adapter)
    bridge.dispatch(adapter, UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token"}""")

    val accounts = bridge.dispatch(
      adapter,
      UpiTurboOperations.OPERATION_ACCOUNTS,
      """{"action":"getLinked","includeInactive":true}""",
    )
    val linkedBank = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"getLinkedBank"}""")
    val linkAccount = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"link","account":{"id":"acc_1"}}""")
    val linkWithUi = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"linkWithUi"}""")
    val manageAccounts = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"manage"}""")
    val prefetch = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"prefetch"}""")
    val prefetchWithUi = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"prefetchWithUi"}""")
    val delinkAccount = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"delink","account":{"id":"acc_1"}}""")
    val balance = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_BALANCE, """{"account":{"id":"acc_1"}}""")
    val pinSetWithUi = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_PIN, """{"action":"setWithUi","account":{"id":"acc_1"}}""")
    val pinReset = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_PIN, """{"action":"reset","account":{"id":"acc_1"}}""")
    val pinChange = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_PIN, """{"action":"change","account":{"id":"acc_1"},"ui":true}""")
    val tpvConfigure = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_TPV, """{"action":"configure","bankAccount":{"id":"bank_1"}}""")
    val tpvLink = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_TPV, """{"action":"link","bankAccount":{"id":"bank_1"}}""")
    val tpvLinkWithUi = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_TPV, """{"action":"linkWithUi","bankAccount":{"id":"bank_1"}}""")
    val mandateCreate = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_MANDATES, """{"action":"create","requestBody":{"amount":100}}""")
    val mandateGet = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_MANDATES, """{"action":"get","mandateId":"mandate_1"}""")
    val mandateList = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_MANDATES, """{"action":"list"}""")
    val mandateUpdate = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_MANDATES, """{"action":"update","requestBody":{"amount":200}}""")
    val mandateManage = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_MANDATES, """{"action":"manage"}""")
    val invalidAction = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_PIN, """{"action":"create"}""")
    val missingRequired = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_BALANCE, """{}""")
    val nestedOptions = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_TPV, """{"action":"link","options":{"bankAccount":"bank"}}""")

    assertEquals("accounts:getLinked", JSONObject(accounts.value!!).getJSONObject("data").getString("operation"))
    assertEquals(false, JSONObject(accounts.value!!).getJSONObject("data").has("token"))
    assertEquals("accounts:getLinkedBank", JSONObject(linkedBank.value!!).getJSONObject("data").getString("operation"))
    assertEquals("accounts:link", JSONObject(linkAccount.value!!).getJSONObject("data").getString("operation"))
    assertEquals("accounts:linkWithUi", JSONObject(linkWithUi.value!!).getJSONObject("data").getString("operation"))
    assertEquals("accounts:manage", JSONObject(manageAccounts.value!!).getJSONObject("data").getString("operation"))
    assertEquals("accounts:prefetch", JSONObject(prefetch.value!!).getJSONObject("data").getString("operation"))
    assertEquals("accounts:prefetchWithUi", JSONObject(prefetchWithUi.value!!).getJSONObject("data").getString("operation"))
    assertEquals("accounts:delink", JSONObject(delinkAccount.value!!).getJSONObject("data").getString("operation"))
    assertEquals("balance:get", JSONObject(balance.value!!).getJSONObject("data").getString("operation"))
    assertEquals("pin:setWithUi", JSONObject(pinSetWithUi.value!!).getJSONObject("data").getString("operation"))
    assertEquals("pin:reset", JSONObject(pinReset.value!!).getJSONObject("data").getString("operation"))
    assertEquals("pin:change", JSONObject(pinChange.value!!).getJSONObject("data").getString("operation"))
    assertEquals("tpv:configure", JSONObject(tpvConfigure.value!!).getJSONObject("data").getString("operation"))
    assertEquals("tpv:link", JSONObject(tpvLink.value!!).getJSONObject("data").getString("operation"))
    assertEquals("tpv:linkWithUi", JSONObject(tpvLinkWithUi.value!!).getJSONObject("data").getString("operation"))
    assertEquals("mandates:create", JSONObject(mandateCreate.value!!).getJSONObject("data").getString("operation"))
    assertEquals("mandates:get", JSONObject(mandateGet.value!!).getJSONObject("data").getString("operation"))
    assertEquals("mandates:list", JSONObject(mandateList.value!!).getJSONObject("data").getString("operation"))
    assertEquals("mandates:update", JSONObject(mandateUpdate.value!!).getJSONObject("data").getString("operation"))
    assertEquals("mandates:manage", JSONObject(mandateManage.value!!).getJSONObject("data").getString("operation"))
    assertEquals("acc_1", adapter.optionsByOperation["balance:get"]?.getJSONObject("account")?.getString("id"))
    assertEquals("bank_1", adapter.optionsByOperation["tpv:link"]?.getJSONObject("bankAccount")?.getString("id"))
    assertEquals("E_INVALID_ARGUMENT", invalidAction.error?.code)
    assertEquals("E_INVALID_ARGUMENT", missingRequired.error?.code)
    assertEquals("E_INVALID_ARGUMENT", nestedOptions.error?.code)
  }

  @Test
  fun `semantic responses use a UPI Turbo specific allowlist`() {
    val adapter = FakeUpiTurboAdapter().apply {
      jsonSuccess = JSONObject(
        """{
          "operation":"accounts:getLinked",
          "status":"linked",
          "linked":true,
          "balance":"1000",
          "pin":"set",
          "configured":true,
          "mandate":"created",
          "vpa":"customer@upi",
          "sessionToken":"session_secret",
          "contact":"9000000000",
          "success":true,
          "account":{"id":"account_1"},
          "metadata":{"status":"linked"},
          "unknown":"drop"
        }""".trimIndent(),
      )
    }
    val bridge = TurboBridge(adapter)
    bridge.dispatch(adapter, UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token"}""")

    val target = bridge.dispatch(
      adapter,
      UpiTurboOperations.OPERATION_ACCOUNTS,
      """{"action":"getLinked"}""",
    )
    val data = JSONObject(target.value!!).getJSONObject("data")

    assertEquals("accounts:getLinked", data.getString("operation"))
    assertEquals("linked", data.getString("status"))
    assertEquals(true, data.getBoolean("linked"))
    assertEquals("1000", data.getString("balance"))
    assertEquals("set", data.getString("pin"))
    assertEquals(true, data.getBoolean("configured"))
    assertEquals("created", data.getString("mandate"))
    assertEquals(7, data.length())
    for (key in listOf("vpa", "sessionToken", "contact", "success", "account", "metadata", "unknown")) {
      assertFalse(data.has(key))
    }
  }

  @Test
  fun `literal TS payload fixtures reject Android only action names`() {
    val adapter = FakeUpiTurboAdapter()
    val bridge = TurboBridge(adapter)
    bridge.dispatch(adapter, UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token"}""")

    val accountList = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"list"}""")
    val accountSelect = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"select","account":{"id":"acc_1"}}""")
    val accountRefresh = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"refresh"}""")
    val pinSet = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_PIN, """{"action":"set","account":{"id":"acc_1"}}""")
    val tpvValidate = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_TPV, """{"action":"validate","bankAccount":{"id":"bank_1"}}""")
    val tpvClear = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_TPV, """{"action":"clear"}""")
    val mandateStatus = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_MANDATES, """{"action":"status","mandateId":"mandate_1"}""")
    val mandateRevoke = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_MANDATES, """{"action":"revoke","mandateId":"mandate_1"}""")
    val mandatePause = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_MANDATES, """{"action":"pause","mandateId":"mandate_1"}""")
    val mandateResume = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_MANDATES, """{"action":"resume","mandateId":"mandate_1"}""")
    val balanceWithAction = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_BALANCE, """{"action":"get","account":{"id":"acc_1"}}""")

    listOf(
      accountList,
      accountSelect,
      accountRefresh,
      pinSet,
      tpvValidate,
      tpvClear,
      mandateStatus,
      mandateRevoke,
      mandatePause,
      mandateResume,
      balanceWithAction,
    ).forEach { target ->
      assertEquals("E_INVALID_ARGUMENT", target.error?.code)
    }
  }

  @Test
  fun `one pending turbo call at a time with timeout and late callback ignored`() {
    val scheduler = FakeTimeoutScheduler()
    val adapter = FakeUpiTurboAdapter().apply { holdNextJson = true }
    val dispatcher = dispatcher(adapter, scheduler)
    val initialize = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token"}""", initialize)
    val concurrent = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"getLinked"}""", concurrent)

    val oldCallback = adapter.jsonCallback
    scheduler.fire()
    val afterTimeout = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token_2"}""", afterTimeout)
    oldCallback?.onSuccess(JSONObject("""{"late":true}"""))

    assertEquals("E_BUSY", concurrent.error?.code)
    assertEquals("E_SDK", initialize.error?.code)
    assertEquals(true, JSONObject(afterTimeout.value!!).getBoolean("success"))
    assertEquals(1, initialize.settlementCount)
    assertEquals(1, afterTimeout.settlementCount)
    assertEquals(0, adapter.destroyCount)
  }

  @Test
  fun `update session clear destroy and teardown state rules`() {
    val activity = mock(Activity::class.java)
    val scheduler = FakeTimeoutScheduler()
    val adapter = FakeUpiTurboAdapter()
    val operations = UpiTurboOperations(adapter, scheduler, InteractiveOperationCoordinator())
    val dispatcher = OperationDispatcher(operations.handlers())
    operations.onHostResumed(activity)
    val initialize = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token"}""", initialize)
    val update = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_UPDATE_SESSION, """{"sessionToken":"updated_token"}""", update)
    val clear = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_CLEAR, """{"keyId":"rzp_test_key"}""", clear)
    val afterClear = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_BALANCE, """{"account":{"id":"acc_1"}}""", afterClear)
    val reinitialize = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token_2"}""", reinitialize)
    val destroy = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_DESTROY, """{"keyId":"rzp_test_key"}""", destroy)
    val afterDestroy = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"getLinked"}""", afterDestroy)
    val afterDestroyInitialize = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token_3"}""", afterDestroyInitialize)
    val duplicateDestroy = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_DESTROY, """{"keyId":"rzp_test_key"}""", duplicateDestroy)
    val invalidClear = RecordingTarget()
    dispatcher.dispatch(UpiTurboOperations.OPERATION_CLEAR, "{}", invalidClear)
    operations.onHostDestroyed()
    operations.invalidate()
    operations.onHostResumed(mock(Activity::class.java))

    assertEquals("updated_token", adapter.updatedToken)
    assertEquals(true, JSONObject(clear.value!!).getBoolean("success"))
    assertEquals("E_INVALID_STATE", afterClear.error?.code)
    assertEquals(true, JSONObject(reinitialize.value!!).getBoolean("success"))
    assertEquals(true, JSONObject(destroy.value!!).getBoolean("success"))
    assertEquals("E_UNAVAILABLE", afterDestroy.error?.code)
    assertEquals("E_UNAVAILABLE", afterDestroyInitialize.error?.code)
    assertEquals("E_UNAVAILABLE", duplicateDestroy.error?.code)
    assertEquals("E_INVALID_ARGUMENT", invalidClear.error?.code)
    assertEquals(1, adapter.clearCount)
    assertEquals(1, adapter.destroyCount)
    assertEquals(1, adapter.detachCount)
    assertEquals(1, adapter.attachedActivities.size)
  }

  @Test
  fun `payment submit returns redacted payment envelope`() {
    val adapter = FakeUpiTurboAdapter().apply {
      paymentSuccess = PaymentCallbackData(
        paymentId = "pay_123",
        orderId = "order_123",
        signature = "signature_secret",
        data = JSONObject("""{"method":"upi","vpa":"customer@upi","metadata":{"otp":"123456","status":"done"}}"""),
      )
    }
    val bridge = TurboBridge(adapter)
    bridge.dispatch(adapter, UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token"}""")
    val target = bridge.dispatch(
      adapter,
      UpiTurboOperations.OPERATION_PAYMENT_SUBMIT,
      """{"options":{"amount":1000,"uiAction":"collect"}}""",
    )

    val value = JSONObject(target.value!!)
    assertEquals("pay_123", value.getString("paymentId"))
    assertEquals("order_123", value.getString("orderId"))
    assertEquals("signature_secret", value.getString("signature"))
    assertEquals("upi", value.getJSONObject("data").getString("method"))
    assertEquals(false, value.getJSONObject("data").has("vpa"))
    assertEquals(false, value.getJSONObject("data").getJSONObject("metadata").has("otp"))
    assertEquals("done", value.getJSONObject("data").getJSONObject("metadata").getString("status"))
  }

  @Test
  fun `adapter errors map to fixed public errors without raw details`() {
    val adapter = FakeUpiTurboAdapter()
    val bridge = TurboBridge(adapter)
    bridge.dispatch(adapter, UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token"}""")
    adapter.apply {
      jsonError = NativeAdapterError(
        code = "HOST_SECRET",
        message = "raw token leaked",
        data = JSONObject("""{"token":"secret","safe":"ignored"}"""),
      )
      paymentError = NativeAdapterError(
        code = "HOST_PAYMENT",
        message = "raw payment failure",
        data = JSONObject("""{"vpa":"customer@upi"}"""),
      )
    }
    val semantic = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"getLinked"}""")
    val payment = bridge.dispatch(adapter, UpiTurboOperations.OPERATION_PAYMENT_SUBMIT, """{"options":{}}""")

    assertEquals("E_SDK", semantic.error?.code)
    assertEquals("Razorpay could not complete the UPI Turbo operation.", semantic.error?.message)
    assertNull(semantic.error?.details)
    assertEquals("E_PAYMENT_FAILED", payment.error?.code)
    assertEquals("Razorpay could not complete the payment.", payment.error?.message)
    assertNull(payment.error?.details)
  }

  @Test
  fun `host teardown permits reinitialization on a recreated Activity`() {
    val firstActivity = mock(Activity::class.java)
    val secondActivity = mock(Activity::class.java)
    val resultData = mock(Intent::class.java)
    val adapter = FakeUpiTurboAdapter().apply { holdNextJson = true }
    val operations = UpiTurboOperations(
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    val dispatcher = OperationDispatcher(operations.handlers())
    operations.onHostResumed(firstActivity)
    val target = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token"}""", target)
    val oldCallback = adapter.jsonCallback

    operations.onHostDestroyed()
    operations.onHostDestroyed()
    val beforeResume = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token_2"}""", beforeResume)
    operations.onHostResumed(secondActivity)
    operations.onActivityResult(secondActivity, 51, 52, resultData)
    val afterResume = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token_3"}""", afterResume)
    oldCallback?.onSuccess(JSONObject("""{"late":true}"""))

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertEquals("E_UNAVAILABLE", beforeResume.error?.code)
    assertEquals(true, JSONObject(afterResume.value!!).getBoolean("success"))
    assertEquals(1, target.settlementCount)
    assertEquals(listOf(firstActivity, secondActivity), adapter.attachedActivities)
    assertEquals(1, adapter.detachCount)
    assertEquals(1, adapter.activityResultCount)
    assertSame(secondActivity, adapter.resultActivity)
    assertSame(resultData, adapter.resultData)
    assertEquals(0, adapter.destroyCount)
  }

  @Test
  fun `UPI Turbo ignores duplicate resumes for the same Activity`() {
    val activity = mock(Activity::class.java)
    val adapter = FakeUpiTurboAdapter()
    val operations = UpiTurboOperations(
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )

    operations.onHostResumed(activity)
    operations.onHostResumed(activity)
    operations.onActivityResult(activity, 51, 52, null)

    assertEquals(listOf(activity), adapter.attachedActivities)
    assertEquals(0, adapter.detachCount)
    assertEquals(1, adapter.activityResultCount)
  }

  @Test
  fun `UPI Turbo detaches the old Activity before attaching its replacement`() {
    val firstActivity = mock(Activity::class.java)
    val secondActivity = mock(Activity::class.java)
    val adapter = FakeUpiTurboAdapter()
    val operations = UpiTurboOperations(
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )

    operations.onHostResumed(firstActivity)
    operations.onHostResumed(secondActivity)
    operations.onActivityResult(firstActivity, 51, 52, null)
    operations.onActivityResult(secondActivity, 51, 52, null)

    assertEquals(listOf(firstActivity, DETACH, secondActivity), adapter.lifecycleEvents)
    assertEquals(1, adapter.detachCount)
    assertEquals(1, adapter.activityResultCount)
    assertSame(secondActivity, adapter.resultActivity)
  }

  @Test
  fun `UPI Turbo failed replacement stays unavailable and can retry`() {
    val firstActivity = mock(Activity::class.java)
    val secondActivity = mock(Activity::class.java)
    val adapter = FakeUpiTurboAdapter()
    val operations = UpiTurboOperations(
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    val dispatcher = OperationDispatcher(operations.handlers())
    operations.onHostResumed(firstActivity)
    adapter.failAttachFor = secondActivity

    operations.onHostResumed(secondActivity)
    val unavailable = RecordingTarget()
    dispatcher.dispatchWithKey(
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token"}""",
      unavailable,
    )
    adapter.failAttachFor = null
    operations.onHostResumed(secondActivity)
    val retry = RecordingTarget()
    dispatcher.dispatchWithKey(
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token"}""",
      retry,
    )

    assertEquals("E_UNAVAILABLE", unavailable.error?.code)
    assertEquals(true, JSONObject(retry.value!!).getBoolean("success"))
    assertEquals(
      listOf(firstActivity, DETACH, secondActivity, DETACH, secondActivity),
      adapter.lifecycleEvents,
    )
  }

  @Test
  fun `UPI Turbo invalidation during replacement detach prevents stale attach`() {
    val firstActivity = mock(Activity::class.java)
    val secondActivity = mock(Activity::class.java)
    val adapter = FakeUpiTurboAdapter()
    val operations = UpiTurboOperations(
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    operations.onHostResumed(firstActivity)
    adapter.onDetach = {
      adapter.onDetach = null
      operations.invalidate()
    }

    operations.onHostResumed(secondActivity)
    val unavailable = RecordingTarget()
    OperationDispatcher(operations.handlers()).dispatchWithKey(
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token"}""",
      unavailable,
    )

    assertEquals("E_UNAVAILABLE", unavailable.error?.code)
    assertEquals(listOf(firstActivity, DETACH, DESTROY), adapter.lifecycleEvents)
    assertEquals(1, adapter.destroyCount)
  }

  @Test
  fun `UPI Turbo keeps the newest replacement when attach is superseded`() {
    val firstActivity = mock(Activity::class.java)
    val secondActivity = mock(Activity::class.java)
    val adapter = FakeUpiTurboAdapter()
    lateinit var operations: UpiTurboOperations
    adapter.onAttach = {
      adapter.onAttach = null
      operations.onHostResumed(secondActivity)
    }
    operations = UpiTurboOperations(
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )

    operations.onHostResumed(firstActivity)
    operations.onActivityResult(secondActivity, 51, 52, null)

    assertEquals(listOf(firstActivity, DETACH, secondActivity), adapter.lifecycleEvents)
    assertEquals(1, adapter.activityResultCount)
    assertSame(secondActivity, adapter.resultActivity)
  }

  @Test
  fun `bridge invalidation rejects pending and destroys the adapter once`() {
    val activity = mock(Activity::class.java)
    val adapter = FakeUpiTurboAdapter().apply { holdNextJson = true }
    val operations = UpiTurboOperations(
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    val dispatcher = OperationDispatcher(operations.handlers())
    operations.onHostResumed(activity)
    val pending = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token"}""", pending)
    val oldCallback = adapter.jsonCallback

    operations.invalidate()
    operations.invalidate()
    operations.onHostResumed(mock(Activity::class.java))
    operations.onActivityResult(activity, 1, 2, null)
    oldCallback?.onSuccess(JSONObject("""{"late":true}"""))
    val afterInvalidate = RecordingTarget()
    dispatcher.dispatchWithKey(
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token_2"}""",
      afterInvalidate,
    )

    assertEquals("E_UNAVAILABLE", pending.error?.code)
    assertEquals(1, pending.settlementCount)
    assertEquals("E_UNAVAILABLE", afterInvalidate.error?.code)
    assertEquals(1, adapter.attachedActivities.size)
    assertEquals(1, adapter.detachCount)
    assertEquals(0, adapter.activityResultCount)
    assertEquals(1, adapter.destroyCount)
  }

  @Test
  fun `UPI Turbo detaches a stale Activity when host loss wins during attach`() {
    val activity = mock(Activity::class.java)
    val adapter = FakeUpiTurboAdapter()
    lateinit var operations: UpiTurboOperations
    adapter.onAttach = { operations.onHostDestroyed() }
    operations = UpiTurboOperations(
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )

    operations.onHostResumed(activity)
    val unavailable = RecordingTarget()
    OperationDispatcher(operations.handlers()).dispatchWithKey(
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token"}""",
      unavailable,
    )

    assertEquals("E_UNAVAILABLE", unavailable.error?.code)
    assertEquals(1, adapter.detachCount)
    assertEquals(0, adapter.destroyCount)
  }

  @Test
  fun `destroy rejects busy while pending`() {
    val adapter = FakeUpiTurboAdapter().apply { holdNextJson = true }
    val dispatcher = dispatcher(adapter, FakeTimeoutScheduler())
    val initialize = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token"}""", initialize)
    val destroy = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_DESTROY, """{"keyId":"rzp_test_key"}""", destroy)

    assertEquals("E_BUSY", destroy.error?.code)
  }

  @Test
  fun `UPI Turbo payment shares ownership but non-interactive calls do not claim it`() {
    val coordinator = InteractiveOperationCoordinator()
    val adapter = FakeUpiTurboAdapter()
    val operations = UpiTurboOperations(adapter, FakeTimeoutScheduler(), interactiveOperations = coordinator)
    operations.onHostResumed(mock(Activity::class.java))
    val dispatcher = OperationDispatcher(operations.handlers())
    val initialized = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_INITIALIZE, """{"sessionToken":"session_token"}""", initialized)

    val otp = Settlement.once(RecordingTarget())
    assertEquals(true, coordinator.claim(otp))
    val accounts = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_ACCOUNTS, """{"action":"getLinked"}""", accounts)
    val blockedPayment = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_PAYMENT_SUBMIT, """{"options":{}}""", blockedPayment)

    assertEquals("accounts:getLinked", JSONObject(accounts.value!!).getJSONObject("data").getString("operation"))
    assertEquals("E_BUSY", blockedPayment.error?.code)
    assertNull(adapter.paymentCallback)
  }

  @Test
  fun `UPI Turbo payment releases shared ownership on every terminal path`() {
    listOf("success", "failure", "throw", "timeout", "host teardown").forEach { terminalPath ->
      val coordinator = InteractiveOperationCoordinator()
      val scheduler = FakeTimeoutScheduler()
      val adapter = FakeUpiTurboAdapter()
      val operations = UpiTurboOperations(adapter, scheduler, interactiveOperations = coordinator)
      operations.onHostResumed(mock(Activity::class.java))
      val dispatcher = OperationDispatcher(operations.handlers())
      dispatcher.dispatchWithKey(
        UpiTurboOperations.OPERATION_INITIALIZE,
        """{"sessionToken":"session_token"}""",
        RecordingTarget(),
      )
      adapter.holdPayment = terminalPath in setOf("timeout", "host teardown")
      adapter.throwOnPayment = terminalPath == "throw"
      if (terminalPath == "failure") {
        adapter.paymentError = NativeAdapterError("FAILED", "failed", JSONObject())
      }
      val payment = RecordingTarget()
      dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_PAYMENT_SUBMIT, """{"options":{}}""", payment)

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

  @Test
  fun `different key cannot access a Turbo session while same key callers share it`() {
    val adapter = FakeUpiTurboAdapter()
    val operations = UpiTurboOperations(
      adapter,
      FakeTimeoutScheduler(),
      InteractiveOperationCoordinator(),
    )
    operations.onHostResumed(mock(Activity::class.java))
    val dispatcher = OperationDispatcher(operations.handlers())
    dispatcher.dispatchWithKey(
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token"}""",
      RecordingTarget(),
      OWNER_KEY,
    )
    val callsAfterInitialize = adapter.callCount

    listOf(
      UpiTurboOperations.OPERATION_UPDATE_SESSION to """{"sessionToken":"other_token"}""",
      UpiTurboOperations.OPERATION_ACCOUNTS to """{"action":"getLinked"}""",
      UpiTurboOperations.OPERATION_BALANCE to """{"account":{"id":"acc_1"}}""",
      UpiTurboOperations.OPERATION_PIN to """{"action":"setWithUi","account":{"id":"acc_1"}}""",
      UpiTurboOperations.OPERATION_TPV to """{"action":"link","bankAccount":{"id":"bank_1"}}""",
      UpiTurboOperations.OPERATION_MANDATES to """{"action":"list"}""",
      UpiTurboOperations.OPERATION_PAYMENT_SUBMIT to """{"options":{}}""",
      UpiTurboOperations.OPERATION_CLEAR to "{}",
      UpiTurboOperations.OPERATION_DESTROY to "{}",
    ).forEach { (operation, payload) ->
      val target = RecordingTarget()
      dispatcher.dispatchWithKey(operation, payload, target, OTHER_KEY)

      assertForeignKeyRejected(target)
      assertEquals(operation, callsAfterInitialize, adapter.callCount)
      assertEquals(operation, 0, adapter.clearCount)
      assertEquals(operation, 0, adapter.destroyCount)
    }

    val sameKeyAccounts = RecordingTarget()
    dispatcher.dispatchWithKey(
      UpiTurboOperations.OPERATION_ACCOUNTS,
      """{"action":"getLinked"}""",
      sameKeyAccounts,
      OWNER_KEY,
    )
    assertEquals(
      "accounts:getLinked",
      JSONObject(sameKeyAccounts.value!!).getJSONObject("data").getString("operation"),
    )

    val clear = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_CLEAR, "{}", clear, OWNER_KEY)
    assertEquals(true, JSONObject(clear.value!!).getBoolean("success"))

    val initializeForOtherKey = RecordingTarget()
    dispatcher.dispatchWithKey(
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"other_session"}""",
      initializeForOtherKey,
      OTHER_KEY,
    )
    assertEquals(true, JSONObject(initializeForOtherKey.value!!).getBoolean("success"))

    val destroy = RecordingTarget()
    dispatcher.dispatchWithKey(UpiTurboOperations.OPERATION_DESTROY, "{}", destroy, OTHER_KEY)
    assertEquals(true, JSONObject(destroy.value!!).getBoolean("success"))
    assertEquals(1, adapter.clearCount)
    assertEquals(1, adapter.destroyCount)
  }

  @Test
  fun `different key cannot claim or release the owner payment slot`() {
    var terminalCleanupCount = 0
    val coordinator = InteractiveOperationCoordinator { terminalCleanupCount += 1 }
    val scheduler = FakeTimeoutScheduler()
    val adapter = FakeUpiTurboAdapter().apply { holdPayment = true }
    val operations = UpiTurboOperations(adapter, scheduler, coordinator)
    operations.onHostResumed(mock(Activity::class.java))
    val dispatcher = OperationDispatcher(operations.handlers())
    dispatcher.dispatchWithKey(
      UpiTurboOperations.OPERATION_INITIALIZE,
      """{"sessionToken":"session_token"}""",
      RecordingTarget(),
      OWNER_KEY,
    )

    val foreignBeforePayment = RecordingTarget()
    dispatcher.dispatchWithKey(
      UpiTurboOperations.OPERATION_PAYMENT_SUBMIT,
      """{"options":{}}""",
      foreignBeforePayment,
      OTHER_KEY,
    )
    assertForeignKeyRejected(foreignBeforePayment)
    assertEquals(0, terminalCleanupCount)
    assertNull(adapter.paymentCallback)

    val ownerPayment = RecordingTarget()
    dispatcher.dispatchWithKey(
      UpiTurboOperations.OPERATION_PAYMENT_SUBMIT,
      """{"options":{}}""",
      ownerPayment,
      OWNER_KEY,
    )
    val ownerCallback = adapter.paymentCallback!!
    val callsWithOwnerPaymentPending = adapter.callCount

    listOf(
      UpiTurboOperations.OPERATION_PAYMENT_SUBMIT to """{"options":{}}""",
      UpiTurboOperations.OPERATION_CLEAR to "{}",
      UpiTurboOperations.OPERATION_DESTROY to "{}",
    ).forEach { (operation, payload) ->
      val target = RecordingTarget()
      dispatcher.dispatchWithKey(operation, payload, target, OTHER_KEY)
      assertForeignKeyRejected(target)
    }

    assertEquals(0, ownerPayment.settlementCount)
    assertEquals(callsWithOwnerPaymentPending, adapter.callCount)
    assertEquals(0, adapter.clearCount)
    assertEquals(0, adapter.destroyCount)
    assertEquals(0, terminalCleanupCount)
    assertEquals(true, scheduler.hasPending)

    ownerCallback.onSuccess(PaymentCallbackData("pay_owner", null, null, JSONObject()))

    assertEquals("pay_owner", JSONObject(ownerPayment.value!!).getString("paymentId"))
    assertEquals(1, ownerPayment.settlementCount)
    assertEquals(1, terminalCleanupCount)
    assertEquals(false, scheduler.hasPending)
  }

  private fun assertForeignKeyRejected(target: RecordingTarget) {
    assertEquals("E_INVALID_STATE", target.error?.code)
    assertEquals("UPI Turbo must be initialized before this operation.", target.error?.message)
    assertNull(target.error?.details)
    assertEquals(1, target.settlementCount)
  }

  private fun dispatch(
    adapter: UpiTurboHostAdapter?,
    operation: String,
    payload: String,
    scheduler: FakeTimeoutScheduler = FakeTimeoutScheduler(),
  ): RecordingTarget {
    val target = RecordingTarget()
    dispatcher(adapter, scheduler).dispatchWithKey(operation, payload, target)
    return target
  }

  private fun dispatcher(
    adapter: UpiTurboHostAdapter?,
    scheduler: FakeTimeoutScheduler,
  ): OperationDispatcher {
    val operations = UpiTurboOperations(adapter, scheduler, InteractiveOperationCoordinator())
    operations.onHostResumed(mock(Activity::class.java))
    return OperationDispatcher(operations.handlers())
  }

  companion object {
    private const val OWNER_KEY = "rzp_test_key"
    private const val OTHER_KEY = "rzp_test_other"
  }
}

@RunWith(Parameterized::class)
class UpiTurboRequestValidationTest(
  private val caseName: String,
  private val operation: String,
  private val payload: String,
  private val initializeFirst: Boolean,
) {
  @Test
  fun `invalid payload is rejected before adapter or operation state`() {
    val adapter = FakeUpiTurboAdapter().apply {
      holdNextJson = operation == UpiTurboOperations.OPERATION_PAYMENT_SUBMIT
      holdPayment = operation == UpiTurboOperations.OPERATION_PAYMENT_SUBMIT
    }
    val interactiveOperations = InteractiveOperationCoordinator()
    val operations = UpiTurboOperations(
      adapter,
      FakeTimeoutScheduler(),
      interactiveOperations,
    )
    operations.onHostResumed(mock(Activity::class.java))
    val dispatcher = OperationDispatcher(operations.handlers())

    if (initializeFirst) {
      dispatcher.dispatch(
        UpiTurboOperations.OPERATION_INITIALIZE,
        """{"keyId":"rzp_test_key","sessionToken":"session_token"}""",
        RecordingTarget(),
      )
    }
    val callsBeforeInvalidPayload = adapter.callCount
    val destroyCountBeforeInvalidPayload = adapter.destroyCount
    val target = RecordingTarget()

    dispatcher.dispatch(operation, payload, target)

    assertEquals(caseName, "E_INVALID_ARGUMENT", target.error?.code)
    assertEquals(caseName, callsBeforeInvalidPayload, adapter.callCount)
    assertEquals(caseName, destroyCountBeforeInvalidPayload, adapter.destroyCount)
    assertEquals(caseName, 1, target.settlementCount)
    val nextInteractiveOperation = RecordingTarget()
    assertEquals(
      caseName,
      true,
      interactiveOperations.claim(Settlement.once(nextInteractiveOperation)),
    )
  }

  companion object {
    @JvmStatic
    @Parameterized.Parameters(name = "{0}")
    fun invalidPayloads(): Collection<Array<Any>> = listOf(
      arrayOf(
        "initialize missing keyId",
        UpiTurboOperations.OPERATION_INITIALIZE,
        """{"sessionToken":"session_token"}""",
        false,
      ),
      arrayOf(
        "update session blank keyId",
        UpiTurboOperations.OPERATION_UPDATE_SESSION,
        """{"keyId":" ","sessionToken":"session_token"}""",
        true,
      ),
      arrayOf(
        "accounts missing keyId",
        UpiTurboOperations.OPERATION_ACCOUNTS,
        """{"action":"getLinked"}""",
        true,
      ),
      arrayOf(
        "accounts required account is scalar",
        UpiTurboOperations.OPERATION_ACCOUNTS,
        """{"keyId":"rzp_test_key","action":"link","account":"acc_1"}""",
        true,
      ),
      arrayOf(
        "accounts optional bank account is array",
        UpiTurboOperations.OPERATION_ACCOUNTS,
        """{"keyId":"rzp_test_key","action":"linkWithUi","bankAccount":[]}""",
        true,
      ),
      arrayOf(
        "balance required account is null",
        UpiTurboOperations.OPERATION_BALANCE,
        """{"keyId":"rzp_test_key","account":null}""",
        true,
      ),
      arrayOf(
        "pin optional card is scalar",
        UpiTurboOperations.OPERATION_PIN,
        """{"keyId":"rzp_test_key","action":"reset","account":{},"card":true}""",
        true,
      ),
      arrayOf(
        "tpv required bank account is array",
        UpiTurboOperations.OPERATION_TPV,
        """{"keyId":"rzp_test_key","action":"link","bankAccount":[]}""",
        true,
      ),
      arrayOf(
        "mandate create request body is scalar",
        UpiTurboOperations.OPERATION_MANDATES,
        """{"keyId":"rzp_test_key","action":"create","requestBody":1}""",
        true,
      ),
      arrayOf(
        "mandate optional object is null",
        UpiTurboOperations.OPERATION_MANDATES,
        """{"keyId":"rzp_test_key","action":"update","mandate":null}""",
        true,
      ),
      arrayOf(
        "payment submit blank keyId",
        UpiTurboOperations.OPERATION_PAYMENT_SUBMIT,
        """{"keyId":" ","options":{}}""",
        true,
      ),
      arrayOf(
        "payment submit options is array",
        UpiTurboOperations.OPERATION_PAYMENT_SUBMIT,
        """{"keyId":"rzp_test_key","options":[]}""",
        true,
      ),
      arrayOf(
        "clear has extra field",
        UpiTurboOperations.OPERATION_CLEAR,
        """{"keyId":"rzp_test_key","extra":true}""",
        true,
      ),
      arrayOf(
        "clear blank keyId",
        UpiTurboOperations.OPERATION_CLEAR,
        """{"keyId":" "}""",
        true,
      ),
      arrayOf(
        "destroy blank keyId",
        UpiTurboOperations.OPERATION_DESTROY,
        """{"keyId":" "}""",
        true,
      ),
      arrayOf(
        "destroy has extra field",
        UpiTurboOperations.OPERATION_DESTROY,
        """{"keyId":"rzp_test_key","extra":true}""",
        true,
      ),
    )
  }
}

private class TurboBridge(
  private val adapter: UpiTurboHostAdapter?,
  scheduler: FakeTimeoutScheduler = FakeTimeoutScheduler(),
) {
  private val operations = UpiTurboOperations(adapter, scheduler, InteractiveOperationCoordinator())
  private val dispatcher: OperationDispatcher

  init {
    operations.onHostResumed(mock(Activity::class.java))
    dispatcher = OperationDispatcher(operations.handlers())
  }

  fun dispatch(
    ignoredAdapter: UpiTurboHostAdapter?,
    operation: String,
    payload: String,
  ): RecordingTarget {
    val target = RecordingTarget()
    dispatcher.dispatchWithKey(operation, payload, target)
    return target
  }
}

private fun OperationDispatcher.dispatchWithKey(
  operation: String,
  payload: String,
  target: RecordingTarget,
  keyId: String = "rzp_test_key",
) {
  dispatch(
    operation,
    JSONObject(payload).put("keyId", keyId).toString(),
    target,
  )
}

private class FakeUpiTurboAdapter : UpiTurboHostAdapter {
  var token: String? = null
  var updatedToken: String? = null
  var options: JSONObject? = null
  var jsonCallback: NativeJsonResultCallback? = null
  var paymentCallback: NativePaymentResultCallback? = null
  var holdNextJson = false
  var paymentSuccess = PaymentCallbackData("pay_turbo", null, null, JSONObject("""{"status":"captured"}"""))
  var jsonError: NativeAdapterError? = null
  var paymentError: NativeAdapterError? = null
  var jsonSuccess: JSONObject? = null
  var holdPayment = false
  var throwOnPayment = false
  val optionsByOperation = mutableMapOf<String, JSONObject>()
  var clearCount = 0
  var destroyCount = 0
  var callCount = 0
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

  override fun initialize(token: String, options: JSONObject, callback: NativeJsonResultCallback) {
    callCount += 1
    this.token = token
    this.options = options
    respondJson("initialize", "success", options, callback)
  }

  override fun updateSession(token: String, callback: NativeJsonResultCallback) {
    callCount += 1
    updatedToken = token
    respondJson("updateSession", "success", JSONObject(), callback)
  }

  override fun accounts(action: String, options: JSONObject, callback: NativeJsonResultCallback) =
    respondJson("accounts", action, options, callback).also { callCount += 1 }

  override fun balance(action: String, options: JSONObject, callback: NativeJsonResultCallback) =
    respondJson("balance", action, options, callback).also { callCount += 1 }

  override fun pin(action: String, options: JSONObject, callback: NativeJsonResultCallback) =
    respondJson("pin", action, options, callback).also { callCount += 1 }

  override fun tpv(action: String, options: JSONObject, callback: NativeJsonResultCallback) =
    respondJson("tpv", action, options, callback).also { callCount += 1 }

  override fun mandates(action: String, options: JSONObject, callback: NativeJsonResultCallback) =
    respondJson("mandates", action, options, callback).also { callCount += 1 }

  override fun submitPayment(options: JSONObject, callback: NativePaymentResultCallback) {
    callCount += 1
    paymentCallback = callback
    if (throwOnPayment) error("sensitive payment fixture")
    if (holdPayment) return
    val failure = paymentError
    if (failure == null) {
      callback.onSuccess(paymentSuccess)
    } else {
      callback.onFailure(failure)
    }
  }

  override fun clear(callback: NativeJsonResultCallback) {
    callCount += 1
    clearCount += 1
    respondJson("clear", "success", JSONObject(), callback)
  }

  override fun destroy() {
    callCount += 1
    destroyCount += 1
    lifecycleEvents += DESTROY
  }

  private fun respondJson(
    capability: String,
    action: String,
    options: JSONObject,
    callback: NativeJsonResultCallback,
  ) {
    optionsByOperation["$capability:$action"] = options
    jsonCallback = callback
    if (holdNextJson) {
      holdNextJson = false
      return
    }
    val failure = jsonError
    if (failure == null) {
      callback.onSuccess(
        jsonSuccess ?: JSONObject()
          .put("operation", "$capability:$action")
          .put("token", "adapter-secret"),
      )
    } else {
      callback.onFailure(failure)
    }
  }
}

private const val DETACH = "detach"
private const val DESTROY = "destroy"

private class FakeTimeoutScheduler : NativeOperationTimeoutScheduler {
  private var action: (() -> Unit)? = null
  val hasPending: Boolean
    get() = action != null

  override fun schedule(delayMillis: Long, action: () -> Unit): TimeoutCancellation {
    this.action = action
    return TimeoutCancellation { this.action = null }
  }

  fun fire() {
    action?.invoke()
  }
}

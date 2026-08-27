package com.sadbytes.razorpaycustomui.lifecycle

import android.app.Activity
import android.content.Intent
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdkFactory
import com.sadbytes.razorpaycustomui.sdk.CardValidationResult
import com.sadbytes.razorpaycustomui.sdk.PaymentMethodsResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RazorpaySdkOwnerTest {
  @Test
  fun `rejects when the host Activity is missing`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ null }, factory)

    val error = assertThrows(NativeOperationException::class.java) {
      owner.acquire("rzp_test_key")
    }

    assertEquals("E_UNAVAILABLE", error.nativeError.code)
    assertEquals(0, factory.created.size)
  }

  @Test
  fun `rejects when the host Activity is finishing or destroyed`() {
    listOf(
      activeActivity().also { `when`(it.isFinishing).thenReturn(true) },
      activeActivity().also { `when`(it.isDestroyed).thenReturn(true) },
    ).forEach { activity ->
      val factory = FakeSdkFactory()
      val owner = RazorpaySdkOwner({ activity }, factory)

      val error = assertThrows(NativeOperationException::class.java) {
        owner.acquire("rzp_test_key")
      }

      assertEquals("E_UNAVAILABLE", error.nativeError.code)
      assertEquals(0, factory.created.size)
    }
  }

  @Test
  fun `owns one instance and updates its key for the same Activity`() {
    val activity = activeActivity()
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activity }, factory)

    val first = owner.acquire("rzp_test_first") as FakeSdk
    val second = owner.acquire("rzp_test_second") as FakeSdk

    assertSame(first, second)
    assertEquals(listOf("rzp_test_second"), first.changedKeys)
    assertEquals(1, factory.created.size)
  }

  @Test
  fun `non-interactive acquisition creates immutable-key SDKs`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)

    val first = owner.acquireNonInteractive("rzp_test_first")
    val second = owner.acquireNonInteractive("rzp_test_second")

    assertEquals(2, factory.created.size)
    assertEquals(emptyList<String>(), (first.sdk as FakeSdk).changedKeys)
    assertEquals(emptyList<String>(), (second.sdk as FakeSdk).changedKeys)
  }

  @Test
  fun `host destruction releases every pending non-interactive SDK exactly once`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val firstLease = owner.acquireNonInteractive("rzp_test_first")
    val secondLease = owner.acquireNonInteractive("rzp_test_second")
    val first = firstLease.sdk as FakeSdk
    val second = secondLease.sdk as FakeSdk

    owner.onHostDestroyed()
    owner.onHostDestroyed()
    firstLease.close()
    secondLease.close()

    assertEquals(1, first.releaseCount)
    assertEquals(1, second.releaseCount)
  }

  @Test
  fun `host destruction permits non-interactive acquisition from a later Activity`() {
    var activity = activeActivity()
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activity }, factory)
    val first = owner.acquireNonInteractive("rzp_test_key").sdk as FakeSdk

    owner.onHostDestroyed()
    activity = activeActivity()
    val secondLease = owner.acquireNonInteractive("rzp_test_key")
    val second = secondLease.sdk as FakeSdk
    secondLease.close()

    assertEquals(1, first.releaseCount)
    assertEquals(1, second.releaseCount)
    assertEquals(2, factory.created.size)
  }

  @Test
  fun `invalidation drains non-interactive SDKs and blocks later acquisition`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val firstLease = owner.acquireNonInteractive("rzp_test_first")
    val secondLease = owner.acquireNonInteractive("rzp_test_second")
    val first = firstLease.sdk as FakeSdk
    val second = secondLease.sdk as FakeSdk

    owner.invalidate()
    owner.invalidate()

    val error = assertThrows(NativeOperationException::class.java) {
      owner.acquireNonInteractive("rzp_test_third")
    }
    firstLease.close()
    secondLease.close()

    assertEquals("E_UNAVAILABLE", error.nativeError.code)
    assertEquals(1, first.releaseCount)
    assertEquals(1, second.releaseCount)
    assertEquals(2, factory.created.size)
  }

  @Test
  fun `one failed non-interactive release does not prevent draining the rest`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val first = owner.acquireNonInteractive("rzp_test_first").sdk as FakeSdk
    val second = owner.acquireNonInteractive("rzp_test_second").sdk as FakeSdk
    first.throwOnRelease = true

    owner.invalidate()

    assertEquals(1, first.releaseCount)
    assertEquals(1, second.releaseCount)
  }

  @Test
  fun `host loss before timed operation registration rejects immediately`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val lease = owner.acquireNonInteractive("rzp_test_key")
    val SDK = lease.sdk as FakeSdk
    val target = RecordingSettlementTarget()

    owner.onHostDestroyed()
    val operation = lease.createTimedOperation(
      Settlement.once(target),
      neverTimeoutScheduler(),
      10_000L,
    )
    var sdkCalls = 0
    if (operation != null) lease.invokeSdk { sdkCalls += 1 }

    assertNull(operation)
    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertEquals(1, target.settlementCount)
    assertEquals(0, sdkCalls)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `host destruction during timed operation construction prevents SDK invocation`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val lease = owner.acquireNonInteractive("rzp_test_key")
    val SDK = lease.sdk as FakeSdk
    val target = RecordingSettlementTarget()

    val operation = lease.createTimedOperation(
      Settlement.once(target),
      NativeOperationTimeoutScheduler { _, _ ->
        owner.onHostDestroyed()
        TimeoutCancellation {}
      },
      10_000L,
    )
    var sdkCalls = 0
    if (operation != null) lease.invokeSdk { sdkCalls += 1 }

    assertNull(operation)
    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertEquals(1, target.settlementCount)
    assertEquals(0, sdkCalls)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `synchronously firing scheduler prevents SDK invocation`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val lease = owner.acquireNonInteractive("rzp_test_key")
    val SDK = lease.sdk as FakeSdk
    val target = RecordingSettlementTarget()

    val operation = lease.createTimedOperation(
      Settlement.once(target),
      NativeOperationTimeoutScheduler { _, action ->
        action()
        TimeoutCancellation {}
      },
      10_000L,
    )
    var sdkCalls = 0
    val invoked = operation != null && lease.invokeSdk { sdkCalls += 1 }

    assertEquals("E_SDK", target.error?.code)
    assertEquals(1, target.settlementCount)
    assertFalse(invoked)
    assertEquals(0, sdkCalls)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `scheduler failure closes non-interactive lease`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val lease = owner.acquireNonInteractive("rzp_test_key")
    val SDK = lease.sdk as FakeSdk
    val target = RecordingSettlementTarget()

    assertThrows(IllegalStateException::class.java) {
      lease.createTimedOperation(
        Settlement.once(target),
        NativeOperationTimeoutScheduler { _, action ->
          action()
          throw IllegalStateException("scheduler failed")
        },
        10_000L,
      )
    }
    owner.onHostDestroyed()

    assertEquals("E_SDK", target.error?.code)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `synchronous completion cannot publish success after host destruction`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val lease = owner.acquireNonInteractive("rzp_test_key")
    val SDK = lease.sdk as FakeSdk
    val target = RecordingSettlementTarget()

    lease.executeSynchronously(
      Settlement.once(target),
      invoke = {
        owner.onHostDestroyed()
        "late success"
      },
      settle = target::resolve,
    )

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertNull(target.value)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `synchronous completion is terminal before later host destruction`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val lease = owner.acquireNonInteractive("rzp_test_key")
    val SDK = lease.sdk as FakeSdk
    val target = RecordingSettlementTarget()

    lease.executeSynchronously(
      Settlement.once(target),
      invoke = { "success" },
      settle = target::resolve,
    )
    owner.onHostDestroyed()

    assertEquals("success", target.value)
    assertNull(target.error)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `host destruction during nested SDK invocation waits for the outer invocation`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val lease = owner.acquireNonInteractive("rzp_test_key")
    val SDK = lease.sdk as FakeSdk
    val target = RecordingSettlementTarget()
    lease.createTimedOperation(
      Settlement.once(target),
      neverTimeoutScheduler(),
      10_000L,
    )

    val outerInvoked = lease.invokeSdk {
      val innerInvoked = lease.invokeSdk {
        owner.onHostDestroyed()

        assertEquals(0, target.settlementCount)
        assertEquals(0, SDK.releaseCount)
      }

      assertTrue(innerInvoked)
      assertEquals(0, target.settlementCount)
      assertEquals(0, SDK.releaseCount)
    }

    assertTrue(outerInvoked)
    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `cross-thread host destruction defers cancellation until the SDK method returns`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val lease = owner.acquireNonInteractive("rzp_test_key")
    val SDK = lease.sdk as FakeSdk
    val target = RecordingSettlementTarget()
    lease.createTimedOperation(
      Settlement.once(target),
      neverTimeoutScheduler(),
      10_000L,
    )
    val sdkEntered = CountDownLatch(1)
    val permitSdkReturn = CountDownLatch(1)
    val invocationThread = Thread {
      lease.invokeSdk {
        sdkEntered.countDown()
        assertTrue(permitSdkReturn.await(5, TimeUnit.SECONDS))
      }
    }
    val teardownThread = Thread { owner.onHostDestroyed() }

    invocationThread.start()
    assertTrue(sdkEntered.await(5, TimeUnit.SECONDS))
    teardownThread.start()

    val blockedDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (teardownThread.state != Thread.State.BLOCKED && System.nanoTime() < blockedDeadline) {
      Thread.yield()
    }
    val teardownStateWhileInvoking = teardownThread.state
    val settlementCountWhileInvoking = target.settlementCount
    val releaseCountWhileInvoking = SDK.releaseCount
    permitSdkReturn.countDown()
    invocationThread.join(5_000L)
    teardownThread.join(5_000L)

    assertEquals(Thread.State.BLOCKED, teardownStateWhileInvoking)
    assertEquals(0, settlementCountWhileInvoking)
    assertEquals(0, releaseCountWhileInvoking)
    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
    assertFalse(invocationThread.isAlive)
    assertFalse(teardownThread.isAlive)
  }

  @Test
  fun `completion callback may destroy the host and isolates deferred release failure`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val lease = owner.acquireNonInteractive("rzp_test_key")
    val SDK = lease.sdk as FakeSdk
    val target = RecordingSettlementTarget()
    SDK.throwOnRelease = true

    val invoked = lease.invokeSdk {
      assertTrue(
        lease.complete {
          owner.onHostDestroyed()
          target.resolve("success")
        },
      )

      assertEquals(0, SDK.releaseCount)
    }

    assertTrue(invoked)
    assertEquals("success", target.value)
    assertNull(target.error)
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
    assertFalse(lease.complete { target.resolve("late") })
    assertEquals(1, target.settlementCount)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `one failed cancellation does not prevent draining the rest`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val firstLease = owner.acquireNonInteractive("rzp_test_first")
    val secondLease = owner.acquireNonInteractive("rzp_test_second")
    val first = firstLease.sdk as FakeSdk
    val second = secondLease.sdk as FakeSdk
    val secondTarget = RecordingSettlementTarget()
    firstLease.createTimedOperation(
      Settlement.once(ThrowingSettlementTarget()),
      neverTimeoutScheduler(),
      10_000L,
    )
    secondLease.createTimedOperation(
      Settlement.once(secondTarget),
      neverTimeoutScheduler(),
      10_000L,
    )

    owner.invalidate()

    assertEquals("E_UNAVAILABLE", secondTarget.error?.code)
    assertEquals(1, secondTarget.settlementCount)
    assertEquals(1, first.releaseCount)
    assertEquals(1, second.releaseCount)
  }

  @Test
  fun `releases references when the Activity changes and on invalidation`() {
    var activity = activeActivity()
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activity }, factory)

    val first = owner.acquire("rzp_test_key") as FakeSdk
    activity = activeActivity()
    val second = owner.acquire("rzp_test_key") as FakeSdk

    assertEquals(1, first.releaseCount)
    assertEquals(0, second.releaseCount)

    owner.invalidate()

    assertEquals(1, second.releaseCount)
  }

  @Test
  fun `host destruction releases the SDK and permits a later Activity`() {
    var activity = activeActivity()
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activity }, factory)
    val first = owner.acquire("rzp_test_key") as FakeSdk

    owner.onHostDestroyed()
    activity = activeActivity()
    val second = owner.acquire("rzp_test_key") as FakeSdk

    assertEquals(1, first.releaseCount)
    assertEquals(0, second.releaseCount)
    assertEquals(2, factory.created.size)
  }

  @Test
  fun `forwards Activity results only to the active interactive SDK`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    owner.onActivityResult(1, 2, null)
    val SDK = owner.acquire("rzp_test_key") as FakeSdk

    owner.onActivityResult(62442, Activity.RESULT_OK, null)
    owner.releaseInteractiveSdk()
    owner.onActivityResult(62443, Activity.RESULT_CANCELED, Intent())

    assertEquals(listOf(62442 to Activity.RESULT_OK), SDK.activityResults)
  }

  private fun activeActivity(): Activity = mock(Activity::class.java).also {
    `when`(it.isFinishing).thenReturn(false)
    `when`(it.isDestroyed).thenReturn(false)
  }
}

private fun neverTimeoutScheduler() = NativeOperationTimeoutScheduler { _, _ ->
  TimeoutCancellation {}
}

private class RecordingSettlementTarget : SettlementTarget {
  var value: String? = null
  var error: NativeError? = null
  var settlementCount = 0

  override fun resolve(value: String) {
    this.value = value
    settlementCount += 1
  }

  override fun reject(error: NativeError) {
    this.error = error
    settlementCount += 1
  }
}

private class ThrowingSettlementTarget : SettlementTarget {
  override fun resolve(value: String) = Unit

  override fun reject(error: NativeError) {
    throw IllegalStateException("settlement failed")
  }
}

private class FakeSdkFactory : RazorpaySdkFactory {
  val created = mutableListOf<FakeSdk>()

  override fun create(activity: Activity, keyId: String): RazorpaySdk = FakeSdk().also(created::add)
}

private class FakeSdk : RazorpaySdk {
  val changedKeys = mutableListOf<String>()
  var releaseCount = 0
  var throwOnRelease = false
  val activityResults = mutableListOf<Pair<Int, Int>>()

  override fun changeKeyId(keyId: String) {
    changedKeys += keyId
  }

  override fun getPaymentMethods(options: JSONObject?, result: PaymentMethodsResult) = Unit

  override fun validateCard(cardNumber: String) = CardValidationResult(false, null, null)

  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    activityResults += requestCode to resultCode
  }

  override fun release() {
    releaseCount += 1
    if (throwOnRelease) throw IllegalStateException("release failed")
  }
}

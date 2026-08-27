package com.sadbytes.razorpaycustomui.lifecycle

import android.app.Activity
import android.content.Intent
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdkFactory
import com.sadbytes.razorpaycustomui.sdk.CardValidationResult
import com.sadbytes.razorpaycustomui.sdk.PaymentMethodsResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.json.JSONObject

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
    assertEquals(emptyList<String>(), (first as FakeSdk).changedKeys)
    assertEquals(emptyList<String>(), (second as FakeSdk).changedKeys)
  }

  @Test
  fun `host destruction releases every pending non-interactive SDK exactly once`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val first = owner.acquireNonInteractive("rzp_test_first") as FakeSdk
    val second = owner.acquireNonInteractive("rzp_test_second") as FakeSdk

    owner.onHostDestroyed()
    owner.onHostDestroyed()
    owner.releaseNonInteractiveSdk(first)
    owner.releaseNonInteractiveSdk(second)

    assertEquals(1, first.releaseCount)
    assertEquals(1, second.releaseCount)
  }

  @Test
  fun `host destruction permits non-interactive acquisition from a later Activity`() {
    var activity = activeActivity()
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activity }, factory)
    val first = owner.acquireNonInteractive("rzp_test_key") as FakeSdk

    owner.onHostDestroyed()
    activity = activeActivity()
    val second = owner.acquireNonInteractive("rzp_test_key") as FakeSdk
    owner.releaseNonInteractiveSdk(second)

    assertEquals(1, first.releaseCount)
    assertEquals(1, second.releaseCount)
    assertEquals(2, factory.created.size)
  }

  @Test
  fun `invalidation drains non-interactive SDKs and blocks later acquisition`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val first = owner.acquireNonInteractive("rzp_test_first") as FakeSdk
    val second = owner.acquireNonInteractive("rzp_test_second") as FakeSdk

    owner.invalidate()
    owner.invalidate()

    val error = assertThrows(NativeOperationException::class.java) {
      owner.acquireNonInteractive("rzp_test_third")
    }
    owner.releaseNonInteractiveSdk(first)
    owner.releaseNonInteractiveSdk(second)

    assertEquals("E_UNAVAILABLE", error.nativeError.code)
    assertEquals(1, first.releaseCount)
    assertEquals(1, second.releaseCount)
    assertEquals(2, factory.created.size)
  }

  @Test
  fun `one failed non-interactive release does not prevent draining the rest`() {
    val factory = FakeSdkFactory()
    val owner = RazorpaySdkOwner({ activeActivity() }, factory)
    val first = owner.acquireNonInteractive("rzp_test_first") as FakeSdk
    val second = owner.acquireNonInteractive("rzp_test_second") as FakeSdk
    first.throwOnRelease = true

    owner.invalidate()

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

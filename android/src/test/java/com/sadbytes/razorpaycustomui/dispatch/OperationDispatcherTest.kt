package com.sadbytes.razorpaycustomui.dispatch

import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.SettlementTarget
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdkFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class OperationDispatcherTest {
  @Test
  fun `merges distinct handler maps in declaration order`() {
    val first = OperationHandler { _, _ -> Unit }
    val second = OperationHandler { _, _ -> Unit }

    val merged = mergeUniqueOperationHandlers(
      mapOf("first.v1" to first),
      mapOf("second.v1" to second),
    )

    assertEquals(listOf("first.v1", "second.v1"), merged.keys.toList())
    assertEquals(first, merged["first.v1"])
    assertEquals(second, merged["second.v1"])
  }

  @Test
  fun `fails fast when handler maps bind the same operation twice`() {
    val handler = OperationHandler { _, _ -> Unit }

    val error = assertThrows(IllegalStateException::class.java) {
      mergeUniqueOperationHandlers(
        mapOf("duplicate.v1" to handler),
        mapOf("duplicate.v1" to handler),
      )
    }

    assertEquals("Duplicate Android operation handler: duplicate.v1", error.message)
  }

  @Test
  fun `dispatches an exact operation with an object payload`() {
    val target = RecordingTarget()
    val dispatcher = OperationDispatcher(
      mapOf("sdk.getVersions.v1" to OperationHandler { payload, settlement ->
        assertEquals(0, payload.length())
        settlement.resolve("{\"android\":\"3.10.15\",\"ios\":null}")
      }),
    )

    dispatcher.dispatch("sdk.getVersions.v1", "{}", target)

    assertEquals("{\"android\":\"3.10.15\",\"ios\":null}", target.value)
    assertNull(target.error)
  }

  @Test
  fun `rejects unknown operations with a stable error`() {
    val target = RecordingTarget()

    OperationDispatcher(emptyMap()).dispatch("unknown.v1", "{}", target)

    assertEquals("E_NOT_IMPLEMENTED", target.error?.code)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `rejects malformed non-object and trailing payloads`() {
    listOf(
      "{",
      "[]",
      "{} trailing",
      "{'singleQuotes':true}",
      "{unquoted:true}",
      "{\"trailingComma\":true,}",
      "{\"leadingZero\":01}",
      "{\"missingFraction\":1.}",
    ).forEach { payload ->
      val target = RecordingTarget()
      val dispatcher = OperationDispatcher(
        mapOf("operation.v1" to OperationHandler { _, settlement -> settlement.resolve("{}") }),
      )

      dispatcher.dispatch("operation.v1", payload, target)

      assertEquals(payload, "E_INVALID_ARGUMENT", target.error?.code)
      assertEquals(payload, 1, target.settlementCount)
    }
  }

  @Test
  fun `accepts a maximum-size payload and rejects one character more`() {
    val dispatcher = OperationDispatcher(
      mapOf("operation.v1" to OperationHandler { _, settlement -> settlement.resolve("{}") }),
    )
    val accepted = RecordingTarget()
    val rejected = RecordingTarget()

    dispatcher.dispatch(
      "operation.v1",
      jsonObjectWithLength(StrictJsonObjectParser.MAX_SOURCE_LENGTH),
      accepted,
    )
    dispatcher.dispatch(
      "operation.v1",
      jsonObjectWithLength(StrictJsonObjectParser.MAX_SOURCE_LENGTH + 1),
      rejected,
    )

    assertEquals("{}", accepted.value)
    assertNull(accepted.error)
    assertEquals("E_INVALID_ARGUMENT", rejected.error?.code)
    assertEquals(1, rejected.settlementCount)
  }

  @Test
  fun `maps deeply nested payloads to invalid argument without overflowing the stack`() {
    val target = RecordingTarget()
    val dispatcher = OperationDispatcher(
      mapOf("operation.v1" to OperationHandler { _, settlement -> settlement.resolve("{}") }),
    )

    dispatcher.dispatch("operation.v1", nestedArrayPayload(10_000), target)

    assertEquals("E_INVALID_ARGUMENT", target.error?.code)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `settles only once when an adapter calls back more than once`() {
    val target = RecordingTarget()
    val dispatcher = OperationDispatcher(
      mapOf("operation.v1" to OperationHandler { _, settlement ->
        settlement.resolve("{\"first\":true}")
        settlement.reject(NativeError("E_SDK", "late callback"))
      }),
    )

    dispatcher.dispatch("operation.v1", "{}", target)

    assertEquals("{\"first\":true}", target.value)
    assertNull(target.error)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `maps a missing host failure to a Promise rejection`() {
    val target = RecordingTarget()
    val owner = RazorpaySdkOwner(
      currentActivity = { null },
      sdkFactory = RazorpaySdkFactory { _, _ -> error("must not create") },
    )
    val dispatcher = OperationDispatcher(
      mapOf("interactive.v1" to OperationHandler { _, settlement ->
        owner.acquire("rzp_test_key")
        settlement.resolve("{}")
      }),
    )

    dispatcher.dispatch("interactive.v1", "{}", target)

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `redacts synchronous handler failures`() {
    val target = RecordingTarget()
    val dispatcher = OperationDispatcher(
      mapOf("operation.v1" to OperationHandler { _, _ ->
        error("card=4111111111111111")
      }),
    )

    dispatcher.dispatch("operation.v1", "{}", target)

    assertEquals("E_SDK", target.error?.code)
    assertEquals("The Android SDK operation failed.", target.error?.message)
  }

  @Test
  fun `rejects recursive Key Secret shaped keys before invoking a handler`() {
    listOf(
      """{"key_secret":"secret"}""",
      """{"options":{"keySecret":"secret"}}""",
      """{"items":[{"RAZORPAY-KEY-SECRET":"secret"}]}""",
      """{"merchant_key_secret":"secret"}""",
      """{"api-secret-key":"secret"}""",
      """{"items":[[{"secret.key":"secret"}]]}""",
    ).forEach { payload ->
      var invoked = false
      val target = RecordingTarget()
      val dispatcher = OperationDispatcher(
        mapOf("operation.v1" to OperationHandler { _, settlement ->
          invoked = true
          settlement.resolve("{}")
        }),
      )

      dispatcher.dispatch("operation.v1", payload, target)

      assertEquals(payload, "E_INVALID_ARGUMENT", target.error?.code)
      assertEquals(payload, "The operation payload contains a prohibited field.", target.error?.message)
      assertFalse(payload, invoked)
      assertEquals(payload, 1, target.settlementCount)
    }
  }

  @Test
  fun `allows key IDs and unrelated secretary fields`() {
    val target = RecordingTarget()
    val dispatcher = OperationDispatcher(
      mapOf("operation.v1" to OperationHandler { _, settlement -> settlement.resolve("{}") }),
    )

    dispatcher.dispatch(
      "operation.v1",
      """{"keyId":"rzp_test_fixture","secretary":"allowed"}""",
      target,
    )

    assertEquals("{}", target.value)
    assertNull(target.error)
  }

  private fun jsonObjectWithLength(length: Int): String {
    val prefix = "{\"padding\":\""
    val suffix = "\"}"
    return prefix + "a".repeat(length - prefix.length - suffix.length) + suffix
  }

  private fun nestedArrayPayload(containerDepth: Int): String {
    val arrayDepth = containerDepth - 1
    return "{\"value\":" + "[".repeat(arrayDepth) + "null" + "]".repeat(arrayDepth) + "}"
  }
}

internal class RecordingTarget : SettlementTarget {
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

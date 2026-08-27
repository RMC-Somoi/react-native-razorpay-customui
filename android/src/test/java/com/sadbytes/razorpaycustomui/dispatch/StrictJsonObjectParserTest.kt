package com.sadbytes.razorpaycustomui.dispatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class StrictJsonObjectParserTest {
  @Test
  fun `accepts a JSON object exactly at the source length limit`() {
    val source = jsonObjectWithLength(StrictJsonObjectParser.MAX_SOURCE_LENGTH)

    val parsed = StrictJsonObjectParser.parse(source)

    assertEquals(source.length - JSON_OBJECT_OVERHEAD, parsed.getString("padding").length)
  }

  @Test
  fun `rejects a JSON object one character over the source length limit`() {
    val source = jsonObjectWithLength(StrictJsonObjectParser.MAX_SOURCE_LENGTH + 1)

    assertThrows(IllegalArgumentException::class.java) {
      StrictJsonObjectParser.parse(source)
    }
  }

  @Test
  fun `accepts JSON exactly at the nesting depth limit`() {
    StrictJsonObjectParser.parse(
      nestedArrayPayload(StrictJsonObjectParser.MAX_NESTING_DEPTH),
    )
  }

  @Test
  fun `rejects JSON one level over the nesting depth limit`() {
    assertThrows(IllegalArgumentException::class.java) {
      StrictJsonObjectParser.parse(
        nestedArrayPayload(StrictJsonObjectParser.MAX_NESTING_DEPTH + 1),
      )
    }
  }

  @Test
  fun `rejects extremely deep JSON before recursive parsing can overflow the stack`() {
    assertThrows(IllegalArgumentException::class.java) {
      StrictJsonObjectParser.parse(nestedArrayPayload(10_000))
    }
  }

  private fun jsonObjectWithLength(length: Int): String {
    require(length >= JSON_OBJECT_OVERHEAD)
    return JSON_OBJECT_PREFIX + "a".repeat(length - JSON_OBJECT_OVERHEAD) + JSON_OBJECT_SUFFIX
  }

  private fun nestedArrayPayload(containerDepth: Int): String {
    require(containerDepth >= 1)
    val arrayDepth = containerDepth - 1
    return "{\"value\":" + "[".repeat(arrayDepth) + "null" + "]".repeat(arrayDepth) + "}"
  }

  private companion object {
    const val JSON_OBJECT_PREFIX = "{\"padding\":\""
    const val JSON_OBJECT_SUFFIX = "\"}"
    const val JSON_OBJECT_OVERHEAD = JSON_OBJECT_PREFIX.length + JSON_OBJECT_SUFFIX.length
  }
}

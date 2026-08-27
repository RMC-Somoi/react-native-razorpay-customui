package com.sadbytes.razorpaycustomui.dispatch

import org.json.JSONObject

internal object StrictJsonObjectParser {
  const val MAX_SOURCE_LENGTH = 1_048_576
  const val MAX_NESTING_DEPTH = 64

  fun parse(source: String): JSONObject {
    require(source.length <= MAX_SOURCE_LENGTH) { "JSON payload exceeds the supported size" }
    Parser(source).parseRootObject()
    return JSONObject(source)
  }

  private class Parser(
    private val source: String,
  ) {
    private var position = 0

    fun parseRootObject() {
      skipWhitespace()
      parseObject(nestingDepth = 1)
      skipWhitespace()
      require(position == source.length)
    }

    private fun parseObject(nestingDepth: Int) {
      requireSupportedNestingDepth(nestingDepth)
      consume('{')
      skipWhitespace()
      if (tryConsume('}')) return

      while (true) {
        parseString()
        skipWhitespace()
        consume(':')
        skipWhitespace()
        parseValue(nestingDepth)
        skipWhitespace()
        if (tryConsume('}')) return
        consume(',')
        skipWhitespace()
      }
    }

    private fun parseArray(nestingDepth: Int) {
      requireSupportedNestingDepth(nestingDepth)
      consume('[')
      skipWhitespace()
      if (tryConsume(']')) return

      while (true) {
        parseValue(nestingDepth)
        skipWhitespace()
        if (tryConsume(']')) return
        consume(',')
        skipWhitespace()
      }
    }

    private fun parseValue(parentNestingDepth: Int) {
      when (peek()) {
        '{' -> parseObject(parentNestingDepth + 1)
        '[' -> parseArray(parentNestingDepth + 1)
        '"' -> parseString()
        't' -> consumeLiteral("true")
        'f' -> consumeLiteral("false")
        'n' -> consumeLiteral("null")
        '-', in '0'..'9' -> parseNumber()
        else -> fail()
      }
    }

    private fun requireSupportedNestingDepth(nestingDepth: Int) {
      require(nestingDepth <= MAX_NESTING_DEPTH) { "JSON payload exceeds the supported nesting depth" }
    }

    private fun parseString() {
      consume('"')
      while (true) {
        val character = next()
        when {
          character == '"' -> return
          character == '\\' -> parseEscape()
          character.code < 0x20 -> fail()
        }
      }
    }

    private fun parseEscape() {
      when (next()) {
        '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> Unit
        'u' -> repeat(4) {
          if (next().digitToIntOrNull(16) == null) fail()
        }
        else -> fail()
      }
    }

    private fun parseNumber() {
      tryConsume('-')
      when (peek()) {
        '0' -> {
          position += 1
          if (peekOrNull() in '0'..'9') fail()
        }
        in '1'..'9' -> consumeDigits()
        else -> fail()
      }

      if (tryConsume('.')) {
        requireDigit()
        consumeDigits()
      }

      if (peekOrNull() == 'e' || peekOrNull() == 'E') {
        position += 1
        if (peekOrNull() == '+' || peekOrNull() == '-') position += 1
        requireDigit()
        consumeDigits()
      }
    }

    private fun consumeDigits() {
      while (peekOrNull() in '0'..'9') position += 1
    }

    private fun requireDigit() {
      if (peekOrNull() !in '0'..'9') fail()
    }

    private fun consumeLiteral(literal: String) {
      if (!source.startsWith(literal, position)) fail()
      position += literal.length
    }

    private fun consume(expected: Char) {
      if (!tryConsume(expected)) fail()
    }

    private fun tryConsume(expected: Char): Boolean {
      if (peekOrNull() != expected) return false
      position += 1
      return true
    }

    private fun next(): Char = peek().also { position += 1 }

    private fun peek(): Char = peekOrNull() ?: fail()

    private fun peekOrNull(): Char? = source.getOrNull(position)

    private fun skipWhitespace() {
      while (peekOrNull() == ' ' || peekOrNull() == '\t' || peekOrNull() == '\n' || peekOrNull() == '\r') {
        position += 1
      }
    }

    private fun fail(): Nothing = throw IllegalArgumentException("Invalid JSON payload")
  }
}

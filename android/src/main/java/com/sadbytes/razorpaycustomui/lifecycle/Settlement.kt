package com.sadbytes.razorpaycustomui.lifecycle

import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

data class NativeError(
  val code: String,
  val message: String,
  val details: JSONObject? = null,
)

class NativeOperationException(
  val nativeError: NativeError,
) : RuntimeException(nativeError.message)

interface SettlementTarget {
  fun resolve(value: String)

  fun reject(error: NativeError)
}

class Settlement private constructor(
  private val target: SettlementTarget,
) {
  private val settled = AtomicBoolean(false)
  private val callbackLock = Any()
  private var onSettled: (() -> Unit)? = null

  fun registerOnSettled(callback: () -> Unit): Boolean = synchronized(callbackLock) {
    if (settled.get() || onSettled != null) return@synchronized false
    onSettled = callback
    true
  }

  fun resolve(value: String) {
    settle { target.resolve(value) }
  }

  fun reject(error: NativeError) {
    settle { target.reject(error) }
  }

  private inline fun settle(callback: () -> Unit) {
    if (!settled.compareAndSet(false, true)) return

    try {
      callback()
    } finally {
      synchronized(callbackLock) {
        onSettled.also { onSettled = null }
      }?.invoke()
    }
  }

  companion object {
    fun once(target: SettlementTarget): Settlement = Settlement(target)
  }
}

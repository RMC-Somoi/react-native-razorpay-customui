package com.razorpaycustomui.lifecycle

import java.util.concurrent.atomic.AtomicBoolean

data class NativeError(
  val code: String,
  val message: String,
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
  private val onSettled: () -> Unit,
) {
  private val settled = AtomicBoolean(false)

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
      onSettled()
    }
  }

  companion object {
    fun once(target: SettlementTarget, onSettled: () -> Unit = {}): Settlement =
      Settlement(target, onSettled)
  }
}

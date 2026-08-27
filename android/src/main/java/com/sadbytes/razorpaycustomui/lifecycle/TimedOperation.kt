package com.sadbytes.razorpaycustomui.lifecycle

import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean

fun interface TimeoutCancellation {
  fun cancel()
}

fun interface NativeOperationTimeoutScheduler {
  fun schedule(delayMillis: Long, action: () -> Unit): TimeoutCancellation
}

class MainThreadNativeOperationTimeoutScheduler : NativeOperationTimeoutScheduler {
  private val handler = Handler(Looper.getMainLooper())

  override fun schedule(delayMillis: Long, action: () -> Unit): TimeoutCancellation {
    val runnable = Runnable(action)
    handler.postDelayed(runnable, delayMillis)
    return TimeoutCancellation { handler.removeCallbacks(runnable) }
  }
}

class TimedOperation(
  private val settlement: Settlement,
  scheduler: NativeOperationTimeoutScheduler,
  timeoutMillis: Long,
  private val onFinished: () -> Unit = {},
) {
  private val finished = AtomicBoolean(false)
  private var timeoutCancellation: TimeoutCancellation? = null

  init {
    val cancellation = scheduler.schedule(timeoutMillis) {
      reject(
        NativeError(
          code = "E_SDK",
          message = "The Razorpay SDK operation timed out.",
        ),
      )
    }
    timeoutCancellation = cancellation
    if (finished.get()) cancellation.cancel()
  }

  fun resolve(json: String): Boolean {
    return finish { settlement.resolve(json) }
  }

  fun reject(error: NativeError): Boolean {
    return finish { settlement.reject(error) }
  }

  private inline fun finish(settle: () -> Unit): Boolean {
    if (!finished.compareAndSet(false, true)) return false
    timeoutCancellation?.cancel()
    try {
      settle()
    } finally {
      onFinished()
    }
    return true
  }
}

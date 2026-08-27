package com.sadbytes.razorpaycustomui.lifecycle

import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class NonInteractiveSdkLease internal constructor(
  val sdk: RazorpaySdk,
  private val owner: RazorpaySdkOwner,
) : AutoCloseable {
  @Volatile
  private var state = State.ACTIVE
  private val invocationLock = Any()
  private var invocationDepth = 0
  private var pendingHostUnavailableCallback: (() -> Unit)? = null
  private var pendingSdkRelease = false
  private val sdkReleased = AtomicBoolean(false)
  private val hostUnavailableCallback = AtomicReference<(() -> Unit)?>(null)

  fun createTimedOperation(
    settlement: Settlement,
    scheduler: NativeOperationTimeoutScheduler,
    timeoutMillis: Long,
  ): TimedOperation? {
    val bindingLock = Any()
    var operation: TimedOperation? = null
    var hostUnavailable = false
    registerHostUnavailable {
      val boundOperation = synchronized(bindingLock) {
        hostUnavailable = true
        operation
      }
      if (boundOperation == null) {
        settlement.reject(hostUnavailableError())
      } else {
        boundOperation.reject(hostUnavailableError())
      }
    }
    if (synchronized(bindingLock) { hostUnavailable }) return null

    val created = try {
      TimedOperation(
        settlement,
        scheduler,
        timeoutMillis,
        onFinished = ::close,
      )
    } catch (error: Throwable) {
      close()
      throw error
    }
    val rejectCreated = synchronized(bindingLock) {
      operation = created
      hostUnavailable
    }
    if (rejectCreated) {
      created.reject(hostUnavailableError())
      return null
    }
    return created
  }

  fun invokeSdk(invoke: () -> Unit): Boolean {
    var callbackAfterInvocation: (() -> Unit)? = null
    var releaseAfterInvocation = false
    try {
      synchronized(invocationLock) {
        if (state != State.ACTIVE) return false
        invocationDepth += 1
        try {
          invoke()
        } finally {
          invocationDepth -= 1
          if (invocationDepth == 0) {
            callbackAfterInvocation = pendingHostUnavailableCallback
            pendingHostUnavailableCallback = null
            releaseAfterInvocation = pendingSdkRelease
            pendingSdkRelease = false
          }
        }
      }
    } finally {
      try {
        callbackAfterInvocation?.invokeSafely()
      } finally {
        if (releaseAfterInvocation) releaseSdkSafely()
      }
    }
    return true
  }

  fun complete(settle: () -> Unit): Boolean {
    if (!owner.claimNonInteractiveCompletion(this)) return false
    try {
      settle()
    } finally {
      releaseAfterInvocation()
    }
    return true
  }

  fun <T> executeSynchronously(
    settlement: Settlement,
    invoke: (RazorpaySdk) -> T,
    settle: (T) -> Unit,
  ) {
    registerHostUnavailable { settlement.reject(hostUnavailableError()) }
    var result: ResultBox<T>? = null
    try {
      if (!invokeSdk { result = ResultBox(invoke(sdk)) }) return
    } catch (error: Throwable) {
      close()
      throw error
    }
    if (!owner.claimNonInteractiveCompletion(this)) return
    try {
      settle(result!!.value)
    } finally {
      releaseAfterInvocation()
    }
  }

  override fun close() {
    owner.releaseNonInteractiveLease(this)
  }

  internal fun markCompletionClaimed() {
    state = State.TERMINAL
    hostUnavailableCallback.set(null)
  }

  internal fun markHostUnavailable() {
    state = State.HOST_UNAVAILABLE
  }

  internal fun markClosed() {
    state = State.TERMINAL
    hostUnavailableCallback.set(null)
  }

  internal fun notifyHostUnavailable() {
    val callback = hostUnavailableCallback.getAndSet(null) ?: return
    invokeHostUnavailableAfterInvocation(callback)
  }

  internal fun releaseAfterInvocation() {
    val releaseNow = synchronized(invocationLock) {
      if (invocationDepth > 0) {
        pendingSdkRelease = true
        false
      } else {
        true
      }
    }
    if (releaseNow) releaseSdkSafely()
  }

  internal fun releaseSdkSafely() {
    if (!sdkReleased.compareAndSet(false, true)) return
    try {
      sdk.release()
    } catch (_: Exception) {
      // Ownership is still dropped if the SDK's best-effort reset fails.
    }
  }

  private fun registerHostUnavailable(callback: () -> Unit) {
    hostUnavailableCallback.set(callback)
    if (state == State.ACTIVE) return

    val registered = hostUnavailableCallback.getAndSet(null) ?: return
    if (state == State.HOST_UNAVAILABLE) invokeHostUnavailableAfterInvocation(registered)
  }

  private fun invokeHostUnavailableAfterInvocation(callback: () -> Unit) {
    val invokeNow = synchronized(invocationLock) {
      if (invocationDepth > 0) {
        pendingHostUnavailableCallback = callback
        false
      } else {
        true
      }
    }
    if (invokeNow) callback.invokeSafely()
  }

  private fun (() -> Unit).invokeSafely() {
    try {
      invoke()
    } catch (_: Exception) {
      // A broken settlement target must not prevent other leases from draining.
    }
  }

  private enum class State {
    ACTIVE,
    HOST_UNAVAILABLE,
    TERMINAL,
  }

  private data class ResultBox<T>(val value: T)
}

private fun hostUnavailableError() = NativeError(
  code = "E_UNAVAILABLE",
  message = "The Android host became unavailable.",
)

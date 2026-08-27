package com.sadbytes.razorpaycustomui.lifecycle

class InteractiveOperationCoordinator(
  private val terminalCleanup: () -> Unit = {},
) {
  private val lock = Any()
  private var active: Settlement? = null
  private var cleanupInProgress = false
  private var invalidated = false

  fun claim(settlement: Settlement): Boolean {
    val rejection = synchronized(lock) {
      when {
        invalidated -> unavailableError()
        active != null || cleanupInProgress -> NativeError(
          code = "E_BUSY",
          message = "Another interactive payment is already active.",
        )
        !settlement.registerOnSettled { finishSettlement(settlement) } -> return false
        else -> {
          active = settlement
          null
        }
      }
    }

    if (rejection != null) {
      settlement.reject(rejection)
      return false
    }
    return true
  }

  fun invalidate() {
    val pending = synchronized(lock) {
      invalidated = true
      detachActiveSettlement()
    }
    performTerminalCleanup(pending != null)
    pending?.reject(unavailableError())
  }

  fun onHostDestroyed() {
    val pending = synchronized(lock) {
      detachActiveSettlement()
    }
    performTerminalCleanup(pending != null)
    pending?.reject(
      NativeError(
        code = "E_UNAVAILABLE",
        message = "The host Android Activity is no longer available.",
      ),
    )
  }

  private fun finishSettlement(settlement: Settlement) {
    val ownsSettlement = synchronized(lock) {
      if (active !== settlement) {
        false
      } else {
        active = null
        cleanupInProgress = true
        true
      }
    }
    performTerminalCleanup(ownsSettlement)
  }

  private fun detachActiveSettlement(): Settlement? = active?.also {
    active = null
    cleanupInProgress = true
  }

  private fun performTerminalCleanup(shouldCleanUp: Boolean) {
    if (!shouldCleanUp) return
    try {
      terminalCleanup()
    } catch (_: Exception) {
      // Teardown is best effort and must never prevent settlement.
    } finally {
      synchronized(lock) { cleanupInProgress = false }
    }
  }

  private fun unavailableError() = NativeError(
    code = "E_UNAVAILABLE",
    message = "The React Native bridge is no longer available.",
  )
}

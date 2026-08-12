package com.razorpaycustomui.lifecycle

class InteractiveOperationCoordinator {
  private val lock = Any()
  private var active: Settlement? = null
  private var invalidated = false

  fun begin(target: SettlementTarget): Settlement? {
    var rejection: NativeError? = null
    val settlement = synchronized(lock) {
      when {
        invalidated -> {
          rejection = unavailableError()
          null
        }
        active != null -> {
          rejection = NativeError(
            code = "E_BUSY",
            message = "Another interactive payment is already active.",
          )
          null
        }
        else -> {
          lateinit var next: Settlement
          next = Settlement.once(target) {
            synchronized(lock) {
              if (active === next) active = null
            }
          }
          active = next
          next
        }
      }
    }

    rejection?.let { Settlement.once(target).reject(it) }
    return settlement
  }

  fun invalidate() {
    val pending = synchronized(lock) {
      invalidated = true
      active.also { active = null }
    }

    pending?.reject(unavailableError())
  }

  fun onHostDestroyed() {
    val pending = synchronized(lock) {
      active.also { active = null }
    }

    pending?.reject(
      NativeError(
        code = "E_UNAVAILABLE",
        message = "The host Android Activity is no longer available.",
      ),
    )
  }

  private fun unavailableError() = NativeError(
    code = "E_UNAVAILABLE",
    message = "The React Native bridge is no longer available.",
  )
}

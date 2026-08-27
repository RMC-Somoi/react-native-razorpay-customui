package com.sadbytes.razorpaycustomui.lifecycle

import android.app.Activity
import android.content.Intent
import com.sadbytes.razorpaycustomui.host.AndroidActivityAwareHostAdapter

internal class ActivityAwareAdapterLifecycle(
  private val adapter: AndroidActivityAwareHostAdapter?,
  private val destroyAdapter: (() -> Unit)? = null,
) {
  private val stateLock = Any()
  private val lifecycleLock = Any()
  private var attachedActivity: Activity? = null
  private var attachingActivity: Activity? = null
  private var attachingGeneration: Long? = null
  private var hostGeneration = 0L
  private var hostAvailable = false
  private var invalidated = false
  private var adapterDestroyed = false
  private var adapterCallDepth = 0
  private var adapterDestroyPending = false

  fun onHostResumed(activity: Activity) {
    synchronized(lifecycleLock) {
      try {
        val generation = synchronized(stateLock) {
          if (invalidated) return
          if (
            attachingActivity === activity ||
            (hostAvailable && (adapter == null || attachedActivity === activity))
          ) {
            return
          }
          hostGeneration += 1
          hostAvailable = false
          hostGeneration
        }
        replaceAttachedActivity(activity, generation)
      } finally {
        destroyPendingAdapterIfIdle()
      }
    }
  }

  fun onHostDestroyed(onUnavailable: () -> Unit) {
    synchronized(lifecycleLock) {
      val shouldDetach = synchronized(stateLock) {
        if (invalidated) {
          false
        } else {
          hostGeneration += 1
          hostAvailable = false
          (attachedActivity != null).also { attachedActivity = null }
        }
      }
      try {
        onUnavailable()
      } finally {
        if (shouldDetach) detachAdapterSafely()
        destroyPendingAdapterIfIdle()
      }
    }
  }

  fun invalidate(onUnavailable: () -> Unit) {
    synchronized(lifecycleLock) {
      var shouldDetach = false
      var shouldDestroy = false
      synchronized(stateLock) {
        if (!invalidated) {
          invalidated = true
          hostGeneration += 1
          hostAvailable = false
          shouldDetach = attachedActivity != null
          attachedActivity = null
          if (destroyAdapter != null && !adapterDestroyed) {
            adapterDestroyed = true
            if (adapterCallDepth == 0) {
              shouldDestroy = true
            } else {
              adapterDestroyPending = true
            }
          }
        }
      }
      try {
        onUnavailable()
      } finally {
        if (shouldDetach) detachAdapterSafely()
        if (shouldDestroy) destroyAdapterSafely()
        destroyPendingAdapterIfIdle()
      }
    }
  }

  fun onActivityResult(
    activity: Activity,
    requestCode: Int,
    resultCode: Int,
    data: Intent?,
  ) {
    synchronized(lifecycleLock) {
      try {
        val shouldForward = synchronized(stateLock) {
          hostAvailable &&
            !invalidated &&
            (adapter == null || attachedActivity === activity)
        }
        if (shouldForward) {
          try {
            withAdapterCall {
              adapter?.onActivityResult(activity, requestCode, resultCode, data)
            }
          } catch (_: Exception) {
            // Result forwarding cannot fail another native Activity listener.
          }
        }
      } finally {
        destroyPendingAdapterIfIdle()
      }
    }
  }

  fun isAvailable(): Boolean = synchronized(stateLock) { hostAvailable && !invalidated }

  private fun replaceAttachedActivity(activity: Activity, generation: Long) {
    val shouldDetach = synchronized(stateLock) {
      if (invalidated || hostGeneration != generation) return
      val hasAttachment = attachedActivity != null || attachingGeneration != null
      attachedActivity = null
      attachingActivity = null
      attachingGeneration = null
      hasAttachment
    }
    if (shouldDetach) detachAdapterSafely()

    val current = adapter
    if (current == null) {
      synchronized(stateLock) {
        if (!invalidated && hostGeneration == generation) hostAvailable = true
      }
      return
    }

    val shouldAttach = synchronized(stateLock) {
      if (invalidated || hostGeneration != generation) {
        false
      } else {
        attachingActivity = activity
        attachingGeneration = generation
        true
      }
    }
    if (!shouldAttach) return

    val attached = attachAdapter(current, activity)
    val shouldCleanUp = synchronized(stateLock) {
      if (attachingGeneration != generation) {
        false
      } else {
        attachingActivity = null
        attachingGeneration = null
        if (attached && !invalidated && hostGeneration == generation) {
          attachedActivity = activity
          hostAvailable = true
          false
        } else {
          hostAvailable = false
          true
        }
      }
    }
    if (shouldCleanUp) detachAdapterSafely()
  }

  private fun attachAdapter(
    adapter: AndroidActivityAwareHostAdapter,
    activity: Activity,
  ): Boolean {
    return try {
      withAdapterCall { adapter.attachActivity(activity) }
      true
    } catch (_: Exception) {
      false
    }
  }

  private fun detachAdapterSafely() {
    val current = adapter ?: return
    withAdapterCall { current.detachActivitySafely() }
  }

  private fun <T> withAdapterCall(call: () -> T): T {
    synchronized(stateLock) { adapterCallDepth += 1 }
    return try {
      call()
    } finally {
      synchronized(stateLock) { adapterCallDepth -= 1 }
    }
  }

  private fun destroyPendingAdapterIfIdle() {
    val shouldDestroy = synchronized(stateLock) {
      if (adapterDestroyPending && adapterCallDepth == 0) {
        adapterDestroyPending = false
        true
      } else {
        false
      }
    }
    if (shouldDestroy) destroyAdapterSafely()
  }

  private fun destroyAdapterSafely() {
    try {
      destroyAdapter?.invoke()
    } catch (_: Exception) {
      // Host adapters may wrap optional SDKs; terminal bridge state still wins.
    }
  }
}

private fun AndroidActivityAwareHostAdapter.detachActivitySafely() {
  try {
    detachActivity()
  } catch (_: Exception) {
    // The bridge still releases its Activity reference if adapter cleanup fails.
  }
}

package com.sadbytes.razorpaycustomui.lifecycle

import android.app.Activity
import android.content.Intent
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdkFactory
import java.util.IdentityHashMap

class RazorpaySdkOwner(
  private val currentActivity: () -> Activity?,
  private val sdkFactory: RazorpaySdkFactory,
) {
  private val lock = Any()
  private var activity: Activity? = null
  private var sdk: RazorpaySdk? = null
  private val nonInteractiveLeases = IdentityHashMap<NonInteractiveSdkLease, Unit>()
  private var lifecycleGeneration = 0L
  private var invalidated = false

  fun acquireNonInteractive(keyId: String): NonInteractiveSdkLease {
    val host = requireHostSnapshot()
    val created = sdkFactory.createNonInteractive(host.activity, keyId)
    val lease = NonInteractiveSdkLease(created, this)
    val hostIsActive = isActiveHost(host.activity)
    val accepted = synchronized(lock) {
      if (!invalidated && lifecycleGeneration == host.generation && hostIsActive) {
        nonInteractiveLeases[lease] = Unit
        true
      } else {
        false
      }
    }
    if (accepted) return lease

    lease.releaseSdkSafely()
    throw unavailableException()
  }

  fun acquire(keyId: String): RazorpaySdk {
    while (true) {
      val host = requireHostSnapshot()
      var staleSdk: RazorpaySdk? = null
      var lifecycleIsCurrent = true
      val reusable = synchronized(lock) {
        if (invalidated || lifecycleGeneration != host.generation) {
          lifecycleIsCurrent = false
          null
        } else {
          sdk?.takeIf { activity === host.activity } ?: run {
            staleSdk = sdk
            sdk = null
            activity = null
            null
          }
        }
      }
      if (!lifecycleIsCurrent) throw unavailableException()

      if (reusable != null) {
        reusable.changeKeyId(keyId)
        val stillOwned = synchronized(lock) {
          !invalidated && lifecycleGeneration == host.generation && sdk === reusable
        }
        if (stillOwned) return reusable
        throw unavailableException()
      }

      staleSdk?.releaseSafely()
      val created = sdkFactory.create(host.activity, keyId)
      val hostIsActive = isActiveHost(host.activity)
      val installed = synchronized(lock) {
        if (
          !invalidated &&
          lifecycleGeneration == host.generation &&
          hostIsActive &&
          sdk == null
        ) {
          activity = host.activity
          sdk = created
          true
        } else {
          false
        }
      }
      if (installed) return created

      created.releaseSafely()
      lifecycleIsCurrent = synchronized(lock) {
        !invalidated && lifecycleGeneration == host.generation
      }
      if (!lifecycleIsCurrent || !hostIsActive) throw unavailableException()
    }
  }

  fun invalidate() {
    val drain = synchronized(lock) {
      invalidated = true
      lifecycleGeneration += 1
      drainLocked()
    }
    drain.finish()
  }

  fun onHostDestroyed() {
    val drain = synchronized(lock) {
      lifecycleGeneration += 1
      drainLocked()
    }
    drain.finish()
  }

  fun releaseInteractiveSdk() {
    val owned = synchronized(lock) {
      sdk.also {
        sdk = null
        activity = null
      }
    }
    owned?.releaseSafely()
  }

  fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    val owned = synchronized(lock) { sdk }
    owned?.onActivityResult(requestCode, resultCode, data)
  }

  internal fun claimNonInteractiveCompletion(lease: NonInteractiveSdkLease): Boolean =
    synchronized(lock) {
      if (nonInteractiveLeases.remove(lease) == null) {
        false
      } else {
        lease.markCompletionClaimed()
        true
      }
    }

  internal fun releaseNonInteractiveLease(lease: NonInteractiveSdkLease) {
    val removed = synchronized(lock) {
      if (nonInteractiveLeases.remove(lease) == null) {
        false
      } else {
        lease.markClosed()
        true
      }
    }
    if (removed) lease.releaseAfterInvocation()
  }

  private fun requireHostSnapshot(): HostSnapshot {
    val host = currentActivity()
    val hostIsActive = host != null && !host.isFinishing && !host.isDestroyed
    var unavailableDrain: OwnerDrain? = null
    val snapshot = synchronized(lock) {
      if (!invalidated && hostIsActive) {
        HostSnapshot(host!!, lifecycleGeneration)
      } else {
        if (!invalidated) lifecycleGeneration += 1
        unavailableDrain = drainLocked()
        null
      }
    }
    unavailableDrain?.finish()
    return snapshot ?: throw unavailableException()
  }

  private fun isActiveHost(expected: Activity): Boolean {
    return !expected.isFinishing && !expected.isDestroyed
  }

  private fun drainLocked(): OwnerDrain {
    val ownedSdk = sdk
    sdk = null
    activity = null

    val leases = nonInteractiveLeases.keys.toList()
    nonInteractiveLeases.clear()
    leases.forEach(NonInteractiveSdkLease::markHostUnavailable)
    return OwnerDrain(ownedSdk, leases)
  }

  private fun RazorpaySdk.releaseSafely() {
    try {
      release()
    } catch (_: Exception) {
      // Ownership is still dropped if the SDK's best-effort reset fails.
    }
  }

  private fun unavailableException() = NativeOperationException(
    NativeError(
      code = "E_UNAVAILABLE",
      message = "An active Android Activity is required.",
    ),
  )

  private data class HostSnapshot(
    val activity: Activity,
    val generation: Long,
  )

  private inner class OwnerDrain(
    private val interactiveSdk: RazorpaySdk?,
    private val leases: List<NonInteractiveSdkLease>,
  ) {
    fun finish() {
      leases.forEach(NonInteractiveSdkLease::notifyHostUnavailable)
      interactiveSdk?.releaseSafely()
      leases.forEach(NonInteractiveSdkLease::releaseAfterInvocation)
    }
  }
}

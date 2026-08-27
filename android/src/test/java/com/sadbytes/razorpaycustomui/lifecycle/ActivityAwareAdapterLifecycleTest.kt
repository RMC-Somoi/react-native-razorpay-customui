package com.sadbytes.razorpaycustomui.lifecycle

import android.app.Activity
import com.sadbytes.razorpaycustomui.host.AndroidActivityAwareHostAdapter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock

class ActivityAwareAdapterLifecycleTest {
  @Test
  fun `host destroy finishes detaching before a new resume attaches`() {
    val firstActivity = mock(Activity::class.java)
    val secondActivity = mock(Activity::class.java)
    val adapter = BlockingDetachAdapter()
    val lifecycle = ActivityAwareAdapterLifecycle(adapter)
    lifecycle.onHostResumed(firstActivity)

    val destroyThread = Thread { lifecycle.onHostDestroyed {} }
    destroyThread.start()
    assertTrue(adapter.detachStarted.await(5, TimeUnit.SECONDS))

    val resumeStarted = CountDownLatch(1)
    val resumeFinished = CountDownLatch(1)
    val resumeThread = Thread {
      resumeStarted.countDown()
      lifecycle.onHostResumed(secondActivity)
      resumeFinished.countDown()
    }
    resumeThread.start()
    assertTrue(resumeStarted.await(5, TimeUnit.SECONDS))
    try {
      assertFalse(resumeFinished.await(100, TimeUnit.MILLISECONDS))
    } finally {
      adapter.allowDetach.countDown()
    }

    destroyThread.join(5_000)
    resumeThread.join(5_000)

    assertFalse(destroyThread.isAlive)
    assertFalse(resumeThread.isAlive)
    assertEquals(listOf(firstActivity, DETACH, secondActivity), adapter.lifecycleEvents)
    assertSame(secondActivity, adapter.currentActivity)
    assertTrue(lifecycle.isAvailable())
  }
}

private class BlockingDetachAdapter : AndroidActivityAwareHostAdapter {
  val detachStarted = CountDownLatch(1)
  val allowDetach = CountDownLatch(1)
  val lifecycleEvents = mutableListOf<Any>()

  @Volatile
  var currentActivity: Activity? = null

  override fun attachActivity(activity: Activity) {
    lifecycleEvents += activity
    currentActivity = activity
  }

  override fun detachActivity() {
    lifecycleEvents += DETACH
    detachStarted.countDown()
    check(allowDetach.await(5, TimeUnit.SECONDS))
    currentActivity = null
  }
}

private const val DETACH = "detach"

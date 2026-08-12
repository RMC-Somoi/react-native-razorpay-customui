package com.razorpaycustomui.lifecycle

import com.razorpaycustomui.dispatch.RecordingTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class InteractiveOperationCoordinatorTest {
  @Test
  fun `rejects a concurrent interactive operation and permits the next after settlement`() {
    val coordinator = InteractiveOperationCoordinator()
    val firstTarget = RecordingTarget()
    val secondTarget = RecordingTarget()

    val first = coordinator.begin(firstTarget)
    val second = coordinator.begin(secondTarget)

    assertNotNull(first)
    assertNull(second)
    assertEquals("E_BUSY", secondTarget.error?.code)

    first?.resolve("{}")
    assertNotNull(coordinator.begin(RecordingTarget()))
  }

  @Test
  fun `invalidation rejects the active invocation exactly once`() {
    val coordinator = InteractiveOperationCoordinator()
    val target = RecordingTarget()
    val settlement = coordinator.begin(target)

    coordinator.invalidate()
    settlement?.resolve("{\"late\":true}")

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `host destruction rejects the active invocation but permits a later host operation`() {
    val coordinator = InteractiveOperationCoordinator()
    val target = RecordingTarget()
    coordinator.begin(target)

    coordinator.onHostDestroyed()

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertNotNull(coordinator.begin(RecordingTarget()))
  }
}

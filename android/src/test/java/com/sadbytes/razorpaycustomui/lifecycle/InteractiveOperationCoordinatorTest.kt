package com.sadbytes.razorpaycustomui.lifecycle

import com.sadbytes.razorpaycustomui.dispatch.RecordingTarget
import org.junit.Assert.assertEquals
import org.junit.Test

class InteractiveOperationCoordinatorTest {
  @Test
  fun `rejects a concurrent interactive operation and permits the next after settlement`() {
    val coordinator = InteractiveOperationCoordinator()
    val firstTarget = RecordingTarget()
    val secondTarget = RecordingTarget()
    val first = Settlement.once(firstTarget)
    val second = Settlement.once(secondTarget)

    val firstClaimed = coordinator.claim(first)
    val secondClaimed = coordinator.claim(second)

    assertEquals(true, firstClaimed)
    assertEquals(false, secondClaimed)
    assertEquals("E_BUSY", secondTarget.error?.code)

    first.resolve("{}")
    assertEquals(
      true,
      coordinator.claim(Settlement.once(RecordingTarget())),
    )
  }

  @Test
  fun `invalidation rejects the active invocation exactly once`() {
    val coordinator = InteractiveOperationCoordinator()
    val target = RecordingTarget()
    val settlement = Settlement.once(target)
    coordinator.claim(settlement)

    coordinator.invalidate()
    settlement.resolve("{\"late\":true}")

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertEquals(1, target.settlementCount)
  }

  @Test
  fun `host destruction rejects the active invocation but permits a later host operation`() {
    val coordinator = InteractiveOperationCoordinator()
    val target = RecordingTarget()
    coordinator.claim(Settlement.once(target))

    coordinator.onHostDestroyed()

    assertEquals("E_UNAVAILABLE", target.error?.code)
    assertEquals(
      true,
      coordinator.claim(Settlement.once(RecordingTarget())),
    )
  }
}

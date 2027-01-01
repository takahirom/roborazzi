package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
class RoboVideoOptionsTest {
  @Test
  fun durationThatIsAWholeNumberOfFramesIsKept() {
    assertEquals(1000L, RoboVideoOptions(fps = 10).durationInWholeFramesMillis(1000))
    assertEquals(1000L, RoboVideoOptions(fps = 25).durationInWholeFramesMillis(1000))
  }

  @Test
  fun partialLastFrameIsRoundedUpToAFullStep() {
    // fps 30 -> 33ms step: 1000ms is 30 full steps and 10ms, so it becomes 31 steps.
    assertEquals(1023L, RoboVideoOptions(fps = 30).durationInWholeFramesMillis(1000))
    // fps 60 -> 17ms step: 59 steps cover 1003ms.
    assertEquals(1003L, RoboVideoOptions(fps = 60).durationInWholeFramesMillis(1000))
  }

  @Test
  fun durationShorterThanOneStepBecomesOneStep() {
    assertEquals(100L, RoboVideoOptions(fps = 10).durationInWholeFramesMillis(1))
  }

  @Test
  fun nonPositiveDurationIsRejected() {
    val error = assertFailsWith<IllegalArgumentException> {
      RoboVideoOptions(fps = 10).durationInWholeFramesMillis(0)
    }
    assertEquals("durationMillis must be > 0 but was 0", error.message)
  }

  @Test
  fun optionsWithTheSameValuesAreEqualWithoutAHook() {
    assertEquals(RoboVideoOptions(), RoboVideoOptions())
    assertEquals(RoboVideoOptions(fps = 20), RoboVideoOptions(fps = 20))
    // Callers compiled against 1.82.0 and earlier use the constructor without onAdvanceTime.
    val fromOldConstructor = RoboVideoOptions::class.java
      .getConstructor(Int::class.java, Long::class.java, Int::class.java)
      .newInstance(10, 3_000L, 0xFFFFFFFF.toInt())
    assertEquals(RoboVideoOptions(), fromOldConstructor)
    assertEquals(RoboVideoOptions().hashCode(), fromOldConstructor.hashCode())
  }
}

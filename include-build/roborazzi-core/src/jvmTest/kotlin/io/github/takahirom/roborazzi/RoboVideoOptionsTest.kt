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
}

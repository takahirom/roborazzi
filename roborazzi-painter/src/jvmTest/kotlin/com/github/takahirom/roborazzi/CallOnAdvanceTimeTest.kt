package com.github.takahirom.roborazzi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(InternalRoborazziApi::class)
class CallOnAdvanceTimeTest {
  private var clockMillis = 0L

  @Test
  fun aHookThatDoesNotMoveTheClockLeavesTheWholeStep() {
    assertEquals(100L, callOnAdvanceTime(100, onAdvanceTime = {}, currentTimeMillis = { clockMillis }))
  }

  @Test
  fun aHookThatMovesTheClockByPartOfTheStepLeavesTheRest() {
    val remaining = callOnAdvanceTime(
      100,
      onAdvanceTime = { clockMillis += 40 },
      currentTimeMillis = { clockMillis },
    )
    assertEquals(60L, remaining)
  }

  @Test
  fun aHookThatMovesTheClockByTheWholeStepLeavesNothing() {
    val remaining = callOnAdvanceTime(
      100,
      onAdvanceTime = { stepMillis -> clockMillis += stepMillis },
      currentTimeMillis = { clockMillis },
    )
    assertEquals(0L, remaining)
  }

  @Test
  fun aHookThatMovesTheClockPastTheStepFails() {
    val error = assertFailsWith<IllegalStateException> {
      callOnAdvanceTime(100, onAdvanceTime = { clockMillis += 150 }, currentTimeMillis = { clockMillis })
    }
    assertEquals(
      "onAdvanceTime advanced the Compose main clock by 150ms, but the step was 100ms. " +
        "Advance the clocks in onAdvanceTime by at most the step it receives.",
      error.message,
    )
  }
}

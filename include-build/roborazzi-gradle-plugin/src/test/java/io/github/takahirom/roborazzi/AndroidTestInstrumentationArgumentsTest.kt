package io.github.takahirom.roborazzi

import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidTestInstrumentationArgumentsTest {
  @Test
  fun passesTheSwitchAndTheTaskTypeToTheDevice() {
    val arguments = androidTestInstrumentationArguments(
      mapOf(
        "roborazzi.test.compare" to "true",
        "roborazzi.record.resizeScale" to "0.5",
      )
    )

    assertEquals(
      mapOf(
        "roborazzi.androidRuntime.experimental.enabled" to "true",
        "roborazzi.test.compare" to "true",
      ),
      arguments
    )
  }

  @Test
  fun passesOnlyTheSwitchWithoutATaskType() {
    assertEquals(
      mapOf("roborazzi.androidRuntime.experimental.enabled" to "true"),
      androidTestInstrumentationArguments(emptyMap())
    )
  }
}

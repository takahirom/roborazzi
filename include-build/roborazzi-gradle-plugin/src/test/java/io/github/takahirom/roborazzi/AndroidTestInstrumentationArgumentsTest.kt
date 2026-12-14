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
  fun letsTheTaskTheBuildRunsDecideTheTaskTypeOverTheProperties() {
    // As for a unit test: `roborazzi.test.record=true` in gradle.properties must not turn a verify
    // task into a verify that records.
    val arguments = androidTestInstrumentationArguments(
      mapOf("roborazzi.test.record" to "true"),
      AndroidTestRoborazziTasksRun(record = false, compare = false, verify = true),
    )

    assertEquals(
      mapOf(
        "roborazzi.androidRuntime.experimental.enabled" to "true",
        "roborazzi.test.record" to "false",
        "roborazzi.test.compare" to "false",
        "roborazzi.test.verify" to "true",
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

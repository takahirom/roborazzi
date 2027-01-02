package com.github.takahirom.roborazzi.sample

import android.os.SystemClock
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.recordRoboVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * The `onAdvanceTime` hook of [RoboVideoOptions] lets a test advance its app's coroutine clocks
 * together with the recording.
 */
@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.NexusOne)
class VideoOnAdvanceTimeTest {
  // The Compose rule shares this dispatcher, so its scheduler also drives the Compose main clock.
  private val composeDispatcher = StandardTestDispatcher()

  @get:Rule
  val composeTestRule = createComposeRule(composeDispatcher)

  @get:Rule
  val temporaryFolder = TemporaryFolder()

  @Test
  fun appCoroutinesKeepUpWithTheRecording() {
    val appDispatcher = StandardTestDispatcher()
    var appDelayDone = false
    composeTestRule.setContent { Text("content", Modifier.testTag("root")) }

    composeTestRule.onNodeWithTag("root").recordRoboVideo(
      composeRule = composeTestRule,
      filePath = File(temporaryFolder.root, "app_delay.gif").path,
      videoOptions = RoboVideoOptions(
        fps = 10,
        settleTimeoutMillis = 0,
        onAdvanceTime = { stepMillis ->
          appDispatcher.scheduler.advanceTimeBy(stepMillis)
          appDispatcher.scheduler.runCurrent()
        },
      ),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    ) {
      CoroutineScope(appDispatcher).launch {
        kotlinx.coroutines.delay(300)
        appDelayDone = true
      }
      delay(300)
      assertTrue("the app's delay(300) finished within 300ms of recording", appDelayDone)
    }
  }

  @Test
  fun advancingTheComposeSchedulerInTheHookDoesNotAdvanceTheMainClockTwice() {
    composeTestRule.setContent { Text("content", Modifier.testTag("root")) }
    // The main clock time and the step at each call of the hook.
    val calls = mutableListOf<Pair<Long, Long>>()
    val startMillis = composeTestRule.mainClock.currentTime

    composeTestRule.onNodeWithTag("root").recordRoboVideo(
      composeRule = composeTestRule,
      filePath = File(temporaryFolder.root, "shared_scheduler.gif").path,
      videoOptions = RoboVideoOptions(
        fps = 10,
        settleTimeoutMillis = 0,
        onAdvanceTime = { stepMillis ->
          calls += composeTestRule.mainClock.currentTime to stepMillis
          composeDispatcher.scheduler.advanceTimeBy(stepMillis)
        },
      ),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    ) {
      delay(500)
    }

    // The hook is called before the clock moves, so the first call sees the start time.
    assertEquals(startMillis, calls.first().first)
    val advancedBetweenCalls = calls.zipWithNext { (time, _), (nextTime, _) -> nextTime - time }
    assertEquals(listOf(100L, 100L, 100L, 100L), advancedBetweenCalls)
    // The last step too: the five 100ms steps advance the main clock by 500ms in total.
    assertEquals(500L, composeTestRule.mainClock.currentTime - startMillis)
  }

  @Test
  fun workDueAtTheEndOfAStepRunsWhenTheHookAdvancesTheComposeSchedulerByTheWholeStep() {
    composeTestRule.setContent { Text("content", Modifier.testTag("root")) }
    var delayDone = false
    var uptimeAtStart = 0L
    var uptimeWhenDone = 0L
    // Whether the work had run at each call of the hook.
    val doneAtCalls = mutableListOf<Boolean>()

    composeTestRule.onNodeWithTag("root").recordRoboVideo(
      composeRule = composeTestRule,
      filePath = File(temporaryFolder.root, "shared_scheduler_due_work.gif").path,
      videoOptions = RoboVideoOptions(
        fps = 10,
        settleTimeoutMillis = 0,
        // Advances by the whole step without runCurrent(), so the recording has to run the work
        // that is due exactly at the end of the step.
        onAdvanceTime = { stepMillis ->
          doneAtCalls += delayDone
          composeDispatcher.scheduler.advanceTimeBy(stepMillis)
        },
      ),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    ) {
      uptimeAtStart = SystemClock.uptimeMillis()
      CoroutineScope(composeDispatcher).launch {
        kotlinx.coroutines.delay(100)
        delayDone = true
        uptimeWhenDone = SystemClock.uptimeMillis()
      }
      delay(200)
    }

    assertEquals(listOf(false, true), doneAtCalls)
    // The work is due 100ms into the video, and sees the Android clock there too.
    val elapsed = uptimeWhenDone - uptimeAtStart
    assertTrue("the work saw the uptime ${elapsed}ms after the start", abs(elapsed - 100) <= 5)
  }
}

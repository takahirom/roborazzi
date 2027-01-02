package com.github.takahirom.roborazzi.sample

import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoboVideoRecorderScope
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.recordRoboVideo
import com.github.takahirom.roborazzi.recordScreenRoboVideoAfterSetup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * While a video is recorded, [SystemClock.uptimeMillis] and the Compose main clock advance together
 * with the video. Code such as an input gesture driver waits on one and reads the other.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.NexusOne)
class VideoClockTest {
  @get:Rule
  val composeTestRule = createComposeRule()

  @get:Rule
  val temporaryFolder = TemporaryFolder()

  // True only while recording: content that always redraws would never let Compose become idle.
  private var recording by mutableStateOf(false)

  @Test
  fun uptimeKeepsPaceWithTheVideoAt10FpsWhileTheScreenRedraws() = assertUptimeKeepsPace(fps = 10)

  @Test
  fun uptimeKeepsPaceWithTheVideoAt60FpsWhileTheScreenRedraws() = assertUptimeKeepsPace(fps = 60)

  @Test
  fun uptimeKeepsPaceWithTheVideoWhenDelaysEndInAShortStep() {
    // At 30fps, 100ms are steps of 33, 33, 33 and 1ms.
    assertUptimeKeepsPace(fps = 30, delayMillis = 100, times = 50)
  }

  private fun assertUptimeKeepsPace(fps: Int, delayMillis: Long = 200, times: Int = 10) {
    composeTestRule.setContent { RedrawingContent(recording) }

    // How far the uptime is ahead of the main clock, which advances by exactly the video time.
    val aheadMillis = mutableListOf<Long>()
    record(fps) {
      fun ahead() = SystemClock.uptimeMillis() - composeTestRule.mainClock.currentTime
      val atStart = ahead()
      val mainClockAtStart = composeTestRule.mainClock.currentTime
      repeat(times) {
        delay(delayMillis)
        aheadMillis += ahead() - atStart
      }
      assertEquals(
        delayMillis * times,
        composeTestRule.mainClock.currentTime - mainClockAtStart
      )
    }

    assertTrue("uptime ahead of the video (ms): $aheadMillis", aheadMillis.all { abs(it) <= 5 })
  }

  @Test
  fun aCoroutineThatDelaysSeesTheUptimeAdvanceLittleByLittle() {
    val uptimes = recordUptimesSeenByACoroutine {}

    val span = uptimes.last() - uptimes.first()
    assertTrue("the reads span ${span}ms of 1000ms", span >= 900)
    assertTrue("largest gap: ${largestGap(uptimes)}ms", largestGap(uptimes) <= 5)
  }

  @Test
  fun theUptimeGoesOnAfterAViewAnimatorMovedItFarAhead() {
    // A View animator runs to its end at once, which moves the uptime by its duration mid-step.
    val uptimes = recordUptimesSeenByACoroutine {
      ValueAnimator.ofFloat(0f, 1f).setDuration(300).start()
    }

    assertTrue("the animator moved the uptime: ${largestGap(uptimes)}ms", largestGap(uptimes) >= 200)
    val longestStop = uptimes.groupingBy { it }.eachCount().values.max()
    assertTrue("$longestStop reads in a row saw the same uptime", longestStop <= 20)
  }

  /** Reads the uptime after every delay(1) for 1s of video, and calls [midStep] 20ms into it. */
  private fun recordUptimesSeenByACoroutine(midStep: () -> Unit): List<Long> {
    val uptimes = mutableListOf<Long>()
    composeTestRule.setContent {
      RedrawingContent(recording)
      LaunchedEffect(recording) {
        while (recording) {
          kotlinx.coroutines.delay(1)
          uptimes += SystemClock.uptimeMillis()
          if (uptimes.size == 20) midStep()
        }
      }
    }
    var whileRecording = emptyList<Long>()
    record(fps = 10) {
      delay(1000)
      whileRecording = uptimes.toList()
    }
    return whileRecording
  }

  private fun largestGap(uptimes: List<Long>) = uptimes.zipWithNext { a, b -> b - a }.max()

  @Test
  @OptIn(InternalRoborazziApi::class)
  fun timeTheSetupTakesIsNotTakenOffTheFirstStep() {
    composeTestRule.setContent { RedrawingContent(recording) }
    var advancedMillis = 0L

    recordScreenRoboVideoAfterSetup(
      composeRule = composeTestRule,
      file = File(temporaryFolder.root, "setup.gif"),
      videoOptions = RoboVideoOptions(fps = 10, settleTimeoutMillis = 0),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      // Short enough that the clock does not count as far ahead, which would hide the time.
      setup = { ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS) },
    ) {
      val start = SystemClock.uptimeMillis()
      delay(100)
      advancedMillis = SystemClock.uptimeMillis() - start
    }

    assertTrue("the first step advanced ${advancedMillis}ms", abs(advancedMillis - 100) <= 5)
  }

  @Test
  fun theFrameDelayOfTheChoreographerIsRestoredWhenTheBlockThrows() {
    composeTestRule.setContent { RedrawingContent(recording) }
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(7))

    val thrown = assertThrows(IllegalStateException::class.java) {
      record(fps = 10) {
        delay(100)
        error("from the block")
      }
    }

    assertEquals("from the block", thrown.message)
    assertEquals(Duration.ofMillis(7), ShadowChoreographer.getFrameDelay())
  }

  @Test
  @LooperMode(LooperMode.Mode.LEGACY)
  @GraphicsMode(GraphicsMode.Mode.LEGACY)
  fun aVideoIsRecordedInTheLegacyLooperMode() {
    composeTestRule.setContent { RedrawingContent(recording) }

    record(fps = 10) { delay(100) }

    assertTrue(File(temporaryFolder.root, "clock.gif").length() > 0)
  }

  private fun record(fps: Int, block: RoboVideoRecorderScope.() -> Unit) {
    composeTestRule.onNodeWithTag("root").recordRoboVideo(
      composeRule = composeTestRule,
      filePath = File(temporaryFolder.root, "clock.gif").path,
      videoOptions = RoboVideoOptions(fps = fps, settleTimeoutMillis = 0),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    ) {
      recording = true
      try {
        block()
      } finally {
        recording = false
      }
    }
  }
}

@Composable
private fun RedrawingContent(redrawing: Boolean) {
  var frameMillis by remember { mutableLongStateOf(0L) }
  LaunchedEffect(redrawing) {
    while (redrawing) withFrameMillis { frameMillis = it }
  }
  // Also between the frames, as a gesture that moves something does.
  var moves by remember { mutableIntStateOf(0) }
  LaunchedEffect(redrawing) {
    while (redrawing) {
      kotlinx.coroutines.delay(1)
      moves++
    }
  }
  Box(
    Modifier
      .testTag("root")
      .size(100.dp)
      .drawBehind { drawRect(if ((frameMillis / 16 + moves) % 2 == 0L) Color.Red else Color.Blue) }
  )
}

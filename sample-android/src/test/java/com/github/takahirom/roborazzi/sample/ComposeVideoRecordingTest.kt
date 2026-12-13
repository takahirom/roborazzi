package com.github.takahirom.roborazzi.sample

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoboVideoRecorderScope
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.recordRoboVideo
import com.github.takahirom.roborazzi.recordScreenRoboVideo
import com.github.takahirom.roborazzi.roborazziSystemPropertyOutputDirectory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.NexusOne)
class ComposeVideoRecordingTest {
  @get:Rule
  val composeTestRule = createComposeRule()

  @get:Rule
  val temporaryFolder = TemporaryFolder()

  @Test
  fun recordVideoWithDelay() {
    composeTestRule.setContent {
      AnimatedBoxContent()
    }
    composeTestRule.onNodeWithTag("root")
      .recordRoboVideo(
        composeRule = composeTestRule,
        filePath = "${roborazziSystemPropertyOutputDirectory()}/manual_video_with_delay.gif",
        videoOptions = RoboVideoOptions(fps = 10),
      ) {
        composeTestRule.onNodeWithTag("toggle").performClick()
        delay(300)
        composeTestRule.onNodeWithTag("toggle").performClick()
        delay(300)
      }
  }

  @Test
  fun recordVideoAsApng() {
    composeTestRule.setContent {
      AnimatedBoxContent()
    }
    composeTestRule.onNodeWithTag("root")
      .recordRoboVideo(
        // A .png extension produces a lossless, full-color APNG instead of a GIF.
        composeRule = composeTestRule,
        filePath = "${roborazziSystemPropertyOutputDirectory()}/manual_video_apng.png",
        videoOptions = RoboVideoOptions(fps = 10),
      ) {
        composeTestRule.onNodeWithTag("toggle").performClick()
        delay(300)
        composeTestRule.onNodeWithTag("toggle").performClick()
        delay(300)
      }
  }

  @Test
  fun recordVideoScreen() {
    composeTestRule.setContent {
      AnimatedBoxContent()
    }
    // Screen-level recording keeps every frame at the device size even as the box grows/shrinks,
    // unlike the node-scoped variant whose frame dimensions track the animating content.
    recordScreenRoboVideo(
      composeRule = composeTestRule,
      filePath = "${roborazziSystemPropertyOutputDirectory()}/manual_video_screen.gif",
      videoOptions = RoboVideoOptions(fps = 10),
    ) {
      composeTestRule.onNodeWithTag("toggle").performClick()
      delay(300)
      composeTestRule.onNodeWithTag("toggle").performClick()
      delay(300)
    }
  }

  @Test
  fun delayAdvancesTheClockByExactlyItsDuration() {
    composeTestRule.setContent {
      AnimatedBoxContent()
    }
    var advancedMillis = -1L
    composeTestRule.onNodeWithTag("root")
      .recordRoboVideo(
        composeRule = composeTestRule,
        // Recorded to a temporary file whatever the Roborazzi task is: only the clock is checked.
        filePath = temporaryFolder.newFile("clock.gif").absolutePath,
        videoOptions = RoboVideoOptions(fps = 10, settleTimeoutMillis = 0),
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      ) {
        val start = composeTestRule.mainClock.currentTime
        delay(1000)
        advancedMillis = composeTestRule.mainClock.currentTime - start
      }
    // 10 steps of 100ms; the clock must not round each step up to a multiple of 16ms (112ms).
    assertEquals(1000L, advancedMillis)
  }

  @Test
  fun settlingAtShortFrameStepsRecordsTheWholeAnimation() {
    var expanded by mutableStateOf(false)
    composeTestRule.setContent {
      // No ripple, which keeps frames changing on its own and would hide an early stop.
      val boxSize by animateDpAsState(if (expanded) 200.dp else 50.dp, tween(300), label = "size")
      Box(Modifier.testTag("root").size(250.dp)) {
        Box(Modifier.size(boxSize).background(Color.Red))
      }
    }
    val file = temporaryFolder.newFile("settle.png")
    composeTestRule.onNodeWithTag("root")
      .recordRoboVideo(
        composeRule = composeTestRule,
        filePath = file.absolutePath,
        // 20ms steps are shorter than the three frames an animation takes to show its first change.
        videoOptions = RoboVideoOptions(fps = 50),
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      ) {
        expanded = true
      }
    // The 300ms animation must be recorded to its end (about 15 frames), not cut off at the first
    // unchanged frame.
    val frames = apngFrameCount(file)
    assertTrue("recorded $frames frames", frames >= 15)
  }

  @Test
  fun recordVideoSettlesWithoutDelay() {
    composeTestRule.setContent {
      AnimatedBoxContent()
    }
    composeTestRule.onNodeWithTag("root")
      .recordRoboVideo(
        composeRule = composeTestRule,
        filePath = "${roborazziSystemPropertyOutputDirectory()}/manual_video_settle.gif",
        videoOptions = RoboVideoOptions(fps = 10),
      ) {
        // No delay: the animation started by the click is recorded by the settle phase.
        composeTestRule.onNodeWithTag("toggle").performClick()
      }
  }

  // Records without a ripple: see AnimatedBoxContent for why. RenderThreadAnimationVideoTest checks
  // that a ripple is recorded the same in every run.
  @Test
  fun recordingTheSameInteractionGivesTheSameBytes() {
    val recordings = recordTheSameInteraction(times = 3)
    recordings.drop(1).forEach { assertArrayEquals(recordings.first(), it) }
  }

  private fun recordTheSameInteraction(times: Int): List<ByteArray> {
    var round by mutableStateOf(0)
    composeTestRule.setContent {
      // A new key resets the content, so every recording starts from the same state.
      key(round) { AnimatedBoxContent() }
    }
    return (0 until times).map { index ->
      round = index
      val file = temporaryFolder.newFile("video_$index.gif")
      composeTestRule.onNodeWithTag("root")
        .recordRoboVideo(
          composeRule = composeTestRule,
          file = file,
          videoOptions = RoboVideoOptions(fps = 10),
          roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        ) {
          clickTwice(composeTestRule)
        }
      file.readBytes()
    }
  }
}

/**
 * Two clicks: with only one, no ripple showed up in the recording, so a ripple test would pass
 * without checking anything.
 */
@OptIn(ExperimentalRoborazziApi::class)
internal fun RoboVideoRecorderScope.clickTwice(composeTestRule: ComposeContentTestRule) {
  composeTestRule.onNodeWithTag("toggle").performClick()
  delay(300)
  composeTestRule.onNodeWithTag("toggle").performClick()
  delay(300)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnimatedBoxContent(rippleEnabled: Boolean = false) {
  var expanded by remember { mutableStateOf(false) }
  val boxSize by animateDpAsState(if (expanded) 200.dp else 50.dp, tween(300), label = "size")
  // The ripple is off by default. Roborazzi makes the ripple follow Robolectric's clock, so a
  // ripple is recorded the same in every run, but its sparkle depends on Robolectric's current
  // time. Two recordings made at different points of one test start at different times and
  // differ, so the tests here that record twice in one test turn the ripple off.
  // RenderThreadAnimationVideoTest records the ripple in separate tests and checks that it is the
  // same.
  val rippleConfiguration = if (rippleEnabled) LocalRippleConfiguration.current else null
  CompositionLocalProvider(LocalRippleConfiguration provides rippleConfiguration) {
    Column(Modifier.testTag("root")) {
      Button(onClick = { expanded = !expanded }, modifier = Modifier.testTag("toggle")) {
        Text("toggle")
      }
      Box(
        Modifier
          .size(boxSize)
          .background(Color.Red)
      )
    }
  }
}

/** Counts the frames of an APNG by walking its chunks and counting the frame control chunks. */
private fun apngFrameCount(file: File): Int {
  val bytes = file.readBytes()
  var offset = 8 // PNG signature
  var frames = 0
  while (offset + 8 <= bytes.size) {
    val length = java.nio.ByteBuffer.wrap(bytes, offset, 4).int
    val type = String(bytes, offset + 4, 4, Charsets.US_ASCII)
    if (type == "fcTL") frames++
    offset += 12 + length // length, type, data, CRC
  }
  return frames
}

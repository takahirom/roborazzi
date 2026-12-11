package com.github.takahirom.roborazzi.sample

import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.recordRoboVideo
import com.github.takahirom.roborazzi.recordScreenRoboVideo
import com.github.takahirom.roborazzi.roborazziSystemPropertyOutputDirectory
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
  fun handlerCallbacksRunInStepWithTheComposeClock() {
    var expanded by mutableStateOf(false)
    composeTestRule.setContent {
      // No ripple: its RenderThread animation depends on host time and could change how far the
      // Looper clock moves in a step.
      val boxSize by animateDpAsState(if (expanded) 200.dp else 50.dp, tween(300), label = "size")
      Box(Modifier.testTag("root").size(250.dp)) {
        Box(Modifier.size(boxSize).background(Color.Red))
      }
    }
    var firedAtMillis = -1L
    composeTestRule.onNodeWithTag("root")
      .recordRoboVideo(
        composeRule = composeTestRule,
        // Recorded to a temporary file whatever the Roborazzi task is: only the clock is checked.
        filePath = temporaryFolder.newFile("handler.gif").absolutePath,
        videoOptions = RoboVideoOptions(fps = 10, settleTimeoutMillis = 0),
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      ) {
        // The animation keeps frames posted while recording, each of which moves the Looper clock.
        expanded = true
        val start = composeTestRule.mainClock.currentTime
        Handler(Looper.getMainLooper()).postDelayed(
          { firedAtMillis = composeTestRule.mainClock.currentTime - start },
          1000,
        )
        delay(1200)
      }
    // Views and Handlers use the main Looper clock. It may lead the Compose clock by a frame delay
    // within a step, but must not drift ahead step after step.
    assertEquals(1000L, firedAtMillis)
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
}

@Composable
private fun AnimatedBoxContent() {
  var expanded by remember { mutableStateOf(false) }
  val boxSize by animateDpAsState(if (expanded) 200.dp else 50.dp, tween(300), label = "size")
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

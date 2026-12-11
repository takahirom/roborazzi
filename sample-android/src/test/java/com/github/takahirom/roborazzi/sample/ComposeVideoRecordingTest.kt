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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.recordRoboVideo
import com.github.takahirom.roborazzi.recordScreenRoboVideo
import com.github.takahirom.roborazzi.roborazziSystemPropertyOutputDirectory
import org.junit.Assert.assertArrayEquals
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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

  @Test
  fun recordingTheSameInteractionGivesTheSameBytes() {
    val recordings = recordTheSameInteraction(times = 3, rippleEnabled = false)
    recordings.drop(1).forEach { assertArrayEquals(recordings.first(), it) }
  }

  @Ignore("A ripple runs on the RenderThread, which follows host time: https://github.com/robolectric/robolectric/issues/11973")
  @Test
  fun recordingTheSameInteractionWithRippleGivesTheSameBytes() {
    val recordings = recordTheSameInteraction(times = 3, rippleEnabled = true)
    recordings.drop(1).forEach { assertArrayEquals(recordings.first(), it) }
  }

  private fun recordTheSameInteraction(times: Int, rippleEnabled: Boolean): List<ByteArray> {
    var round by mutableStateOf(0)
    composeTestRule.setContent {
      // A new key resets the content, so every recording starts from the same state.
      key(round) { AnimatedBoxContent(rippleEnabled = rippleEnabled) }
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
          // Two clicks: with only one, no ripple showed up in the recording, so the ripple test
          // would pass without checking anything.
          composeTestRule.onNodeWithTag("toggle").performClick()
          delay(300)
          composeTestRule.onNodeWithTag("toggle").performClick()
          delay(300)
        }
      file.readBytes()
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnimatedBoxContent(rippleEnabled: Boolean = false) {
  var expanded by remember { mutableStateOf(false) }
  val boxSize by animateDpAsState(if (expanded) 200.dp else 50.dp, tween(300), label = "size")
  // A ripple animates on the RenderThread, which follows host time instead of Robolectric's clock,
  // so recordings that show one differ from run to run. Turning it off keeps the videos the same.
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

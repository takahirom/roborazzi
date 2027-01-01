package com.github.takahirom.roborazzi.sample

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.recordRoboVideo
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNativeHardwareRenderer
import java.io.File

/**
 * After a test that configures another HardwareRenderer shadow, Robolectric can keep that shadow on
 * the ThreadedRenderers of later tests in the same sandbox. Roborazzi's shadow must not break those
 * tests, whether they record or not. The tests run in name order so the other shadow comes first.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34, 35], qualifiers = RobolectricDeviceQualifiers.NexusOne)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class RenderThreadClockAfterOtherShadowTest {
  @get:Rule
  val composeTestRule = createComposeRule()

  @get:Rule
  val temporaryFolder = TemporaryFolder()

  @Config(shadows = [ShadowNativeHardwareRenderer::class])
  @Test
  fun a_screenshotWithAnotherShadow() {
    screenshot()
  }

  @Test
  fun b_screenshotAfterAnotherShadow() {
    screenshot()
  }

  @Test
  fun c_recordAfterAnotherShadow() {
    val file = File(temporaryFolder.root, "video.gif")
    composeTestRule.setContent { AnimatedBoxContent(rippleEnabled = true) }
    composeTestRule.onNodeWithTag("root")
      .recordRoboVideo(
        composeRule = composeTestRule,
        file = file,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      ) {
        clickTwice(composeTestRule)
      }

    assertTrue(file.length() > 0)
  }

  private fun screenshot() {
    val file = File(temporaryFolder.root, "screenshot.png")
    composeTestRule.setContent { AnimatedBoxContent(rippleEnabled = true) }
    composeTestRule.onNodeWithTag("root")
      .captureRoboImage(file, RoborazziOptions(taskType = RoborazziTaskType.Record))

    assertTrue(file.length() > 0)
  }
}

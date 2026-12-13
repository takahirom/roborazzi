package com.github.takahirom.roborazzi.sample

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.Dump
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.recordRoboVideo
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNativeHardwareRenderer
import java.io.File

/**
 * When Roborazzi cannot make RenderThread animations follow Robolectric's clock, only recordings
 * fail, and they fail before any frame is kept, so no video is written or overwritten. Recordings
 * that don't draw through the RenderThread keep working.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.NexusOne)
class RenderThreadClockUnavailableVideoTest {
  @get:Rule
  val composeTestRule = createComposeRule()

  @get:Rule
  val temporaryFolder = TemporaryFolder()

  // A test can configure its own HardwareRenderer shadow; then Roborazzi's is not used.
  @Config(shadows = [ShadowNativeHardwareRenderer::class])
  @Test
  fun recordFailsWithoutWritingWhenAnotherShadowIsConfigured() {
    val file = File(temporaryFolder.root, "video.gif")

    val error = assertThrows(IllegalStateException::class.java) {
      record(file, RoborazziTaskType.Record)
    }

    assertTrue(error.message, error.message!!.contains(DISABLE_PROPERTY))
    assertFalse(file.exists())
  }

  @Config(shadows = [ShadowNativeHardwareRenderer::class])
  @Test
  fun verifyAndRecordFailsWithoutTouchingTheGoldenWhenAnotherShadowIsConfigured() {
    val golden = File(temporaryFolder.root, "video.gif")
    val goldenBytes = byteArrayOf(1, 2, 3)
    golden.writeBytes(goldenBytes)

    val error = assertThrows(IllegalStateException::class.java) {
      record(golden, RoborazziTaskType.VerifyAndRecord)
    }

    assertTrue(error.message, error.message!!.contains(DISABLE_PROPERTY))

    assertArrayEquals(goldenBytes, golden.readBytes())
    assertEquals(listOf("video.gif"), temporaryFolder.root.list()!!.toList())
  }

  @Config(shadows = [ShadowNativeHardwareRenderer::class])
  @Test
  fun compareFailsWithoutWritingWhenAnotherShadowIsConfigured() {
    val golden = File(temporaryFolder.root, "video.gif")
    val goldenBytes = byteArrayOf(1, 2, 3)
    golden.writeBytes(goldenBytes)

    val error = assertThrows(IllegalStateException::class.java) {
      record(golden, RoborazziTaskType.Compare)
    }

    assertTrue(error.message, error.message!!.contains(DISABLE_PROPERTY))

    assertArrayEquals(goldenBytes, golden.readBytes())
    assertEquals(listOf("video.gif"), temporaryFolder.root.list()!!.toList())
  }

  // The tests below configure another HardwareRenderer shadow, so they would fail if Roborazzi
  // tried to change the RenderThread's clock. Recordings that don't draw through the RenderThread
  // work as before.

  @Config(shadows = [ShadowNativeHardwareRenderer::class])
  @GraphicsMode(GraphicsMode.Mode.LEGACY)
  @Test
  fun recordWorksWithLegacyGraphics() {
    val file = File(temporaryFolder.root, "video.gif")

    record(file, RoborazziTaskType.Record)

    assertTrue(file.length() > 0)
  }

  @Config(sdk = [28])
  @Test
  fun recordWorksBelowSdk29() {
    val file = File(temporaryFolder.root, "video.gif")

    record(file, RoborazziTaskType.Record)

    assertTrue(file.length() > 0)
  }

  @Config(shadows = [ShadowNativeHardwareRenderer::class])
  @Test
  fun recordWorksWithSoftwarePixelCopy() {
    val file = File(temporaryFolder.root, "video.gif")
    val previous = System.setProperty(PIXEL_COPY_RENDER_MODE, "software")
    try {
      record(file, RoborazziTaskType.Record)
    } finally {
      if (previous == null) System.clearProperty(PIXEL_COPY_RENDER_MODE)
      else System.setProperty(PIXEL_COPY_RENDER_MODE, previous)
    }

    assertTrue(file.length() > 0)
  }

  @Config(shadows = [ShadowNativeHardwareRenderer::class])
  @Test
  fun recordWorksWithDumpWithoutScreenshot() {
    val file = File(temporaryFolder.root, "video.gif")
    record(file, RoborazziTaskType.Record, RoborazziOptions.CaptureType.Dump(takeScreenShot = false))

    assertTrue(file.length() > 0)
  }

  private fun record(
    file: File,
    taskType: RoborazziTaskType,
    captureType: RoborazziOptions.CaptureType = RoborazziOptions.CaptureType.Screenshot(),
  ) {
    composeTestRule.setContent { AnimatedBoxContent(rippleEnabled = true) }
    composeTestRule.onNodeWithTag("root")
      .recordRoboVideo(
        composeRule = composeTestRule,
        file = file,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = RoborazziOptions(taskType = taskType, captureType = captureType),
      ) {
        clickTwice(composeTestRule)
      }
  }

  private companion object {
    const val DISABLE_PROPERTY = "roborazzi.video.syncRenderThreadClock=false"
    const val PIXEL_COPY_RENDER_MODE = "robolectric.pixelCopyRenderMode"
  }
}

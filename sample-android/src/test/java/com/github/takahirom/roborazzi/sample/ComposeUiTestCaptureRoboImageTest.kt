package com.github.takahirom.roborazzi.sample

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The image functions take no test environment, so they work in runComposeUiTest (no JUnit4 rule)
 * as they do with a ComposeTestRule.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.NexusOne)
class ComposeUiTestCaptureRoboImageTest {
  @get:Rule
  val temporaryFolder = TemporaryFolder()

  private val record = RoborazziOptions(taskType = RoborazziTaskType.Record)

  @Test
  fun nodeAndScreenCaptureWorkInRunComposeUiTest() {
    val node = File(temporaryFolder.root, "node.png")
    val screen = File(temporaryFolder.root, "screen.png")
    runComposeUiTest {
      setContent { Box(Modifier.size(50.dp).background(Color.Blue).testTag("box")) }
      onNodeWithTag("box").captureRoboImage(file = node, roborazziOptions = record)
      captureScreenRoboImage(file = screen, roborazziOptions = record)
    }
    val nodeBitmap = BitmapFactory.decodeFile(node.path)
    assertEquals(Color.Blue, Color(nodeBitmap.getPixel(10, 10)))
    val screenBitmap = BitmapFactory.decodeFile(screen.path)
    assertEquals(Color.Blue, Color(screenBitmap.getPixel(10, 10)))
  }
}

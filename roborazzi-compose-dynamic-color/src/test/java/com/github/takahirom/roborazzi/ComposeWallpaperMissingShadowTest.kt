package com.github.takahirom.roborazzi

import androidx.compose.ui.layout.Layout
import androidx.compose.ui.tooling.preview.Wallpapers
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w200dp-h400dp-notnight-160dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposeWallpaperMissingShadowTest {
  @get:Rule val temporaryFolder = TemporaryFolder()

  @Test fun wallpaperWithoutDynamicColorShadowThrowsIllegalStateException() {
    try {
      captureRoboImage(
        file = temporaryFolder.newFile("missing-shadow.png"),
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        roborazziComposeOptions = RoborazziComposeOptions {
          size(20, 20)
          wallpaper(Wallpapers.RED_DOMINATED_EXAMPLE)
        },
      ) {
        Layout(content = {}) { _, constraints ->
          layout(constraints.minWidth, constraints.minHeight) {}
        }
      }
      fail("Expected IllegalStateException when RoborazziShadowDynamicColorResources is not registered")
    } catch (e: IllegalStateException) {
      val message = e.message.orEmpty()
      assertTrue(
        "Expected RoborazziShadowDynamicColorResources in message, got: $message",
        message.contains("RoborazziShadowDynamicColorResources"),
      )
    }
  }

  @Test fun wallpaperNoneWithoutDynamicColorShadowSucceeds() {
    captureRoboImage(
      file = temporaryFolder.newFile("missing-shadow-none.png"),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      roborazziComposeOptions = RoborazziComposeOptions {
        size(20, 20)
        wallpaper(Wallpapers.NONE)
      },
    ) {
      Layout(content = {}) { _, constraints ->
        layout(constraints.minWidth, constraints.minHeight) {}
      }
    }
  }
}

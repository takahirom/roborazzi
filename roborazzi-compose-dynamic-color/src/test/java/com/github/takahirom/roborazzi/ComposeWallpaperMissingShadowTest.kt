package com.github.takahirom.roborazzi

import androidx.compose.ui.layout.Layout
import androidx.compose.ui.tooling.preview.Wallpapers
import com.github.takahirom.roborazzi.dynamiccolor.DynamicColorRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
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
    val error = assertThrows(IllegalStateException::class.java) {
      captureWithWallpaper(Wallpapers.RED_DOMINATED_EXAMPLE)
    }

    assertTrue(
      "Expected RoborazziShadowDynamicColorResources in message, got: ${error.message}",
      error.message.orEmpty().contains("RoborazziShadowDynamicColorResources"),
    )
    assertFalse(DynamicColorRegistry.isActive())
  }

  @Test fun wallpaperNoneWithoutDynamicColorShadowSucceeds() {
    captureWithWallpaper(Wallpapers.NONE)
  }

  private fun captureWithWallpaper(wallpaper: Int) {
    captureRoboImage(
      file = temporaryFolder.newFile("missing-shadow-$wallpaper.png"),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      roborazziComposeOptions = RoborazziComposeOptions {
        size(20, 20)
        wallpaper(wallpaper)
      },
    ) {
      Layout(content = {}) { _, constraints ->
        layout(constraints.minWidth, constraints.minHeight) {}
      }
    }
  }
}

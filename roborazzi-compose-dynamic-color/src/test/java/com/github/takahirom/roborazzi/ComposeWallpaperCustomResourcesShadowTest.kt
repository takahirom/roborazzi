package com.github.takahirom.roborazzi

import android.content.res.Resources
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Wallpapers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowResources
import org.robolectric.util.ReflectionHelpers.ClassParameter

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w200dp-h400dp-notnight-160dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposeWallpaperCustomResourcesShadowTest {
  @get:Rule val temporaryFolder = TemporaryFolder()

  @Config(shadows = [NonDelegatingCustomResourcesShadow::class])
  @Test fun nonDelegatingCustomResourcesShadowThrowsActionableIllegalStateException() {
    val error = assertThrows(IllegalStateException::class.java) {
      captureWithWallpaper(Wallpapers.RED_DOMINATED_EXAMPLE)
    }

    val message = error.message.orEmpty()
    assertTrue("Expected custom shadow name in message, got: $message", message.contains("NonDelegatingCustomResourcesShadow"))
    assertTrue("Expected RoborazziShadowDynamicColorResources in message, got: $message", message.contains("RoborazziShadowDynamicColorResources"))
    assertTrue("Expected resolveDynamicColor guidance in message, got: $message", message.contains("resolveDynamicColor"))
    assertNull(RoborazziShadowDynamicColorResources.resolveDynamicColor(android.R.color.system_accent1_500))
  }

  @Config(shadows = [DelegatingCustomResourcesShadow::class])
  @Test fun delegatingCustomResourcesShadowSucceedsAndResolvesDynamicColors() {
    val defaultColor = currentAccentColor()
    var capturedColor = 0

    captureWithWallpaper(Wallpapers.RED_DOMINATED_EXAMPLE) { color ->
      capturedColor = color
    }

    assertNotEquals(defaultColor, capturedColor)
    assertEquals(defaultColor, currentAccentColor())
  }

  private fun captureWithWallpaper(
    wallpaper: Int,
    onAccentColor: (Int) -> Unit = {},
  ) {
    captureRoboImage(
      file = temporaryFolder.newFile("custom-shadow-$wallpaper.png"),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      roborazziComposeOptions = RoborazziComposeOptions {
        size(20, 20)
        wallpaper(wallpaper)
      },
    ) {
      onAccentColor(
        LocalContext.current.resources.getColor(
          android.R.color.system_accent1_500,
          null,
        )
      )
      Layout(content = {}) { _, constraints ->
        layout(constraints.minWidth, constraints.minHeight) {}
      }
    }
  }

  private fun currentAccentColor(): Int =
    RuntimeEnvironment.getApplication().resources.getColor(
      android.R.color.system_accent1_500,
      null,
    )

  @Implements(Resources::class)
  class NonDelegatingCustomResourcesShadow : ShadowResources()

  @Implements(Resources::class)
  class DelegatingCustomResourcesShadow : ShadowResources() {
    @RealObject
    internal lateinit var myRealResources: Resources

    @Implementation
    fun getColor(id: Int, theme: Resources.Theme?): Int {
      RoborazziShadowDynamicColorResources.resolveDynamicColor(id)?.let { return it }
      return Shadow.directlyOn(
        myRealResources,
        Resources::class.java,
        "getColor",
        ClassParameter(Int::class.javaPrimitiveType, id),
        ClassParameter(Resources.Theme::class.java, theme),
      )
    }
  }
}

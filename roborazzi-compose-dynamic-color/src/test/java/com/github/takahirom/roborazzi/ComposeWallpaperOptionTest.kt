package com.github.takahirom.roborazzi

import android.app.Activity
import android.content.res.Resources
import android.util.TypedValue
import androidx.activity.ComponentActivity
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Wallpapers
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
  sdk = [33],
  qualifiers = "w200dp-h400dp-notnight-160dpi",
  shadows = [
    RoborazziShadowDynamicColorResources::class,
    RoborazziShadowDynamicColorResources.Theme::class,
  ],
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposeWallpaperOptionTest {
  @get:Rule val temporaryFolder = TemporaryFolder()

  @Test fun captureWithoutWallpaperOptionLeavesDefaultSystemColorsUntouched() {
    val defaultColor = currentAccentColor()
    val defaultSystemColor = currentSystemAccentColor()

    var capturedColor = 0
    var capturedSystemColor = 0
    capture(wallpaper = null) { color, sysColor ->
      capturedColor = color
      capturedSystemColor = sysColor
    }

    assertEquals(defaultColor, capturedColor)
    assertEquals(defaultSystemColor, capturedSystemColor)
    assertEquals(defaultColor, currentAccentColor())
  }

  @Test fun wallpaperNoneLeavesDefaultSystemColorsUntouched() {
    val defaultColor = currentAccentColor()

    var capturedColor = 0
    capture(wallpaper = Wallpapers.NONE) { color, _ ->
      capturedColor = color
    }

    assertEquals(defaultColor, capturedColor)
    assertEquals(defaultColor, currentAccentColor())
  }

  @Test fun nonSystemColorsRemainUnchangedWhileWallpaperIsActive() {
    val defaultNonSystemColor = RuntimeEnvironment.getApplication().resources.getColor(
      android.R.color.holo_blue_bright,
      null,
    )
    var capturedNonSystemColor = 0
    var capturedSystemTypedValue = 0
    val defaultSystemColor = currentAccentColor()

    captureRoboImage(
      file = temporaryFolder.newFile("wallpaper-non-system-${captureIndex++}.png"),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      roborazziComposeOptions = RoborazziComposeOptions {
        size(20, 20)
        wallpaper(Wallpapers.GREEN_DOMINATED_EXAMPLE)
      },
    ) {
      val resources = LocalContext.current.resources
      capturedNonSystemColor = resources.getColor(android.R.color.holo_blue_bright, null)
      val outValue = TypedValue()
      resources.getValue(android.R.color.system_accent1_500, outValue, true)
      capturedSystemTypedValue = outValue.data
      Layout(content = {}) { _, constraints ->
        layout(constraints.minWidth, constraints.minHeight) {}
      }
    }

    assertEquals(defaultNonSystemColor, capturedNonSystemColor)
    assertNotEquals(defaultSystemColor, capturedSystemTypedValue)
    assertEquals(defaultSystemColor, currentAccentColor())
  }

  @Test fun consecutiveCapturesRestoreAndSwitchWallpaperColors() {
    val defaultColor = currentAccentColor()

    var redColor = 0
    capture(wallpaper = Wallpapers.RED_DOMINATED_EXAMPLE) { color, _ ->
      redColor = color
    }
    assertNotEquals(defaultColor, redColor)
    assertEquals(defaultColor, currentAccentColor())

    // Subsequent capture without wallpaper must see default system colors, not leaked red.
    var noWallpaperColor = 0
    capture(wallpaper = null) { color, _ ->
      noWallpaperColor = color
    }
    assertEquals(defaultColor, noWallpaperColor)
    assertEquals(defaultColor, currentAccentColor())

    // Subsequent capture with a different wallpaper must apply the new wallpaper colors and restore after.
    var greenColor = 0
    capture(wallpaper = Wallpapers.GREEN_DOMINATED_EXAMPLE) { color, _ ->
      greenColor = color
    }
    assertNotEquals(defaultColor, greenColor)
    assertNotEquals(redColor, greenColor)
    assertEquals(defaultColor, currentAccentColor())
  }

  @Test fun beforeCaptureFailureRestoresDefaultSystemColors() {
    val defaultColor = currentAccentColor()
    val failure = ExpectedFailure()
    var colorDuringCapture = 0

    assertFailure(failure) {
      capture(
        wallpaper = Wallpapers.RED_DOMINATED_EXAMPLE,
        extraOptions = arrayOf(
          object : RoborazziComposeCaptureOption {
            override fun beforeCapture() {
              throw failure
            }
            override fun afterCapture() = Unit
          }
        ),
      ) { color, _ ->
        colorDuringCapture = color
      }
    }

    assertNotEquals(defaultColor, colorDuringCapture)
    assertEquals(defaultColor, currentAccentColor())
  }

  @Test fun configurationFailureRestoresDefaultSystemColors() {
    val defaultColor = currentAccentColor()
    val failure = ExpectedFailure()

    assertFailure(failure) {
      capture(
        wallpaper = Wallpapers.RED_DOMINATED_EXAMPLE,
        extraOptions = arrayOf(
          object : RoborazziComposeActivityScenarioOption {
            override fun configureWithActivityScenario(scenario: ActivityScenario<out Activity>) {
              throw failure
            }
          }
        ),
      )
    }

    assertEquals(defaultColor, currentAccentColor())
  }

  @Test fun setupFailureRestoresDefaultSystemColors() {
    val defaultColor = currentAccentColor()
    val failure = ExpectedFailure()

    assertFailure(failure) {
      capture(Wallpapers.RED_DOMINATED_EXAMPLE, failingSetupOption(failure))
    }

    assertEquals(defaultColor, currentAccentColor())
    assertEquals(defaultColor, captureAccentColor(wallpaper = null))
  }

  @Test fun scenarioCreationFailureRestoresDefaultSystemColors() {
    val defaultColor = currentAccentColor()
    val failure = ExpectedFailure()

    assertFailure(failure) {
      capture(Wallpapers.RED_DOMINATED_EXAMPLE, failingScenarioCreatorOption(failure))
    }

    assertEquals(defaultColor, currentAccentColor())
    assertEquals(defaultColor, captureAccentColor(wallpaper = null))
  }

  // Generated preview tests apply the setup in the rule and again in captureRoboImage().
  // Closing the inner setup must bring back the outer wallpaper, not the defaults.
  @Test fun nestedSetupRestoresOuterWallpaperColors() {
    val defaultColor = currentAccentColor()
    val outer = RoborazziComposeOptions { wallpaper(Wallpapers.RED_DOMINATED_EXAMPLE) }
    var outerColor = 0
    var innerColor = 0
    var colorAfterInner = 0
    outer.withSetup {
      outerColor = currentAccentColor()
      innerColor = captureAccentColor(wallpaper = Wallpapers.BLUE_DOMINATED_EXAMPLE)
      colorAfterInner = currentAccentColor()
    }

    assertNotEquals(defaultColor, outerColor)
    assertNotEquals(outerColor, innerColor)
    assertEquals(outerColor, colorAfterInner)
    assertEquals(defaultColor, currentAccentColor())
  }

  // API < 31 has no dynamic color system resources; wallpaper() must be a safe no-op.
  @Config(sdk = [30])
  @Test fun wallpaperOnApi30IsNoOpWithoutCrash() {
    var resolvedDuringCapture: Int? = -1
    captureRoboImage(
      file = temporaryFolder.newFile("wallpaper-api30-${captureIndex++}.png"),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      roborazziComposeOptions = RoborazziComposeOptions {
        size(20, 20)
        wallpaper(Wallpapers.RED_DOMINATED_EXAMPLE)
      },
    ) {
      resolvedDuringCapture = RoborazziShadowDynamicColorResources.resolveDynamicColor(
        android.R.color.system_accent1_500
      )
      Layout(content = {}) { _, constraints ->
        layout(constraints.minWidth, constraints.minHeight) {}
      }
    }

    assertEquals(null, resolvedDuringCapture)
  }

  // API 34 introduces semantic system color tokens (Api34DynamicColorMapper, e.g. system_primary_container_light).
  @Config(sdk = [34])
  @Test fun redWallpaperOnApi34UsesSpec2025PrimaryContainerColor() {
    var primaryContainer = 0
    captureRoboImage(
      file = temporaryFolder.newFile("wallpaper-api34-${captureIndex++}.png"),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      roborazziComposeOptions = RoborazziComposeOptions {
        size(20, 20)
        wallpaper(Wallpapers.RED_DOMINATED_EXAMPLE)
      },
    ) {
      primaryContainer = LocalContext.current.resources.getColor(
        android.R.color.system_primary_container_light,
        null,
      )
      Layout(content = {}) { _, constraints ->
        layout(constraints.minWidth, constraints.minHeight) {}
      }
    }

    assertEquals(
      "#FAAB94",
      String.format("#%06X", primaryContainer and 0xFFFFFF),
    )
  }

  // API 35 introduces the system_error_* tonal palette (Api35DynamicColorMapper).
  @Config(sdk = [35])
  @Test fun wallpaperOnApi35AppliesErrorTonalPaletteAndRestores() {
    val defaultErrorColor = RuntimeEnvironment.getApplication().resources.getColor(
      android.R.color.system_error_500,
      null,
    )
    var capturedErrorColor = 0
    captureRoboImage(
      file = temporaryFolder.newFile("wallpaper-api35-${captureIndex++}.png"),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      roborazziComposeOptions = RoborazziComposeOptions {
        size(20, 20)
        wallpaper(Wallpapers.RED_DOMINATED_EXAMPLE)
      },
    ) {
      capturedErrorColor = LocalContext.current.resources.getColor(
        android.R.color.system_error_500,
        null,
      )
      Layout(content = {}) { _, constraints ->
        layout(constraints.minWidth, constraints.minHeight) {}
      }
    }

    assertNotEquals(defaultErrorColor, capturedErrorColor)
    assertEquals(
      defaultErrorColor,
      RuntimeEnvironment.getApplication().resources.getColor(
        android.R.color.system_error_500,
        null,
      ),
    )
  }

  private fun captureAccentColor(wallpaper: Int?): Int {
    var capturedColor = 0
    capture(wallpaper = wallpaper) { color, _ ->
      capturedColor = color
    }
    return capturedColor
  }

  private fun capture(
    wallpaper: Int?,
    vararg extraOptions: RoborazziComposeOption,
    onColorsRead: (contextColor: Int, systemColor: Int) -> Unit = { _, _ -> },
  ) {
    captureRoboImage(
      file = temporaryFolder.newFile("wallpaper-capture-${captureIndex++}.png"),
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      roborazziComposeOptions = RoborazziComposeOptions {
        size(20, 20)
        if (wallpaper != null) {
          wallpaper(wallpaper)
        }
        extraOptions.forEach { addOption(it) }
      },
    ) {
      val contextColor = LocalContext.current.resources.getColor(
        android.R.color.system_accent1_500,
        null,
      )
      val systemColor = Resources.getSystem().getColor(
        android.R.color.system_accent1_500,
        null,
      )
      onColorsRead(contextColor, systemColor)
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

  private fun currentSystemAccentColor(): Int =
    Resources.getSystem().getColor(
      android.R.color.system_accent1_500,
      null,
    )

  private var captureIndex = 0
  private class ExpectedFailure : RuntimeException()

  private fun failingSetupOption(failure: Throwable) = object : RoborazziComposeSetupOption {
    override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
      throw failure
    }
  }

  private fun failingScenarioCreatorOption(failure: Throwable) =
    object : RoborazziComposeActivityScenarioCreatorOption {
      override fun createScenario(
        chain: () -> ActivityScenario<out ComponentActivity>,
      ): ActivityScenario<out ComponentActivity> {
        throw failure
      }
    }

  private fun assertFailure(expected: ExpectedFailure, block: () -> Unit) {
    try {
      block()
      fail("Expected capture failure")
    } catch (actual: ExpectedFailure) {
      assertSame(expected, actual)
    }
  }
}

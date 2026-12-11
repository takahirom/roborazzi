package com.github.takahirom.roborazzi

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.dynamiccolor.DynamicColorRegistry
import org.robolectric.RuntimeEnvironment.setFontScale
import org.robolectric.RuntimeEnvironment.setQualifiers
import org.robolectric.shadows.ShadowDisplay

@ExperimentalRoborazziApi
interface RoborazziComposeOption

@ExperimentalRoborazziApi
interface RoborazziComposeSetupOption : RoborazziComposeOption {
  class ConfigBuilder {
    private val qualifiers = mutableListOf<String>()

    fun addRobolectricQualifier(qualifier: String) {
      qualifiers.add(qualifier)
    }

    internal fun applyToRobolectric() {
      // setQualifiers() has a little performance overhead.
      // That's why we use a single call to setQualifiers() instead of multiple calls.
      val qualifiersStr = qualifiers.joinToString(separator = " ") { "+$it" }
      if (qualifiersStr.isNotBlank()) {
        setQualifiers(qualifiersStr)
      }
    }
  }

  fun configure(configBuilder: ConfigBuilder)
}

@ExperimentalRoborazziApi
interface RoborazziComposeActivityScenarioOption : RoborazziComposeOption {
  fun configureWithActivityScenario(scenario: ActivityScenario<out Activity>)
}

@ExperimentalRoborazziApi
interface RoborazziComposeActivityScenarioCreatorOption : RoborazziComposeOption {
  @Suppress("RemoveRedundantQualifierName")
  fun createScenario(chain: () -> ActivityScenario<out androidx.activity.ComponentActivity>): ActivityScenario<out androidx.activity.ComponentActivity>
}

@ExperimentalRoborazziApi
interface RoborazziComposeComposableOption : RoborazziComposeOption {
  fun configureWithComposable(content: @Composable () -> Unit): @Composable () -> Unit
}

@ExperimentalRoborazziApi
interface RoborazziComposeCaptureOption : RoborazziComposeOption {
  fun beforeCapture()
  fun afterCapture()
}

@ExperimentalRoborazziApi
class RoborazziComposeOptions private constructor(
  // Every option exactly once, in the order passed to addOption(). The per-type lists below are
  // derived from it so that an option implementing several option interfaces is never duplicated.
  private val options: List<RoborazziComposeOption>,
) {
  private val activityScenarioCreatorOptions =
    options.filterIsInstance<RoborazziComposeActivityScenarioCreatorOption>()
  private val activityScenarioOptions =
    options.filterIsInstance<RoborazziComposeActivityScenarioOption>()
  private val composableOptions = options.filterIsInstance<RoborazziComposeComposableOption>()
  private val setupOptions = options.filterIsInstance<RoborazziComposeSetupOption>()
  private val captureOptions = options.filterIsInstance<RoborazziComposeCaptureOption>()

  class Builder {
    private val options = mutableListOf<RoborazziComposeOption>()

    fun addOption(option: RoborazziComposeOption): Builder {
      options.add(option)
      return this
    }

    fun build(): RoborazziComposeOptions {
      return RoborazziComposeOptions(options = options.toList())
    }
  }

  /** Every option exactly once, in the order they were added. */
  @ExperimentalRoborazziApi
  fun allOptions(): List<RoborazziComposeOption> = options

  fun builder(): Builder {
    return Builder()
      .apply {
        options.forEach { addOption(it) }
      }
  }

  @ExperimentalRoborazziApi
  fun createScenario(chain: () -> ActivityScenario<out androidx.activity.ComponentActivity>): ActivityScenario<out androidx.activity.ComponentActivity> {
    return activityScenarioCreatorOptions.fold(chain) { acc, option ->
      { option.createScenario(acc) }
    }()
  }

  @ExperimentalRoborazziApi
  @OptIn(InternalRoborazziApi::class)
  fun configured(
    activityScenario: ActivityScenario<out Activity>,
    content: @Composable () -> Unit
  ): @Composable () -> Unit {
    applySetup()
    return configuredAfterSetup(activityScenario, content)
  }

  /** Applies the Activity and Composable options, assuming [applySetup] already ran. */
  internal fun configuredAfterSetup(
    activityScenario: ActivityScenario<out Activity>,
    content: @Composable () -> Unit
  ): @Composable () -> Unit {
    activityScenarioOptions.forEach { it.configureWithActivityScenario(activityScenario) }
    var appliedContent = content
    composableOptions.forEach { config ->
      appliedContent = config.configureWithComposable(appliedContent)
    }
    return {
      appliedContent()
    }
  }

  /** Applies environment settings without requiring an ActivityScenario. */
  @InternalRoborazziApi
  fun applySetup() {
    val configBuilder = RoborazziComposeSetupOption.ConfigBuilder()
    setupOptions.forEach { it.configure(configBuilder) }
    configBuilder.applyToRobolectric()
  }

  fun beforeCapture() {
    captureOptions.forEach { it.beforeCapture() }
  }

  fun afterCapture() {
    captureOptions.forEach { it.afterCapture() }
  }

  companion object {
    operator fun invoke(block: Builder.() -> Unit = {}): RoborazziComposeOptions {
      return Builder().apply(block).build()
    }
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.size(
  widthDp: Int = 0,
  heightDp: Int = 0
): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeSizeOption(widthDp, heightDp))
}

@ExperimentalRoborazziApi
data class RoborazziComposeSizeOption(val widthDp: Int, val heightDp: Int) :
  RoborazziComposeSetupOption,
  RoborazziComposeComposableOption {
  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    if (widthDp <= 0 && heightDp <= 0) return

    val qualifiers = mutableListOf<String>()
    if (widthDp > 0) qualifiers.add("w${widthDp}dp")
    if (heightDp > 0) qualifiers.add("h${heightDp}dp")

    if (widthDp > 0 && heightDp > 0) {
      qualifiers.add(if (widthDp > heightDp) "land" else "port")
    } else {
      val display = ShadowDisplay.getDefaultDisplay()
      val dm = android.util.DisplayMetrics()
      @Suppress("DEPRECATION") // We use ShadowDisplay to get the display metrics
      display.getRealMetrics(dm)
      val currentWdp = (dm.widthPixels / dm.density).toInt()
      val currentHdp = (dm.heightPixels / dm.density).toInt()
      val w = if (widthDp > 0) widthDp else currentWdp
      val h = if (heightDp > 0) heightDp else currentHdp
      qualifiers.add(if (w > h) "land" else "port")
    }

    configBuilder.addRobolectricQualifier(qualifiers.joinToString("-"))
  }

  override fun configureWithComposable(content: @Composable () -> Unit): @Composable () -> Unit {
    /**
     * WARNING:
     * For this to work, it requires that the Display is within the widthDp and heightDp dimensions
     * The size is configured automatically via Robolectric qualifiers
     */
    val modifier = when {
      widthDp > 0 && heightDp > 0 -> Modifier.size(widthDp.dp, heightDp.dp)
      widthDp > 0 -> Modifier.width(widthDp.dp)
      heightDp > 0 -> Modifier.height(heightDp.dp)
      else -> Modifier
    }
    return {
      Box(modifier = modifier) {
        content()
      }
    }
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.background(
  showBackground: Boolean,
  backgroundColor: Long = 0L
): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeBackgroundOption(showBackground, backgroundColor))
}

@ExperimentalRoborazziApi
data class RoborazziComposeBackgroundOption(
  private val showBackground: Boolean,
  private val backgroundColor: Long
) : RoborazziComposeActivityScenarioOption {
  override fun configureWithActivityScenario(scenario: ActivityScenario<out Activity>) {
    when (showBackground) {
      false -> {
        scenario.onActivity { activity ->
          activity.window.decorView.setBackgroundColor(Color.TRANSPARENT)
        }
      }

      true -> {
        val color = when (backgroundColor != 0L) {
          true -> backgroundColor.toInt()
          false -> Color.WHITE
        }
        scenario.onActivity { activity ->
          activity.window.decorView.setBackgroundColor(color)
        }
      }
    }
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.uiMode(uiMode: Int): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeUiModeOption(uiMode))
}

@ExperimentalRoborazziApi
data class RoborazziComposeUiModeOption(private val uiMode: Int) :
  RoborazziComposeSetupOption {
  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    val nightMode =
      when (uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) {
        true -> "night"
        false -> "notnight"
      }
    configBuilder.addRobolectricQualifier(nightMode)
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.locale(locale: String): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeLocaleOption(locale))
}

@ExperimentalRoborazziApi
data class RoborazziComposeLocaleOption(private val locale: String) :
  RoborazziComposeSetupOption {
  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    val localeWithFallback = locale.ifBlank { "en" }
    configBuilder.addRobolectricQualifier(localeWithFallback)
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.fontScale(fontScale: Float): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeFontScaleOption(fontScale))
}

@ExperimentalRoborazziApi
data class RoborazziComposeFontScaleOption(private val fontScale: Float) :
  RoborazziComposeSetupOption {
  init {
    require(fontScale > 0) { "fontScale must be greater than 0" }
  }

  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    setFontScale(fontScale)
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.inspectionMode(
  inspectionMode: Boolean
): RoborazziComposeOptions.Builder =
  addOption(RoborazziComposeInspectionModeOption(inspectionMode))


@ExperimentalRoborazziApi
data class RoborazziComposeInspectionModeOption(private val inspectionMode: Boolean) :
  RoborazziComposeComposableOption {
  override fun configureWithComposable(
    content: @Composable () -> Unit
  ): @Composable () -> Unit = {
    CompositionLocalProvider(LocalInspectionMode provides inspectionMode) {
      content()
    }
  }
}

/**
 * Caution: This does not work when using this with [RoborazziComposeOptions.Builder.composeTestRule].
 * Because Activity Scenario is created by the ComposeTestRule and
 * we cannot change the theme after the activity scenario is created.
 */
@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.activityTheme(themeResId: Int): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeActivityThemeOption(themeResId))
}

@ExperimentalRoborazziApi
data class RoborazziComposeActivityThemeOption(private val themeResId: Int) :
  RoborazziComposeActivityScenarioCreatorOption {
  override fun createScenario(chain: () -> ActivityScenario<out ComponentActivity>): ActivityScenario<out ComponentActivity> {
    return createActivityScenario(themeResId)
  }
}

/**
 * Applies dynamic Material You system colors (`android.R.color.system_*`) for the given
 * `androidx.compose.ui.tooling.preview.Wallpapers` constant.
 *
 * Requires `@Config(shadows = [RoborazziShadowDynamicColorResources::class, RoborazziShadowDynamicColorResources.Theme::class])`
 * on the Robolectric test class (include `Theme` if your code resolves dynamic colors via
 * `Resources.Theme.resolveAttribute`, such as `MaterialColors.harmonizeWithPrimary`).
 * Generated Compose preview tests register both shadows automatically.
 */
@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.wallpaper(wallpaper: Int): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeWallpaperOption(wallpaper))
}

@ExperimentalRoborazziApi
class RoborazziComposeWallpaperOption(private val wallpaper: Int) :
  RoborazziComposeSetupOption,
  RoborazziComposeCaptureOption {
  init {
    require(wallpaper in VALID_WALLPAPERS) {
      "Unsupported wallpaper value: $wallpaper. Expected one of Wallpapers.NONE (-1), " +
        "RED_DOMINATED_EXAMPLE (0), GREEN_DOMINATED_EXAMPLE (1), " +
        "BLUE_DOMINATED_EXAMPLE (2), or YELLOW_DOMINATED_EXAMPLE (3)."
    }
  }

  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    DynamicColorRegistry.setSeedColor(seedColorForWallpaper(wallpaper))
  }

  override fun beforeCapture() = Unit

  override fun afterCapture() {
    DynamicColorRegistry.reset()
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is RoborazziComposeWallpaperOption) return false
    return wallpaper == other.wallpaper
  }

  override fun hashCode(): Int = wallpaper.hashCode()

  override fun toString(): String = "RoborazziComposeWallpaperOption(wallpaper=$wallpaper)"
}

@InternalRoborazziApi
fun resetRoborazziDynamicColors() {
  DynamicColorRegistry.reset()
}

// Matches androidx.compose.ui.tooling.preview.Wallpapers constants without requiring ui-tooling-preview.
private const val WALLPAPER_NONE = -1
private const val WALLPAPER_RED_DOMINATED_EXAMPLE = 0
private const val WALLPAPER_GREEN_DOMINATED_EXAMPLE = 1
private const val WALLPAPER_BLUE_DOMINATED_EXAMPLE = 2
private const val WALLPAPER_YELLOW_DOMINATED_EXAMPLE = 3

private val VALID_WALLPAPERS = setOf(
  WALLPAPER_NONE,
  WALLPAPER_RED_DOMINATED_EXAMPLE,
  WALLPAPER_GREEN_DOMINATED_EXAMPLE,
  WALLPAPER_BLUE_DOMINATED_EXAMPLE,
  WALLPAPER_YELLOW_DOMINATED_EXAMPLE,
)

// Seed colors matching Android Studio / Layoutlib's built-in example wallpapers rather than pure
// Color.RED/GREEN/BLUE/YELLOW, which produce slightly different hues than the dominant colors
// Layoutlib extracts from its example wallpaper bitmaps. SchemeTonalSpot derives all palettes from
// the seed's HCT hue, so using these seeds yields parity with Android Studio / AGY Compose Preview.
private const val WALLPAPER_SEED_RED = 0xFF8B4E3C.toInt()
private const val WALLPAPER_SEED_GREEN = 0xFF4D6633.toInt()
private const val WALLPAPER_SEED_BLUE = 0xFF445F89.toInt()
private const val WALLPAPER_SEED_YELLOW = 0xFF66601F.toInt()

private fun seedColorForWallpaper(wallpaper: Int): Int? = when (wallpaper) {
  WALLPAPER_RED_DOMINATED_EXAMPLE -> WALLPAPER_SEED_RED
  WALLPAPER_GREEN_DOMINATED_EXAMPLE -> WALLPAPER_SEED_GREEN
  WALLPAPER_BLUE_DOMINATED_EXAMPLE -> WALLPAPER_SEED_BLUE
  WALLPAPER_YELLOW_DOMINATED_EXAMPLE -> WALLPAPER_SEED_YELLOW
  else -> null
}

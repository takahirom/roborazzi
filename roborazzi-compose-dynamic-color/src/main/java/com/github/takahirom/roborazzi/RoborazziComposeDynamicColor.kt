package com.github.takahirom.roborazzi

import android.os.Build
import com.github.takahirom.roborazzi.dynamiccolor.DynamicColorRegistry
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowResources

/**
 * Applies dynamic Material You system colors (`android.R.color.system_*`) for the given
 * `androidx.compose.ui.tooling.preview.Wallpapers` constant.
 *
 * Requires `@Config(shadows = [RoborazziShadowDynamicColorResources::class, RoborazziShadowDynamicColorResources.Theme::class])`
 * on the Robolectric test class (include `Theme` if your code resolves dynamic colors via
 * `Resources.Theme.resolveAttribute`, such as `MaterialColors.harmonizeWithPrimary`).
 * Generated Compose preview tests register both shadows automatically when
 * `roborazzi-compose-dynamic-color` is on the test classpath.
 */
@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.wallpaper(wallpaper: Int): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeWallpaperOption(wallpaper))
}

@ExperimentalRoborazziApi
class RoborazziComposeWallpaperOption(private val wallpaper: Int) :
  RoborazziComposeSetupOption {
  init {
    require(wallpaper == WALLPAPER_NONE || wallpaper in WALLPAPER_SEEDS) {
      "Unsupported wallpaper value: $wallpaper. Expected one of Wallpapers.NONE (-1), " +
        "RED_DOMINATED_EXAMPLE (0), GREEN_DOMINATED_EXAMPLE (1), " +
        "BLUE_DOMINATED_EXAMPLE (2), or YELLOW_DOMINATED_EXAMPLE (3)."
    }
  }

  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val seedColor = WALLPAPER_SEEDS[wallpaper]
    // Restore instead of reset: setup can be nested (the preview rule and captureRoboImage()),
    // and the inner cleanup must keep the outer colors.
    val previous = DynamicColorRegistry.snapshot()
    configBuilder.addCleanup { DynamicColorRegistry.restore(previous) }
    DynamicColorRegistry.setSeedColor(seedColor)
    if (seedColor != null) {
      ensureDynamicColorShadowActive(wallpaper)
    }
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is RoborazziComposeWallpaperOption) return false
    return wallpaper == other.wallpaper
  }

  override fun hashCode(): Int = wallpaper.hashCode()

  override fun toString(): String = "RoborazziComposeWallpaperOption(wallpaper=$wallpaper)"
}

private fun ensureDynamicColorShadowActive(wallpaper: Int) {
  val resources = RuntimeEnvironment.getApplication().resources
  val shadow = Shadow.extract<Any>(resources)
  if (shadow is RoborazziShadowDynamicColorResources) return

  val isStockShadow = shadow.javaClass == ShadowResources::class.java
  if (!isStockShadow) {
    val expected = DynamicColorRegistry.getColor(android.R.color.system_accent1_500)
    if (expected == null || resources.getColor(android.R.color.system_accent1_500, null) == expected) {
      return
    }
  }

  val message = if (isStockShadow) {
    "wallpaper($wallpaper) requires @Config(shadows = [RoborazziShadowDynamicColorResources::class, " +
      "RoborazziShadowDynamicColorResources.Theme::class]) on your Robolectric test class " +
      "(or a custom @Implements(Resources::class) shadow delegating to " +
      "RoborazziShadowDynamicColorResources.resolveDynamicColor)."
  } else {
    "wallpaper($wallpaper) is active, but custom Resources shadow '${shadow.javaClass.name}' " +
      "overrides RoborazziShadowDynamicColorResources and does not resolve dynamic colors. " +
      "To support both, either subclass RoborazziShadowDynamicColorResources (delegating to super) " +
      "or call RoborazziShadowDynamicColorResources.resolveDynamicColor(resId) from your custom shadow."
  }
  throw IllegalStateException(message)
}

// Matches androidx.compose.ui.tooling.preview.Wallpapers constants without requiring ui-tooling-preview.
private const val WALLPAPER_NONE = -1
private const val WALLPAPER_RED_DOMINATED_EXAMPLE = 0
private const val WALLPAPER_GREEN_DOMINATED_EXAMPLE = 1
private const val WALLPAPER_BLUE_DOMINATED_EXAMPLE = 2
private const val WALLPAPER_YELLOW_DOMINATED_EXAMPLE = 3

// Seed colors matching Android Studio / Layoutlib's built-in example wallpapers rather than pure
// Color.RED/GREEN/BLUE/YELLOW, which produce slightly different hues than the dominant colors
// Layoutlib extracts from its example wallpaper bitmaps. SchemeTonalSpot derives all palettes from
// the seed's HCT hue, so using these seeds yields parity with Android Studio / AGY Compose Preview.
private val WALLPAPER_SEEDS = mapOf(
  WALLPAPER_RED_DOMINATED_EXAMPLE to 0xFF8B4E3C.toInt(),
  WALLPAPER_GREEN_DOMINATED_EXAMPLE to 0xFF4D6633.toInt(),
  WALLPAPER_BLUE_DOMINATED_EXAMPLE to 0xFF445F89.toInt(),
  WALLPAPER_YELLOW_DOMINATED_EXAMPLE to 0xFF66601F.toInt(),
)

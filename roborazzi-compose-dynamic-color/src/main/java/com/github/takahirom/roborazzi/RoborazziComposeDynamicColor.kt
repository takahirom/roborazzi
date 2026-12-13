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
    val seedColor = seedColorForWallpaper(wallpaper)
    if (seedColor != null) {
      val resourcesShadow = Shadow.extract<Any>(RuntimeEnvironment.getApplication().resources)
      check(resourcesShadow.javaClass != ShadowResources::class.java) {
        "wallpaper($wallpaper) requires @Config(shadows = [RoborazziShadowDynamicColorResources::class, " +
          "RoborazziShadowDynamicColorResources.Theme::class]) on your Robolectric test class " +
          "(or a custom @Implements(Resources::class) shadow delegating to " +
          "RoborazziShadowDynamicColorResources.resolveDynamicColor)."
      }
    }
    DynamicColorRegistry.setSeedColor(seedColor)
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

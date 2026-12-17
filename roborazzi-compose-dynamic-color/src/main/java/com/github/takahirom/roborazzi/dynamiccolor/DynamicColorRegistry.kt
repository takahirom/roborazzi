package com.github.takahirom.roborazzi.dynamiccolor

/**
 * Holds the active dynamic color overrides for [com.github.takahirom.roborazzi.RoborazziShadowDynamicColorResources].
 *
 * Robolectric shadows are instantiated per [android.content.res.Resources] instance by the sandbox
 * and cannot receive per-capture parameters via constructor injection, so the active color map is
 * kept here. The wallpaper option saves the previous map and restores it in a setup cleanup, so
 * nested setups keep the outer colors. [DynamicColorShadowProvider] clears it after each test for
 * callers that apply the setup without running cleanups.
 */
internal object DynamicColorRegistry {
  @Volatile
  private var colorMap: Map<Int, Int> = emptyMap()

  fun setSeedColor(seedColorArgb: Int?) {
    colorMap = if (seedColorArgb == null) {
      emptyMap()
    } else {
      DynamicColorMapBuilder.build(seedColorArgb = seedColorArgb)
    }
  }

  fun snapshot(): Map<Int, Int> = colorMap

  fun restore(previous: Map<Int, Int>) {
    colorMap = previous
  }

  fun reset() {
    colorMap = emptyMap()
  }

  fun isActive(): Boolean = colorMap.isNotEmpty()

  fun getColor(id: Int): Int? = colorMap[id]
}

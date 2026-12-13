package com.github.takahirom.roborazzi.dynamiccolor

/**
 * Holds the active dynamic color overrides for [com.github.takahirom.roborazzi.RoborazziShadowDynamicColorResources].
 *
 * Robolectric shadows are instantiated per [android.content.res.Resources] instance by the sandbox
 * and cannot receive per-capture parameters via constructor injection, so the active color map is
 * scoped here for the duration of a capture and always restored/cleared in `finally`.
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

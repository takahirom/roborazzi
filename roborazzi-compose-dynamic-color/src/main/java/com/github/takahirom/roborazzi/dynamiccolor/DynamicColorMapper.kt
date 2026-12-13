package com.github.takahirom.roborazzi.dynamiccolor

import android.os.Build
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.scheme.SchemeTonalSpot

internal interface DynamicColorMapper {
  val minSdk: Int
  fun mapColors(lightScheme: DynamicScheme, darkScheme: DynamicScheme): Map<Int, Int>
}

private val MATERIAL_TONES = intArrayOf(100, 99, 95, 90, 80, 70, 60, 50, 40, 30, 20, 10, 0)

internal fun MutableMap<Int, Int>.putTonalPalette(
  palette: TonalPalette,
  resIds: IntArray,
) {
  for (i in MATERIAL_TONES.indices) {
    put(resIds[i], palette.tone(MATERIAL_TONES[i]))
  }
}

internal object DynamicColorMapBuilder {
  private val mappers: List<DynamicColorMapper> = listOf(
    Api31DynamicColorMapper,
    Api34DynamicColorMapper,
    Api35DynamicColorMapper,
  )

  fun build(
    seedColorArgb: Int,
    sdkInt: Int = Build.VERSION.SDK_INT,
  ): Map<Int, Int> {
    val activeMappers = mappers.filter { sdkInt >= it.minSdk }
    if (activeMappers.isEmpty()) return emptyMap()

    val sourceColorHct = Hct.fromInt(seedColorArgb)
    val lightScheme = SchemeTonalSpot(sourceColorHct, isDark = false, contrastLevel = 0.0)
    val darkScheme = SchemeTonalSpot(sourceColorHct, isDark = true, contrastLevel = 0.0)
    return buildMap {
      activeMappers.forEach { putAll(it.mapColors(lightScheme, darkScheme)) }
    }
  }
}

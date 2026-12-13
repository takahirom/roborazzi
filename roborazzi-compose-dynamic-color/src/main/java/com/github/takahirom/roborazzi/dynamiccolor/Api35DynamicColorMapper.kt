package com.github.takahirom.roborazzi.dynamiccolor

import android.annotation.SuppressLint
import android.os.Build
import com.materialkolor.dynamiccolor.DynamicScheme

/**
 * Maps Android 15 (API 35+) error tonal palette system color resources (`system_error_*`).
 */
internal object Api35DynamicColorMapper : DynamicColorMapper {
  override val minSdk: Int = Build.VERSION_CODES.VANILLA_ICE_CREAM

  @SuppressLint("InlinedApi")
  override fun mapColors(
    lightScheme: DynamicScheme,
    darkScheme: DynamicScheme,
  ): Map<Int, Int> = buildMap {
    putTonalPalette(
      palette = lightScheme.errorPalette,
      resIds = intArrayOf(
        android.R.color.system_error_0,
        android.R.color.system_error_10,
        android.R.color.system_error_50,
        android.R.color.system_error_100,
        android.R.color.system_error_200,
        android.R.color.system_error_300,
        android.R.color.system_error_400,
        android.R.color.system_error_500,
        android.R.color.system_error_600,
        android.R.color.system_error_700,
        android.R.color.system_error_800,
        android.R.color.system_error_900,
        android.R.color.system_error_1000,
      ),
    )
  }
}

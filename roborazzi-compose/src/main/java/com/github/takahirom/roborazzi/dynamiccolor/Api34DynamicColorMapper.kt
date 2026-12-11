package com.github.takahirom.roborazzi.dynamiccolor

import android.annotation.SuppressLint
import android.os.Build
import com.materialkolor.dynamiccolor.MaterialDynamicColors
import com.materialkolor.scheme.DynamicScheme

/**
 * Maps Android 14 (API 34+) semantic light, dark, and fixed system color resources.
 */
internal object Api34DynamicColorMapper : DynamicColorMapper {
  override val minSdk: Int = Build.VERSION_CODES.UPSIDE_DOWN_CAKE

  @SuppressLint("InlinedApi")
  override fun mapColors(
    lightScheme: DynamicScheme,
    darkScheme: DynamicScheme,
  ): Map<Int, Int> {
    val dynamicColors = MaterialDynamicColors()
    return buildMap {
      putLightTokens(dynamicColors, lightScheme)
      putDarkTokens(dynamicColors, darkScheme)
      putFixedTokens(dynamicColors, lightScheme)
    }
  }

  @SuppressLint("InlinedApi")
  private fun MutableMap<Int, Int>.putLightTokens(
    dynamicColors: MaterialDynamicColors,
    lightScheme: DynamicScheme,
  ) {
    put(android.R.color.system_primary_light, dynamicColors.primary().getArgb(lightScheme))
    put(android.R.color.system_on_primary_light, dynamicColors.onPrimary().getArgb(lightScheme))
    put(android.R.color.system_primary_container_light, dynamicColors.primaryContainer().getArgb(lightScheme))
    put(android.R.color.system_on_primary_container_light, dynamicColors.onPrimaryContainer().getArgb(lightScheme))
    put(android.R.color.system_secondary_light, dynamicColors.secondary().getArgb(lightScheme))
    put(android.R.color.system_on_secondary_light, dynamicColors.onSecondary().getArgb(lightScheme))
    put(android.R.color.system_secondary_container_light, dynamicColors.secondaryContainer().getArgb(lightScheme))
    put(android.R.color.system_on_secondary_container_light, dynamicColors.onSecondaryContainer().getArgb(lightScheme))
    put(android.R.color.system_tertiary_light, dynamicColors.tertiary().getArgb(lightScheme))
    put(android.R.color.system_on_tertiary_light, dynamicColors.onTertiary().getArgb(lightScheme))
    put(android.R.color.system_tertiary_container_light, dynamicColors.tertiaryContainer().getArgb(lightScheme))
    put(android.R.color.system_on_tertiary_container_light, dynamicColors.onTertiaryContainer().getArgb(lightScheme))
    put(android.R.color.system_background_light, dynamicColors.background().getArgb(lightScheme))
    put(android.R.color.system_on_background_light, dynamicColors.onBackground().getArgb(lightScheme))
    put(android.R.color.system_surface_light, dynamicColors.surface().getArgb(lightScheme))
    put(android.R.color.system_on_surface_light, dynamicColors.onSurface().getArgb(lightScheme))
    put(android.R.color.system_surface_variant_light, dynamicColors.surfaceVariant().getArgb(lightScheme))
    put(android.R.color.system_on_surface_variant_light, dynamicColors.onSurfaceVariant().getArgb(lightScheme))
    put(android.R.color.system_surface_bright_light, dynamicColors.surfaceBright().getArgb(lightScheme))
    put(android.R.color.system_surface_dim_light, dynamicColors.surfaceDim().getArgb(lightScheme))
    put(android.R.color.system_surface_container_lowest_light, dynamicColors.surfaceContainerLowest().getArgb(lightScheme))
    put(android.R.color.system_surface_container_low_light, dynamicColors.surfaceContainerLow().getArgb(lightScheme))
    put(android.R.color.system_surface_container_light, dynamicColors.surfaceContainer().getArgb(lightScheme))
    put(android.R.color.system_surface_container_high_light, dynamicColors.surfaceContainerHigh().getArgb(lightScheme))
    put(android.R.color.system_surface_container_highest_light, dynamicColors.surfaceContainerHighest().getArgb(lightScheme))
    put(android.R.color.system_outline_light, dynamicColors.outline().getArgb(lightScheme))
    put(android.R.color.system_outline_variant_light, dynamicColors.outlineVariant().getArgb(lightScheme))
    put(android.R.color.system_error_light, dynamicColors.error().getArgb(lightScheme))
    put(android.R.color.system_on_error_light, dynamicColors.onError().getArgb(lightScheme))
    put(android.R.color.system_error_container_light, dynamicColors.errorContainer().getArgb(lightScheme))
    put(android.R.color.system_on_error_container_light, dynamicColors.onErrorContainer().getArgb(lightScheme))
  }

  @SuppressLint("InlinedApi")
  private fun MutableMap<Int, Int>.putDarkTokens(
    dynamicColors: MaterialDynamicColors,
    darkScheme: DynamicScheme,
  ) {
    put(android.R.color.system_primary_dark, dynamicColors.primary().getArgb(darkScheme))
    put(android.R.color.system_on_primary_dark, dynamicColors.onPrimary().getArgb(darkScheme))
    put(android.R.color.system_primary_container_dark, dynamicColors.primaryContainer().getArgb(darkScheme))
    put(android.R.color.system_on_primary_container_dark, dynamicColors.onPrimaryContainer().getArgb(darkScheme))
    put(android.R.color.system_secondary_dark, dynamicColors.secondary().getArgb(darkScheme))
    put(android.R.color.system_on_secondary_dark, dynamicColors.onSecondary().getArgb(darkScheme))
    put(android.R.color.system_secondary_container_dark, dynamicColors.secondaryContainer().getArgb(darkScheme))
    put(android.R.color.system_on_secondary_container_dark, dynamicColors.onSecondaryContainer().getArgb(darkScheme))
    put(android.R.color.system_tertiary_dark, dynamicColors.tertiary().getArgb(darkScheme))
    put(android.R.color.system_on_tertiary_dark, dynamicColors.onTertiary().getArgb(darkScheme))
    put(android.R.color.system_tertiary_container_dark, dynamicColors.tertiaryContainer().getArgb(darkScheme))
    put(android.R.color.system_on_tertiary_container_dark, dynamicColors.onTertiaryContainer().getArgb(darkScheme))
    put(android.R.color.system_background_dark, dynamicColors.background().getArgb(darkScheme))
    put(android.R.color.system_on_background_dark, dynamicColors.onBackground().getArgb(darkScheme))
    put(android.R.color.system_surface_dark, dynamicColors.surface().getArgb(darkScheme))
    put(android.R.color.system_on_surface_dark, dynamicColors.onSurface().getArgb(darkScheme))
    put(android.R.color.system_surface_variant_dark, dynamicColors.surfaceVariant().getArgb(darkScheme))
    put(android.R.color.system_on_surface_variant_dark, dynamicColors.onSurfaceVariant().getArgb(darkScheme))
    put(android.R.color.system_surface_bright_dark, dynamicColors.surfaceBright().getArgb(darkScheme))
    put(android.R.color.system_surface_dim_dark, dynamicColors.surfaceDim().getArgb(darkScheme))
    put(android.R.color.system_surface_container_lowest_dark, dynamicColors.surfaceContainerLowest().getArgb(darkScheme))
    put(android.R.color.system_surface_container_low_dark, dynamicColors.surfaceContainerLow().getArgb(darkScheme))
    put(android.R.color.system_surface_container_dark, dynamicColors.surfaceContainer().getArgb(darkScheme))
    put(android.R.color.system_surface_container_high_dark, dynamicColors.surfaceContainerHigh().getArgb(darkScheme))
    put(android.R.color.system_surface_container_highest_dark, dynamicColors.surfaceContainerHighest().getArgb(darkScheme))
    put(android.R.color.system_outline_dark, dynamicColors.outline().getArgb(darkScheme))
    put(android.R.color.system_outline_variant_dark, dynamicColors.outlineVariant().getArgb(darkScheme))
    put(android.R.color.system_error_dark, dynamicColors.error().getArgb(darkScheme))
    put(android.R.color.system_on_error_dark, dynamicColors.onError().getArgb(darkScheme))
    put(android.R.color.system_error_container_dark, dynamicColors.errorContainer().getArgb(darkScheme))
    put(android.R.color.system_on_error_container_dark, dynamicColors.onErrorContainer().getArgb(darkScheme))
  }

  @SuppressLint("InlinedApi")
  private fun MutableMap<Int, Int>.putFixedTokens(
    dynamicColors: MaterialDynamicColors,
    lightScheme: DynamicScheme,
  ) {
    put(android.R.color.system_primary_fixed, dynamicColors.primaryFixed().getArgb(lightScheme))
    put(android.R.color.system_primary_fixed_dim, dynamicColors.primaryFixedDim().getArgb(lightScheme))
    put(android.R.color.system_on_primary_fixed, dynamicColors.onPrimaryFixed().getArgb(lightScheme))
    put(android.R.color.system_on_primary_fixed_variant, dynamicColors.onPrimaryFixedVariant().getArgb(lightScheme))
    put(android.R.color.system_secondary_fixed, dynamicColors.secondaryFixed().getArgb(lightScheme))
    put(android.R.color.system_secondary_fixed_dim, dynamicColors.secondaryFixedDim().getArgb(lightScheme))
    put(android.R.color.system_on_secondary_fixed, dynamicColors.onSecondaryFixed().getArgb(lightScheme))
    put(android.R.color.system_on_secondary_fixed_variant, dynamicColors.onSecondaryFixedVariant().getArgb(lightScheme))
    put(android.R.color.system_tertiary_fixed, dynamicColors.tertiaryFixed().getArgb(lightScheme))
    put(android.R.color.system_tertiary_fixed_dim, dynamicColors.tertiaryFixedDim().getArgb(lightScheme))
    put(android.R.color.system_on_tertiary_fixed, dynamicColors.onTertiaryFixed().getArgb(lightScheme))
    put(android.R.color.system_on_tertiary_fixed_variant, dynamicColors.onTertiaryFixedVariant().getArgb(lightScheme))
  }
}

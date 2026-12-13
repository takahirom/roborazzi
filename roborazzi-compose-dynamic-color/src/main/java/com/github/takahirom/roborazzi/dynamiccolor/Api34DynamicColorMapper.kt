package com.github.takahirom.roborazzi.dynamiccolor

import android.annotation.SuppressLint
import android.os.Build
import com.materialkolor.dynamiccolor.DynamicScheme

/**
 * Maps Android 14 (API 34+) semantic light, dark, and fixed system color resources.
 */
internal object Api34DynamicColorMapper : DynamicColorMapper {
  override val minSdk: Int = Build.VERSION_CODES.UPSIDE_DOWN_CAKE

  @SuppressLint("InlinedApi")
  override fun mapColors(
    lightScheme: DynamicScheme,
    darkScheme: DynamicScheme,
  ): Map<Int, Int> = buildMap {
    putLightTokens(lightScheme)
    putDarkTokens(darkScheme)
    putFixedTokens(lightScheme)
  }

  @SuppressLint("InlinedApi")
  private fun MutableMap<Int, Int>.putLightTokens(lightScheme: DynamicScheme) {
    put(android.R.color.system_primary_light, lightScheme.primary)
    put(android.R.color.system_on_primary_light, lightScheme.onPrimary)
    put(android.R.color.system_primary_container_light, lightScheme.primaryContainer)
    put(android.R.color.system_on_primary_container_light, lightScheme.onPrimaryContainer)
    put(android.R.color.system_secondary_light, lightScheme.secondary)
    put(android.R.color.system_on_secondary_light, lightScheme.onSecondary)
    put(android.R.color.system_secondary_container_light, lightScheme.secondaryContainer)
    put(android.R.color.system_on_secondary_container_light, lightScheme.onSecondaryContainer)
    put(android.R.color.system_tertiary_light, lightScheme.tertiary)
    put(android.R.color.system_on_tertiary_light, lightScheme.onTertiary)
    put(android.R.color.system_tertiary_container_light, lightScheme.tertiaryContainer)
    put(android.R.color.system_on_tertiary_container_light, lightScheme.onTertiaryContainer)
    put(android.R.color.system_background_light, lightScheme.background)
    put(android.R.color.system_on_background_light, lightScheme.onBackground)
    put(android.R.color.system_surface_light, lightScheme.surface)
    put(android.R.color.system_on_surface_light, lightScheme.onSurface)
    put(android.R.color.system_surface_variant_light, lightScheme.surfaceVariant)
    put(android.R.color.system_on_surface_variant_light, lightScheme.onSurfaceVariant)
    put(android.R.color.system_surface_bright_light, lightScheme.surfaceBright)
    put(android.R.color.system_surface_dim_light, lightScheme.surfaceDim)
    put(android.R.color.system_surface_container_lowest_light, lightScheme.surfaceContainerLowest)
    put(android.R.color.system_surface_container_low_light, lightScheme.surfaceContainerLow)
    put(android.R.color.system_surface_container_light, lightScheme.surfaceContainer)
    put(android.R.color.system_surface_container_high_light, lightScheme.surfaceContainerHigh)
    put(android.R.color.system_surface_container_highest_light, lightScheme.surfaceContainerHighest)
    put(android.R.color.system_outline_light, lightScheme.outline)
    put(android.R.color.system_outline_variant_light, lightScheme.outlineVariant)
    put(android.R.color.system_error_light, lightScheme.error)
    put(android.R.color.system_on_error_light, lightScheme.onError)
    put(android.R.color.system_error_container_light, lightScheme.errorContainer)
    put(android.R.color.system_on_error_container_light, lightScheme.onErrorContainer)
  }

  @SuppressLint("InlinedApi")
  private fun MutableMap<Int, Int>.putDarkTokens(darkScheme: DynamicScheme) {
    put(android.R.color.system_primary_dark, darkScheme.primary)
    put(android.R.color.system_on_primary_dark, darkScheme.onPrimary)
    put(android.R.color.system_primary_container_dark, darkScheme.primaryContainer)
    put(android.R.color.system_on_primary_container_dark, darkScheme.onPrimaryContainer)
    put(android.R.color.system_secondary_dark, darkScheme.secondary)
    put(android.R.color.system_on_secondary_dark, darkScheme.onSecondary)
    put(android.R.color.system_secondary_container_dark, darkScheme.secondaryContainer)
    put(android.R.color.system_on_secondary_container_dark, darkScheme.onSecondaryContainer)
    put(android.R.color.system_tertiary_dark, darkScheme.tertiary)
    put(android.R.color.system_on_tertiary_dark, darkScheme.onTertiary)
    put(android.R.color.system_tertiary_container_dark, darkScheme.tertiaryContainer)
    put(android.R.color.system_on_tertiary_container_dark, darkScheme.onTertiaryContainer)
    put(android.R.color.system_background_dark, darkScheme.background)
    put(android.R.color.system_on_background_dark, darkScheme.onBackground)
    put(android.R.color.system_surface_dark, darkScheme.surface)
    put(android.R.color.system_on_surface_dark, darkScheme.onSurface)
    put(android.R.color.system_surface_variant_dark, darkScheme.surfaceVariant)
    put(android.R.color.system_on_surface_variant_dark, darkScheme.onSurfaceVariant)
    put(android.R.color.system_surface_bright_dark, darkScheme.surfaceBright)
    put(android.R.color.system_surface_dim_dark, darkScheme.surfaceDim)
    put(android.R.color.system_surface_container_lowest_dark, darkScheme.surfaceContainerLowest)
    put(android.R.color.system_surface_container_low_dark, darkScheme.surfaceContainerLow)
    put(android.R.color.system_surface_container_dark, darkScheme.surfaceContainer)
    put(android.R.color.system_surface_container_high_dark, darkScheme.surfaceContainerHigh)
    put(android.R.color.system_surface_container_highest_dark, darkScheme.surfaceContainerHighest)
    put(android.R.color.system_outline_dark, darkScheme.outline)
    put(android.R.color.system_outline_variant_dark, darkScheme.outlineVariant)
    put(android.R.color.system_error_dark, darkScheme.error)
    put(android.R.color.system_on_error_dark, darkScheme.onError)
    put(android.R.color.system_error_container_dark, darkScheme.errorContainer)
    put(android.R.color.system_on_error_container_dark, darkScheme.onErrorContainer)
  }

  @SuppressLint("InlinedApi")
  private fun MutableMap<Int, Int>.putFixedTokens(lightScheme: DynamicScheme) {
    put(android.R.color.system_primary_fixed, lightScheme.primaryFixed)
    put(android.R.color.system_primary_fixed_dim, lightScheme.primaryFixedDim)
    put(android.R.color.system_on_primary_fixed, lightScheme.onPrimaryFixed)
    put(android.R.color.system_on_primary_fixed_variant, lightScheme.onPrimaryFixedVariant)
    put(android.R.color.system_secondary_fixed, lightScheme.secondaryFixed)
    put(android.R.color.system_secondary_fixed_dim, lightScheme.secondaryFixedDim)
    put(android.R.color.system_on_secondary_fixed, lightScheme.onSecondaryFixed)
    put(android.R.color.system_on_secondary_fixed_variant, lightScheme.onSecondaryFixedVariant)
    put(android.R.color.system_tertiary_fixed, lightScheme.tertiaryFixed)
    put(android.R.color.system_tertiary_fixed_dim, lightScheme.tertiaryFixedDim)
    put(android.R.color.system_on_tertiary_fixed, lightScheme.onTertiaryFixed)
    put(android.R.color.system_on_tertiary_fixed_variant, lightScheme.onTertiaryFixedVariant)
  }
}

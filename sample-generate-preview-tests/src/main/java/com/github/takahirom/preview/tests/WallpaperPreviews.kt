package com.github.takahirom.preview.tests

import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.Wallpapers
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.material.color.MaterialColors

@Composable
fun DynamicColorTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = true,
  content: @Composable () -> Unit,
) {
  val colorScheme = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      val context = LocalContext.current
      if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    darkTheme -> darkColorScheme()
    else -> lightColorScheme()
  }
  MaterialTheme(
    colorScheme = colorScheme,
    content = content,
  )
}

private fun Int.toHexLabel(): String = String.format("#%06X", this and 0xFFFFFF)

private fun Color.toHexLabel(): String = toArgb().toHexLabel()

@Composable
private fun RowScope.ColorSwatch(
  label: String,
  backgroundColor: Color,
  contentColor: Color,
) {
  Box(
    modifier = Modifier
      .weight(1f)
      .height(42.dp)
      .clip(RoundedCornerShape(4.dp))
      .background(backgroundColor)
      .padding(horizontal = 4.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = "$label\n${backgroundColor.toHexLabel()}",
      color = contentColor,
      fontSize = 8.sp,
      lineHeight = 9.sp,
      textAlign = TextAlign.Center,
      maxLines = 3,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun DynamicColorsPaletteContent() {
  val colors = MaterialTheme.colorScheme
  Column(
    modifier = Modifier
      .width(340.dp)
      .background(colors.background)
      .padding(8.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      ColorSwatch("primary", colors.primary, colors.onPrimary)
      ColorSwatch("onPrimary", colors.onPrimary, colors.primary)
      ColorSwatch("primaryContainer", colors.primaryContainer, colors.onPrimaryContainer)
      ColorSwatch("onPrimaryContainer", colors.onPrimaryContainer, colors.primaryContainer)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      ColorSwatch("secondary", colors.secondary, colors.onSecondary)
      ColorSwatch("onSecondary", colors.onSecondary, colors.secondary)
      ColorSwatch("secondaryContainer", colors.secondaryContainer, colors.onSecondaryContainer)
      ColorSwatch("onSecondaryContainer", colors.onSecondaryContainer, colors.secondaryContainer)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      ColorSwatch("tertiary", colors.tertiary, colors.onTertiary)
      ColorSwatch("onTertiary", colors.onTertiary, colors.tertiary)
      ColorSwatch("tertiaryContainer", colors.tertiaryContainer, colors.onTertiaryContainer)
      ColorSwatch("onTertiaryContainer", colors.onTertiaryContainer, colors.tertiaryContainer)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      ColorSwatch("background", colors.background, colors.onBackground)
      ColorSwatch("onBackground", colors.onBackground, colors.background)
      ColorSwatch("surface", colors.surface, colors.onSurface)
      ColorSwatch("onSurface", colors.onSurface, colors.surface)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      ColorSwatch("surfaceVariant", colors.surfaceVariant, colors.onSurfaceVariant)
      ColorSwatch("onSurfaceVariant", colors.onSurfaceVariant, colors.surfaceVariant)
      ColorSwatch("surfaceTint", colors.surfaceTint, colors.onPrimary)
      ColorSwatch("inversePrimary", colors.inversePrimary, colors.primary)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      ColorSwatch("inverseSurface", colors.inverseSurface, colors.inverseOnSurface)
      ColorSwatch("inverseOnSurface", colors.inverseOnSurface, colors.inverseSurface)
      ColorSwatch("outline", colors.outline, colors.surface)
      ColorSwatch("outlineVariant", colors.outlineVariant, colors.onSurface)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      ColorSwatch("surfaceDim", colors.surfaceDim, colors.onSurface)
      ColorSwatch("surfaceBright", colors.surfaceBright, colors.onSurface)
      ColorSwatch("surfaceContainerLowest", colors.surfaceContainerLowest, colors.onSurface)
      ColorSwatch("surfaceContainerLow", colors.surfaceContainerLow, colors.onSurface)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      ColorSwatch("surfaceContainer", colors.surfaceContainer, colors.onSurface)
      ColorSwatch("surfaceContainerHigh", colors.surfaceContainerHigh, colors.onSurface)
      ColorSwatch("surfaceContainerHighest", colors.surfaceContainerHighest, colors.onSurface)
    }
  }
}

@Preview(
  name = "Wallpaper None - Light",
  uiMode = Configuration.UI_MODE_NIGHT_NO,
  wallpaper = Wallpapers.NONE,
)
@Preview(
  name = "Wallpaper Red - Light",
  uiMode = Configuration.UI_MODE_NIGHT_NO,
  wallpaper = Wallpapers.RED_DOMINATED_EXAMPLE,
)
@Preview(
  name = "Wallpaper Green - Light",
  uiMode = Configuration.UI_MODE_NIGHT_NO,
  wallpaper = Wallpapers.GREEN_DOMINATED_EXAMPLE,
)
@Preview(
  name = "Wallpaper Blue - Light",
  uiMode = Configuration.UI_MODE_NIGHT_NO,
  wallpaper = Wallpapers.BLUE_DOMINATED_EXAMPLE,
)
@Preview(
  name = "Wallpaper Yellow - Light",
  uiMode = Configuration.UI_MODE_NIGHT_NO,
  wallpaper = Wallpapers.YELLOW_DOMINATED_EXAMPLE,
)
@Composable
fun PreviewWallpapersLight() {
  DynamicColorTheme {
    DynamicColorsPaletteContent()
  }
}

@Preview(
  name = "Wallpaper None - Dark",
  uiMode = Configuration.UI_MODE_NIGHT_YES,
  wallpaper = Wallpapers.NONE,
)
@Preview(
  name = "Wallpaper Red - Dark",
  uiMode = Configuration.UI_MODE_NIGHT_YES,
  wallpaper = Wallpapers.RED_DOMINATED_EXAMPLE,
)
@Preview(
  name = "Wallpaper Green - Dark",
  uiMode = Configuration.UI_MODE_NIGHT_YES,
  wallpaper = Wallpapers.GREEN_DOMINATED_EXAMPLE,
)
@Preview(
  name = "Wallpaper Blue - Dark",
  uiMode = Configuration.UI_MODE_NIGHT_YES,
  wallpaper = Wallpapers.BLUE_DOMINATED_EXAMPLE,
)
@Preview(
  name = "Wallpaper Yellow - Dark",
  uiMode = Configuration.UI_MODE_NIGHT_YES,
  wallpaper = Wallpapers.YELLOW_DOMINATED_EXAMPLE,
)
@Composable
fun PreviewWallpapersDark() {
  DynamicColorTheme {
    DynamicColorsPaletteContent()
  }
}

@Preview(
  name = "Wallpaper Red - LocalContext override and AndroidView",
  uiMode = Configuration.UI_MODE_NIGHT_NO,
  wallpaper = Wallpapers.RED_DOMINATED_EXAMPLE,
)
@Preview(
  name = "Wallpaper Green - LocalContext override and AndroidView",
  uiMode = Configuration.UI_MODE_NIGHT_YES,
  wallpaper = Wallpapers.GREEN_DOMINATED_EXAMPLE,
)
@Composable
fun PreviewWallpaperNestedContextAndAndroidView() {
  DynamicColorTheme {
    val outerColors = MaterialTheme.colorScheme
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val nestedConfigContext = remember(baseContext, baseConfig) {
      baseContext.createConfigurationContext(Configuration(baseConfig))
    }

    Column(
      modifier = Modifier
        .width(340.dp)
        .background(outerColors.background)
        .padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ColorSwatch("outer primary", outerColors.primary, outerColors.onPrimary)
        ColorSwatch("outer container", outerColors.primaryContainer, outerColors.onPrimaryContainer)
        ColorSwatch("outer tertiary", outerColors.tertiary, outerColors.onTertiary)
      }

      // Case 1: Nested CompositionLocalProvider(LocalContext) using createConfigurationContext.
      // Does NOT work with a CompositionLocalProvider(LocalContext) wrapper approach because
      // createConfigurationContext() returns a fresh unwrapped ContextImpl; requires a Resources shadow.
      CompositionLocalProvider(LocalContext provides nestedConfigContext) {
        DynamicColorTheme {
          val nestedColors = MaterialTheme.colorScheme
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ColorSwatch("nestedCtx primary", nestedColors.primary, nestedColors.onPrimary)
            ColorSwatch("nestedCtx container", nestedColors.primaryContainer, nestedColors.onPrimaryContainer)
            ColorSwatch("nestedCtx tertiary", nestedColors.tertiary, nestedColors.onTertiary)
          }
        }
      }

      // Case 2: AndroidView reading android.R.color.system_* via applicationContext / Resources.getSystem().
      // Does NOT work with a CompositionLocalProvider(LocalContext) wrapper approach because
      // applicationContext and Resources.getSystem() bypass LocalContext; requires a Resources shadow.
      AndroidView(
        modifier = Modifier
          .fillMaxWidth()
          .height(42.dp),
        factory = { context ->
          LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            val appColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
              context.applicationContext.getColor(android.R.color.system_accent1_500)
            } else {
              android.graphics.Color.GRAY
            }
            val systemColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
              Resources.getSystem().getColor(android.R.color.system_accent1_500, null)
            } else {
              android.graphics.Color.GRAY
            }
            addView(
              TextView(context).apply {
                text = "appCtx accent1_500\n${appColor.toHexLabel()}"
                textSize = 9f
                gravity = Gravity.CENTER
                setTextColor(android.graphics.Color.WHITE)
                setBackgroundColor(appColor)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
              }
            )
            addView(
              TextView(context).apply {
                text = "sysRes accent1_500\n${systemColor.toHexLabel()}"
                textSize = 9f
                gravity = Gravity.CENTER
                setTextColor(android.graphics.Color.WHITE)
                setBackgroundColor(systemColor)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
              }
            )
          }
        },
      )
    }
  }
}

private fun Color.toHexLabel(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

@Preview(
  name = "Wallpaper Green - Custom & Harmonized",
  uiMode = Configuration.UI_MODE_NIGHT_NO,
  wallpaper = Wallpapers.GREEN_DOMINATED_EXAMPLE,
)
@Composable
fun PreviewWallpaperCustomAndHarmonizedColors() {
  DynamicColorTheme {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val brandFixed = colorResource(R.color.brand_orange)
    val brandArgb = brandFixed.toArgb()

    val composeHarmonized = Color(
      MaterialColors.harmonize(brandArgb, colors.primary.toArgb())
    )
    val dynamicThemedContext = remember(context) {
      ContextThemeWrapper(
        context,
        com.google.android.material.R.style.Theme_Material3_DynamicColors_DayNight,
      )
    }
    val themeHarmonized = Color(
      MaterialColors.harmonizeWithPrimary(dynamicThemedContext, brandArgb)
    )
    val staticThemedContext = remember(context) {
      ContextThemeWrapper(
        context,
        com.google.android.material.R.style.Theme_Material3_DayNight,
      )
    }
    val staticThemeHarmonized = Color(
      MaterialColors.harmonizeWithPrimary(staticThemedContext, brandArgb)
    )

    Column(
      modifier = Modifier
        .width(340.dp)
        .background(colors.background)
        .padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ColorSwatch("primary\n${colors.primary.toHexLabel()}", colors.primary, colors.onPrimary)
        ColorSwatch("fixed brand\n${brandFixed.toHexLabel()}", brandFixed, Color.White)
      }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ColorSwatch(
          "harmonize(primary)\n${composeHarmonized.toHexLabel()}",
          composeHarmonized,
          Color.White,
        )
        ColorSwatch(
          "harmonizeWithPrimary\n(dynTheme) ${themeHarmonized.toHexLabel()}",
          themeHarmonized,
          Color.White,
        )
      }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ColorSwatch(
          "harmonizeWithPrimary (staticTheme)\n${staticThemeHarmonized.toHexLabel()}",
          staticThemeHarmonized,
          Color.White,
        )
      }
    }
  }
}

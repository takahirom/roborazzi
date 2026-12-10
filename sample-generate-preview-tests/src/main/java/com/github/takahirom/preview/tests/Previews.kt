package com.github.takahirom.preview.tests

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.tooling.preview.PreviewWrapperProvider
import androidx.compose.ui.tooling.preview.Wallpapers
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.annotations.ManualClockOptions
import com.github.takahirom.roborazzi.annotations.RoboComposePreviewOptions
import com.github.takahirom.roborazzi.annotations.RoboPreviewExclude
import com.github.takahirom.roborazzi.annotations.RoboPreviewInclude
import kotlinx.coroutines.delay

@RoboPreviewInclude
@Preview
@Composable
fun PreviewNormal() {
  MaterialTheme {
    Surface(
    ) {
      ElevatedCard(
        Modifier
          .padding(8.dp)
          .width(180.dp),
        elevation = CardDefaults.elevatedCardElevation(
          defaultElevation = 12.dp
        )
      ) {
        Text(
          modifier = Modifier.padding(8.dp),
          text = "Generate Preview Test Sample"
        )
      }
    }
  }
}

@RoboPreviewExclude
@Preview(
  uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
fun PreviewDarkMode() {
  val isSystemInDarkTheme = isSystemInDarkTheme()
  MaterialTheme(
    colorScheme = if (isSystemInDarkTheme) {
      darkColorScheme()
    } else {
      lightColorScheme()
    }
  ) {
    Card(
      Modifier
        .width(180.dp)
    ) {
      Text(
        modifier = Modifier.padding(8.dp),
        text = "Generate Preview Test Sample"
      )
    }
  }
}

@Preview(
  name = "Preview Name",
  group = "Preview Group",
  locale = "ja-rJP",
  fontScale = 1.5f,
  widthDp = 320,
  heightDp = 640,
  // These properties are not supported by Roborazzi yet.
  apiLevel = 30
)
@Composable
fun PreviewWithProperties1() {
  Card(
    Modifier.width(100.dp)
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World!"
    )
  }
}

@Preview(
  showSystemUi = true,
  showBackground = true,
  backgroundColor = 0xFF0000FF,
  uiMode = Configuration.UI_MODE_NIGHT_YES,
  device = Devices.NEXUS_5,
  wallpaper = Wallpapers.GREEN_DOMINATED_EXAMPLE,
)
@Composable
fun PreviewWithProperties2() {
  Card(
    Modifier
      .width(100.dp)
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World!"
    )
  }
}

@Preview
@Composable
fun PreviewDialog() {
  MaterialTheme {
    AlertDialog(
      onDismissRequest = {},
      confirmButton = @Composable { Text("Confirm") },
      text = @Composable { Text("Generate Preview Test Sample!") }
    )
  }
}

@Preview
@Composable
fun PreviewDialogSurface() {
  MaterialTheme {
    Surface {
      Box(Modifier.height(300.dp)) {
        Text("Hello, World!")
      }
      AlertDialog(
        onDismissRequest = {},
        confirmButton = @Composable { Text("Confirm") },
        text = @Composable { Text("Generate Preview Test Sample!") }
      )
    }
  }
}


@Preview(
  name = "Preview width and height large",
  widthDp = 2000,
  heightDp = 1000,
)
@Composable
fun PreviewWithWidthAndHeight() {
  Card(
    Modifier.fillMaxSize()
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World!"
    )
  }
}

@Preview(
  name = "Preview width and height",
  widthDp = 30,
  heightDp = 30,
)
@Composable
fun PreviewWithWidthAndHeightSmall() {
  Card(
    Modifier.fillMaxSize()
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World!"
    )
  }
}

@Preview(
  name = "Preview width",
  widthDp = 500,
  // These properties are not supported by Roborazzi yet.
  apiLevel = 30
)
@Composable
fun PreviewWithWidth() {
  Card(
    Modifier.fillMaxSize()
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World!"
    )
  }
}

@Preview(
  name = "Preview height",
  heightDp = 500,
)
@Composable
fun PreviewWithHeight() {
  Card(
    Modifier.fillMaxSize()
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World!"
    )
  }
}

@Preview(
  name = "Preview width large",
  widthDp = 2000,
)
@Composable
fun PreviewWithWidthLarge() {
  Card(
    Modifier.fillMaxSize()
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World!2"
    )
  }
}

@Preview(
  name = "Preview height large",
  heightDp = 2000,
)
@Composable
fun PreviewWithHeightLarge() {
  Card(
    Modifier.fillMaxSize()
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World!2"
    )
  }
}

@Preview(
  name = "Preview width and height large pixel5",
  device = "spec:parent=pixel_5",
  widthDp = 2000,
  heightDp = 1000,
)
@Composable
fun PreviewWithWidthAndHeightPixel5() {
  Card(
    Modifier.fillMaxSize()
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World in portrait pixel 5"
    )
  }
}

@Preview(
  name = "Preview width and height large in portrait",
  device = "spec:parent=pixel_5,orientation=portrait",
  widthDp = 2000,
  heightDp = 1000,
)
@Composable
fun PreviewWithWidthAndHeightInportrait() {
  Card(
    Modifier.fillMaxSize()
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World in portrait"
    )
  }
}

@Preview(
  name = "Preview width and height large in landscape",
  device = "spec:parent=pixel_5,orientation=landscape",
  widthDp = 2000,
  heightDp = 1000,
)
@Composable
fun PreviewWithWidthAndHeightInLandscape() {
  Card(
    Modifier.fillMaxSize()
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World in Landscape!"
    )
  }
}

@Preview(
  name = "Preview showBackground only",
  showBackground = true,
)
@Composable
fun PreviewShowBackgroundWithoutBackgroundColor() {
  Card(
    Modifier
      .width(100.dp)
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World!"
    )
  }
}

@Preview(
  name = "Preview showBackground and backgroundColor",
  showBackground = true,
  backgroundColor = 0xFF0000FF,
)
@Composable
fun PreviewShowBackgroundWithBackgroundColor() {
  Card(
    Modifier
      .width(100.dp)
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World!"
    )
  }
}

@RoboComposePreviewOptions(renderScale = 0.5)
@Preview(widthDp = 400, heightDp = 400)
@Composable
fun PreviewWithHalfRenderScale() {
  Card(
    Modifier.fillMaxSize()
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World! Half render scale"
    )
  }
}

@RoboComposePreviewOptions
@Preview
@Composable
fun PreviewWithEmptyOptions() {
  Card(
    Modifier.fillMaxSize()
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Hello, World! Empty Options"
    )
  }
}

@RoboComposePreviewOptions(
  manualClockOptions = [
    ManualClockOptions(
      advanceTimeMillis = 0L,
    ),
    ManualClockOptions(
      advanceTimeMillis = 516L,
    ),
    ManualClockOptions(
      advanceTimeMillis = 1032L,
    ),
  ]
) // 500 ms + 16ms frame
@Preview
@Composable
fun PreviewDelayed() {
  var isBlue by remember { mutableStateOf(false) }
  var counter by remember { mutableStateOf(0) }

  // Trigger visibility change with a delay
  LaunchedEffect(Unit) {
    delay(500)
    isBlue = true
  }
  LaunchedEffect(Unit) {
    while (true) {
      delay(100)
      counter++
    }
  }

  Column(
    modifier = Modifier
      .size(300.dp)
      .background(if (isBlue) Color.Blue else Color.Gray)
  ) {
    Text("Counter: ${counter}00ms ")
    CircularProgressIndicator()
  }
}

// https://github.com/takahirom/roborazzi/issues/823
// ComposablePreviewScanner 0.9.0+ automatically applies @PreviewWrapper when invoking the preview,
// so the wrapper's theme and background should appear in the screenshot.
class DarkThemeWrapperProvider : PreviewWrapperProvider {
  @Composable
  override fun Wrap(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme()) {
      Box(
        Modifier
          .background(MaterialTheme.colorScheme.background)
          .padding(16.dp)
      ) {
        content()
      }
    }
  }
}

@PreviewWrapper(DarkThemeWrapperProvider::class)
@Preview
@Composable
fun PreviewWithPreviewWrapper() {
  Card(
    Modifier.width(180.dp)
  ) {
    Text(
      modifier = Modifier.padding(8.dp),
      text = "Wrapped by PreviewWrapperProvider"
    )
  }
}

// https://github.com/takahirom/roborazzi/issues/694
@Preview
@Composable
fun PreviewDialogSubcompose() {
  SubcomposeLayout { _ ->
    subcompose(Unit) {
      MaterialTheme {
        AlertDialog(
          onDismissRequest = {},
          confirmButton = @Composable { Text("Confirm") },
          text = @Composable { Text("Dialog wrapped by Subcompose") }
        )
      }
    }

    layout(0, 0) {}
  }
}

@SuppressLint("UnusedBoxWithConstraintsScope")
@Preview
@Composable
fun PreviewDialogBoxWithConstraints() {
  BoxWithConstraints {
    MaterialTheme {
      AlertDialog(
        onDismissRequest = {},
        confirmButton = @Composable { Text("Confirm") },
        text = @Composable { Text("Dialog wrapped by BoxWithConstraints") }
      )
    }
  }
}

// Minimal reproduction for https://github.com/takahirom/roborazzi/issues/768
// onSizeChanged updates state, which should trigger recomposition before capture
@Preview
@Composable
fun PreviewOnSizeChanged() {
  var size by remember { mutableStateOf("unknown") }
  Box(
    modifier = Modifier
      .size(100.dp)
      .background(Color.Blue)
      .onSizeChanged { size = "${it.width}x${it.height}" }
  ) {
    Text(text = size, color = Color.White)
  }
}

// Minimal repro: focusGroup + two children + LaunchedEffect
// - Android Studio Preview: OK
// - Robolectric without TestDispatcher: NG
// NOTE: Use TextFieldValue instead of String to avoid internal state that causes
// infinite loops when BasicTextField is disposed (the String version creates internal
// mutableStateOf that gets orphaned after disposal).
@Preview
@Composable
fun PreviewFocusGroupLaunchedEffectMinimal() {
  val outer = remember { FocusRequester() }
  val inner = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }

  Row(
    modifier = Modifier
      .focusRequester(outer)
      .focusGroup()
  ) {
    // Use TextFieldValue version to avoid internal state issues
    BasicTextField(
      value = androidx.compose.ui.text.input.TextFieldValue(if (focused) "OK" else "NG"),
      onValueChange = {},
      modifier = Modifier
        .size(60.dp)
        .focusRequester(inner)
        .onFocusChanged { focused = it.isFocused }
        .background(if (focused) Color.Blue else Color.Gray)
    )
    BasicTextField(
      value = androidx.compose.ui.text.input.TextFieldValue(""),
      onValueChange = {},
      modifier = Modifier.size(60.dp).background(Color.Gray)
    )
  }

  LaunchedEffect(Unit) {
    outer.requestFocus()
  }
}

// Reproduction for doBeforeCapture not called with multiple windows
// AlertDialog creates a separate window, and onSizeChanged needs recomposition before capture
@Preview
@Composable
fun PreviewDialogWithMeasure() {
  var size by remember { mutableStateOf("unknown") }
  MaterialTheme {
    AlertDialog(
      onDismissRequest = {},
      confirmButton = @Composable { Text("Confirm") },
      text = @Composable {
        Box(
          modifier = Modifier
            .size(100.dp)
            .background(Color.Blue)
            .onSizeChanged { newSize ->
              val newSizeStr = "${newSize.width}x${newSize.height}"
              if (size != newSizeStr) {
                size = newSizeStr
              }
            }
        ) {
          Text(text = "Size: $size", color = Color.White)
        }
      }
    )
  }
}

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

@Composable
private fun RowScope.ColorSwatch(
  label: String,
  backgroundColor: Color,
  contentColor: Color,
) {
  Box(
    modifier = Modifier
      .weight(1f)
      .height(36.dp)
      .clip(RoundedCornerShape(4.dp))
      .background(backgroundColor)
      .padding(horizontal = 4.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      color = contentColor,
      fontSize = 8.sp,
      lineHeight = 9.sp,
      textAlign = TextAlign.Center,
      maxLines = 2,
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

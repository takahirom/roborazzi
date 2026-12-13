package com.github.takahirom.roborazzi

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Wallpapers
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview

@OptIn(ExperimentalRoborazziApi::class)
class PreviewWallpaperMissingModuleTest {

  @Test
  fun previewWithoutWallpaperSucceedsWhenDynamicColorModuleIsAbsent() {
    val preview = fakePreview(
      declaringClass = "com.example.NormalPreviewsKt",
      methodName = "NormalPreview",
      previewInfo = AndroidPreviewInfo(wallpaper = Wallpapers.NONE),
    )

    // Must not attempt to load roborazzi-compose-dynamic-color when wallpaper is NONE.
    preview.toRoborazziComposeOptions()
  }

  @Test
  fun previewWithWallpaperFailsWithActionableMessageWhenDynamicColorModuleIsAbsent() {
    val preview = fakePreview(
      declaringClass = "com.example.WallpaperPreviewsKt",
      methodName = "RedWallpaperPreview",
      previewInfo = AndroidPreviewInfo(wallpaper = Wallpapers.RED_DOMINATED_EXAMPLE),
    )

    try {
      preview.toRoborazziComposeOptions()
      fail("Expected IllegalStateException when roborazzi-compose-dynamic-color is missing")
    } catch (e: IllegalStateException) {
      val message = e.message.orEmpty()
      assertTrue(
        "Expected preview name in message, got: $message",
        message.contains("com.example.WallpaperPreviewsKt.RedWallpaperPreview"),
      )
      assertTrue(
        "Expected wallpaper value in message, got: $message",
        message.contains("wallpaper=${Wallpapers.RED_DOMINATED_EXAMPLE}"),
      )
      assertTrue(
        "Expected dependency artifact in message, got: $message",
        message.contains("io.github.takahirom.roborazzi:roborazzi-compose-dynamic-color"),
      )
      assertTrue(
        "Expected NoClassDefFoundError cause, got: ${e.cause}",
        e.cause is NoClassDefFoundError,
      )
    }
  }

  private fun fakePreview(
    declaringClass: String,
    methodName: String,
    previewInfo: AndroidPreviewInfo,
  ) = object : ComposablePreview<AndroidPreviewInfo> {
    override val previewInfo = previewInfo
    override val previewIndex: Int? = null
    override val previewIndexDisplayName: String? = null
    override val otherAnnotationsInfo = null
    override val declaringClass = declaringClass
    override val methodName = methodName
    override val methodParametersType = ""

    @Composable
    override fun invoke() = Unit
  }
}

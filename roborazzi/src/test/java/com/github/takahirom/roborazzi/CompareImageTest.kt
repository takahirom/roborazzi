package com.github.takahirom.roborazzi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompareImageTest {
  @get:Rule
  val temporaryFolder = TemporaryFolder()

  private val golden get() = File(temporaryFolder.root, "image.png")

  @Test
  fun simpleCompareImageIsResizedOnce() {
    captureChangedImage(RoborazziOptions.CompareOptions.ComparisonStyle.Simple, resizeScale = 0.5)

    // Reference, diff and new are 50x40 each.
    assertCompareImageSize(width = 150, height = 40)
  }

  @Test
  fun gridCompareImageIsResizedOnce() {
    captureChangedImage(RoborazziOptions.CompareOptions.ComparisonStyle.Grid(), resizeScale = 0.5)

    // The 16dp margin on each side is resized to 8px.
    assertCompareImageSize(width = 150 + 16, height = 40 + 16)
  }

  @Test
  fun gridCompareImageIsWrittenWhenGridLinesAreCloserThanOnePixel() {
    captureChangedImage(RoborazziOptions.CompareOptions.ComparisonStyle.Grid(), resizeScale = 0.2)

    assertCompareImageSize(width = 20 * 3 + 3 * 2, height = 16 + 3 * 2)
  }

  private fun captureChangedImage(
    style: RoborazziOptions.CompareOptions.ComparisonStyle,
    resizeScale: Double,
  ) {
    bitmap(Color.RED).captureRoboImage(
      file = golden,
      roborazziOptions = options(RoborazziTaskType.Record, style, resizeScale)
    )
    bitmap(Color.BLUE).captureRoboImage(
      file = golden,
      roborazziOptions = options(RoborazziTaskType.Compare, style, resizeScale)
    )
  }

  private fun assertCompareImageSize(width: Int, height: Int) {
    val image = BitmapFactory.decodeFile(
      File(temporaryFolder.root, "image_compare.png").absolutePath
    )
    assertEquals(width to height, image.width to image.height)
  }

  private fun bitmap(color: Int): Bitmap =
    Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

  private fun options(
    taskType: RoborazziTaskType,
    style: RoborazziOptions.CompareOptions.ComparisonStyle,
    resizeScale: Double,
  ) = RoborazziOptions(
    taskType = taskType,
    compareOptions = RoborazziOptions.CompareOptions(
      outputDirectoryPath = temporaryFolder.root.absolutePath,
      comparisonStyle = style,
    ),
    recordOptions = RoborazziOptions.RecordOptions(resizeScale = resizeScale),
  )
}

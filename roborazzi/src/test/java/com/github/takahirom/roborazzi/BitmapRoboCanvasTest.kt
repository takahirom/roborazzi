package com.github.takahirom.roborazzi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.dropbox.differ.SimpleImageComparator
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowBuild

/**
 * [BitmapRoboCanvas] is used on an Android runtime, where these tests cannot run,
 * so they build it directly under Robolectric's native graphics.
 */
@OptIn(InternalRoborazziApi::class, ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BitmapRoboCanvasTest {
  private val dir: File = Files.createTempDirectory("bitmap-robo-canvas").toFile()
  private val golden = File(dir, "golden.png")

  @After
  fun tearDown() {
    dir.deleteRecursively()
  }

  @Test
  fun saveThenLoadKeepsPixels() {
    val source = bitmap { x, y -> 0xFF000000.toInt() or (x * 30 shl 16) or (y * 40 shl 8) }

    BitmapRoboCanvas.copyOf(source).save(golden.path, 1.0, emptyMap(), ImageIoFormat())

    assertPixelsEqual(source, BitmapFactory.decodeFile(golden.path))
  }

  @Test
  fun differFindsNoChangeForTheSameImage() {
    val result = canvas { _, _ -> BLUE }.differ(canvas { _, _ -> BLUE }, 1.0, SimpleImageComparator())

    assertEquals(0, result.pixelDifferences)
  }

  @Test
  fun differCountsChangedPixels() {
    val changed = canvas { x, y -> if (x == 0 && y < 2) RED else BLUE }

    val result = canvas { _, _ -> BLUE }.differ(changed, 1.0, SimpleImageComparator())

    assertEquals(2, result.pixelDifferences)
  }

  @Test
  fun compareCanvasPutsGoldenDiffAndActualSideBySide() {
    val golden = canvas { _, _ -> BLUE }
    val actual = canvas { x, _ -> if (x == 1) RED else BLUE }

    val image = compareImage(golden, actual)

    assertEquals(WIDTH * 3, image.width)
    assertEquals(HEIGHT, image.height)
    assertEquals(BLUE, image.getPixel(1, 0))
    // As on the JVM, the diff is transparent where nothing changed.
    assertEquals(TRANSPARENT, image.getPixel(WIDTH, 0))
    assertEquals(RED, image.getPixel(WIDTH + 1, 0))
    assertEquals(RED, image.getPixel(WIDTH * 2 + 1, 0))
  }

  @Test
  fun compareCanvasDrawsABitmapThatIsNotPremultiplied() {
    val source = bitmap { x, _ -> if (x == 1) RED else BLUE }.apply { isPremultiplied = false }
    val actual = BitmapRoboCanvas.copyOf(source)

    val image = compareImage(canvas { _, _ -> BLUE }, actual)

    assertEquals(BLUE, image.getPixel(WIDTH * 2, 0))
    assertEquals(RED, image.getPixel(WIDTH * 2 + 1, 0))
  }

  @Test
  fun recordThenVerifyGoesThroughTheRoborazziPipeline() {
    process(canvas { _, _ -> BLUE }, RoborazziTaskType.Record)
    process(canvas { _, _ -> BLUE }, RoborazziTaskType.Verify)

    assertThrows(AssertionError::class.java) {
      process(canvas { x, _ -> if (x == 0) RED else BLUE }, RoborazziTaskType.Verify)
    }
    assertTrue(File(dir, "compare/golden_compare.png").exists())
  }

  @Test
  fun compareCanvasHandlesGoldenAndActualOfDifferentSizes() {
    val golden = canvas { _, _ -> BLUE }
    val actual = BitmapRoboCanvas.copyOf(bitmap(3, 6) { _, _ -> BLUE })

    val image = compareImage(golden, actual)

    // Each image keeps its own width, as on the JVM: golden, diff (the larger of the two), actual.
    assertEquals(WIDTH + WIDTH + 3, image.width)
    assertEquals(6, image.height)
    // Below the golden: the golden column is empty, and the diff marks the change.
    assertEquals(TRANSPARENT, image.getPixel(0, 5))
    assertEquals(RED, image.getPixel(WIDTH, 5))
    assertEquals(BLUE, image.getPixel(WIDTH * 2 + 2, 5))
  }

  @Test
  fun gridStyleAddsAMarginAGridAndLabels() {
    val golden = BitmapRoboCanvas.copyOf(bitmap(40, 30) { _, _ -> BLUE })
    val actual = BitmapRoboCanvas.copyOf(bitmap(40, 30) { _, _ -> BLUE })

    val image = compareImage(
      golden,
      actual,
      oneDpPx = 1F,
      comparisonStyle = RoborazziOptions.CompareOptions.ComparisonStyle.Grid(),
    )

    val margin = 16
    assertEquals(40 * 3 + margin * 2, image.width)
    assertEquals(30 + margin * 2, image.height)
    assertEquals(BLUE, image.getPixel(margin, margin))
    // The diff is transparent, so the grid behind it shows: lines every 4dp from where it starts.
    val diffLeft = margin + 40
    assertEquals(TRANSPARENT, image.getPixel(diffLeft + 1, margin + 1))
    assertTrue(alpha(image.getPixel(diffLeft + 4, margin + 1)) > 0)
    assertTrue(alpha(image.getPixel(diffLeft + 1, 20)) > 0)
    // The "Reference" label sits in the top margin.
    assertTrue(alpha(image.getPixel(margin + 2, margin - 2)) > 0)
  }

  @Test
  fun compareCanvasIgnoresTheDensityOfTheImages() {
    val golden = BitmapRoboCanvas.copyOf(bitmap { _, _ -> BLUE }.apply { density = 160 })
    val actual = BitmapRoboCanvas.copyOf(bitmap { x, _ -> if (x == 1) RED else BLUE }.apply { density = 480 })

    val image = compareImage(golden, actual)

    assertEquals(WIDTH * 3, image.width)
    assertEquals(BLUE, image.getPixel(WIDTH * 2, 0))
    assertEquals(RED, image.getPixel(WIDTH * 2 + 1, 0))
    assertEquals(BLUE, image.getPixel(WIDTH * 2 + 2, 0))
  }

  @Test
  fun gridStyleWithoutLabelsOrSmallLines() {
    val image = compareImage(
      BitmapRoboCanvas.copyOf(bitmap(40, 30) { _, _ -> BLUE }),
      BitmapRoboCanvas.copyOf(bitmap(40, 30) { _, _ -> BLUE }),
      oneDpPx = 1F,
      comparisonStyle = RoborazziOptions.CompareOptions.ComparisonStyle.Grid(smallLineSpaceDp = null, hasLabel = false),
    )

    val diffLeft = 16 + 40
    assertEquals(TRANSPARENT, image.getPixel(diffLeft + 4, 17))
    assertTrue(alpha(image.getPixel(diffLeft + 16, 17)) > 0)
    assertEquals(TRANSPARENT, image.getPixel(16 + 2, 16 - 2))
  }

  @Test
  fun gridStyleWithoutTheDensityFallsBackToSideBySide() {
    val image = compareImage(
      canvas { _, _ -> BLUE },
      canvas { _, _ -> BLUE },
      oneDpPx = null,
      comparisonStyle = RoborazziOptions.CompareOptions.ComparisonStyle.Grid(),
    )

    assertEquals(WIDTH * 3, image.width)
    assertEquals(HEIGHT, image.height)
  }

  @Test
  fun differCountsPixelsOutsideTheSmallerImage() {
    val actual = BitmapRoboCanvas.copyOf(bitmap(WIDTH, HEIGHT + 1) { _, _ -> BLUE })

    val result = canvas { _, _ -> BLUE }.differ(actual, 1.0, SimpleImageComparator())

    assertEquals(WIDTH, result.pixelDifferences)
  }

  @Test
  fun recordThenVerifyWithResizeScale() {
    process(canvas { _, _ -> BLUE }, RoborazziTaskType.Record, resizeScale = 0.5)
    process(canvas { _, _ -> BLUE }, RoborazziTaskType.Verify, resizeScale = 0.5)

    val saved = BitmapFactory.decodeFile(golden.path)
    assertEquals(WIDTH / 2, saved.width)
    assertEquals(HEIGHT / 2, saved.height)
  }

  @Test
  fun verifyPassesWhenASideScalesBelowOnePixel() {
    fun line() = BitmapRoboCanvas.copyOf(bitmap(1, 4) { _, _ -> BLUE })

    process(line(), RoborazziTaskType.Record, resizeScale = 0.5)
    process(line(), RoborazziTaskType.Verify, resizeScale = 0.5)

    val saved = BitmapFactory.decodeFile(golden.path)
    assertEquals(1, saved.width)
    assertEquals(2, saved.height)
  }

  @Test
  fun aChangedFingerprintDoesNotLookLikeAnAndroidRuntime() {
    ShadowBuild.setFingerprint("google/sdk_gphone64_arm64/emu64a:15/AE3A.240806.005/1:userdebug/dev-keys")

    assertFalse(isOnAndroidRuntime())
    assertTrue(canScreenshot())
  }

  @Test
  fun refusesFormatsOtherThanPng() {
    assertThrows(UnsupportedOperationException::class.java) {
      canvas { _, _ -> BLUE }.save(File(dir, "golden.webp").path, 1.0, emptyMap(), ImageIoFormat())
    }
  }

  private fun process(canvas: BitmapRoboCanvas, taskType: RoborazziTaskType, resizeScale: Double = 1.0) {
    processOutputImageAndReport(
      newRoboCanvas = canvas,
      goldenFile = golden,
      roborazziOptions = RoborazziOptions(
        taskType = taskType,
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = resizeScale),
        compareOptions = RoborazziOptions.CompareOptions(outputDirectoryPath = File(dir, "compare").path),
      ),
      emptyCanvasFactory = { width, height, _, _ -> BitmapRoboCanvas.empty(width, height) },
      canvasFactoryFromFile = { file, _ -> BitmapRoboCanvas.load(file) },
      comparisonCanvasFactory = { goldenCanvas, actualCanvas, resizeScale, _ ->
        BitmapRoboCanvas.generateCompareCanvas(
          golden = goldenCanvas as BitmapRoboCanvas,
          actual = actualCanvas as BitmapRoboCanvas,
          actualResizeScale = resizeScale,
          oneDpPx = null,
          comparisonStyle = RoborazziOptions.CompareOptions.ComparisonStyle.Simple,
        )
      },
    )
  }

  private fun compareImage(
    golden: BitmapRoboCanvas,
    actual: BitmapRoboCanvas,
    oneDpPx: Float? = null,
    comparisonStyle: RoborazziOptions.CompareOptions.ComparisonStyle =
      RoborazziOptions.CompareOptions.ComparisonStyle.Simple,
  ): Bitmap {
    val compare = BitmapRoboCanvas.generateCompareCanvas(
      golden,
      actual,
      actualResizeScale = 1.0,
      oneDpPx = oneDpPx,
      comparisonStyle = comparisonStyle,
    )
    compare.save(this.golden.path, 1.0, emptyMap(), ImageIoFormat())
    return BitmapFactory.decodeFile(this.golden.path)
  }

  private fun alpha(color: Int) = color ushr 24

  private fun canvas(color: (Int, Int) -> Int) = BitmapRoboCanvas.copyOf(bitmap(color))

  private fun bitmap(color: (Int, Int) -> Int): Bitmap = bitmap(WIDTH, HEIGHT, color)

  private fun bitmap(width: Int, height: Int, color: (Int, Int) -> Int): Bitmap =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
      for (x in 0 until width) for (y in 0 until height) setPixel(x, y, color(x, y))
    }

  private fun assertPixelsEqual(expected: Bitmap, actual: Bitmap) {
    assertEquals(expected.width, actual.width)
    assertEquals(expected.height, actual.height)
    for (x in 0 until expected.width) for (y in 0 until expected.height) {
      assertEquals("pixel at ($x, $y)", expected.getPixel(x, y), actual.getPixel(x, y))
    }
  }

  private companion object {
    const val WIDTH = 5
    const val HEIGHT = 4
    const val BLUE = 0xFF336699.toInt()
    const val RED = 0xFFFF0000.toInt()
    const val TRANSPARENT = 0
  }
}

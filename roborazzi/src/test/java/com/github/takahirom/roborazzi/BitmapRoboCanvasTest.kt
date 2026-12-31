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

    val compare = BitmapRoboCanvas.generateCompareCanvas(golden, actual, actualResizeScale = 1.0)
    compare.save(this.golden.path, 1.0, emptyMap(), ImageIoFormat())
    val image = BitmapFactory.decodeFile(this.golden.path)

    assertEquals(WIDTH * 3, image.width)
    assertEquals(HEIGHT, image.height)
    assertEquals(BLUE, image.getPixel(1, 0))
    assertEquals(RED, image.getPixel(WIDTH + 1, 0))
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

    val compare = BitmapRoboCanvas.generateCompareCanvas(golden, actual, actualResizeScale = 1.0)
    compare.save(this.golden.path, 1.0, emptyMap(), ImageIoFormat())
    val image = BitmapFactory.decodeFile(this.golden.path)

    assertEquals(WIDTH * 3, image.width)
    assertEquals(6, image.height)
    // Below the golden: the golden column stays white, and the diff marks the change.
    assertEquals(WHITE, image.getPixel(0, 5))
    assertEquals(RED, image.getPixel(WIDTH, 5))
    // Right of the actual: the actual column stays white.
    assertEquals(WHITE, image.getPixel(WIDTH * 2 + 4, 0))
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
        )
      },
    )
  }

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
    const val WHITE = 0xFFFFFFFF.toInt()
  }
}

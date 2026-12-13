package com.github.takahirom.roborazzi

import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalRoborazziApi::class)
class BufferedImageCaptureTest {
  private val dir: File = Files.createTempDirectory("buffered-image-capture").toFile()
  private val golden = File(dir, "golden.png")

  @AfterTest
  fun tearDown() {
    dir.deleteRecursively()
  }

  @Test
  fun recordWritesTheImageAsGolden() {
    val image = image(0xFF336699.toInt())

    image.captureRoboImage(golden, options(RoborazziTaskType.Record))

    assertPixelsEqual(image, ImageIO.read(golden))
  }

  @Test
  fun verifyPassesForTheSameImage() {
    image(0xFF336699.toInt()).captureRoboImage(golden, options(RoborazziTaskType.Record))

    image(0xFF336699.toInt()).captureRoboImage(golden, options(RoborazziTaskType.Verify))
  }

  @Test
  fun verifyFailsAndWritesCompareImageForAChangedImage() {
    image(0xFF336699.toInt()).captureRoboImage(golden, options(RoborazziTaskType.Record))
    val changed = image(0xFF336699.toInt()).apply {
      for (x in 0 until WIDTH) setRGB(x, 0, 0xFFFF0000.toInt())
    }

    val error = assertFailsWith<AssertionError> {
      changed.captureRoboImage(golden, options(RoborazziTaskType.Verify))
    }

    assertTrue(error.message.orEmpty().contains("golden.png"), error.message)
    assertTrue(File(dir, "compare/golden_compare.png").exists())
  }

  @Test
  fun translucentPixelsAreKeptAsTheyAre() {
    val image = image(0x80336699.toInt())

    image.captureRoboImage(golden, options(RoborazziTaskType.Record))

    assertPixelsEqual(image, ImageIO.read(golden))
    image.captureRoboImage(golden, options(RoborazziTaskType.Verify))
  }

  @Test
  fun doesNothingWhenNoTaskIsEnabled() {
    image(0xFF336699.toInt()).captureRoboImage(golden, options(RoborazziTaskType.None))

    assertFalse(golden.exists())
  }

  private fun options(taskType: RoborazziTaskType) = RoborazziOptions(
    taskType = taskType,
    compareOptions = RoborazziOptions.CompareOptions(
      outputDirectoryPath = File(dir, "compare").path,
    ),
  )

  private fun image(argb: Int) = BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB).apply {
    for (x in 0 until WIDTH) for (y in 0 until HEIGHT) setRGB(x, y, argb)
  }

  private fun assertPixelsEqual(expected: BufferedImage, actual: BufferedImage) {
    assertEquals(expected.width, actual.width)
    assertEquals(expected.height, actual.height)
    for (x in 0 until expected.width) for (y in 0 until expected.height) {
      assertEquals(expected.getRGB(x, y), actual.getRGB(x, y), "pixel at ($x, $y)")
    }
  }

  private companion object {
    const val WIDTH = 8
    const val HEIGHT = 6
  }
}

package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.JvmImageIoFormat
import com.github.takahirom.roborazzi.RoborazziPngWriter
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.File
import java.lang.ref.WeakReference
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ForkJoinPool
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import javax.imageio.metadata.IIOMetadataFormatImpl
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.w3c.dom.Node

class RoborazziPngWriterTest {
  @Test
  fun opaqueImageSpanningSeveralBandsDecodesToTheSamePixelsAsRgb() {
    // 904-byte rows make 289-row bands, so 1800 rows are six full bands and a partial one.
    val image = gradient(301, 1800, alpha = { _, _ -> 255 })
    withRoborazziPngWriter { file ->
      write(file, emptyMap(), image)
      assertEquals(2, pngColorType(file))
      assertPixelsEqual(image, ImageIO.read(file))
    }
  }

  @Test
  fun transparentAndTranslucentPixelsKeepTheirExactValues() {
    // Includes alpha 0 pixels with non-zero color, which PNG must keep as they are.
    val image = gradient(257, 300, alpha = { x, y -> (x * 7 + y * 3) % 256 })
    withRoborazziPngWriter { file ->
      write(file, emptyMap(), image)
      assertEquals(6, pngColorType(file))
      assertPixelsEqual(image, ImageIO.read(file))
    }
  }

  @Test
  fun tinyAndThinImages() {
    for ((w, h) in listOf(1 to 1, 40 to 3, 1 to 700, 700 to 1)) {
      val image = noise(w, h, seed = w * 31 + h)
      withRoborazziPngWriter { file ->
        write(file, emptyMap(), image)
        assertPixelsEqual(image, ImageIO.read(file))
      }
    }
  }

  @Test
  fun subimageReadsOnlyItsOwnPixels() {
    val parent = noise(400, 400, seed = 1)
    val image = parent.getSubimage(13, 150, 201, 170)
    withRoborazziPngWriter { file ->
      write(file, emptyMap(), image)
      assertPixelsEqual(image, ImageIO.read(file))
    }
  }

  @Test
  fun contextDataIsWrittenAsTheDefaultWriterWritesIt() {
    val image = noise(64, 200, seed = 2)
    val context = mapOf(
      "roborazzi_description_class" to "com.example.FooTest",
      "count" to 7,
      "non_latin" to "日本語 テキスト",
    )
    val expected = withPngProperty("imageio") { file ->
      JvmImageIoFormat().awtImageWriter.write(file, context, image)
      textMetadata(file)
    }
    withRoborazziPngWriter { file ->
      write(file, context, image)
      assertEquals(expected, textMetadata(file))
      assertPixelsEqual(image, ImageIO.read(file))
    }
  }

  @Test
  fun rewritingWithASmallerImageLeavesNoTrailingBytes() {
    withRoborazziPngWriter { file ->
      write(file, emptyMap(), noise(500, 500, seed = 3))
      val small = noise(10, 10, seed = 4)
      write(file, emptyMap(), small)
      assertPixelsEqual(small, ImageIO.read(file))
      val again = File(file.parentFile, "again.png")
      write(again, emptyMap(), small)
      assertContentEquals(again.readBytes(), file.readBytes())
    }
  }

  @Test
  fun unsupportedImageTypeFallsBackToTheDefaultWriter() {
    val image = BufferedImage(50, 60, BufferedImage.TYPE_INT_RGB)
    val source = noise(50, 60, seed = 5)
    for (y in 0 until 60) for (x in 0 until 50) image.setRGB(x, y, source.getRGB(x, y))
    withRoborazziPngWriter { file ->
      assertFalse(RoborazziPngWriter.writeIfSupported(file, emptyMap(), image))
      assertFalse(file.exists(), "Nothing should be written for an unsupported image")
      JvmImageIoFormat().awtImageWriter.write(file, emptyMap(), image)
      assertPixelsEqual(image, ImageIO.read(file))
    }
  }

  @Test
  fun theDefaultWriterUsesTheRoborazziWriterOnlyWhenSelected() {
    val image = noise(300, 300, seed = 6)
    val parallel = withPngFile { file -> write(file, emptyMap(), image); file.readBytes() }
    withRoborazziPngWriter { file ->
      JvmImageIoFormat().awtImageWriter.write(file, emptyMap(), image)
      assertContentEquals(parallel, file.readBytes())
    }
    withPngProperty("imageio") { file ->
      JvmImageIoFormat().awtImageWriter.write(file, emptyMap(), image)
      assertFalse(parallel.contentEquals(file.readBytes()), "With imageio, the JDK writer should be used")
    }
    withPngProperty(null) { file ->
      JvmImageIoFormat().awtImageWriter.write(file, emptyMap(), image)
      assertFalse(parallel.contentEquals(file.readBytes()), "Unset, the JDK writer should be used")
    }
    withPngProperty(" Roborazzi ") { file ->
      JvmImageIoFormat().awtImageWriter.write(file, emptyMap(), image)
      assertContentEquals(parallel, file.readBytes())
    }
  }

  @Test
  fun anUnknownWriterFailsInsteadOfFallingBack() {
    withPngProperty("imagio") { file ->
      val error = assertFailsWith<IllegalArgumentException> {
        JvmImageIoFormat().awtImageWriter.write(file, emptyMap(), noise(10, 10, seed = 8))
      }
      assertEquals(
        "Unknown roborazzi.record.image.png.writer=imagio. Use one of: roborazzi, imageio",
        error.message,
      )
      assertFalse(file.exists(), "Nothing should be written")
    }
  }

  @Test
  fun writingFinishesWhileEveryCommonPoolWorkerIsBusy() {
    // Several bands, so the writer hands some of them to the pool.
    val image = noise(200, 2000, seed = 7)
    whileEveryCommonPoolWorkerIsBusy {
      withPngFile { file ->
        val writer = Thread { write(file, emptyMap(), image) }
        writer.start()
        writer.join(10_000)
        assertFalse(writer.isAlive, "The write should not wait for a pool worker")
        assertPixelsEqual(image, ImageIO.read(file))
      }
    }
  }

  @Test
  fun aPoolTaskStillQueuedAfterTheWriteDoesNotKeepThePixels() {
    whileEveryCommonPoolWorkerIsBusy {
      val pixels = withPngFile { file -> writeAndForgetPixels(file) }
      assertTrue(ForkJoinPool.commonPool().queuedSubmissionCount > 0, "The pool tasks should still be queued")
      val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
      while (pixels.get() != null && System.nanoTime() < deadline) {
        System.gc()
        Thread.sleep(10)
      }
      assertNull(pixels.get(), "A queued pool task should not keep the image's pixels")
    }
  }

  /** Writes an image that spans several bands and returns a weak reference to its pixel array. */
  private fun writeAndForgetPixels(file: File): WeakReference<IntArray> {
    val image = noise(200, 2000, seed = 9)
    write(file, emptyMap(), image)
    return WeakReference((image.raster.dataBuffer as DataBufferInt).data)
  }

  private fun whileEveryCommonPoolWorkerIsBusy(block: () -> Unit) {
    val pool = ForkJoinPool.commonPool()
    val release = CountDownLatch(1)
    val started = CountDownLatch(pool.parallelism)
    repeat(pool.parallelism) {
      pool.execute {
        started.countDown()
        release.await()
      }
    }
    try {
      assertTrue(started.await(10, TimeUnit.SECONDS), "Every worker should be blocked first")
      block()
    } finally {
      release.countDown()
    }
  }

  private fun write(file: File, context: Map<String, Any>, image: BufferedImage) {
    assertTrue(RoborazziPngWriter.writeIfSupported(file, context, image))
  }

  private fun <T> withRoborazziPngWriter(block: (File) -> T): T = withPngProperty("roborazzi", block)

  private fun <T> withPngProperty(value: String?, block: (File) -> T): T {
    val previous = System.getProperty(PROPERTY)
    if (value == null) System.clearProperty(PROPERTY) else System.setProperty(PROPERTY, value)
    try {
      return withPngFile(block)
    } finally {
      if (previous == null) System.clearProperty(PROPERTY) else System.setProperty(PROPERTY, previous)
    }
  }

  private fun <T> withPngFile(block: (File) -> T): T {
    val dir = kotlin.io.path.createTempDirectory("roborazzi-png").toFile()
    try {
      return block(File(dir, "image.png"))
    } finally {
      dir.deleteRecursively()
    }
  }

  private fun gradient(w: Int, h: Int, alpha: (Int, Int) -> Int): BufferedImage {
    val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until h) for (x in 0 until w) {
      val rgb = ((x * 255 / w) shl 16) or ((y * 255 / h) shl 8) or ((x + y) and 0xff)
      image.setRGB(x, y, (alpha(x, y) shl 24) or rgb)
    }
    return image
  }

  private fun noise(w: Int, h: Int, seed: Int): BufferedImage {
    val random = Random(seed.toLong())
    val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until h) for (x in 0 until w) image.setRGB(x, y, random.nextInt())
    return image
  }

  private fun assertPixelsEqual(expected: BufferedImage, actual: BufferedImage) {
    assertEquals(expected.width, actual.width)
    assertEquals(expected.height, actual.height)
    assertContentEquals(
      expected.getRGB(0, 0, expected.width, expected.height, null, 0, expected.width),
      actual.getRGB(0, 0, actual.width, actual.height, null, 0, actual.width),
    )
  }

  private fun pngColorType(file: File): Int = file.readBytes()[25].toInt()

  private fun textMetadata(file: File): Map<String, String> {
    val reader = ImageIO.getImageReadersByFormatName("png").next()
    try {
      ImageIO.createImageInputStream(file).use { stream ->
        reader.input = stream
        val root = reader.getImageMetadata(0).getAsTree(IIOMetadataFormatImpl.standardMetadataFormatName)
        val result = linkedMapOf<String, String>()
        root.forEachDescendant { node ->
          if (node.nodeName == "TextEntry") {
            result[node.attributes.getNamedItem("keyword").nodeValue] =
              node.attributes.getNamedItem("value").nodeValue
          }
        }
        return result
      }
    } finally {
      reader.dispose()
    }
  }

  private fun Node.forEachDescendant(action: (Node) -> Unit) {
    var child = firstChild
    while (child != null) {
      action(child)
      child.forEachDescendant(action)
      child = child.nextSibling
    }
  }

  private companion object {
    const val PROPERTY = "roborazzi.record.image.png.writer"
  }
}

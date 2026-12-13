package com.github.takahirom.roborazzi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.dropbox.differ.Color
import com.dropbox.differ.Image
import com.dropbox.differ.ImageComparator
import java.io.File

/**
 * A [RoboCanvas] that keeps its pixels in an [android.graphics.Bitmap].
 *
 * It is used on an Android runtime, such as a device, an emulator, or apksim, which has no
 * `java.awt` for [AwtRoboCanvas]. It reads and writes PNG only, and it does not draw the dp grid
 * or the comparison style of [AwtRoboCanvas]; the compare image is golden, diff, and actual side by side.
 */
internal class BitmapRoboCanvas private constructor(private val bitmap: Bitmap) : RoboCanvas {
  override val width: Int get() = bitmap.width
  override val height: Int get() = bitmap.height
  override val croppedWidth: Int get() = width
  override val croppedHeight: Int get() = height

  override fun save(
    path: String,
    resizeScale: Double,
    contextData: Map<String, Any>,
    imageIoFormat: ImageIoFormat,
  ) {
    val file = File(path)
    requirePng(file)
    file.parentFile?.mkdirs()
    withScaled(resizeScale) { scaled ->
      val written = file.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
      check(written) { "Roborazzi could not write $path as PNG" }
    }
  }

  override fun differ(
    other: RoboCanvas,
    resizeScale: Double,
    imageComparator: ImageComparator,
  ): ImageComparator.ComparisonResult {
    val otherBitmap = (other as BitmapRoboCanvas).bitmap
    return withScaled(resizeScale) { scaled ->
      imageComparator.compare(PixelsImage(scaled), PixelsImage(otherBitmap))
    }
  }

  override fun release() {
    bitmap.recycle()
  }

  private fun <T> withScaled(resizeScale: Double, block: (Bitmap) -> T): T {
    if (resizeScale == 1.0) return block(bitmap)
    val scaled = Bitmap.createScaledBitmap(
      bitmap,
      maxOf(1, (width * resizeScale).toInt()),
      maxOf(1, (height * resizeScale).toInt()),
      true,
    )
    try {
      return block(scaled)
    } finally {
      if (scaled !== bitmap) scaled.recycle()
    }
  }

  /** Same rules as AwtRoboCanvas's image: pixels outside the image and fully transparent pixels are transparent black. */
  private class PixelsImage(bitmap: Bitmap) : Image {
    override val width: Int = bitmap.width
    override val height: Int = bitmap.height
    private val pixels = bitmap.argbPixels()

    override fun getPixel(x: Int, y: Int): Color {
      if (width <= x || height <= y) return Color(0, 0, 0, 0)
      val color = Color(pixels[y * width + x])
      return if (color.a == 0F) Color(0, 0, 0, 0) else color
    }
  }

  companion object {
    /** Copies [source] as ARGB_8888, so the caller may recycle it. */
    fun copyOf(source: Bitmap): BitmapRoboCanvas =
      BitmapRoboCanvas(
        source.copy(Bitmap.Config.ARGB_8888, false)
          ?: throw IllegalStateException("Roborazzi could not copy the bitmap (config=${source.config})")
      )

    fun empty(width: Int, height: Int): BitmapRoboCanvas =
      BitmapRoboCanvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888))

    fun load(file: File): BitmapRoboCanvas {
      requirePng(file)
      val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
      val bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
        ?: throw IllegalStateException("Roborazzi could not decode ${file.absolutePath} as an image")
      return BitmapRoboCanvas(bitmap)
    }

    /**
     * Puts golden, diff, and actual side by side.
     * In the diff, changed pixels are red, and the other pixels are the golden, faded.
     */
    fun generateCompareCanvas(
      golden: BitmapRoboCanvas,
      actual: BitmapRoboCanvas,
      actualResizeScale: Double,
    ): BitmapRoboCanvas = actual.withScaled(actualResizeScale) { scaledActual ->
      val goldenBitmap = golden.bitmap
      val width = maxOf(goldenBitmap.width, scaledActual.width)
      val height = maxOf(goldenBitmap.height, scaledActual.height)
      val goldenPixels = goldenBitmap.argbPixels()
      val actualPixels = scaledActual.argbPixels()
      val out = IntArray(width * 3 * height) { WHITE }
      for (y in 0 until height) {
        val row = y * width * 3
        for (x in 0 until width) {
          val goldenPixel = goldenPixels.pixelAt(goldenBitmap.width, goldenBitmap.height, x, y)
          val actualPixel = actualPixels.pixelAt(scaledActual.width, scaledActual.height, x, y)
          if (x < goldenBitmap.width && y < goldenBitmap.height) out[row + x] = goldenPixel
          out[row + width + x] = if (goldenPixel == actualPixel) {
            (goldenPixel and 0x00FFFFFF) or FADED_ALPHA
          } else {
            RED
          }
          if (x < scaledActual.width && y < scaledActual.height) out[row + width * 2 + x] = actualPixel
        }
      }
      BitmapRoboCanvas(Bitmap.createBitmap(out, width * 3, height, Bitmap.Config.ARGB_8888))
    }

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val RED = 0xFFFF0000.toInt()
    private const val FADED_ALPHA = 0x40000000

    private fun requirePng(file: File) {
      // A file without an extension is written as PNG, the same as on the JVM.
      if (!file.extension.ifBlank { "png" }.equals("png", ignoreCase = true)) {
        throw UnsupportedOperationException(
          "On an Android runtime, Roborazzi reads and writes PNG only, but got ${file.path}"
        )
      }
    }

    private fun Bitmap.argbPixels(): IntArray =
      IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private fun IntArray.pixelAt(width: Int, height: Int, x: Int, y: Int): Int =
      if (x < width && y < height) this[y * width + x] else 0
  }
}

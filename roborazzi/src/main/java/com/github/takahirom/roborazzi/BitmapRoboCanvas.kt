package com.github.takahirom.roborazzi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import com.dropbox.differ.Color
import com.dropbox.differ.Image
import com.dropbox.differ.ImageComparator
import java.io.File

/**
 * A [RoboCanvas] that keeps its pixels in an [android.graphics.Bitmap].
 *
 * It is used on an Android runtime, such as a device, an emulator, or apksim, which has no
 * `java.awt` for [AwtRoboCanvas]. It reads and writes PNG only. Its compare image follows the layout
 * of the one of [AwtRoboCanvas], dp grid and labels included.
 */
internal class BitmapRoboCanvas private constructor(private val bitmap: Bitmap) : RoboCanvas {
  override val width: Int get() = bitmap.width
  override val height: Int get() = bitmap.height
  override val croppedWidth: Int get() = width
  override val croppedHeight: Int get() = height

  @OptIn(InternalRoborazziApi::class)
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
    keepAndroidTestOutput(path)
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
    /**
     * Copies [source] as a premultiplied ARGB_8888 bitmap, so the caller may recycle it and a
     * [Canvas] can draw it.
     */
    fun copyOf(source: Bitmap): BitmapRoboCanvas {
      val copy = source.copy(Bitmap.Config.ARGB_8888, false)
        ?: throw IllegalStateException("Roborazzi could not copy the bitmap (config=${source.config})")
      if (copy.isPremultiplied || !copy.hasAlpha()) return BitmapRoboCanvas(copy)
      // A Canvas refuses to draw a bitmap that is not premultiplied. The colors are rebuilt from
      // its pixels, since only changing the flag would change what they mean.
      val pixels = copy.argbPixels()
      copy.recycle()
      return BitmapRoboCanvas(Bitmap.createBitmap(pixels, source.width, source.height, Bitmap.Config.ARGB_8888))
    }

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
     * Puts golden, diff, and actual side by side, the same way as
     * [AwtRoboCanvas.generateCompareCanvas]. In the diff, pixels that differ, and pixels outside
     * either image, are red, and the others are transparent.
     *
     * With [RoborazziOptions.CompareOptions.ComparisonStyle.Grid] and a known [oneDpPx], the images
     * get a margin, a dp grid behind them, and labels; otherwise they are put side by side as they are.
     */
    fun generateCompareCanvas(
      golden: BitmapRoboCanvas,
      actual: BitmapRoboCanvas,
      actualResizeScale: Double,
      oneDpPx: Float?,
      comparisonStyle: RoborazziOptions.CompareOptions.ComparisonStyle,
    ): BitmapRoboCanvas = actual.withScaled(actualResizeScale) { scaledActual ->
      val reference = golden.bitmap
      val diff = diffBitmap(reference, scaledActual)
      try {
        val grid = comparisonStyle as? RoborazziOptions.CompareOptions.ComparisonStyle.Grid
        if (grid != null && oneDpPx == null) {
          roborazziDebugLog { "Roborazzi can't find the oneDpPx, so fall back to CompareOptions.Format.Simple comparison format" }
        }
        val margin = if (grid != null && oneDpPx != null) (16 * oneDpPx).toInt() else 0
        val width = reference.width + diff.width + scaledActual.width + 2 * margin
        val height = maxOf(reference.height, scaledActual.height) + 2 * margin
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        // Draw pixel for pixel: with a density on both, Canvas.drawBitmap would rescale the images.
        val canvas = Canvas(out).apply { density = Bitmap.DENSITY_NONE }
        if (grid != null && oneDpPx != null) {
          drawGrid(canvas, grid, oneDpPx, margin, reference.width, scaledActual.width)
          if (grid.hasLabel) {
            val fontSize = (12 * oneDpPx).toInt()
            drawLabel(canvas, "Reference", margin, margin, fontSize, oneDpPx)
            drawLabel(canvas, "Diff", reference.width + margin, margin, fontSize, oneDpPx)
            drawLabel(canvas, "New", reference.width + diff.width + margin, margin, fontSize, oneDpPx)
          }
        }
        canvas.drawBitmap(reference, margin.toFloat(), margin.toFloat(), null)
        canvas.drawBitmap(diff, (reference.width + margin).toFloat(), margin.toFloat(), null)
        canvas.drawBitmap(scaledActual, (reference.width + diff.width + margin).toFloat(), margin.toFloat(), null)
        BitmapRoboCanvas(out)
      } finally {
        diff.recycle()
      }
    }

    /** Same pixels as AwtRoboCanvas's diff image. */
    private fun diffBitmap(reference: Bitmap, actual: Bitmap): Bitmap {
      val width = maxOf(reference.width, actual.width)
      val height = maxOf(reference.height, actual.height)
      val referencePixels = reference.argbPixels()
      val actualPixels = actual.argbPixels()
      val out = IntArray(width * height)
      for (y in 0 until height) {
        for (x in 0 until width) {
          val outside = x >= reference.width || y >= reference.height ||
            x >= actual.width || y >= actual.height
          if (outside || referencePixels[y * reference.width + x] != actualPixels[y * actual.width + x]) {
            out[y * width + x] = RED
          }
        }
      }
      return Bitmap.createBitmap(out, width, height, Bitmap.Config.ARGB_8888)
    }

    /**
     * The lines of AwtRoboCanvas's grid: the small lines, then the big ones, across the whole image,
     * and restarted at the left edge of the diff and of the actual image.
     */
    private fun drawGrid(
      canvas: Canvas,
      grid: RoborazziOptions.CompareOptions.ComparisonStyle.Grid,
      oneDpPx: Float,
      margin: Int,
      referenceWidth: Int,
      newWidth: Int,
    ) {
      val width = canvas.width
      val height = canvas.height
      // AwtRoboCanvas restarts the vertical lines where the diff and the new image start.
      val columnStarts = listOf(0, margin + referenceWidth, margin + referenceWidth + newWidth, width)
      fun lines(spaceDp: Int?, color: Int) {
        val step = ((spaceDp ?: return) * oneDpPx).toInt()
        if (step <= 0) return
        val paint = Paint().apply { this.color = color; strokeWidth = 1F }
        for (y in 0 until height step step) canvas.drawLine(0F, y + 0.5F, width.toFloat(), y + 0.5F, paint)
        for (column in 0 until columnStarts.size - 1) {
          for (x in columnStarts[column] until columnStarts[column + 1] step step) {
            canvas.drawLine(x + 0.5F, 0F, x + 0.5F, height.toFloat(), paint)
          }
        }
      }
      lines(grid.smallLineSpaceDp, GRID_SMALL_LINE)
      lines(grid.bigLineSpaceDp, GRID_BIG_LINE)
    }

    /** AwtRoboCanvas's label: bold black text on a translucent gray box, above [y]. */
    private fun drawLabel(canvas: Canvas, text: String, x: Int, y: Int, fontSize: Int, oneDpPx: Float) {
      val textMargin = (4 * oneDpPx).toInt()
      val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = fontSize.toFloat()
        typeface = Typeface.DEFAULT_BOLD
      }
      val bounds = Rect().also { paint.getTextBounds(text, 0, text.length, it) }
      val top = y - bounds.height() - textMargin * 2
      canvas.drawRect(
        x.toFloat(),
        top.toFloat(),
        (x + bounds.width() + textMargin * 2).toFloat(),
        (top + bounds.height() + textMargin * 2).toFloat(),
        Paint().apply { color = LABEL_BACKGROUND },
      )
      paint.color = BLACK
      canvas.drawText(text, (x + textMargin).toFloat(), (y - textMargin).toFloat(), paint)
    }

    private const val RED = 0xFFFF0000.toInt()
    private const val BLACK = 0xFF000000.toInt()
    private const val GRID_SMALL_LINE = 0x33777777
    private const val GRID_BIG_LINE = 0x99777777.toInt()
    private const val LABEL_BACKGROUND = 0x55999999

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
  }
}

package com.github.takahirom.roborazzi

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * The frames of a video being recorded, kept until the recording ends because the video's size is
 * the largest frame and the trailing unchanged frames are only known then.
 *
 * A full-screen frame of a phone-sized device is about 10MB of raw pixels, so only the
 * [RAW_FRAME_COUNT] most recent frames stay as canvases (the settle phase compares the last two).
 * Older frames are kept deflated in the form the encoder takes, so encoding them produces the same
 * bytes as encoding the canvases.
 */
internal class RoboVideoFrames(private val resizeScale: Double) : AutoCloseable {
  private val frames = mutableListOf<Frame>()

  val size: Int get() = frames.size

  fun isNotEmpty(): Boolean = frames.isNotEmpty()

  /** Takes ownership of [canvas]: it is released when it is compressed, removed or closed. */
  fun add(canvas: AwtRoboCanvas) {
    frames.add(Frame(canvas.croppedWidth, canvas.croppedHeight, FramePixels.Canvas(canvas)))
    val compressIndex = frames.size - 1 - RAW_FRAME_COUNT
    if (compressIndex >= 0) {
      val frame = frames[compressIndex]
      val pixels = frame.pixels
      if (pixels is FramePixels.Canvas) {
        frames[compressIndex] = Frame(
          frame.croppedWidth,
          frame.croppedHeight,
          FramePixels.compress(pixels.canvas.outputImage(resizeScale))
        )
        pixels.canvas.release()
      }
    }
  }

  /** The canvas of the frame [indexFromLast] frames before the last one, while it is still raw. */
  fun recentCanvas(indexFromLast: Int): AwtRoboCanvas? {
    require(indexFromLast in 0 until RAW_FRAME_COUNT) {
      "Only the last $RAW_FRAME_COUNT frames are kept as canvases, but indexFromLast was $indexFromLast"
    }
    val frame = frames.getOrNull(frames.size - 1 - indexFromLast) ?: return null
    val pixels = frame.pixels
    check(pixels is FramePixels.Canvas) {
      "Frame $indexFromLast from the last is no longer a canvas after frames were removed"
    }
    return pixels.canvas
  }

  fun removeLast() {
    frames.removeAt(frames.size - 1).pixels.release()
  }

  fun maxCroppedWidth(scale: (Int) -> Int): Int = frames.maxOf { scale(it.croppedWidth) }

  fun maxCroppedHeight(scale: (Int) -> Int): Int = frames.maxOf { scale(it.croppedHeight) }

  /** Calls [addFrame] with each frame in order, as the canvas and resize scale to encode. */
  fun forEachFrame(addFrame: (canvas: AwtRoboCanvas, resizeScale: Double) -> Unit) {
    frames.forEach { frame ->
      when (val pixels = frame.pixels) {
        is FramePixels.Canvas -> addFrame(pixels.canvas, resizeScale)
        // Already scaled when it was compressed.
        is FramePixels.Compressed -> addFrame(AwtRoboCanvas(pixels.decompress()), 1.0)
        is FramePixels.Image -> addFrame(AwtRoboCanvas(pixels.image), 1.0)
      }
    }
  }

  override fun close() {
    frames.forEach { it.pixels.release() }
    frames.clear()
  }

  private class Frame(val croppedWidth: Int, val croppedHeight: Int, val pixels: FramePixels)

  private sealed interface FramePixels {
    fun release()

    class Canvas(val canvas: AwtRoboCanvas) : FramePixels {
      override fun release() = canvas.release()
    }

    /** The rows of an image's raster, deflated. */
    class Compressed(
      private val width: Int,
      private val height: Int,
      private val imageType: Int,
      private val elementKind: ElementKind,
      private val bytes: ByteArray,
    ) : FramePixels {
      override fun release() = Unit

      fun decompress(): BufferedImage {
        val image = BufferedImage(width, height, imageType)
        val inflater = Inflater()
        try {
          InflaterInputStream(bytes.inputStream(), inflater).use { input ->
            val rowBytes = ByteArray(width * elementKind.bytesPerElement)
            for (y in 0 until height) {
              input.readNBytes(rowBytes, 0, rowBytes.size).let { read ->
                check(read == rowBytes.size) { "Compressed frame ended at row $y of $height" }
              }
              image.raster.setDataElements(0, y, width, 1, elementKind.fromBytes(rowBytes, width))
            }
          }
        } finally {
          inflater.end()
        }
        return image
      }
    }

    companion object {
      fun compress(image: BufferedImage): FramePixels {
        val elementKind = ElementKind.of(image) ?: run {
          roborazziDebugLog { "RoboVideoFrames keeps an image of type ${image.type} uncompressed" }
          return Image(image)
        }
        val width = image.width
        val output = ByteArrayOutputStream()
        val deflater = Deflater(Deflater.BEST_SPEED)
        try {
          DeflaterOutputStream(output, deflater).use { deflated ->
            val rowBytes = ByteArray(width * elementKind.bytesPerElement)
            var row: Any? = null
            for (y in 0 until image.height) {
              row = image.raster.getDataElements(0, y, width, 1, row)
              elementKind.toBytes(row, width, rowBytes)
              deflated.write(rowBytes)
            }
          }
        } finally {
          deflater.end()
        }
        return Compressed(width, image.height, image.type, elementKind, output.toByteArray())
      }
    }

    /** An image of a type that cannot be rebuilt from its raster rows, kept as it is. */
    class Image(val image: BufferedImage) : FramePixels {
      override fun release() = image.flush()
    }
  }

  /** How a row of raster data elements is turned into bytes and back. */
  private enum class ElementKind(val bytesPerElement: Int) {
    Int(4) {
      override fun toBytes(row: Any?, width: kotlin.Int, out: ByteArray) {
        val ints = row as IntArray
        for (i in 0 until width) {
          val v = ints[i]
          val o = i * 4
          out[o] = (v ushr 24).toByte()
          out[o + 1] = (v ushr 16).toByte()
          out[o + 2] = (v ushr 8).toByte()
          out[o + 3] = v.toByte()
        }
      }

      override fun fromBytes(bytes: ByteArray, width: kotlin.Int): Any = IntArray(width) { i ->
        val o = i * 4
        (bytes[o].toInt() and 0xFF shl 24) or
          (bytes[o + 1].toInt() and 0xFF shl 16) or
          (bytes[o + 2].toInt() and 0xFF shl 8) or
          (bytes[o + 3].toInt() and 0xFF)
      }
    },
    Short(2) {
      override fun toBytes(row: Any?, width: kotlin.Int, out: ByteArray) {
        val shorts = row as ShortArray
        for (i in 0 until width) {
          val v = shorts[i].toInt()
          out[i * 2] = (v ushr 8).toByte()
          out[i * 2 + 1] = v.toByte()
        }
      }

      override fun fromBytes(bytes: ByteArray, width: kotlin.Int): Any = ShortArray(width) { i ->
        ((bytes[i * 2].toInt() and 0xFF shl 8) or (bytes[i * 2 + 1].toInt() and 0xFF)).toShort()
      }
    };

    abstract fun toBytes(row: Any?, width: kotlin.Int, out: ByteArray)
    abstract fun fromBytes(bytes: ByteArray, width: kotlin.Int): Any

    companion object {
      fun of(image: BufferedImage): ElementKind? = when (image.type) {
        BufferedImage.TYPE_INT_ARGB,
        BufferedImage.TYPE_INT_RGB,
        BufferedImage.TYPE_INT_ARGB_PRE,
        BufferedImage.TYPE_INT_BGR -> Int
        BufferedImage.TYPE_USHORT_565_RGB,
        BufferedImage.TYPE_USHORT_555_RGB -> Short
        else -> null
      }
    }
  }

  companion object {
    /** The settle phase compares the last two frames, so they stay as canvases. */
    const val RAW_FRAME_COUNT = 2
  }
}

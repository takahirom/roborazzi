package com.github.takahirom.roborazzi

import java.awt.AlphaComposite
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import javax.imageio.ImageIO
import javax.imageio.ImageReader
import javax.imageio.metadata.IIOMetadataNode
import javax.imageio.stream.ImageInputStream
import javax.imageio.stream.MemoryCacheImageInputStream

/**
 * A decoded animated image (GIF or APNG) whose frames are composited onto a [width] x [height]
 * viewport. Frames are decoded lazily by [frames], so iterating them again re-reads the encoded
 * bytes instead of keeping every decoded bitmap in memory.
 *
 * This is an internal contract between the roborazzi modules and is subject to change without
 * notice.
 */
@InternalRoborazziApi
class DecodedAnimatedImage internal constructor(
  val width: Int,
  val height: Int,
  /** The display duration of each frame in milliseconds, as stored in the file. */
  val frameDelaysMillis: List<Long>,
  private val openFrames: () -> Iterator<BufferedImage>,
) {
  val frameCount: Int get() = frameDelaysMillis.size

  /** Decodes the frames in order. Each returned image is a new `TYPE_INT_ARGB` image. */
  fun frames(): Iterator<BufferedImage> = openFrames()
}

/**
 * Decodes [bytes] written by [animatedImageEncoderFor]'s encoders (or a still PNG, read as a
 * one-frame video). The format is detected from the file signature, not from the extension.
 *
 * Only what Roborazzi itself writes has to be read, but frame offsets, disposal and blending are
 * still honored so a file produced by another tool decodes to what a browser would show.
 *
 * @throws IllegalArgumentException when [bytes] is neither a GIF nor a PNG (e.g. a Git LFS pointer
 * file that was not checked out).
 */
@InternalRoborazziApi
fun decodeAnimatedImage(bytes: ByteArray): DecodedAnimatedImage {
  return when {
    bytes.startsWith(GIF87A) || bytes.startsWith(GIF89A) -> decodeGif(bytes)
    bytes.startsWith(PNG_SIGNATURE) -> decodePng(bytes)
    else -> throw IllegalArgumentException(
      "Not a GIF or PNG file (the first bytes are " +
        bytes.take(16).joinToString(" ") { "%02x".format(it) } +
        "). If the file is stored with Git LFS, make sure it is checked out."
    )
  }
}

private val GIF87A = "GIF87a".toByteArray(Charsets.US_ASCII)
private val GIF89A = "GIF89a".toByteArray(Charsets.US_ASCII)
private val PNG_SIGNATURE = byteArrayOf(
  0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
)

private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
  size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

// ---- GIF ----

private class GifFrameInfo(
  val x: Int,
  val y: Int,
  val delayMillis: Long,
  val disposal: String,
)

private fun gifReader(bytes: ByteArray): Pair<ImageReader, ImageInputStream> {
  // A memory cache instead of ImageIO.createImageInputStream, which may back the stream with a
  // temporary file: a frame iterator that its consumer abandons then holds only heap memory.
  val input = MemoryCacheImageInputStream(ByteArrayInputStream(bytes))
  val reader = ImageIO.getImageReadersByFormatName("gif").next()
  reader.setInput(input, false)
  return reader to input
}

private fun decodeGif(bytes: ByteArray): DecodedAnimatedImage {
  val (reader, input) = gifReader(bytes)
  val infos = mutableListOf<GifFrameInfo>()
  val width: Int
  val height: Int
  try {
    val frameCount = reader.getNumImages(true)
    require(frameCount > 0) { "The GIF has no frames" }
    val streamRoot = reader.streamMetadata?.getAsTree("javax_imageio_gif_stream_1.0") as? IIOMetadataNode
    val screen = streamRoot?.child("LogicalScreenDescriptor")
    width = screen?.getAttribute("logicalScreenWidth")?.toIntOrNull() ?: reader.getWidth(0)
    height = screen?.getAttribute("logicalScreenHeight")?.toIntOrNull() ?: reader.getHeight(0)
    for (index in 0 until frameCount) {
      val root = reader.getImageMetadata(index).getAsTree("javax_imageio_gif_image_1.0") as IIOMetadataNode
      val descriptor = root.child("ImageDescriptor")
      val control = root.child("GraphicControlExtension")
      infos.add(
        GifFrameInfo(
          x = descriptor?.getAttribute("imageLeftPosition")?.toIntOrNull() ?: 0,
          y = descriptor?.getAttribute("imageTopPosition")?.toIntOrNull() ?: 0,
          // GIF stores the delay in centiseconds.
          delayMillis = (control?.getAttribute("delayTime")?.toLongOrNull() ?: 0L) * 10,
          disposal = control?.getAttribute("disposalMethod") ?: "none",
        )
      )
    }
  } finally {
    reader.dispose()
    input.close()
  }
  return DecodedAnimatedImage(
    width = width,
    height = height,
    frameDelaysMillis = infos.map { it.delayMillis },
    openFrames = {
      // Not an iterator {} builder: suspend builders compiled by newer Kotlin call stdlib internals
      // (kotlin.coroutines.jvm.internal.SpillingKt) that older stdlibs on users' test classpaths lack.
      object : AbstractIterator<BufferedImage>() {
        private val compositor = FrameCompositor(width, height)
        // Opened on the first computeNext(), so frames() alone holds no stream.
        private val opened = lazy { gifReader(bytes) }
        private var released = false
        private var index = 0

        private fun release() {
          if (released || !opened.isInitialized()) return
          released = true
          val (frameReader, frameInput) = opened.value
          frameReader.dispose()
          frameInput.close()
        }

        override fun computeNext() {
          if (index >= infos.size) return done()
          val info = infos[index]
          val image = try {
            compositor.compose(
              frame = opened.value.first.read(index),
              x = info.x,
              y = info.y,
              blendOver = true,
              disposal = when (info.disposal) {
                "restoreToBackgroundColor" -> Disposal.Background
                "restoreToPrevious" -> Disposal.Previous
                else -> Disposal.None
              },
            )
          } catch (e: Throwable) {
            release()
            throw e
          }
          index++
          // Consumers call next() exactly frameCount times without a final hasNext(), so release
          // the reader right after the last frame instead of in the done() branch.
          if (index == infos.size) release()
          setNext(image)
        }
      }
    }
  )
}

private fun IIOMetadataNode.child(name: String): IIOMetadataNode? {
  var node = firstChild
  while (node != null) {
    if (node.nodeName == name) return node as IIOMetadataNode
    node = node.nextSibling
  }
  return null
}

// ---- APNG ----

private class PngChunk(val type: String, val data: ByteArray)

private class ApngFrame(
  val width: Int,
  val height: Int,
  val x: Int,
  val y: Int,
  val delayMillis: Long,
  val disposeOp: Int,
  val blendOp: Int,
  val imageData: ByteArrayOutputStream = ByteArrayOutputStream(),
)

private fun readPngChunks(bytes: ByteArray): List<PngChunk> {
  val chunks = mutableListOf<PngChunk>()
  var pos = PNG_SIGNATURE.size
  while (pos + 8 <= bytes.size) {
    val length = readInt(bytes, pos)
    val type = String(bytes, pos + 4, 4, Charsets.US_ASCII)
    val dataStart = pos + 8
    require(length >= 0 && dataStart + length + 4 <= bytes.size) {
      "The PNG is truncated in its $type chunk"
    }
    chunks.add(PngChunk(type, bytes.copyOfRange(dataStart, dataStart + length)))
    pos = dataStart + length + 4
    if (type == "IEND") break
  }
  return chunks
}

private fun decodePng(bytes: ByteArray): DecodedAnimatedImage {
  val chunks = readPngChunks(bytes)
  val ihdr = requireNotNull(chunks.firstOrNull { it.type == "IHDR" }) { "The PNG has no IHDR chunk" }
  val width = readInt(ihdr.data, 0)
  val height = readInt(ihdr.data, 4)
  if (chunks.none { it.type == "acTL" }) {
    // A still PNG is a one-frame video, so comparing it with a video reports a frame count change
    // instead of silently passing.
    return DecodedAnimatedImage(
      width = width,
      height = height,
      frameDelaysMillis = listOf(0L),
      openFrames = {
        object : AbstractIterator<BufferedImage>() {
          private var read = false

          override fun computeNext() {
            if (read) return done()
            read = true
            val image = requireNotNull(ImageIO.read(ByteArrayInputStream(bytes))) { "Failed to read the PNG" }
            setNext(FrameCompositor(width, height).compose(image, 0, 0, blendOver = false, Disposal.None))
          }
        }
      }
    )
  }
  // Chunks other than the frame data that every frame's standalone PNG needs (e.g. PLTE, tRNS).
  val sharedChunks = chunks.filter {
    it.type !in setOf("IHDR", "acTL", "fcTL", "IDAT", "fdAT", "IEND")
  }
  val frames = mutableListOf<ApngFrame>()
  var current: ApngFrame? = null
  for (chunk in chunks) {
    when (chunk.type) {
      "fcTL" -> {
        val data = chunk.data
        val delayNum = readShort(data, 20)
        val delayDen = readShort(data, 22).let { if (it == 0) 100 else it }
        current = ApngFrame(
          width = readInt(data, 4),
          height = readInt(data, 8),
          x = readInt(data, 12),
          y = readInt(data, 16),
          delayMillis = Math.round(delayNum * 1000.0 / delayDen),
          disposeOp = data[24].toInt(),
          blendOp = data[25].toInt(),
        ).also { frames.add(it) }
      }
      // An IDAT without a preceding fcTL is a default image that is not part of the animation.
      "IDAT" -> current?.imageData?.write(chunk.data)
      // fdAT data is prefixed with a 4-byte sequence number.
      "fdAT" -> current?.imageData?.write(chunk.data, 4, chunk.data.size - 4)
    }
  }
  require(frames.isNotEmpty()) { "The APNG has no frames" }
  return DecodedAnimatedImage(
    width = width,
    height = height,
    frameDelaysMillis = frames.map { it.delayMillis },
    openFrames = {
      object : AbstractIterator<BufferedImage>() {
        private val compositor = FrameCompositor(width, height)
        private var index = 0

        override fun computeNext() {
          if (index >= frames.size) return done()
          val frame = frames[index++]
          val png = standalonePng(ihdr.data, frame, sharedChunks)
          val image = requireNotNull(ImageIO.read(ByteArrayInputStream(png))) {
            "Failed to read an APNG frame"
          }
          setNext(
            compositor.compose(
              frame = image,
              x = frame.x,
              y = frame.y,
              blendOver = frame.blendOp == 1,
              disposal = when (frame.disposeOp) {
                1 -> Disposal.Background
                2 -> Disposal.Previous
                else -> Disposal.None
              },
            )
          )
        }
      }
    }
  )
}

/** Builds a regular PNG for one APNG frame so [ImageIO] can decode it. */
private fun standalonePng(ihdr: ByteArray, frame: ApngFrame, sharedChunks: List<PngChunk>): ByteArray {
  val out = ByteArrayOutputStream()
  out.write(PNG_SIGNATURE)
  val frameIhdr = ihdr.copyOf()
  writeInt(frameIhdr, 0, frame.width)
  writeInt(frameIhdr, 4, frame.height)
  writeChunk(out, "IHDR", frameIhdr)
  sharedChunks.forEach { writeChunk(out, it.type, it.data) }
  writeChunk(out, "IDAT", frame.imageData.toByteArray())
  writeChunk(out, "IEND", ByteArray(0))
  return out.toByteArray()
}

private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
  val typeBytes = type.toByteArray(Charsets.US_ASCII)
  val header = ByteArray(4)
  writeInt(header, 0, data.size)
  out.write(header)
  out.write(typeBytes)
  out.write(data)
  val crc = CRC32()
  crc.update(typeBytes)
  crc.update(data)
  val crcBytes = ByteArray(4)
  writeInt(crcBytes, 0, crc.value.toInt())
  out.write(crcBytes)
}

private fun readInt(source: ByteArray, offset: Int): Int =
  (source[offset].toInt() and 0xff shl 24) or
    (source[offset + 1].toInt() and 0xff shl 16) or
    (source[offset + 2].toInt() and 0xff shl 8) or
    (source[offset + 3].toInt() and 0xff)

private fun readShort(source: ByteArray, offset: Int): Int =
  (source[offset].toInt() and 0xff shl 8) or (source[offset + 1].toInt() and 0xff)

private fun writeInt(target: ByteArray, offset: Int, value: Int) {
  target[offset] = (value ushr 24 and 0xff).toByte()
  target[offset + 1] = (value ushr 16 and 0xff).toByte()
  target[offset + 2] = (value ushr 8 and 0xff).toByte()
  target[offset + 3] = (value and 0xff).toByte()
}

// ---- Compositing ----

private enum class Disposal { None, Background, Previous }

/**
 * Keeps the viewport between frames so partial frames are drawn over what is already shown, and
 * applies each frame's disposal before the next one.
 */
private class FrameCompositor(private val width: Int, private val height: Int) {
  private val viewport = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)

  fun compose(frame: BufferedImage, x: Int, y: Int, blendOver: Boolean, disposal: Disposal): BufferedImage {
    val previous = if (disposal == Disposal.Previous) copy(viewport) else null
    val graphics = viewport.createGraphics()
    try {
      graphics.composite = if (blendOver) AlphaComposite.SrcOver else AlphaComposite.Src
      graphics.drawImage(frame, x, y, null)
    } finally {
      graphics.dispose()
    }
    val shown = copy(viewport)
    when (disposal) {
      Disposal.None -> Unit
      Disposal.Background -> {
        val g = viewport.createGraphics()
        try {
          g.composite = AlphaComposite.Clear
          g.fillRect(x, y, frame.width, frame.height)
        } finally {
          g.dispose()
        }
      }
      Disposal.Previous -> previous?.let { viewport.data = it.raster }
    }
    return shown
  }

  private fun copy(image: BufferedImage): BufferedImage {
    val result = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    result.data = image.raster
    return result
  }
}

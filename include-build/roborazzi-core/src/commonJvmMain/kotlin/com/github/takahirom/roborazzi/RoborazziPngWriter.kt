package com.github.takahirom.roborazzi

import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.awt.image.SinglePixelPackedSampleModel
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.ForkJoinPool
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.Adler32
import java.util.zip.CRC32
import java.util.zip.Deflater
import javax.imageio.IIOImage
import javax.imageio.ImageIO

/**
 * Writes a PNG by compressing horizontal bands of rows on several threads.
 *
 * The JDK PNG writer compresses the whole image on one thread, which makes it the slowest step of
 * recording a large screenshot. This writer encodes the image the way the JDK writer does (color
 * type, no row filtering, deflate level 4), but splits the rows into bands (see [rowsPerBand]),
 * compresses each band on its own thread and joins them into one zlib stream. Band
 * boundaries depend only on the image size, so the same pixels always produce the same file
 * regardless of the number of cores.
 *
 * Text chunks for the context data are produced by the JDK PNG writer itself, so they follow the
 * same encoding rules (tEXt for Latin-1 values, iTXt otherwise) as the default writer.
 */
internal object RoborazziPngWriter {
  // The JDK PNG writer's default deflate level.
  private const val COMPRESSION_LEVEL = 4
  private const val MIN_ROWS_PER_BAND = 128
  private const val MIN_BAND_BYTES = 256 * 1024
  private val TEXT_CHUNK_TYPES = setOf("tEXt", "zTXt", "iTXt")

  /** Returns false without writing anything when [image] is not a layout this writer reads. */
  fun writeIfSupported(file: File, contextData: Map<String, Any>, image: BufferedImage): Boolean {
    val pixels = image.argbPixelsOrNull() ?: return false
    val textChunks = if (contextData.isEmpty()) emptyList() else textChunksFor(contextData, image)
    val png = encode(pixels, textChunks)
    file.writeBytes(png)
    return true
  }

  private class ArgbPixels(
    val data: IntArray,
    val firstPixel: Int,
    val stride: Int,
    val width: Int,
    val height: Int,
  )

  private fun BufferedImage.argbPixelsOrNull(): ArgbPixels? {
    if (type != BufferedImage.TYPE_INT_ARGB) return null
    val buffer = raster.dataBuffer as? DataBufferInt ?: return null
    val samples = raster.sampleModel as? SinglePixelPackedSampleModel ?: return null
    if (buffer.numBanks != 1) return null
    val firstPixel = buffer.offset + samples.getOffset(
      raster.minX - raster.sampleModelTranslateX,
      raster.minY - raster.sampleModelTranslateY,
    )
    return ArgbPixels(buffer.data, firstPixel, samples.scanlineStride, width, height)
  }

  private fun encode(pixels: ArgbPixels, textChunks: List<Pair<String, ByteArray>>): ByteArray {
    val opaque = pixels.isOpaque()
    val bytesPerPixel = if (opaque) 3 else 4
    val rowBytes = pixels.width * bytesPerPixel
    val bands = compressBands(pixels, bytesPerPixel, rowBytes)

    val idat = ByteArrayOutputStream()
    // zlib header: deflate with a 32K window, FLEVEL 1 (fast), matching level 4.
    idat.write(0x78)
    idat.write(0x5E)
    var adler = 1L
    for (band in bands) {
      idat.write(band.compressed)
      adler = adler32Combine(adler, band.adler, band.length)
    }
    DataOutputStream(idat).writeInt(adler.toInt())

    val out = ByteArrayOutputStream()
    val data = DataOutputStream(out)
    data.write(PNG_SIGNATURE)
    val header = ByteArrayOutputStream()
    DataOutputStream(header).apply {
      writeInt(pixels.width)
      writeInt(pixels.height)
      // Bit depth 8; color type 2 (RGB) or 6 (RGBA); deflate; filter method 0; no interlace.
      write(byteArrayOf(8, if (opaque) 2 else 6, 0, 0, 0))
    }
    writeChunk(data, "IHDR", header.toByteArray())
    textChunks.forEach { (type, body) -> writeChunk(data, type, body) }
    writeChunk(data, "IDAT", idat.toByteArray())
    writeChunk(data, "IEND", ByteArray(0))
    return out.toByteArray()
  }

  private class Band(val compressed: ByteArray, val adler: Long, val length: Long)

  /**
   * Rows per band, from the row size only: [MIN_ROWS_PER_BAND] rows, or more for narrow images so
   * that a band holds at least [MIN_BAND_BYTES] of raw data. Small bands cost compression, because
   * each band starts with an empty dictionary. Changing this changes the bytes of every PNG this
   * writer produces.
   */
  private fun rowsPerBand(rowBytes: Int): Int =
    maxOf(MIN_ROWS_PER_BAND, MIN_BAND_BYTES / (1 + rowBytes))

  /** The bands of one image. Pool tasks reach it only through a reference cleared after the write. */
  private class BandJob(
    private val pixels: ArgbPixels,
    private val bytesPerPixel: Int,
    private val rowBytes: Int,
    private val rowsPerBand: Int,
  ) {
    val bandCount = (pixels.height + rowsPerBand - 1) / rowsPerBand
    val results = List(bandCount) { CompletableFuture<Band>() }
    private val nextBand = AtomicInteger()

    fun compressRemainingBands() {
      while (true) {
        val index = nextBand.getAndIncrement()
        if (index >= bandCount) break
        val y0 = index * rowsPerBand
        val y1 = minOf(pixels.height, y0 + rowsPerBand)
        try {
          results[index].complete(
            compressBand(pixels, y0, y1, bytesPerPixel, rowBytes, last = y1 == pixels.height)
          )
        } catch (e: Throwable) {
          results[index].completeExceptionally(e)
        }
      }
    }
  }

  /**
   * Compresses the bands on the common pool, with the calling thread taking bands too. A band is
   * only waited for after a running thread has claimed it, so the write finishes even when no pool
   * thread is available (for example, every worker is busy or the pool's parallelism is 0).
   * A pool task that starts after the write has finished finds no job and returns, so a task that
   * stays queued does not keep the image or the compressed bands alive.
   */
  private fun compressBands(pixels: ArgbPixels, bytesPerPixel: Int, rowBytes: Int): List<Band> {
    val job = BandJob(pixels, bytesPerPixel, rowBytes, rowsPerBand(rowBytes))
    val jobForPool = AtomicReference<BandJob?>(job)
    try {
      val pool = ForkJoinPool.commonPool()
      val helpers = minOf(job.bandCount - 1, pool.parallelism)
      if (helpers > 0) {
        val task = Runnable { jobForPool.get()?.compressRemainingBands() }
        repeat(helpers) { pool.execute(task) }
      }
      job.compressRemainingBands()
      return job.results.map { result ->
        try {
          result.join()
        } catch (e: CompletionException) {
          throw e.cause ?: e
        }
      }
    } finally {
      jobForPool.set(null)
    }
  }

  private fun compressBand(
    pixels: ArgbPixels,
    y0: Int,
    y1: Int,
    bytesPerPixel: Int,
    rowBytes: Int,
    last: Boolean,
  ): Band {
    val deflater = Deflater(COMPRESSION_LEVEL, true)
    val adler = Adler32()
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(1 shl 16)
    // Filter type 0 (None) for every row, as the JDK PNG writer uses for non-palette images.
    val row = ByteArray(1 + rowBytes)
    try {
      for (y in y0 until y1) {
        pixels.readRow(y, row, bytesPerPixel)
        adler.update(row)
        deflater.setInput(row)
        while (!deflater.needsInput()) {
          out.write(buffer, 0, deflater.deflate(buffer, 0, buffer.size, Deflater.NO_FLUSH))
        }
      }
      if (last) {
        deflater.finish()
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
      } else {
        // A sync flush ends the band on a byte boundary without a final block, so the next band's
        // independently compressed blocks can follow it in the same stream.
        var written: Int
        do {
          written = deflater.deflate(buffer, 0, buffer.size, Deflater.SYNC_FLUSH)
          out.write(buffer, 0, written)
        } while (written == buffer.size)
      }
    } finally {
      deflater.end()
    }
    return Band(out.toByteArray(), adler.value, (y1 - y0).toLong() * (1 + rowBytes))
  }

  private fun ArgbPixels.isOpaque(): Boolean {
    for (y in 0 until height) {
      val rowStart = firstPixel + y * stride
      for (x in 0 until width) {
        if (data[rowStart + x] ushr 24 != 255) return false
      }
    }
    return true
  }

  /** Fills [row] with the filter type byte 0 followed by the row's samples. */
  private fun ArgbPixels.readRow(y: Int, row: ByteArray, bytesPerPixel: Int) {
    val rowStart = firstPixel + y * stride
    row[0] = 0
    var i = 1
    for (x in 0 until width) {
      val pixel = data[rowStart + x]
      row[i++] = (pixel shr 16).toByte()
      row[i++] = (pixel shr 8).toByte()
      row[i++] = pixel.toByte()
      if (bytesPerPixel == 4) row[i++] = (pixel ushr 24).toByte()
    }
  }

  /** Lets the JDK PNG writer encode the context data into text chunks and copies them out. */
  private fun textChunksFor(
    contextData: Map<String, Any>,
    image: BufferedImage,
  ): List<Pair<String, ByteArray>> {
    val sample = BufferedImage(1, 1, image.type)
    val writer = getWriter(sample, "png")
    val bytes = ByteArrayOutputStream()
    try {
      val metadata = writer.writeMetadata(contextData, sample)
      ImageIO.createImageOutputStream(bytes).use { stream ->
        writer.output = stream
        writer.write(IIOImage(sample, null, metadata))
      }
    } finally {
      writer.dispose()
    }
    val input = DataInputStream(bytes.toByteArray().inputStream())
    input.readFully(ByteArray(PNG_SIGNATURE.size))
    val chunks = ArrayList<Pair<String, ByteArray>>()
    while (input.available() > 0) {
      val length = input.readInt()
      val type = String(input.readNBytes(4), Charsets.US_ASCII)
      val body = input.readNBytes(length)
      input.readInt() // CRC, recomputed on write
      if (type in TEXT_CHUNK_TYPES) chunks += type to body
    }
    return chunks
  }

  private fun writeChunk(out: DataOutputStream, type: String, body: ByteArray) {
    val typeBytes = type.toByteArray(Charsets.US_ASCII)
    out.writeInt(body.size)
    out.write(typeBytes)
    out.write(body)
    val crc = CRC32()
    crc.update(typeBytes)
    crc.update(body)
    out.writeInt(crc.value.toInt())
  }

  /**
   * Returns the checksum of A+B from those of A and B and B's length.
   *
   * Ported to Kotlin from adler32_combine in zlib (https://zlib.net) by Jean-loup Gailly and
   * Mark Adler, which is distributed under the zlib License.
   */
  private fun adler32Combine(adler1: Long, adler2: Long, length2: Long): Long {
    val base = 65521L
    val remainder = length2 % base
    var sum1 = adler1 and 0xffff
    var sum2 = (remainder * sum1) % base
    sum1 += (adler2 and 0xffff) + base - 1
    sum2 += ((adler1 ushr 16) and 0xffff) + ((adler2 ushr 16) and 0xffff) + base - remainder
    if (sum1 >= base) sum1 -= base
    if (sum1 >= base) sum1 -= base
    if (sum2 >= (base shl 1)) sum2 -= (base shl 1)
    if (sum2 >= base) sum2 -= base
    return sum1 or (sum2 shl 16)
  }

  private val PNG_SIGNATURE = byteArrayOf(
    0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(),
    '\r'.code.toByte(), '\n'.code.toByte(), 0x1a, '\n'.code.toByte(),
  )
}

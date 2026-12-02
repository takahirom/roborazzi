package com.github.takahirom.roborazzi

import java.io.File
import javax.imageio.ImageIO
import javax.imageio.metadata.IIOMetadataFormatImpl
import org.w3c.dom.Node

/**
 * Only PNG is checked. The default writer stores the context data in PNG text chunks, while WebP
 * files carry no context data, so for other formats the pixels alone decide.
 *
 * A file that cannot be read is reported as different, so it is saved again.
 */
internal actual fun roborazziEmbeddedContextDataDiffers(
  path: String,
  contextData: Map<String, Any>,
): Boolean {
  val file = File(path)
  if (!file.startsWithPngSignature()) return false
  val embedded = try {
    file.pngTextEntries()
  } catch (e: Exception) {
    roborazziReportLog("${file.name} text metadata could not be read: $e")
    return true
  }
  // The default writer stores each value as its toString().
  return embedded != contextData.mapValues { (_, value) -> value.toString() }
}

private val PNG_SIGNATURE = byteArrayOf(
  0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(),
  '\r'.code.toByte(), '\n'.code.toByte(), 0x1a, '\n'.code.toByte(),
)

private fun File.startsWithPngSignature(): Boolean {
  val header = ByteArray(PNG_SIGNATURE.size)
  val read = try {
    inputStream().use { it.readNBytes(header, 0, header.size) }
  } catch (e: Exception) {
    return false
  }
  return read == header.size && header.contentEquals(PNG_SIGNATURE)
}

/** Reads the tEXt, zTXt and iTXt entries; the reader stops before the image data. */
private fun File.pngTextEntries(): Map<String, String> {
  val reader = ImageIO.getImageReadersByFormatName("png").next()
  try {
    val stream = checkNotNull(ImageIO.createImageInputStream(this)) { "Cannot open $this" }
    stream.use {
      reader.setInput(it, true, false)
      val root = reader.getImageMetadata(0)
        .getAsTree(IIOMetadataFormatImpl.standardMetadataFormatName)
      val entries = linkedMapOf<String, String>()
      root.forEachDescendant { node ->
        if (node.nodeName == "TextEntry") {
          val keyword = node.attributes.getNamedItem("keyword")?.nodeValue
          val value = node.attributes.getNamedItem("value")?.nodeValue
          if (keyword != null && value != null) entries[keyword] = value
        }
      }
      return entries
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

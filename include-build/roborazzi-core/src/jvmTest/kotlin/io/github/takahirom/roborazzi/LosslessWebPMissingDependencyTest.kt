package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.JvmImageIoFormat
import com.github.takahirom.roborazzi.LosslessWebPImageIoFormat
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.spi.IIORegistry
import javax.imageio.spi.ImageWriterSpi
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LosslessWebPMissingDependencyTest {

  @Test
  fun missingWebPWriterTellsWhichDependencyToAdd() {
    val format = LosslessWebPImageIoFormat() as JvmImageIoFormat
    val existingContent = byteArrayOf(1, 2, 3)
    val file = File.createTempFile("golden", ".webp").apply {
      deleteOnExit()
      writeBytes(existingContent)
    }

    val exception = withoutWebPWriter {
      assertFailsWith<IllegalStateException> {
        format.awtImageWriter.write(
          file, emptyMap(), BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
        )
      }
    }

    assertContains(
      exception.message.orEmpty(),
      "testImplementation(\"io.github.darkxanter:webp-imageio:0.3.3\")"
    )
    assertContentEquals(existingContent, file.readBytes())
  }

  // webp-imageio is on the test classpath, so unregister its writer to
  // reproduce a project that doesn't have the dependency.
  private fun <T> withoutWebPWriter(block: () -> T): T {
    val registry = IIORegistry.getDefaultInstance()
    val webPWriterSpis = registry
      .getServiceProviders(ImageWriterSpi::class.java, false)
      .asSequence()
      .filter { "image/webp" in it.mimeTypes.orEmpty() }
      .toList()
    assertTrue(webPWriterSpis.isNotEmpty(), "webp-imageio should be on the test classpath")
    webPWriterSpis.forEach { registry.deregisterServiceProvider(it, ImageWriterSpi::class.java) }
    try {
      return block()
    } finally {
      webPWriterSpis.forEach { registry.registerServiceProvider(it, ImageWriterSpi::class.java) }
    }
  }
}

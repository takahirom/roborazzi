package com.github.takahirom.roborazzi

import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalRoborazziApi::class)
class AwtRoboCanvasLoadTest {
  private val tempDir: File = Files.createTempDirectory("awt-robo-canvas-load").toFile()

  @AfterTest
  fun cleanUp() {
    tempDir.deleteRecursively()
  }

  @Test
  fun loadFailsWithActionableMessage_whenFileIsGitLfsPointer() {
    val file = File(tempDir, "golden.png").apply {
      writeText(
        """
        version https://git-lfs.github.com/spec/v1
        oid sha256:4d7a214614ab2935c943f9e0ff69d22eadbb8f32b1258daaa5e2ca24d17e2393
        size 12345
        """.trimIndent()
      )
    }

    val error = assertFailsWith<IllegalArgumentException> {
      AwtRoboCanvas.load(file, BufferedImage.TYPE_INT_ARGB, ImageIoFormat())
    }

    assertLoadFailureMessage(error, file)
  }

  @Test
  fun loadFailsWithActionableMessage_whenFileIsNotAnImage() {
    val file = File(tempDir, "not-an-image.png").apply {
      writeText("this is not a PNG")
    }

    val error = assertFailsWith<IllegalArgumentException> {
      AwtRoboCanvas.load(file, BufferedImage.TYPE_INT_ARGB, ImageIoFormat())
    }

    assertLoadFailureMessage(error, file)
  }

  private fun assertLoadFailureMessage(error: IllegalArgumentException, file: File) {
    val message = requireNotNull(error.message)
    assertEquals(
      "Failed to read the file at ${file.path} as an image. Please check the file or the environment. This issue could occur if you are using Git LFS and it is not set up correctly.",
      message
    )
    assertTrue(message.contains(file.path), "error message should include the file path")
    assertFalse(
      error is NullPointerException,
      "unreadable image files should not surface as a bare NullPointerException"
    )
  }
}

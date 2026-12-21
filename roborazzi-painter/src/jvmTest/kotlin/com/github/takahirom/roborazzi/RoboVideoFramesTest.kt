package com.github.takahirom.roborazzi

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(InternalRoborazziApi::class, ExperimentalRoborazziApi::class)
class RoboVideoFramesTest {
  private val tempDir: File = Files.createTempDirectory("robo-video-frames").toFile()

  @AfterTest
  fun tearDown() {
    tempDir.deleteRecursively()
  }

  @Test
  fun framesOutputTheSameImagesAsTheirCanvases() {
    for (imageType in listOf(BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_USHORT_565_RGB)) {
      for (resizeScale in listOf(1.0, 0.5)) {
        val frames = RoboVideoFrames(resizeScale)
        val outputs = mutableListOf<BufferedImage>()
        frames.use {
          repeat(FRAME_COUNT) { index -> frames.add(frameCanvas(index, imageType)) }
          frames.forEachFrame { canvas, frameResizeScale ->
            outputs.add(canvas.outputImage(frameResizeScale))
          }
        }

        val expected = List(FRAME_COUNT) { index ->
          frameCanvas(index, imageType).outputImage(resizeScale)
        }
        val case = "imageType=$imageType resizeScale=$resizeScale"
        assertEquals(expected.size, outputs.size, case)
        expected.zip(outputs).forEachIndexed { index, (expectedImage, actualImage) ->
          assertEquals(expectedImage.type, actualImage.type, "$case frame $index type")
          assertEquals(expectedImage.width, actualImage.width, "$case frame $index width")
          assertEquals(expectedImage.height, actualImage.height, "$case frame $index height")
          assertContentEquals(
            expectedImage.getRGB(0, 0, expectedImage.width, expectedImage.height, null, 0, expectedImage.width),
            actualImage.getRGB(0, 0, actualImage.width, actualImage.height, null, 0, actualImage.width),
            "$case frame $index pixels",
          )
        }
      }
    }
  }

  @Test
  fun recordingEncodesTheSameBytesAsEncodingTheCanvases() {
    for (extension in listOf("png", "gif")) {
      for (resizeScale in listOf(1.0, 0.5)) {
        val file = File(tempDir, "video_$resizeScale.$extension")
        var frameIndex = 0
        recordRoboVideoToFile(
          file = file,
          videoOptions = RoboVideoOptions(fps = 10, settleTimeoutMillis = 0),
          roborazziOptions = RoborazziOptions(
            taskType = RoborazziTaskType.Record,
            recordOptions = RoborazziOptions.RecordOptions(resizeScale = resizeScale),
          ),
          clock = object : RoboVideoClock {
            override fun <T> withManualClock(body: () -> T): T = body()
            override fun advanceBy(stepMillis: Long, onAdvanceTime: (stepMillis: Long) -> Unit) {
              onAdvanceTime(stepMillis)
              frameIndex++
            }
          },
          captureFrame = { onCanvas -> onCanvas(frameCanvas(frameIndex, BufferedImage.TYPE_INT_ARGB)) },
        ) {
          delay(100L * (FRAME_COUNT - 1))
        }

        val expected = encodeDirectly(file, FRAME_COUNT, resizeScale, frameDelayMillis = 100)
        assertContentEquals(expected, file.readBytes(), "$extension resizeScale=$resizeScale")
      }
    }
  }

  @Test
  fun framesTrimmedAfterSettlingEncodeTheSameBytes() {
    // At 100fps the settle phase drops five unchanged frames, so every frame left was compressed.
    // The settle phase compares a frame's cropped image with the next frame's whole canvas, so
    // these frames fill their canvas.
    val file = File(tempDir, "settled.png")
    var frameIndex = 0
    recordRoboVideoToFile(
      file = file,
      videoOptions = RoboVideoOptions(fps = 100, settleTimeoutMillis = 1000),
      roborazziOptions = recordOptions(resizeScale = 1.0),
      clock = clockAdvancing { frameIndex++ },
      captureFrame = { onCanvas ->
        onCanvas(
          frameCanvas(frameIndex.coerceAtMost(FRAME_COUNT - 1), BufferedImage.TYPE_INT_ARGB, cropped = false)
        )
      },
    ) {
      delay(10L * (FRAME_COUNT - 1))
    }

    assertContentEquals(
      encodeDirectly(file, FRAME_COUNT, resizeScale = 1.0, frameDelayMillis = 10, cropped = false),
      file.readBytes(),
    )
  }

  @Test
  fun aFailedRecordingSavesTheFramesCapturedBeforeTheFailure() {
    val file = File(tempDir, "failed.png")
    var frameIndex = 0
    val failure = assertFailsWith<IllegalStateException> {
      recordRoboVideoToFile(
        file = file,
        videoOptions = RoboVideoOptions(fps = 10, settleTimeoutMillis = 0),
        roborazziOptions = recordOptions(resizeScale = 1.0),
        clock = clockAdvancing { frameIndex++ },
        captureFrame = { onCanvas -> onCanvas(frameCanvas(frameIndex, BufferedImage.TYPE_INT_ARGB)) },
      ) {
        delay(100L * (FRAME_COUNT - 1))
        error("block failed")
      }
    }

    assertEquals("block failed", failure.message)
    assertContentEquals(
      encodeDirectly(file, FRAME_COUNT, resizeScale = 1.0, frameDelayMillis = 100),
      file.readBytes(),
    )
  }

  @Test
  fun onAdvanceTimeReceivesEveryStepBeforeTheClockMoves() {
    val events = mutableListOf<String>()
    var frameIndex = 0
    recordRoboVideoToFile(
      file = File(tempDir, "hooked.png"),
      videoOptions = RoboVideoOptions(
        fps = 10,
        settleTimeoutMillis = 1000,
        onAdvanceTime = { stepMillis -> events += "hook $stepMillis" },
      ),
      roborazziOptions = recordOptions(resizeScale = 1.0),
      clock = object : RoboVideoClock {
        override fun <T> withManualClock(body: () -> T): T = body()
        // Like the real clocks: the hook first, then the clock moves by what is left.
        override fun advanceBy(stepMillis: Long, onAdvanceTime: (stepMillis: Long) -> Unit) {
          val remainingMillis = callOnAdvanceTime(stepMillis, onAdvanceTime, currentTimeMillis = { 0 })
          events += "clock $remainingMillis"
          frameIndex++
        }
      },
      captureFrame = { onCanvas ->
        events += "capture"
        onCanvas(frameCanvas(frameIndex.coerceAtMost(FRAME_COUNT - 1), BufferedImage.TYPE_INT_ARGB))
      },
    ) {
      // 250ms ends with a shorter 50ms step.
      delay(250)
    }

    // A frame is captured, then every step of the block and of the settle phase goes to the clock
    // together with the hook, and the next frame is captured.
    assertEquals("capture", events.last(), "events=$events")
    val steps = events.dropLast(1).chunked(3).map { (capture, hook, clock) ->
      assertEquals("capture", capture, "events=$events")
      assertEquals(hook.replace("hook", "clock"), clock, "events=$events")
      hook.removePrefix("hook ").toLong()
    }
    assertEquals(listOf(100L, 100L, 50L), steps.take(3), "events=$events")
    assertEquals(true, steps.size > 3, "the settle phase also calls the hook: events=$events")
  }

  @Test
  fun aFailingOnAdvanceTimeFailsTheRecording() {
    val failure = assertFailsWith<IllegalStateException> {
      recordRoboVideoToFile(
        file = File(tempDir, "hook-failed.png"),
        videoOptions = RoboVideoOptions(
          fps = 10,
          settleTimeoutMillis = 0,
          onAdvanceTime = { error("hook failed") },
        ),
        roborazziOptions = recordOptions(resizeScale = 1.0),
        clock = clockAdvancing {},
        captureFrame = { onCanvas -> onCanvas(frameCanvas(0, BufferedImage.TYPE_INT_ARGB)) },
      ) {
        delay(100)
      }
    }

    assertEquals("hook failed", failure.message)
  }

  private fun recordOptions(resizeScale: Double) = RoborazziOptions(
    taskType = RoborazziTaskType.Record,
    recordOptions = RoborazziOptions.RecordOptions(resizeScale = resizeScale),
  )

  private fun clockAdvancing(onAdvance: () -> Unit) = object : RoboVideoClock {
    override fun <T> withManualClock(body: () -> T): T = body()
    override fun advanceBy(stepMillis: Long, onAdvanceTime: (stepMillis: Long) -> Unit) {
      onAdvanceTime(stepMillis)
      onAdvance()
    }
  }

  /** Encodes fresh canvases of the first [frameCount] frames straight into the encoder. */
  private fun encodeDirectly(
    file: File,
    frameCount: Int,
    resizeScale: Double,
    frameDelayMillis: Long,
    cropped: Boolean = true,
  ): ByteArray = ByteArrayOutputStream().use { output ->
    val encoder = animatedImageEncoderFor(file)
    encoder.setRepeat(0)
    encoder.start(output)
    encoder.setFrameDelayMillis(frameDelayMillis)
    val canvases = List(frameCount) { frameCanvas(it, BufferedImage.TYPE_INT_ARGB, cropped) }
    encoder.setSize(
      canvases.maxOf { (it.croppedWidth * resizeScale).toInt() },
      canvases.maxOf { (it.croppedHeight * resizeScale).toInt() },
    )
    encoder.setBackground(RoboVideoOptions().backgroundColor)
    canvases.forEach { encoder.addFrame(it, resizeScale) }
    encoder.finish()
    output.toByteArray()
  }

  /**
   * A canvas whose content changes size from frame to frame and only covers part of the canvas, so
   * its output is a cropped subimage, filled with deterministic noise that does not compress away.
   */
  private fun frameCanvas(index: Int, imageType: Int, cropped: Boolean = true): AwtRoboCanvas {
    val contentWidth = 20 + index * 6
    val contentHeight = 30 - index * 2
    val random = Random(index)
    val content = BufferedImage(contentWidth, contentHeight, BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until contentHeight) {
      for (x in 0 until contentWidth) {
        content.setRGB(x, y, (0xFF shl 24) or random.nextInt(0x1000000))
      }
    }
    return AwtRoboCanvas(
      width = if (cropped) 64 else contentWidth,
      height = if (cropped) 48 else contentHeight,
      filled = !cropped,
      bufferedImageType = imageType,
    ).apply { drawImage(content) }
  }

  private companion object {
    const val FRAME_COUNT = 6
  }
}

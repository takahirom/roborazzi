package com.github.takahirom.roborazzi

import com.dropbox.differ.ImageComparator
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(InternalRoborazziApi::class, ExperimentalRoborazziApi::class)
class RoboVideoComparisonTest {
  private val tempDir: File = Files.createTempDirectory("robo-video-compare").toFile()

  @AfterTest
  fun cleanUp() {
    tempDir.deleteRecursively()
  }

  // --- Decoder ---

  @Test
  fun decodesApngFramesAndDelaysExactly() {
    val decoded = decodeAnimatedImage(encode("png", listOf(Color.RED, Color.GREEN, Color.BLUE), 40))

    assertEquals(3, decoded.frameCount)
    assertEquals(listOf(40L, 40L, 40L), decoded.frameDelaysMillis)
    assertEquals(WIDTH, decoded.width)
    assertEquals(HEIGHT, decoded.height)
    val colors = decoded.frames().asSequence().map { it.getRGB(WIDTH / 2, HEIGHT / 2) }.toList()
    assertEquals(listOf(Color.RED.rgb, Color.GREEN.rgb, Color.BLUE.rgb), colors)
  }

  @Test
  fun decodesGifFramesAndDelays() {
    val decoded = decodeAnimatedImage(encode("gif", listOf(Color.RED, Color.GREEN, Color.BLUE), 100))

    assertEquals(3, decoded.frameCount)
    assertEquals(listOf(100L, 100L, 100L), decoded.frameDelaysMillis)
    assertEquals(WIDTH, decoded.width)
    assertEquals(HEIGHT, decoded.height)
    // GIF quantizes colors, so only the dominant channel is checked.
    val colors = decoded.frames().asSequence().map { Color(it.getRGB(WIDTH / 2, HEIGHT / 2)) }.toList()
    assertTrue(colors[0].red > 200 && colors[0].green < 50, "frame 0 was ${colors[0]}")
    assertTrue(colors[1].green > 200 && colors[1].red < 50, "frame 1 was ${colors[1]}")
    assertTrue(colors[2].blue > 200 && colors[2].red < 50, "frame 2 was ${colors[2]}")
  }

  @Test
  fun framesCanBeReadAgain() {
    val decoded = decodeAnimatedImage(encode("png", listOf(Color.RED, Color.GREEN), 40))

    val first = decoded.frames().asSequence().map { it.getRGB(0, 0) }.toList()
    val second = decoded.frames().asSequence().map { it.getRGB(0, 0) }.toList()

    assertEquals(first, second)
  }

  @Test
  fun decodesStillPngAsOneFrame() {
    val output = ByteArrayOutputStream()
    ImageIO.write(solidImage(Color.RED), "png", output)

    val decoded = decodeAnimatedImage(output.toByteArray())

    assertEquals(1, decoded.frameCount)
    assertEquals(listOf(0L), decoded.frameDelaysMillis)
  }

  @Test
  fun rejectsBytesThatAreNotAnAnimatedImage() {
    val error = assertFailsWith<IllegalArgumentException> {
      decodeAnimatedImage("version https://git-lfs.github.com/spec/v1".toByteArray())
    }
    assertTrue(error.message!!.contains("LFS"), error.message)
  }

  // --- Frame comparison ---

  @Test
  fun identicalVideosAreUnchanged() {
    val comparison = compare(
      golden = listOf(Color.RED, Color.GREEN),
      actual = listOf(Color.RED, Color.GREEN),
    )

    assertFalse(comparison.isChanged)
    assertEquals(listOf(RoboVideoFrameState.Unchanged, RoboVideoFrameState.Unchanged), comparison.states())
  }

  @Test
  fun aChangedFrameIsReportedAtItsIndex() {
    val comparison = compare(
      golden = listOf(Color.RED, Color.GREEN, Color.BLUE),
      actual = listOf(Color.RED, Color.YELLOW, Color.BLUE),
    )

    assertTrue(comparison.isChanged)
    assertEquals(
      listOf(RoboVideoFrameState.Unchanged, RoboVideoFrameState.Changed, RoboVideoFrameState.Unchanged),
      comparison.states(),
    )
    assertEquals(1f, comparison.maxDiffRatio)
    // Frames are numbered from 1, like the `_compare` header.
    assertTrue(comparison.describe().contains("changed frames: #2 (40ms)"), comparison.describe())
  }

  @Test
  fun extraTrailingFramesAreChangedEvenWhenCommonFramesMatch() {
    val comparison = compare(
      golden = listOf(Color.RED, Color.GREEN),
      actual = listOf(Color.RED, Color.GREEN, Color.BLUE),
    )

    assertTrue(comparison.isChanged)
    assertEquals(
      listOf(RoboVideoFrameState.Unchanged, RoboVideoFrameState.Unchanged, RoboVideoFrameState.OnlyInActual),
      comparison.states(),
    )
    assertTrue(comparison.describe().contains("only the trailing frames differ"), comparison.describe())
  }

  @Test
  fun missingTrailingFramesAreOnlyInGolden() {
    val comparison = compare(
      golden = listOf(Color.RED, Color.GREEN, Color.BLUE),
      actual = listOf(Color.RED),
    )

    assertTrue(comparison.isChanged)
    assertEquals(RoboVideoFrameState.OnlyInGolden, comparison.frames.last().state)
  }

  @Test
  fun aDifferentFrameSizeIsChangedWithoutComparingPixels() {
    val golden = decodeAnimatedImage(encode("png", listOf(Color.RED), 40))
    val actual = decodeAnimatedImage(encode("png", listOf(Color.RED), 40, width = WIDTH + 2))

    val comparison = compareRoboVideoFrames(golden, actual, defaultComparator, defaultValidator)

    assertTrue(comparison.isSizeChanged)
    assertTrue(comparison.isChanged)
    assertEquals(RoboVideoFrameState.Changed, comparison.frames.single().state)
    assertNull(comparison.frames.single().diffRatio)
  }

  @Test
  fun aDifferentFrameDelayIsChanged() {
    val golden = decodeAnimatedImage(encode("png", listOf(Color.RED, Color.GREEN), 40))
    val actual = decodeAnimatedImage(encode("png", listOf(Color.RED, Color.GREEN), 50))

    val comparison = compareRoboVideoFrames(golden, actual, defaultComparator, defaultValidator)

    assertTrue(comparison.isDelayChanged)
    assertTrue(comparison.isChanged)
    // The pixels match, but each frame is shown for a different time, so the _compare video must
    // mark every frame as changed instead of labelling it unchanged.
    assertEquals(listOf(RoboVideoFrameState.Changed, RoboVideoFrameState.Changed), comparison.states())
    assertTrue(comparison.frames.all { it.isDelayChanged })
    assertEquals(listOf(0f, 0f), comparison.frames.map { it.diffRatio })
  }

  @Test
  fun everyFrameIsOnlyInActualWithoutAGolden() {
    val actual = decodeAnimatedImage(encode("png", listOf(Color.RED, Color.GREEN), 40))

    val comparison = compareRoboVideoFrames(null, actual, defaultComparator, defaultValidator)

    assertTrue(comparison.isChanged)
    assertEquals(listOf(RoboVideoFrameState.OnlyInActual, RoboVideoFrameState.OnlyInActual), comparison.states())
  }

  // --- _compare writer ---

  @Test
  fun writesOneComparisonFramePerFramePosition() {
    val comparison = compare(
      golden = listOf(Color.RED, Color.GREEN),
      actual = listOf(Color.RED, Color.YELLOW, Color.BLUE),
    )
    val output = ByteArrayOutputStream()

    writeRoboVideoComparison(
      comparison = comparison,
      encoder = AnimatedPngEncoder(),
      output = output,
      oneDpPx = 1f,
      comparisonStyle = RoborazziOptions.CompareOptions.ComparisonStyle.Grid(),
      backgroundColor = Color.WHITE.rgb,
    )

    val written = decodeAnimatedImage(output.toByteArray())
    assertEquals(3, written.frameCount)
    assertEquals(listOf(40L, 40L, 40L), written.frameDelaysMillis)
    // golden | diff | actual side by side, plus the header and the strip.
    assertTrue(written.width >= WIDTH * 3, "width was ${written.width}")
    assertTrue(written.height > HEIGHT, "height was ${written.height}")
  }

  // --- recordRoboVideoToFile ---

  @Test
  fun settlingWaitsForAChangeThatAppearsSeveralShortFramesLater() {
    // At 100fps (10ms steps) the UI stays unchanged for the first 40ms after the block, as a
    // Compose animation does for its first three 16ms frames, then changes once and settles.
    val colors = List(5) { Color.RED } + List(20) { Color.GREEN }
    var frameIndex = 0
    val file = File(tempDir, "video.png")
    recordRoboVideoToFile(
      file = file,
      videoOptions = RoboVideoOptions(fps = 100, settleTimeoutMillis = 1000),
      roborazziOptions = RoborazziOptions(
        taskType = RoborazziTaskType.Record,
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 1.0),
      ),
      clock = object : RoboVideoClock {
        override fun <T> withManualClock(body: () -> T): T = body()
        override fun advanceBy(stepMillis: Long, onAdvanceTime: (stepMillis: Long) -> Unit) {
          onAdvanceTime(stepMillis)
          frameIndex++
        }
      },
      captureFrame = { onCanvas ->
        onCanvas(canvasOf(colors[frameIndex.coerceAtMost(colors.lastIndex)]))
      },
      oneDpPx = 1f,
    ) {}

    val frames = decodeAnimatedImage(file.readBytes()).frames().asSequence()
      .map { Color(it.getRGB(WIDTH / 2, HEIGHT / 2)) }.toList()
    // The unchanged red frames are kept and only the frames after the last change are dropped.
    assertEquals(List(5) { Color.RED } + Color.GREEN, frames)
  }

  @Test
  fun recordReportsTheSavedVideoAsRecorded() {
    val golden = File(tempDir, "video.png")

    val result = record(golden, RoborazziTaskType.Record, listOf(Color.RED, Color.GREEN)).single()

    assertIs<CaptureResult.Recorded>(result)
    assertEquals(golden.absolutePath, result.goldenFile)
    assertTrue(golden.exists())
  }

  @Test
  fun verifyPassesWhenTheRecordingMatchesTheGolden() {
    val golden = File(tempDir, "video.png")
    record(golden, RoborazziTaskType.Record, listOf(Color.RED, Color.GREEN))
    val goldenBytes = golden.readBytes()

    val results = record(golden, RoborazziTaskType.Verify, listOf(Color.RED, Color.GREEN))

    assertIs<CaptureResult.Unchanged>(results.single())
    assertTrue(goldenBytes.contentEquals(golden.readBytes()))
    assertEquals(listOf("video.png"), tempDir.list()!!.sorted())
  }

  @Test
  fun aCustomValidatorDecidesEvenWhenTheVideoBytesAreIdentical() {
    val golden = File(tempDir, "video.png")
    record(golden, RoborazziTaskType.Record, listOf(Color.RED, Color.GREEN))

    val results = record(
      golden,
      RoborazziTaskType.Compare,
      listOf(Color.RED, Color.GREEN),
      resultValidator = { false },
    )

    assertIs<CaptureResult.Changed>(results.single())
  }

  @Test
  fun verifyFailsAndWritesCompareAndActualWhenAFrameChanged() {
    val golden = File(tempDir, "video.gif")
    record(golden, RoborazziTaskType.Record, listOf(Color.RED, Color.GREEN))
    val goldenBytes = golden.readBytes()

    assertFailsWith<AssertionError> {
      record(
        golden,
        RoborazziTaskType.Verify,
        listOf(Color.RED, Color.BLUE),
        reporter = RoborazziOptions.CaptureResultReporter.VerifyCaptureResultReporter(),
      )
    }

    assertTrue(goldenBytes.contentEquals(golden.readBytes()), "verify must not touch the golden")
    assertTrue(File(tempDir, "video_compare.gif").exists())
    assertTrue(File(tempDir, "video_actual.gif").exists())
    assertEquals(2, decodeAnimatedImage(File(tempDir, "video_actual.gif").readBytes()).frameCount)
  }

  @Test
  fun compareReportsAddedWhenTheGoldenIsMissing() {
    val golden = File(tempDir, "video.png")

    val result = record(golden, RoborazziTaskType.Compare, listOf(Color.RED)).single()

    assertIs<CaptureResult.Added>(result)
    assertFalse(golden.exists())
    assertTrue(File(tempDir, "video_compare.png").exists())
    assertTrue(File(tempDir, "video_actual.png").exists())
  }

  @Test
  fun verifyAndRecordUpdatesTheGoldenWhenChanged() {
    val golden = File(tempDir, "video.png")
    record(golden, RoborazziTaskType.Record, listOf(Color.RED))

    val result = record(golden, RoborazziTaskType.VerifyAndRecord, listOf(Color.BLUE)).single()

    assertIs<CaptureResult.Changed>(result)
    assertEquals(golden.absolutePath, result.actualFile)
    val updated = decodeAnimatedImage(golden.readBytes())
    assertEquals(Color.BLUE.rgb, updated.frames().next().getRGB(0, 0))
    assertFalse(File(tempDir, "video_actual.png").exists())
  }

  @Test
  fun nothingIsSavedWhenTheBlockFailsWhileVerifying() {
    val golden = File(tempDir, "video.png")
    record(golden, RoborazziTaskType.Record, listOf(Color.RED))
    val goldenBytes = golden.readBytes()

    assertFailsWith<IllegalStateException> {
      record(golden, RoborazziTaskType.Verify, listOf(Color.BLUE), blockError = IllegalStateException("boom"))
    }

    assertTrue(goldenBytes.contentEquals(golden.readBytes()))
    assertEquals(listOf("video.png"), tempDir.list()!!.sorted())
  }

  // --- Helpers ---

  private val defaultComparator = RoborazziOptions.CompareOptions.DefaultImageComparator
  private val defaultValidator = RoborazziOptions.CompareOptions.DefaultResultValidator

  private fun compare(golden: List<Color>, actual: List<Color>): RoboVideoComparison =
    compareRoboVideoFrames(
      golden = decodeAnimatedImage(encode("png", golden, 40)),
      actual = decodeAnimatedImage(encode("png", actual, 40)),
      imageComparator = defaultComparator,
      resultValidator = defaultValidator,
    )

  private fun RoboVideoComparison.states() = frames.map { it.state }

  /**
   * Records [colors] (one frame each, block included) with [taskType] and returns the reported
   * results. Frame 0 is captured before the block and each later frame by one delay step.
   */
  private fun record(
    file: File,
    taskType: RoborazziTaskType,
    colors: List<Color>,
    reporter: RoborazziOptions.CaptureResultReporter? = null,
    blockError: Throwable? = null,
    resultValidator: (ImageComparator.ComparisonResult) -> Boolean =
      RoborazziOptions.CompareOptions.DefaultResultValidator,
  ): List<CaptureResult> {
    val results = mutableListOf<CaptureResult>()
    val recordingReporter = object : RoborazziOptions.CaptureResultReporter {
      override fun report(captureResult: CaptureResult, roborazziTaskType: RoborazziTaskType) {
        results += captureResult
        reporter?.report(captureResult, roborazziTaskType)
      }
    }
    val videoOptions = RoboVideoOptions(fps = 25, settleTimeoutMillis = 0)
    var frameIndex = 0
    recordRoboVideoToFile(
      file = file,
      videoOptions = videoOptions,
      roborazziOptions = RoborazziOptions(
        taskType = taskType,
        reportOptions = RoborazziOptions.ReportOptions(captureResultReporter = recordingReporter),
        compareOptions = RoborazziOptions.CompareOptions(
          outputDirectoryPath = tempDir.absolutePath,
          resultValidator = resultValidator,
        ),
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 1.0),
      ),
      clock = object : RoboVideoClock {
        override fun <T> withManualClock(body: () -> T): T = body()
        override fun advanceBy(stepMillis: Long, onAdvanceTime: (stepMillis: Long) -> Unit) {
          onAdvanceTime(stepMillis)
          frameIndex++
        }
      },
      captureFrame = { onCanvas ->
        onCanvas(canvasOf(colors[frameIndex.coerceAtMost(colors.lastIndex)]))
      },
      oneDpPx = 1f,
    ) {
      if (blockError != null) throw blockError
      delay(videoOptions.frameStepMillis * (colors.size - 1))
    }
    return results
  }

  private fun encode(
    extension: String,
    colors: List<Color>,
    delayMillis: Long,
    width: Int = WIDTH,
  ): ByteArray {
    val output = ByteArrayOutputStream()
    val encoder = animatedImageEncoderFor(File("video.$extension"))
    encoder.setRepeat(0)
    encoder.start(output)
    encoder.setFrameDelayMillis(delayMillis)
    encoder.setBackground(Color.WHITE.rgb)
    encoder.setSize(width, HEIGHT)
    colors.forEach { encoder.addFrame(canvasOf(it, width), 1.0) }
    encoder.finish()
    return output.toByteArray()
  }

  private fun solidImage(color: Color, width: Int = WIDTH): BufferedImage {
    val image = BufferedImage(width, HEIGHT, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    try {
      graphics.color = color
      graphics.fillRect(0, 0, width, HEIGHT)
    } finally {
      graphics.dispose()
    }
    return image
  }

  private fun canvasOf(color: Color, width: Int = WIDTH): AwtRoboCanvas =
    AwtRoboCanvas(
      width = width,
      height = HEIGHT,
      filled = true,
      bufferedImageType = BufferedImage.TYPE_INT_ARGB,
    ).apply { drawImage(solidImage(color, width)) }

  private companion object {
    const val WIDTH = 24
    const val HEIGHT = 16
  }
}

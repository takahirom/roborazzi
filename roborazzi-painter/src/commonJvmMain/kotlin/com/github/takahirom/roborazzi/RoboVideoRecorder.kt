package com.github.takahirom.roborazzi

import com.dropbox.differ.ImageComparator
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

/**
 * Platform adapter that lets the shared recording loop drive a Compose test clock without
 * depending on a specific test harness (a JUnit4 `ComposeTestRule` on Android, `ComposeUiTest`
 * on Compose Desktop).
 */
@InternalRoborazziApi
interface RoboVideoClock {
  /**
   * Runs [body] with the Compose main clock paused (auto advance off) after the UI is idle, and
   * restores the previous clock mode and waits for idle again afterwards, even when [body] throws.
   */
  fun <T> withManualClock(body: () -> T): T

  /**
   * Advances virtual time by [stepMillis] and lets everything that depends on it run, so that the
   * next captured frame reflects the new time.
   */
  fun advanceBy(stepMillis: Long)
}

/**
 * Shared recording loop for `recordRoboVideo` / `recordScreenRoboVideo` on every platform.
 * [captureFrame] captures one frame and hands the resulting canvas to its callback.
 *
 * When the task only records, the video is written to [file]. When it compares or verifies, the
 * video is compared with the golden [file] frame by frame and the result is reported like a still
 * image: a `_compare` video and the `_actual` video are written when it changed, and a verify task
 * fails. [oneDpPx] (the size of 1dp in pixels of the encoded video) is used to draw the `_compare`
 * video like a still image's comparison; without it the simple layout is used.
 */
@OptIn(ExperimentalRoborazziApi::class)
@InternalRoborazziApi
fun recordRoboVideoToFile(
  file: File,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
  clock: RoboVideoClock,
  captureFrame: (onCanvas: (AwtRoboCanvas) -> Unit) -> Unit,
  setup: () -> Unit = {},
  oneDpPx: Float? = null,
  block: RoboVideoRecorderScope.() -> Unit,
) {
  val taskType = roborazziOptions.taskType
  val comparing = taskType.isComparing() || taskType.isVerifying()
  if (comparing) {
    // Fail before running the block, like a still image does.
    validateGoldenFileNameOrThrow(file.absolutePath)
  }
  val canvases = mutableListOf<AwtRoboCanvas>()
  val captureFrameIntoList = { captureFrame { canvas -> canvases.add(canvas) } }
  val result = runCatching {
    clock.withManualClock {
      // Runs with the clock paused and before the first frame, so what it installs (e.g. the
      // content under test) is already visible in frame 0 and its entrance animations are recorded.
      setup()
      captureFrameIntoList()
      val scope = RoboVideoRecorderScope(
        frameStepMillis = videoOptions.frameStepMillis,
        advanceClock = clock::advanceBy,
        captureFrame = captureFrameIntoList
      )
      scope.block()
      recordUntilSettled(clock, videoOptions, canvases, captureFrameIntoList)
    }
  }
  try {
    val failure = result.exceptionOrNull()
    if (failure != null && comparing) {
      // A failed recording is not a video to compare, and saving it would overwrite the golden in
      // `*AndRecord` tasks, so write nothing and surface the original failure.
      throw failure
    }
    if (failure != null) {
      // The block failed. Attempt a best-effort save so any frames captured before the failure
      // are still written, but never let a save failure mask the original one: attach it as a
      // suppressed exception and always rethrow the original first-class failure. Skip the save
      // entirely when no frame was captured (e.g. the very first capture failed) so a failed
      // recording never leaves an empty, invalid animation file behind.
      if (canvases.isNotEmpty()) {
        runCatching { saveAnimatedImage(file, canvases, videoOptions, roborazziOptions) }
          .exceptionOrNull()?.let { failure.addSuppressed(it) }
      }
      throw failure
    }
    if (!comparing) {
      // The block succeeded, so a save failure is a real failure and should surface normally.
      saveAnimatedImage(file, canvases, videoOptions, roborazziOptions)
      // Report it from here rather than from each entry point, so every API (Android, Desktop and
      // previews) keeps the video through the Gradle plugin's cleanupOldScreenshots.
      reportRecordedVideo(file.absolutePath, roborazziOptions)
      return
    }
    // Encode the actual video in the golden's format once: comparing the decoded result (instead
    // of the in-memory frames) makes a lossy GIF compare equal to a GIF golden of the same frames.
    val actualBytes = ByteArrayOutputStream().use { output ->
      encodeAnimatedImage(file, output, canvases, videoOptions, roborazziOptions)
      output.toByteArray()
    }
    // The encoded bytes are all that is compared and written from here on.
    canvases.forEach { it.release() }
    canvases.clear()
    compareRecordedVideo(
      goldenFile = file,
      actualBytes = actualBytes,
      videoOptions = videoOptions,
      roborazziOptions = roborazziOptions,
      oneDpPx = oneDpPx,
    )
  } finally {
    // Release canvases even if saving throws so failures don't leak AwtRoboCanvas instances.
    canvases.forEach { it.release() }
    canvases.clear()
  }
}

private fun recordUntilSettled(
  clock: RoboVideoClock,
  videoOptions: RoboVideoOptions,
  canvases: MutableList<AwtRoboCanvas>,
  captureFrame: () -> Unit,
) {
  var settleElapsedMillis = 0L
  // Frames captured since the UI last changed, and the virtual time they cover.
  var unchangedFrames = 0
  var unchangedMillis = 0L
  while (settleElapsedMillis < videoOptions.settleTimeoutMillis) {
    // Clamp the final step to the remaining budget (mirroring RoboVideoRecorderScope.delay) so
    // the settle phase never advances virtual time past settleTimeoutMillis.
    val stepMillis =
      minOf(videoOptions.frameStepMillis, videoOptions.settleTimeoutMillis - settleElapsedMillis)
    clock.advanceBy(stepMillis)
    captureFrame()
    settleElapsedMillis += stepMillis
    val lastCanvas = canvases.getOrNull(canvases.size - 1) ?: return
    val previousCanvas = canvases.getOrNull(canvases.size - 2) ?: return
    // Whether the UI has stopped moving is a different question from whether the video matches its
    // golden, so it ignores the user's compareOptions: loosening the comparison threshold must not
    // make recordings stop earlier and change their frame count.
    val comparisonResult: ImageComparator.ComparisonResult = previousCanvas.differ(
      lastCanvas,
      1.0,
      RoborazziOptions.CompareOptions.DefaultImageComparator
    )
    if (!RoborazziOptions.CompareOptions.DefaultResultValidator(comparisonResult)) {
      unchangedFrames = 0
      unchangedMillis = 0
      continue
    }
    unchangedFrames++
    unchangedMillis += stepMillis
    if (unchangedMillis > SETTLE_QUIET_MILLIS) {
      // The UI has settled; drop the trailing frames identical to the last changed one.
      repeat(unchangedFrames) { canvases.removeAt(canvases.size - 1).release() }
      return
    }
  }
}

/**
 * How long the UI must stay unchanged before the settle phase stops. A state change first shows up
 * three 16ms Compose frames (48ms) after it, on both Android and Desktop: one frame recomposes,
 * the next starts the animation at its initial value, and the one after draws the first changed
 * value. A frame step shorter than that (fps above 20) would otherwise stop before the animation
 * draws anything.
 */
private const val SETTLE_QUIET_MILLIS = 3 * 16L

@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
private fun saveAnimatedImage(
  file: File,
  canvases: List<AwtRoboCanvas>,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
) {
  file.parentFile?.mkdirs()
  // The encoders flush but do not close a stream passed to start(), so close it here (after
  // finish()) to avoid leaking the file handle.
  file.outputStream().use { outputStream ->
    encodeAnimatedImage(file, outputStream, canvases, videoOptions, roborazziOptions)
  }
}

/** Encodes [canvases] to [output] in the format [file]'s extension selects. */
@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
private fun encodeAnimatedImage(
  file: File,
  output: OutputStream,
  canvases: List<AwtRoboCanvas>,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
) {
  // Pick the encoder from the file extension: .gif -> GIF (256 colors), .png -> lossless APNG.
  val encoder = animatedImageEncoderFor(file)
  encoder.setRepeat(0)
  // Encoders throw on an internal failure (e.g. the GIF encoder's boolean error returns are
  // surfaced as IllegalStateException in its adapter).
  encoder.start(output)
  // Every frame is encoded with the full virtual-clock step, so recording and playback share a
  // single timeline (see RoboVideoOptions.frameStepMillis). A delay() that is not a multiple of
  // the step ends with a shorter step whose frame still plays for a full step.
  encoder.setFrameDelayMillis(videoOptions.frameStepMillis)
  if (canvases.isNotEmpty()) {
    val resizeScale = roborazziOptions.recordOptions.resizeScale
    encoder.setSize(
      canvases.maxOf { scaledDimension(it.croppedWidth, resizeScale) },
      canvases.maxOf { scaledDimension(it.croppedHeight, resizeScale) }
    )
    encoder.setBackground(videoOptions.backgroundColor)
    canvases.forEach { canvas ->
      encoder.addFrame(canvas, resizeScale)
    }
  }
  encoder.finish()
}

/**
 * Compares the encoded [actualBytes] with the golden [goldenFile] and reports the result, writing
 * the `_compare` and `_actual` videos when it changed (the actual video goes to the golden for
 * `*AndRecord` tasks), the way a still image is processed.
 */
@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
private fun compareRecordedVideo(
  goldenFile: File,
  actualBytes: ByteArray,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
  oneDpPx: Float?,
) {
  val taskType = roborazziOptions.taskType
  val compareOptions = roborazziOptions.compareOptions
  val goldenFilePath = goldenFile.absolutePath
  val goldenBytes = if (goldenFile.exists()) goldenFile.readBytes() else null
  val comparison = if (goldenBytes != null && goldenBytes.contentEquals(actualBytes)) {
    // The common case of a passing test: the same frames encode to the same bytes.
    null
  } else {
    val golden = goldenBytes?.let {
      try {
        decodeAnimatedImage(it)
      } catch (e: Exception) {
        throw IllegalStateException("Failed to read the golden video $goldenFilePath: ${e.message}", e)
      }
    }
    compareRoboVideoFrames(
      golden = golden,
      actual = decodeAnimatedImage(actualBytes),
      imageComparator = compareOptions.imageComparator,
      resultValidator = compareOptions.resultValidator,
    )
  }
  val result = if (comparison == null || !comparison.isChanged) {
    roborazziReportLog("${goldenFile.name} The video is unchanged")
    CaptureResult.Unchanged(
      goldenFile = goldenFilePath,
      timestampNs = System.nanoTime(),
      contextData = roborazziOptions.contextData,
    )
  } else {
    roborazziReportLog("${goldenFile.name} The video is changed\n${comparison.describe()}")
    val compareFilePath = resolveComparisonImagePath(
      compareOutputDirectoryPath = compareOptions.outputDirectoryPath,
      goldenFilePath = goldenFilePath,
      suffix = "_compare",
    )
    val compareFile = File(compareFilePath)
    compareFile.parentFile?.mkdirs()
    // Written before the golden may be overwritten below; it is drawn from the golden bytes read
    // above, not from the file.
    compareFile.outputStream().use { output ->
      writeRoboVideoComparison(
        comparison = comparison,
        encoder = animatedImageEncoderFor(compareFile),
        output = output,
        oneDpPx = oneDpPx,
        comparisonStyle = compareOptions.comparisonStyle,
        backgroundColor = videoOptions.backgroundColor,
      )
    }
    val actualFilePath = if (taskType.isRecording()) {
      goldenFilePath
    } else {
      resolveComparisonImagePath(
        compareOutputDirectoryPath = compareOptions.outputDirectoryPath,
        goldenFilePath = goldenFilePath,
        suffix = "_actual",
      )
    }
    File(actualFilePath).apply { parentFile?.mkdirs() }.writeBytes(actualBytes)
    if (goldenBytes != null) {
      CaptureResult.Changed(
        compareFile = compareFilePath,
        actualFile = actualFilePath,
        goldenFile = goldenFilePath,
        timestampNs = System.nanoTime(),
        diffPercentage = comparison.maxDiffRatio,
        aiAssertionResults = null,
        contextData = roborazziOptions.contextData,
      )
    } else {
      CaptureResult.Added(
        compareFile = compareFilePath,
        actualFile = actualFilePath,
        goldenFile = goldenFilePath,
        timestampNs = System.nanoTime(),
        aiAssertionResults = null,
        contextData = roborazziOptions.contextData,
      )
    }
  }
  roborazziOptions.reportOptions.captureResultReporter.report(
    captureResult = result,
    roborazziTaskType = taskType,
  )
}

/**
 * Scales a frame dimension by [resizeScale] for the fixed recording viewport.
 *
 * Roborazzi crops each frame to its content, so frames of a video that changes size have
 * different dimensions. The maximum scaled dimension across all frames pins a constant viewport
 * filled with the background color; the encoder composites every frame onto it (anchored
 * top-left) so all encoded frames have identical dimensions and leave no undefined area that
 * decoders would otherwise render as black margins. The result is coerced to at least 1 (matching
 * the truncation in [AwtRoboCanvas]'s scaling) so a tiny frame with a small [resizeScale] never
 * yields a zero-sized, invalid viewport.
 */
private fun scaledDimension(value: Int, resizeScale: Double): Int =
  (if (resizeScale == 1.0) value else (value * resizeScale).toInt()).coerceAtLeast(1)

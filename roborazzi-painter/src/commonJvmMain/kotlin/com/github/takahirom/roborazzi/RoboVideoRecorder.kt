package com.github.takahirom.roborazzi

import com.dropbox.differ.ImageComparator
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

/**
 * Platform adapter that lets the shared recording loop drive a clock without depending on a
 * specific test harness (a `ComposeTestRule`, a `ComposeUiTest`, or Robolectric's main Looper when
 * there is no Compose test environment).
 */
@InternalRoborazziApi
interface RoboVideoClock {
  /**
   * Runs [body] with the clock paused, so that time moves only in [advanceBy], and restores the
   * previous clock mode afterwards, even when [body] throws. A Compose test clock also waits for
   * idle before and after.
   */
  fun <T> withManualClock(body: () -> T): T

  /**
   * Calls [onAdvanceTime] with [stepMillis], then advances virtual time and lets everything that
   * depends on it run, so that the next captured frame reflects the new time. When [onAdvanceTime]
   * can move this clock itself (the Compose main clock when the hook advances the scheduler behind
   * it), advance only by the rest of the step, so the step is not applied twice; see
   * [callOnAdvanceTime].
   */
  fun advanceBy(stepMillis: Long, onAdvanceTime: (stepMillis: Long) -> Unit)

  /**
   * The number of UI frames that have run so far, or null if they follow the time, one each 16ms
   * like those of a Compose test clock.
   *
   * The settle phase stops when the UI stays unchanged for more than three of them. A state change
   * first shows up three frames after it, on both Android and Desktop: one frame recomposes, the
   * next starts the animation at its initial value, and the one after draws the first changed
   * value. A frame step shorter than that (fps above 20) would otherwise stop before the animation
   * draws anything.
   */
  val framesRun: Long? get() = null
}

/**
 * Calls [onAdvanceTime] with [stepMillis] and returns how much of the step is left for the clock
 * to advance: the step minus what [onAdvanceTime] already advanced the clock that
 * [currentTimeMillis] reads. A hook may advance the scheduler behind the Compose main clock, and
 * advancing the clock by the whole step again would apply the step twice. The same goes for a hook
 * that idles the main Looper of a recording without a Compose test environment; the time is then
 * right, but frames due while the hook idles can run late, so the docs say not to do it.
 */
@InternalRoborazziApi
fun callOnAdvanceTime(
  stepMillis: Long,
  onAdvanceTime: (stepMillis: Long) -> Unit,
  currentTimeMillis: () -> Long,
): Long {
  val timeBefore = currentTimeMillis()
  onAdvanceTime(stepMillis)
  val advancedByHook = currentTimeMillis() - timeBefore
  check(advancedByHook in 0..stepMillis) {
    "onAdvanceTime advanced the recording's clock by ${advancedByHook}ms, but the step was " +
      "${stepMillis}ms. Advance the clocks in onAdvanceTime by at most the step it receives."
  }
  return stepMillis - advancedByHook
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
  val frames = RoboVideoFrames(roborazziOptions.recordOptions.resizeScale)
  val captureFrameIntoList = { captureFrame { canvas -> frames.add(canvas) } }
  val result = runCatching {
    clock.withManualClock {
      // Runs with the clock paused and before the first frame, so the entrance animations of the
      // content it installs are recorded. Frame 0 is captured right after it without a clock step,
      // so only its synchronous work (e.g. the first composition of setContent) is sure to be in
      // frame 0; a state it changes may show only from frame 1 (on Android it does).
      setup()
      captureFrameIntoList()
      val scope = RoboVideoRecorderScope(
        frameStepMillis = videoOptions.frameStepMillis,
        advanceClock = { stepMillis -> clock.advanceBy(stepMillis, videoOptions.onAdvanceTime) },
        captureFrame = captureFrameIntoList
      )
      scope.block()
      recordUntilSettled(clock, videoOptions, frames, captureFrameIntoList)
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
      if (frames.isNotEmpty()) {
        runCatching { saveAnimatedImage(file, frames, videoOptions, roborazziOptions) }
          .exceptionOrNull()?.let { failure.addSuppressed(it) }
      }
      throw failure
    }
    if (!comparing) {
      // The block succeeded, so a save failure is a real failure and should surface normally.
      saveAnimatedImage(file, frames, videoOptions, roborazziOptions)
      // Report it from here rather than from each entry point, so every API (Android, Desktop and
      // previews) keeps the video through the Gradle plugin's cleanupOldScreenshots.
      reportRecordedVideo(file.absolutePath, roborazziOptions)
      return
    }
    // Encode the actual video in the golden's format once: comparing the decoded result (instead
    // of the in-memory frames) makes a lossy GIF compare equal to a GIF golden of the same frames.
    val actualBytes = ByteArrayOutputStream().use { output ->
      encodeAnimatedImage(file, output, frames, videoOptions, roborazziOptions)
      output.toByteArray()
    }
    // The encoded bytes are all that is compared and written from here on.
    frames.close()
    compareRecordedVideo(
      goldenFile = file,
      actualBytes = actualBytes,
      videoOptions = videoOptions,
      roborazziOptions = roborazziOptions,
      oneDpPx = oneDpPx,
    )
  } finally {
    // Release canvases even if saving throws so failures don't leak AwtRoboCanvas instances.
    frames.close()
  }
}

/** See [RoboVideoClock.framesRun]. */
private const val FRAMES_UNTIL_FIRST_CHANGE = 3
private const val COMPOSE_TEST_FRAME_MILLIS = 16L

private fun recordUntilSettled(
  clock: RoboVideoClock,
  videoOptions: RoboVideoOptions,
  frames: RoboVideoFrames,
  captureFrame: () -> Unit,
) {
  var settleElapsedMillis = 0L
  // Frames captured since the UI last changed, and the virtual time they cover.
  var unchangedFrames = 0
  var unchangedMillis = 0L
  var framesRunAtLastChange = clock.framesRun
  while (settleElapsedMillis < videoOptions.settleTimeoutMillis) {
    // Clamp the final step to the remaining budget (mirroring RoboVideoRecorderScope.delay) so
    // the settle phase never advances virtual time past settleTimeoutMillis.
    val stepMillis =
      minOf(videoOptions.frameStepMillis, videoOptions.settleTimeoutMillis - settleElapsedMillis)
    clock.advanceBy(stepMillis, videoOptions.onAdvanceTime)
    captureFrame()
    settleElapsedMillis += stepMillis
    val lastCanvas = frames.recentCanvas(0) ?: return
    val previousCanvas = frames.recentCanvas(1) ?: return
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
      framesRunAtLastChange = clock.framesRun
      continue
    }
    unchangedFrames++
    unchangedMillis += stepMillis
    val framesRun = clock.framesRun
    val settled = if (framesRun != null && framesRunAtLastChange != null) {
      framesRun - framesRunAtLastChange > FRAMES_UNTIL_FIRST_CHANGE
    } else {
      unchangedMillis > FRAMES_UNTIL_FIRST_CHANGE * COMPOSE_TEST_FRAME_MILLIS
    }
    if (settled) {
      // The UI has settled; drop the trailing frames identical to the last changed one.
      repeat(unchangedFrames) { frames.removeLast() }
      return
    }
  }
}

@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
private fun saveAnimatedImage(
  file: File,
  frames: RoboVideoFrames,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
) {
  file.parentFile?.mkdirs()
  // The encoders flush but do not close a stream passed to start(), so close it here (after
  // finish()) to avoid leaking the file handle.
  file.outputStream().use { outputStream ->
    encodeAnimatedImage(file, outputStream, frames, videoOptions, roborazziOptions)
  }
}

/** Encodes [frames] to [output] in the format [file]'s extension selects. */
@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
private fun encodeAnimatedImage(
  file: File,
  output: OutputStream,
  frames: RoboVideoFrames,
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
  if (frames.isNotEmpty()) {
    val resizeScale = roborazziOptions.recordOptions.resizeScale
    encoder.setSize(
      frames.maxCroppedWidth { scaledDimension(it, resizeScale) },
      frames.maxCroppedHeight { scaledDimension(it, resizeScale) }
    )
    encoder.setBackground(videoOptions.backgroundColor)
    frames.forEachFrame { canvas, frameResizeScale ->
      encoder.addFrame(canvas, frameResizeScale)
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
  val golden = goldenBytes?.let {
    try {
      decodeAnimatedImage(it)
    } catch (e: Exception) {
      throw IllegalStateException("Failed to read the golden video $goldenFilePath: ${e.message}", e)
    }
  }
  // Frames are compared even when the bytes are identical, so a custom resultValidator decides
  // every frame, as it does for a still image. Identical frames skip the pixel comparison.
  val comparison = compareRoboVideoFrames(
    golden = golden,
    actual = decodeAnimatedImage(actualBytes),
    imageComparator = compareOptions.imageComparator,
    resultValidator = compareOptions.resultValidator,
  )
  val result = if (!comparison.isChanged) {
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

package com.github.takahirom.roborazzi

import kotlin.math.roundToLong

// One instance, so options without a hook are equal however they were created.
private val NoOnAdvanceTime: (stepMillis: Long) -> Unit = {}

/**
 * Options for [recordRoboVideo].
 *
 * @param fps Frames per second of the recorded video. The frame step is 1000 / fps rounded to
 * whole milliseconds ([frameStepMillis]); both the virtual-clock advance per recorded frame and
 * the frame delay encoded in the output are that step, so recording and playback share a single
 * timeline (except a shorter last step of [RoboVideoRecorderScope.delay], see there). Note that GIF stores delays in centiseconds, so a step that is not a multiple
 * of 10 ms (e.g. fps = 60 -> 17 ms) is rounded by the GIF format itself; prefer fps values whose
 * step is a multiple of 10 ms (e.g. 10, 20, 25, 50) for exact GIF timing. APNG encodes the step
 * exactly.
 * @param settleTimeoutMillis After [block] finishes, recording continues until the UI stops
 * changing, up to this amount of additional virtual time. This allows capturing animations
 * that are still running when the block ends.
 * @param backgroundColor ARGB color (for example `0xFFFFFFFF.toInt()` for opaque white) used to fill the fixed
 * recording viewport. Because Roborazzi crops each frame to its content, frames of a video
 * that changes size have different dimensions; every frame is composited (anchored at the
 * top-left) onto a viewport of the maximum frame size filled with this color, so the output has
 * uniform dimensions with no undefined (black) margins. Defaults to white.
 * @param onAdvanceTime Called with the step each time the recording is about to advance virtual
 * time, in [RoboVideoRecorderScope.delay] and while waiting for the UI to settle. That
 * includes settling steps whose frames are then dropped from the video, but not the few frames
 * that lay out the first image. Use it to advance clocks the recording does not know about by the same amount, such as the `TestCoroutineScheduler` of your app's coroutines, so
 * that work your app schedules with `delay` keeps up with the recorded UI. If the hook advances
 * the scheduler that drives the Compose main clock (for example because your Compose rule was
 * created with that dispatcher), the recording advances the main clock only by the rest of the
 * step. Don't idle the main Looper or call `waitForIdle` in it. It is also better not to move the
 * main Looper's clock in it: without a Compose test environment only one UI frame then runs per
 * step, so animations start late. An exception thrown from it fails the recording.
 */
@ExperimentalRoborazziApi
@Poko
class RoboVideoOptions(
  val fps: Int = 10,
  val settleTimeoutMillis: Long = 3_000,
  val backgroundColor: Int = 0xFFFFFFFF.toInt(),
  val onAdvanceTime: (stepMillis: Long) -> Unit = NoOnAdvanceTime,
) {
  init {
    require(fps in 1..100) { "fps must be in 1..100 but was $fps" }
    require(settleTimeoutMillis >= 0) {
      "settleTimeoutMillis must be >= 0 but was $settleTimeoutMillis"
    }
  }

  // Binary-compatibility bridges for callers compiled against 1.81.0, where this was a data
  // class. New options are added as constructor parameters, so copy() and componentN() are not
  // part of the source API.
  @Deprecated("Binary compatibility only", level = DeprecationLevel.HIDDEN)
  constructor(
    fps: Int = 10,
    settleTimeoutMillis: Long = 3_000,
    backgroundColor: Int = 0xFFFFFFFF.toInt(),
  ) : this(
    fps = fps,
    settleTimeoutMillis = settleTimeoutMillis,
    backgroundColor = backgroundColor,
    onAdvanceTime = NoOnAdvanceTime,
  )

  @Deprecated("Binary compatibility only", level = DeprecationLevel.HIDDEN)
  operator fun component1(): Int = fps

  @Deprecated("Binary compatibility only", level = DeprecationLevel.HIDDEN)
  operator fun component2(): Long = settleTimeoutMillis

  @Deprecated("Binary compatibility only", level = DeprecationLevel.HIDDEN)
  operator fun component3(): Int = backgroundColor

  @Deprecated("Binary compatibility only", level = DeprecationLevel.HIDDEN)
  fun copy(
    fps: Int = this.fps,
    settleTimeoutMillis: Long = this.settleTimeoutMillis,
    backgroundColor: Int = this.backgroundColor,
  ): RoboVideoOptions = RoboVideoOptions(
    fps = fps,
    settleTimeoutMillis = settleTimeoutMillis,
    backgroundColor = backgroundColor,
    onAdvanceTime = onAdvanceTime,
  )

  /**
   * Virtual time advanced per recorded frame: 1000 / [fps] rounded to whole milliseconds (at
   * least 1). This is the single source of truth for timing -- the encoded frame delay is this
   * value, so the output plays back at the same speed the frames were captured.
   */
  @InternalRoborazziApi
  val frameStepMillis: Long get() = (1_000.0 / fps).roundToLong().coerceAtLeast(1)

  /**
   * [durationMillis] rounded up to a whole number of [frameStepMillis]. Recording for this long
   * makes every step a full step, so each frame is played back for as long as it covered in
   * virtual time, and the last frame is taken at or after [durationMillis].
   */
  @InternalRoborazziApi
  fun durationInWholeFramesMillis(durationMillis: Long): Long {
    require(durationMillis > 0) { "durationMillis must be > 0 but was $durationMillis" }
    val step = frameStepMillis
    return (durationMillis + step - 1) / step * step
  }
}

/**
 * Receiver scope of the `recordRoboVideo` block. Interactions performed in the block run
 * with virtual time paused; call [delay] to advance virtual time while recording
 * frames, similar to how a user would watch the UI evolve.
 */
@ExperimentalRoborazziApi
class RoboVideoRecorderScope @InternalRoborazziApi constructor(
  private val frameStepMillis: Long,
  /** Advances virtual time by the given step and lets the UI reflect it. */
  private val advanceClock: (stepMillis: Long) -> Unit,
  private val captureFrame: () -> Unit,
) {
  /**
   * Advances virtual time by [durationMillis], capturing a frame every 1000 / fps milliseconds.
   * This does not sleep; it steps the Compose main clock like
   * [androidx.compose.ui.test.MainTestClock.advanceTimeBy], or only the Robolectric main Looper in
   * a recording without a Compose test environment.
   *
   * When [durationMillis] is not a multiple of the frame step, the last step is shorter, but its
   * frame still plays back for a full step, so that part of the video plays slower. Delay by
   * multiples of 1000 / fps (for example 300ms at fps 10) to keep playback even.
   */
  fun delay(durationMillis: Long) {
    var remainingMillis = durationMillis
    while (remainingMillis > 0) {
      val stepMillis = minOf(frameStepMillis, remainingMillis)
      advanceClock(stepMillis)
      captureFrame()
      remainingMillis -= stepMillis
    }
  }
}

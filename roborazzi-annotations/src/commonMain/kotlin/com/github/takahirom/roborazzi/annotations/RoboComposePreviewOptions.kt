package com.github.takahirom.roborazzi.annotations

/** [RoboComposePreviewOptions.renderScale] value meaning "use the scale configured in Gradle". */
const val INHERIT_RENDER_SCALE: Double = -1.0

/**
 * Annotation for the @Preview composable function.
 * To use this annotation, you must include the roborazzi-compose-preview-scanner-support library.
 */
@Target(AnnotationTarget.FUNCTION)
annotation class RoboComposePreviewOptions(
  val manualClockOptions: Array<ManualClockOptions> = arrayOf(),
  /**
   * Rendering scale for this preview only, overriding the Gradle-level `renderScale`.
   * Defaults to [INHERIT_RENDER_SCALE], which keeps the configured value.
   *
   * A value below 1.0 renders this preview at a lower density, which saves rendering time and
   * file size at the cost of fidelity. Only the rendering shrinks, not the per-preview setup, so
   * scaling down a large preview is worth far more than scaling down a small component, which is
   * what makes this per-preview override useful. See the `renderScale` property of the Gradle
   * extension `generateComposePreviewRobolectricTests` for what the scale changes and what it
   * does not.
   *
   * Android previews only: `renderScale` is not supported for Compose Desktop previews.
   */
  val renderScale: Double = INHERIT_RENDER_SCALE,
  /**
   * Records this preview as an animated image instead of a screenshot.
   *
   * Like a screenshot, the video is recorded in record mode and compared with its golden video
   * frame by frame in compare and verify mode. A preview with videos takes no screenshot unless
   * you also set [manualClockOptions], which applies only to its screenshots: each video is a
   * separate output that always starts at 0ms.
   * Every element produces one video: the first is named `<preview name>_video`, and the next
   * ones `<preview name>_video_2`, `<preview name>_video_3`, ..., like repeated
   * `captureRoboImage()` calls.
   */
  val videoOptions: Array<PreviewVideoOptions> = arrayOf(),
) {

}


// TODO -> maybe add also parameter for ignoreFrames, as used in mainClock.advanceTime()
// TODO -> Docu: mention about the 16ms frame in Android
annotation class ManualClockOptions(
  val advanceTimeMillis: Long = 0L
)

/** Output format of a [PreviewVideoOptions] recording. */
enum class PreviewVideoFormat(val extension: String) {
  /** An animated GIF (256 colors). */
  GIF("gif"),

  /** A lossless, full-color animated PNG. */
  APNG("png"),
}

/**
 * Records a video of a preview, see [RoboComposePreviewOptions.videoOptions].
 *
 * The preview is composed with the clock paused, so its entrance animations are recorded from the
 * first frame. Only the preview itself is recorded, like its still screenshot.
 */
annotation class PreviewVideoOptions(
  /**
   * Length of the recording in virtual time. It is rounded up to a whole number of frame steps
   * (1000 / [fps] ms), so the last frame is a full step like the others. For example, 1000ms at
   * fps 30 (33ms steps) records 1023ms. 1000ms at fps 10, 20, 25 or 50 is kept as is.
   */
  val durationMillis: Long = 1000L,
  /**
   * Frames per second, 1 to 100. With [PreviewVideoFormat.GIF], delays are stored in 10ms steps,
   * so prefer 10, 20, 25 or 50.
   */
  val fps: Int = 10,
  /**
   * Output format. Defaults to [PreviewVideoFormat.APNG], which is lossless, so verifying the video
   * flags only the pixels that really changed. Use [PreviewVideoFormat.GIF] for smaller files.
   */
  val format: PreviewVideoFormat = PreviewVideoFormat.APNG,
)

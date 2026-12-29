package com.github.takahirom.roborazzi

/**
 * Captures the screenshot next to a legend of the elements a screen reader focuses, in its
 * traversal order: label, role, state, value and text field properties of each element.
 *
 * The legend is rendered into the image, so it is recorded and verified like any other
 * screenshot, and a changed label, role, state or order shows up as a golden diff.
 *
 * Android only: it reads [android.view.accessibility.AccessibilityNodeInfo] and the Compose
 * semantics tree under Robolectric.
 */
@ExperimentalRoborazziApi
fun RoborazziOptions.CaptureType.Companion.AccessibilityLegend(): RoborazziOptions.CaptureType =
  AccessibilityLegendCaptureType(failOnNoLabel = false)

/**
 * Captures the same image as [AccessibilityLegend]. If [failOnNoLabel] is true, the test also fails
 * when the legend has a `⚠ NO LABEL`. If it is false, a `⚠ NO LABEL` does not fail the test.
 *
 * The image is recorded or compared first, so the numbers in the error can be found in it.
 *
 * If [failOnNoLabel] is true, only captures of a single image are supported, not GIFs, videos or
 * captures of the images of a block.
 *
 * It fails only when Roborazzi records, compares or verifies. A plain `test` run without a Roborazzi
 * task captures nothing, so it does not fail.
 */
@ExperimentalRoborazziApi
fun RoborazziOptions.CaptureType.Companion.AccessibilityLegend(
  failOnNoLabel: Boolean,
): RoborazziOptions.CaptureType = AccessibilityLegendCaptureType(failOnNoLabel)

internal data class AccessibilityLegendCaptureType(
  val failOnNoLabel: Boolean,
) : RoborazziOptions.CaptureType {
  override fun shouldTakeScreenshot(): Boolean = true
}

/**
 * Frames are saved after all of them are captured, so failing at a frame would lose the images the
 * error is about.
 */
internal fun RoborazziOptions.requireNoFailOnNoLabelForFrames() {
  require((captureType as? AccessibilityLegendCaptureType)?.failOnNoLabel != true) {
    "AccessibilityLegend(failOnNoLabel = true) supports only captures of a single image. " +
      "Use captureRoboImage() without a block, or AccessibilityLegend()."
  }
}

package com.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.annotations.ManualClockOptions
import com.github.takahirom.roborazzi.annotations.PreviewVideoFormat
import com.github.takahirom.roborazzi.annotations.PreviewVideoOptions
import com.github.takahirom.roborazzi.annotations.RoboComposePreviewOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

@OptIn(ExperimentalRoborazziApi::class)
class PreviewVideoVariationsTest {
  private object Annotated {
    @RoboComposePreviewOptions
    fun none() {}

    @RoboComposePreviewOptions(videoOptions = [PreviewVideoOptions(durationMillis = 500)])
    fun oneVideo() {}

    @RoboComposePreviewOptions(
      videoOptions = [
        PreviewVideoOptions(),
        PreviewVideoOptions(format = PreviewVideoFormat.APNG),
        PreviewVideoOptions(fps = 20),
      ]
    )
    fun threeVideos() {}

    @RoboComposePreviewOptions(
      manualClockOptions = [ManualClockOptions(advanceTimeMillis = 100)],
      videoOptions = [PreviewVideoOptions()]
    )
    fun videoWithManualClock() {}

    @RoboComposePreviewOptions(videoOptions = [PreviewVideoOptions(durationMillis = 0)])
    fun zeroDuration() {}

    @RoboComposePreviewOptions(videoOptions = [PreviewVideoOptions(fps = 101)])
    fun tooHighFps() {}

  }

  private fun options(name: String) =
    Annotated::class.java.getDeclaredMethod(name).getAnnotation(RoboComposePreviewOptions::class.java)!!

  private fun rejection(name: String): String? =
    assertThrows(IllegalArgumentException::class.java) {
      options(name).variations("Foo.bar")
    }.message

  @Test
  fun withoutVideoThereIsOnlyTheScreenshot() {
    val variations = options("none").variations()
    assertEquals(1, variations.size)
    assertNull(variations.single().videoOptions)
    assertEquals("", variations.single().nameWithPrefix())
  }

  @Test
  fun aVideoReplacesTheScreenshot() {
    val variation = options("oneVideo").variations().single()
    assertEquals(500L, variation.videoOptions!!.durationMillis)
    assertEquals("_video", variation.nameWithPrefix())
  }

  @Test
  fun videosAreLosslessApngByDefault() {
    // Preview videos are verified against goldens, and GIF palettes shift unchanged edges.
    assertEquals(
      PreviewVideoFormat.APNG,
      options("oneVideo").variations().single().videoOptions!!.format,
    )
  }

  @Test
  fun videosAfterTheFirstAreNumberedLikeRepeatedCaptures() {
    assertEquals(
      listOf("_video", "_video_2", "_video_3"),
      options("threeVideos").variations().map { it.nameWithPrefix() }
    )
  }

  @Test
  fun manualClockScreenshotsAreTakenNextToAVideo() {
    val variations = options("videoWithManualClock").variations()
    assertEquals(listOf("_TIME_100ms", "_video"), variations.map { it.nameWithPrefix() })
    assertEquals(100L, variations[0].manualClockOptions!!.advanceTimeMillis)
    assertNull(variations[1].manualClockOptions)
  }

  @Test
  fun fpsAboveTheVideoLimitIsRejectedWithThePreviewName() {
    assertEquals(
      "Foo.bar: PreviewVideoOptions needs durationMillis > 0 and fps in 1..100 " +
        "(durationMillis=1000, fps=101).",
      rejection("tooHighFps")
    )
  }

  @Test
  fun nonPositiveDurationIsRejected() {
    assertThrows(IllegalArgumentException::class.java) { options("zeroDuration").variations() }
  }
}

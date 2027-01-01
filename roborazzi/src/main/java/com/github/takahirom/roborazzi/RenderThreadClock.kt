package com.github.takahirom.roborazzi

import android.os.Build
import android.view.View

/**
 * Makes HWUI's RenderThread animations (such as ripples) follow Robolectric's clock during one
 * video recording, through [RoboVideoHardwareRendererShadow]. Recordings that don't draw through
 * the RenderThread (legacy graphics, SDK < 29, software screenshots, dumps without a screenshot, or
 * not on Robolectric) use [None] and behave as before.
 */
internal sealed interface RenderThreadClock {
  fun start()

  /** [capturedViews] are the Views that the frame just captured can show. */
  fun checkFrame(capturedViews: () -> List<View>)
  fun stop()

  object None : RenderThreadClock {
    override fun start() = Unit
    override fun checkFrame(capturedViews: () -> List<View>) = Unit
    override fun stop() = Unit
  }

  private object RobolectricVsync : RenderThreadClock {
    override fun start() = RoboVideoHardwareRendererShadow.startRecording()
    override fun checkFrame(capturedViews: () -> List<View>) =
      RoboVideoHardwareRendererShadow.checkRecordedFrame { capturedViews() }
    override fun stop() = RoboVideoHardwareRendererShadow.stopRecording()
  }

  companion object {
    @OptIn(InternalRoborazziApi::class)
    fun forThisRecording(roborazziOptions: RoborazziOptions): RenderThreadClock {
      // A dump without a screenshot draws no pixels of the UI, so RenderThread time is not in it.
      if (!roborazziOptions.captureType.shouldTakeScreenshot()) return None
      // The shadow refers to Robolectric classes, so check Robolectric before touching it.
      if (Build.FINGERPRINT != "robolectric") return None
      return if (RoboVideoHardwareRendererShadow.isNeededForRecording()) RobolectricVsync else None
    }
  }
}

internal fun windowRoots(): List<View> = fetchRobolectricWindowRoots().map { it.decorView }

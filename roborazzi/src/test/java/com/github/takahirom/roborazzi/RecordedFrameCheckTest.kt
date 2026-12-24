package com.github.takahirom.roborazzi

import android.app.Activity
import android.os.Looper
import android.view.SurfaceView
import android.view.View
import android.widget.PopupWindow
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The check that a recording drawn with HWUI went through Roborazzi's HardwareRenderer shadow, in
 * the state it is for: the recording is active, and no frame has reached the shadow. A real
 * recording always reaches it, so this calls the check directly.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RecordedFrameCheckTest {
  @After
  fun stop() = RoboVideoHardwareRendererShadow.stopRecording()

  private fun check(vararg views: View) =
    RoboVideoHardwareRendererShadow.checkRecordedFrame { views.toList() }

  private fun assertRejected(vararg views: View) {
    val error = assertThrows(IllegalStateException::class.java) { check(*views) }
    assertTrue(error.message, error.message!!.contains("no frame drawn during the recording"))
  }

  private fun withPopup(block: (inActivity: View, inPopup: View, surface: SurfaceView) -> Unit) =
    Robolectric.buildActivity(Activity::class.java).use { controller ->
      val activity = controller.setup().get()
      val inActivity = View(activity).also(activity::setContentView)
      val inPopup = View(activity)
      val surface = SurfaceView(activity)
      shadowOf(Looper.getMainLooper()).idle()
      PopupWindow(inPopup, 50, 50).showAtLocation(inActivity, 0, 0, 0)
      PopupWindow(surface, 50, 50).showAtLocation(inActivity, 0, 0, 0)
      shadowOf(Looper.getMainLooper()).idle()
      RoboVideoHardwareRendererShadow.startRecording()
      block(inActivity, inPopup, surface)
    }

  @Test
  fun aViewInAWindowIsRejected() = withPopup { inActivity, _, _ -> assertRejected(inActivity) }

  @Test
  fun aViewInAPopupWindowIsDrawnInSoftwareAndAccepted() = withPopup { _, inPopup, _ -> check(inPopup) }

  @Test
  fun aSurfaceViewInAPopupWindowIsRejected() = withPopup { _, _, surface -> assertRejected(surface) }

  @Test
  fun aPopupWindowDoesNotHideAWindowBehindIt() = withPopup { inActivity, inPopup, _ ->
    assertRejected(inPopup.rootView, inActivity.rootView)
  }
}

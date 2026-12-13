package com.github.takahirom.roborazzi.sample

import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper

/** EXP: does the spy change LooperMode.RUNNING tests, alone or after a recording in the same JVM? */
@OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.NexusOne)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class RunningExpTest {
  private val out get() = System.getProperty("exp.out")
  private fun opts() = RoborazziOptions(taskType = RoborazziTaskType.Record)

  /** Runs first when exp.runAfterRec: draws frames inside a recording window in PAUSED mode. */
  @Test
  @LooperMode(LooperMode.Mode.PAUSED)
  fun a_recordInPaused() {
    if (!java.lang.Boolean.getBoolean("exp.runAfterRec")) return
    ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
      lateinit var b: Button
      sc.onActivity { b = Button(it).apply { text = "rec" }; it.setContentView(b) }
      SpyVsyncHardwareRenderer.startRecording()
      try {
        repeat(5) { i ->
          sc.onActivity { b.isPressed = i % 2 == 0 }
          ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
          b.captureRoboImage("$out/rec_$i.png", opts())
        }
        SpyVsyncHardwareRenderer.checkRecording()
      } finally {
        SpyVsyncHardwareRenderer.stopRecording()
      }
    }
  }

  /** LooperMode comes from -Drobolectric.looperMode (RUNNING exists only on Robolectric master). */
  @Test
  fun b_rippleInRunning() {
    java.io.File("$out/mode.txt").writeText(ShadowLooper.looperMode().toString())
    ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
      lateinit var b: Button
      sc.onActivity {
        b = Button(it).apply { text = "running" }
        it.setContentView(FrameLayout(it).apply { addView(b, FrameLayout.LayoutParams(600, 200)) })
      }
      Thread.sleep(300)
      b.captureRoboImage("$out/run_idle.png", opts())
      sc.onActivity { b.drawableHotspotChanged(300f, 100f); b.isPressed = true }
      Thread.sleep(40)
      b.captureRoboImage("$out/run_p040.png", opts())
      Thread.sleep(300)
      b.captureRoboImage("$out/run_p340.png", opts())
      sc.onActivity { b.isPressed = false }
      Thread.sleep(1500)
      b.captureRoboImage("$out/run_released.png", opts())
    }
  }
}

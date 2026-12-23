package com.github.takahirom.roborazzi.sample

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.NoComposeTestEnvironment
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.recordRoboVideo
import com.github.takahirom.roborazzi.recordScreenRoboVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer

/** Records videos where Compose is not on the classpath. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoComposeVideoTest {
  @get:Rule
  val folder = TemporaryFolder()

  private val record = RoborazziOptions(taskType = RoborazziTaskType.Record)

  private fun recordFade(recordVideo: (View, File, samples: MutableList<Float>) -> Unit) {
    assertThrows(ClassNotFoundException::class.java) {
      Class.forName("androidx.compose.ui.platform.ViewRootForTest")
    }
    ActivityScenario.launch(MainActivity::class.java).use { scenario ->
      lateinit var view: View
      scenario.onActivity { view = it.findViewById(android.R.id.content) }
      val file = File(folder.root, "video.png")
      val samples = mutableListOf<Float>()
      recordVideo(view, file, samples)
      // 500ms at 10 fps after the first frame, and no two frames of a fade are the same.
      val frames = apngFrames(file)
      assertTrue("${frames.size}", frames.size >= 6)
      assertEquals(frames.size, frames.distinct().size)
      assertTrue("$samples", samples.zipWithNext().all { (before, after) -> after < before })
      assertEquals(0f, view.alpha)
    }
  }

  /** The compressed pixels of each frame. */
  private fun apngFrames(file: File): List<List<Byte>> {
    val bytes = file.readBytes()
    val frames = mutableListOf<List<Byte>>()
    var offset = 8 // PNG signature
    while (offset + 8 <= bytes.size) {
      val length = ByteBuffer.wrap(bytes, offset, 4).int
      val data = bytes.slice(offset + 8 until offset + 8 + length)
      when (String(bytes, offset + 4, 4, Charsets.US_ASCII)) {
        "fcTL" -> frames += emptyList<Byte>()
        "IDAT" -> frames[frames.lastIndex] = frames.last() + data
        "fdAT" -> frames[frames.lastIndex] = frames.last() + data.drop(4) // sequence number
      }
      offset += 12 + length // length, type, data, CRC
    }
    return frames
  }

  @Test
  fun screen() = recordFade { view, file, samples ->
    recordScreenRoboVideo(NoComposeTestEnvironment, file, roborazziOptions = record) {
      view.animate().alpha(0f).setDuration(500)
      repeat(4) { delay(100); samples += view.alpha }
    }
  }

  @Test
  fun view() = recordFade { view, file, samples ->
    view.recordRoboVideo(NoComposeTestEnvironment, file, roborazziOptions = record) {
      view.animate().alpha(0f).setDuration(500)
      repeat(4) { delay(100); samples += view.alpha }
    }
  }
}

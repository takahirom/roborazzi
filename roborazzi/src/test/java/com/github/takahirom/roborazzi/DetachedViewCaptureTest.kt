package com.github.takahirom.roborazzi

import android.app.Activity
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetachedViewCaptureTest {
  @get:Rule
  val temporaryFolder = TemporaryFolder()

  @Test
  fun returnsTheViewToItsPlaceAmongItsSiblings() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val first = View(activity).apply { minimumWidth = 10; minimumHeight = 10 }
    val second = View(activity)
    val parent = FrameLayout(activity).apply { addView(first); addView(second) }

    first.captureRoboImage(temporaryFolder.newFile("first.png"), RoborazziOptions(taskType = RoborazziTaskType.Record))

    assertEquals(listOf(first, second), List(parent.childCount, parent::getChildAt))
  }
}

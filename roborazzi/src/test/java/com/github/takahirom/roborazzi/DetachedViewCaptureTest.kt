package com.github.takahirom.roborazzi

import android.app.Activity
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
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

  @Test
  fun returnsTheViewWhenItsParentLostChildrenMeanwhile() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val parent = FrameLayout(activity)
    val first = View(activity)
    val second = object : View(activity) {
      override fun onDraw(canvas: Canvas) = parent.removeView(first)
    }.apply { minimumWidth = 10; minimumHeight = 10 }
    parent.addView(first)
    parent.addView(second)

    second.captureRoboImage(temporaryFolder.newFile("second.png"), RoborazziOptions(taskType = RoborazziTaskType.Record))

    assertEquals(listOf(second), List(parent.childCount, parent::getChildAt))
  }

  @Test
  fun returnsTheViewWhenItCannotBeShown() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val view = object : View(activity) {
      override fun onAttachedToWindow() = error("cannot be shown")
    }
    val parent = FrameLayout(activity).apply { addView(view) }

    val thrown = assertThrows(IllegalStateException::class.java) {
      view.captureRoboImage(temporaryFolder.newFile("view.png"), RoborazziOptions(taskType = RoborazziTaskType.Record))
    }

    assertEquals("cannot be shown", thrown.message)
    assertEquals(listOf(view), List(parent.childCount, parent::getChildAt))
  }

  @Test
  fun keepsTheLayoutParamsOfAViewWithoutAParent() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val params = FrameLayout.LayoutParams(20, 30)
    val view = View(activity).apply { minimumWidth = 10; minimumHeight = 10; layoutParams = params }

    view.captureRoboImage(temporaryFolder.newFile("view.png"), RoborazziOptions(taskType = RoborazziTaskType.Record))

    assertSame(params, view.layoutParams)
  }
}

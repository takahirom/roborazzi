package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class AccessibilityLegendBadgeTopsTest {
  @Test
  fun numbersStayNextToTheirElementsWhenTheBottomOneIsReadFirst() {
    val card = Rect(0, 340, 300, 390)
    val title = Rect(0, 10, 100, 30)
    val firstRow = Rect(0, 30, 300, 90)
    val secondRow = Rect(0, 90, 300, 150)

    val tops = badgeTops(
      listOf(card, title, firstRow, secondRow), badgeHeight = 15, gap = 2, height = 400,
    )

    assertEquals(listOf(340, 10, 30, 90), tops)
  }

  @Test
  fun numbersOfElementsAtTheSameTopAreInReadingOrder() {
    val card = Rect(0, 100, 300, 200)
    val title = Rect(0, 100, 100, 130)

    val tops = badgeTops(listOf(card, title), badgeHeight = 15, gap = 2, height = 400)

    assertEquals(listOf(100, 117), tops)
  }

  @Test
  fun numberOfAnElementThatStartsAboveTheImageIsAtItsTop() {
    val tops = badgeTops(listOf(Rect(0, -50, 300, 50)), badgeHeight = 15, gap = 2, height = 400)

    assertEquals(listOf(0), tops)
  }
}

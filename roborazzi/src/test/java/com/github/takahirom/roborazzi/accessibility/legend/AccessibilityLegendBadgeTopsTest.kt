package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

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

  @Test
  fun numbersOfElementsThatStartAboveTheImageAreInReadingOrder() {
    val tops = badgeTops(
      listOf(Rect(0, -10, 300, 50), Rect(0, -50, 300, 50)), badgeHeight = 15, gap = 2, height = 400,
    )

    assertEquals(listOf(0, 17), tops)
  }

  @Test
  fun numbersMoveUpWhenThereIsNoRoomBelow() {
    val title = Rect(0, 10, 100, 30)
    val tabs = List(5) { Rect(it * 60, 344, it * 60 + 60, 400) }

    val tops = badgeTops(listOf(title) + tabs, badgeHeight = 15, gap = 2, height = 400)

    assertEquals(listOf(10, 317, 334, 351, 368, 385), tops)
  }

  @Test
  fun lowestNumbersAreLeftOutWhenTheImageIsTooSmallForAll() {
    val frames = listOf(Rect(0, 30, 300, 40), Rect(0, 0, 300, 10), Rect(0, 10, 300, 20))

    val tops = badgeTops(frames, badgeHeight = 15, gap = 2, height = 40)

    assertEquals(listOf(null, 0, 17), tops)
  }

  @Test
  fun allNumbersAreInTheImageWithoutOverlapWhenThereIsRoom() {
    val random = Random(0)
    repeat(1000) {
      val height = random.nextInt(15, 400)
      val frames = List(random.nextInt(1, (height + 2) / 17 + 1)) {
        val top = random.nextInt(-50, height)
        Rect(0, top, 300, top + 50)
      }

      val tops = badgeTops(frames, badgeHeight = 15, gap = 2, height = height)

      val message = "height $height, tops ${frames.map { it.top }} -> $tops"
      val sorted = tops.map { checkNotNull(it) { message } }.sorted()
      assertTrue(message, sorted.first() >= 0 && sorted.last() + 15 <= height)
      assertTrue(message, sorted.zipWithNext().all { (upper, lower) -> lower - upper >= 17 })
    }
  }
}

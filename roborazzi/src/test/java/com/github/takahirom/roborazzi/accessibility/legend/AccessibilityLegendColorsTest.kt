package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class AccessibilityLegendColorsTest {
  private fun labeled(label: String) =
    AccessibilityLegendEntry(line = "\"$label\" · Button", details = emptyList(), bounds = Rect())

  private fun unlabeled() = AccessibilityLegendEntry(
    line = "⚠ NO LABEL · clickable",
    details = emptyList(),
    bounds = Rect(),
    problem = true,
  )

  private fun hexColors(elements: List<AccessibilityLegendEntry>) =
    elementColors(elements).map { "%06X".format(it and 0xFFFFFF) }

  @Test
  fun elementsWithoutALabelGetDifferentColors() {
    val colors = elementColors(List(8) { unlabeled() } + labeled("Play") + labeled("Share"))

    assertEquals(10, colors.toSet().size)
  }

  /** Recorded images depend on these colors, also when there are more elements than colors. */
  @Test
  fun elementsWithALabelKeepTheirColors() {
    val labels = List(20) { labeled("Item $it") }
    val expected = listOf(
      "F4511E", "5E35B1", "7CB342", "00ACC1", "546E7A",
      "D81B60", "C0CA33", "3949AB", "6D4C41", "00897B",
      "039BE5", "AD1457", "1E88E5", "43A047", "8E24AA",
      "FB8C00", "8E24AA", "43A047", "1E88E5", "AD1457",
    )

    assertEquals(expected, hexColors(labels))
    assertEquals(expected, hexColors(labels.flatMap { listOf(unlabeled(), it) }).chunked(2) { it[1] })
  }

  @Test
  fun colorsAreReusedEvenlyWhenThereAreMoreElementsThanColors() {
    val colors = elementColors(List(32) { unlabeled() })

    assertEquals(List(16) { 2 }, colors.groupingBy { it }.eachCount().values.toList())
    assertEquals(16, colors.take(16).toSet().size)
  }
}

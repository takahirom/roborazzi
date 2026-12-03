@file:OptIn(InternalRoborazziApi::class)

package com.github.takahirom.roborazzi.sample.a11ylegend

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoboComponent
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.accessibility.legend.accessibilityLegendOffscreenNodeInfoComparison
import com.github.takahirom.roborazzi.accessibility.legend.accessibilityLegendTraversalOrderMismatches
import com.github.takahirom.roborazzi.accessibility.legend.accessibilityLegendUncoveredNodeMismatches
import com.github.takahirom.roborazzi.fetchRobolectricWindowRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Compose gives no node info for a node scrolled out of view, so the legend builds it by calling
 * the private method of Compose that fills the node info of a node in view. For each Compose node
 * in view of each [A11yLegendPattern], checks that the node info built that way gives the TalkBack
 * rules the same facts as the node info Compose gives a screen reader, so a node is read the same
 * whether it is in view or not, and a change of that method in Compose is caught.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel4, sdk = [35])
class A11yLegendOffscreenNodeInfoTest(
  private val patternId: String,
  @Suppress("unused") private val fileName: String,
) {
  @get:Rule
  val composeRule = createEmptyComposeRule()

  @Test
  fun offscreenNodeInfoFollowsCompose() {
    val comparison = onPatternScreen(::accessibilityLegendOffscreenNodeInfoComparison)
    // A pattern of Views may have no Compose nodes, but one of Compose has some to compare.
    if (a11yLegendPattern(patternId) is A11yLegendPattern.Compose) {
      assertTrue("No Compose node compared", comparison.compared > 0)
    }
    assertEquals("Facts that differ, Compose != built", "", comparison.mismatches.joinToString("\n"))
  }

  @Test
  fun traversalOrderFollowsCompose() {
    assertEquals("Orders that differ", "", onPatternScreen(::accessibilityLegendTraversalOrderMismatches).joinToString("\n"))
  }

  @Test
  fun uncoveredNodesFollowCompose() {
    assertEquals("Nodes that differ", "", onPatternScreen(::accessibilityLegendUncoveredNodeMismatches).joinToString("\n"))
  }

  private fun <T> onPatternScreen(block: (RoboComponent.Screen) -> T): T {
    val intent = Intent(
      ApplicationProvider.getApplicationContext(),
      A11yLegendPatternActivity::class.java,
    ).putExtra(A11yLegendPatternActivity.EXTRA_PATTERN, patternId)
    return ActivityScenario.launch<A11yLegendPatternActivity>(intent).use {
      composeRule.waitForIdle()
      block(
        RoboComponent.Screen(
          rootsOrderByDepth = fetchRobolectricWindowRoots(),
          roborazziOptions = RoborazziOptions(),
        )
      )
    }
  }

  companion object {
    @JvmStatic
    @ParameterizedRobolectricTestRunner.Parameters(name = "{1}")
    fun patterns() = a11yLegendPatterns.map { arrayOf<Any>(it.id, it.fileName) }
  }
}

@file:JvmName("AccessibilityLegendParityChecks")

package com.github.takahirom.roborazzi.accessibility.legend

import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoboComponent

// The checks of the parts of the legend ported from Compose against what Compose gives screen
// readers. The tests of the sample module run them on the recorded patterns.

/** See [traversalOrderMismatches]. */
@InternalRoborazziApi
fun accessibilityLegendTraversalOrderMismatches(rootComponent: RoboComponent.Screen): List<String> =
  traversalOrderMismatches(rootComponent)

/** See [offscreenNodeInfoComparison]. */
@InternalRoborazziApi
fun accessibilityLegendOffscreenNodeInfoComparison(
  rootComponent: RoboComponent.Screen,
): AccessibilityLegendOffscreenNodeInfoComparison = offscreenNodeInfoComparison(rootComponent)

/** See [uncoveredNodeMismatches]. */
@InternalRoborazziApi
fun accessibilityLegendUncoveredNodeMismatches(rootComponent: RoboComponent.Screen): List<String> =
  uncoveredNodeMismatches(rootComponent)

/**
 * The Compose nodes in view that [offscreenNodeInfoComparison] compared, and for each one where the
 * facts the TalkBack rules read differ between the node info Compose gives a screen reader and the
 * one [composeNodeInfo] builds, the facts that differ. [uncoveredNodeMismatches] compares which
 * nodes get node info.
 */
@InternalRoborazziApi
class AccessibilityLegendOffscreenNodeInfoComparison internal constructor(
  val compared: Int,
  val mismatches: List<String>,
)

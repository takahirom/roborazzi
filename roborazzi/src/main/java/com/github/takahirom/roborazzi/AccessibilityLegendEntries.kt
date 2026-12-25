package com.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.accessibility.legend.collectAccessibilityLegendEntries

/** The legend of [rootComponent] as text, one numbered element per line. */
@InternalRoborazziApi
fun accessibilityLegendText(rootComponent: RoboComponent): String {
  val entries = collectAccessibilityLegendEntries(rootComponent)
  val elements = entries.filter { it.container == null }.mapIndexed { index, entry ->
    (listOf("${index + 1}. ${entry.line}") + entry.details.map { "   $it" }).joinToString("\n")
  }
  val containers = entries.mapNotNull { it.container }.map { "[$it]" }
  return (elements + containers).joinToString("\n")
}

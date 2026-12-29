package com.github.takahirom.roborazzi.accessibility.legend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityLegendComposeInternalsTest {
  @Suppress("unused", "FunctionName")
  private class Node {
    fun `isTransparent$ui_release`() = true
  }

  @Test
  fun findsAnInternalGetterWhateverItsModuleName() {
    assertEquals(true, internalGetter(Node::class.java, "isTransparent", "1.8.3").invoke(Node()))
  }

  @Test
  fun failsForAMissingInternalGetter() {
    val failure = assertThrows(IllegalStateException::class.java) {
      internalGetter(Node::class.java, "isGone", "1.15.0")
    }
    assertEquals(
      "AccessibilityLegend can't read Node.isGone from Compose UI 1.15.0, so the legend could be " +
        "wrong. This is a limitation of Roborazzi, not a problem in your app. Please update " +
        "Roborazzi, or report it at https://github.com/takahirom/roborazzi/issues if the latest " +
        "version fails too.",
      failure.message,
    )
  }

  @Test
  fun aHiddenParentHidesMergedChildrenOnlyIfComposeHasTheField() {
    assertTrue(hiddenParentHidesMergedChildren(hasField = true, composeUiVersion = "1.13.0"))
    assertTrue(hiddenParentHidesMergedChildren(hasField = true, composeUiVersion = null))
    assertFalse(hiddenParentHidesMergedChildren(hasField = false, composeUiVersion = "1.8.3"))
    assertFalse(hiddenParentHidesMergedChildren(hasField = false, composeUiVersion = "1.12.0-rc01"))
  }

  @Test
  fun failsIfTheFieldIsMissingInAComposeVersionThatShouldHaveIt() {
    listOf("1.13.0", "1.14.0-alpha03", "2.0.0", "", null).forEach { version ->
      assertThrows(version, IllegalStateException::class.java) {
        hiddenParentHidesMergedChildren(hasField = false, composeUiVersion = version)
      }
    }
  }
}

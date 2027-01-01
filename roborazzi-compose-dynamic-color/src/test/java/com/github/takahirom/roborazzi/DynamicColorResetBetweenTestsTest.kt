package com.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.dynamiccolor.DynamicColorRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Callers of applySetup() or configured() get no cleanup, so the colors must still be cleared
 * when the test ends. Both tests share one sandbox, so the second sees what the first left.
 */
@RunWith(RobolectricTestRunner::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@Config(sdk = [33])
class DynamicColorResetBetweenTestsTest {
  @Test fun a_leaveSeedColorSet() {
    DynamicColorRegistry.setSeedColor(0xFF8B4E3C.toInt())
    assertTrue(DynamicColorRegistry.isActive())
  }

  @Test fun b_registryWasResetAfterPreviousTest() {
    assertFalse(DynamicColorRegistry.isActive())
  }
}

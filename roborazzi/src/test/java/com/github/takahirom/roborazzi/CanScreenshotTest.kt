package com.github.takahirom.roborazzi

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * An Android runtime is detected by its VM name, so these tests set it under Robolectric's native
 * graphics, which alone would let [canScreenshot] return true.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CanScreenshotTest {
  private val vmName: String? = System.getProperty("java.vm.name")
  private val instrumentation = InstrumentationRegistry.getInstrumentation()
  private val arguments: Bundle = InstrumentationRegistry.getArguments()

  @Before
  fun setUp() {
    System.setProperty("java.vm.name", "Dalvik")
  }

  @After
  fun tearDown() {
    if (vmName == null) System.clearProperty("java.vm.name") else System.setProperty("java.vm.name", vmName)
    InstrumentationRegistry.registerInstance(instrumentation, arguments)
  }

  @Test
  fun anAndroidRuntimeCannotScreenshotWhileTheExperimentalSupportIsOff() {
    InstrumentationRegistry.registerInstance(instrumentation, Bundle())

    assertFalse(canScreenshot())
  }

  @Test
  fun anAndroidRuntimeCanScreenshotWhileTheExperimentalSupportIsOn() {
    InstrumentationRegistry.registerInstance(
      instrumentation,
      Bundle().apply { putString(ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "true") },
    )

    assertTrue(canScreenshot())
  }
}

package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.DefaultFileNameGenerator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StackTraceTestMethodLoadingTest {

  private class TrackingClassLoader(parent: ClassLoader) : ClassLoader(parent) {
    fun isInitiatingLoaderOf(name: String): Boolean = findLoadedClass(name) != null
  }

  class TestClassOnStack {
    @Test
    fun testMethod() = Unit
  }

  @Test
  fun findingTheTestMethodDoesNotRecordTheLoaderAsTheTestClassInitiatingLoader() {
    val name = TestClassOnStack::class.java.name
    val loader = TrackingClassLoader(checkNotNull(TestClassOnStack::class.java.classLoader))

    val isTestMethod = DefaultFileNameGenerator.isTestMethod(
      StackTraceElement(name, "testMethod", null, 0),
      loader,
    )

    assertTrue(isTestMethod)
    // Class.forName records the loader as an initiating loader, binding the test class to it for good.
    assertFalse(loader.isInitiatingLoaderOf(name))
  }
}

class TestThreadNameTest {
  @Test
  fun findsTheTestMethodOnTheThreadThatRunsInstrumentationTests() {
    assertTrue(DefaultFileNameGenerator.isTestThreadName("Instr: androidx.test.runner.AndroidJUnitRunner"))
  }

  @Test
  fun findsTheTestMethodOnRobolectricAndGradleThreads() {
    assertTrue(DefaultFileNameGenerator.isTestThreadName("SDK 35 Main Thread"))
    assertTrue(DefaultFileNameGenerator.isTestThreadName("Test worker"))
  }

  @Test
  fun findsTheTestMethodOnTheMainThreadThatRunsAUiThreadTest() {
    assertTrue(DefaultFileNameGenerator.isTestThreadName("main"))
  }

  @Test
  fun skipsOtherThreads() {
    assertFalse(DefaultFileNameGenerator.isTestThreadName("RenderThread"))
  }
}

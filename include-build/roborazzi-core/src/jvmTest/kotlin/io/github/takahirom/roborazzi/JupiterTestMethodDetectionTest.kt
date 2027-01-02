package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.DefaultFileNameGenerator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.TestInfo
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/**
 * Default file naming finds the test method on the stack trace, so it must recognize the
 * shapes JUnit Jupiter runs, not only public no-argument methods annotated with @Test.
 */
class JupiterTestMethodDetectionTest {

  @Suppress("unused")
  open class JupiterTests {
    @org.junit.jupiter.api.Test
    fun publicTest() = Unit

    @org.junit.jupiter.api.Test
    fun withTestInfo(testInfo: TestInfo) = Unit

    @RepeatedTest(2)
    fun repeated() = Unit

    @ParameterizedTest
    @ValueSource(ints = [1, 2])
    fun parameterized(value: Int) = Unit

    // Jupiter runs non-private methods; Java test methods are usually package-private.
    @org.junit.jupiter.api.Test
    protected fun nonPublic() = Unit

    fun helper() = Unit

    fun helperWithParameter(value: Int) = Unit
  }

  @Test
  fun jupiterTestIsFound() = assertTestMethod("publicTest")

  @Test
  fun jupiterTestWithParameterIsFound() = assertTestMethod("withTestInfo")

  @Test
  fun repeatedTestIsFound() = assertTestMethod("repeated")

  @Test
  fun parameterizedTestIsFound() = assertTestMethod("parameterized")

  @Test
  fun nonPublicJupiterTestIsFound() = assertTestMethod("nonPublic")

  @Test
  fun methodsWithoutTestAnnotationAreNotFound() {
    assertFalse(isTestMethod("helper"))
    assertFalse(isTestMethod("helperWithParameter"))
  }

  private fun assertTestMethod(methodName: String) {
    assertTrue("$methodName should be detected as a test method", isTestMethod(methodName))
  }

  private fun isTestMethod(methodName: String): Boolean =
    DefaultFileNameGenerator.isTestMethod(
      StackTraceElement(JupiterTests::class.java.name, methodName, null, 0)
    )
}

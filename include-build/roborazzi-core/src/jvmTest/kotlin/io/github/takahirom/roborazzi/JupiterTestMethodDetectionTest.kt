package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.DefaultFileNameGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

  @Suppress("unused", "UNUSED_PARAMETER")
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

    @Test
    fun checkout() = Unit

    // A helper overloaded with a parameterized test of the same name.
    fun render() = Unit

    @ParameterizedTest
    @ValueSource(strings = ["light", "dark"])
    fun render(theme: String) = Unit
  }

  @Test
  fun jupiterTestIsFound() = assertFound("publicTest")

  @Test
  fun jupiterTestWithParameterIsFound() = assertFound("withTestInfo")

  @Test
  fun repeatedTestIsFound() = assertFound("repeated")

  @Test
  fun parameterizedTestIsFound() = assertFound("parameterized")

  @Test
  fun nonPublicJupiterTestIsFound() = assertFound("nonPublic")

  @Test
  fun methodsWithoutTestAnnotationAreNotFound() {
    assertNull(findTestMethodFrame("helper"))
    assertNull(findTestMethodFrame("helperWithParameter"))
  }

  /**
   * A frame that was found before Jupiter's other test shapes were supported wins over them, so
   * the file name does not change: here the caller of the overloaded helper is the test.
   */
  @Test
  fun testFoundBeforeWinsOverHelperOverloadedWithParameterizedTest() {
    assertEquals("checkout", findTestMethodFrame("render", "checkout")?.methodName)
  }

  /**
   * A helper that shares its name with a @ParameterizedTest may be what is on the stack, so a
   * caller that is certainly a test wins over it.
   */
  @Test
  fun unambiguousJupiterTestWinsOverHelperOverloadedWithParameterizedTest() {
    assertEquals("withTestInfo", findTestMethodFrame("render", "withTestInfo")?.methodName)
  }

  /** With nothing better on the stack, the name shared with a @ParameterizedTest is still used. */
  @Test
  fun overloadedParameterizedTestIsFoundWhenNothingElseIs() = assertFound("render")

  private fun assertFound(methodName: String) {
    assertEquals(methodName, findTestMethodFrame(methodName)?.methodName)
  }

  /** [methodNames] are the stack frames, innermost first. */
  private fun findTestMethodFrame(vararg methodNames: String): StackTraceElement? =
    DefaultFileNameGenerator.findTestMethodFrame(
      methodNames.map { StackTraceElement(JupiterTests::class.java.name, it, null, 0) }
    )
}

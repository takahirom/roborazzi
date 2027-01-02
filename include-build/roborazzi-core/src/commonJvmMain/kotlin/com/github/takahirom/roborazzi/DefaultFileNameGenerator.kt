package com.github.takahirom.roborazzi

import org.junit.Test
import org.junit.runner.Description
import java.io.File


object DefaultFileNameGenerator {
  enum class DefaultNamingStrategy(val optionName: String) {
    TestPackageAndClassAndMethod("testPackageAndClassAndMethod"),
    EscapedTestPackageAndClassAndMethod("escapedTestPackageAndClassAndMethod"),
    TestClassAndMethod("testClassAndMethod"),
    TestPackageDirAndClassAndMethod("testPackageDirAndClassAndMethod"),
    TestNestedPackageDirAndClassAndMethod("testNestedPackageDirAndClassAndMethod");

    @ExperimentalRoborazziApi
    fun generateOutputName(className: String, methodName: String?): String {
      return when (this) {
        TestPackageAndClassAndMethod -> "$className.$methodName"
        EscapedTestPackageAndClassAndMethod -> className.replace(
          ".",
          "_"
        ) + "." + methodName

        TestClassAndMethod -> className.substringAfterLast(".") + "." + methodName

        // Goldens are shared across OSes, so the path separator is always a
        // literal '/' rather than File.separator (Windows JVM handles '/' fine).
        TestPackageDirAndClassAndMethod -> {
          val packageName = className.substringBeforeLast(".", "")
          val simpleName = className.substringAfterLast(".")
          if (packageName.isEmpty()) {
            "$simpleName.$methodName"
          } else {
            "$packageName/$simpleName.$methodName"
          }
        }

        TestNestedPackageDirAndClassAndMethod ->
          className.replace(".", "/") + "." + methodName
      }
    }

    companion object {
      fun fromOptionName(optionName: String): DefaultNamingStrategy {
        return values().firstOrNull { it.optionName == optionName } ?: TestPackageAndClassAndMethod
      }
    }
  }

  private val testNameToTakenCount = mutableMapOf<String, Int>()
  private val defaultNamingStrategy by lazy {
    roborazziDefaultNamingStrategy()
  }

  @InternalRoborazziApi
  fun generateFilePath(extension: String = provideRoborazziContext().imageExtension): String {
    val roborazziContext = provideRoborazziContext()
    val fileCreator = roborazziContext.fileProvider
    val description = roborazziContext.description
    if (fileCreator != null && description != null) {
      return fileCreator(
        description,
        File(roborazziContext.outputDirectory),
        extension
      ).absolutePath
    }
    return when (roborazziRecordFilePathStrategy()) {
      RoborazziRecordFilePathStrategy.RelativePathFromCurrentDirectory -> {
        val dir = roborazziContext.outputDirectory
        "$dir/${generateCountableOutputNameWithStacktrace()}.$extension"
      }

      RoborazziRecordFilePathStrategy.RelativePathFromRoborazziContextOutputDirectory -> {
        // The directory is specified by [fileWithRecordFilePathStrategy(filePath)]
        "${generateCountableOutputNameWithStacktrace()}.$extension"
      }
    }
  }

  val jupiterTestAnnotationOrNull = try {
    Class.forName("org.junit.jupiter.api.Test") as Class<Annotation>
  } catch (e: ClassNotFoundException) {
    null
  }

  private fun generateCountableOutputNameWithStacktrace(): String {
    val testName =
      generateOutputNameWithStackTrace()

    return countableOutputName(testName)
  }

  internal fun generateOutputNameWithStackTrace(): String {
    // Find test method name
    val allStackTraces = Thread.getAllStackTraces()
    val filteredTracces = allStackTraces
      // The Thread Name is come from here
      // https://github.com/robolectric/robolectric/blob/40832ada4a0651ecbb0151ebed2c99e9d1d71032/robolectric/src/main/java/org/robolectric/internal/AndroidSandbox.java#L67
      .filterKeys {
        it.name.contains("Main Thread")
          || it.name.contains("Test worker")
      }
    val traceElements = filteredTracces
      .flatMap { it.value.toList() }
    val stackTraceElement = findTestMethodFrame(traceElements)
      ?: throw IllegalArgumentException("Roborazzi can't find method of test. Please specify file name or use Rule")
    val testName =
      defaultNamingStrategy.generateOutputName(stackTraceElement.className, stackTraceElement.methodName)
    return testName
  }

  private fun countableOutputName(testName: String): String {
    val count = testNameToTakenCount.getOrPut(testName) { 1 }
    testNameToTakenCount[testName] = count + 1
    return if (count == 1) {
      testName
    } else {
      testName + "_$count"
    }
  }

  @ExperimentalRoborazziApi
  fun generateCountableOutputNameWithDescription(description: Description): String {
    val testName = generateOutputNameWithDescription(description)
    return countableOutputName(testName)
  }

  internal fun generateOutputNameWithDescription(description: Description): String {
    val className = description.className
    val methodName = description.methodName
    val testName = defaultNamingStrategy.generateOutputName(className, methodName)
    return testName
  }

  @InternalRoborazziApi
  fun reset() {
    testNameToTakenCount.clear()
  }

  /**
   * Finds the stack frame of the test method.
   *
   * Frames that [isTestMethod] accepts are looked for first, so every test that was found before
   * keeps its file name and pays no extra cost. Only when none is found are the other JUnit
   * Jupiter test methods looked for (see [findJUnitPlatformTestMethodFrame]).
   *
   * A frame names the class that declares the method, so a test inherited from a base class gets
   * the base class's name in every subclass, as JUnit 4 tests already do. Such tests need an
   * explicit file path that includes the concrete class.
   */
  internal fun findTestMethodFrame(
    frames: List<StackTraceElement>,
    classLoader: ClassLoader = checkNotNull(DefaultFileNameGenerator::class.java.classLoader),
  ): StackTraceElement? =
    frames.firstOrNull { isTestMethod(it, classLoader) }
      ?: findJUnitPlatformTestMethodFrame(frames, classLoader)

  /**
   * A frame whose name is shared by a test method and a helper overload may be the helper, so a
   * frame whose every same-named method is a test wins over it, even if the ambiguous one is
   * nearer the top of the stack.
   */
  private fun findJUnitPlatformTestMethodFrame(
    frames: List<StackTraceElement>,
    classLoader: ClassLoader,
  ): StackTraceElement? {
    var firstAmbiguous: StackTraceElement? = null
    for (frame in frames) {
      when (jUnitPlatformTestMethodMatch(frame, classLoader)) {
        JUnitPlatformTestMethodMatch.Unambiguous -> return frame
        JUnitPlatformTestMethodMatch.Ambiguous -> if (firstAmbiguous == null) firstAmbiguous = frame
        JUnitPlatformTestMethodMatch.None -> Unit
      }
    }
    return firstAmbiguous
  }

  private enum class JUnitPlatformTestMethodMatch {
    /** No method with the frame's name is a test. */
    None,
    /** Every method with the frame's name is a test. */
    Unambiguous,
    /** Some methods with the frame's name are tests, and some are not. */
    Ambiguous,
  }

  internal fun isTestMethod(
    element: StackTraceElement,
    classLoader: ClassLoader = checkNotNull(DefaultFileNameGenerator::class.java.classLoader),
  ): Boolean {
    return try {
      val method = classLoader.loadClass(element.className).getMethod(element.methodName)
      method
        .getAnnotation(Test::class.java) != null ||
        (jupiterTestAnnotationOrNull != null && (method
          .getAnnotation(jupiterTestAnnotationOrNull) as? Annotation) != null)
    } catch (e: NoClassDefFoundError) {
      false
    } catch (e: Exception) {
      false
    }
  }

  /**
   * Whether [element] is in a method that JUnit Jupiter runs as a test, including the ones that
   * [isTestMethod] does not accept: methods with parameters (@ParameterizedTest, TestInfo),
   * @RepeatedTest and other @TestTemplate tests, and non-public methods. The stack trace has no
   * parameter types, so the method is matched by name.
   */
  private fun jUnitPlatformTestMethodMatch(
    element: StackTraceElement,
    classLoader: ClassLoader,
  ): JUnitPlatformTestMethodMatch {
    return try {
      val sameName = classLoader.loadClass(element.className).declaredMethods
        .filter { it.name == element.methodName }
      val testCount = sameName.count { method ->
        method.annotations.any { annotation ->
          isJUnitPlatformTestable(annotation.annotationClass.java, mutableSetOf())
        }
      }
      when (testCount) {
        0 -> JUnitPlatformTestMethodMatch.None
        sameName.size -> JUnitPlatformTestMethodMatch.Unambiguous
        else -> JUnitPlatformTestMethodMatch.Ambiguous
      }
    } catch (e: NoClassDefFoundError) {
      JUnitPlatformTestMethodMatch.None
    } catch (e: Exception) {
      JUnitPlatformTestMethodMatch.None
    }
  }

  /**
   * Whether [type] is, directly or through meta-annotations, annotated with JUnit Platform's
   * @Testable. This covers Jupiter's @Test, @TestTemplate, @TestFactory, and the ones built on
   * them such as @RepeatedTest and @ParameterizedTest. The name is compared because JUnit
   * Platform may not be on the classpath.
   *
   * A @TestFactory method is found only while it is on the stack. The DynamicTest executables it
   * returns run after it has returned, so a capture inside one needs an explicit file path.
   */
  private fun isJUnitPlatformTestable(
    type: Class<out Annotation>,
    visited: MutableSet<Class<out Annotation>>,
  ): Boolean {
    // Annotations such as @Retention annotate themselves, so stop at types already seen.
    if (!visited.add(type)) return false
    if (type.name == "org.junit.platform.commons.annotation.Testable") return true
    return type.annotations.any { isJUnitPlatformTestable(it.annotationClass.java, visited) }
  }
}

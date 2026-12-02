package io.github.takahirom.roborazzi

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.File

/**
 * Integration tests for the roborazzi-junit-platform-reporting module: a wrapping
 * TestEngine (`roborazzi-vintage`) that publishes Roborazzi's captured images via
 * JUnit Platform's `EngineExecutionListener.fileEntryPublished()`, which Gradle 9.4+
 * attaches to its test report.
 *
 * Run with:
 * ./gradlew roborazzi-gradle-plugin:integrationTest --tests "*JUnitPlatformReportingTest*"
 */
class JUnitPlatformReportingTest {

  private companion object {
    // Stable prefix the plugin puts on every JUnit Platform reporting setup diagnostic. Kept
    // in sync with JUnitPlatformReportingLogPrefix in JUnitPlatformReportingDiagnostics.kt.
    const val JUNIT_PLATFORM_REPORTING_LOG_PREFIX = "Roborazzi JUnit Platform reporting:"

    // The diagnostics run in the test task's doFirst, which only executes when the task is
    // not served from the (suite-shared) build cache. Diagnostic assertions pass this so the
    // inner build always runs the test task; it overrides the harness's --build-cache because
    // it is appended after it on the command line (last flag wins).
    const val NO_BUILD_CACHE = "--no-build-cache"
  }

  @get:Rule
  val testProjectDir = TemporaryFolder()

  @get:Rule
  val testNameOutputRule = object : TestWatcher() {
    override fun starting(description: Description?) {
      println("JUnitPlatformReportingTest.${description?.methodName} started")
    }

    override fun finished(description: Description?) {
      super.finished(description)
      println("JUnitPlatformReportingTest.${description?.methodName} finished")
    }
  }

  private val testResultsXmlDir
    get() = File(testProjectDir.root, "app/build/test-results/testDebugUnitTest")

  private val testReportsHtmlDir
    get() = File(testProjectDir.root, "app/build/reports/tests/testDebugUnitTest")

  /** Concatenated text of every JUnit XML result file for the unit test task. */
  private fun junitXml(): String =
    testResultsXmlDir.walkTopDown()
      .filter { it.isFile && it.extension == "xml" }
      .joinToString("\n") { it.readText() }

  /** Concatenated text of every generated HTML report page (excluding css/js assets). */
  private fun htmlReport(): String =
    testReportsHtmlDir.walkTopDown()
      .filter { it.isFile && it.extension == "html" }
      .filter { it.parentFile.name != "css" && it.parentFile.name != "js" }
      .joinToString("\n") { it.readText() }

  /**
   * (a) Current Gradle (the wrapper, 9.5.1) with reporting enabled: a record followed by
   * a failing verify must attach the _actual and _compare images to the test report.
   *
   * Gradle 9.4+ does not copy the images into the report directory; it renders them as
   * attachments that reference the original files under build/outputs/roborazzi. So we
   * assert on the attachment markers in the JUnit XML ([[ATTACHMENT|...]]) and on the
   * <img> tags in the HTML report, not on copied png files.
   */
  @Test
  fun attachesImagesOnCurrentGradle() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.enableJUnitPlatformReporting = true
      // --no-build-cache forces the inner testDebugUnitTest task to actually execute so the
      // doFirst diagnostic runs. The TestKit build cache is shared across the whole suite, so
      // without this a cache hit would skip the test task (and its doFirst) and the
      // "no warning" assertion below would pass vacuously. See NO_BUILD_CACHE.
      val recordResult = recordWithParams(NO_BUILD_CACHE)
      changeScreen()
      val verifyResult = verifyAndFail(NO_BUILD_CACHE)
      verifyResult.shouldDetectChangedPngCapture()

      // A correctly configured project must not trip any of the setup diagnostics
      // (guards against false positives). The prefix is the stable grep anchor shared by
      // every JUnit Platform reporting warning.
      assert(!recordResult.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected no JUnit Platform reporting warning on the record run, but found one.\n${recordResult.output}"
      }
      assert(!verifyResult.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected no JUnit Platform reporting warning on the verify run, but found one.\n${verifyResult.output}"
      }

      val xml = junitXml()
      assert(xml.contains("[[ATTACHMENT|")) {
        "Expected JUnit XML to contain an [[ATTACHMENT|...]] marker but it did not.\n$xml"
      }
      assert(xml.contains("testCapture_compare.png")) {
        "Expected the compare image to be attached in the JUnit XML.\n$xml"
      }
      assert(xml.contains("testCapture_actual.png")) {
        "Expected the actual image to be attached in the JUnit XML.\n$xml"
      }
      // The golden itself is also attached when it exists (record wrote it before the
      // failing verify). Match the golden strictly inside an [[ATTACHMENT|...]] marker
      // whose filename ends in "testCapture.png" — the ".png" right after "testCapture"
      // excludes the "_compare"/"_actual" variants, and scoping to the ATTACHMENT marker
      // excludes the golden path that also appears in the failure log / system-out.
      assert(Regex("""\[\[ATTACHMENT\|[^\]]*testCapture\.png""").containsMatchIn(xml)) {
        "Expected the golden image (testCapture.png) to be attached in the JUnit XML, not only the _compare/_actual variants.\n$xml"
      }

      val html = htmlReport()
      assert(html.contains("class=\"attachments\"")) {
        "Expected the HTML report to contain an attachments section.\n$html"
      }
      assert(Regex("<img[^>]*testCapture_compare\\.png").containsMatchIn(html)) {
        "Expected the HTML report to embed the compare image.\n$html"
      }
      assert(Regex("<img[^>]*testCapture_actual\\.png").containsMatchIn(html)) {
        "Expected the HTML report to embed the actual image.\n$html"
      }
      // The golden is embedded too. "testCapture\.png" (literal dot) matches only the
      // golden filename, not testCapture_compare.png / testCapture_actual.png.
      assert(Regex("<img[^>]*testCapture\\.png").containsMatchIn(html)) {
        "Expected the HTML report to embed the golden image (testCapture.png).\n$html"
      }
    }
  }

  /**
   * Robolectric's JUnit 5 support and other builds pull in junit-bom 5.14, which resolves the
   * JUnit Platform to 1.14.x. RoborazziVintageTestEngine is compiled against 1.12.x, whose
   * ExecutionRequest.create(..., OutputDirectoryProvider) overload no longer exists in 1.14,
   * so the engine must not depend on a version-specific overload. Without that, every JUnit 4
   * test fails with NoSuchMethodError before it runs.
   */
  @Test
  fun attachesImagesWithJUnitPlatform114() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.enableJUnitPlatformReporting = true
      buildGradle.junitBomVersion = "5.14.4"
      recordWithParams(NO_BUILD_CACHE)
      changeScreen()
      val verifyResult = verifyAndFail(NO_BUILD_CACHE)
      verifyResult.shouldDetectChangedPngCapture()
      assert(!verifyResult.output.contains("NoSuchMethodError")) {
        "Expected the roborazzi-vintage engine to run on JUnit Platform 1.14.\n${verifyResult.output}"
      }

      val xml = junitXml()
      assert(xml.contains("testCapture_compare.png") && xml.contains("[[ATTACHMENT|")) {
        "Expected the compare image to be attached in the JUnit XML on JUnit Platform 1.14.\n$xml"
      }
    }
  }

  /**
   * (b) Older Gradle (predating the 9.4 test-report attachments) with reporting enabled:
   * that Gradle cannot render attachments (the platform's fileEntryPublished() is a no-op),
   * so the reporting module cannot do its job. Adding the dependency is an explicit request
   * for attachments, so the plugin fails the build with an error that names the 9.4
   * requirement rather than silently producing no attachments. Setting its severity to warning downgrades
   * the error to a warning: the build then completes and records normally, for teams that
   * have not yet upgraded the wrapper.
   *
   * We cannot use Gradle 8.13 (AGP 8.13's nominal minimum) here: the shared integration
   * test project's root build.gradle.kts uses Test.failOnNoDiscoveredTests, which is a
   * Gradle 9.0+ API, so the project fails to even configure on 8.13 (unresolved
   * reference) for reasons unrelated to this module. Gradle 9.0.0 is therefore the
   * oldest version the project supports, and it is still below the 9.4 attachment
   * threshold, so it exercises this path. Both invocations reuse the same 9.0.0
   * distribution so it is downloaded at most once.
   */
  @Test
  fun failsBuildOnOldGradleAndWarningSeverityLetsItRun() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      gradleVersion = "9.0.0"
      buildGradle.enableJUnitPlatformReporting = true

      // By default the build fails with the old-Gradle error before tests run.
      val failure = recordAndFail(NO_BUILD_CACHE)
      assert(failure.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected a JUnit Platform reporting error on old Gradle, but found none.\n${failure.output}"
      }
      assert(failure.output.contains("require Gradle 9.4+")) {
        "Expected the old-Gradle error to name the 9.4 requirement.\n${failure.output}"
      }
      assert(failure.output.contains("Problem: junitPlatformReporting.oldGradle (error)")) {
        "Expected the error to print its stable, namespaced diagnostic id.\n${failure.output}"
      }
      assert(failure.output.contains("roborazzi.problemSeverity.junitPlatformReporting.oldGradle=warning")) {
        "Expected the error to explain how to downgrade it with roborazzi.problemSeverity.\n${failure.output}"
      }

      // Setting its severity to warning downgrades the error to a warning: the build completes and records
      // the golden even though attachments cannot render on this Gradle.
      val downgraded =
        recordWithParams("-Proborazzi.problemSeverity.junitPlatformReporting.oldGradle=warning", NO_BUILD_CACHE)
      assert(downgraded.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected the downgraded old-Gradle warning to still surface, but found none.\n${downgraded.output}"
      }
      assert(downgraded.output.contains("require Gradle 9.4+")) {
        "Expected the downgraded warning to name the 9.4 requirement.\n${downgraded.output}"
      }
      checkRecordedFileExists(
        "app/build/outputs/roborazzi/com.github.takahirom.integration_test_project.RoborazziTest.testCapture.png"
      )
    }
  }

  /**
   * (b2) Shift-left: when the reporting module is a declared test dependency, the setup is
   * diagnosed during the configuration phase, so the build fails before any task runs. Proven by
   * requesting `help` — a task that has nothing to do with testing and never realizes a test
   * action — and still getting the doubleExecution error.
   *
   * Setting its severity to warning must downgrade the configuration-phase error to a warning exactly as it
   * does at execution time, since both layers report through the same code path: `help` then
   * succeeds with the message still printed.
   */
  @Test
  fun failsDuringConfigurationPhaseOnDoubleExecution() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.enableJUnitPlatformReporting = true
      buildGradle.excludeVintageEngine = false

      val failure = helpAndFail()
      assert(failure.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected the diagnostic to fail `help` during the configuration phase, but found none.\n${failure.output}"
      }
      assert(failure.output.contains("every test runs twice")) {
        "Expected the configuration-phase error to explain the double execution.\n${failure.output}"
      }
      assert(failure.output.contains("Problem: junitPlatformReporting.doubleExecution (error)")) {
        "Expected the configuration-phase error to print its stable, namespaced diagnostic id.\n${failure.output}"
      }
      // The test task never executed, so the failure cannot have come from its doFirst.
      assert(!failure.output.contains("> Task :app:testDebugUnitTest")) {
        "Expected `help` not to execute the test task at all.\n${failure.output}"
      }

      // The severity works the same in the configuration phase: `help` succeeds, message stays.
      // Run with the Configuration Cache on so the same invocation also proves that the new
      // configuration-phase work reports normally while a CC entry is being stored, and does not
      // introduce a CC incompatibility.
      val downgraded = helpWithParams(
        "-Proborazzi.problemSeverity.junitPlatformReporting.doubleExecution=warning",
        "--configuration-cache"
      )
      assert(downgraded.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected the downgraded configuration-phase warning to still surface.\n${downgraded.output}"
      }
      assert(downgraded.output.contains("every test runs twice")) {
        "Expected the downgraded configuration-phase warning to explain the double execution.\n${downgraded.output}"
      }
      assert(downgraded.output.contains("Configuration cache entry stored")) {
        "Expected the Configuration Cache entry to be stored.\n${downgraded.output}"
      }
      assert(!downgraded.output.contains("problems were found storing the configuration cache")) {
        "Expected no Configuration Cache problems from the configuration-phase diagnostics.\n${downgraded.output}"
      }

      // disabled reports nothing at all.
      val disabled = helpWithParams(
        "-Proborazzi.problemSeverity.junitPlatformReporting.doubleExecution=disabled",
      )
      assert(!disabled.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected a disabled problem not to be reported.\n${disabled.output}"
      }
    }
  }

  /**
   * (b3) False-positive guard for the hook choice. A convention plugin (or the user's own build
   * script) commonly calls useJUnitPlatform from inside `afterEvaluate`. The configuration-phase
   * diagnostics must observe the finished configuration, not an intermediate state: reporting
   * notJUnitPlatform here would break a perfectly correct build. Uses `projectsEvaluated`, which
   * runs after every project's `afterEvaluate`, so nothing is reported and the record succeeds.
   */
  @Test
  fun doesNotFlagUseJUnitPlatformConfiguredInAfterEvaluate() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.enableJUnitPlatformReporting = true
      buildGradle.configureJUnitPlatformInAfterEvaluate = true

      // `help` exercises the configuration phase on its own, isolating the hook-ordering question
      // from anything that happens at execution time.
      val help = helpWithParams()
      assert(!help.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected no diagnostic when useJUnitPlatform is applied from afterEvaluate.\n${help.output}"
      }

      val result = recordWithParams(NO_BUILD_CACHE)
      assert(!result.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected no diagnostic on the record run either.\n${result.output}"
      }
      checkRecordedFileExists(
        "app/build/outputs/roborazzi/com.github.takahirom.integration_test_project.RoborazziTest.testCapture.png"
      )
      checkRecordedFileNotExists(
        "app/build/outputs/roborazzi/com.github.takahirom.integration_test_project.RoborazziTest.testCapture_2.png"
      )
    }
  }

  /**
   * (b4) The execution-time backstop layer. When the reporting module is not declared in a test
   * configuration, the configuration-phase declared-dependency scan cannot see it (that is the
   * transitive case), so the diagnostics must still fire from the test task's doFirst. `help`
   * therefore succeeds — nothing is diagnosed during configuration — while the record run fails
   * with the same doubleExecution error.
   */
  @Test
  fun failsAtExecutionTimeWhenReportingModuleIsNotDeclaredInATestConfiguration() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.enableJUnitPlatformReporting = true
      buildGradle.declareJUnitPlatformReportingIndirectly = true
      buildGradle.excludeVintageEngine = false

      // Configuration alone cannot detect the module, so `help` must pass.
      val help = helpWithParams()
      assert(!help.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected no configuration-phase diagnostic when the module is not declared in a test configuration.\n${help.output}"
      }

      // The test task's classpath does contain the module, so the backstop layer reports it.
      val failure = recordAndFail(NO_BUILD_CACHE)
      assert(failure.output.contains("every test runs twice")) {
        "Expected the execution-time backstop to report the double execution.\n${failure.output}"
      }
      assert(failure.output.contains("Problem: junitPlatformReporting.doubleExecution (error)")) {
        "Expected the backstop error to print its stable, namespaced diagnostic id.\n${failure.output}"
      }
    }
  }

  /**
   * (c) The excludeEngines footgun is now a build error. With reporting enabled and
   * useJUnitPlatform but WITHOUT excludeEngines("junit-vintage"), both the stock
   * junit-vintage engine and roborazzi-vintage would discover the same JUnit4 tests and run
   * every test twice. Since no valid configuration wants that, the plugin fails the build
   * (from the test task's doFirst, before the duplicate execution happens) with a message
   * that names the problem and the copy-pasteable fix.
   */
  @Test
  fun failsBuildOnDoubleExecutionWithoutExcludeEngines() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.enableJUnitPlatformReporting = true
      buildGradle.excludeVintageEngine = false
      val result = recordAndFail(NO_BUILD_CACHE)

      assert(result.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected a JUnit Platform reporting error about the double execution, but found none.\n${result.output}"
      }
      assert(result.output.contains("every test runs twice")) {
        "Expected the error to explain the double execution.\n${result.output}"
      }
      assert(result.output.contains("excludeEngines(\"junit-vintage\")")) {
        "Expected the error to include the copy-pasteable excludeEngines fix.\n${result.output}"
      }
      assert(result.output.contains("Problem: junitPlatformReporting.doubleExecution (error)")) {
        "Expected the error to print its stable, namespaced diagnostic id.\n${result.output}"
      }
      assert(result.output.contains("roborazzi.problemSeverity.junitPlatformReporting.doubleExecution=warning")) {
        "Expected the error to explain how to change its severity with roborazzi.problemSeverity.\n${result.output}"
      }
    }
  }

  /**
   * (c2) includeEngines("roborazzi-vintage") is a correct alternative to excludeEngines: it
   * keeps the stock junit-vintage engine out of the execution set, so there is no double
   * execution. The plugin must NOT flag it (false-positive guard) and the build must record
   * a single golden with no _2 variant.
   */
  @Test
  fun doesNotFlagIncludeEnginesRoborazziVintage() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.enableJUnitPlatformReporting = true
      buildGradle.includeRoborazziVintageEngine = true
      val result = recordWithParams(NO_BUILD_CACHE)

      assert(!result.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected no JUnit Platform reporting diagnostic for includeEngines(\"roborazzi-vintage\"), but found one.\n${result.output}"
      }
      checkRecordedFileExists(
        "app/build/outputs/roborazzi/com.github.takahirom.integration_test_project.RoborazziTest.testCapture.png"
      )
      checkRecordedFileNotExists(
        "app/build/outputs/roborazzi/com.github.takahirom.integration_test_project.RoborazziTest.testCapture_2.png"
      )
    }
  }

  /**
   * (c3) Setting the doubleExecution severity to warning downgrades the build error to a warning:
   * roborazzi.problemSeverity.junitPlatformReporting.doubleExecution=warning. The build then succeeds and
   * the tests run twice (the warned-about behavior), proving the severity relaxed the error
   * rather than fixing the configuration.
   */
  @Test
  fun doubleExecutionWithWarningSeverityRunsTwice() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.enableJUnitPlatformReporting = true
      buildGradle.excludeVintageEngine = false
      val result =
        recordWithParams("-Proborazzi.problemSeverity.junitPlatformReporting.doubleExecution=warning", NO_BUILD_CACHE)

      // Build succeeds (no exception thrown) but the warning is still surfaced.
      assert(result.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected the downgraded double-execution warning, but found none.\n${result.output}"
      }
      assert(result.output.contains("every test runs twice")) {
        "Expected the warning to explain the double execution.\n${result.output}"
      }
      // Reported once, not twice. Both the configuration-phase and the execution-time layer see
      // this project, so this is the guard that the execution-time layer really does stand down
      // once the configuration-phase one has detected the module from the declared dependencies.
      val warningCount = Regex("every test runs twice").findAll(result.output).count()
      assert(warningCount == 1) {
        "Expected the double-execution warning exactly once, but found it $warningCount times.\n${result.output}"
      }
      // With the error relaxed to a warning, both engines still run, so the test executes
      // twice and Roborazzi writes the _2 variant.
      val xml = junitXml()
      assert(xml.contains("tests=\"2\"")) {
        "Expected the single test to run twice (once per engine) when only warning, i.e. tests=\"2\".\n$xml"
      }
      checkRecordedFileExists(
        "app/build/outputs/roborazzi/com.github.takahirom.integration_test_project.RoborazziTest.testCapture_2.png"
      )
    }
  }

  /**
   * (d) The reporting dependency is on the test classpath but the Test task was never
   * switched to the JUnit Platform (no useJUnitPlatform). roborazzi-vintage therefore never
   * runs and the whole feature is off, so the plugin fails the build with an error naming the
   * problem. Setting its severity to warning downgrades the error to a warning: the build then completes
   * and the tests run normally on plain JUnit4 — exactly once (no double execution), so a
   * single golden is recorded and no _2 variant is written.
   */
  @Test
  fun failsBuildWithoutJUnitPlatformAndWarningSeverityRunsOnce() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.enableJUnitPlatformReporting = true
      buildGradle.applyJUnitPlatform = false

      // By default the build fails because the task is not on the JUnit Platform.
      val failure = recordAndFail(NO_BUILD_CACHE)
      assert(failure.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected a JUnit Platform reporting error when useJUnitPlatform is missing, but found none.\n${failure.output}"
      }
      assert(failure.output.contains("does not run on the JUnit Platform")) {
        "Expected the error to explain that the task is not on the JUnit Platform.\n${failure.output}"
      }
      assert(failure.output.contains("Problem: junitPlatformReporting.notJUnitPlatform (error)")) {
        "Expected the error to print its stable, namespaced diagnostic id.\n${failure.output}"
      }

      // Setting its severity to warning downgrades the error to a warning (the message still surfaces),
      // and the build completes: plain JUnit4 runs the single test once, no second engine,
      // no _2 golden.
      val downgraded =
        recordWithParams("-Proborazzi.problemSeverity.junitPlatformReporting.notJUnitPlatform=warning", NO_BUILD_CACHE)
      assert(downgraded.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected the downgraded notJUnitPlatform warning to still surface, but found none.\n${downgraded.output}"
      }
      assert(downgraded.output.contains("does not run on the JUnit Platform")) {
        "Expected the downgraded warning to explain that the task is not on the JUnit Platform.\n${downgraded.output}"
      }
      val xml = junitXml()
      assert(xml.contains("tests=\"1\"")) {
        "Expected the single test to run once on plain JUnit4, i.e. tests=\"1\".\n$xml"
      }
      checkRecordedFileExists(
        "app/build/outputs/roborazzi/com.github.takahirom.integration_test_project.RoborazziTest.testCapture.png"
      )
      checkRecordedFileNotExists(
        "app/build/outputs/roborazzi/com.github.takahirom.integration_test_project.RoborazziTest.testCapture_2.png"
      )
    }
  }

  /**
   * (f) excludeEngines("roborazzi-vintage") is a misconfiguration, not a double execution:
   * the stock junit-vintage engine still runs the tests, but roborazzi-vintage is filtered
   * out of the execution set, so no images are ever published. That inert configuration is
   * now a build error (engineNotSelected), not a warning — but it must NOT be misreported as
   * the doubleExecution error the old implementation false-positived here.
   *
   * Setting the engineNotSelected severity to warning downgrades the error to a warning: the build then
   * completes. Because roborazzi-vintage never runs, only the stock engine records the single
   * golden and no _2 duplicate is written.
   */
  @Test
  fun failsBuildOnExcludeRoborazziVintageAndWarningSeverityLetsItRun() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.enableJUnitPlatformReporting = true
      buildGradle.excludeRoborazziVintageEngine = true

      // By default the build fails with the engineNotSelected error.
      val failure = recordAndFail(NO_BUILD_CACHE)
      // It must be the engineNotSelected error, not the doubleExecution false positive.
      assert(!failure.output.contains("Problem: junitPlatformReporting.doubleExecution (error)")) {
        "Expected no doubleExecution diagnostic for excludeEngines(\"roborazzi-vintage\"), but found one.\n${failure.output}"
      }
      assert(failure.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected a JUnit Platform reporting error, but found none.\n${failure.output}"
      }
      assert(failure.output.contains("the roborazzi-vintage engine is not in the selected engine set")) {
        "Expected the engineNotSelected error body text.\n${failure.output}"
      }
      assert(failure.output.contains("Problem: junitPlatformReporting.engineNotSelected (error)")) {
        "Expected the engineNotSelected error to print its stable, namespaced diagnostic id.\n${failure.output}"
      }

      // Setting its severity to warning downgrades the error to a warning (still surfaced), and the build
      // completes: only the stock engine ran, so a single golden was recorded and no _2.
      val downgraded =
        recordWithParams("-Proborazzi.problemSeverity.junitPlatformReporting.engineNotSelected=warning", NO_BUILD_CACHE)
      assert(downgraded.output.contains(JUNIT_PLATFORM_REPORTING_LOG_PREFIX)) {
        "Expected the downgraded engineNotSelected warning to still surface, but found none.\n${downgraded.output}"
      }
      assert(downgraded.output.contains("the roborazzi-vintage engine is not in the selected engine set")) {
        "Expected the downgraded warning body text.\n${downgraded.output}"
      }
      checkRecordedFileExists(
        "app/build/outputs/roborazzi/com.github.takahirom.integration_test_project.RoborazziTest.testCapture.png"
      )
      checkRecordedFileNotExists(
        "app/build/outputs/roborazzi/com.github.takahirom.integration_test_project.RoborazziTest.testCapture_2.png"
      )
    }
  }
}

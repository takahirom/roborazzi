package io.github.takahirom.roborazzi

import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.File

/**
 * Run this test with `cd include-build` and `./gradlew roborazzi-gradle-plugin:check`
 * You can also run this test with the following command:
 * ./gradlew roborazzi-gradle-plugin:integrationTest --tests "*RoborazziGradleProjectTest.record"
 */
class RoborazziGradleProjectTest {

  @get:Rule
  val testProjectDir = TemporaryFolder()

  @get:Rule
  val testNameOutputRule = object : TestWatcher() {
    override fun starting(description: org.junit.runner.Description?) {
      println("RoborazziGradleProjectTest.${description?.methodName} started")
    }

    override fun finished(description: Description?) {
      super.finished(description)
      println("RoborazziGradleProjectTest.${description?.methodName} finished")
    }
  }

  private val className = "com.github.takahirom.integration_test_project.RoborazziTest"

  private var defaultBuildDir = "build"

  private val screenshotAndName
    get() =
      "app/$defaultBuildDir/outputs/roborazzi/$className"

  private val defaultRoborazziOutputDir get() = "$defaultBuildDir/outputs/roborazzi"
  private val customReferenceScreenshotAndName
    get() =
      "app/$defaultRoborazziOutputDir/customdir/custom_file"
  private val customCompareScreenshotAndName
    get() =
      "app/$defaultRoborazziOutputDir/custom_compare_outputDirectoryPath/custom_file"
  private val customReferenceScreenshotAndNameWithRoborazziContext
    get() =
      "app/$defaultRoborazziOutputDir/custom_outputDirectoryPath_from_rule/$defaultRoborazziOutputDir/customdir/custom_file"
  private val customCompareScreenshotAndNameWithRoborazziContext
    get() =
      "app/$defaultRoborazziOutputDir/custom_compare_outputDirectoryPath/custom_file"

  private val addedScreenshotAndName
    get() =
      "app/$defaultRoborazziOutputDir/com.github.takahirom.integration_test_project.AddedRoborazziTest"

  private val resultFileSuffix get() = "$className.testCapture.json"

  @Test
  fun record() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkResultFileExists(resultFileSuffix)
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun generateReportFromResultsOutsideGradleTests() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      // Results that tests on an Android runtime wrote, outside any Gradle test task.
      val image = testProjectDir.root.resolve("device-storage/out/screen.png")
      image.parentFile.mkdirs()
      image.writeBytes(byteArrayOf(1))
      val resultDir = testProjectDir.root.resolve("app/device-results")
      resultDir.mkdirs()
      resultDir.resolve("1_recorded.json").writeText(
        """{"golden_file_path":"${image.absolutePath}","timestamp":1,"context_data":{},"type":"recorded"}"""
      )

      val output = generateReport(BuildType.Build, "--result-dir=device-results", "--configuration-cache").output

      val reportFile = testProjectDir.root.resolve("app/build/reports/roborazzi-generated/index.html")
      assert(reportFile.isFile) { "Report not generated: $output" }
      val html = reportFile.readText()
      val imageSources = Regex("""<img[^>]* src="([^"]+)"""").findAll(html).map { it.groupValues[1] }.toList()
      assert(imageSources.size == 1) { html }
      assert(reportFile.parentFile.resolve(imageSources.single()).canonicalFile == image.canonicalFile) {
        "The report links to ${imageSources.single()}, not $image"
      }
      assert(output.contains("Roborazzi report")) { output }
    }
  }

  @Test
  fun generateReportFailsWithoutResultDir() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      val output = generateReport(BuildType.BuildAndFail).output

      assert(output.contains("pass --result-dir")) { output }
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportAddsNoTaskWhileItIsOff() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      val output = tasksAll().output

      assert(!output.contains("generateRoborazzi")) { output }
      assert(!output.contains("RoborazziDebugAndroidTest")) { output }
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportReportsAfterTheConnectedTest() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      val output = connectedDebugAndroidTestDryRun(ANDROID_RUNTIME_EXPERIMENTAL_ENABLED).output

      val connected = output.indexOf(":app:connectedDebugAndroidTest SKIPPED")
      val report = output.indexOf(":app:generateRoborazziDebugAndroidTestReport SKIPPED")
      assert(connected >= 0 && report > connected) { output }
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportKeepsTheTestApkAssetsInStepWithTheGoldens() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      val referenceImageDir = File(testProjectDir.root, "app/build/outputs/roborazzi/debugAndroidTest")
      val top = File(referenceImageDir, "home/top.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
      val packageTask = ":app:packageRoborazziDebugAndroidTestReferenceImages"
      fun mergeAssets() = runAppTask("mergeDebugAndroidTestAssets", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "--configuration-cache")
      fun mergedAsset(path: String) = File(testProjectDir.root, "app/build/intermediates/assets/debugAndroidTest")
        .walk().firstOrNull { it.isFile && it.invariantSeparatorsPath.endsWith("/$path") }

      mergeAssets()
      assertBytes(byteArrayOf(1), mergedAsset("roborazzi/home/top.png")?.readBytes())

      val unchanged = mergeAssets()
      assert(unchanged.output.contains("Reusing configuration cache.")) { unchanged.output }
      assertEquals(TaskOutcome.UP_TO_DATE, unchanged.task(packageTask)?.outcome)

      // A record changes a golden and adds another, between builds that reuse the configuration.
      top.writeBytes(byteArrayOf(2))
      File(referenceImageDir, "added.png").writeBytes(byteArrayOf(3))
      val changed = mergeAssets()
      assert(changed.output.contains("Reusing configuration cache.")) { changed.output }
      assertEquals(TaskOutcome.SUCCESS, changed.task(packageTask)?.outcome)
      assertBytes(byteArrayOf(2), mergedAsset("roborazzi/home/top.png")?.readBytes())
      assertBytes(byteArrayOf(3), mergedAsset("roborazzi/added.png")?.readBytes())

      // A failed verify leaves comparison images there, which do not rebuild the test APK.
      File(referenceImageDir, "home/top_compare.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(4)) }
      File(referenceImageDir, "home/top_actual.png").writeBytes(byteArrayOf(5))
      val afterVerify = mergeAssets()
      assertEquals(TaskOutcome.UP_TO_DATE, afterVerify.task(packageTask)?.outcome)

      // Nor does the next build that packages the reference images add them. Only the last extension
      // is not a part of the name, so foo_actual.dark.png is a reference image.
      File(referenceImageDir, "foo_actual.dark.png").writeBytes(byteArrayOf(6))
      mergeAssets()
      assertNull(mergedAsset("top_compare.png"))
      assertNull(mergedAsset("top_actual.png"))
      assertBytes(byteArrayOf(6), mergedAsset("roborazzi/foo_actual.dark.png")?.readBytes())

      top.delete()
      mergeAssets()
      assertNull(mergedAsset("roborazzi/home/top.png"))
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportCopiesThePulledComparisonImagesIntoTheCompareOutputDir() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      val deviceDir = File(testProjectDir.root, "app/build/outputs/connected_android_test_additional_output/debugAndroidTest/connected/droidsim - 17")
      val deviceOutputDir = "/sdcard/Android/media/com.example/additional_test_output/roborazzi/outputs"
      listOf("top" to 1, "top_compare" to 2, "top_actual" to 3).forEach { (name, byte) ->
        File(deviceDir, "roborazzi/outputs/home/$name.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(byte.toByte())) }
      }
      File(deviceDir, "roborazzi/results/1_top.json").apply {
        parentFile.mkdirs()
        writeText(
          """{"golden_file_path":"$deviceOutputDir/home/top.png","compare_file_path":"$deviceOutputDir/home/top_compare.png",""" +
            """"actual_file_path":"$deviceOutputDir/home/top_actual.png","timestamp":1,"diff_percentage":0.1,""" +
            """"ai_assertion_results":null,"context_data":{},"type":"changed"}"""
        )
      }
      val outputDir = File(testProjectDir.root, "app/build/outputs/roborazzi/debugAndroidTest")
      fun copy() = runAppTask(
        "copyRoborazziDebugAndroidTestReferenceImages", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "--configuration-cache", "-Proborazzi.test.verify=true"
      )

      copy()
      assertBytes(byteArrayOf(2), File(outputDir, "home/top_compare.png").readBytes())
      assertBytes(byteArrayOf(3), File(outputDir, "home/top_actual.png").readBytes())
      // A verify does not write the project's reference images.
      assert(!File(outputDir, "home/top.png").exists())

      File(deviceDir, "roborazzi/outputs/home/top_compare.png").writeBytes(byteArrayOf(4))
      val second = copy()
      assert(second.output.contains("Reusing configuration cache.")) { second.output }
      assertBytes(byteArrayOf(4), File(outputDir, "home/top_compare.png").readBytes())

      // Without separate output dirs the unit test tasks own that directory. The tests' own failure
      // must stay the build's, so this does not fail.
      buildGradle.separateOutputDirs = false
      File(deviceDir, "roborazzi/outputs/home/top_compare.png").writeBytes(byteArrayOf(5))
      val notSeparate = copy()
      assert(notSeparate.output.contains("roborazzi.separateOutputDirs")) { notSeparate.output }
      assertBytes(byteArrayOf(4), File(outputDir, "home/top_compare.png").readBytes())
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportReportsTheComparisonImagesInTheCustomCompareOutputDir() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      buildGradle.customCompareOutputDirPath = "build/custom_compare"
      val deviceDir = File(testProjectDir.root, "app/build/outputs/connected_android_test_additional_output/debugAndroidTest/connected/droidsim - 17")
      val deviceOutputDir = "/sdcard/Android/media/com.example/additional_test_output/roborazzi/outputs"
      listOf("top_compare" to 2, "top_actual" to 3).forEach { (name, byte) ->
        File(deviceDir, "roborazzi/outputs/home/$name.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(byte.toByte())) }
      }
      File(deviceDir, "roborazzi/results/1_top.json").apply {
        parentFile.mkdirs()
        writeText(
          """{"golden_file_path":"$deviceOutputDir/home/top.png","compare_file_path":"$deviceOutputDir/home/top_compare.png",""" +
            """"actual_file_path":"$deviceOutputDir/home/top_actual.png","timestamp":1,"diff_percentage":0.1,""" +
            """"ai_assertion_results":null,"context_data":{},"type":"changed"}"""
        )
      }

      runAppTask("copyRoborazziDebugAndroidTestReferenceImages", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "-Proborazzi.test.verify=true")
      runAppTask("generateRoborazziDebugAndroidTestReport", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED)

      val compareDir = File(testProjectDir.root, "app/build/custom_compare/debugAndroidTest")
      assertBytes(byteArrayOf(2), File(compareDir, "home/top_compare.png").readBytes())
      assertBytes(byteArrayOf(3), File(compareDir, "home/top_actual.png").readBytes())
      val report = File(testProjectDir.root, "app/build/reports/roborazzi/debugAndroidTest/index.html").readText()
      assert(report.contains("custom_compare/debugAndroidTest/home/top_compare.png")) { report }
      assert(!report.contains("connected_android_test_additional_output")) { report }
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportReportsWhatEachDeviceRecordedWhenTheirGoldensConflict() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      val connectedDir = File(testProjectDir.root, "app/build/outputs/connected_android_test_additional_output/debugAndroidTest/connected")
      val deviceOutputDir = "/sdcard/Android/media/com.example/additional_test_output/roborazzi/outputs"
      listOf("Pixel 9 - 16" to 1, "droidsim - 17" to 2).forEach { (device, byte) ->
        val deviceDir = File(connectedDir, device)
        File(deviceDir, "roborazzi/outputs/top.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(byte.toByte())) }
        File(deviceDir, "roborazzi/results/1_top.json").apply {
          parentFile.mkdirs()
          writeText("""{"golden_file_path":"$deviceOutputDir/top.png","timestamp":1,"context_data":{},"type":"recorded"}""")
        }
      }
      // This device also compared, which must not change the project either.
      File(connectedDir, "droidsim - 17/roborazzi/outputs/top_compare.png").writeBytes(byteArrayOf(3))
      File(connectedDir, "droidsim - 17/roborazzi/results/1_top.json").writeText(
        """{"golden_file_path":"$deviceOutputDir/top.png","compare_file_path":"$deviceOutputDir/top_compare.png",""" +
          """"actual_file_path":"$deviceOutputDir/top.png","timestamp":1,"diff_percentage":0.1,""" +
          """"ai_assertion_results":null,"context_data":{},"type":"changed"}"""
      )
      val golden = File(testProjectDir.root, "app/build/outputs/roborazzi/debugAndroidTest/top.png")
        .apply { parentFile.mkdirs(); writeBytes(byteArrayOf(9)) }

      // The report comes first here, and still runs after the copy and although the copy fails.
      val output = runAppTaskAndFail(
        "generateRoborazziDebugAndroidTestReport", "copyRoborazziDebugAndroidTestReferenceImages",
        ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "-Proborazzi.test.record=true", "--continue"
      ).output
      val copy = output.indexOf("> Task :app:copyRoborazziDebugAndroidTestReferenceImages FAILED")
      assert(copy >= 0 && output.indexOf("> Task :app:generateRoborazziDebugAndroidTestReport") > copy) { output }
      assert(output.contains("the devices need different reference images")) { output }
      assertBytes(byteArrayOf(9), golden.readBytes())
      assertEquals(listOf("top.png"), golden.parentFile.list().orEmpty().toList())

      val report = File(testProjectDir.root, "app/build/reports/roborazzi/debugAndroidTest/index.html").readText()
      listOf("Pixel 9 - 16/roborazzi/outputs/top.png", "droidsim - 17/roborazzi/outputs/top_compare.png").forEach { image ->
        assert(report.contains("connected_android_test_additional_output/debugAndroidTest/connected/$image")) { report }
      }
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportCopiesThePulledGoldensIntoTheOutputDir() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      val deviceDir = File(testProjectDir.root, "app/build/outputs/connected_android_test_additional_output/debugAndroidTest/connected/droidsim - 17")
      val deviceOutputDir = "/sdcard/Android/media/com.example/additional_test_output/roborazzi/outputs"
      val pulled = File(deviceDir, "roborazzi/outputs/home/top.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
      File(deviceDir, "roborazzi/results/1_top.json").apply {
        parentFile.mkdirs()
        writeText("""{"golden_file_path":"$deviceOutputDir/home/top.png","timestamp":1,"context_data":{},"type":"recorded"}""")
      }
      val golden = File(testProjectDir.root, "app/build/outputs/roborazzi/debugAndroidTest/home/top.png")
      fun copyReferenceImages(vararg taskType: String) =
        runAppTask("copyRoborazziDebugAndroidTestReferenceImages", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "--configuration-cache", *taskType)

      // Only a record writes goldens; after a compare, the golden on the device is the test APK's.
      copyReferenceImages("-Proborazzi.test.compare=true")
      assert(!golden.exists())

      copyReferenceImages("-Proborazzi.test.record=true")
      assertBytes(byteArrayOf(1), golden.readBytes())

      // The next connected test pulls another golden; the task runs again with the stored configuration.
      pulled.writeBytes(byteArrayOf(2))
      val second = copyReferenceImages("-Proborazzi.test.record=true")
      assert(second.output.contains("Reusing configuration cache.")) { second.output }
      assertBytes(byteArrayOf(2), golden.readBytes())

      // Without the configuration cache, the task type is read when the task runs.
      pulled.writeBytes(byteArrayOf(3))
      runAppTask("copyRoborazziDebugAndroidTestReferenceImages", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "--no-configuration-cache", "-Proborazzi.test.record=true")
      assertBytes(byteArrayOf(3), golden.readBytes())
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportRunsTheConnectedTestFromItsRoborazziTasks() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      listOf("record", "compare", "verify").forEach { taskType ->
        val output = runAppTask("${taskType}RoborazziDebugAndroidTest", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "--dry-run").output

        val connected = output.indexOf(":app:connectedDebugAndroidTest SKIPPED")
        val copy = output.indexOf(":app:copyRoborazziDebugAndroidTestReferenceImages SKIPPED")
        val report = output.indexOf(":app:generateRoborazziDebugAndroidTestReport SKIPPED")
        val task = output.indexOf(":app:${taskType}RoborazziDebugAndroidTest SKIPPED")
        assert(connected >= 0 && copy > connected && report > connected && task > copy && task > report) { output }
      }
      // The tasks for unit tests, and the tasks for all variants, run no connected test.
      listOf("recordRoborazziDebug", "recordRoborazzi", "verifyRoborazzi").forEach { task ->
        val output = runAppTask(task, ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "--dry-run").output
        assert(!output.contains("connectedDebugAndroidTest")) { output }
      }
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportExplainsWhyItsTasksFailAfterAnotherPluginReadTheArgumentsEarly() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.additionalScript = """
        val earlyArguments = mutableListOf<org.gradle.api.provider.MapProperty<String, String>>()
        androidComponents.onVariants { variant ->
          (variant as? com.android.build.api.variant.HasAndroidTest)?.androidTest?.let { earlyArguments += it.instrumentationRunnerArguments }
        }
        gradle.projectsEvaluated { earlyArguments.forEach { println("Early arguments: " + it.get()) } }
      """.trimIndent()

      // A build that runs no Roborazzi task is not affected.
      runAppTask("connectedDebugAndroidTest", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "--dry-run", "-Proborazzi.test.record=true")

      val output = runAppTaskAndFail("verifyRoborazziDebugAndroidTest", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "--dry-run", "-Proborazzi.test.record=true").output
      assert(output.contains("were read before the task graph was ready")) { output }
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportReportsAndCopiesAfterAFailedConnectedTestRunFromItsTask() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.additionalScript =
        """tasks.configureEach { if (name == "connectedDebugAndroidTest") doFirst { throw GradleException("tests failed") } }"""

      val result = runAppTaskAndFail("compareRoborazziDebugAndroidTest", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED)

      // A verify fails the connected test; its finalizers still run.
      assertEquals(result.output, TaskOutcome.FAILED, result.task(":app:connectedDebugAndroidTest")?.outcome)
      assertEquals(result.output, TaskOutcome.SUCCESS, result.task(":app:copyRoborazziDebugAndroidTestReferenceImages")?.outcome)
      assertEquals(result.output, TaskOutcome.SUCCESS, result.task(":app:generateRoborazziDebugAndroidTestReport")?.outcome)
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportCopiesNoGoldenWhenTheConnectedTestIsSkipped() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      // An earlier run's output, which a skipped connected test leaves in place.
      val deviceDir = File(testProjectDir.root, "app/build/outputs/connected_android_test_additional_output/debugAndroidTest/connected/droidsim - 17")
      val deviceOutputDir = "/sdcard/Android/media/com.example/additional_test_output/roborazzi/outputs"
      File(deviceDir, "roborazzi/outputs/home/top.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
      File(deviceDir, "roborazzi/results/1_top.json").apply {
        parentFile.mkdirs()
        writeText("""{"golden_file_path":"$deviceOutputDir/home/top.png","timestamp":1,"context_data":{},"type":"recorded"}""")
      }
      buildGradle.additionalScript = """tasks.configureEach { if (name == "connectedDebugAndroidTest") onlyIf { false } }"""

      val output = runAppTask("connectedDebugAndroidTest", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "-Proborazzi.test.record=true").output

      assert(output.contains(":app:connectedDebugAndroidTest SKIPPED")) { output }
      assert(output.contains("the connected test did not run")) { output }
      assert(!File(testProjectDir.root, "app/build/outputs/roborazzi/debugAndroidTest/home/top.png").exists())
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportCopiesNoGoldenWhenTheConnectedTestFailsBeforeAgpPullsItsOutput() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      buildGradle.additionalScript =
        """tasks.configureEach { if (name == "connectedDebugAndroidTest") doFirst { throw GradleException("no device") } }"""
      // A run before, so that Gradle keeps the output below as the connected test's own.
      runAppTaskAndFail("connectedDebugAndroidTest", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "-Proborazzi.test.record=true")
      // An earlier run's output, which AGP clears only once its own action starts.
      val deviceDir = File(testProjectDir.root, "app/build/outputs/connected_android_test_additional_output/debugAndroidTest/connected/droidsim - 17")
      val deviceOutputDir = "/sdcard/Android/media/com.example/additional_test_output/roborazzi/outputs"
      File(deviceDir, "roborazzi/outputs/home/top.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
      File(deviceDir, "roborazzi/results/1_top.json").apply {
        parentFile.mkdirs()
        writeText("""{"golden_file_path":"$deviceOutputDir/home/top.png","timestamp":1,"context_data":{},"type":"recorded"}""")
      }

      val result = runAppTaskAndFail("connectedDebugAndroidTest", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "-Proborazzi.test.record=true")

      assertEquals(result.output, TaskOutcome.FAILED, result.task(":app:connectedDebugAndroidTest")?.outcome)
      assertEquals(result.output, TaskOutcome.SUCCESS, result.task(":app:copyRoborazziDebugAndroidTestReferenceImages")?.outcome)
      assert(!File(testProjectDir.root, "app/build/outputs/roborazzi/debugAndroidTest/home/top.png").exists()) { result.output }
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportCopiesTheGoldensWhenTheDslRecords() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      val deviceDir = File(testProjectDir.root, "app/build/outputs/connected_android_test_additional_output/debugAndroidTest/connected/droidsim - 17")
      val deviceOutputDir = "/sdcard/Android/media/com.example/additional_test_output/roborazzi/outputs"
      File(deviceDir, "roborazzi/outputs/home/top.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
      File(deviceDir, "roborazzi/results/1_top.json").apply {
        parentFile.mkdirs()
        writeText("""{"golden_file_path":"$deviceOutputDir/home/top.png","timestamp":1,"context_data":{},"type":"recorded"}""")
      }
      // The device records as the DSL's instrumentation argument says.
      buildGradle.additionalScript =
        """android.defaultConfig.testInstrumentationRunnerArguments["roborazzi.test.record"] = "true""""

      runAppTask("copyRoborazziDebugAndroidTestReferenceImages", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED)

      assertBytes(byteArrayOf(1), File(testProjectDir.root, "app/build/outputs/roborazzi/debugAndroidTest/home/top.png").readBytes())
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportKeepsTheGoldensInTheCustomOutputDir() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      buildGradle.customOutputDirPath = "src/screenshots"
      File(testProjectDir.root, "app/src/screenshots/debugAndroidTest/home/top.png")
        .apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }

      runAppTask("mergeDebugAndroidTestAssets", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED)

      val merged = File(testProjectDir.root, "app/build/intermediates/assets/debugAndroidTest")
        .walk().firstOrNull { it.isFile && it.invariantSeparatorsPath.endsWith("/roborazzi/home/top.png") }
      assertBytes(byteArrayOf(1), merged?.readBytes())
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportFailsWithoutSeparateOutputDirs() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      val packageTask = "packageRoborazziDebugAndroidTestReferenceImages"
      // A module that keeps no golden does not need the option.
      runAppTask(packageTask, ANDROID_RUNTIME_EXPERIMENTAL_ENABLED)

      File(testProjectDir.root, "app/$defaultRoborazziOutputDir/debugAndroidTest/home/top.png")
        .apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
      val output = runAppTaskAndFail(packageTask, ANDROID_RUNTIME_EXPERIMENTAL_ENABLED).output

      assert(output.contains("Please set 'roborazzi.separateOutputDirs = true' in :app")) { output }
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportKeepsTheGoldensFromTheUnitTestTasks() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      val golden = File(testProjectDir.root, "app/$defaultRoborazziOutputDir/debugAndroidTest/home/top.png")
        .apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
      val unitTestScreenshot = "app/$defaultRoborazziOutputDir/debug/$className.testCapture.png"

      // A cleanup deletes the screenshots the unit tests did not take, but not the goldens.
      runAppTask("recordRoborazziDebug", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "-Proborazzi.cleanupOldScreenshots=true")
      checkRecordedFileExists(unitTestScreenshot)
      assertBytes(byteArrayOf(1), golden.readBytes())

      // A connected test records the golden again; a unit test run whose test task comes from the
      // build cache restores its own screenshots, but not the old golden.
      golden.writeBytes(byteArrayOf(2))
      File(testProjectDir.root, "app/$defaultBuildDir/intermediates/roborazzi").deleteRecursively()
      File(testProjectDir.root, unitTestScreenshot).delete()
      val fromCache = runAppTask("recordRoborazziDebug", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED, "-Proborazzi.cleanupOldScreenshots=true")
      assertEquals(TaskOutcome.FROM_CACHE, fromCache.task(":app:testDebugUnitTest")?.outcome)
      checkRecordedFileExists(unitTestScreenshot)
      assertBytes(byteArrayOf(2), golden.readBytes())

      runAppTask("clearRoborazziDebug", ANDROID_RUNTIME_EXPERIMENTAL_ENABLED)
      checkRecordedFileNotExists(unitTestScreenshot)
      assertBytes(byteArrayOf(2), golden.readBytes())
    }
  }

  @Test
  fun androidRuntimeExperimentalSupportCopiesTheGoldensAfterTheConnectedTest() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      val output = connectedDebugAndroidTestDryRun(ANDROID_RUNTIME_EXPERIMENTAL_ENABLED).output

      val packageReferenceImages = output.indexOf(":app:packageRoborazziDebugAndroidTestReferenceImages SKIPPED")
      val connected = output.indexOf(":app:connectedDebugAndroidTest SKIPPED")
      val copy = output.indexOf(":app:copyRoborazziDebugAndroidTestReferenceImages SKIPPED")
      assert(packageReferenceImages in 0 until connected && copy > connected) { output }
    }
  }

  @Test
  fun clear() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()

      clear()

      checkResultsSummaryFileExists()
      checkRecordedFileNotExists("$screenshotAndName.testCapture.png")
      checkResultFileExists(resultFileSuffix)
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }


  @Test
  fun whenRecordAndRemovedOutputAndRecordThenSkipAndRestoreTheImages() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()
      removeRoborazziOutputDir()
      val output = record().output
      assertSkipped(output)

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun recordWhenRemovedOutputAndIntermediate() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      removeRoborazziAndIntermediateOutputDir()
      record()
      removeRoborazziAndIntermediateOutputDir()
      val output = record().output
      assertFromCache(output)

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun recordWhenRunTwice() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      val output1 = record().output
      assertNotSkipped(output1)
      val output2 = record().output
      assertSkipped(output2)

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun recordWithSystemParameterWhenRemovedOutputAndIntermediate() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      val output1 = recordWithSystemParameter().output
      assertNotSkipped(output1)
      removeRoborazziAndIntermediateOutputDir()
      val output2 = recordWithSystemParameter().output
      assertFromCache(output2)

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun recordWhenRunTwiceWithGradleCustomOutput() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      val customDirFromGradle = "src/screenshots/roborazzi_customdir_from_gradle"
      buildGradle.customOutputDirPath = customDirFromGradle
      removeRoborazziOutputDir()
      val output1 = record().output
      assertNotSkipped(output1)
      val output2 = record().output
      assertSkipped(output2)

      checkResultsSummaryFileExists()
      checkRecordedFileExists("app/$customDirFromGradle/$className.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
      checkRecordedFileNotExists("app/$customDirFromGradle/$className.testCapture_compare.png")

      // We should be able to use the cache
      changeScreen()
      removeRoborazziOutputDir()
      compare()
      checkRecordedFileExists("$screenshotAndName.testCapture_compare.png")
      removeRoborazziOutputDir()
      compare()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("app/$customDirFromGradle/$className.testCapture.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_actual.png")
      checkRecordedFileNotExists("app/$customDirFromGradle/$className.testCapture_compare.png")
    }
  }

  @Test
  fun compareWithCompareOutputDirPathItShouldSavedInTheDirectory() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.customCompareOutputDirPath = "build/custom_compare_outputDirectoryPath"

      record()
      changeScreen()
      compare()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileExists("app/build/custom_compare_outputDirectoryPath/$className.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")

      // We should be able to use the cache
      removeRoborazziOutputDir()
      compare()
      removeRoborazziOutputDir()
      val buildResult = compare()
      assertSkipped(buildResult.output)

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileExists("app/build/custom_compare_outputDirectoryPath/$className.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
    }
  }

  @Test
  fun compareWithBothOutputDirPathItShouldSavedInTheDirectory() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.customCompareOutputDirPath = "build/custom_compare_outputDirectoryPath"
      val customDirFromGradle = "build/custom_compare_outputDirectoryPath"
      buildGradle.customOutputDirPath = customDirFromGradle

      record()
      changeScreen()
      compare()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("app/build/custom_compare_outputDirectoryPath/$className.testCapture.png")
      checkRecordedFileExists("app/build/custom_compare_outputDirectoryPath/$className.testCapture_compare.png")
      checkRecordedFileNotExists("app/build/outputs/roborazzi/$className.testCapture_compare.png")

      // We should be able to use the cache
      removeCompareOutputDir()
      compare()
      removeCompareOutputDir()
      compare()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("app/build/custom_compare_outputDirectoryPath/$className.testCapture.png")
      checkRecordedFileExists("app/build/custom_compare_outputDirectoryPath/$className.testCapture_compare.png")
      checkRecordedFileNotExists("app/build/outputs/roborazzi/$className.testCapture_compare.png")
    }
  }

  @Test
  fun unitTestWhenRunTwice() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      unitTest()
      val output = unitTest().output
      assertSkipped(output)

      checkResultsSummaryFileNotExists()
      checkRecordedFileNotExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun recordWithPropertiesAfterUnitTest() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      unitTest()
      // Record task shouldn't be skipped even after unit test
      val recordWithSystemParameter = recordWithSystemParameter()
      assertNotSkipped(recordWithSystemParameter.output)

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun recordAfterUnitTest() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      unitTest()
      // Record task shouldn't be skipped even after unit test
      record()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun canRecordWhenRemoveOutputDirBeforeTests() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.removeOutputDirBeforeTestTypeTask = true
      record()
    }
  }

  @Test
  fun verify_changeDetect() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()
      changeScreen()
      val recordFileHash1 = getFileHash("$screenshotAndName.testCapture.png")

      verifyAndFail().shouldDetectChangedPngCapture()

      val recordFileHash2 = getFileHash("$screenshotAndName.testCapture.png")
      assert(recordFileHash1 == recordFileHash2)
      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_actual.png")
      checkResultCount(changed = 1)
    }
  }

  @Test
  fun checkIfOutputIsUsed() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()
      changeScreen()
      compare()
      removeRoborazziOutputDir()
      record()
      compare()

      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkResultCount(unchanged = 1)
    }
  }

  /**
   * This test is for the issue
   * https://github.com/takahirom/roborazzi/issues/261
   */
  @Test
  fun checkRevertCache() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()
      changeScreen()
      compare()
      resetScreen()
      clean()
      record()
      changeScreen()
      compare()

      checkResultsSummaryFileExists()
//      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_actual.png")
      checkResultCount(changed = 1)
    }
  }

  @Test
  fun verify_addDetect() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()
      addTest()

      verifyAndFail().shouldDetectNonExistentPngCapture()

      checkResultsSummaryFileExists()
      checkRecordedFileNotExists("$addedScreenshotAndName.testCapture.png")
      checkRecordedFileExists("$addedScreenshotAndName.testCapture_compare.png")
      checkRecordedFileExists("$addedScreenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun recordWithCompareParameter() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      recordWithCompareParameter()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun recordWithSmallProperty() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()
      changeScreen()
      val recordFileHash1 = getFileHash("$screenshotAndName.testCapture.png")

      recordWithScaleSize()

      val recordFileHash2 = getFileHash("$screenshotAndName.testCapture.png")
      assert(recordFileHash1 != recordFileHash2)
      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun record_noTestFiles() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      removeTests()
      record()

      checkResultsSummaryFileNotExists()
      // Test will be skipped when no source so no output
      checkResultFileNotExists(resultFileSuffix)
    }
  }

  @Test
  fun record_noTests() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      removeTests()
      addTestClass()
      record()

      checkResultsSummaryFileExists()
      checkResultFileNotExists(resultFileSuffix)
    }
  }

  @Test
  fun verify_nochange_with_changed_build_dir() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      val buildDirName = "testCustomBuildDirName"
      changeBuildDir(buildDirName)
      defaultBuildDir = buildDirName
      record()
      verify()

      checkResultsSummaryFileExists()
      checkResultFileExists(resultFileSuffix)
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
      checkResultCount(unchanged = 1)
    }
  }

  @Test
  fun verifyAndRecord_changeDetect() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()
      val recordFileHash1 = getFileHash("$screenshotAndName.testCapture.png")
      changeScreen()

      verifyAndRecordAndFail()

      val recordFileHash2 = getFileHash("$screenshotAndName.testCapture.png")
      assert(recordFileHash1 != recordFileHash2)
      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkResultFileExists(resultFileSuffix)
      checkRecordedFileExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun verifyAndRecord_nochange() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()
      verifyAndRecord()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun compare() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()
      changeScreen()
      compare()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkResultFileExists(resultFileSuffix)
      checkRecordedFileExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun compareWithDeleteOldScreenshot() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      recordWithCleanupOldScreenshots()
      changeScreen()
      compareWithCleanupOldScreenshots()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkResultFileExists(resultFileSuffix)
      checkRecordedFileExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun compareWithSystemParameter() {
    println("start compareWithSystemParameter")
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()
      changeScreen()
      compareWithSystemParameter()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun compare_nochange() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record()
      compare()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_actual.png")
    }
  }

  @Test
  fun ifWeUseCleanupOldScreenshotsTheOldScreenshotsShouldNotExit() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      recordWithCleanupOldScreenshots()
      removeTests()
      addTestCaptureWithCustomPathTest()
      recordWithCleanupOldScreenshots()

      checkResultsSummaryFileExists()
      checkRecordedFileNotExists("$screenshotAndName.testCapture.png")
      checkRecordedFileExists("$customReferenceScreenshotAndName.png")
      checkRecordedFileExists("app/build/outputs/roborazzi/custom_outputDirectoryPath_from_rule/custom_outputFileProvider-com.github.takahirom.integration_test_project.RoborazziTest.testCaptureWithCustomPath.png")
    }
  }

  @Test
  fun whenRemoveSubdirectoryTestTheOldScreenshotShouldBeRemoved() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      removeTests()
      addTestCaptureWithCustomPathTest()
      record()
      removeTests()
      addRuleTest()
      recordWithCleanupOldScreenshots()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("app/build/outputs/roborazzi/custom_outputDirectoryPath_from_rule/custom_outputFileProvider-com.github.takahirom.integration_test_project.RoborazziTest.testCaptureWithCustomPath.png")
    }
  }

  private val nestedScreenshotAndName
    get() =
      "app/$defaultRoborazziOutputDir/com/github/takahirom/integration_test_project/RoborazziTest"

  @Test
  fun nestedNamingStrategyRecordsIntoNestedSubdirectoryAndCleansUp() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      addNamingStrategyGradleProperty("testNestedPackageDirAndClassAndMethod")
      removeTests()
      addRuleTest()
      record()

      checkResultsSummaryFileExists()
      // The package becomes a nested directory tree, not a dotted file name.
      checkRecordedFileExists("$nestedScreenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture.png")

      // Removing the original test and recording with cleanup removes the stale
      // nested golden while keeping the newly recorded ones (cleanup walks nested dirs).
      removeTests()
      addMultipleTest()
      recordWithCleanupOldScreenshots()

      checkRecordedFileNotExists("$nestedScreenshotAndName.testCapture.png")
      checkRecordedFileExists("$nestedScreenshotAndName.testCapture1.png")
      checkRecordedFileExists("$nestedScreenshotAndName.testCapture2.png")

      // Comparing against the freshly recorded nested goldens should succeed.
      compare()
      checkResultsSummaryFileExists()
    }
  }

  @Test
  fun nestedNamingStrategyWithSharedOutputAndCompareDir() {
    // Exercises the RoborazziPlugin overlap detection (input dir == compare output
    // dir, RoborazziPlugin.kt around line 497) together with the nested naming
    // strategy. The tracked input FileCollection only contains the top output
    // directory itself (files(".")), so nested subdirectories add no leaf entries
    // to the overlap check and it still matches at the directory level. The build
    // completes without a Gradle "overlapping outputs" error, confirming nested
    // naming does not break the check.
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      addNamingStrategyGradleProperty("testNestedPackageDirAndClassAndMethod")
      buildGradle.customCompareOutputDirPath = "build/custom_compare_outputDirectoryPath"
      buildGradle.customOutputDirPath = "build/custom_compare_outputDirectoryPath"
      removeTests()
      addRuleTest()

      record()
      changeScreen()
      compare()

      checkResultsSummaryFileExists()
      // The golden lands in the nested package directory tree.
      checkRecordedFileExists("app/build/custom_compare_outputDirectoryPath/com/github/takahirom/integration_test_project/RoborazziTest.testCapture.png")
      // The _compare image mirrors the golden's nested relative path under the
      // compare output dir (processOutputImageAndReport.common.kt preserves the
      // golden's subdirectory), so it is nested alongside the golden rather than
      // flat at the compare output dir root.
      checkRecordedFileExists("app/build/custom_compare_outputDirectoryPath/com/github/takahirom/integration_test_project/RoborazziTest.testCapture_compare.png")
      checkRecordedFileNotExists("app/build/custom_compare_outputDirectoryPath/RoborazziTest.testCapture_compare.png")
    }
  }

  @Test
  fun nestedNamingStrategyKeepsCompareImagesDistinctAcrossPackages() {
    // Two test classes share the same simple class name + method name in different
    // packages. Under the nested strategy their goldens land in different package
    // directories but share the leaf file name "SameNameTest.testCapture". The
    // _compare (and _actual) images must be written next to each golden; otherwise
    // both collapse to a single flat "SameNameTest.testCapture_compare.png" and one
    // silently overwrites the other.
    val pkgABase =
      "app/$defaultRoborazziOutputDir/com/github/takahirom/integration_test_project/pkga/SameNameTest"
    val pkgBBase =
      "app/$defaultRoborazziOutputDir/com/github/takahirom/integration_test_project/pkgb/SameNameTest"
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      addNamingStrategyGradleProperty("testNestedPackageDirAndClassAndMethod")
      removeTests()
      addSameSimpleNameTestsInDifferentPackages()

      record()
      checkRecordedFileExists("$pkgABase.testCapture.png")
      checkRecordedFileExists("$pkgBBase.testCapture.png")

      changeScreen()
      compare()

      checkResultsSummaryFileExists()
      // Two DISTINCT _compare images, each nested next to its golden.
      checkRecordedFileExists("$pkgABase.testCapture_compare.png")
      checkRecordedFileExists("$pkgBBase.testCapture_compare.png")
      // The old flat, colliding location must not be used.
      checkRecordedFileNotExists("app/$defaultRoborazziOutputDir/SameNameTest.testCapture_compare.png")
    }
  }

  @Test
  fun nestedNamingStrategyKeepsCompareImagesDistinctWithSeparateCompareDir() {
    // Same collision scenario as above, but the compare output directory is a
    // SEPARATE directory from the golden output directory. The golden's package
    // subtree must still be mirrored under the compare dir so the two same-named
    // classes do not collide on one flat _compare image. This only applies to the
    // explicit *Dir naming strategies (the signal that subdirectories are package
    // structure); a custom filePath under other strategies keeps the leaf-name
    // placement (covered by compareWithCustomPath).
    val compareDir = "app/build/custom_compare_outputDirectoryPath"
    val pkgARelative =
      "com/github/takahirom/integration_test_project/pkga/SameNameTest"
    val pkgBRelative =
      "com/github/takahirom/integration_test_project/pkgb/SameNameTest"
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      addNamingStrategyGradleProperty("testNestedPackageDirAndClassAndMethod")
      buildGradle.customCompareOutputDirPath = "build/custom_compare_outputDirectoryPath"
      removeTests()
      addSameSimpleNameTestsInDifferentPackages()

      record()
      checkRecordedFileExists("app/$defaultRoborazziOutputDir/$pkgARelative.testCapture.png")
      checkRecordedFileExists("app/$defaultRoborazziOutputDir/$pkgBRelative.testCapture.png")

      changeScreen()
      compare()

      checkResultsSummaryFileExists()
      // The _compare images mirror the golden package tree under the separate compare dir.
      checkRecordedFileExists("$compareDir/$pkgARelative.testCapture_compare.png")
      checkRecordedFileExists("$compareDir/$pkgBRelative.testCapture_compare.png")
      // The flat, colliding location must not be used.
      checkRecordedFileNotExists("$compareDir/SameNameTest.testCapture_compare.png")
    }
  }

  @Test
  fun compareWithCustomPath() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      removeTests()
      addTestCaptureWithCustomPathTest()
      record()
      changeScreen()
      compare()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$customReferenceScreenshotAndName.png")
      checkRecordedFileExists("${customCompareScreenshotAndName}_compare.png")
      checkRecordedFileExists("${customCompareScreenshotAndName}_actual.png")
      checkRecordedFileExists("app/build/outputs/roborazzi/custom_outputDirectoryPath_from_rule/custom_outputFileProvider-com.github.takahirom.integration_test_project.RoborazziTest.testCaptureWithCustomPath.png")
    }
  }

  @Test
  fun compareWithCustomPathAndCaptureFilePathStrategy() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      removeTests()
      addTestCaptureWithCustomPathTest()
      addRelativeFromContextRecordFilePathStrategyGradleProperty()
      record()
      changeScreen()
      compare()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$customReferenceScreenshotAndNameWithRoborazziContext.png")
      checkRecordedFileExists("${customCompareScreenshotAndNameWithRoborazziContext}_compare.png")
      checkRecordedFileExists("${customCompareScreenshotAndNameWithRoborazziContext}_actual.png")
      checkRecordedFileExists("app/build/outputs/roborazzi/custom_outputDirectoryPath_from_rule/custom_outputFileProvider-com.github.takahirom.integration_test_project.RoborazziTest.testCaptureWithCustomPath.png")
    }
  }

  @Test
  fun secondImagesIsSkippedIfFirstVerificationFails() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      removeTests()
      addRuleTest()
      record()
      changeScreen()

      verifyAndFail().shouldDetectChangedPngCapture()

      checkResultsSummaryFileExists()
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_compare.png")
      checkRecordedFileExists("$screenshotAndName.testCapture_2.png")
      // If the first verification fails, the second verification will be skipped.
      checkRecordedFileNotExists("$screenshotAndName.testCapture_2_actual.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_2_compare.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture_2_actual.png")
    }
  }

  @Test
  fun shouldNotRetainPreviousTestResults() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      removeTests()
      addMultipleTest()

      recordWithFilter1()
      recordWithFilter2()

      checkResultCount(recorded = 1)
    }
  }

  @Test
  fun shouldNotRetainOutdatedImagesWhenRecording() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      record().output.run(::assertNotSkipped)
      checkRecordedFileExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture1.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture2.png")

      removeTests()
      addMultipleTest()
      removeRoborazziOutputDir()

      record().output.run(::assertNotSkipped)
      checkRecordedFileNotExists("$screenshotAndName.testCapture.png")
      checkRecordedFileExists("$screenshotAndName.testCapture1.png")
      checkRecordedFileExists("$screenshotAndName.testCapture2.png")
    }
  }

  @Test
  fun shouldNotDeletePreviousImagesWhenFiltering() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      removeTests()
      addMultipleTest()

      recordWithFilter1().output.run(::assertNotSkipped)
      checkRecordedFileExists("$screenshotAndName.testCapture1.png")
      checkRecordedFileNotExists("$screenshotAndName.testCapture2.png")

      recordWithFilter2().output.run(::assertNotSkipped)
      checkRecordedFileExists("$screenshotAndName.testCapture1.png")
      checkRecordedFileExists("$screenshotAndName.testCapture2.png")
    }
  }

  /**
   * Test that the build cache is relocatable across different project directories.
   * This verifies that tasks like verifyRoborazziDebug can reuse the cache
   * when run from a different project directory (simulating a different CI agent
   * or developer machine).
   *
   * See https://github.com/takahirom/roborazzi/issues/820
   */
  @Test
  fun verifyCacheShouldBeRelocatableAcrossDifferentProjectDirs() {
    val secondProjectDir = TemporaryFolder()
    secondProjectDir.create()
    try {
      // First project: record golden images, then verify (populates verify cache entry)
      RoborazziGradleRootProject(testProjectDir).appModule.apply {
        record()
        checkRecordedFileExists("$screenshotAndName.testCapture.png")
        verify()
      }

      // Copy golden images to the second project so verify has the same file inputs
      val goldenSource = File(testProjectDir.root, "app/build/outputs/roborazzi")
      val goldenDest = File(secondProjectDir.root, "app/build/outputs/roborazzi")
      goldenSource.copyRecursively(goldenDest, overwrite = true)

      val originalProjectDir = testProjectDir
      RoborazziGradleRootProject(secondProjectDir).appModule.apply {
        // Verify from a different directory — should hit cache since inputs are identical
        val output = verify().output
        assertFromCache(output)

        // Delete the original project's golden file. If verify's inputs are properly
        // scoped to secondProjectDir, the task stays UP-TO-DATE; if originalProjectDir
        // is referenced, the deletion would invalidate the up-to-date check.
        File(originalProjectDir.root, "$screenshotAndName.testCapture.png").delete()
        assertSkipped(verify().output)

        // Confirm that when verification fails in secondProjectDir, the actual/compare
        // output files are written to secondProjectDir (not testProjectDir)
        changeScreen()
        verifyAndFail()
        checkRecordedFileExists("$screenshotAndName.testCapture_actual.png")
        checkRecordedFileExists("$screenshotAndName.testCapture_compare.png")
      }
    } finally {
      secondProjectDir.delete()
    }
  }

  @Test
  fun separateOutputDirsRecordsIntoSlugSubdirectory() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      record()

      checkResultsSummaryFileExists()
      // With separateOutputDirs enabled, goldens land under the per-slug subdirectory.
      checkRecordedFileExists("app/$defaultRoborazziOutputDir/debug/$className.testCapture.png")
      // And not in the shared (non-slug) directory.
      checkRecordedFileNotExists("$screenshotAndName.testCapture.png")
      checkRecordedFileNotExists("app/$defaultRoborazziOutputDir/debug/$className.testCapture_compare.png")
      checkRecordedFileNotExists("app/$defaultRoborazziOutputDir/debug/$className.testCapture_actual.png")
    }
  }

  @Test
  fun separateOutputDirsRecordThenVerifyIsGreen() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      record()
      checkRecordedFileExists("app/$defaultRoborazziOutputDir/debug/$className.testCapture.png")

      // Verifying against the just-recorded goldens should succeed.
      verify()

      checkRecordedFileNotExists("app/$defaultRoborazziOutputDir/debug/$className.testCapture_compare.png")
      checkRecordedFileNotExists("app/$defaultRoborazziOutputDir/debug/$className.testCapture_actual.png")
    }
  }

  @Test
  fun separateOutputDirsKeepsMultipleVariantDirsSeparate() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.separateOutputDirs = true
      // Record both the debug and release variants in a single Gradle invocation
      // (the #830 scenario). With separateOutputDirs enabled each variant writes to
      // its own subdirectory, so they never share a directory.
      val output = recordDebugAndRelease().output
      assert(output.contains("BUILD SUCCESSFUL")) {
        "Recording both variants should succeed. Output:\n$output"
      }

      checkRecordedFileExists("app/$defaultRoborazziOutputDir/debug/$className.testCapture.png")
      checkRecordedFileExists("app/$defaultRoborazziOutputDir/release/$className.testCapture.png")
    }
  }

  // https://github.com/takahirom/roborazzi/issues/968
  @Test
  fun verifyReusesConfigurationCacheAfterClean() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      buildGradle.customOutputDirPath = "src/screenshots/roborazzi_customdir_from_gradle"
      record()
      clean()

      verifyWithConfigurationCache()
      val output = verifyWithConfigurationCache().output

      assertConfigurationCacheReused(output)
    }
  }

  @Test
  fun compareReusesConfigurationCacheWhenOutputDirDoesNotExist() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      removeRoborazziOutputDir()

      compareWithConfigurationCache()
      val output = compareWithConfigurationCache().output

      assertConfigurationCacheReused(output)
    }
  }

  @Test
  fun separateOutputDirsWithCustomOutputDir() {
    RoborazziGradleRootProject(testProjectDir).appModule.apply {
      val customDirFromGradle = "src/screenshots/roborazzi_customdir_from_gradle"
      buildGradle.customOutputDirPath = customDirFromGradle
      buildGradle.separateOutputDirs = true
      record()

      checkResultsSummaryFileExists()
      // The per-slug subdirectory is created under the custom outputDir.
      checkRecordedFileExists("app/$customDirFromGradle/debug/$className.testCapture.png")
      checkRecordedFileNotExists("app/$customDirFromGradle/$className.testCapture.png")
    }
  }

  private fun assertBytes(expected: ByteArray, actual: ByteArray?) {
    assertArrayEquals(expected, actual)
  }
}

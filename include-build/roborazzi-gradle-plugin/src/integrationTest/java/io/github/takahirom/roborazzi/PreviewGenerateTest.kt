package io.github.takahirom.roborazzi

import org.gradle.testkit.runner.BuildResult
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GeneratePreviewTestTest {
  @get:Rule
  val testProjectDir = TemporaryFolder()

  @Test
  fun whenRecordRunImagesShouldBeRecorded() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      record()

      checkHasImages()
    }
  }

  @Test
  fun whenVideoOptionsShouldRecordOnlyTheVideo() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      record()

      checkHasImageContaining("PreviewWithVideo_video.")
      // A video replaces the plain screenshot.
      checkNoImageContaining("PreviewWithVideo.png")

      // manualClockOptions still takes its timed screenshot; the video is a separate output from 0ms.
      checkHasImageContaining("PreviewManualClockAndVideo_TIME_500ms")
      checkHasImageContaining("PreviewManualClockAndVideo_video.")
    }
  }

  @Test
  fun whenKmpModuleAndRecordRunImagesShouldBeRecorded() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.isKmp = true
      record()
      checkHasImages()
    }
  }

  @Test
  fun whenDisablePreviewAndRecordRunImagesShouldNotBeRecorded() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.enable = false

      record()

      checkNoImages()
    }
  }

  @Test
  fun whenCustomTesterAndRecordRunImagesShouldBeRecordedAndCanSeeJUnitLog() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.useCustomTester = true

      record {
        itShouldHaveJUnitRuleLog()
      }

      checkHasImages()
    }
  }

  @Test
  fun whenNestedNamingStrategyAndRecordRunImagesShouldBeInNestedSubdirectory() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      addNamingStrategyGradleProperty("testNestedPackageDirAndClassAndMethod")

      record()

      checkHasNestedPackageDirImages()
    }
  }

  @Test
  fun whenIncludePrivatePreviewsAndRecordRunImagesShouldBeRecorded() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.isIncludePrivatePreviews = true
      record()

      checkHasPrivatePreviewImages()
    }
  }

  @Test
  fun whenNotIncludingPreviewScannerSupportDependencyAndRecordRunImagesShouldBeError() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.includePreviewScannerSupportDependenciy = false

      record(BuildType.BuildAndFail) {
        assert(output.contains("Roborazzi: Please add the following 'testImplementation'(For Android Project) or 'kotlin.sourceSets.androidUnitTest.dependencies.implementation'(For KMP) dependency to the 'dependencies' block in the 'build.gradle' file: 'io.github.takahirom.roborazzi:roborazzi-compose-preview-scanner-support' for the 'testImplementation'(For Android Project) or 'kotlin.sourceSets.androidUnitTest.dependencies.implementation'(For KMP) configuration."))
      }
    }
  }

  @Test
  fun whenUsingOldComposablePreviewScannerVersionShouldBeError() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.composablePreviewScannerVersion = "0.9.1"

      record(BuildType.BuildAndFail) {
        assert(output.contains("Roborazzi: ComposablePreviewScanner version 0.10.0 or higher is required"))
      }
    }
  }

  // https://github.com/takahirom/roborazzi/issues/1007
  // ComposablePreview.invoke() returns a generic R since 0.10.0 instead of Unit,
  // which changes its JVM descriptor.
  @Test
  fun whenUsingComposablePreviewScanner0_10AndRecordRunImagesShouldBeRecorded() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.composablePreviewScannerVersion = "0.10.1"
      record()
      checkHasImages()
    }
  }

  @Test
  fun whenUsingComposablePreviewScanner0_11AndRecordRunImagesShouldBeRecorded() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.composablePreviewScannerVersion = "0.11.0"
      record()
      checkHasImages()
    }
  }

  /**
   * Tests that GitHub Issue #732 should not occur: AGP 8.12+ should not cause task dependency errors
   * when running multiple KSP variant tasks simultaneously.
   *
   * This test will fail until the cross-variant dependency issue between Debug and Release KSP tasks is fixed.
   * Following TDD approach: Red (fails now) → Green (passes when issue is fixed).
   */
  @Test
  fun whenAgp812AndKspMultipleVariantsTaskDependencyErrorShouldNotBeReproduced() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.useKsp = true
      buildGradle.write()

      val buildResult = rootProject.runMultipleKspTasks(
        ":${PreviewModule.moduleName}:kspDebugUnitTestKotlin",
        ":${PreviewModule.moduleName}:kspReleaseUnitTestKotlin"
      )

      // Verify that both KSP tasks actually executed (both required for Issue #732)
      val kspTasksExecuted = buildResult.output.contains(":kspDebugUnitTestKotlin") &&
                            buildResult.output.contains(":kspReleaseUnitTestKotlin")

      assert(kspTasksExecuted) {
        "Expected KSP tasks to be executed, but not found in output: ${buildResult.output}"
      }

      // Check if the specific GitHub Issue #732 error is present
      val hasTaskDependencyError = buildResult.output.contains("uses this output of task") &&
                                  buildResult.output.contains("without declaring an explicit or implicit dependency")

      // Assert that the GitHub Issue #732 error should NOT be reproduced (TDD approach)
      assert(!hasTaskDependencyError) {
        "GitHub Issue #732 should be fixed, but task dependency error still occurs. Output: ${buildResult.output}"
      }
    }
  }

  @Test
  fun whenRenderScaleIsSetImagesShouldBeRecorded() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.renderScale = 0.5

      record()

      checkHasImages()
    }
  }

  @Test
  fun whenACustomTesterDropsRenderScaleTheTestShouldFail() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.useCustomTester = true
      buildGradle.renderScale = 0.5

      record(BuildType.BuildAndFail) {
        assert(output.contains("renderScale = 0.5 is configured in generateComposePreviewRobolectricTests"))
        assert(output.contains("com.github.takahirom.sample.CustomPreviewTester"))
        assert(output.contains("toRoborazziComposeOptions(renderScale)"))
        assert(output.contains("roborazzi.problemSeverity.composePreview.renderScaleMismatch=warning"))
      }
    }
  }

  @Test
  fun whenACustomTesterDropsRenderScaleAndTheProblemIsAWarningImagesShouldBeRecorded() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.useCustomTester = true
      buildGradle.renderScale = 0.5
      addGradleProperty("roborazzi.problemSeverity.composePreview.renderScaleMismatch", "warning")

      record {
        assert(output.contains("Roborazzi: Warning: renderScale = 0.5 is configured in generateComposePreviewRobolectricTests"))
      }
      checkHasImages()
    }
  }

  @Test
  fun whenProblemSeverityHasAnUnknownIdTheBuildShouldFail() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      addGradleProperty("roborazzi.problemSeverity.composePreview.renderScaleMisMatch", "warning")

      record(BuildType.BuildAndFail) {
        assert(output.contains("Unknown problem id 'composePreview.renderScaleMisMatch'"))
      }
    }
  }

  @Test
  fun whenProblemSeverityHasAnUnknownLevelTheBuildShouldFail() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      addGradleProperty("roborazzi.problemSeverity.composePreview.renderScaleMismatch", "warn")

      record(BuildType.BuildAndFail) {
        assert(output.contains("Unknown severity 'warn'"))
      }
    }
  }

  @Test
  fun whenCustomTesterAndIncludePrivatePreviewsWithoutUseScanOptionsShouldFail() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.useCustomTester = true
      buildGradle.isIncludePrivatePreviews = true
      buildGradle.useScanOptionParametersInTester = false

      record(BuildType.BuildAndFail) {
        assert(output.contains("includePrivatePreviews / annotationFilter cannot be set automatically when using a custom tester"))
        assert(output.contains("You have two options:"))
      }
    }
  }

  @Test
  fun whenCustomTesterAndIncludePrivatePreviewsWithUseScanOptionsShouldSucceed() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.useCustomTester = true
      buildGradle.isIncludePrivatePreviews = true
      buildGradle.useScanOptionParametersInTester = true

      record()

      checkHasImages()
    }
  }

  @Test
  fun whenExplicitApiStrictInTestsAndRecordRunImagesShouldBeRecorded() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.explicitApiStrictInTests = true

      record()

      checkHasImages()
    }
  }

  @Test
  fun whenGeneratedTestClassCountIs1ShouldGenerateSingleTestClass() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.generatedTestClassCount = 1

      record()

      checkHasImages()
      checkGeneratedTestClassCount(1)
      checkHasGeneratedTestClass("RoborazziPreviewParameterizedTests")
    }
  }

  @Test
  fun whenGeneratedTestClassCountIs4ShouldGenerateMultipleTestClasses() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.generatedTestClassCount = 4

      record()

      checkHasImages()
      checkGeneratedTestClassCount(4)
      checkHasGeneratedTestClass("RoborazziPreviewParameterizedTests0")
      checkHasGeneratedTestClass("RoborazziPreviewParameterizedTests1")
      checkHasGeneratedTestClass("RoborazziPreviewParameterizedTests2")
      checkHasGeneratedTestClass("RoborazziPreviewParameterizedTests3")
    }
  }

  @Test
  fun whenMaxParallelForksIs4ShouldAutoGenerateMultipleTestClasses() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.maxParallelForks = 4

      record()

      checkHasImages()
      checkGeneratedTestClassCount(4)
    }
  }

  @Test
  fun whenDynamicColorDependencyIsNotAddedShouldOmitDynamicColorShadows() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      // Remove wallpaper from the temp copy of the fixture so this test exercises a project
      // with no wallpaper previews and no roborazzi-compose-dynamic-color dependency.
      val previewsFile = testProjectDir.root.resolve(
        "${PreviewModule.moduleName}/src/main/java/com/github/takahirom/preview/tests/Previews.kt"
      )
      previewsFile.writeText(
        previewsFile.readText()
          .replace("  wallpaper = Wallpapers.GREEN_DOMINATED_EXAMPLE,\n", "")
          .replace("import androidx.compose.ui.tooling.preview.Wallpapers\n", "")
      )

      record()

      checkHasImages()
      val generatedSource = readGeneratedTestClass("RoborazziPreviewParameterizedTests")
      assert(!generatedSource.contains("RoborazziShadowDynamicColorResources")) {
        "Expected generated test class not to reference RoborazziShadowDynamicColorResources when roborazzi-compose-dynamic-color is absent:\n$generatedSource"
      }
    }
  }

  @Test
  fun whenDynamicColorDependencyIsAddedShouldRegisterDynamicColorShadows() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.includeDynamicColorDependency = true

      record()

      checkHasImages()
      val generatedSource = readGeneratedTestClass("RoborazziPreviewParameterizedTests")
      assert(
        generatedSource.contains(
          "@Config(shadows = [RoborazziShadowDynamicColorResources::class, RoborazziShadowDynamicColorResources.Theme::class])"
        )
      ) {
        "Expected generated test class to register dynamic color shadows when roborazzi-compose-dynamic-color is added:\n$generatedSource"
      }
    }
  }
}

class PreviewModule(
  val rootProject: RoborazziGradleRootProject,
  val testProjectDir: TemporaryFolder
) {
  companion object {
    val moduleName = "sample-generate-preview-tests"
  }

  val buildGradle = BuildGradle(testProjectDir)

  class BuildGradle(private val projectFolder: TemporaryFolder) {
    private val PATH = moduleName + "/build.gradle.kts"
    var isKmp = false
    var includePreviewScannerSupportDependenciy = true
    var includeDynamicColorDependency = false
    var composablePreviewScannerVersion = "0.10.0"
    var useKsp = false
    var generatedTestClassCount: Int? = null
    var maxParallelForks: Int? = null
    var explicitApiStrictInTests = false

    // kotlin { explicitApi() } is skipped for test compilations by KGP, but the
    // -Xexplicit-api compiler flag reaches them and so the generated tests.
    // Scoped to test compilations so the fixture's main sources stay as they are.
    private fun explicitApiStrictInTestsScript() = if (explicitApiStrictInTests) """
      tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<*>>().configureEach {
        if (name.contains("Test")) {
          compilerOptions.freeCompilerArgs.add("-Xexplicit-api=strict")
        }
      }
    """.trimIndent() else ""
    
    private fun kspDependencies() = if (useKsp) """
                          ksp("com.google.dagger:hilt-android-compiler:2.57.1")
                          ksp("com.google.dagger:dagger-compiler:2.57.1")""" else ""
    
    private fun kspPlugins() = if (useKsp) """
    id("com.google.dagger.hilt.android") version "2.57.1"
    id("com.google.devtools.ksp") version "2.3.8"""" else ""
    
    private fun hiltImplementationDependencies() = if (useKsp) """
    implementation("com.google.dagger:dagger:2.57.1")
    implementation("com.google.dagger:hilt-android:2.57.1")
    implementation("com.google.dagger:hilt-core:2.57.1")
    implementation("javax.inject:javax.inject:1")""" else ""
    
    fun write() {
      val file =
        projectFolder.root.resolve(PATH)
      file.parentFile.mkdirs()

      val roborazziExtension = createRoborazziExtension()
      val androidBlock = """
          android {
            namespace = "com.github.takahirom.preview.tests"
            compileSdk = libs.versions.compileSdk.get().toInt()

            defaultConfig {
              minSdk = 24

              testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }

            buildTypes {
              release {
                isMinifyEnabled = false
                proguardFiles(
                  getDefaultProguardFile("proguard-android-optimize.txt"),
                  "proguard-rules.pro"
                )
              }
            }
            testOptions {
              unitTests {
                isIncludeAndroidResources = true
                all {
                  it.systemProperties["robolectric.pixelCopyRenderMode"] = "hardware"
                  ${if (maxParallelForks != null) "it.maxParallelForks = $maxParallelForks" else ""}
                }
              }
            }
          }

      """.trimIndent()
      val buildGradleText = if (isKmp) {
        val previewScannerSupportDependency = if (includePreviewScannerSupportDependenciy) {
          """
          implementation("io.github.takahirom.roborazzi:roborazzi-compose-preview-scanner-support:0.1.0")
          """.trimIndent()
        } else {
          ""
        }
        """
          plugins {
              kotlin("multiplatform")
              id("com.android.library")
              id("org.jetbrains.compose")
              id("org.jetbrains.kotlin.plugin.compose")
              id("io.github.takahirom.roborazzi")${kspPlugins()}
          }

          kotlin {
              androidTarget {
                  compilerOptions {
                      freeCompilerArgs.add("-Xopt-in=kotlin.RequiresOptIn")
                  }
              }
              
              sourceSets {
                  val commonMain by getting {
                      dependencies {
                          api(compose.components.uiToolingPreview)
                      }
                  }
                  val androidMain by getting {
                    dependencies {
                        implementation(compose.material3)
                        implementation(compose.ui)
                        implementation(compose.uiTooling)
                        implementation(compose.runtime)
                        implementation("io.github.takahirom.roborazzi:roborazzi-annotations:0.1.0")
                      }
                  }
                  
                  val androidUnitTest by getting {
                      dependencies {
                          $previewScannerSupportDependency
                          implementation(libs.junit)
                          implementation(libs.robolectric)
                          implementation("io.github.sergio-sastre.ComposablePreviewScanner:android:$composablePreviewScannerVersion")
                          implementation(libs.androidx.compose.ui.test.junit4)${kspDependencies()}
                      }
                  }
                  val androidDebug by creating {
                      dependencies {
                          implementation(libs.androidx.compose.ui.test.manifest)
                      }
                  }
                  
                  val androidInstrumentedTest by getting {
                      dependencies {
                          implementation(libs.androidx.test.ext.junit)
                          implementation(libs.androidx.test.espresso.core)
                      }
                  }
              }
          }

          $androidBlock

          $roborazziExtension
          
          // Replace AGP's default Compose Compiler with the embeddable compiler
          // shipped with Kotlin, forcing the version to match the main Kotlin
          // compiler (the Compose Compiler Gradle Plugin is pinned to an older
          // minor and would otherwise drag in a mismatched embeddable compiler).
          configurations.all {
              resolutionStrategy.dependencySubstitution {
                  substitute(module("androidx.compose.compiler:compiler"))
                    .using(module("org.jetbrains.kotlin:kotlin-compose-compiler-plugin-embeddable:${'$'}{libs.versions.kotlin.get()}"))
                    .because("Compose Compiler ships with the Kotlin distribution since 2.0")
              }
              resolutionStrategy.eachDependency {
                  if (requested.group == "org.jetbrains.kotlin"
                    && requested.name == "kotlin-compose-compiler-plugin-embeddable") {
                      useVersion(libs.versions.kotlin.get())
                      because("Align embeddable compose compiler with main Kotlin compiler")
                  }
              }
          }

          repositories {
              maven("https://maven-central.storage-download.googleapis.com/maven2/")
              google()
          }
        """.trimIndent()
      } else {
        val previewScannerSupportDependency = if (includePreviewScannerSupportDependenciy) {
          """
          testImplementation("io.github.takahirom.roborazzi:roborazzi-compose-preview-scanner-support:0.1.0")
          """.trimIndent()
        } else {
          ""
        }
        val dynamicColorDependency = if (includeDynamicColorDependency) {
          """
          testImplementation("io.github.takahirom.roborazzi:roborazzi-compose-dynamic-color:0.1.0")
          """.trimIndent()
        } else {
          ""
        }
        """
  plugins {
    id("com.android.application")
  //  id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")${kspPlugins()}
  }

  $roborazziExtension

  // Replace AGP's default Compose Compiler with the embeddable compiler
  // shipped with Kotlin, forcing the version to match the main Kotlin compiler.
  configurations.all {
      resolutionStrategy.dependencySubstitution {
          substitute(module("androidx.compose.compiler:compiler"))
            .using(module("org.jetbrains.kotlin:kotlin-compose-compiler-plugin-embeddable:${'$'}{libs.versions.kotlin.get()}"))
            .because("Compose Compiler ships with the Kotlin distribution since 2.0")
      }
      resolutionStrategy.eachDependency {
          if (requested.group == "org.jetbrains.kotlin"
            && requested.name == "kotlin-compose-compiler-plugin-embeddable") {
              useVersion(libs.versions.kotlin.get())
              because("Align embeddable compose compiler with main Kotlin compiler")
          }
      }
  }

  repositories {
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
    google()
  }
  $androidBlock

  dependencies {${hiltImplementationDependencies()}
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.compose.runtime)
    implementation("io.github.takahirom.roborazzi:roborazzi-annotations:0.1.0")

    // replaced by dependency substitution
    $previewScannerSupportDependency
    $dynamicColorDependency
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation("io.github.sergio-sastre.ComposablePreviewScanner:android:$composablePreviewScannerVersion")
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)${kspDependencies()}
  }
"""
      }
      file.writeText(
        buildGradleText.trimIndent() + "\n" + explicitApiStrictInTestsScript()
      )
    }

    var enable = true
    var isIncludePrivatePreviews = false
    var useCustomTester = false
    var useScanOptionParametersInTester = false
    var renderScale: Double? = null

    private fun createRoborazziExtension(): String {
      val includePrivatePreviewsExpr = if (isIncludePrivatePreviews) {
        """includePrivatePreviews = $isIncludePrivatePreviews"""
      } else {
        ""
      }
      val customTesterExpr = if (useCustomTester) {
        """testerQualifiedClassName = "com.github.takahirom.sample.CustomPreviewTester""""
      } else {
        ""
      }
      val useScanOptionParametersInTesterExpr = if (useScanOptionParametersInTester) {
        """useScanOptionParametersInTester = $useScanOptionParametersInTester"""
      } else {
        ""
      }
      val renderScaleExpr = if (renderScale != null) {
        """renderScale = $renderScale"""
      } else {
        ""
      }
      val generatedTestClassCountExpr = if (generatedTestClassCount != null) {
        """generatedTestClassCount = $generatedTestClassCount"""
      } else {
        ""
      }
      val roborazziExtension = """
              roborazzi {
                generateComposePreviewRobolectricTests {
                  enable = $enable
                  packages = listOf("com.github.takahirom.preview.tests")
                  $includePrivatePreviewsExpr
                  $customTesterExpr
                  $useScanOptionParametersInTesterExpr
                  $renderScaleExpr
                  $generatedTestClassCountExpr
                }
              }
          """.trimIndent()
      return roborazziExtension
    }
  }

  fun addGradleProperty(key: String, value: String) {
    val file = testProjectDir.root.resolve("gradle.properties")
    file.appendText("\n$key=$value")
  }

  fun addNamingStrategyGradleProperty(namingStrategy: String) {
    val file = testProjectDir.root.resolve("gradle.properties")
    file.appendText("\nroborazzi.record.namingStrategy=$namingStrategy")
  }

  fun record(buildType: BuildType = BuildType.Build, checks: BuildResult.() -> Unit = {}) {
    val result = runTask("recordRoborazziDebug", buildType)
    result.checks()
  }

  fun BuildResult.itShouldHaveJUnitRuleLog() {
    assert(output.contains("JUnit4TestLifecycleOptions starting"))
    assert(output.contains("JUnit4TestLifecycleOptions finished"))
  }

  private fun runTask(
    task: String,
    buildType: BuildType = BuildType.Build,
    additionalParameters: Array<String> = arrayOf()
  ): BuildResult {
    buildGradle.write()
    val buildResult = rootProject.runTask(
      ":$moduleName:" + task,
      buildType,
      additionalParameters
    )
    return buildResult
  }

  fun checkHasImages() {
    val images = testProjectDir.root.resolve("$moduleName/build/outputs/roborazzi/").listFiles()
    assert(images?.isNotEmpty() == true)
  }

  fun checkHasImageContaining(nameFragment: String) {
    val images = testProjectDir.root.resolve("$moduleName/build/outputs/roborazzi/").listFiles()
      .orEmpty()
      .filter { it.name.contains(nameFragment) }
    assert(images.isNotEmpty()) {
      "Expected outputs containing '$nameFragment', but found none"
    }
  }

  fun checkNoImageContaining(nameFragment: String) {
    val images = testProjectDir.root.resolve("$moduleName/build/outputs/roborazzi/").listFiles()
      .orEmpty()
      .filter { it.name.contains(nameFragment) }
    assert(images.isEmpty()) {
      "Expected no outputs containing '$nameFragment', but found: ${images.map { it.name }}"
    }
  }

  fun checkNoImages() {
    val images = testProjectDir.root.resolve("$moduleName/build/outputs/roborazzi/").listFiles()
    checkResultCount(
      testProjectDir.root.resolve("$moduleName/build/test-results/roborazzi/debug/results-summary.json")
      // All zero
    )

    assert(images?.isEmpty() == true)
  }

  fun checkHasNestedPackageDirImages() {
    // With testNestedPackageDirAndClassAndMethod, the preview's package becomes a
    // nested directory tree under the output dir, so goldens land in
    // build/outputs/roborazzi/com/github/takahirom/preview/tests/.
    val nestedDir = testProjectDir.root.resolve(
      "$moduleName/build/outputs/roborazzi/com/github/takahirom/preview/tests"
    )
    val images = nestedDir.listFiles().orEmpty().filter { it.name.endsWith(".png") }
    assert(images.isNotEmpty()) {
      "Expected preview images in nested dir ${nestedDir.absolutePath}, but found none"
    }
  }

  fun checkHasPrivatePreviewImages() {
    val privateImages =
      testProjectDir.root.resolve("$moduleName/build/outputs/roborazzi/").listFiles()
        .orEmpty()
        .filter { it.name.contains("PreviewWithPrivate") }
    assert(privateImages.isNotEmpty() == true)
  }

  fun checkGeneratedTestClassCount(expectedCount: Int) {
    val generatedDir = testProjectDir.root.resolve(
      "$moduleName/build/generated/roborazzi/preview-screenshot/debug/com/github/takahirom/roborazzi/"
    )
    val testFiles = generatedDir.listFiles()?.filter { it.name.endsWith(".kt") }.orEmpty()
    assert(testFiles.size == expectedCount) {
      "Expected $expectedCount generated test classes, but found ${testFiles.size}: ${testFiles.map { it.name }}"
    }
  }

  fun checkHasGeneratedTestClass(className: String) {
    val generatedFile = testProjectDir.root.resolve(
      "$moduleName/build/generated/roborazzi/preview-screenshot/debug/com/github/takahirom/roborazzi/$className.kt"
    )
    assert(generatedFile.exists()) {
      "Expected generated test class $className.kt to exist at ${generatedFile.absolutePath}"
    }
  }

  fun readGeneratedTestClass(className: String): String {
    val generatedFile = testProjectDir.root.resolve(
      "$moduleName/build/generated/roborazzi/preview-screenshot/debug/com/github/takahirom/roborazzi/$className.kt"
    )
    assert(generatedFile.exists()) {
      "Expected generated test class $className.kt to exist at ${generatedFile.absolutePath}"
    }
    return generatedFile.readText()
  }
}
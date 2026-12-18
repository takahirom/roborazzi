package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.CaptureResults
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.rules.TemporaryFolder
import java.io.File

enum class BuildType {
  Build, BuildAndFail
}

class RoborazziGradleRootProject(val testProjectDir: TemporaryFolder) {
  init {
    File("./src/integrationTest/projects").copyRecursively(testProjectDir.root, true)
  }

  val appModule = AppModule(this, testProjectDir)
  val previewModule = PreviewModule(this, testProjectDir)
  val kmpLibraryModule = KmpLibraryModule(this, testProjectDir)

  fun runTask(
    task: String,
    buildType: BuildType,
    additionalParameters: Array<String>,
    gradleVersion: String? = null
  ): BuildResult {
    val buildResult = GradleRunner.create()
      .withProjectDir(testProjectDir.root)
      .withArguments(
        task,
        "--stacktrace",
        "--build-cache",
        "--info",
        *additionalParameters
      )
      .withPluginClasspath()
      .forwardStdOutput(System.out.writer())
      .forwardStdError(System.err.writer())
      .withEnvironment(
        mapOf(
          "ANDROID_HOME" to System.getenv("ANDROID_HOME"),
          "INTEGRATION_TEST" to "true",
          "ROBORAZZI_ROOT_PATH" to File("../..").absolutePath,
          "ROBORAZZI_INCLUDE_BUILD_ROOT_PATH" to File("..").absolutePath,
//          "GRADLE_USER_HOME" to File(testProjectDir.root, "gradle").absolutePath,
        )
      )
      // Only pin the Gradle distribution when a specific version is requested. When
      // null, TestKit uses the version that is running the build (the wrapper), so
      // existing tests keep their current behavior.
      .let { if (gradleVersion != null) it.withGradleVersion(gradleVersion) else it }
      .let {
        if (buildType == BuildType.BuildAndFail) {
          it.buildAndFail()
        } else {
          it.build()
        }
      }
    return buildResult
  }

  fun runMultipleKspTasks(vararg tasks: String): BuildResult {
    val buildResult = GradleRunner.create()
      .withProjectDir(testProjectDir.root)
      .withArguments(
        *tasks,
        "--stacktrace",
        "--build-cache",
        "--info"
      )
      .withPluginClasspath()
      .forwardStdOutput(System.out.writer())
      .forwardStdError(System.err.writer())
      .withEnvironment(
        mapOf(
          "ANDROID_HOME" to System.getenv("ANDROID_HOME"),
          "INTEGRATION_TEST" to "true",
          "ROBORAZZI_ROOT_PATH" to File("../..").absolutePath,
          "ROBORAZZI_INCLUDE_BUILD_ROOT_PATH" to File("..").absolutePath,
        )
      )
      .let {
        try {
          it.build()
        } catch (e: Exception) {
          // If build fails, we still want to examine the output
          it.buildAndFail()
        }
      }
    return buildResult
  }
}

class AppModule(val rootProject: RoborazziGradleRootProject, val testProjectDir: TemporaryFolder) {

  var buildDirName = "build"

  // When set, all tasks launched through this module run on the given Gradle
  // distribution (via GradleRunner.withGradleVersion). Null keeps the default
  // (the version running the integrationTest build, i.e. the wrapper).
  var gradleVersion: String? = null

  fun record(): BuildResult {
    val task = "recordRoborazziDebug"
    return runTask(task)
  }

  fun recordAndFail(vararg additionalParameters: String): BuildResult {
    val task = "recordRoborazziDebug"
    return runTask(task, BuildType.BuildAndFail, arrayOf(*additionalParameters))
  }

  fun recordWithParams(vararg additionalParameters: String): BuildResult {
    val task = "recordRoborazziDebug"
    return runTask(task, additionalParameters = arrayOf(*additionalParameters))
  }

  // Runs a task that is not a Roborazzi/test task at all (`help`). Used to prove that the
  // configuration-phase diagnostics fire regardless of which task was requested — nothing about
  // `help` touches the test task, so a failure here can only come from the configuration phase.
  fun helpAndFail(vararg additionalParameters: String): BuildResult {
    return runTask("help", BuildType.BuildAndFail, arrayOf(*additionalParameters))
  }

  fun helpWithParams(vararg additionalParameters: String): BuildResult {
    return runTask("help", additionalParameters = arrayOf(*additionalParameters))
  }

  fun recordWithCleanupOldScreenshots(): BuildResult {
    val task = "recordRoborazziDebug"
    return runTask(task, additionalParameters = arrayOf("-Proborazzi.cleanupOldScreenshots=true"))
  }

  fun recordWithFilter1(): BuildResult {
    val task = "recordRoborazziDebug"
    return runTask(
      task,
      additionalParameters = arrayOf(
        "--tests",
        "com.github.takahirom.integration_test_project.RoborazziTest.testCapture1"
      )
    )
  }

  fun recordWithFilter2(): BuildResult {
    val task = "recordRoborazziDebug"
    return runTask(
      task,
      additionalParameters = arrayOf(
        "--tests",
        "com.github.takahirom.integration_test_project.RoborazziTest.testCapture2"
      )
    )
  }

  fun recordRelease(): BuildResult {
    val task = "recordRoborazziRelease"
    return runTask(task)
  }

  // Records both the debug and release variants in a single Gradle invocation.
  // Used to exercise the multi-task scenario from
  // https://github.com/takahirom/roborazzi/issues/830 where multiple Roborazzi
  // test tasks run at once.
  fun recordDebugAndRelease(): BuildResult {
    buildGradle.addIncludeBuild()
    return rootProject.runTask(
      "app:recordRoborazziDebug",
      BuildType.Build,
      arrayOf("app:recordRoborazziRelease")
    )
  }

  fun unitTest(): BuildResult {
    val task = "testDebugUnitTest"
    return runTask(task)
  }

  fun recordWithScaleSize(): BuildResult {
    val task = "recordRoborazziDebug"
    return runTask(task, additionalParameters = arrayOf("-Proborazzi.record.resizeScale=0.5"))
  }

  fun recordWithCompareParameter(): BuildResult {
    val task = "recordRoborazziDebug"
    return runTask(task, additionalParameters = arrayOf("-Proborazzi.test.compare=true"))
  }

  fun recordWithSystemParameter(): BuildResult {
    val task = "testDebugUnitTest"
    return runTask(task, additionalParameters = arrayOf("-Proborazzi.test.record=true"))
  }

  fun verify(): BuildResult {
    val task = "verifyRoborazziDebug"
    return runTask(task)
  }

  fun verifyAndFail(vararg additionalParameters: String): BuildResult {
    val task = "verifyRoborazziDebug"
    return runTask(task, BuildType.BuildAndFail, arrayOf(*additionalParameters))
  }

  fun verifyWithConfigurationCache(): BuildResult {
    val task = "verifyRoborazziDebug"
    return runTask(task, additionalParameters = arrayOf("--configuration-cache"))
  }

  fun compareWithConfigurationCache(): BuildResult {
    val task = "compareRoborazziDebug"
    return runTask(task, additionalParameters = arrayOf("--configuration-cache"))
  }

  fun assertConfigurationCacheReused(output: String) {
    assert(output.contains("Reusing configuration cache.")) {
      "Configuration cache was not reused:\n" +
        output.lines().filter { it.contains("configuration cache", ignoreCase = true) }
          .joinToString("\n")
    }
  }

  fun BuildResult.shouldDetectChangedPngCapture() {
    assert(output.contains("png is changed"))
  }

  fun BuildResult.shouldDetectNonExistentPngCapture() {
    assert(output.contains(".png) was not found."))
  }

  fun verifyAndRecord(): BuildResult {
    val task = "verifyAndRecordRoborazziDebug"
    return runTask(task)
  }

  fun verifyAndRecordAndFail(): BuildResult {
    val task = "verifyAndRecordRoborazziDebug"
    return runTask(task, BuildType.BuildAndFail)
  }


  fun compare(): BuildResult {
    val task = "compareRoborazziDebug"
    return runTask(task)
  }

  fun compareWithCleanupOldScreenshots(): BuildResult {
    val task = "compareRoborazziDebug"
    return runTask(task, additionalParameters = arrayOf("-Proborazzi.cleanupOldScreenshots=true"))
  }

  fun clear(): BuildResult {
    val task = "clearRoborazziDebug"
    return runTask(task)
  }

  fun clean(): BuildResult {
    val task = "clean"
    return runTask(task)
  }

  fun compareWithSystemParameter(): BuildResult {
    val task = "testDebugUnitTest"
    return runTask(task, additionalParameters = arrayOf("-Proborazzi.test.compare=true"))
  }

  fun removeRoborazziOutputDir() {
    File(testProjectDir.root, "app/$buildDirName/outputs/roborazzi").deleteRecursively()
  }

  fun removeRoborazziAndIntermediateOutputDir() {
    File(testProjectDir.root, "app/$buildDirName/outputs/roborazzi").deleteRecursively()
    File(testProjectDir.root, "app/$buildDirName/intermediates/roborazzi").deleteRecursively()
  }

  fun assertNotSkipped(output: String) {
    assert(output.contains("testDebugUnitTest' is not up-to-date because"))
  }


  fun assertSkipped(output: String) {
    assert(output.contains("testDebugUnitTest UP-TO-DATE"))
  }

  fun assertFromCache(output: String) {
    assert(output.contains("testDebugUnitTest FROM-CACHE"))
  }

  private fun runTask(
    task: String,
    buildType: BuildType = BuildType.Build,
    additionalParameters: Array<String> = arrayOf()
  ): BuildResult {
    buildGradle.addIncludeBuild()

    val buildResult = rootProject.runTask(
      "app:" + task,
      buildType,
      additionalParameters,
      gradleVersion = gradleVersion
    )
    return buildResult
  }

  class BuildGradle(private val folder: TemporaryFolder) {
    private val PATH = "app/build.gradle.kts"
    var removeOutputDirBeforeTestTypeTask = false
    var customOutputDirPath: String? = null
    var customCompareOutputDirPath: String? = null
    var separateOutputDirs = false

    // When true, add the roborazzi-junit-platform-reporting dependency and switch the
    // unit test task to the JUnit Platform so captured images are published via
    // EngineExecutionListener.fileEntryPublished(). See RoborazziVintageTestEngine.
    var enableJUnitPlatformReporting = false

    // Only meaningful when enableJUnitPlatformReporting is true. When true, exclude the
    // stock junit-vintage engine so only roborazzi-vintage runs the tests. When false,
    // both engines discover the same tests (the documented double-execution footgun).
    var excludeVintageEngine = true

    // Only meaningful when enableJUnitPlatformReporting is true. When true, the unit test
    // task is switched to the JUnit Platform via useJUnitPlatform. When false, the
    // reporting dependency is on the classpath but the task keeps running plain JUnit4, so
    // roborazzi-vintage never runs (the "dependency present, platform not enabled" setup
    // mistake the plugin diagnoses).
    var applyJUnitPlatform = true

    // Only meaningful when enableJUnitPlatformReporting and applyJUnitPlatform are true.
    // When true, restrict execution to roborazzi-vintage via includeEngines instead of
    // excluding junit-vintage. This keeps the stock engine out of the execution set, so it
    // is a correct alternative setup the plugin must NOT flag. Takes precedence over
    // excludeVintageEngine.
    var includeRoborazziVintageEngine = false

    // Only meaningful when enableJUnitPlatformReporting and applyJUnitPlatform are true.
    // When true, emit `excludeEngines("roborazzi-vintage")`, so the stock junit-vintage
    // engine still runs the tests but roborazzi-vintage is filtered out of the execution
    // set. This is a misconfiguration: images are never published, yet there is no double
    // execution. The plugin must NOT report doubleExecution here (the old implementation
    // false-positived and errored); it should emit the engineNotSelected warning instead.
    // Placed before excludeVintageEngine in the when-branch so it wins over that flag's
    // default of true.
    var excludeRoborazziVintageEngine = false

    // Only meaningful when enableJUnitPlatformReporting and applyJUnitPlatform are true. When
    // true, the `tasks.withType<Test>()` block that calls useJUnitPlatform is wrapped in
    // `afterEvaluate { }`, mimicking a convention plugin that configures the test framework late.
    // The configuration-phase diagnostics must not false-positive on this: a hook that ran before
    // the user's afterEvaluate would still see a plain JUnit4 task and report notJUnitPlatform.
    var configureJUnitPlatformInAfterEvaluate = false

    // Only meaningful when enableJUnitPlatformReporting is true. When true, the reporting module
    // is declared on a custom configuration that `testRuntimeOnly` merely extends from, instead of
    // on a test configuration directly. `Configuration.getDependencies()` is declared-only (it
    // does not include inherited dependencies), so the plugin's configuration-phase
    // declared-dependency scan cannot see the module here, while the resolved test runtime
    // classpath still contains its jar. That is the shape of the case the configuration-phase
    // layer is blind to by design — a module that arrives without a direct test-scoped
    // declaration, as also happens when another library brings it in transitively — so it is what
    // exercises the execution-time backstop layer.
    var declareJUnitPlatformReportingIndirectly = false

    // Only meaningful when enableJUnitPlatformReporting is true. When set, the JUnit BOM of this
    // version is added to the test dependencies, so the JUnit Platform resolves to its version
    // instead of the 1.12.x that the reporting module is compiled against.
    var junitBomVersion: String? = null

    init {
      addIncludeBuild()
    }

    fun addIncludeBuild() {
      folder.root.resolve(PATH).delete()
      val buildFile = folder.newFile(PATH)
      buildFile.writeText(
        """
@Suppress("DSL_SCOPE_VIOLATION") // TODO: Remove once KTIJ-19369 is fixed
plugins {
  id("com.android.application")
  id("org.jetbrains.kotlin.android")
  id("io.github.takahirom.roborazzi")
}

android {
  namespace = "com.github.takahirom.integration_test_project"
  compileSdk = libs.versions.compileSdk.get().toInt()

  defaultConfig {
    applicationId = "com.github.takahirom.integration_test_project"
    minSdk = libs.versions.minSdk.get().toInt()
    targetSdk = libs.versions.targetSdk.get().toInt()
    versionCode = 1
    versionName = "1.0"

    vectorDrawables {
      useSupportLibrary = true
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    buildConfig = false
    resValues = false
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
    }
  }
//  packaging {
//    resources {
//      excludes += "/META-INF/{AL2.0,LGPL2.1}"
//    }
//  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
  }
}

dependencies {
  implementation(libs.roborazzi)
  implementation(libs.roborazzi.junit.rule)
  testImplementation(libs.robolectric)

  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity)
//  implementation(libs.androidx.activity.compose)
//  implementation(libs.androidx.compose.ui)
//  implementation(libs.androidx.compose.ui.graphics)
//  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  testImplementation(libs.junit)
  testImplementation(libs.androidx.test.ext.junit)
  testImplementation(libs.androidx.test.espresso.core)
//  testImplementation(platform(libs.androidx.compose.bom))
//  testImplementation(libs.androidx.compose.ui.test.junit4)
//  debugImplementation(libs.androidx.compose.ui.tooling)
//  debugImplementation(libs.androidx.compose.ui.test.manifest)
}
          """
      )
      if (removeOutputDirBeforeTestTypeTask) {
        buildFile.appendText(
          """
            tasks.withType<Test> {
              doLast {
                delete("build/outputs/roborazzi")
              }
            }
          """.trimIndent()
        )
      }
      if (customOutputDirPath != null) {
        buildFile.appendText(
          """
            roborazzi {
              outputDir.set(file("$customOutputDirPath"))
            }
            
          """.trimIndent()
        )
      }
      if (customCompareOutputDirPath != null) {
        buildFile.appendText(
          """
            roborazzi {
              compare {
                outputDir.set(file("$customCompareOutputDirPath"))
              }
            }

          """.trimIndent()
        )
      }
      if (separateOutputDirs) {
        buildFile.appendText(
          """
            roborazzi {
              separateOutputDirs.set(true)
            }

          """.trimIndent()
        )
      }
      if (enableJUnitPlatformReporting) {
        val junitBomDependency = junitBomVersion
          ?.let { "testImplementation(platform(\"org.junit:junit-bom:$it\"))" }
          .orEmpty()
        val reportingDependencyBlock = if (declareJUnitPlatformReportingIndirectly) {
          """
            val roborazziReportingIndirect by configurations.creating
            configurations.named("testRuntimeOnly") { extendsFrom(roborazziReportingIndirect) }

            dependencies {
              roborazziReportingIndirect("io.github.takahirom.roborazzi:roborazzi-junit-platform-reporting")
              testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.2")
              $junitBomDependency
            }
          """.trimIndent()
        } else {
          """
            dependencies {
              testImplementation("io.github.takahirom.roborazzi:roborazzi-junit-platform-reporting")
              testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.2")
              $junitBomDependency
            }
          """.trimIndent()
        }
        buildFile.appendText(
          """

            $reportingDependencyBlock

          """.trimIndent()
        )
        if (applyJUnitPlatform) {
          val excludeEnginesBlock = when {
            includeRoborazziVintageEngine ->
              """
              useJUnitPlatform {
                includeEngines("roborazzi-vintage")
              }
              """.trimIndent()

            excludeRoborazziVintageEngine ->
              """
              useJUnitPlatform {
                excludeEngines("roborazzi-vintage")
              }
              """.trimIndent()

            excludeVintageEngine ->
              """
              useJUnitPlatform {
                excludeEngines("junit-vintage")
              }
              """.trimIndent()

            else -> "useJUnitPlatform()"
          }
          val configureTestTasksBlock =
            """
            tasks.withType<Test>().configureEach {
              $excludeEnginesBlock
            }
            """.trimIndent()
          buildFile.appendText(
            if (configureJUnitPlatformInAfterEvaluate) {
              """

                afterEvaluate {
                  $configureTestTasksBlock
                }

              """.trimIndent()
            } else {
              """

                $configureTestTasksBlock

              """.trimIndent()
            }
          )
        }
      }
    }
  }

  fun checkResultFileExists(nameSuffix: String) {
    testProjectDir.root.resolve("app/$buildDirName/test-results/roborazzi/debug/results/").listFiles()
      .firstOrNull { it.name.endsWith(nameSuffix) }
      ?: error("File not found: $nameSuffix")
  }

  fun checkResultFileNotExists(nameSuffix: String) {
    testProjectDir.root.resolve("app/$buildDirName/test-results/roborazzi/debug/results/").listFiles()
      ?.firstOrNull { it.name.endsWith(nameSuffix) }
      ?.let {
        error("File exists: $nameSuffix")
      }
  }


  fun checkResultsSummaryFileNotExists() {
    val recordedFile =
      testProjectDir.root.resolve("app/$buildDirName/test-results/roborazzi/debug/results-summary.json")
    assert(!recordedFile.exists()) {
      "File exists: ${recordedFile.absolutePath}"
    }
  }

  fun checkResultsSummaryFileExists() {
    val recordedFile =
      testProjectDir.root.resolve("app/$buildDirName/test-results/roborazzi/debug/results-summary.json")
    assert(recordedFile.exists()) {
      "File not exists: ${recordedFile.absolutePath}"
    }
  }

  fun checkResultCount(
    recorded: Int = 0,
    added: Int = 0,
    changed: Int = 0,
    unchanged: Int = 0
  ) {
    val recordedFile =
      testProjectDir.root.resolve("app/$buildDirName/test-results/roborazzi/debug/results-summary.json")
    checkResultCount(recordedFile, recorded, added, changed, unchanged)
  }

  fun checkRecordedFileExists(path: String) {
    val recordedFile = testProjectDir.root.resolve(path)
    assert(recordedFile.exists()) {
      "File not exists: $path"
    }
  }

  fun getFileHash(path: String): Int {
    val recordedFile = testProjectDir.root.resolve(path)
    return recordedFile.readBytes().contentHashCode()
  }

  fun checkRecordedFileNotExists(path: String) {
    val recordedFile = testProjectDir.root.resolve(path)
    assert(!recordedFile.exists()) {
      "File exists: $path"
    }
  }

  fun changeBuildDir(buildDirName: String) {
    testProjectDir.root.resolve("gradle.properties").appendText(
      "\nbuildDir=$buildDirName"
    )
    this.buildDirName = buildDirName
  }

  fun changeScreen() {
    val file =
      testProjectDir.root.resolve("app/src/main/java/com/github/takahirom/integration_test_project/MainActivity.kt")
    file.writeText(
      """package com.github.takahirom.integration_test_project

import android.os.Bundle
import androidx.activity.ComponentActivity
import android.widget.TextView

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(TextView(this).apply{
      text = "■■■■■■■■■■■■■■■■  Roborazzi!!Detect this change!!!! ■■■■■■■■■■"
    })
  }
}
"""
    )
  }

  fun resetScreen() {
    val file =
      testProjectDir.root.resolve("app/src/main/java/com/github/takahirom/integration_test_project/MainActivity.kt")
    file.writeText(
      """package com.github.takahirom.integration_test_project

import android.os.Bundle
import androidx.activity.ComponentActivity
import android.widget.TextView

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(TextView(this).apply{
      text = "Hello World!"
    })
  }
}
"""
    )
  }

  fun addTest() {
    val originalFileText =
      testProjectDir.root.resolve("app/src/test/java/com/github/takahirom/integration_test_project/RoborazziTest.kt")
        .readText()
    val file =
      testProjectDir.root.resolve("app/src/test/java/com/github/takahirom/integration_test_project/AddedRoborazziTest.kt")
    file.writeText(originalFileText.replace("RoborazziTest", "AddedRoborazziTest"))
  }

  // Creates two test classes that share the same simple class name and method name
  // but live in different packages. Under the subdirectory naming strategies their
  // goldens land in different package directories but share a leaf file name, which
  // exercises the _compare/_actual collision scenario.
  fun addSameSimpleNameTestsInDifferentPackages() {
    listOf("pkga", "pkgb").forEach { pkg ->
      val file = testProjectDir.root.resolve(
        "app/src/test/java/com/github/takahirom/integration_test_project/$pkg/SameNameTest.kt"
      )
      file.parentFile.mkdirs()
      file.writeText(
        """
package com.github.takahirom.integration_test_project.$pkg

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.*
import com.github.takahirom.integration_test_project.MainActivity
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import android.content.ComponentName
import org.junit.Test
import org.junit.Rule
import org.robolectric.annotation.GraphicsMode

import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SameNameTest {

  @get:Rule val roborazziRule = RoborazziRule()
  init {
    com.github.takahirom.roborazzi.ROBORAZZI_DEBUG = true
  }
  @Test
  fun testCapture() {
    val appContext: Application = ApplicationProvider.getApplicationContext()
    Shadows.shadowOf(appContext.packageManager).addActivityIfNotPresent(
      ComponentName(
        appContext.packageName,
        MainActivity::class.java.name,
      )
    )
    ActivityScenario.launch(MainActivity::class.java)
    onView(ViewMatchers.isRoot()).captureRoboImage()
  }
}
    """
      )
    }
  }

  fun removeTests() {
    val file =
      testProjectDir.root.resolve("app/src/test/java/com/github/takahirom/integration_test_project")
    file.deleteRecursively()
  }

  fun addTestClass() {
    val file =
      testProjectDir.root.resolve("app/src/test/java/com/github/takahirom/integration_test_project/AddedClass.kt")
    file.parentFile.mkdirs()
    file.writeText(
      """
      |package com.github.takahirom.integration_test_project
      |import org.junit.Test
      |class AddedClass {
      |  @Test
      |  fun test() {
      |    println("test")
      |  }
      |}
    """.trimMargin()
    )
  }

  fun addRelativeFromContextRecordFilePathStrategyGradleProperty() {
    val file = testProjectDir.root.resolve("gradle.properties")
    file.appendText("\nroborazzi.record.filePathStrategy=relativePathFromRoborazziContextOutputDirectory")
  }

  fun addNamingStrategyGradleProperty(namingStrategy: String) {
    val file = testProjectDir.root.resolve("gradle.properties")
    file.appendText("\nroborazzi.record.namingStrategy=$namingStrategy")
  }

  fun removeCompareOutputDir() {
    if(!testProjectDir.root.resolve("app/build/custom_compare_outputDirectoryPath")
      .deleteRecursively()){
      throw IllegalStateException("Failed to delete custom_compare_outputDirectoryPath")
    }
  }

  fun addRuleTest() {
    val file =
      testProjectDir.root.resolve("app/src/test/java/com/github/takahirom/integration_test_project/RoborazziTest.kt")
    file.parentFile.mkdirs()
    file.writeText(
      """
package com.github.takahirom.integration_test_project

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.*
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import android.content.ComponentName
import org.junit.Test
import org.junit.Rule
import org.robolectric.annotation.GraphicsMode

import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RoborazziTest {

  @get:Rule val roborazziRule = RoborazziRule()
  init {
    com.github.takahirom.roborazzi.ROBORAZZI_DEBUG = true
  }
  @Test
  fun testCapture() {
    val appContext: Application = ApplicationProvider.getApplicationContext()
    Shadows.shadowOf(appContext.packageManager).addActivityIfNotPresent(
      ComponentName(
        appContext.packageName,
        MainActivity::class.java.name,
      )
    )
    ActivityScenario.launch(MainActivity::class.java)
    onView(ViewMatchers.isRoot()).captureRoboImage()
    onView(ViewMatchers.isRoot()).captureRoboImage()
  }
}
    """
    )
  }

  fun addTestCaptureWithCustomPathTest() {
    val file =
      testProjectDir.root.resolve("app/src/test/java/com/github/takahirom/integration_test_project/RoborazziTest.kt")
    file.parentFile.mkdirs()
    file.writeText(
      """
package com.github.takahirom.integration_test_project

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.*
import com.github.takahirom.roborazzi.RoborazziRule.CaptureType
import com.github.takahirom.roborazzi.RoborazziRule.Options
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import android.content.ComponentName
import java.io.File
import org.junit.Test
import org.junit.Rule
import org.robolectric.annotation.GraphicsMode

import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RoborazziTest {

  @get:Rule
  val roborazziRule = RoborazziRule(
    captureRoot = onView(isRoot()),
    options = Options(
      captureType = RoborazziRule.CaptureType.LastImage(),
      outputDirectoryPath = "${"$"}DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH/custom_outputDirectoryPath_from_rule",
      outputFileProvider = { description, directory, fileExtension ->
        File(
          directory,
          "custom_outputFileProvider-${"$"}{description.testClass.name}.${"$"}{description.methodName}.${"$"}fileExtension"
        )
      },
      roborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(
          outputDirectoryPath = "${"$"}DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH/custom_compare_outputDirectoryPath_from_rule",
        )
      )
    ),
  )
  init {
    com.github.takahirom.roborazzi.ROBORAZZI_DEBUG = true
  }
  
  @Test
  fun testCaptureWithCustomPath() {
    ActivityScenario.launch(MainActivity::class.java)
    onView(ViewMatchers.isRoot()).captureRoboImage(
      filePath = "${"$"}DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH/customdir/custom_file.png",
      roborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(
          outputDirectoryPath = "${"$"}DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH/custom_compare_outputDirectoryPath",
        )
      )
    )
  }
}
    """
    )
  }

  fun addMultipleTest() {
    val file =
      testProjectDir.root.resolve("app/src/test/java/com/github/takahirom/integration_test_project/RoborazziTest.kt")
    file.parentFile.mkdirs()
    file.writeText(
      """
package com.github.takahirom.integration_test_project

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.*
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import android.content.ComponentName
import org.junit.Test
import org.junit.Rule
import org.robolectric.annotation.GraphicsMode

import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RoborazziTest {

  @get:Rule val roborazziRule = RoborazziRule()
  init {
    com.github.takahirom.roborazzi.ROBORAZZI_DEBUG = true
  }
  @Test
  fun testCapture1() {
    val appContext: Application = ApplicationProvider.getApplicationContext()
    Shadows.shadowOf(appContext.packageManager).addActivityIfNotPresent(
      ComponentName(
        appContext.packageName,
        MainActivity::class.java.name,
      )
    )
    ActivityScenario.launch(MainActivity::class.java)
    onView(ViewMatchers.isRoot()).captureRoboImage()
  }

  @Test
  fun testCapture2() {
    val appContext: Application = ApplicationProvider.getApplicationContext()
    Shadows.shadowOf(appContext.packageManager).addActivityIfNotPresent(
      ComponentName(
        appContext.packageName,
        MainActivity::class.java.name,
      )
    )
    ActivityScenario.launch(MainActivity::class.java)
    onView(ViewMatchers.isRoot()).captureRoboImage()
  }
}
    """
    )
  }

  val buildGradle = BuildGradle(testProjectDir)
}

class KmpLibraryModule(
  val rootProject: RoborazziGradleRootProject,
  private val testProjectDir: TemporaryFolder
) {
  companion object {
    val moduleName = "sample-kmp-library"
  }

  fun build(): BuildResult {
    return runTask("build")
  }

  fun runHelp(): BuildResult {
    return runTask("tasks", "--all")
  }

  fun recordRoborazzi(): BuildResult {
    return runTask("recordRoborazziAndroidHostTest")
  }

  fun checkRecordedFileExists(expectedFileName: String) {
    val outputDir = testProjectDir.root.resolve("$moduleName/build/outputs/roborazzi")
    val files = outputDir.listFiles()?.map { it.name } ?: emptyList()
    assert(files.any { it.contains(expectedFileName) }) {
      "Expected file containing '$expectedFileName' not found in: $files"
    }
  }

  private fun runTask(
    task: String,
    vararg additionalArgs: String
  ): BuildResult {
    return rootProject.runTask(
      ":$moduleName:$task",
      BuildType.Build,
      arrayOf(*additionalArgs)
    )
  }
}

fun checkResultCount(
  recordedFile: File,
  recorded: Int = 0,
  added: Int = 0,
  changed: Int = 0,
  unchanged: Int = 0
) {
  val results = CaptureResults.fromJsonFile(recordedFile.absolutePath)
  assert(results.resultSummary.recorded == recorded) {
    "Expected count: $recorded, actual count: ${results.resultSummary.recorded} summary:${results.resultSummary}"
  }
  assert(results.resultSummary.added == added) {
    "Expected count: $added, actual count: ${results.resultSummary.added} summary:${results.resultSummary}"
  }
  assert(results.resultSummary.changed == changed) {
    "Expected count: $changed, actual count: ${results.resultSummary.changed} summary:${results.resultSummary}"
  }
  assert(results.resultSummary.unchanged == unchanged) {
    "Expected count: $unchanged, actual count: ${results.resultSummary.unchanged} summary:${results.resultSummary}"
  }
}

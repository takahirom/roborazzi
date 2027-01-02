package com.github.takahirom.roborazzi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.LocalSystemTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.SystemTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.annotations.ManualClockOptions
import com.github.takahirom.roborazzi.annotations.PreviewVideoOptions
import com.github.takahirom.roborazzi.annotations.RoboComposePreviewOptions
import io.github.takahirom.roborazzi.captureRoboImage
import io.github.takahirom.roborazzi.recordRoboVideo
import java.io.File
import java.util.Locale
import org.junit.rules.TestRule
import sergio.sastre.composable.preview.scanner.android.AndroidComposablePreviewScanner
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.android.screenshotid.AndroidPreviewScreenshotIdBuilder
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview

/**
 * DesktopComposePreviewTester allows you to define how Composable previews are
 * captured on the Compose Desktop (JVM) target, without Robolectric.
 *
 * The class that implements this interface should have a parameterless constructor.
 * You can set the custom tester class name in the
 * roborazzi.generateComposePreviewDesktopTests.testerQualifiedClassName property.
 * A new instance of the tester class is created for each test execution and preview
 * generation.
 *
 * Previews are scanned with ComposablePreviewScanner's `android` artifact, which is a
 * pure-JVM jar: it finds the multiplatform `androidx.compose.ui.tooling.preview.Preview`
 * annotation on the classpath, so previews declared in `commonMain` are captured too.
 */
@ExperimentalRoborazziApi
interface DesktopComposePreviewTester {
  data class Options(
    val testLifecycleOptions: TestLifecycleOptions = JUnit4TestLifecycleOptions(),
    val scanOptions: ScanOptions = ScanOptions(packages = emptyList()),
  ) {
    interface TestLifecycleOptions

    data class JUnit4TestLifecycleOptions(
      /**
       * Factory for the JUnit [TestRule] wrapped around each generated test
       * (e.g. a TestWatcher, retry rule, or environment setup). Unlike the
       * Robolectric tester there is no compose rule factory: Compose Desktop's
       * test harness is function-scoped (`runDesktopComposeUiTest`), not rule-based.
       */
      val testRuleFactory: () -> TestRule = { TestRule { base, _ -> base } },
    ) : TestLifecycleOptions

    data class ScanOptions(
      /**
       * The packages to scan for composable previews.
       */
      val packages: List<String>,
      /**
       * Whether to include private previews in the scan.
       */
      val includePrivatePreviews: Boolean = false,
      /**
       * Filter for composable previews by annotation.
       */
      val annotationFilter: AnnotationFilter? = null,
      /**
       * The packages to exclude from the scan.
       */
      val excludePackages: List<String> = emptyList(),
    ) {
      @Deprecated(
        message = "Kept for binary compatibility.",
        level = DeprecationLevel.HIDDEN
      )
      constructor(
        packages: List<String>,
        includePrivatePreviews: Boolean = false,
        annotationFilter: AnnotationFilter? = null,
      ) : this(
        packages = packages,
        includePrivatePreviews = includePrivatePreviews,
        annotationFilter = annotationFilter,
        excludePackages = emptyList(),
      )

      @Deprecated(
        message = "Kept for binary compatibility.",
        level = DeprecationLevel.HIDDEN
      )
      fun copy(
        packages: List<String> = this.packages,
        includePrivatePreviews: Boolean = this.includePrivatePreviews,
        annotationFilter: AnnotationFilter? = this.annotationFilter,
      ): ScanOptions = copy(
        packages = packages,
        includePrivatePreviews = includePrivatePreviews,
        annotationFilter = annotationFilter,
        excludePackages = this.excludePackages,
      )
    }
  }

  /**
   * Retrieves the options for the DesktopComposePreviewTester.
   */
  fun options(): Options = defaultOptionsFromPlugin

  /**
   * Retrieves the test parameters: one per preview, or one per
   * `@RoboComposePreviewOptions` manual clock variation of a preview.
   */
  fun testParameters(): List<DesktopPreviewTestParameter>

  /**
   * Performs a test for a single test parameter.
   * Note: This method will not be called on the same instance as [testParameters].
   */
  fun test(testParameter: DesktopPreviewTestParameter)

  companion object {
    // Should be replaced with the actual default options from the plugin.
    @InternalRoborazziApi
    var defaultOptionsFromPlugin = Options()
  }
}

/**
 * A single desktop preview test case.
 *
 * Deliberately not a data class so fields can be added without breaking binary
 * compatibility (no copy/componentN surface).
 */
@ExperimentalRoborazziApi
class DesktopPreviewTestParameter(
  val preview: ComposablePreview<AndroidPreviewInfo>,
  /**
   * The `@RoboComposePreviewOptions` manual clock variation this test captures,
   * or null for a plain single capture.
   */
  val manualClockOptions: ManualClockOptions? = null,
) {
  /**
   * Set when this test records the preview's `@RoboComposePreviewOptions.videoOptions` video
   * instead of capturing a still.
   */
  var videoOptions: PreviewVideoOptions? = null
    private set
  private var videoNameSuffix: String = ""

  /** The suffix this test adds to the preview's file name, before the extension. */
  internal fun variationSuffix(): String = buildString {
    if (manualClockOptions != null) {
      append("_TIME_${manualClockOptions.advanceTimeMillis}ms")
    }
    append(videoNameSuffix)
  }

  companion object {
    internal fun video(
      preview: ComposablePreview<AndroidPreviewInfo>,
      videoOptions: PreviewVideoOptions,
      index: Int,
    ): DesktopPreviewTestParameter = DesktopPreviewTestParameter(preview).apply {
      this.videoOptions = videoOptions
      videoNameSuffix = previewVideoNameSuffix(index)
    }
  }

  /**
   * Used as the JUnit Parameterized test name, so each manual clock variation
   * appears as its own test.
   */
  override fun toString(): String {
    return buildString {
      append(preview)
      append(variationSuffix())
    }
  }
}

/**
 * Default implementation of [DesktopComposePreviewTester].
 *
 * Customize the capture behavior by passing a [Capturer]: it receives the raw
 * [ComposeUiTest] scope, so anything possible inside `runDesktopComposeUiTest`
 * (mainClock control, interactions, wrapping the content in a theme) stays possible.
 * If you need to change scanning or the file naming as well, implement
 * [DesktopComposePreviewTester] by delegating to this class and override the
 * corresponding method.
 */
@OptIn(InternalRoborazziApi::class)
@ExperimentalRoborazziApi
class DefaultDesktopComposePreviewTester(
  private val options: DesktopComposePreviewTester.Options =
    DesktopComposePreviewTester.defaultOptionsFromPlugin,
  private val capturer: Capturer = DefaultCapturer(),
) : DesktopComposePreviewTester {

  /**
   * Interface for customizing the capture behavior.
   * The receiver is the [ComposeUiTest] scope of `runDesktopComposeUiTest`.
   */
  @OptIn(ExperimentalTestApi::class)
  fun interface Capturer {
    fun ComposeUiTest.capture(parameter: CaptureParameter)
  }

  /**
   * Parameters for capturing a preview screenshot.
   *
   * [content] is the fully decorated composable to render: the raw [preview] wrapped
   * with the `@Preview` annotation options (requiredSize for widthDp/heightDp, a
   * background for showBackground/backgroundColor, [LocalDensity] for fontScale and
   * [LocalSystemTheme] for the dark uiMode bit). Custom [Capturer] implementations
   * should call `setContent(parameter.content)` (not `parameter.preview`) so these
   * options are honored; [preview] is kept only for naming/reference.
   *
   * [manualClockOptions] is set when the preview is annotated with
   * [RoboComposePreviewOptions] and this capture is one of its time-based variations;
   * the tester has already set `mainClock.autoAdvance = false` in that case.
   */
  data class CaptureParameter(
    val preview: ComposablePreview<AndroidPreviewInfo>,
    val filePath: String,
    val roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
    val manualClockOptions: ManualClockOptions? = null,
    val content: @Composable () -> Unit = { preview() },
  )

  /**
   * Default implementation of [Capturer].
   */
  class DefaultCapturer : Capturer {
    @OptIn(ExperimentalTestApi::class)
    override fun ComposeUiTest.capture(parameter: CaptureParameter) {
      setContent(parameter.content)
      advanceMainClockFor(parameter)
      onRoot().captureRoboImage(
        filePath = parameter.filePath,
        roborazziOptions = parameter.roborazziOptions,
      )
    }
  }

  override fun options(): DesktopComposePreviewTester.Options = options

  override fun testParameters(): List<DesktopPreviewTestParameter> {
    val scanOptions = options().scanOptions
    val scanner = AndroidComposablePreviewScanner()
      .let {
        if (scanOptions.excludePackages.isNotEmpty()) {
          it.scanPackageTrees(
            include = scanOptions.packages,
            exclude = scanOptions.excludePackages,
          )
        } else {
          it.scanPackageTrees(*scanOptions.packages.toTypedArray())
        }
      }
      .let {
        if (scanOptions.includePrivatePreviews) {
          it.includePrivatePreviews()
        } else {
          it
        }
      }
    val previews = when (val filter = scanOptions.annotationFilter) {
      is AnnotationFilter.Exclude -> scanner.excludeIfAnnotatedWithAnyOf(
        *filter.annotations.toAnnotationClasses()
      )

      is AnnotationFilter.Include -> scanner.includeIfAnnotatedWithAnyOf(
        *filter.annotations.toAnnotationClasses()
      )

      null -> scanner
    }.getPreviews()

    // One test parameter per @RoboComposePreviewOptions manual clock variation, so
    // each variation runs (and is reported) as its own test, matching the
    // Robolectric preview tests.
    return previews.flatMap { preview ->
      val annotationOptions = annotationOptionsFor(preview)
      val videos = annotationOptions.videoOptions
      videos.validate("${preview.declaringClass}.${preview.methodName}")
      // Like manualClockOptions, videos replace the plain screenshot instead of adding to it.
      (annotationOptions.manualClockOptions.map { manualClockOptions ->
        DesktopPreviewTestParameter(
          preview = preview,
          manualClockOptions = manualClockOptions,
        )
      } + videos.mapIndexed { index, video ->
        DesktopPreviewTestParameter.video(preview, video, index)
      }).ifEmpty { listOf(DesktopPreviewTestParameter(preview = preview)) }
    }
  }

  @OptIn(ExperimentalTestApi::class)
  override fun test(testParameter: DesktopPreviewTestParameter) {
    val preview = testParameter.preview
    val manualClockOptions = testParameter.manualClockOptions
    val pathPrefix =
      if (roborazziRecordFilePathStrategy() == RoborazziRecordFilePathStrategy.RelativePathFromCurrentDirectory) {
        roborazziSystemPropertyOutputDirectory() + File.separator
      } else {
        ""
      }
    // Same naming as the Robolectric preview tests (FQCN + screenshot id +
    // _TIME_Xms variation suffix), so the same preview produces the same file
    // name on Android and desktop.
    val name = roborazziDefaultNamingStrategy().generateOutputName(
      preview.declaringClass,
      createScreenshotIdFor(preview)
    )
    val videoOptions = testParameter.videoOptions
    val filePath = "$pathPrefix$name${testParameter.variationSuffix()}." +
      (videoOptions?.format?.extension ?: provideRoborazziContext().imageExtension)

    roborazziDebugLog {
      "DefaultDesktopComposePreviewTester.test():\n" +
        "  filePathStrategy: ${roborazziRecordFilePathStrategy()}\n" +
        "  outputDirectory: ${roborazziSystemPropertyOutputDirectory()}\n" +
        "  pathPrefix: \"$pathPrefix\"\n" +
        "  name: \"$name\"\n" +
        "  manualClockOptions: $manualClockOptions\n" +
        "  imageExtension: ${provideRoborazziContext().imageExtension}\n" +
        "  filePath: $filePath"
    }

    val parameter = CaptureParameter(
      preview = preview,
      filePath = filePath,
      manualClockOptions = manualClockOptions,
      content = decoratedPreviewContent(preview),
    )

    val previewInfo = preview.previewInfo
    // Density is kept at 1f (see decoratedPreviewContent), so 1dp == 1px. Enlarge the
    // default 1024x768 raster surface only when the requested size would not fit, so
    // captureToImage() can crop the full requiredSize root bounds.
    val surfaceWidth = if (previewInfo.widthDp > 0) maxOf(DEFAULT_SURFACE_WIDTH, previewInfo.widthDp) else DEFAULT_SURFACE_WIDTH
    val surfaceHeight = if (previewInfo.heightDp > 0) maxOf(DEFAULT_SURFACE_HEIGHT, previewInfo.heightDp) else DEFAULT_SURFACE_HEIGHT

    // Locale on desktop is read from java.util.Locale.getDefault() (there is no
    // LocalLocale), so set it before composing and restore it afterwards. The JVM
    // default locale is process-global, so captures are serialized under a lock to
    // stay correct if tests ever run concurrently in one JVM.
    synchronized(localeCaptureLock) {
      val localeToApply = parseAndroidLocale(previewInfo.locale)
      val previousLocale = Locale.getDefault()
      if (localeToApply != null) {
        Locale.setDefault(localeToApply)
      }
      try {
        runDesktopComposeUiTest(width = surfaceWidth, height = surfaceHeight) {
          if (videoOptions != null) {
            // Recorded directly (a custom Capturer only knows how to capture stills). The clip
            // length is fixed by the annotation; do not keep recording until the UI settles.
            val recordVideoOptions =
              RoboVideoOptions(fps = videoOptions.fps, settleTimeoutMillis = 0)
            onRoot().recordRoboVideo(
              composeUiTest = this,
              filePath = filePath,
              videoOptions = recordVideoOptions,
              setup = { setContent(parameter.content) },
            ) {
              // Whole frames only, so the last frame plays for as long as it covered.
              delay(recordVideoOptions.durationInWholeFramesMillis(videoOptions.durationMillis))
            }
            return@runDesktopComposeUiTest
          }
          if (manualClockOptions != null) {
            mainClock.autoAdvance = false
          }
          with(capturer) { capture(parameter) }
        }
      } finally {
        if (localeToApply != null) {
          Locale.setDefault(previousLocale)
        }
      }
    }
  }

  /**
   * Wraps the raw preview with its `@Preview` annotation options. The `device` option is
   * not applicable on desktop and is ignored.
   */
  @OptIn(InternalComposeUiApi::class)
  private fun decoratedPreviewContent(
    preview: ComposablePreview<AndroidPreviewInfo>
  ): @Composable () -> Unit {
    val info = preview.previewInfo
    val widthDp = info.widthDp
    val heightDp = info.heightDp
    val fontScale = info.fontScale
    val showBackground = info.showBackground
    val backgroundColor = info.backgroundColor
    // android.content.res.Configuration is Android-only, so its UI_MODE_NIGHT_MASK
    // (0x30) and UI_MODE_NIGHT_YES (0x20) constants are inlined here.
    val nightMode = (info.uiMode and UI_MODE_NIGHT_MASK) == UI_MODE_NIGHT_YES

    return {
      val sizeModifier = when {
        // widthDp/heightDp > 0 means specified; -1/unset keeps wrap-content behavior.
        widthDp > 0 && heightDp > 0 -> Modifier.requiredSize(widthDp.dp, heightDp.dp)
        widthDp > 0 -> Modifier.requiredWidth(widthDp.dp)
        heightDp > 0 -> Modifier.requiredHeight(heightDp.dp)
        else -> Modifier
      }
      val backgroundModifier = if (showBackground) {
        // Match the Android semantics: default to white when no color is specified.
        val color = if (backgroundColor != 0L) Color(backgroundColor.toInt()) else Color.White
        Modifier.background(color)
      } else {
        Modifier
      }
      val body: @Composable () -> Unit = {
        if (sizeModifier == Modifier && backgroundModifier == Modifier) {
          preview()
        } else {
          Box(modifier = sizeModifier.then(backgroundModifier)) {
            preview()
          }
        }
      }
      val providedValues = buildList {
        // DeviceConfigurationOverride.FontScale throws on desktop, so drive fontScale
        // (and keep density at 1f) via LocalDensity instead.
        if (fontScale != 1f) add(LocalDensity provides Density(1f, fontScale))
        // Provide the dark theme only when the night bit is set; otherwise leave the
        // default so isSystemInDarkTheme() and resource qualifiers behave normally.
        if (nightMode) add(LocalSystemTheme provides SystemTheme.Dark)
      }
      if (providedValues.isEmpty()) {
        body()
      } else {
        CompositionLocalProvider(*providedValues.toTypedArray()) {
          body()
        }
      }
    }
  }

  private fun annotationOptionsFor(preview: ComposablePreview<AndroidPreviewInfo>): RoboComposePreviewOptions {
    // Look up the annotation via reflection instead of preview.getAnnotation()
    // for the same reason as the Robolectric tester:
    // https://github.com/takahirom/roborazzi/pull/633#discussion_r1946472486
    val declaringClass = loadDeclaringClass(preview.declaringClass) ?: return RoboComposePreviewOptions()
    val candidates = declaringClass.declaredMethods.filter { it.name == preview.methodName }
    val method = when {
      candidates.size <= 1 -> candidates.firstOrNull()
      else ->
        // Disambiguate overloaded previews with the scanner's parameter type info.
        candidates.firstOrNull { candidate ->
          preview.methodParametersType.isNotEmpty() &&
            candidate.parameterTypes.any { preview.methodParametersType.contains(it.simpleName) }
        } ?: candidates.first()
    }
    return method?.getAnnotation(RoboComposePreviewOptions::class.java)
      ?: RoboComposePreviewOptions()
  }

  /**
   * Loads the preview's declaring class. The scanner reports a canonical-style name
   * (`com.example.Outer.Inner`), while `loadClass` needs the binary name
   * (`com.example.Outer${'$'}Inner`), so retry with `$` separators for nested classes.
   */
  private fun loadDeclaringClass(className: String): Class<*>? {
    var candidate = className
    while (true) {
      try {
        return loadClassWithoutBinding(candidate)
      } catch (e: ClassNotFoundException) {
        val lastDot = candidate.lastIndexOf('.')
        if (lastDot < 0) return null
        candidate = candidate.substring(0, lastDot) + '$' + candidate.substring(lastDot + 1)
      }
    }
  }

  private fun createScreenshotIdFor(preview: ComposablePreview<AndroidPreviewInfo>) =
    AndroidPreviewScreenshotIdBuilder(preview).ignoreClassName().build()

  private fun List<String>.toAnnotationClasses(): Array<Class<out Annotation>> {
    return map { annotationClassName ->
      try {
        val clazz = loadClassWithoutBinding(annotationClassName)
        if (!clazz.isAnnotation) {
          throw IllegalArgumentException("The class $annotationClassName is not an annotation")
        }
        @Suppress("UNCHECKED_CAST")
        clazz as Class<out Annotation>
      } catch (e: ClassNotFoundException) {
        throw IllegalArgumentException("The annotation class $annotationClassName not found", e)
      }
    }.toTypedArray()
  }
}

/**
 * Advances the main clock for the current `@RoboComposePreviewOptions` manual clock
 * variation, if any. Custom [DefaultDesktopComposePreviewTester.Capturer]
 * implementations should call this after `setContent` — otherwise time-suffixed
 * captures would all show the initial state, because the tester disables
 * `mainClock.autoAdvance` for manual clock variations.
 */
@ExperimentalRoborazziApi
@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.advanceMainClockFor(parameter: DefaultDesktopComposePreviewTester.CaptureParameter) {
  parameter.manualClockOptions?.let { manualClockOptions ->
    mainClock.advanceTimeBy(manualClockOptions.advanceTimeMillis)
  }
}

// The JVM default locale is process-global; see the locale handling in test().
private val localeCaptureLock = Any()

// Default raster surface size of runDesktopComposeUiTest(width = 1024, height = 768).
private const val DEFAULT_SURFACE_WIDTH = 1024
private const val DEFAULT_SURFACE_HEIGHT = 768

// android.content.res.Configuration is Android-only. These mirror its
// UI_MODE_NIGHT_MASK / UI_MODE_NIGHT_YES constant values for use on desktop.
private const val UI_MODE_NIGHT_MASK = 0x30
private const val UI_MODE_NIGHT_YES = 0x20

/**
 * Parses an Android-style `@Preview` locale string into a [Locale], or null when blank.
 * Accepts language only ("ja"), the Android resource region form ("ja-rJP") and the
 * BCP47-ish form ("ja-JP").
 */
internal fun parseAndroidLocale(locale: String): Locale? {
  if (locale.isBlank()) return null
  val parts = locale.split("-", "_")
  val language = parts[0]
  val region = parts.getOrNull(1)?.removePrefix("r")
  return if (region.isNullOrBlank()) {
    Locale(language)
  } else {
    Locale(language, region)
  }
}

@InternalRoborazziApi
fun getDesktopComposePreviewTester(testerQualifiedClassName: String): DesktopComposePreviewTester {
  val customTesterClass = try {
    loadClassWithoutBinding(testerQualifiedClassName)
  } catch (e: ClassNotFoundException) {
    throw IllegalArgumentException("The class $testerQualifiedClassName not found", e)
  }
  if (!DesktopComposePreviewTester::class.java.isAssignableFrom(customTesterClass)) {
    throw IllegalArgumentException("The class $testerQualifiedClassName must implement DesktopComposePreviewTester")
  }
  return customTesterClass.getDeclaredConstructor().newInstance() as DesktopComposePreviewTester
}

/**
 * Loads a project class (a preview's declaring class, a custom tester or annotation).
 *
 * `ClassLoader.loadClass` is used rather than `Class.forName`: `Class.forName` also records
 * [classLoader] as an initiating loader of the class, binding the name to that class for the
 * loader's lifetime, which gets in the way of tools that keep a JVM warm and swap project classes
 * between runs. The Android preview scanner support loads classes the same way.
 */
internal fun loadClassWithoutBinding(
  className: String,
  classLoader: ClassLoader = checkNotNull(DesktopClassLoadingAnchor::class.java.classLoader),
): Class<*> = classLoader.loadClass(className)

// Resolves classes with the same loader as this file.
private object DesktopClassLoadingAnchor

// Keep in sync with the Android preview tests in roborazzi-compose-preview-scanner-support,
// so a preview's videos get the same file names on both platforms.

/**
 * The file name suffix of the preview video at [index]: `_video`, then `_video_2`, `_video_3`, ...
 * like repeated `captureRoboImage()` calls.
 */
private fun previewVideoNameSuffix(index: Int): String =
  if (index == 0) "_video" else "_video_${index + 1}"

private fun Array<PreviewVideoOptions>.validate(previewName: String) {
  forEach {
    require(it.durationMillis > 0 && it.fps in 1..100) {
      "$previewName: PreviewVideoOptions needs durationMillis > 0 and fps in 1..100 " +
        "(durationMillis=${it.durationMillis}, fps=${it.fps})."
    }
  }
}

package com.github.takahirom.roborazzi

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.github.takahirom.roborazzi.ComposePreviewTester.TestParameter
import com.github.takahirom.roborazzi.ComposePreviewTester.TestParameter.JUnit4TestParameter.AndroidPreviewJUnit4TestParameter
import com.github.takahirom.roborazzi.annotations.ManualClockOptions
import com.github.takahirom.roborazzi.annotations.PreviewVideoOptions
import com.github.takahirom.roborazzi.annotations.RoboComposePreviewOptions
import com.github.takahirom.roborazzi.annotations.INHERIT_RENDER_SCALE
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.rules.TestWatcher
import org.robolectric.RuntimeEnvironment
import sergio.sastre.composable.preview.scanner.android.AndroidComposablePreviewScanner
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.android.device.domain.RobolectricDeviceQualifierBuilder
import sergio.sastre.composable.preview.scanner.android.screenshotid.AndroidPreviewScreenshotIdBuilder
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview

// For Generated junit4 tests
interface RoborazziComposePreviewTestCategory

/**
 * Applies the standard Android preview configuration before the generated test's rule chain
 * launches its activity, and records the scale the capture is expected to run at.
 *
 * Custom tester implementations retain their own configuration lifecycle, so only the expectation
 * is recorded for them: they resolve and apply the scale themselves.
 */
@InternalRoborazziApi
@OptIn(ExperimentalRoborazziApi::class)
fun createRoborazziPreviewConfigurationRule(
  tester: ComposePreviewTester<*>,
  testParameter: TestParameter<*>,
): TestRule {
  if (testParameter !is AndroidPreviewJUnit4TestParameter) {
    return TestRule { base, _ -> base }
  }
  // Only the preview's own override is recorded: what the tester reports in options() is exactly
  // what the verification has to catch, and without an override the plugin value already applies.
  // It is read when the test runs so that an invalid annotation fails the test that declares it.
  val declaredScale = { testParameter.preview.declaredRenderScaleOrNull() }
  if (tester !is AndroidComposePreviewTester) {
    return TestRule { base, _ ->
      object : org.junit.runners.model.Statement() {
        override fun evaluate() {
          RenderScaleVerification.expect(declaredScale())
          try {
            base.evaluate()
          } finally {
            RenderScaleVerification.clearExpectation()
          }
        }
      }
    }
  }
  return TestRule { base, _ ->
    object : org.junit.runners.model.Statement() {
      override fun evaluate() {
        val qualifiers = RuntimeEnvironment.getQualifiers()
        val fontScale = RuntimeEnvironment.getFontScale()
        try {
          // A blank device is relative to the original @Config, not a density already scaled
          // by this rule. Reuse this baseline when capture reapplies the preview settings.
          testParameter.renderScaleBaseConfiguration = android.content.res.Configuration(
            android.content.res.Resources.getSystem().configuration
          )
          RenderScaleVerification.expect(declaredScale())
          testParameter.preview.toRoborazziComposeOptions(
            testParameter.preview.effectiveRenderScale(tester.options().renderScale),
            testParameter.renderScaleBaseConfiguration
          ).applySetup()
          base.evaluate()
        } finally {
          testParameter.renderScaleBaseConfiguration = null
          RenderScaleVerification.clearExpectation()
          RuntimeEnvironment.setQualifiers(qualifiers)
          if (RuntimeEnvironment.getFontScale() != fontScale) {
            RuntimeEnvironment.setFontScale(fontScale)
          }
        }
      }
    }
  }
}

@ExperimentalRoborazziApi
fun ComposablePreview<AndroidPreviewInfo>.captureRoboImage(
  filePath: String,
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  roborazziComposeOptions: RoborazziComposeOptions = this.toRoborazziComposeOptions(),
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  val composablePreview = this
  captureRoboImage(filePath, roborazziOptions, roborazziComposeOptions) {
    composablePreview()
  }
}

/**
 * The [ComposeTestRule] registered through [RoborazziComposeOptions.Builder.composeTestRule], or
 * null when these options carry none.
 */
@ExperimentalRoborazziApi
fun RoborazziComposeOptions.composeTestRuleOrNull(): ComposeTestRule? =
  allOptions().filterIsInstance<RoborazziComposeTestRuleOption>().lastOrNull()?.rule

/**
 * Records this preview as a video (an animated image), the video counterpart of [captureRoboImage].
 * Only the preview itself is recorded (the same view [captureRoboImage] captures), so the video
 * has the framing of the still screenshot. As in [captureRoboImage], frames taken while a dialog or
 * another window is open record the whole screen instead, so the dialog appears in the video.
 *
 * The preview is rendered with [roborazziComposeOptions], and its Compose clock is driven through
 * [composeRule]. Any rule of the running test works, for example `createEmptyComposeRule()`; it
 * does not have to be the rule that launches the activity. By default it is the rule registered in
 * [roborazziComposeOptions]. [block] runs with the Compose clock paused; call `delay()` in it to
 * advance virtual time. The preview is composed inside the recording, so its entrance animations
 * are captured. Recording continues after [block] until the UI settles.
 *
 * As in [captureRoboImage], the capture options of [roborazziComposeOptions] run before the first
 * frame, so for example `manualAdvance` advances the clock before recording starts.
 *
 * Like [recordScreenRoboVideo], the recording is compared with the golden video in compare/verify
 * mode, and this is a no-op when the Roborazzi task is disabled.
 */
@ExperimentalRoborazziApi
fun ComposablePreview<AndroidPreviewInfo>.recordRoboVideo(
  filePath: String,
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  roborazziComposeOptions: RoborazziComposeOptions = this.toRoborazziComposeOptions(),
  composeRule: ComposeTestRule? = roborazziComposeOptions.composeTestRuleOrNull(),
  block: RoboVideoRecorderScope.() -> Unit = {},
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  val rule = requireNotNull(composeRule) {
    "recordRoboVideo needs a ComposeTestRule. Pass composeRule or add one to " +
      "roborazziComposeOptions with composeTestRule(...)."
  }
  val composablePreview = this
  @OptIn(InternalRoborazziApi::class)
  runWithRoborazziComposeActivity(
    roborazziComposeOptions = roborazziComposeOptions,
    content = { composablePreview() },
  ) { scenario, configuredContent ->
    recordViewRoboVideoAfterSetup(
      composeRule = rule,
      file = fileWithRecordFilePathStrategy(filePath),
      videoOptions = videoOptions,
      roborazziOptions = roborazziOptions,
      // Installed while the clock is paused and before frame 0, so the first frame shows the
      // preview and its entrance animations are recorded.
      setup = {
        scenario.setRoborazziContent(configuredContent)
        rule.waitForIdle()
        roborazziComposeOptions.beforeCapture()
      },
      viewProvider = { scenario.roborazziContentView() },
      block = block,
    )
  }
}

/**
 * The scale this preview is rendered at: its own [RoboComposePreviewOptions.renderScale] when it
 * declares one, otherwise [configuredScale] from the Gradle extension.
 *
 * A custom [ComposePreviewTester] that captures the preview itself has to resolve the scale with
 * this function, otherwise a per-preview override is silently ignored:
 * `preview.toRoborazziComposeOptions(preview.effectiveRenderScale(options().renderScale))`.
 */
@ExperimentalRoborazziApi
fun ComposablePreview<*>.effectiveRenderScale(configuredScale: Double): Double =
  declaredRenderScaleOrNull() ?: configuredScale

/** The [RoboComposePreviewOptions.renderScale] this preview declares, or null when it inherits. */
internal fun ComposablePreview<*>.declaredRenderScaleOrNull(): Double? {
  // getAnnotation() on the preview throws, see testParameters() for the same workaround.
  val annotated = declaringMethodOrNull()
    ?.getAnnotation(RoboComposePreviewOptions::class.java)
    ?.renderScale
    ?: INHERIT_RENDER_SCALE
  if (annotated == INHERIT_RENDER_SCALE) return null
  require(annotated.isFinite() && annotated > 0.0) {
    "renderScale must be finite and greater than 0, but $declaringClass.$methodName declares $annotated"
  }
  return annotated
}

/**
 * The method this preview was declared by, or null when it cannot be resolved.
 *
 * The scanner reports a canonical-style class name (`com.example.Outer.Inner`), while
 * `Class.forName` needs the binary name (`com.example.Outer$Inner`), so nested classes are
 * retried with `$` separators. Overloaded previews share a method name, so the candidate whose
 * source parameter types encode to the scanner's `methodParametersType` is the declaring one.
 */
private fun ComposablePreview<*>.declaringMethodOrNull(): java.lang.reflect.Method? {
  val declaring = loadDeclaringClass(declaringClass) ?: return null
  val candidates = declaring.declaredMethods.filter { it.name == methodName }
  if (candidates.size <= 1) return candidates.firstOrNull()
  // Overloads differ in their parameters only, so an exact signature match is the only safe
  // choice: a near match would read another overload's annotation.
  return candidates.firstOrNull { it.sourceParameterTypesAsString() == methodParametersType }
}

/**
 * The parameter types this method declares in the source, encoded the way the scanner encodes
 * [ComposablePreview.methodParametersType].
 */
private fun java.lang.reflect.Method.sourceParameterTypesAsString(): String {
  val types = genericParameterTypes.toMutableList()
  // The compiler appends a Composer and one or more int bitmasks (`$changed`, `$default`) to
  // every @Composable function, none of which the scanner reports.
  while (types.isNotEmpty() && types.last() == Integer.TYPE) {
    types.removeAt(types.lastIndex)
  }
  if (types.isNotEmpty() && (types.last() as? Class<*>)?.name == COMPOSER_CLASS_NAME) {
    types.removeAt(types.lastIndex)
  }
  return types.joinToString("_") { type ->
    type.typeName.replace(PACKAGE_PREFIX, "").replace(WHITESPACE, "_")
  }
}

private const val COMPOSER_CLASS_NAME = "androidx.compose.runtime.Composer"
private val PACKAGE_PREFIX = Regex("""\b[a-zA-Z_][a-zA-Z0-9_]*\.""")
private val WHITESPACE = Regex("""\s+""")

/**
 * Loads a class declaring a preview without running its static initializers.
 *
 * Only the class's methods and annotations are read here, and previews are scanned outside the
 * Robolectric sandbox, where initializers that touch the Android framework (for example a
 * top-level `val` built with `android.net.Uri.parse`) would throw.
 *
 * `ClassLoader.loadClass` is used rather than `Class.forName(name, false, loader)`: both skip
 * initialization, but `Class.forName` also records [classLoader] as an initiating loader of the
 * class, binding the name to that class for the loader's lifetime. Tools that keep a JVM warm and
 * swap project classes between runs, such as robolectric-daemon, then have to rebuild the whole
 * sandbox on every run.
 */
internal fun loadClassWithoutInitializing(
  className: String,
  classLoader: ClassLoader = checkNotNull(ClassLoadingAnchor::class.java.classLoader),
): Class<*> = classLoader.loadClass(className)

// Resolves classes with the same loader as this file.
private object ClassLoadingAnchor

private fun loadDeclaringClass(className: String): Class<*>? {
  var candidate = className
  while (true) {
    try {
      return loadClassWithoutInitializing(candidate)
    } catch (e: ClassNotFoundException) {
      val lastDot = candidate.lastIndexOf('.')
      if (lastDot < 0) return null
      candidate = candidate.substring(0, lastDot) + '$' + candidate.substring(lastDot + 1)
    }
  }
}

@ExperimentalRoborazziApi
fun ComposablePreview<AndroidPreviewInfo>.toRoborazziComposeOptions(): RoborazziComposeOptions =
  toRoborazziComposeOptions(renderScale = 1.0)

/**
 * Converts the preview's own `@Preview` settings into [RoborazziComposeOptions], scaling the
 * rendering density by [renderScale].
 *
 * The default [AndroidComposePreviewTester.test] already applies the scale configured in the
 * Gradle extension. Call this overload only when you implement `test()` yourself, passing
 * `options().renderScale` so that the configured scale is not lost.
 */
@ExperimentalRoborazziApi
fun ComposablePreview<AndroidPreviewInfo>.toRoborazziComposeOptions(
  renderScale: Double,
): RoborazziComposeOptions = toRoborazziComposeOptions(renderScale, baseConfiguration = null)

@OptIn(ExperimentalRoborazziApi::class)
private fun ComposablePreview<AndroidPreviewInfo>.toRoborazziComposeOptions(
  renderScale: Double,
  baseConfiguration: android.content.res.Configuration? = null,
): RoborazziComposeOptions {
  return RoborazziComposeOptions {
    if (renderScale == 1.0) {
      previewDevice(previewInfo.device)
    } else {
      addOption(PreviewRenderScaleOption(renderScale, previewInfo.device, baseConfiguration))
    }
    size(
      widthDp = previewInfo.widthDp, heightDp = previewInfo.heightDp
    )
    background(
      showBackground = previewInfo.showBackground, backgroundColor = previewInfo.backgroundColor
    )
    locale(previewInfo.locale)
    uiMode(previewInfo.uiMode)
    fontScale(previewInfo.fontScale)

    /*
    We don't specify `inspectionMode` by default.
    The default value for `inspectionMode` in Compose is `false`.
    This is to maintain higher fidelity in tests.
    If you encounter issues integrating the library, you can set `inspectionMode` to `true`.

    inspectionMode(true)
     */
  }
}


@Suppress("UnusedReceiverParameter")
@Deprecated(
  message = "Use previewInfo.toRoborazziComposeOptions().configured(scenario, composeContent) or ComposablePreview<AndroidPreviewInfo>.captureRoboImage() instead",
  replaceWith = ReplaceWith("previewInfo.toRoborazziComposeOptions().configured(scenario, composeContent)"),
  level = DeprecationLevel.ERROR
)
fun ComposablePreview<AndroidPreviewInfo>.applyToRobolectricConfiguration() {
  throw UnsupportedOperationException("Use previewInfo.toRoborazziComposeOptions().configured(scenario, composeContent) or ComposablePreview<AndroidPreviewInfo>.captureRoboImage() instead")
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.previewDevice(previewDevice: String): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposePreviewDeviceOption(previewDevice))
}

@ExperimentalRoborazziApi
data class RoborazziComposePreviewDeviceOption(private val previewDevice: String) :
  RoborazziComposeSetupOption {
  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    if (previewDevice.isNotBlank()) {
      // Requires `io.github.sergio-sastre.ComposablePreviewScanner:android:0.4.0` or later
      RobolectricDeviceQualifierBuilder.build(previewDevice)?.run {
        configBuilder.addRobolectricQualifier(this)
      }
    }
  }
}

/**
 * Accepts [ComposeTestRule] to support both v1 (`androidx.compose.ui.test.junit4`)
 * and v2 (`androidx.compose.ui.test.junit4.v2`) rule factories.
 *
 * The [ActivityScenario] driven by the rule is extracted at runtime via reflection
 * from the underlying `AndroidComposeTestRule.activityRule.scenario`.
 * - If the rule has no `activityRule` at all (e.g. `createEmptyComposeRule()` or a
 *   custom wrapper that does not expose `activityRule`), Roborazzi falls back to
 *   creating its own default [ActivityScenario], which is the designed behavior for
 *   such rules.
 * - If the rule exposes an `activityRule` but the scenario cannot be extracted from it,
 *   an [IllegalStateException] is thrown to avoid silently capturing a different
 *   activity than the one your rule is driving. In that case, pass the scenario
 *   explicitly via the [composeTestRule] overload that takes a scenario provider.
 */
@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.composeTestRule(
  composeTestRule: ComposeTestRule,
): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeTestRuleOption(composeTestRule))
}

/**
 * Kept for binary compatibility with the previous
 * `AndroidComposeTestRule<ActivityScenarioRule<out ComponentActivity>, *>` signature.
 * Hidden from source; new code resolves to the [ComposeTestRule] overload.
 */
@Deprecated(
  message = "Use the ComposeTestRule overload instead.",
  level = DeprecationLevel.HIDDEN
)
@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.composeTestRule(
  composeTestRule: AndroidComposeTestRule<ActivityScenarioRule<out ComponentActivity>, *>,
): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeTestRuleOption(composeTestRule))
}

/**
 * Explicit-scenario overload of [composeTestRule]. Use this when the [composeTestRule]
 * is a custom [ComposeTestRule] implementation whose backing [ActivityScenario] cannot
 * be discovered via reflection, or when you previously accessed
 * `composeTestRule.activityRule.scenario` directly on the concrete rule type.
 *
 * [activityScenarioProvider] is invoked lazily when the capture launches its activity
 * (not when the option is built), so it is safe to read `activityRule.scenario` inside
 * the provider even if the rule has not been applied yet at option-construction time.
 * The provided scenario is used as-is (reflection is skipped), so the captured
 * screenshot targets the exact activity the rule is driving. Note that Roborazzi
 * closes the scenario it captures with after the capture completes (to avoid activity
 * leaks), so the provided scenario will be closed as well.
 */
@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.composeTestRule(
  composeTestRule: ComposeTestRule,
  activityScenarioProvider: () -> ActivityScenario<out ComponentActivity>,
): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeTestRuleOption(composeTestRule, activityScenarioProvider))
}

@ExperimentalRoborazziApi
data class RoborazziComposeTestRuleOption(
  private val composeTestRule: ComposeTestRule,
  private val activityScenarioProvider: (() -> ActivityScenario<out ComponentActivity>)? = null,
) :
  RoborazziComposeActivityScenarioCreatorOption,
  RoborazziComposeCaptureOption {
  internal val rule: ComposeTestRule get() = composeTestRule

  /**
   * Kept for binary compatibility with the previous
   * `AndroidComposeTestRule<ActivityScenarioRule<out ComponentActivity>, *>` signature.
   * Hidden from source; new code resolves to the primary constructor.
   */
  @Deprecated(
    message = "Use the ComposeTestRule constructor instead.",
    level = DeprecationLevel.HIDDEN
  )
  constructor(
    composeTestRule: AndroidComposeTestRule<ActivityScenarioRule<out ComponentActivity>, *>,
  ) : this(composeTestRule, null)

  @OptIn(InternalRoborazziApi::class)
  override fun createScenario(chain: () -> ActivityScenario<out ComponentActivity>): ActivityScenario<out ComponentActivity> {
    // Highest priority: an explicitly supplied scenario skips reflection entirely.
    activityScenarioProvider?.let { return it() }
    val activityRuleMethod = try {
      composeTestRule.javaClass.getMethod("getActivityRule")
    } catch (_: NoSuchMethodException) {
      // The rule has no activityRule (e.g. createEmptyComposeRule() or a custom
      // wrapper that does not expose it). Falling back to the default scenario is
      // the designed behavior here, so just leave a debug log.
      roborazziDebugLog {
        "composeTestRule: ${composeTestRule.javaClass.name} does not expose " +
          "getActivityRule(); creating a default ActivityScenario instead."
      }
      return chain()
    }
    return extractActivityScenario(composeTestRule, activityRuleMethod)
  }

  override fun beforeCapture() {
    // Wait for Compose to be idle before capturing.
    // This is necessary because Compose's test clock is independent of
    // Espresso.onIdle() and ShadowLooper.idle().
    // Without this, composables that update state in onSizeChanged or similar
    // callbacks won't have their recomposition completed before capture.
    // See: https://github.com/takahirom/roborazzi/issues/768
    //
    // However, if ManualClockOptions is being used (autoAdvance = false),
    // the user is explicitly controlling timing, so we skip these calls
    // to avoid hanging on infinite animations like CircularProgressIndicator.
    if (composeTestRule.mainClock.autoAdvance) {
      // Advance effects before capture.
      // This ensures LaunchedEffects (e.g., focus requests) are executed.
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
    }
  }

  override fun afterCapture() {
  }
}

/**
 * Extracts [ActivityScenario] from the given [ComposeTestRule] via reflection.
 * Works with both v1 and v2 rule factories since both produce an
 * `AndroidComposeTestRule` exposing `getActivityRule()` returning an
 * `ActivityScenarioRule` with `getScenario()`.
 *
 * The rule is already known to expose [activityRuleMethod], so any failure past
 * this point is unexpected: continuing with a freshly created scenario would
 * silently capture a different activity than the one the rule is driving.
 * Therefore this throws instead of falling back.
 */
private fun extractActivityScenario(
  rule: ComposeTestRule,
  activityRuleMethod: java.lang.reflect.Method,
): ActivityScenario<out ComponentActivity> {
  val errorMessage = "Roborazzi: Could not extract the ActivityScenario from the given " +
    "ComposeTestRule (${rule.javaClass.name}) even though it exposes getActivityRule(). " +
    "Capturing would silently use a different activity than the one your rule is " +
    "driving. Please pass the scenario explicitly via " +
    "RoborazziComposeOptions.Builder.composeTestRule(composeTestRule) { activityScenario }, " +
    "or, for generated preview tests, via " +
    "ComposePreviewTester.Options.JUnit4TestLifecycleOptions.activityScenarioProvider."
  val scenario = try {
    val activityRule = activityRuleMethod.invoke(rule)
      ?: throw IllegalStateException(errorMessage)
    activityRule.javaClass.getMethod("getScenario").invoke(activityRule)
  } catch (e: IllegalStateException) {
    throw e
  } catch (e: Exception) {
    throw IllegalStateException(errorMessage, e)
  }
  if (scenario !is ActivityScenario<*>) {
    throw IllegalStateException(errorMessage)
  }
  @Suppress("UNCHECKED_CAST")
  return scenario as ActivityScenario<out ComponentActivity>
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.manualAdvance(
  composeTestRule: ComposeTestRule,
  advanceTimeMillis: Long
): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeManualAdvancePreviewOption(composeTestRule, advanceTimeMillis))
}

@ExperimentalRoborazziApi
data class RoborazziComposeManualAdvancePreviewOption(
  private val composeTestRule: ComposeTestRule,
  private val advanceTimeMillis: Long
) :
  RoborazziComposeSetupOption, RoborazziComposeCaptureOption {
  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    composeTestRule.mainClock.autoAdvance = false
  }

  override fun beforeCapture() {
    composeTestRule.mainClock.advanceTimeBy(advanceTimeMillis)
  }

  override fun afterCapture() {
    composeTestRule.mainClock.autoAdvance = true
  }
}


/**
 * ComposePreviewTester is an interface that allows you to define a custom test for a Composable preview.
 * The class that implements this interface should have a parameterless constructor.
 * You can set the custom tester class name in the roborazzi.generateComposePreviewRobolectricTests.testerQualifiedClassName property.
 * A new instance of the tester class is created for each test execution and preview generation.
 */
@ExperimentalRoborazziApi
interface ComposePreviewTester<TESTPARAMETER : TestParameter<*>> {
  data class Options(
    val testLifecycleOptions: TestLifecycleOptions = JUnit4TestLifecycleOptions(),
    val scanOptions: ScanOptions = ScanOptions(emptyList()),
    /**
     * Scales rendering density while preserving the preview's logical dp dimensions.
     * Override [options] with `super.options().copy(...)` so that the value configured in the
     * Gradle extension is preserved.
     */
    val renderScale: Double = 1.0,
  ) {
    init {
      require(renderScale.isFinite() && renderScale > 0.0) {
        "renderScale must be finite and greater than 0, but was $renderScale"
      }
    }

    interface TestLifecycleOptions

    @Suppress("UNCHECKED_CAST")
    data class JUnit4TestLifecycleOptions(
      /**
       * Factory to create the ComposeTestRule.
       * By default, creates a rule with StandardTestDispatcher for effect execution.
       *
       * Accepts [ComposeContentTestRule] to support both v1 and v2 AndroidComposeTestRule.
       */
      @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
      val composeRuleFactory: () -> ComposeContentTestRule = {
        createAndroidComposeRule<RoborazziActivity>(effectContext = StandardTestDispatcher())
      },
      /**
       * The TestRule factory to be used for the generated tests.
       * You can use this to add custom behavior to the generated tests.
       *
       * Accepts [ComposeContentTestRule] to support both v1 and v2 AndroidComposeTestRule.
       */
      // Used from generated tests
      @Suppress("unused") val testRuleFactory: (ComposeContentTestRule) -> TestRule = object :
          (ComposeContentTestRule) -> TestRule {
        override fun invoke(composeTestRule: ComposeContentTestRule): TestRule {
          return RuleChain.outerRule(
            RuleChain
              .outerRule(object : TestWatcher() {
                override fun starting(description: org.junit.runner.Description?) {
                  super.starting(description)
                  registerRoborazziActivityToRobolectricIfNeeded()
                }
              })
              .around(composeTestRule)
          )
        }
      },
      /**
       * Optional provider of the [ActivityScenario] backing the given rule, used when
       * capturing previews. By default the scenario is extracted from the rule via
       * reflection (`activityRule.scenario`), which works for the rules created by
       * `createAndroidComposeRule` (both v1 and v2). Set this when [composeRuleFactory]
       * returns a custom [ComposeContentTestRule] whose scenario cannot be discovered
       * that way. The provider is invoked lazily for each capture, and the returned
       * scenario is closed by Roborazzi after the capture completes.
       */
      val activityScenarioProvider: ((ComposeContentTestRule) -> ActivityScenario<out ComponentActivity>)? = null,
    ) : TestLifecycleOptions {
      /**
       * Kept for binary compatibility with the previous
       * `AndroidComposeTestRule<ActivityScenarioRule<out ComponentActivity>, *>`-based
       * signature, including its default-arguments (synthetic) constructor.
       * Hidden from source; new code resolves to the primary constructor.
       * The cast inside the adapted [testRuleFactory] is safe because factories
       * compiled against the old signature always produce v1 [AndroidComposeTestRule]s.
       */
      @Deprecated(
        message = "Use the ComposeContentTestRule-based constructor instead.",
        level = DeprecationLevel.HIDDEN
      )
      @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
      constructor(
        composeRuleFactory: () -> AndroidComposeTestRule<ActivityScenarioRule<out ComponentActivity>, *> = {
          createAndroidComposeRule<RoborazziActivity>(effectContext = StandardTestDispatcher()) as AndroidComposeTestRule<ActivityScenarioRule<out ComponentActivity>, *>
        },
        testRuleFactory: (AndroidComposeTestRule<ActivityScenarioRule<out ComponentActivity>, *>) -> TestRule = {
          JUnit4TestLifecycleOptions().testRuleFactory(it)
        },
      ) : this(
        composeRuleFactory = composeRuleFactory,
        testRuleFactory = { composeTestRule ->
          testRuleFactory(composeTestRule as AndroidComposeTestRule<ActivityScenarioRule<out ComponentActivity>, *>)
        },
      )
    }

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
   * Retrieves the options for the ComposePreviewTester.
   *
   * @return The Options object.
   */
  fun options(): Options = defaultOptionsFromPlugin

  /**
   * Retrieves a list of composable previews from the specified packages.
   *
   * @return A list of ComposablePreview objects of type T.
   */
  fun testParameters(): List<TESTPARAMETER>

  sealed class TestParameter<T> {
    open class JUnit4TestParameter<T>(
      open val composeTestRuleFactory: () -> ComposeContentTestRule,
      open val preview: ComposablePreview<T>
    ) : TestParameter<T>() {
      private var cachedComposeTestRule: ComposeContentTestRule? = null

      val composeTestRule: ComposeContentTestRule
        get() = synchronized(this) {
          cachedComposeTestRule ?: composeTestRuleFactory().also { cachedComposeTestRule = it }
        }

      /**
       * Releases the parameter's reference after all supplied rule teardown has finished.
       * Each sequential execution must construct a new rule chain. Overlapping executions
       * using the same parameter, or reevaluating the returned statement, are unsupported.
       */
      @InternalRoborazziApi
      fun releaseComposeTestRuleAfter(ruleFactory: () -> TestRule): TestRule {
        val rule = try {
          ruleFactory()
        } catch (failure: Throwable) {
          releaseComposeTestRule()
          throw failure
        }
        return TestRule { base, description ->
          val statement = try {
            rule.apply(base, description)
          } catch (failure: Throwable) {
            releaseComposeTestRule()
            throw failure
          }
          object : org.junit.runners.model.Statement() {
            override fun evaluate() {
              try {
                statement.evaluate()
              } finally {
                releaseComposeTestRule()
              }
            }
          }
        }
      }

      private fun releaseComposeTestRule() = synchronized(this) {
        cachedComposeTestRule = null
      }

      data class AndroidPreviewJUnit4TestParameter(
        override val composeTestRuleFactory: () -> ComposeContentTestRule,
        override val preview: ComposablePreview<AndroidPreviewInfo>,
        val composeRoboComposePreviewOptionVariation: RoboComposePreviewOptionVariation = RoboComposePreviewOptionVariation(),
      ) : JUnit4TestParameter<AndroidPreviewInfo>(composeTestRuleFactory, preview) {
        internal var renderScaleBaseConfiguration: android.content.res.Configuration? = null

        override fun toString(): String {
          return "JUnit4TestParameter(preview=$preview" +
            "${composeRoboComposePreviewOptionVariation.nameWithPrefix()})"
        }
      }
    }
  }

  /**
   * Performs a test on a single composable preview.
   * Note: This method will not be called as the same instance of previews() method.
   *
   * @param testParameter The TestParameter object.
   */
  fun test(testParameter: TESTPARAMETER)

  companion object {
    // Should be replaced with the actual default options from the plugin.
    @InternalRoborazziApi
    var defaultOptionsFromPlugin = Options()
  }
}

@OptIn(InternalRoborazziApi::class)
@ExperimentalRoborazziApi
class AndroidComposePreviewTester(
  private val capturer: Capturer = DefaultCapturer()
) : ComposePreviewTester<AndroidPreviewJUnit4TestParameter> {

  /**
   * Interface for customizing the capture behavior.
   * Implement this interface to customize how screenshots are captured.
   */
  fun interface Capturer {
    fun capture(parameter: CaptureParameter)
  }

  /**
   * Parameters for capturing a preview screenshot.
   */
  data class CaptureParameter(
    val preview: ComposablePreview<AndroidPreviewInfo>,
    val filePath: String,
    val roborazziComposeOptions: RoborazziComposeOptions,
    val roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  )

  /**
   * Default implementation of Capturer.
   */
  class DefaultCapturer : Capturer {
    override fun capture(parameter: CaptureParameter) {
      parameter.preview.captureRoboImage(
        filePath = parameter.filePath,
        roborazziOptions = parameter.roborazziOptions,
        roborazziComposeOptions = parameter.roborazziComposeOptions
      )
    }
  }

  override fun testParameters(): List<AndroidPreviewJUnit4TestParameter> {
    val options = options()
    val junit4TestLifecycleOptions =
      options.testLifecycleOptions as ComposePreviewTester.Options.JUnit4TestLifecycleOptions

    val scanner = AndroidComposablePreviewScanner()
      .let {
        if (options.scanOptions.excludePackages.isNotEmpty()) {
          it.scanPackageTrees(
            include = options.scanOptions.packages,
            exclude = options.scanOptions.excludePackages,
          )
        } else {
          it.scanPackageTrees(*options.scanOptions.packages.toTypedArray())
        }
      }
      .includeAnnotationInfoForAllOf(RoboComposePreviewOptions::class.java)
      .let {
        if (options.scanOptions.includePrivatePreviews) {
          it.includePrivatePreviews()
        } else {
          it
        }
      }

    val filteredPreviews = when (val filter = options.scanOptions.annotationFilter) {
      is AnnotationFilter.Exclude -> scanner.excludeIfAnnotatedWithAnyOf(
        *filter.annotations.toAnnotationClasses()
      )

      is AnnotationFilter.Include -> scanner.includeIfAnnotatedWithAnyOf(
        *filter.annotations.toAnnotationClasses()
      )

      null -> scanner
    }.getPreviews()

    return filteredPreviews
      .flatMap { preview ->
        // FIXME
        // This cause IllegalArgumentException
        // Please refer to https://github.com/takahirom/roborazzi/pull/633#discussion_r1946472486
//    val options: RoboComposePreviewOptions =
//      (preview.getAnnotation<RoboComposePreviewOptions>() ?: RoboComposePreviewOptions())
        val annotationOptions = loadClassWithoutInitializing(preview.declaringClass).declaredMethods
          .firstOrNull { it.name == preview.methodName }
          ?.getAnnotation(RoboComposePreviewOptions::class.java)
          ?: RoboComposePreviewOptions()
        annotationOptions.variations("${preview.declaringClass}.${preview.methodName}")
          .map { optionVariation ->
            AndroidPreviewJUnit4TestParameter(
              composeTestRuleFactory = { junit4TestLifecycleOptions.composeRuleFactory() },
              preview = preview,
              composeRoboComposePreviewOptionVariation = optionVariation,
            )
          }
      }
  }

  override fun test(testParameter: AndroidPreviewJUnit4TestParameter) {
    val junit4TestParameter: ComposePreviewTester.TestParameter.JUnit4TestParameter<*> =
      testParameter
    val preview = junit4TestParameter.preview
    val pathPrefix =
      if (roborazziRecordFilePathStrategy() == RoborazziRecordFilePathStrategy.RelativePathFromCurrentDirectory) {
        roborazziSystemPropertyOutputDirectory() + java.io.File.separator
      } else {
        ""
      }
    // Cast is needed because preview is declared as ComposablePreview<*> in the parent interface
    @Suppress("UNCHECKED_CAST")
    val name = roborazziDefaultNamingStrategy().generateOutputName(
      preview.declaringClass,
      createScreenshotIdFor(preview as ComposablePreview<AndroidPreviewInfo>)
    )

    val optionVariation: RoboComposePreviewOptionVariation =
      testParameter.composeRoboComposePreviewOptionVariation
    val videoOptions = optionVariation.videoOptions
    val filePath =
      "$pathPrefix$name${optionVariation.nameWithPrefix()}." +
        (videoOptions?.format?.extension ?: provideRoborazziContext().imageExtension)

    roborazziDebugLog {
      "AndroidComposePreviewTester.test():\n" +
        "  filePathStrategy: ${roborazziRecordFilePathStrategy()}\n" +
        "  outputDirectory: ${roborazziSystemPropertyOutputDirectory()}\n" +
        "  pathPrefix: \"$pathPrefix\"\n" +
        "  name: \"$name\"\n" +
        "  optionVariation: \"${optionVariation.nameWithPrefix()}\"\n" +
        "  imageExtension: ${provideRoborazziContext().imageExtension}\n" +
        "  filePath: $filePath"
    }

    val activityScenarioProvider =
      (options().testLifecycleOptions as? ComposePreviewTester.Options.JUnit4TestLifecycleOptions)
        ?.activityScenarioProvider

    @Suppress("USELESS_CAST")
    val roborazziComposeOptions =
      (preview as ComposablePreview<AndroidPreviewInfo>).toRoborazziComposeOptions(
        preview.effectiveRenderScale(options().renderScale),
        testParameter.renderScaleBaseConfiguration
      ).builder()
        .apply {
          if (activityScenarioProvider != null) {
            composeTestRule(junit4TestParameter.composeTestRule) {
              activityScenarioProvider(junit4TestParameter.composeTestRule)
            }
          } else {
            composeTestRule(junit4TestParameter.composeTestRule)
          }
          optionVariation.manualClockOptions?.let {
            manualAdvance(
              junit4TestParameter.composeTestRule,
              it.advanceTimeMillis
            )
          }
        }
        .build()

    if (videoOptions != null) {
      // A video is its own test parameter (so it gets a fresh rule and activity) and is recorded
      // directly: a custom Capturer only knows how to capture stills.
      // The clip length is fixed by the annotation; do not keep recording until the UI settles.
      val recordVideoOptions = RoboVideoOptions(fps = videoOptions.fps, settleTimeoutMillis = 0)
      @Suppress("USELESS_CAST")
      (preview as ComposablePreview<AndroidPreviewInfo>).recordRoboVideo(
        filePath = filePath,
        videoOptions = recordVideoOptions,
        roborazziComposeOptions = roborazziComposeOptions,
        composeRule = junit4TestParameter.composeTestRule,
      ) {
        // Whole frames only, so the last frame plays for as long as it covered.
        delay(recordVideoOptions.durationInWholeFramesMillis(videoOptions.durationMillis))
      }
      return
    }

    @Suppress("USELESS_CAST")
    val parameter = CaptureParameter(
      preview = preview as ComposablePreview<AndroidPreviewInfo>,
      filePath = filePath,
      roborazziComposeOptions = roborazziComposeOptions
    )

    capturer.capture(parameter)
  }

  private fun createScreenshotIdFor(preview: ComposablePreview<AndroidPreviewInfo>) =
    AndroidPreviewScreenshotIdBuilder(preview).ignoreClassName().build()

  private fun List<String>.toAnnotationClasses(): Array<Class<out Annotation>> {
    return map { annotationClassName ->
      try {
        val clazz = loadClassWithoutInitializing(annotationClassName)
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

@ExperimentalRoborazziApi
class RoboComposePreviewOptionVariation(
  val manualClockOptions: ManualClockOptions? = null
) {
  /** Set when this variation records a video instead of capturing a still. */
  var videoOptions: PreviewVideoOptions? = null
    private set
  private var videoNameSuffix: String = ""

  fun nameWithPrefix(): String {
    return buildString {
      if (manualClockOptions != null) {
        append("_TIME_${manualClockOptions.advanceTimeMillis}ms")
      }
      append(videoNameSuffix)
    }
  }

  companion object {
    internal fun video(
      videoOptions: PreviewVideoOptions,
      index: Int,
    ): RoboComposePreviewOptionVariation =
      RoboComposePreviewOptionVariation().apply {
        this.videoOptions = videoOptions
        videoNameSuffix = previewVideoNameSuffix(index)
      }
  }
}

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

internal fun RoboComposePreviewOptions.variations(
  previewName: String = "preview"
): List<RoboComposePreviewOptionVariation> {
  videoOptions.validate(previewName)
  // Like manualClockOptions, videos replace the plain screenshot instead of adding to it.
  return (manualClockOptions.map { RoboComposePreviewOptionVariation(it) } +
    videoOptions.mapIndexed { index, video -> RoboComposePreviewOptionVariation.video(video, index) })
    .ifEmpty { listOf(RoboComposePreviewOptionVariation()) }
}

@InternalRoborazziApi
fun getComposePreviewTester(testerQualifiedClassName: String): ComposePreviewTester<TestParameter<*>> {
  val customTesterClass = try {
    loadClassWithoutInitializing(testerQualifiedClassName)
  } catch (e: ClassNotFoundException) {
    throw IllegalArgumentException("The class $testerQualifiedClassName not found")
  }
  if (!ComposePreviewTester::class.java.isAssignableFrom(customTesterClass)) {
    throw IllegalArgumentException("The class $testerQualifiedClassName must implement ComposePreviewTester")
  }
  @Suppress("UNCHECKED_CAST") val composePreviewTester =
    customTesterClass.getDeclaredConstructor()
      .newInstance() as ComposePreviewTester<TestParameter<*>>
  return composePreviewTester
}

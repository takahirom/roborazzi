package com.github.takahirom.roborazzi

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import org.robolectric.RuntimeEnvironment.setFontScale
import org.robolectric.RuntimeEnvironment.setQualifiers
import org.robolectric.shadows.ShadowDisplay

@ExperimentalRoborazziApi
interface RoborazziComposeOption

@ExperimentalRoborazziApi
interface RoborazziComposeSetupOption : RoborazziComposeOption {
  class ConfigBuilder {
    private val qualifiers = mutableListOf<String>()
    private val cleanups = mutableListOf<() -> Unit>()

    fun addRobolectricQualifier(qualifier: String) {
      qualifiers.add(qualifier)
    }

    /**
     * Registers [cleanup] to undo a change made in [RoborazziComposeSetupOption.configure], such
     * as global state outside Robolectric.
     *
     * Cleanups run once, when the setup scope ends (after the capture or recording and after its
     * Activity is closed), in reverse order of registration. They also run when a later option
     * or the capture fails. They do not run after each capture; use
     * [RoborazziComposeCaptureOption.afterCapture] for that.
     *
     * Only Roborazzi's own capture and preview test paths run cleanups. Calling
     * [RoborazziComposeOptions.applySetup] or [RoborazziComposeOptions.configured] directly
     * drops them.
     */
    @ExperimentalRoborazziApi
    fun addCleanup(cleanup: () -> Unit) {
      cleanups.add(cleanup)
    }

    /**
     * Runs the cleanups in reverse order. A failing cleanup does not skip the rest; its failure is
     * added to [primary] if there is one, or thrown after all cleanups ran.
     */
    internal fun runCleanups(primary: Throwable?) {
      var firstFailure: Throwable? = null
      cleanups.asReversed().forEach { cleanup ->
        try {
          cleanup()
        } catch (t: Throwable) {
          val target = primary ?: firstFailure
          if (target == null) firstFailure = t else target.addSuppressed(t)
        }
      }
      cleanups.clear()
      firstFailure?.let { throw it }
    }

    internal fun applyToRobolectric() {
      // setQualifiers() has a little performance overhead.
      // That's why we use a single call to setQualifiers() instead of multiple calls.
      val qualifiersStr = qualifiers.joinToString(separator = " ") { "+$it" }
      if (qualifiersStr.isNotBlank()) {
        setQualifiers(qualifiersStr)
      }
    }
  }

  fun configure(configBuilder: ConfigBuilder)
}

@ExperimentalRoborazziApi
interface RoborazziComposeActivityScenarioOption : RoborazziComposeOption {
  fun configureWithActivityScenario(scenario: ActivityScenario<out Activity>)
}

@ExperimentalRoborazziApi
interface RoborazziComposeActivityScenarioCreatorOption : RoborazziComposeOption {
  @Suppress("RemoveRedundantQualifierName")
  fun createScenario(chain: () -> ActivityScenario<out androidx.activity.ComponentActivity>): ActivityScenario<out androidx.activity.ComponentActivity>
}

@ExperimentalRoborazziApi
interface RoborazziComposeComposableOption : RoborazziComposeOption {
  fun configureWithComposable(content: @Composable () -> Unit): @Composable () -> Unit
}

@ExperimentalRoborazziApi
interface RoborazziComposeCaptureOption : RoborazziComposeOption {
  fun beforeCapture()
  fun afterCapture()
}

@ExperimentalRoborazziApi
class RoborazziComposeOptions private constructor(
  // Every option exactly once, in the order passed to addOption(). The per-type lists below are
  // derived from it so that an option implementing several option interfaces is never duplicated.
  private val options: List<RoborazziComposeOption>,
) {
  private val activityScenarioCreatorOptions =
    options.filterIsInstance<RoborazziComposeActivityScenarioCreatorOption>()
  private val activityScenarioOptions =
    options.filterIsInstance<RoborazziComposeActivityScenarioOption>()
  private val composableOptions = options.filterIsInstance<RoborazziComposeComposableOption>()
  private val setupOptions = options.filterIsInstance<RoborazziComposeSetupOption>()
  private val captureOptions = options.filterIsInstance<RoborazziComposeCaptureOption>()

  class Builder {
    private val options = mutableListOf<RoborazziComposeOption>()

    fun addOption(option: RoborazziComposeOption): Builder {
      options.add(option)
      return this
    }

    fun build(): RoborazziComposeOptions {
      return RoborazziComposeOptions(options = options.toList())
    }
  }

  /** Every option exactly once, in the order they were added. */
  @ExperimentalRoborazziApi
  fun allOptions(): List<RoborazziComposeOption> = options

  fun builder(): Builder {
    return Builder()
      .apply {
        options.forEach { addOption(it) }
      }
  }

  @ExperimentalRoborazziApi
  fun createScenario(chain: () -> ActivityScenario<out androidx.activity.ComponentActivity>): ActivityScenario<out androidx.activity.ComponentActivity> {
    return activityScenarioCreatorOptions.fold(chain) { acc, option ->
      { option.createScenario(acc) }
    }()
  }

  /**
   * Applies all options for [activityScenario] and returns the configured [content].
   *
   * Like [applySetup], this drops cleanups registered with
   * [RoborazziComposeSetupOption.ConfigBuilder.addCleanup].
   */
  @ExperimentalRoborazziApi
  @OptIn(InternalRoborazziApi::class)
  fun configured(
    activityScenario: ActivityScenario<out Activity>,
    content: @Composable () -> Unit
  ): @Composable () -> Unit {
    applySetup()
    return configuredAfterSetup(activityScenario, content)
  }

  /** Applies the Activity and Composable options, assuming [applySetup] already ran. */
  internal fun configuredAfterSetup(
    activityScenario: ActivityScenario<out Activity>,
    content: @Composable () -> Unit
  ): @Composable () -> Unit {
    activityScenarioOptions.forEach { it.configureWithActivityScenario(activityScenario) }
    var appliedContent = content
    composableOptions.forEach { config ->
      appliedContent = config.configureWithComposable(appliedContent)
    }
    return {
      appliedContent()
    }
  }

  /**
   * Applies environment settings without requiring an ActivityScenario.
   *
   * Cleanups registered with [RoborazziComposeSetupOption.ConfigBuilder.addCleanup] are dropped.
   * Use [withSetup] to run them.
   */
  @InternalRoborazziApi
  fun applySetup() {
    val configBuilder = RoborazziComposeSetupOption.ConfigBuilder()
    setupOptions.forEach { it.configure(configBuilder) }
    configBuilder.applyToRobolectric()
  }

  /**
   * Applies the setup options, runs [block], and then runs the cleanups the options registered
   * with [RoborazziComposeSetupOption.ConfigBuilder.addCleanup], in reverse order. The cleanups
   * also run when an option's `configure()` or [block] throws.
   *
   * Qualifiers and font scale are not restored here; the caller restores them.
   */
  @InternalRoborazziApi
  fun <T> withSetup(block: () -> T): T {
    val configBuilder = RoborazziComposeSetupOption.ConfigBuilder()
    var failure: Throwable? = null
    try {
      setupOptions.forEach { it.configure(configBuilder) }
      configBuilder.applyToRobolectric()
      return block()
    } catch (t: Throwable) {
      failure = t
      throw t
    } finally {
      configBuilder.runCleanups(failure)
    }
  }

  fun beforeCapture() {
    captureOptions.forEach { it.beforeCapture() }
  }

  fun afterCapture() {
    captureOptions.forEach { it.afterCapture() }
  }

  companion object {
    operator fun invoke(block: Builder.() -> Unit = {}): RoborazziComposeOptions {
      return Builder().apply(block).build()
    }
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.size(
  widthDp: Int = 0,
  heightDp: Int = 0
): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeSizeOption(widthDp, heightDp))
}

@ExperimentalRoborazziApi
data class RoborazziComposeSizeOption(val widthDp: Int, val heightDp: Int) :
  RoborazziComposeSetupOption,
  RoborazziComposeComposableOption {
  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    if (widthDp <= 0 && heightDp <= 0) return

    val qualifiers = mutableListOf<String>()
    if (widthDp > 0) qualifiers.add("w${widthDp}dp")
    if (heightDp > 0) qualifiers.add("h${heightDp}dp")

    if (widthDp > 0 && heightDp > 0) {
      qualifiers.add(if (widthDp > heightDp) "land" else "port")
    } else {
      val display = ShadowDisplay.getDefaultDisplay()
      val dm = android.util.DisplayMetrics()
      @Suppress("DEPRECATION") // We use ShadowDisplay to get the display metrics
      display.getRealMetrics(dm)
      val currentWdp = (dm.widthPixels / dm.density).toInt()
      val currentHdp = (dm.heightPixels / dm.density).toInt()
      val w = if (widthDp > 0) widthDp else currentWdp
      val h = if (heightDp > 0) heightDp else currentHdp
      qualifiers.add(if (w > h) "land" else "port")
    }

    configBuilder.addRobolectricQualifier(qualifiers.joinToString("-"))
  }

  override fun configureWithComposable(content: @Composable () -> Unit): @Composable () -> Unit {
    /**
     * WARNING:
     * For this to work, it requires that the Display is within the widthDp and heightDp dimensions
     * The size is configured automatically via Robolectric qualifiers
     */
    val modifier = when {
      widthDp > 0 && heightDp > 0 -> Modifier.size(widthDp.dp, heightDp.dp)
      widthDp > 0 -> Modifier.width(widthDp.dp)
      heightDp > 0 -> Modifier.height(heightDp.dp)
      else -> Modifier
    }
    return {
      Box(modifier = modifier) {
        content()
      }
    }
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.background(
  showBackground: Boolean,
  backgroundColor: Long = 0L
): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeBackgroundOption(showBackground, backgroundColor))
}

@ExperimentalRoborazziApi
data class RoborazziComposeBackgroundOption(
  private val showBackground: Boolean,
  private val backgroundColor: Long
) : RoborazziComposeActivityScenarioOption {
  override fun configureWithActivityScenario(scenario: ActivityScenario<out Activity>) {
    when (showBackground) {
      false -> {
        scenario.onActivity { activity ->
          activity.window.decorView.setBackgroundColor(Color.TRANSPARENT)
        }
      }

      true -> {
        val color = when (backgroundColor != 0L) {
          true -> backgroundColor.toInt()
          false -> Color.WHITE
        }
        scenario.onActivity { activity ->
          activity.window.decorView.setBackgroundColor(color)
        }
      }
    }
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.uiMode(uiMode: Int): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeUiModeOption(uiMode))
}

@ExperimentalRoborazziApi
data class RoborazziComposeUiModeOption(private val uiMode: Int) :
  RoborazziComposeSetupOption {
  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    val nightMode =
      when (uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) {
        true -> "night"
        false -> "notnight"
      }
    configBuilder.addRobolectricQualifier(nightMode)
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.locale(locale: String): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeLocaleOption(locale))
}

@ExperimentalRoborazziApi
data class RoborazziComposeLocaleOption(private val locale: String) :
  RoborazziComposeSetupOption {
  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    val localeWithFallback = locale.ifBlank { "en" }
    configBuilder.addRobolectricQualifier(localeWithFallback)
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.fontScale(fontScale: Float): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeFontScaleOption(fontScale))
}

@ExperimentalRoborazziApi
data class RoborazziComposeFontScaleOption(private val fontScale: Float) :
  RoborazziComposeSetupOption {
  init {
    require(fontScale > 0) { "fontScale must be greater than 0" }
  }

  override fun configure(configBuilder: RoborazziComposeSetupOption.ConfigBuilder) {
    setFontScale(fontScale)
  }
}

@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.inspectionMode(
  inspectionMode: Boolean
): RoborazziComposeOptions.Builder =
  addOption(RoborazziComposeInspectionModeOption(inspectionMode))


@ExperimentalRoborazziApi
data class RoborazziComposeInspectionModeOption(private val inspectionMode: Boolean) :
  RoborazziComposeComposableOption {
  override fun configureWithComposable(
    content: @Composable () -> Unit
  ): @Composable () -> Unit = {
    CompositionLocalProvider(LocalInspectionMode provides inspectionMode) {
      content()
    }
  }
}

/**
 * Caution: This does not work when using this with [RoborazziComposeOptions.Builder.composeTestRule].
 * Because Activity Scenario is created by the ComposeTestRule and
 * we cannot change the theme after the activity scenario is created.
 */
@ExperimentalRoborazziApi
fun RoborazziComposeOptions.Builder.activityTheme(themeResId: Int): RoborazziComposeOptions.Builder {
  return addOption(RoborazziComposeActivityThemeOption(themeResId))
}

@ExperimentalRoborazziApi
data class RoborazziComposeActivityThemeOption(private val themeResId: Int) :
  RoborazziComposeActivityScenarioCreatorOption {
  override fun createScenario(chain: () -> ActivityScenario<out ComponentActivity>): ActivityScenario<out ComponentActivity> {
    return createActivityScenario(themeResId)
  }
}

package com.github.takahirom.roborazzi

import android.content.res.Resources
import android.util.TypedValue
import com.github.takahirom.roborazzi.dynamiccolor.DynamicColorRegistry
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.annotation.Resetter
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowResources
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * Robolectric shadow for [Resources] that returns dynamic wallpaper system colors
 * (`android.R.color.system_*`) configured via [RoborazziComposeOptions.Builder.wallpaper].
 *
 * Add `@Config(shadows = [RoborazziShadowDynamicColorResources::class, RoborazziShadowDynamicColorResources.Theme::class])`
 * to your Robolectric test class when using [RoborazziComposeOptions.Builder.wallpaper] directly
 * (include [Theme] if your code resolves dynamic colors via [Resources.Theme.resolveAttribute],
 * such as `MaterialColors.harmonizeWithPrimary`). Generated Compose preview tests register both
 * shadows automatically.
 *
 * If you already use a custom `@Implements(Resources::class)` shadow, either subclass
 * [RoborazziShadowDynamicColorResources] and delegate to `super.getColor(...)` (recommended), or
 * call [resolveDynamicColor] from your custom shadow's `getColor(...)` and `getValue(...)`.
 */
@ExperimentalRoborazziApi
@Implements(Resources::class)
open class RoborazziShadowDynamicColorResources : ShadowResources() {

  @RealObject
  internal lateinit var myRealResources: Resources

  @Implementation
  open fun getColor(id: Int, theme: Resources.Theme?): Int {
    resolveColorOrAlias(id)?.let { return it }
    return Shadow.directlyOn(
      myRealResources,
      Resources::class.java,
      "getColor",
      ClassParameter(Int::class.javaPrimitiveType, id),
      ClassParameter(Resources.Theme::class.java, theme),
    )
  }

  @Implementation
  open fun getColor(id: Int): Int {
    resolveColorOrAlias(id)?.let { return it }
    return Shadow.directlyOn(
      myRealResources,
      Resources::class.java,
      "getColor",
      ClassParameter(Int::class.javaPrimitiveType, id),
    )
  }

  @Implementation
  open fun getValue(id: Int, outValue: TypedValue, resolveRefs: Boolean) {
    Shadow.directlyOn<Unit, Resources>(
      myRealResources,
      Resources::class.java,
      "getValue",
      ClassParameter(Int::class.javaPrimitiveType, id),
      ClassParameter(TypedValue::class.java, outValue),
      ClassParameter(Boolean::class.javaPrimitiveType, resolveRefs),
    )
    if (resolveRefs && DynamicColorRegistry.isActive()) {
      (resolveDynamicColor(outValue.resourceId) ?: resolveDynamicColor(id))?.let { color ->
        outValue.data = color
      }
    }
  }

  private fun resolveColorOrAlias(id: Int): Int? {
    if (!DynamicColorRegistry.isActive()) return null
    resolveDynamicColor(id)?.let { return it }
    val outValue = TypedValue()
    return try {
      Shadow.directlyOn<Unit, Resources>(
        myRealResources,
        Resources::class.java,
        "getValue",
        ClassParameter(Int::class.javaPrimitiveType, id),
        ClassParameter(TypedValue::class.java, outValue),
        ClassParameter(Boolean::class.javaPrimitiveType, true),
      )
      resolveDynamicColor(outValue.resourceId)
    } catch (_: Resources.NotFoundException) {
      null
    }
  }

  /**
   * Robolectric shadow for [Resources.Theme] that applies dynamic wallpaper system color overrides
   * to [Resources.Theme.resolveAttribute] (for example, `MaterialColors.harmonizeWithPrimary` or
   * theme attributes referencing `@android:color/system_*`).
   */
  @ExperimentalRoborazziApi
  @Implements(Resources.Theme::class)
  open class Theme {
    @RealObject
    internal lateinit var myRealTheme: Resources.Theme

    @Implementation
    open fun resolveAttribute(resid: Int, outValue: TypedValue, resolveRefs: Boolean): Boolean {
      val found = Shadow.directlyOn<Boolean, Resources.Theme>(
        myRealTheme,
        Resources.Theme::class.java,
        "resolveAttribute",
        ClassParameter(Int::class.javaPrimitiveType, resid),
        ClassParameter(TypedValue::class.java, outValue),
        ClassParameter(Boolean::class.javaPrimitiveType, resolveRefs),
      )
      if (found && resolveRefs && DynamicColorRegistry.isActive()) {
        resolveDynamicColor(outValue.resourceId)?.let { color ->
          outValue.data = color
        }
      }
      return found
    }
  }

  companion object {
    /**
     * Returns the active dynamic wallpaper color override for [resId], or `null` if no
     * wallpaper is active or [resId] is not a dynamic system color resource.
     *
     * Use this to delegate from a custom `@Implements(Resources::class)` shadow when
     * subclassing [RoborazziShadowDynamicColorResources] is not possible.
     */
    fun resolveDynamicColor(resId: Int): Int? = DynamicColorRegistry.getColor(resId)

    @Resetter
    @JvmStatic
    fun resetDynamicColors() {
      DynamicColorRegistry.reset()
    }
  }
}

package com.github.takahirom.roborazzi

import android.content.res.Resources
import com.github.takahirom.roborazzi.dynamiccolor.DynamicColorRegistry
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowResources
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * Robolectric shadow for [Resources] that returns dynamic wallpaper system colors
 * (`android.R.color.system_*`) configured via [RoborazziComposeOptions.Builder.wallpaper].
 *
 * Add `@Config(shadows = [RoborazziShadowDynamicColorResources::class])` to your Robolectric test
 * class when using [RoborazziComposeOptions.Builder.wallpaper] directly. Generated Compose preview
 * tests register this shadow automatically.
 *
 * If you already use a custom `@Implements(Resources::class)` shadow, either subclass
 * [RoborazziShadowDynamicColorResources] and delegate to `super.getColor(...)`, or call
 * [resolveDynamicColor] from your custom shadow's `getColor(...)`.
 */
@ExperimentalRoborazziApi
@Implements(Resources::class)
open class RoborazziShadowDynamicColorResources : ShadowResources() {

  @RealObject
  internal lateinit var myRealResources: Resources

  @Implementation
  open fun getColor(id: Int, theme: Resources.Theme?): Int {
    resolveDynamicColor(id)?.let { return it }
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
    resolveDynamicColor(id)?.let { return it }
    return Shadow.directlyOn(
      myRealResources,
      Resources::class.java,
      "getColor",
      ClassParameter(Int::class.javaPrimitiveType, id),
    )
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
  }
}

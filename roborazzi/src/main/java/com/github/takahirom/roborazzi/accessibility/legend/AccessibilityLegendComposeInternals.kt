package com.github.takahirom.roborazzi.accessibility.legend

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.node.InteroperableComposeUiNode
import androidx.compose.ui.semantics.SemanticsNode
import java.lang.reflect.Method

// What the legend reads from the internals of Compose UI. If one of them is gone, the legend fails:
// a legend without it could miss an element or list a hidden one, and look like a bug of the app.

internal fun composeInternalNotFound(what: String, composeUiVersion: String?): Nothing =
  throw IllegalStateException(
    "AccessibilityLegend can't read $what from Compose UI ${composeUiVersion ?: "(unknown version)"}, " +
      "so the legend could be wrong. This is a limitation of Roborazzi, not a problem in your app. " +
      "Please update Roborazzi, or report it at https://github.com/takahirom/roborazzi/issues if " +
      "the latest version fails too.",
  )

/** The version of Compose UI in use, from the file that each AndroidX library has in its jar. */
internal val composeUiVersion: String? by lazy {
  SemanticsNode::class.java.classLoader
    ?.getResourceAsStream("META-INF/androidx.compose.ui_ui.version")
    ?.use { it.reader().readText().trim() }
}

/** As Compose decides: the node or a parent is drawn with alpha 0. Compose keeps it internal. */
internal fun isTransparent(node: SemanticsNode): Boolean = TransparentGetter.method.invoke(node) as Boolean

private object TransparentGetter {
  // Lazy, so that each legend fails with the message, not only the first one.
  val method by lazy { internalGetter(SemanticsNode::class.java, "isTransparent", composeUiVersion) }
}

/**
 * An internal getter is named after the module, such as isTransparent$ui_release, and the module
 * name changes between Compose UI versions.
 */
internal fun internalGetter(owner: Class<*>, name: String, composeUiVersion: String?): Method =
  owner.declaredMethods
    .firstOrNull { it.name.startsWith("$name\$") && it.parameterCount == 0 }
    ?.apply { isAccessible = true }
    ?: composeInternalNotFound("${owner.simpleName}.$name", composeUiVersion)

/**
 * Whether a parent that merges its children and is hidden hides them too, which Compose does from
 * Compose UI 1.13, where the app can turn it off, and always from 1.14.
 */
internal fun hiddenParentHidesMergedChildren(): Boolean =
  hiddenParentHidesMergedChildren(MergedChildrenHiding.hasField, composeUiVersion) &&
    MergedChildrenHiding.flag?.getBoolean(null) != false

internal fun hiddenParentHidesMergedChildren(hasField: Boolean, composeUiVersion: String?): Boolean {
  if (hasField) return true
  val (major, minor) = composeUiVersion.orEmpty().split(".", "-").map { it.toIntOrNull() }
    .let { it.getOrNull(0) to it.getOrNull(1) }
  val isBefore113 = major != null && minor != null && (major < 1 || major == 1 && minor < 13)
  if (!isBefore113) {
    composeInternalNotFound("AdjustedSemanticsNode.isInMergingHiddenSubtree", composeUiVersion)
  }
  return false
}

private object MergedChildrenHiding {
  /** Whether Compose keeps for each node if a merging parent hides it. */
  val hasField: Boolean = try {
    Class.forName("androidx.compose.ui.semantics.AdjustedSemanticsNode")
      .getDeclaredField("isInMergingHiddenSubtree")
    true
  } catch (_: ReflectiveOperationException) {
    false
  }

  /** Only in Compose UI 1.13. */
  val flag = try {
    Class.forName("androidx.compose.ui.AndroidComposeUiFlags")
      .getField("isPropagateHideFromAccessibilityToMergingChildrenEnabled")
  } catch (_: ReflectiveOperationException) {
    null
  }
}

/**
 * The holder View of each AndroidView in [composeView] by its layout node: Compose gives the holder
 * to screen readers in place of the node of the AndroidView. Read from the holders, because the map
 * Compose keeps of them is gone in Compose UI 1.14.
 */
internal class AndroidViewHolders(composeView: View) {
  private val holders: Map<LayoutInfo, View> = (composeView as? ViewGroup)
    ?.childViews()
    ?.firstOrNull { it.javaClass.name == "androidx.compose.ui.platform.AndroidViewsHandler" }
    ?.let { (it as ViewGroup).childViews() }
    .orEmpty()
    .associateBy { layoutNodeGetter(it.javaClass).invoke(it) as LayoutInfo }

  /** The holder View if [layoutInfo] is of an AndroidView, or null for any other node. */
  @OptIn(InternalComposeUiApi::class)
  fun holderOf(layoutInfo: LayoutInfo): View? {
    holders[layoutInfo]?.let { return it }
    val node = layoutInfo as? InteroperableComposeUiNode
      ?: composeInternalNotFound("whether a node is an AndroidView", composeUiVersion)
    if (node.getInteropView() != null) {
      composeInternalNotFound("the View of an AndroidView", composeUiVersion)
    }
    return null
  }
}

private fun layoutNodeGetter(holder: Class<*>): Method = try {
  holder.getMethod("getLayoutNode")
} catch (_: NoSuchMethodException) {
  composeInternalNotFound("the layout node of an AndroidView", composeUiVersion)
}

private fun ViewGroup.childViews(): List<View> = (0 until childCount).map(::getChildAt)

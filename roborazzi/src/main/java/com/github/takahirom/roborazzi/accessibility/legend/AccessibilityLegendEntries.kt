package com.github.takahirom.roborazzi.accessibility.legend

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoboComponent
import kotlin.math.roundToInt
import org.robolectric.Shadows

/**
 * One element of the accessibility legend.
 *
 * [container] is set for a pane, which is outlined instead of numbered. [stop] is set for a focus
 * stop, and [line] is made from it. Neither is set for a clickable element without a label that
 * TalkBack passes over.
 */
internal data class AccessibilityLegendEntry(
  val line: String,
  val details: List<String>,
  val stop: AccessibilityLegendStop? = null,
  val bounds: Rect,
  val problem: Boolean = false,
  val container: String? = null,
)

/**
 * A focus stop of the legend, as what TalkBack reads for it.
 *
 * [label] is null when there is none, and [problem] is true when an actionable element has none.
 * [states] are the states TalkBack reads, and [actions] what double tap and the other gestures do
 * when TalkBack hints at them with a label. [hasAction] is true when TalkBack gives a hint for
 * the stop, and [hasActionsMenu] when the hint says that actions are available in TalkBack's
 * actions menu: custom actions, links, expand and collapse. [position] is the position in a list
 * or a group, such as "2 of 3".
 */
@InternalRoborazziApi
class AccessibilityLegendStop internal constructor(
  val label: String?,
  val problem: Boolean,
  val role: String?,
  val clickable: Boolean,
  val states: List<String>,
  val notClickable: Boolean,
  val actions: List<String>,
  val hasAction: Boolean,
  val hasActionsMenu: Boolean,
  val position: String?,
) {
  /** The stop as one line of the legend. */
  val line: String
    get() = lineWith(if (problem) "⚠ NO LABEL" else label?.let { "\"$it\"" })

  /** The line without a warning, for an element whose missing label may not be a problem. */
  internal val lineWithoutWarning: String
    get() = listOf(lineWith(null), "no label").filter { it.isNotEmpty() }.joinToString(" · ")

  private fun lineWith(label: String?): String =
    listOfNotNull(
      label,
      role,
      "clickable".takeIf { clickable && role !in INTERACTIVE_ROLES },
      (states + listOfNotNull("not clickable".takeIf { notClickable }) + actions)
        .takeIf { it.isNotEmpty() }?.joinToString(", "),
      position,
    ).joinToString(" · ")
}

/** The focus stops of the legend of [rootComponent], in TalkBack order. */
@InternalRoborazziApi
fun accessibilityLegendStops(rootComponent: RoboComponent): List<AccessibilityLegendStop> =
  collectAccessibilityLegendEntries(rootComponent).mapNotNull { it.stop }

/**
 * The legend follows what TalkBack does, in two steps:
 *
 * 1. Build the tree TalkBack walks ([A11yNode]): the [AccessibilityNodeInfo] of every View, and
 *    for Compose the node info its accessibility delegate builds for each node of the unmerged
 *    semantics tree. See AccessibilityLegendViewTree.kt and AccessibilityLegendComposeTree.kt.
 * 2. Apply TalkBack's rules to that tree: where TalkBack stops, in
 *    AccessibilityLegendFocusStops.kt, and what it reads at each stop, in
 *    AccessibilityLegendStopReading.kt. The rules read the tree only, so Views and Compose follow
 *    the same rules.
 *
 * What the rules read is in one place, AccessibilityLegendNode.kt: [NodeFacts], read from the node
 * info only, and [NodeSource], the few things TalkBack knows that the node info in Robolectric
 * doesn't carry, read from the semantics or the View while the tree is built. The rules can't read
 * the semantics or a View themselves.
 */
internal fun collectAccessibilityLegendEntries(
  rootComponent: RoboComponent,
): List<AccessibilityLegendEntry> {
  // Below API 26, Robolectric reports no View as visible to the user, and Compose doesn't report
  // its traversal order.
  check(Build.VERSION.SDK_INT >= 26) {
    "AccessibilityLegend needs API 26 or higher, but the test runs on API ${Build.VERSION.SDK_INT}. " +
      "Use @Config(sdk = [26]) or higher."
  }
  val sources = when (rootComponent) {
    is RoboComponent.View -> {
      val view = rootComponent.androidView
      listOf(LegendSource.View(view = view, origin = view.locationInWindow()))
    }

    is RoboComponent.Compose -> listOf(LegendSource.Compose(node = rootComponent.semanticsNode))
    is RoboComponent.Screen -> reachableWindows(rootComponent.windows).map { (decorView, rect) ->
      val origin = decorView.locationInWindow().apply { offset(-rect.left, -rect.top) }
      LegendSource.View(view = decorView, origin = origin)
    }
  }
  val context = when (val source = sources.firstOrNull()) {
    is LegendSource.View -> source.view.context
    is LegendSource.Compose -> (source.node.root as? ViewRootForTest)?.view?.context
    null -> null
  } ?: return emptyList()
  val screen = Rect(0, 0, rootComponent.width, rootComponent.height)
  return withScreenReader(context = context) {
    val walk = LegendWalk(screen = screen)
    sources.forEach { source ->
      val trees = when (source) {
        is LegendSource.View -> {
          walk.origin = source.origin
          viewNodes(view = source.view).also { walk.order = talkBackOrder(it) }
        }

        is LegendSource.Compose -> {
          val nodeBounds = source.node.boundsInWindow
          walk.origin = Rect(nodeBounds.left.roundToInt(), nodeBounds.top.roundToInt(), 0, 0)
          val tree = buildComposeTree(startNode = source.node)
          // From the whole root, as the nodes captured can be linked through ones that are not.
          walk.order = talkBackOrder(listOfNotNull(tree?.root))
          listOfNotNull(tree?.captured)
        }
      }
      trees.forEach { tree -> collectStops(tree = tree, walk = walk) }
    }
    walk.entries
  }
}

internal sealed interface LegendSource {
  class View(val view: android.view.View, val origin: Rect) : LegendSource
  class Compose(val node: SemanticsNode) : LegendSource
}

internal class LegendWalk(val screen: Rect) {
  /** Window coordinates of the captured image's top-left corner. */
  var origin = Rect()

  /** The place of each node, by its key, in the order TalkBack reads them in (see [talkBackOrder]). */
  var order: Map<Any, Int> = emptyMap()
  val entries = mutableListOf<AccessibilityLegendEntry>()
}

internal fun View.locationInWindow(): Rect {
  val location = IntArray(2).also(::getLocationInWindow)
  return Rect(location[0], location[1], 0, 0)
}

/**
 * Compose computes the traversal order only while a screen reader is on, so turn one on in
 * Robolectric for the duration of [block] and restore the previous state afterwards. From API 34,
 * the requests in [block] also come from an accessibility tool, as TalkBack's do: Compose gives no
 * node info for a node with isSensitiveData to other requests.
 */
internal fun <T> withScreenReader(context: Context, block: () -> T): T {
  val manager = context.getSystemService(AccessibilityManager::class.java) ?: return block()
  return withScreenReaderOn(manager) { asAccessibilityTool(manager, block) }
}

private fun <T> asAccessibilityTool(manager: AccessibilityManager, block: () -> T): T {
  if (Build.VERSION.SDK_INT < 34) return block()
  val wasFromTool = manager.isRequestFromAccessibilityTool
  // Hidden in the SDK: Android sets it for each request from an accessibility service.
  val setFromTool = AccessibilityManager::class.java
    .getMethod("setRequestFromAccessibilityTool", Boolean::class.javaPrimitiveType)
  setFromTool.invoke(manager, true)
  try {
    return block()
  } finally {
    setFromTool.invoke(manager, wasFromTool)
  }
}

private fun <T> withScreenReaderOn(manager: AccessibilityManager, block: () -> T): T {
  val shadow = try {
    Shadows.shadowOf(manager)
  } catch (e: NoClassDefFoundError) {
    throw IllegalStateException(
      "AccessibilityLegend needs Robolectric: it turns on a screen reader in Robolectric " +
        "while it reads the accessibility tree.",
      e,
    )
  }
  val wasEnabled = manager.isEnabled
  val wasTouchExploration = manager.isTouchExplorationEnabled
  val previousServices =
    manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
  val screenReader = AccessibilityServiceInfo().apply {
    feedbackType = AccessibilityServiceInfo.FEEDBACK_SPOKEN
  }
  val result = runCatching {
    shadow.setEnabledAccessibilityServiceList(listOf(screenReader))
    shadow.setTouchExplorationEnabled(true)
    shadow.setEnabled(true)
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    block()
  }
  // Each of these can call a listener of the app that throws, which must not keep the rest from
  // being restored, nor hide the first failure.
  val restores = listOf(
    runCatching { shadow.setEnabledAccessibilityServiceList(previousServices) },
    runCatching { shadow.setTouchExplorationEnabled(wasTouchExploration) },
    runCatching { shadow.setEnabled(wasEnabled) },
    runCatching { Shadows.shadowOf(Looper.getMainLooper()).idle() },
  )
  val failures = (listOf(result) + restores).mapNotNull { it.exceptionOrNull() }
  failures.firstOrNull()?.let { first ->
    // A listener can throw the same exception each time, and an exception can't suppress itself.
    failures.filter { it !== first }.forEach(first::addSuppressed)
    throw first
  }
  return result.getOrThrow()
}

/**
 * The windows TalkBack can move to, bottom-most first. A window that takes all touches, such as a
 * dialog or a focusable popup, hides the windows below it from TalkBack.
 */
internal fun reachableWindows(windows: List<Pair<View, Rect>>): List<Pair<View, Rect>> {
  val passThrough = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
  val topModal = windows.indexOfLast { (decorView, _) ->
    val params = decorView.layoutParams as? WindowManager.LayoutParams ?: return@indexOfLast false
    params.flags and passThrough == 0
  }
  return if (topModal <= 0) windows else windows.drop(topModal)
}

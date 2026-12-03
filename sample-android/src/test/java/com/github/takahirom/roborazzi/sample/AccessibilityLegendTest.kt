@file:OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)

package com.github.takahirom.roborazzi.sample

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.View
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import android.widget.FrameLayout
import android.widget.ScrollView
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.core.view.ViewCompat
import com.github.takahirom.roborazzi.accessibility.legend.accessibilityLegendOffscreenNodeInfoComparison
import com.github.takahirom.roborazzi.accessibility.legend.accessibilityLegendStops
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.AccessibilityLegend
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoboComponent
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.UiTreeDumpOptions
import com.github.takahirom.roborazzi.accessibilityLegendText
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.fetchRobolectricWindowRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import kotlinx.coroutines.runBlocking
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel4, sdk = [35])
class AccessibilityLegendTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val legendOptions = RoborazziOptions(
    captureType = RoborazziOptions.CaptureType.AccessibilityLegend(),
  )

  @Test
  fun compose() {
    composeTestRule.setContent { ComposeScreen() }

    composeTestRule.onRoot().captureRoboImage(roborazziOptions = legendOptions)
  }

  @Test
  @Config(qualifiers = RobolectricDeviceQualifiers.MediumTablet)
  fun composeOnLandscapeTablet() {
    composeTestRule.setContent { ComposeScreen() }

    composeTestRule.onRoot().captureRoboImage(roborazziOptions = legendOptions)
  }

  @Test
  fun composeWithUiTreeDump() {
    composeTestRule.setContent { ComposeScreen() }

    composeTestRule.onRoot().captureRoboImage(
      roborazziOptions = legendOptions.copy(uiTreeDumpOptions = UiTreeDumpOptions()),
    )
  }

  @Test
  fun composeLegendText() {
    composeTestRule.setContent { ComposeScreen() }

    val node = composeTestRule.onRoot().fetchSemanticsNode()
    val root = RoboComponent.Compose(node, RoborazziOptions())

    assertEquals(
      """
      1. "Sound settings" · Heading
      2. "Volume"
      3. ⚠ NO LABEL · Slider · 30 percent.
         value: 30 of 0–100
      4. "Email, Invalid address" · EditText
         value: "anna@"
         ⚠ error: "Invalid address"
      5. "Save passwords" · Switch · On
      6. "Downloaded 3 of 5 files"
         live region: Polite, changes are announced
      7. "Unread only"
      8. "Inbox" · Tab · selected, not clickable · 1 of 2
      9. "Sent" · Tab · 2 of 2
      [pane "Filters": announced when shown]
      """.trimIndent(),
      accessibilityLegendText(root),
    )
  }

  @Test
  fun composeLegendTextShowsOnlyActionLabelsScreenReadersGet() {
    composeTestRule.setContent {
      Column {
        listOf(true, false).forEach { enabled ->
          Text(
            text = if (enabled) "Enabled" else "Disabled",
            modifier = Modifier.combinedClickable(
              enabled = enabled,
              role = Role.Button,
              onClickLabel = "Open",
              onLongClickLabel = "Copy",
              onLongClick = {},
              onClick = {},
            ),
          )
        }
        listOf(true, false).forEach { selected ->
          Text(
            text = if (selected) "Selected tab" else "Other tab",
            modifier = Modifier.semantics {
              role = Role.Tab
              this.selected = selected
              onClick(label = "Switch") { true }
            },
          )
        }
      }
    }

    composeTestRule.onRoot().captureRoboImage(roborazziOptions = legendOptions)
    val node = composeTestRule.onRoot().fetchSemanticsNode()
    val root = RoboComponent.Compose(node, RoborazziOptions())

    assertEquals(
      """
      1. "Enabled" · Button · click: Open, long click: Copy
      2. "Disabled" · Button · disabled
      3. "Selected tab" · Tab · selected, not clickable
      4. "Other tab" · Tab · click: Switch
      """.trimIndent(),
      accessibilityLegendText(root),
    )
  }

  @Test
  fun legendStopHintsAtALongClickOfAStopThatIsNotClickable() {
    composeTestRule.setContent {
      Text(
        text = "Selected tab",
        modifier = Modifier.semantics {
          role = Role.Tab
          selected = true
          onClick { true }
          onLongClick(label = "Close") { true }
        },
      )
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()
    val stop = accessibilityLegendStops(RoboComponent.Compose(node, RoborazziOptions())).single()

    assertEquals(listOf("long click: Close"), stop.actions)
    assertEquals(true, stop.hasAction)
  }

  @Test
  fun legendStopShowsNoActionsMenuForADisabledStop() {
    composeTestRule.activityRule.scenario.onActivity { activity ->
      activity.setContentView(
        TextView(activity).apply {
          text = "More"
          isEnabled = false
          ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
              super.onInitializeAccessibilityNodeInfo(host, info)
              info.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_EXPAND)
            }
          })
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
    val stop = accessibilityLegendStops(RoboComponent.View(content, RoborazziOptions())).single()

    assertEquals(false to false, stop.hasAction to stop.hasActionsMenu)
  }

  @Test
  fun composeLegendTextFollowsTraversalIndex() {
    composeTestRule.setContent {
      Column {
        Text(text = "Read second", modifier = Modifier.semantics { traversalIndex = 1f })
        Text(text = "Read first")
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()
    val root = RoboComponent.Compose(node, RoborazziOptions())

    assertEquals(
      """
      1. "Read first"
      2. "Read second"
      """.trimIndent(),
      accessibilityLegendText(root),
    )
  }

  @Test
  fun composeLegendTextFollowsTraversalIndexOfOffscreenNodes() {
    composeTestRule.setContent {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(text = "Top")
        Spacer(modifier = Modifier.height(2000.dp))
        Text(text = "Read third", modifier = Modifier.semantics { traversalIndex = 1f })
        Text(text = "Read second")
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()
    val root = RoboComponent.Compose(node, RoborazziOptions())

    assertEquals(
      """
      1. "Top"
      2. "Read second" · offscreen
      3. "Read third" · offscreen
      """.trimIndent(),
      accessibilityLegendText(root),
    )

    // The order Compose gives them once TalkBack scrolls them into view.
    composeTestRule.onNodeWithText("Read second").performScrollTo()
    assertEquals(
      """
      1. "Top" · offscreen
      2. "Read second"
      3. "Read third"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextOrdersOffscreenSiblingsByPosition() {
    assertOffscreenOrderIsInViewOrder(labels = listOf("Upper", "Lower")) {
      Box(modifier = Modifier.height(100.dp)) {
        Text(text = "Lower", modifier = Modifier.offset(y = 50.dp))
        Text(text = "Upper")
      }
    }
  }

  @Test
  fun composeLegendTextOrdersOffscreenSiblingsInARowFromLeftToRight() {
    assertOffscreenOrderIsInViewOrder(labels = listOf("Left", "Right")) {
      Box(modifier = Modifier.fillMaxWidth().height(100.dp)) {
        // Starts higher than "Left", but is in the same row, as their heights overlap.
        Text(text = "Right", modifier = Modifier.offset(x = 200.dp).height(80.dp))
        Text(text = "Left", modifier = Modifier.offset(y = 20.dp))
      }
    }
  }

  @Test
  fun composeLegendTextOrdersOffscreenNodesInColumnsByRow() {
    assertOffscreenOrderIsInViewOrder(labels = listOf("A", "B", "C")) {
      Row {
        Column {
          Text(text = "A")
          Text(text = "C")
        }
        Column {
          Text(text = "B")
        }
      }
    }
  }

  @Test
  fun composeLegendTextOrdersOffscreenNodesByTraversalIndexOfNestedNodes() {
    assertOffscreenOrderIsInViewOrder(labels = listOf("B", "A")) {
      Column {
        // A node of its own, which isn't a traversal group.
        Box(modifier = Modifier.testTag("a")) {
          Text(text = "A", modifier = Modifier.semantics { traversalIndex = 1f })
        }
        Text(text = "B")
      }
    }
  }

  @Test
  fun composeLegendTextOrdersNodesInColumnsByRowWhenTheFoldSplitsThem() {
    val scrollState = ScrollState(0)
    composeTestRule.setContent {
      Column(modifier = Modifier.height(200.dp).verticalScroll(scrollState)) {
        Row {
          Column {
            listOf("A", "C", "E", "G").forEach { Text(text = it, modifier = Modifier.height(100.dp)) }
          }
          Column {
            listOf("B", "D", "F", "H").forEach { Text(text = it, modifier = Modifier.height(100.dp)) }
          }
        }
      }
    }
    fun legendText() = accessibilityLegendText(
      RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())
    )
    fun inOrder(offscreen: String) = "ABCDEFGH".mapIndexed { index, label ->
      "${index + 1}. \"$label\"" + if (label in offscreen) " · offscreen" else ""
    }.joinToString("\n")
    // A to D in view, then E to H in view, with A to D above the view.
    assertEquals(inOrder(offscreen = "EFGH"), legendText())
    composeTestRule.runOnIdle { runBlocking { scrollState.scrollTo(scrollState.maxValue) } }
    assertEquals(inOrder(offscreen = "ABCD"), legendText())
  }

  /**
   * Compose gives the nodes of [content] in the order of [labels] once they are scrolled into view,
   * and the legend reads them in that order while they are out of view, after "Top".
   */
  private fun assertOffscreenOrderIsInViewOrder(labels: List<String>, content: @Composable () -> Unit) {
    composeTestRule.setContent {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(text = "Top")
        Spacer(modifier = Modifier.height(2000.dp))
        Box(modifier = Modifier.testTag("content")) { content() }
      }
    }
    fun legendLines() = accessibilityLegendText(
      RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())
    ).lines()
    val offscreen = legendLines()
    composeTestRule.onNodeWithTag("content").performScrollTo()
    assertEquals(
      listOf("1. \"Top\" · offscreen") + labels.mapIndexed { i, label -> "${i + 2}. \"$label\"" },
      legendLines(),
    )
    assertEquals(
      listOf("1. \"Top\"") + labels.mapIndexed { i, label -> "${i + 2}. \"$label\" · offscreen" },
      offscreen,
    )
  }

  @Test
  fun composeLegendTextReadsOffscreenElementsLikeOnscreenOnes() {
    composeTestRule.setContent {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(text = "Top")
        Spacer(modifier = Modifier.height(2000.dp))
        Row(modifier = Modifier.clickable {}) {
          Text(text = "Alpha")
          Text(text = "Beta")
        }
        Row(modifier = Modifier.semantics(mergeDescendants = true) {}) {
          Text(text = "Gamma")
          Text(text = "Delta")
        }
        Text(text = "Hidden", modifier = Modifier.semantics { hideFromAccessibility() })
        Text(text = "Last")
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()
    val root = RoboComponent.Compose(node, RoborazziOptions())

    assertEquals(
      """
      1. "Top"
      2. "Alpha, Beta" · clickable · offscreen
      3. "Gamma, Delta" · offscreen
      4. "Last" · offscreen
      """.trimIndent(),
      accessibilityLegendText(root),
    )
  }

  @Test
  fun composeLegendTextLeavesOutNodesClippedOutOfViewByAParentThatDoesNotScroll() {
    // TalkBack can't scroll to a node that a parent clips without scrolling, and Compose gives it
    // no node info, so TalkBack never reads it.
    // Scrolling the Column moves the box and the text together, so it can't bring the text into
    // view either.
    composeTestRule.setContent {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Box(modifier = Modifier.size(50.dp).clipToBounds()) {
          Text(text = "Clipped", modifier = Modifier.offset(y = 100.dp))
        }
        Text(text = "Shown")
        Spacer(modifier = Modifier.height(2000.dp))
        Text(text = "Below")
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()
    val root = RoboComponent.Compose(node, RoborazziOptions())

    assertEquals(
      """
      1. "Shown"
      2. "Below" · offscreen
      """.trimIndent(),
      accessibilityLegendText(root),
    )
  }

  @Test
  fun composeLegendTextLeavesOutNodesInAScrollingColumnClippedOutByAParentThatDoesNotScroll() {
    // The box clips the whole scrolling Column out, so no scrolling brings its content into view.
    composeTestRule.setContent {
      Column {
        Box(modifier = Modifier.size(50.dp).clipToBounds()) {
          Column(modifier = Modifier.offset(y = 100.dp).verticalScroll(rememberScrollState())) {
            Text(text = "Inside")
            Spacer(modifier = Modifier.height(2000.dp))
          }
        }
        Text(text = "Shown")
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals(
      "1. \"Shown\"",
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextLeavesOutAPartOfTheScreenInAScrollingColumnClippedOutByAParentThatDoesNotScroll() {
    // Only the content of the scrolling Column is captured, and the box clips all of the scrolling
    // Column out.
    composeTestRule.setContent {
      Column {
        Box(modifier = Modifier.size(50.dp).clipToBounds()) {
          Column(modifier = Modifier.offset(y = 100.dp).verticalScroll(rememberScrollState())) {
            Column(modifier = Modifier.testTag("content")) {
              Text(text = "Inside")
              Spacer(modifier = Modifier.height(2000.dp))
            }
          }
        }
        Text(text = "Shown")
      }
    }

    val node = composeTestRule.onNodeWithTag("content").fetchSemanticsNode()

    assertEquals("", accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())))
  }

  @Test
  fun composeLegendTextLeavesOutNodesARowCanMoveOnlyAlongAClipAboveIt() {
    // The box clips the bottom half of the Row. Scrolling sideways brings "Reachable" into view,
    // but not "Low", which is in the clipped half.
    composeTestRule.setContent {
      Box(modifier = Modifier.size(width = 300.dp, height = 50.dp).clipToBounds()) {
        Row(modifier = Modifier.offset(y = 25.dp).height(50.dp).horizontalScroll(rememberScrollState())) {
          Text(text = "Shown", modifier = Modifier.width(300.dp))
          Spacer(modifier = Modifier.width(2000.dp))
          Text(text = "Reachable", modifier = Modifier.align(Alignment.Top))
          Text(text = "Low", modifier = Modifier.align(Alignment.Bottom))
        }
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals(
      """
      1. "Shown"
      2. "Reachable" · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsANodeThatAnOuterScrollingColumnBringsIntoViewOnTheOtherAxis() {
    // The Row scrolls sideways and is clipped at the bottom of the outer Column, which scrolls
    // down: together they bring "Deep" into view.
    composeTestRule.setContent {
      Column(modifier = Modifier.size(width = 300.dp, height = 50.dp).verticalScroll(rememberScrollState())) {
        Row(modifier = Modifier.height(100.dp).horizontalScroll(rememberScrollState())) {
          Text(text = "Start", modifier = Modifier.width(300.dp))
          Spacer(modifier = Modifier.width(2000.dp))
          Text(text = "Deep", modifier = Modifier.align(Alignment.Bottom))
        }
        Spacer(modifier = Modifier.height(500.dp))
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals(
      """
      1. "Start"
      2. "Deep" · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextLeavesOutANodeClippedAboveARowInAnotherRow() {
    // The box clips the inner Row at the bottom, and both Rows scroll only sideways, so no
    // scrolling brings "Low" into view.
    composeTestRule.setContent {
      Row(modifier = Modifier.size(width = 300.dp, height = 100.dp).horizontalScroll(rememberScrollState())) {
        Text(text = "Outer", modifier = Modifier.width(300.dp))
        Box(modifier = Modifier.size(width = 300.dp, height = 50.dp).clipToBounds()) {
          Row(
            modifier = Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true).height(100.dp)
              .horizontalScroll(rememberScrollState()),
          ) {
            Text(text = "Inner", modifier = Modifier.width(300.dp))
            Spacer(modifier = Modifier.width(2000.dp))
            Text(text = "Low", modifier = Modifier.align(Alignment.Bottom))
          }
        }
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals(
      """
      1. "Outer"
      2. "Inner" · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextLeavesOutANodeOutsideAScrollingColumnThatHasNothingToScroll() {
    // The text is drawn below the Column without making its content taller, so the Column has
    // nothing to scroll and can't bring the text into view.
    composeTestRule.setContent {
      Column {
        Column(modifier = Modifier.size(width = 300.dp, height = 100.dp).verticalScroll(rememberScrollState())) {
          Text(text = "Shown")
          Text(text = "Below", modifier = Modifier.offset(y = 200.dp))
        }
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals("1. \"Shown\"", accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())))
  }

  @Test
  fun composeLegendTextReadsAFlippedNodeThatARowBringsIntoView() {
    // The text is flipped upside down in place, so the Row can still scroll it into view.
    composeTestRule.setContent {
      Box(modifier = Modifier.width(300.dp)) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
          Text(text = "Shown", modifier = Modifier.width(300.dp))
          Spacer(modifier = Modifier.width(2000.dp))
          Text(text = "Flipped", modifier = Modifier.graphicsLayer(scaleY = -1f))
        }
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals(
      """
      1. "Shown"
      2. "Flipped" · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextLeavesOutNodesBesideAColumnThatScrollsTheOtherWay() {
    // The Column scrolls only vertically, so TalkBack can't bring a text to its right into view.
    composeTestRule.setContent {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(text = "Shown")
        Text(text = "Aside", modifier = Modifier.offset(x = 5000.dp))
        Spacer(modifier = Modifier.height(2000.dp))
        Text(text = "Below")
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()
    val root = RoboComponent.Compose(node, RoborazziOptions())

    assertEquals(
      """
      1. "Shown"
      2. "Below" · offscreen
      """.trimIndent(),
      accessibilityLegendText(root),
    )
  }

  @Test
  fun composeLegendTextLeavesOutAnOffscreenNodeThatIsNotPlaced() {
    // Compose gives no node info for a node its layout doesn't place, even once in view.
    assertOffscreenOrderIsInViewOrder(listOf("Placed")) {
      Layout(content = {
        Text(text = "Placed")
        Text(text = "Not placed")
      }) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        layout(placeables[0].width, placeables[0].height) { placeables[0].place(0, 0) }
      }
    }
  }

  @Test
  fun composeLegendTextLeavesOutAnOffscreenNodeCoveredByANodeDrawnOverIt() {
    // Compose gives no node info for a node that a node drawn after it covers, even once in view.
    assertOffscreenOrderIsInViewOrder(listOf("Over")) {
      Box {
        Text(text = "Under", modifier = Modifier.size(100.dp))
        Box(modifier = Modifier.size(100.dp).semantics { contentDescription = "Over" })
      }
    }
  }

  @Test
  fun composeLegendTextReadsAnOffscreenNodePartlyCoveredByANodeDrawnOverIt() {
    assertOffscreenOrderIsInViewOrder(listOf("Over", "Under")) {
      Box {
        Text(text = "Under", modifier = Modifier.size(100.dp))
        Box(modifier = Modifier.size(50.dp).semantics { contentDescription = "Over" })
      }
    }
  }

  @Test
  fun composeLegendTextReadsAnOffscreenNodeWhoseContentHasNoSize() {
    // Compose uses the bounds of the semantics modifier, which include the padding after it.
    assertOffscreenOrderIsInViewOrder(listOf("Padded")) {
      Box(modifier = Modifier.semantics { contentDescription = "Padded" }.padding(24.dp))
    }
  }

  @Test
  fun composeLegendTextLeavesOutAnOffscreenNodeCoveredByThePaddingOfANodeDrawnOverIt() {
    assertOffscreenOrderIsInViewOrder(listOf("Over")) {
      Box {
        Text(text = "Under", modifier = Modifier.size(100.dp))
        Box(modifier = Modifier.semantics { contentDescription = "Over" }.padding(25.dp).size(50.dp))
      }
    }
  }

  @Test
  fun composeLegendTextReadsAnOffscreenNodeUnderANodeOutsideOfItsScrollingParent() {
    // The box out of view below the screen doesn't scroll with the column, so it doesn't cover the
    // last text once the column brings it into view.
    composeTestRule.setContent {
      Box {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          Text(text = "Top")
          Spacer(modifier = Modifier.height(2000.dp))
          Text(text = "Last", modifier = Modifier.height(100.dp))
        }
        Box(modifier = Modifier.offset(y = 1900.dp).size(1000.dp).semantics { contentDescription = "Fixed" })
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals(
      """
      1. "Top"
      2. "Last" · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextLeavesOutScrolledTextsThatStayUnderANodeDrawnOverThem() {
    // The column scrolls only 180dp, so the last two lines stay under the box at the bottom.
    composeTestRule.setContent { ColumnUnderABox() }

    assertEquals(COLUMN_UNDER_A_BOX_LEGEND, accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())))
  }

  @Test
  fun composeLegendTextLeavesOutScrolledTextsThatStayUnderANodeDrawnOverThemInAnotherScroller() {
    // The row moves the box with the column, so the last two lines stay under it, as in a page of a
    // pager.
    composeTestRule.setContent {
      Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
        ColumnUnderABox()
        Spacer(modifier = Modifier.width(2000.dp))
      }
    }

    assertEquals(COLUMN_UNDER_A_BOX_LEGEND, accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())))
  }

  @Test
  fun composeLegendTextLeavesOutTextsUnderANodeDrawnOverTheEndOfALazyColumn() {
    // The lazy column is at its end, so it can't move the last lines out from under the box.
    composeTestRule.setContent {
      Box(modifier = Modifier.size(width = 200.dp, height = 300.dp)) {
        LazyColumn(modifier = Modifier.fillMaxSize(), state = rememberLazyListState(initialFirstVisibleItemIndex = 11)) {
          items(12) { Text(text = "Line $it", modifier = Modifier.height(40.dp)) }
        }
        Box(
          modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(100.dp)
            .semantics { contentDescription = "Over" },
        )
      }
    }

    assertEquals(
      """
      1. "Line 4"
      2. "Line 5"
      3. "Line 6"
      4. "Line 7"
      5. "Line 8"
      6. "Line 9"
      7. "Over"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsARowThatItsColumnScrollsOutFromUnderANodeDrawnOverIt() {
    // The box covers the whole row, but doesn't scroll with the column, which moves the row out
    // from under it.
    composeTestRule.setContent { RowInAColumnUnderABox(rowHeight = 100.dp, boxHeight = 100.dp) { Text(text = "Item $it") } }

    assertEquals(
      """
        1. "Line 0"
        2. "Line 1"
        3. "Line 2"
        4. "Line 3"
        5. "Line 4"
        6. "Item 0"
        7. "Item 1"
        8. "Item 2" · offscreen
        9. "Item 3" · offscreen
        10. "Item 4" · offscreen
        11. "Item 5" · offscreen
        12. "Line 5" · offscreen
        13. "Line 6" · offscreen
        14. "Line 7" · offscreen
        15. "Line 8" · offscreen
        16. "Line 9" · offscreen
        17. "Line 10" · offscreen
        18. "Over"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsTheLowerHalfOfARowThatItsColumnScrollsOutFromUnderANodeDrawnOverIt() {
    // The row moves the lower texts only sideways under the box, but the column moves them up.
    composeTestRule.setContent {
      RowInAColumnUnderABox(rowHeight = 80.dp, boxHeight = 60.dp) {
        Column {
          Text(text = "Top $it", modifier = Modifier.height(40.dp))
          Text(text = "Bottom $it", modifier = Modifier.height(40.dp))
        }
      }
    }

    assertEquals(
      """
        1. "Line 0"
        2. "Line 1"
        3. "Line 2"
        4. "Line 3"
        5. "Line 4"
        6. "Top 0"
        7. "Top 1"
        8. "Top 2" · offscreen
        9. "Top 3" · offscreen
        10. "Top 4" · offscreen
        11. "Top 5" · offscreen
        12. "Bottom 0"
        13. "Bottom 1"
        14. "Bottom 2" · offscreen
        15. "Bottom 3" · offscreen
        16. "Bottom 4" · offscreen
        17. "Bottom 5" · offscreen
        18. "Line 5"
        19. "Line 6" · offscreen
        20. "Line 7" · offscreen
        21. "Line 8" · offscreen
        22. "Line 9" · offscreen
        23. "Line 10" · offscreen
        24. "Line 11" · offscreen
        25. "Over"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Composable
  private fun RowInAColumnUnderABox(rowHeight: Dp, boxHeight: Dp, item: @Composable (Int) -> Unit) {
    Box(modifier = Modifier.size(width = 200.dp, height = 300.dp)) {
      Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        repeat(5) { Text(text = "Line $it", modifier = Modifier.height(40.dp)) }
        Row(modifier = Modifier.height(rowHeight).horizontalScroll(rememberScrollState())) {
          repeat(6) { Box(modifier = Modifier.width(100.dp)) { item(it) } }
        }
        repeat(8) { Text(text = "Line ${it + 5}", modifier = Modifier.height(40.dp)) }
      }
      Box(
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(boxHeight)
          .semantics { contentDescription = "Over" },
      )
    }
  }

  @Composable
  private fun ColumnUnderABox() {
    Box(modifier = Modifier.size(width = 200.dp, height = 300.dp)) {
      Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        repeat(12) { Text(text = "Line $it", modifier = Modifier.height(40.dp)) }
      }
      Box(
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(100.dp)
          .semantics { contentDescription = "Over" },
      )
    }
  }

  @Test
  fun composeLegendTextLeavesOutNodesBelowAColumnThatCantBeScrolled() {
    // Scrolling is turned off, so TalkBack can't bring the text below into view.
    composeTestRule.setContent {
      Column(modifier = Modifier.verticalScroll(rememberScrollState(), enabled = false)) {
        Text(text = "Shown")
        Spacer(modifier = Modifier.height(2000.dp))
        Text(text = "Below")
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals(
      """1. "Shown"""",
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsNodesInAColumnThatCantBeScrolledInsideOneThatCan() {
    // The outer Column scrolls the inner one, with the text in it, into view. The inner one can't
    // scroll "Below" out from under its bottom edge.
    composeTestRule.setContent {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(text = "Top")
        Spacer(modifier = Modifier.height(2000.dp))
        Column(modifier = Modifier.height(100.dp).verticalScroll(rememberScrollState(), enabled = false)) {
          Text(text = "Inner")
          Spacer(modifier = Modifier.height(200.dp))
          Text(text = "Below")
        }
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals(
      """
      1. "Top"
      2. "Inner" · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsOffscreenNodesWithTheSameRulesAsOnscreenOnes() {
    // Compose gives no node info for a node out of its viewport, so the legend builds it from the
    // semantics. Each item here is read the same on and off the screen.
    val items = @Composable {
      Text(text = "Partly", modifier = Modifier.semantics { toggleableState = ToggleableState.Indeterminate })
      Text(text = "More", modifier = Modifier.semantics { expand { true } })
      Row(modifier = Modifier.clickable {}.semantics { contentDescription = "Order" }) {
        Text(text = "Gift", modifier = Modifier.semantics { toggleableState = ToggleableState.On })
      }
      Text(
        text = "Off",
        modifier = Modifier.semantics {
          disabled()
          customActions = listOf(CustomAccessibilityAction("Share") { true })
        },
      )
      Text(
        buildAnnotatedString {
          append("Read the ")
          withLink(LinkAnnotation.Url("https://example.com/terms")) { append("terms") }
        },
      )
      Text(text = "Saved", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
      BasicTextField(value = "Fixed", onValueChange = {}, readOnly = true)
      BasicTextField(value = "Locked", onValueChange = {}, enabled = false)
      Text(text = "Faded", modifier = Modifier.alpha(0f))
    }
    composeTestRule.setContent {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        items()
        Spacer(modifier = Modifier.height(2000.dp))
        items()
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()
    // Each stop with the lines under it, such as the live region.
    val lines = accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())).lines()
    val stops = lines.filter { Regex("""\d+\. .*""").matches(it) }.map { it.substringAfter(". ") }
    val onscreen = lines.take(lines.size / 2).map { it.substringAfter(". ") }
    val offscreen = lines.drop(lines.size / 2).map { it.substringAfter(". ") }

    assertEquals("A stop for each item on and off the screen:\n" + lines.joinToString("\n"), 16, stops.size)
    assertTrue(stops.drop(8).all { it.endsWith(" · offscreen") })
    assertEquals(onscreen, offscreen.map { it.removeSuffix(" · offscreen") })
  }

  @Test
  fun composeLegendTextReadsAPartlyClippedAndroidViewInAPartOfTheScreen() {
    composeTestRule.setContent {
      Box(modifier = Modifier.testTag("part")) {
        Box(modifier = Modifier.size(100.dp).clipToBounds()) {
          AndroidView(
            factory = { Button(it).apply { text = "Embedded"; isAllCaps = false; setOnClickListener {} } },
            modifier = Modifier.offset(x = 50.dp).size(100.dp),
          )
        }
      }
    }

    val node = composeTestRule.onNodeWithTag("part").fetchSemanticsNode()

    assertEquals(
      "1. \"Embedded\" · Button",
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextGivesAStopToAViewWithTheFocusAction() {
    // TalkBack moves its focus to a node with the focus action, as to a focusable one.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(
        LinearLayout(activity).apply {
          orientation = LinearLayout.VERTICAL
          setOnClickListener {}
          addView(TextView(activity).apply { text = "Row" })
          addView(TextView(activity).apply {
            text = "Focus"
            ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
              override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_FOCUS)
              }
            })
          })
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Row" · clickable
      2. "Focus"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun legendReadsTheTreeAsAnAccessibilityTool() {
    // Compose gives no node info for a node with isSensitiveData unless the request comes from an
    // accessibility tool, which TalkBack is. This View names what it sees the request come from.
    val manager = composeTestRule.activity.getSystemService(AccessibilityManager::class.java)
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(
        TextView(activity).apply {
          text = "Request"
          ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
              super.onInitializeAccessibilityNodeInfo(host, info)
              info.text = if (manager.isRequestFromAccessibilityTool) "From a tool" else "From an app"
            }
          })
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """1. "From a tool"""",
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
    assertFalse(manager.isRequestFromAccessibilityTool)
  }

  @Test
  fun viewLegendTextReadsTheTextOfAViewWithAnEmptyContentDescription() {
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(TextView(activity).apply { text = "Name"; contentDescription = "" })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals("1. \"Name\"", accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())))
  }

  @Test
  fun viewLegendTextHidesTheTextOfAPasswordNodeThatIsNotEditable() {
    // A delegate can give a node that is not editable the password flag. The framework doesn't mask
    // its text, but TalkBack doesn't read the characters of a password, of the stop or of a child.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      fun secret(activity: android.content.Context) = TextView(activity).apply {
        text = "hunter2"
        ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
          override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.isPassword = true
          }
        })
      }
      activity.setContentView(
        LinearLayout(activity).apply {
          orientation = LinearLayout.VERTICAL
          addView(secret(activity))
          addView(LinearLayout(activity).apply {
            setOnClickListener {}
            addView(TextView(activity).apply { text = "Row" })
            addView(secret(activity))
          })
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "•••••••"
      2. "Row, •••••••" · clickable
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextFlagsAViewWithOnlyALongClickAndNoLabel() {
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(
        LinearLayout(activity).apply {
          orientation = LinearLayout.VERTICAL
          addView(View(activity).apply { setOnLongClickListener { true } }, LinearLayout.LayoutParams(100, 100))
          addView(View(activity).apply { contentDescription = "Named"; setOnLongClickListener { true } }, LinearLayout.LayoutParams(100, 100))
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    val text = accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())).lines()
    assertEquals(2, text.size)
    assertTrue(text[0], text[0].startsWith("1. ⚠ NO LABEL"))
    assertTrue(text[1], text[1].startsWith("2. \"Named\""))
  }

  @Test
  fun viewLegendTextNamesAFieldByTheTextOfItsLabelWithAnEmptyContentDescription() {
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(
        LinearLayout(activity).apply {
          orientation = LinearLayout.VERTICAL
          addView(TextView(activity).apply { text = "Email"; contentDescription = ""; labelFor = 42 })
          addView(EditText(activity).apply { id = 42; setText("a@b.c") })
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    val text = accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())).lines()
    assertTrue(text.joinToString("\n"), text.any { it.startsWith("2. \"Email\" · EditText") })
  }

  @Test
  fun viewLegendTextShowsTheValueOfAFieldThatIsTheSameAsItsHint() {
    // TalkBack reads the typed text of a field and only reads the hint of an empty one.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(
        LinearLayout(activity).apply {
          orientation = LinearLayout.VERTICAL
          addView(TextView(activity).apply { text = "Destination"; labelFor = 42 })
          addView(EditText(activity).apply { id = 42; hint = "Paris"; setText("Paris") })
          addView(TextView(activity).apply { text = "Origin"; labelFor = 43 })
          addView(EditText(activity).apply { id = 43; hint = "Paris" })
          // With no label, the hint names the field, filled or not.
          addView(EditText(activity).apply { hint = "City"; setText("City") })
          addView(EditText(activity).apply { hint = "City" })
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Destination"
      2. "Destination" · EditText
         hint: "Paris"
         value: "Paris"
      3. "Origin"
      4. "Origin" · EditText
         hint: "Paris"
      5. "City" · EditText
         value: "City"
      6. "City" · EditText
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextReadsARowOfAContainerThatOnlyScrollsDownAsOneStop() {
    // TalkBack takes a View with any scroll action, such as scrolling down, as a scrolling
    // container, and stops at each of its rows. Without the action, it stops at each text.
    assertEquals("1. \"Alpha, Beta\"", rowLegendText(scrollsDown = true))
    assertEquals("1. \"Alpha\"\n2. \"Beta\"", rowLegendText(scrollsDown = false))
  }

  private fun rowLegendText(scrollsDown: Boolean): String {
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(
        LinearLayout(activity).apply {
          orientation = LinearLayout.VERTICAL
          if (scrollsDown) accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
              super.onInitializeAccessibilityNodeInfo(host, info)
              info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN)
            }
          }
          addView(LinearLayout(activity).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            addView(TextView(activity).apply { text = "Alpha" })
            addView(TextView(activity).apply { text = "Beta" })
          })
        },
      )
    }
    composeTestRule.waitForIdle()
    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
    return accessibilityLegendText(RoboComponent.View(content, RoborazziOptions()))
  }

  @Test
  fun viewLegendTextLeavesOutTheItemsOfARecyclerViewThatHidesItsDescendants() {
    // RecyclerView makes its items important, but not ones that a View above them hides.
    assertEquals(
      """
      1. "Item 0" · clickable · 1 of 2
      2. "Item 1" · clickable · 2 of 2
      """.trimIndent(),
      recyclerViewLegendText(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO),
    )
    assertEquals("", recyclerViewLegendText(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS))
  }

  private fun recyclerViewLegendText(importance: Int): String {
    lateinit var list: androidx.recyclerview.widget.RecyclerView
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      list = androidx.recyclerview.widget.RecyclerView(activity).apply {
        importantForAccessibility = importance
        layoutManager = androidx.recyclerview.widget.LinearLayoutManager(activity)
        adapter = object : androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder>() {
          override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            object : androidx.recyclerview.widget.RecyclerView.ViewHolder(
              TextView(parent.context).apply { setOnClickListener {} },
            ) {}

          override fun onBindViewHolder(holder: androidx.recyclerview.widget.RecyclerView.ViewHolder, position: Int) {
            (holder.itemView as TextView).text = "Item $position"
          }

          override fun getItemCount() = 2
        }
      }
      activity.setContentView(list)
    }
    composeTestRule.waitForIdle()
    return accessibilityLegendText(RoboComponent.View(list, RoborazziOptions()))
  }

  @Test
  fun viewLegendTextReadsAnItemOfAGridThatFitsOnTheScreenAsOneStop() {
    // From recyclerview 1.3.0, GridLayoutManager gives the class name of GridView. A grid that fits
    // on the screen has no scroll action, but TalkBack still reads each item as one stop.
    lateinit var grid: androidx.recyclerview.widget.RecyclerView
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      grid = androidx.recyclerview.widget.RecyclerView(activity).apply {
        layoutManager = androidx.recyclerview.widget.GridLayoutManager(activity, 2)
        adapter = object : androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder>() {
          override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            object : androidx.recyclerview.widget.RecyclerView.ViewHolder(
              LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(parent.context))
                addView(TextView(parent.context))
              },
            ) {}

          override fun onBindViewHolder(holder: androidx.recyclerview.widget.RecyclerView.ViewHolder, position: Int) {
            val item = holder.itemView as LinearLayout
            (item.getChildAt(0) as TextView).text = "Title $position"
            (item.getChildAt(1) as TextView).text = "Subtitle $position"
          }

          override fun getItemCount() = 2
        }
        setAccessibilityDelegateCompat(
          object : androidx.recyclerview.widget.RecyclerViewAccessibilityDelegate(this) {
            override fun onInitializeAccessibilityNodeInfo(
              host: View,
              info: androidx.core.view.accessibility.AccessibilityNodeInfoCompat,
            ) {
              super.onInitializeAccessibilityNodeInfo(host, info)
              info.className = "android.widget.GridView"
            }
          },
        )
      }
      activity.setContentView(grid)
    }
    composeTestRule.waitForIdle()
    assertEquals(
      """
      1. "Title 0, Subtitle 0" · 1 of 2
      2. "Title 1, Subtitle 1" · 2 of 2
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(grid, RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextReadsAnItemOfAListViewOrAGridViewAsOneStop() {
    // Unlike RecyclerView, they give their items no position (see the known limitations).
    val expected = """
      1. "Title 0, Subtitle 0"
      2. "Title 1, Subtitle 1"
    """.trimIndent()
    assertEquals(expected, adapterViewLegendText { android.widget.ListView(it) })
    assertEquals(expected, adapterViewLegendText { android.widget.GridView(it).apply { numColumns = 2 } })
  }

  private fun adapterViewLegendText(create: (android.content.Context) -> android.widget.AbsListView): String {
    lateinit var list: android.widget.AbsListView
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      list = create(activity).apply {
        adapter = object : android.widget.BaseAdapter() {
          override fun getCount() = 2
          override fun getItem(position: Int) = position
          override fun getItemId(position: Int) = position.toLong()
          override fun getView(position: Int, convertView: View?, parent: ViewGroup) =
            LinearLayout(parent.context).apply {
              orientation = LinearLayout.VERTICAL
              addView(TextView(parent.context).apply { text = "Title $position" })
              addView(TextView(parent.context).apply { text = "Subtitle $position" })
            }
        }
      }
      activity.setContentView(list)
    }
    composeTestRule.waitForIdle()
    return accessibilityLegendText(RoboComponent.View(list, RoborazziOptions()))
  }

  @Test
  fun viewLegendTextLeavesOutViewsClippedOutByAParentThatDoesNotScroll() {
    // Scrolling the ScrollView moves the frame and the button together, so TalkBack can't bring the
    // button into view.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      val content = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(FrameLayout(activity).apply {
          addView(Button(activity).apply {
            text = "Clipped"; isAllCaps = false
            layoutParams = FrameLayout.LayoutParams(100, 100).apply { topMargin = 200 }
          })
        }, LinearLayout.LayoutParams(100, 100))
        addView(Button(activity).apply { text = "Shown"; isAllCaps = false })
        addView(TextView(activity).apply { text = "Below"; height = 3000 })
        addView(Button(activity).apply { text = "Last"; isAllCaps = false })
      }
      activity.setContentView(ScrollView(activity).apply { addView(content) })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Shown" · Button
      2. "Below"
      3. "Last" · Button · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content.getChildAt(0), RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextLeavesOutViewsBesideAScrollViewThatScrollsTheOtherWay() {
    // A ScrollView scrolls only vertically, so TalkBack can't bring a button to its right into view.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      val content = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        addView(Button(activity).apply { text = "Shown"; isAllCaps = false })
        addView(Button(activity).apply { text = "Aside"; isAllCaps = false }, LinearLayout.LayoutParams(100, 100).apply { leftMargin = 5000 })
        addView(TextView(activity).apply { text = "Below"; height = 3000 })
      }
      activity.setContentView(ScrollView(activity).apply { addView(content) })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Shown" · Button
      2. "Below"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content.getChildAt(0), RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextLeavesOutViewsInAScrollViewClippedOutByAParentThatDoesNotScroll() {
    // The frame clips the whole ScrollView out, so no scrolling brings its content into view.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      val content = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(FrameLayout(activity).apply {
          addView(ScrollView(activity).apply {
            addView(LinearLayout(activity).apply {
              orientation = LinearLayout.VERTICAL
              addView(TextView(activity).apply { text = "Inside" })
              addView(TextView(activity).apply { text = "Far"; height = 3000 })
            })
          }, FrameLayout.LayoutParams(100, 100).apply { topMargin = 200 })
        }, LinearLayout.LayoutParams(100, 100))
        addView(Button(activity).apply { text = "Shown"; isAllCaps = false })
      }
      activity.setContentView(content)
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      "1. \"Shown\" · Button",
      accessibilityLegendText(RoboComponent.View(content.getChildAt(0), RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextReadsAViewMovedIntoItsClippingParentBelowTheScreen() {
    // The translation moves the button into the frame, so scrolling down brings it into view.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      val content = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(activity).apply { text = "Top"; height = 3000 })
        addView(FrameLayout(activity).apply {
          addView(Button(activity).apply {
            text = "Moved"; isAllCaps = false; translationY = -150f
            layoutParams = FrameLayout.LayoutParams(100, 100).apply { topMargin = 200 }
          })
        }, LinearLayout.LayoutParams(100, 100))
      }
      activity.setContentView(ScrollView(activity).apply { addView(content) })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Top"
      2. "Moved" · Button · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content.getChildAt(0), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsOnlyTheAndroidViewOverAnotherWithTheSameBounds() {
    // Compose gives no node info for the AndroidView under the other, so TalkBack doesn't reach its
    // View (F4c). The root has the same bounds as both too.
    composeTestRule.setContent {
      Box {
        AndroidView(factory = { Button(it).apply { text = "First"; isAllCaps = false; setOnClickListener {} } }, modifier = Modifier.size(100.dp))
        AndroidView(factory = { Button(it).apply { text = "Second"; isAllCaps = false; setOnClickListener {} } }, modifier = Modifier.size(100.dp))
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals(
      "1. \"Second\" · Button",
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextReadsTheChildrenOfACapturedViewWithNoSize() {
    // TalkBack never moves to a View with no size, but its children are drawn outside of it. The
    // captured area has no size either, so the child is outside of it.
    lateinit var frame: FrameLayout
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      frame = FrameLayout(activity).apply {
        isClickable = true
        contentDescription = "Frame"
        addView(Button(activity).apply { text = "Inside"; isAllCaps = false }, FrameLayout.LayoutParams(200, 100))
      }
      activity.setContentView(LinearLayout(activity).apply {
        clipChildren = false
        addView(frame, LinearLayout.LayoutParams(0, 0))
      })
    }
    composeTestRule.waitForIdle()

    assertEquals(
      """1. "Inside" · Button · offscreen""",
      accessibilityLegendText(RoboComponent.View(frame, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextKeepsTheViewOrderOfTheViewsDrawnOutsideOfAClickableAndroidViewWithNoSize() {
    // Compose gives a node to a clickable AndroidView with no size, and the Views drawn outside of
    // its holder View take its place. They are read in their own order: "C" in "A" before "B".
    // Compose reads the AndroidView before "Top" here.
    composeTestRule.setContent {
      Column(modifier = Modifier.size(200.dp).verticalScroll(rememberScrollState())) {
        Text(text = "Top", modifier = Modifier.height(100.dp))
        AndroidView(
          factory = { context ->
            FrameLayout(context).apply {
              clipChildren = false
              addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setOnClickListener {}
                addView(TextView(context).apply { text = "A" })
                addView(Button(context).apply { text = "C"; isAllCaps = false })
              }, FrameLayout.LayoutParams(200, 200))
              addView(Button(context).apply { text = "B"; isAllCaps = false }, FrameLayout.LayoutParams(200, 100).apply { topMargin = 200 })
            }
          },
          modifier = Modifier.size(0.dp).clickable {},
          update = { (it.parent as ViewGroup).clipChildren = false },
        )
        Text(text = "Below", modifier = Modifier.height(200.dp))
      }
    }

    assertEquals(
      """
      1. "A" · clickable
      2. "C" · Button
      3. "B" · Button
      4. "Top"
      5. "Below"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsAllTheViewsOfACapturedAndroidViewWithNoSize() {
    // The Views drawn outside of a holder View with no size take its place, all of them, when the
    // AndroidView itself is captured too.
    composeTestRule.setContent {
      Column(modifier = Modifier.size(200.dp)) {
        Text(text = "Top", modifier = Modifier.height(100.dp))
        AndroidView(
          factory = { context ->
            FrameLayout(context).apply {
              clipChildren = false
              addView(Button(context).apply { text = "A"; isAllCaps = false }, FrameLayout.LayoutParams(200, 100))
              addView(Button(context).apply { text = "B"; isAllCaps = false }, FrameLayout.LayoutParams(200, 100).apply { topMargin = 100 })
            }
          },
          modifier = Modifier.size(0.dp).clickable {}.testTag("holder"),
          update = { (it.parent as ViewGroup).clipChildren = false },
        )
      }
    }

    assertEquals(
      """
      1. "A" · Button · offscreen
      2. "B" · Button · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onNodeWithTag("holder").fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextOutlinesAPaneInsideAClickableGroup() {
    // TalkBack announces the title of a pane when it is shown, wherever the pane is, so a pane read
    // as part of a clickable group is still outlined. Compose can't merge a pane into a group.
    lateinit var group: LinearLayout
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      group = LinearLayout(activity).apply {
        setOnClickListener {}
        addView(FrameLayout(activity).apply {
          ViewCompat.setAccessibilityPaneTitle(this, "Filters")
          addView(TextView(activity).apply { text = "Unread only" })
        })
      }
      activity.setContentView(group)
    }
    composeTestRule.waitForIdle()

    assertEquals(
      """
      1. "Unread only" · clickable
      [pane "Filters": announced when shown]
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(group, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextShowsTheValueOfAFieldThatIsTheSameAsItsLabel() {
    composeTestRule.setContent {
      OutlinedTextField(value = "Email", onValueChange = {}, label = { Text(text = "Email") })
    }

    val legend = accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions()))

    assertTrue(legend, legend.contains("value: \"Email\""))
  }

  @Test
  fun composeLegendTextReadsTheTextsInAHiddenBoxOutOfViewAsInView() {
    // Hiding a Box that doesn't merge its children hides the Box only, not the texts in it, in view
    // and out of view alike.
    composeTestRule.setContent {
      Column(modifier = Modifier.size(200.dp).verticalScroll(rememberScrollState())) {
        Box(modifier = Modifier.semantics { hideFromAccessibility() }) {
          Text(text = "In view", modifier = Modifier.height(100.dp))
        }
        Spacer(modifier = Modifier.height(200.dp))
        Box(modifier = Modifier.semantics { hideFromAccessibility() }) {
          Text(text = "Out of view", modifier = Modifier.height(100.dp))
        }
      }
    }

    assertEquals(
      """
      1. "In view"
      2. "Out of view" · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextFollowsTheTraversalOrderThroughAnAndroidView() {
    composeTestRule.setContent {
      Column {
        Text(text = "Third", modifier = Modifier.semantics { traversalIndex = 2f })
        AndroidView(
          factory = { Button(it).apply { text = "Second"; isAllCaps = false; setOnClickListener {} } },
          modifier = Modifier.size(100.dp).semantics { traversalIndex = 1f },
        )
        Text(text = "First", modifier = Modifier.semantics { traversalIndex = 0f })
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals(
      """
      1. "First"
      2. "Second" · Button
      3. "Third"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextFollowsTheTraversalOrderThroughAComposeViewInAnAndroidView() {
    // The ComposeView in an AndroidView is ordered as a whole where the AndroidView is.
    composeTestRule.setContent {
      Column(modifier = Modifier.testTag("outer")) {
        Text(text = "Third", modifier = Modifier.semantics { traversalIndex = 2f })
        AndroidView(
          factory = { context -> ComposeView(context).apply { setContent { Text(text = "Second") } } },
          modifier = Modifier.size(100.dp).semantics { traversalIndex = 1f },
        )
        Text(text = "First", modifier = Modifier.semantics { traversalIndex = 0f })
      }
    }

    // The ComposeView is a root too, so the outer Compose is found by its tag.
    val node = composeTestRule.onNodeWithTag("outer").fetchSemanticsNode()

    assertEquals(
      """
      1. "First"
      2. "Second"
      3. "Third"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsAnAndroidViewOutOfViewWhereComposeOrdersItOnceInView() {
    // Out of view, the AndroidView comes after "Below" in the tree, but Compose reads it first once
    // scrolled into view, as it is above.
    composeTestRule.setContent {
      Column(modifier = Modifier.size(200.dp).verticalScroll(rememberScrollState())) {
        Text(text = "Top", modifier = Modifier.height(200.dp))
        Box(modifier = Modifier.height(200.dp)) {
          Text(text = "Below", modifier = Modifier.align(Alignment.BottomStart))
          AndroidView(
            factory = { Button(it).apply { text = "Above"; isAllCaps = false; setOnClickListener {} } },
            modifier = Modifier.size(width = 120.dp, height = 80.dp).align(Alignment.TopStart),
          )
        }
      }
    }

    assertEquals(
      """
      1. "Top"
      2. "Above" · Button · offscreen
      3. "Below" · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextLeavesOutTheViewsDrawnOutsideOfAnAndroidViewWithNoSize() {
    // Compose gives screen readers no node for an AndroidView with no size and no semantics of its
    // own, such as a click, so TalkBack never reaches its holder View or the Views drawn outside of
    // it, unlike in a View layout.
    composeTestRule.setContent {
      Column(modifier = Modifier.size(200.dp).verticalScroll(rememberScrollState())) {
        Text(text = "Top", modifier = Modifier.height(20.dp))
        AndroidView(
          factory = { context ->
            FrameLayout(context).apply {
              clipChildren = false
              addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setOnClickListener {}
                addView(TextView(context).apply { text = "A" })
                addView(Button(context).apply { text = "C"; isAllCaps = false })
              }, FrameLayout.LayoutParams(200, 200))
              addView(Button(context).apply { text = "B"; isAllCaps = false }, FrameLayout.LayoutParams(200, 100).apply { topMargin = 200 })
            }
          },
          modifier = Modifier.size(0.dp),
          update = { (it.parent as ViewGroup).clipChildren = false },
        )
        Text(text = "Below", modifier = Modifier.height(200.dp))
      }
    }

    assertEquals(
      """
      1. "Top"
      2. "Below"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsAnAndroidViewThatItsScrollingParentScrollsOutOfAScreenLargerThanIt() {
    // Compose clips the AndroidView out of the column, which the View of the AndroidView can't see,
    // as it is still on the screen.
    composeTestRule.setContent {
      Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.size(200.dp).verticalScroll(rememberScrollState())) {
          Text(text = "Top", modifier = Modifier.height(200.dp))
          Box(modifier = Modifier.height(200.dp)) {
            Text(text = "Below", modifier = Modifier.align(Alignment.BottomStart))
            AndroidView(
              factory = { Button(it).apply { text = "Above"; isAllCaps = false; setOnClickListener {} } },
              modifier = Modifier.size(width = 120.dp, height = 80.dp).align(Alignment.TopStart),
            )
          }
        }
        Text(text = "After")
      }
    }

    assertEquals(
      """
      1. "Top"
      2. "Above" · Button · offscreen
      3. "Below" · offscreen
      4. "After"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextLeavesOutTheViewsOfAnAndroidViewOutOfAScreenThatDoesNotScroll() {
    composeTestRule.setContent {
      Box(modifier = Modifier.fillMaxSize()) {
        Text(text = "Header")
        AndroidView(
          factory = { buttonColumn(it, "B1", "B2", "B3") },
          modifier = Modifier.offset(y = 760.dp).size(width = 120.dp, height = 240.dp),
        )
      }
    }

    assertEquals(
      """
      1. "Header"
      2. "B1" · Button
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextLeavesOutTheViewsOfAnAndroidViewOutOfTheAxisItsScrollingParentScrollsOn() {
    composeTestRule.setContent {
      Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        AndroidView(
          factory = { buttonRow(it, "W1", "W2", "W3", "W4") },
          modifier = Modifier.wrapContentWidth(align = Alignment.Start, unbounded = true)
            .size(width = 640.dp, height = 80.dp),
        )
        Text(text = "Rest", modifier = Modifier.height(1000.dp))
      }
    }

    assertEquals(
      """
      1. "W1" · Button
      2. "W2" · Button
      3. "W3" · Button
      4. "Rest"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsTheViewsOfAnAndroidViewThatComposeOnlyClipsOut() {
    // The Views can't see where Compose clips them, so they tell TalkBack that they are visible,
    // and it stops at them, though they are not drawn.
    composeTestRule.setContent {
      Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.size(width = 120.dp, height = 120.dp).clipToBounds()) {
          AndroidView(
            factory = { buttonColumn(it, "B1", "B2", "B3") },
            modifier = Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true).height(240.dp),
          )
        }
        Text(text = "After")
      }
    }

    assertEquals(
      """
      1. "B1" · Button
      2. "B2" · Button
      3. "B3" · Button · offscreen
      4. "After"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsTheViewsOfAnAndroidViewThatComposeOnlyClipsOutOnceScrolledIntoView() {
    // Once scrolled into view, the AndroidView is where Compose only clips out "B3", which TalkBack
    // stops at there.
    composeTestRule.setContent {
      Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(text = "Top", modifier = Modifier.height(1000.dp))
        Box(modifier = Modifier.size(width = 120.dp, height = 120.dp).clipToBounds()) {
          AndroidView(
            factory = { buttonColumn(it, "B1", "B2", "B3") },
            modifier = Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true).height(240.dp),
          )
        }
      }
    }

    assertEquals(
      """
      1. "Top"
      2. "B1" · Button · offscreen
      3. "B2" · Button · offscreen
      4. "B3" · Button · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsTheViewsThatAScrollViewScrollsIntoViewWhereComposeOnlyClipsItOut() {
    // Compose clips out the ScrollView, but its Views tell TalkBack that they are visible, so it
    // stops at them and scrolls the ScrollView to the rest.
    composeTestRule.setContent {
      Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.size(width = 120.dp, height = 80.dp).clipToBounds()) {
          AndroidView(
            factory = { context ->
              buttonColumn(context, "A1").apply {
                val height = (80 * context.resources.displayMetrics.density).toInt()
                addView(
                  ScrollView(context).apply { addView(buttonColumn(context, "S1", "S2", "S3")) },
                  LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height),
                )
              }
            },
            modifier = Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true).height(160.dp),
          )
        }
        Text(text = "After")
      }
    }

    assertEquals(
      """
      1. "A1" · Button
      2. "S1" · Button · offscreen
      3. "S2" · Button · offscreen
      4. "S3" · Button · offscreen
      5. "After"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextReadsTheViewsOfAnAndroidViewThatAScrollViewAboveComposeScrollsIntoView() {
    // A ScrollView scrolls the ComposeView, and the AndroidView in it, onto the screen, where the
    // Views in the AndroidView tell TalkBack that they are visible.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      val height = (1000 * activity.resources.displayMetrics.density).toInt()
      activity.setContentView(
        ScrollView(activity).apply {
          addView(
            LinearLayout(activity).apply {
              orientation = LinearLayout.VERTICAL
              addView(
                TextView(activity).apply { text = "Top" },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height),
              )
              addView(ComposeView(activity).apply {
                setContent {
                  Column {
                    Text(text = "Text")
                    AndroidView(
                      factory = { context -> buttonColumn(context, "B1", "B2") },
                      modifier = Modifier.size(width = 120.dp, height = 160.dp),
                    )
                  }
                }
              })
            },
          )
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Top"
      2. "Text" · offscreen
      3. "B1" · Button · offscreen
      4. "B2" · Button · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextLeavesOutTheViewsOfAnAndroidViewOutOfTheComposeViewThatAScrollViewScrolls() {
    // The ComposeView clips what Compose draws out of it, where scrolling the ScrollView doesn't
    // bring it, and the Views there tell TalkBack that they are not visible.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      val height = (1000 * activity.resources.displayMetrics.density).toInt()
      activity.setContentView(
        ScrollView(activity).apply {
          addView(
            LinearLayout(activity).apply {
              orientation = LinearLayout.VERTICAL
              addView(
                TextView(activity).apply { text = "Top" },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height),
              )
              addView(ComposeView(activity).apply {
                setContent {
                  Box(modifier = Modifier.size(width = 120.dp, height = 100.dp)) {
                    AndroidView(
                      factory = { context -> buttonColumn(context, "B1", "B2", "B3") },
                      modifier = Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true).height(240.dp),
                    )
                  }
                }
              })
              addView(
                TextView(activity).apply { text = "Bottom" },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height),
              )
            },
          )
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Top"
      2. "B1" · Button · offscreen
      3. "B2" · Button · offscreen
      4. "Bottom" · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsTheViewsOfAnAndroidViewInAComposeViewInAnAndroidViewThatComposeScrolls() {
    // The outer Compose scrolls the AndroidView that holds the inner ComposeView, and the Views in
    // the inner AndroidView with it.
    composeTestRule.setContent {
      Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(text = "Top", modifier = Modifier.height(1000.dp))
        AndroidView(
          factory = { context ->
            ComposeView(context).apply {
              setContent {
                AndroidView(
                  factory = { inner -> buttonColumn(inner, "B1", "B2") },
                  modifier = Modifier.size(width = 120.dp, height = 160.dp),
                )
              }
            }
          },
          modifier = Modifier.size(width = 120.dp, height = 160.dp),
        )
        Text(text = "Rest")
      }
    }

    assertEquals(
      """
      1. "Top"
      2. "B1" · Button · offscreen
      3. "B2" · Button · offscreen
      4. "Rest" · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  /** Buttons, 80dp tall each, one under the other. */
  private fun buttonColumn(context: android.content.Context, vararg texts: String) = LinearLayout(context).apply {
    orientation = LinearLayout.VERTICAL
    val height = (80 * context.resources.displayMetrics.density).toInt()
    texts.forEach { text ->
      addView(
        Button(context).apply { this.text = text; isAllCaps = false; setOnClickListener {} },
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height),
      )
    }
  }

  /** Buttons, 160dp wide each, side by side. */
  private fun buttonRow(context: android.content.Context, vararg texts: String) = LinearLayout(context).apply {
    orientation = LinearLayout.HORIZONTAL
    val width = (160 * context.resources.displayMetrics.density).toInt()
    texts.forEach { text ->
      addView(
        Button(context).apply { this.text = text; isAllCaps = false; setOnClickListener {} },
        LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT),
      )
    }
  }

  @Test
  fun composeLegendTextReadsTheViewsOfACapturedAndroidView() {
    // Compose hides the holder View of the AndroidView, the root of the captured tree here, but
    // TalkBack stops at the Views in it.
    composeTestRule.setContent {
      Column {
        Text(text = "Compose")
        AndroidView(
          factory = { Button(it).apply { text = "Native"; isAllCaps = false; setOnClickListener {} } },
          modifier = Modifier.size(100.dp).testTag("native"),
        )
      }
    }

    val node = composeTestRule.onNodeWithTag("native").fetchSemanticsNode()

    assertEquals(
      "1. \"Native\" · Button",
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun legendTurnsOnTheToolFlagOnlyWhileItReadsTheTree() {
    // A listener runs while the screen reader turns on and off, and its requests are not from a tool.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(TextView(activity).apply { text = "Name" })
    }
    composeTestRule.waitForIdle()
    val manager = composeTestRule.activity.getSystemService(AccessibilityManager::class.java)
    val seen = mutableListOf<Boolean>()
    val listener = AccessibilityManager.AccessibilityStateChangeListener {
      seen += manager.isRequestFromAccessibilityTool
    }
    manager.addAccessibilityStateChangeListener(listener)
    try {
      val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions()))
    } finally {
      manager.removeAccessibilityStateChangeListener(listener)
    }

    assertEquals(listOf(false, false), seen)
  }

  @Test
  fun legendRestoresAccessibilityStateWhenTurningOnTheScreenReaderFails() {
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(TextView(activity).apply { text = "Name" })
    }
    composeTestRule.waitForIdle()
    val manager = composeTestRule.activity.getSystemService(AccessibilityManager::class.java)
    // Fails once the screen reader is on, so the legend must turn it off again.
    val failure = IllegalStateException("Listener failed")
    val listener = AccessibilityManager.AccessibilityStateChangeListener { enabled ->
      if (enabled) throw failure
    }
    manager.addAccessibilityStateChangeListener(listener)
    try {
      val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
      val thrown = assertThrows(IllegalStateException::class.java) {
        accessibilityLegendText(RoboComponent.View(content, RoborazziOptions()))
      }
      assertSame(failure, thrown)
    } finally {
      manager.removeAccessibilityStateChangeListener(listener)
    }

    assertFalse(manager.isEnabled)
    assertFalse(manager.isTouchExplorationEnabled)
    assertEquals(
      emptyList<Any>(),
      manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK),
    )
  }

  @Test
  fun viewLegendTextLeavesOutAViewWhoseProviderGivesNoNodeForIt() {
    // A screen reader gets no node for the frame, so it reaches nothing inside it either.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(object : FrameLayout(activity) {
          override fun getAccessibilityNodeProvider() = object : AccessibilityNodeProvider() {
            override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? = null
          }
        }.apply { addView(Button(activity).apply { text = "Inside"; isAllCaps = false }) })
        addView(Button(activity).apply { text = "Shown"; isAllCaps = false })
      })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals("1. \"Shown\" · Button", accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())))
  }

  @Test
  fun viewLegendTextLeavesOutAViewWithoutSizeButReadsWhatItDrawsOutsideOfIt() {
    // A View with no size is not visible to the user, and scrolling doesn't give it a size, but
    // Android reads a child it draws outside of itself as visible.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        addView(Button(activity).apply { text = "Flat"; isAllCaps = false }, LinearLayout.LayoutParams(100, 0))
        addView(FrameLayout(activity).apply {
          clipChildren = false
          addView(Button(activity).apply { text = "Outside"; isAllCaps = false }, FrameLayout.LayoutParams(300, 100))
        }, LinearLayout.LayoutParams(100, 0))
        addView(Button(activity).apply { text = "Shown"; isAllCaps = false })
      })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Outside" · Button
      2. "Shown" · Button
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextLeavesOutViewsAScrollViewCanMoveOnlyAlongAClipAboveIt() {
    // The frame clips the bottom half of the scroll view. Scrolling sideways brings "Reachable" into
    // view, but not "Low", which is in the clipped half.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      val row = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(TextView(activity).apply { text = "Shown" }, LinearLayout.LayoutParams(300, 20))
        addView(Button(activity).apply { text = "Reachable"; isAllCaps = false }, LinearLayout.LayoutParams(100, 20).apply { leftMargin = 5000; topMargin = 20 })
        addView(Button(activity).apply { text = "Low"; isAllCaps = false }, LinearLayout.LayoutParams(100, 20).apply { leftMargin = 100; topMargin = 70 })
      }
      activity.setContentView(LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(FrameLayout(activity).apply {
          addView(android.widget.HorizontalScrollView(activity).apply { addView(row) }, FrameLayout.LayoutParams(1000, 100).apply { topMargin = 50 })
        }, LinearLayout.LayoutParams(1000, 100))
      })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Shown"
      2. "Reachable" · Button · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextReadsAViewThatAnOuterScrollViewBringsIntoViewOnTheOtherAxis() {
    // The row scrolls sideways and is clipped at the bottom of the outer scroll view, which
    // scrolls down: together they bring "Deep" into view.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      val row = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(TextView(activity).apply { text = "Start" }, LinearLayout.LayoutParams(300, 20))
        addView(Button(activity).apply { text = "Deep"; isAllCaps = false }, LinearLayout.LayoutParams(100, 20).apply { leftMargin = 5000; topMargin = 70 })
      }
      activity.setContentView(LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(ScrollView(activity).apply {
          addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(android.widget.HorizontalScrollView(activity).apply { addView(row) }, LinearLayout.LayoutParams(1000, 100).apply { topMargin = 50 })
            addView(View(activity), LinearLayout.LayoutParams(1000, 1000))
          })
        }, LinearLayout.LayoutParams(1000, 100))
      })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Start"
      2. "Deep" · Button · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextLeavesOutAViewClippedAboveAScrollViewInAnotherScrollView() {
    // The frame clips the inner scroll view at the bottom, and both scroll views scroll only
    // sideways, so no scrolling brings "Low" into view.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      val innerRow = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(TextView(activity).apply { text = "Inner" }, LinearLayout.LayoutParams(300, 20))
        addView(Button(activity).apply { text = "Low"; isAllCaps = false }, LinearLayout.LayoutParams(100, 20).apply { leftMargin = 5000; topMargin = 70 })
      }
      val outerRow = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(TextView(activity).apply { text = "Outer" }, LinearLayout.LayoutParams(1000, 20))
        addView(FrameLayout(activity).apply {
          addView(android.widget.HorizontalScrollView(activity).apply { addView(innerRow) }, FrameLayout.LayoutParams(1000, 100))
        }, LinearLayout.LayoutParams(1000, 50).apply { leftMargin = 1000 })
      }
      activity.setContentView(LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(android.widget.HorizontalScrollView(activity).apply { addView(outerRow) }, LinearLayout.LayoutParams(1000, 200))
      })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Outer"
      2. "Inner" · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextLeavesOutAPartOfTheScreenInAScrollViewClippedOutByAParentThatDoesNotScroll() {
    // Only the content of the scroll view is captured, and the frame clips the whole scroll view out.
    lateinit var inner: View
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      inner = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(activity).apply { text = "Inside" })
        addView(TextView(activity).apply { text = "Far"; height = 3000 })
      }
      activity.setContentView(LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(FrameLayout(activity).apply {
          addView(ScrollView(activity).apply { addView(inner) }, FrameLayout.LayoutParams(100, 100).apply { topMargin = 200 })
        }, LinearLayout.LayoutParams(100, 100))
        addView(Button(activity).apply { text = "Shown"; isAllCaps = false })
      })
    }
    composeTestRule.waitForIdle()

    assertEquals("", accessibilityLegendText(RoboComponent.View(inner, RoborazziOptions())))
  }

  @Test
  fun composeLegendTextReadsStatesAndActionsOnApi35() = assertComposeStatesAndActions()

  // Below API 30, Compose keeps the state description in the node extras, and below API 34 the
  // legend reads the tree without the accessibility tool flag.
  @Test
  @Config(sdk = [29])
  fun composeLegendTextReadsStatesAndActionsOnApi29() = assertComposeStatesAndActions()

  @Test
  @Config(sdk = [26])
  fun composeLegendTextReadsStatesAndActionsOnApi26() = assertComposeStatesAndActions()

  private fun assertComposeStatesAndActions() {
    composeTestRule.setContent {
      Column {
        Text(text = "Sync", modifier = Modifier.semantics { stateDescription = "Paused" })
        Row(
          modifier = Modifier.toggleable(value = true, role = Role.Checkbox, onValueChange = {}),
        ) {
          Text(text = "Wi-Fi")
        }
        Switch(checked = false, onCheckedChange = {}, modifier = Modifier.semantics { contentDescription = "Bluetooth" })
        Text(
          text = "Inbox",
          modifier = Modifier.combinedClickable(
            role = Role.Button,
            onClickLabel = "Open",
            onLongClickLabel = "Copy",
            onLongClick = {},
            onClick = {},
          ),
        )
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()

    assertEquals(
      """
      1. "Sync" · Paused
      2. "Wi-Fi" · Checkbox · checked
      3. "Bluetooth" · Switch · Off
      4. "Inbox" · Button · click: Open, long click: Copy
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  @Config(sdk = [29])
  fun viewLegendTextReadsAStateDescriptionFromAndroidXBeforeApi30() {
    // ViewCompat keeps the state description in the node extras before API 30.
    composeTestRule.activityRule.scenario.onActivity { activity ->
      activity.setContentView(LinearLayout(activity).apply {
        addView(TextView(activity).apply {
          text = "Sync"
          ViewCompat.setStateDescription(this, "Paused")
        })
      })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      "1. \"Sync\" · Paused",
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  @Config(sdk = [27])
  fun viewLegendTextReadsAHeadingAndAPaneTitleFromAndroidXBeforeApi28() {
    // ViewCompat keeps the heading and the pane title in the node extras before API 28.
    composeTestRule.activityRule.scenario.onActivity { activity ->
      activity.setContentView(LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(activity).apply {
          text = "Account"
          ViewCompat.setAccessibilityHeading(this, true)
        })
        addView(LinearLayout(activity).apply {
          ViewCompat.setAccessibilityPaneTitle(this, "Filters")
          addView(TextView(activity).apply { text = "Unread only" })
        })
      })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Account" · Heading
      2. "Unread only"
      [pane "Filters": announced when shown]
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun captureRestoresAccessibilityState() {
    composeTestRule.setContent { ComposeScreen() }
    val manager = composeTestRule.activity.getSystemService(AccessibilityManager::class.java)
    assertFalse(manager.isEnabled)

    composeTestRule.onRoot().captureRoboImage(
      filePath = "build/outputs/roborazzi/accessibility-legend-restore.png",
      roborazziOptions = legendOptions,
    )

    assertFalse(manager.isEnabled)
    assertFalse(manager.isTouchExplorationEnabled)
    assertEquals(
      emptyList<Any>(),
      manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK),
    )
  }

  @Test
  fun view() {
    composeTestRule.runOnUiThread { composeTestRule.activity.setContentView(viewScreen()) }

    onView(isRoot()).captureRoboImage(roborazziOptions = legendOptions)
  }

  @Test
  @Config(sdk = [27])
  fun viewLegendTextReadsAScreenReaderFocusableRowAsOneStopBeforeApi28() {
    // ViewCompat keeps the flag in the node extras before API 28.
    composeTestRule.activityRule.scenario.onActivity { activity ->
      activity.setContentView(
        LinearLayout(activity).apply {
          ViewCompat.setScreenReaderFocusable(this, true)
          addView(TextView(activity).apply { text = "Alpha" })
          addView(TextView(activity).apply { text = "Beta" })
        },
      )
    }

    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
    assertEquals("1. \"Alpha, Beta\"", accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())))
  }

  @Test
  fun viewLegendTextLeavesOutViewsInATransparentParentOffTheScreen() {
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      val content = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(activity).apply { text = "Top"; height = 3000 })
        // The tree skips this parent, as it is not important for accessibility.
        addView(LinearLayout(activity).apply {
          alpha = 0f
          importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
          addView(Button(activity).apply { text = "Hidden"; isAllCaps = false })
        })
        addView(Button(activity).apply { text = "Shown"; isAllCaps = false })
      }
      activity.setContentView(ScrollView(activity).apply { addView(content) })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Top"
      2. "Shown" · Button · offscreen
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content.getChildAt(0), RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendText() {
    composeTestRule.runOnUiThread { composeTestRule.activity.setContentView(viewScreen()) }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
    val root = RoboComponent.View(content.getChildAt(0), RoborazziOptions())

    assertEquals(
      """
      1. "Account" · Heading
      2. "SEND" · Button
      3. ⚠ NO LABEL · Button
      4. "Remember me" · Checkbox · not checked
      5. "Email" · EditText
         ⚠ error: "Required"
      6. ⚠ NO LABEL · EditText
         value: "Taro"
      """.trimIndent(),
      accessibilityLegendText(root),
    )
  }

  @Test
  fun offscreenNodeInfoComparisonComparesTheNodesOfAComposeViewInAnAndroidView() {
    composeTestRule.setContent {
      Column {
        Text(text = "Outer")
        AndroidView(factory = { context -> ComposeView(context).apply { setContent { Text(text = "Inner") } } })
      }
    }
    composeTestRule.waitForIdle()

    val comparison = accessibilityLegendOffscreenNodeInfoComparison(
      RoboComponent.Screen(rootsOrderByDepth = fetchRobolectricWindowRoots(), roborazziOptions = RoborazziOptions()),
    )

    // "Outer", the AndroidView, and "Inner" in the ComposeView in it.
    assertEquals(3, comparison.compared)
    assertEquals("", comparison.mismatches.joinToString("\n"))
  }

  @Test
  fun dialog() {
    composeTestRule.setContent { DialogScreen() }

    captureScreenRoboImage(roborazziOptions = legendOptions)
  }

  @Test
  fun dialogLegendText() {
    composeTestRule.setContent { DialogScreen() }
    composeTestRule.waitForIdle()

    val screen = RoboComponent.Screen(
      rootsOrderByDepth = fetchRobolectricWindowRoots(),
      roborazziOptions = RoborazziOptions(),
    )

    assertEquals(
      """
      1. "Delete the message?"
      2. "Delete" · Button
      """.trimIndent(),
      accessibilityLegendText(screen),
    )
  }

  private fun viewScreen(): LinearLayout {
    val activity = composeTestRule.activity
    return LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      addView(TextView(activity).apply {
        text = "Account"
        textSize = 24f
        isAccessibilityHeading = true
      })
      addView(Button(activity).apply { text = "Send" })
      addView(ImageButton(activity).apply { setImageResource(android.R.drawable.ic_menu_share) })
      addView(CheckBox(activity).apply { text = "Remember me" })
      addView(EditText(activity).apply {
        hint = "Email"
        error = "Required"
      })
      addView(EditText(activity).apply {
        contentDescription = "Name"
        setText("Taro")
      })
    }
  }
}

// Kept apart from AccessibilityLegendTest on purpose: its class-level device
// qualifiers would apply to SDK 25 too, and Robolectric 4.18 crashes when
// parsing qualifiers below API 26 (Configuration.colorMode is API 26+).
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [25])
class AccessibilityLegendBelowApi26Test {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun composeLegendFailsBelowApi26() {
    composeTestRule.setContent { ComposeScreen() }

    val node = composeTestRule.onRoot().fetchSemanticsNode()
    val error = assertThrows(IllegalStateException::class.java) {
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions()))
    }
    assertTrue(error.message!!.contains("API 26"))
  }
}

@androidx.compose.runtime.Composable
private fun DialogScreen() {
  MaterialTheme {
    Surface {
      Text(text = "Inbox", modifier = Modifier.padding(16.dp))
    }
    Dialog(onDismissRequest = {}) {
      Surface(shape = MaterialTheme.shapes.large) {
        Column(modifier = Modifier.padding(24.dp)) {
          Text(text = "Delete the message?")
          TextButton(onClick = {}) { Text(text = "Delete") }
        }
      }
    }
  }
}

@androidx.compose.runtime.Composable
private fun ComposeScreen() {
  MaterialTheme {
    Surface {
      Column(modifier = Modifier.padding(16.dp)) {
        Text(
          text = "Sound settings",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.semantics { heading() },
        )
        Text(text = "Volume")
        Slider(value = 30f, onValueChange = {}, valueRange = 0f..100f, steps = 9)
        OutlinedTextField(
          value = "anna@",
          onValueChange = {},
          label = { Text(text = "Email") },
          isError = true,
          supportingText = { Text(text = "Invalid address") },
          modifier = Modifier
            .fillMaxWidth()
            .semantics { error("Invalid address") },
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = true, role = Role.Switch, onValueChange = {})
            .padding(vertical = 8.dp),
        ) {
          Text(text = "Save passwords", modifier = Modifier.weight(1f))
          Switch(checked = true, onCheckedChange = null)
        }
        Text(
          text = "Downloaded 3 of 5 files",
          modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Surface(
          tonalElevation = 4.dp,
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics { paneTitle = "Filters" },
        ) {
          Text(text = "Unread only", modifier = Modifier.padding(8.dp))
        }
        TabRow(selectedTabIndex = 0) {
          listOf("Inbox", "Sent").forEachIndexed { index, title ->
            Tab(selected = index == 0, onClick = {}, text = { Text(text = title) })
          }
        }
      }
    }
  }
}

private val COLUMN_UNDER_A_BOX_LEGEND = """
  1. "Line 0"
  2. "Line 1"
  3. "Line 2"
  4. "Line 3"
  5. "Line 4"
  6. "Line 5"
  7. "Line 6"
  8. "Line 7"
  9. "Line 8" · offscreen
  10. "Line 9" · offscreen
  11. "Over"
""".trimIndent()

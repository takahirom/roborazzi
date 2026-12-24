@file:OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)

package com.github.takahirom.roborazzi.sample

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import android.widget.FrameLayout
import android.widget.ScrollView
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.hideFromAccessibility
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.core.view.ViewCompat
import com.github.takahirom.roborazzi.accessibility.legend.accessibilityLegendStops
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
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
  fun viewLegendTextHidesTheTextOfAPasswordNodeThatLabelsAField() {
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(activity).apply {
          text = "hunter2"
          labelFor = 42
          ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
              super.onInitializeAccessibilityNodeInfo(host, info)
              info.isPassword = true
            }
          })
        })
        addView(EditText(activity).apply { id = 42 })
      })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "•••••••"
      2. "•••••••" · EditText
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextLeavesOutHiddenTextsOfAComposeViewScrolledOutOfTheScreen() {
    // TalkBack doesn't read the hidden texts once the ScrollView scrolls the row into view.
    lateinit var scrollView: ScrollView
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      val height = activity.resources.displayMetrics.heightPixels * 2
      scrollView = ScrollView(activity).apply {
        addView(LinearLayout(activity).apply {
          orientation = LinearLayout.VERTICAL
          addView(
            TextView(activity).apply { text = "Top" },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height),
          )
          addView(ComposeView(activity).apply {
            setContent {
              Row(modifier = Modifier.clickable {}) {
                Text(text = "Show")
                Text(text = "Secret", modifier = Modifier.semantics { hideFromAccessibility() })
                Text(text = "Faded", modifier = Modifier.graphicsLayer(alpha = 0f))
              }
            }
          })
        })
      }
      activity.setContentView(scrollView)
    }
    composeTestRule.waitForIdle()
    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    val outOfView = accessibilityLegendText(RoboComponent.View(content, RoborazziOptions()))
    composeTestRule.runOnUiThread { scrollView.fullScroll(View.FOCUS_DOWN) }
    composeTestRule.waitForIdle()
    val inView = accessibilityLegendText(RoboComponent.View(content, RoborazziOptions()))

    assertEquals("1. \"Top\"", outOfView)
    assertEquals("1. \"Top\"\n2. \"Show\" · clickable", inView)
  }

  @Test
  fun legendRestoresAllAccessibilityStateWhenRestoringAPartFails() {
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(TextView(activity).apply { text = "Name" })
    }
    composeTestRule.waitForIdle()
    val manager = composeTestRule.activity.getSystemService(AccessibilityManager::class.java)
    val setupFailure = IllegalStateException("Setup failed")
    val restoreFailure = IllegalStateException("Restore failed")
    val stateListener = AccessibilityManager.AccessibilityStateChangeListener { if (it) throw setupFailure }
    val touchListener = AccessibilityManager.TouchExplorationStateChangeListener { if (!it) throw restoreFailure }
    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
    fun assertRestored() {
      assertFalse(manager.isEnabled)
      assertFalse(manager.isTouchExplorationEnabled)
      assertEquals(
        emptyList<Any>(),
        manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK),
      )
    }
    manager.addTouchExplorationStateChangeListener(touchListener)
    try {
      val restoreOnly = assertThrows(IllegalStateException::class.java) {
        accessibilityLegendText(RoboComponent.View(content, RoborazziOptions()))
      }
      assertSame(restoreFailure, restoreOnly)
      assertRestored()

      manager.addAccessibilityStateChangeListener(stateListener)
      val both = assertThrows(IllegalStateException::class.java) {
        accessibilityLegendText(RoboComponent.View(content, RoborazziOptions()))
      }
      assertSame(setupFailure, both)
      assertEquals(listOf(restoreFailure), both.suppressed.toList())
      assertRestored()
    } finally {
      manager.removeAccessibilityStateChangeListener(stateListener)
      manager.removeTouchExplorationStateChangeListener(touchListener)
    }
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
  fun viewLegendTextLeavesOutTheContentDescriptionOfAFieldWithOnlyASpace() {
    composeTestRule.runOnUiThread {
      composeTestRule.activity.setContentView(
        EditText(composeTestRule.activity).apply {
          contentDescription = "Name"
          setText(" ")
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
    val stop = accessibilityLegendStops(RoboComponent.View(content, RoborazziOptions())).single()

    assertEquals(null, stop.label)
  }

  @Test
  fun viewLegendTextShowsTheValueOfAFieldThatADelegateReplaces() {
    // TalkBack reads the text of the node info, which a delegate can change.
    composeTestRule.runOnUiThread {
      composeTestRule.activity.setContentView(
        EditText(composeTestRule.activity).apply {
          hint = "Code"
          setText("secret")
          ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
              super.onInitializeAccessibilityNodeInfo(host, info)
              info.text = "replaced"
            }
          })
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
    val text = accessibilityLegendText(RoboComponent.View(content, RoborazziOptions()))

    assertEquals(text, true to false, text.contains("replaced") to text.contains("secret"))
  }

  @Test
  fun legendStopShowsNoClickLabelsForADisabledStop() {
    composeTestRule.runOnUiThread {
      composeTestRule.activity.setContentView(
        TextView(composeTestRule.activity).apply {
          text = "More"
          isEnabled = false
          // Android gives a disabled View no click actions itself.
          ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
              super.onInitializeAccessibilityNodeInfo(host, info)
              info.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(AccessibilityNodeInfoCompat.ACTION_CLICK, "Open"))
              info.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, "Copy"))
            }
          })
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
    val stop = accessibilityLegendStops(RoboComponent.View(content, RoborazziOptions())).single()

    assertEquals(emptyList<String>() to false, stop.actions to stop.hasAction)
    assertEquals("\"More\" · disabled", stop.line)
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
  fun viewLegendTextReadsTheCutOffLabelOfAPartlyVisibleRow() {
    // The row is cut at the bottom of the ScrollView, above its text. It has a label, though the
    // label is not in the image. A button is not part of the label of the row it is in,
    // and TalkBack doesn't stop at a row with only a button, which the legend says.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      fun row(title: String?, cutOff: View) = LinearLayout(activity).apply {
        setOnClickListener {}
        title?.let { addView(TextView(activity).apply { text = it }, LinearLayout.LayoutParams(150, 40)) }
        addView(cutOff, LinearLayout.LayoutParams(150, 40).apply { topMargin = 60 })
      }
      fun list(title: String?, cutOff: View) = ScrollView(activity).apply {
        addView(LinearLayout(activity).apply {
          orientation = LinearLayout.VERTICAL
          addView(TextView(activity).apply { text = "Top" }, LinearLayout.LayoutParams(300, 150))
          addView(row(title, cutOff), LinearLayout.LayoutParams(300, 100))
          addView(Button(activity).apply { text = "Below"; isAllCaps = false }, LinearLayout.LayoutParams(300, 500))
        })
      }
      activity.setContentView(LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(list(title = null, cutOff = TextView(activity).apply { text = "Cut off" }), LinearLayout.LayoutParams(300, 200))
        addView(list(title = "Title", cutOff = TextView(activity).apply { text = "Subtitle" }), LinearLayout.LayoutParams(300, 200))
        addView(list(title = null, cutOff = Button(activity).apply { text = "Action" }), LinearLayout.LayoutParams(300, 200))
      })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Top"
      2. "Cut off" · clickable
      3. "Top"
      4. "Title" · clickable
      5. "Top"
      6. clickable · no label
         TalkBack stops only inside it
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsTheCutOffLabelOfAPartlyVisibleRow() {
    // Compose UI 1.8 gives no node info for the text that is cut off, but the row has a label. The
    // button, the focusable text, the text with a long click and the hidden text are not part of it,
    // and the characters of a password are masked. As when all of it is in
    // view, TalkBack doesn't stop at a row with only a button, or at one that doesn't merge its
    // text, and a row with only a hidden text has no label.
    composeTestRule.setContent {
      @Composable
      fun list(modifier: Modifier = Modifier.clickable {}, row: @Composable () -> Unit) {
        Column(modifier = Modifier.height(100.dp).verticalScroll(rememberScrollState())) {
          Text(text = "Top", modifier = Modifier.height(80.dp))
          Row(modifier = Modifier.fillMaxWidth().then(modifier)) { row() }
          Text(text = "Below")
        }
      }
      Column {
        list {
          Text(text = "Cut off", modifier = Modifier.padding(top = 40.dp))
          Text(text = "Hidden", modifier = Modifier.padding(top = 40.dp).semantics { hideFromAccessibility() })
          Text(text = "Action", modifier = Modifier.padding(top = 40.dp).clickable {})
          Text(text = "Focus", modifier = Modifier.padding(top = 40.dp).focusable())
          Text(text = "Long", modifier = Modifier.padding(top = 40.dp).semantics { onLongClick { true } })
        }
        list {
          Text(text = "Title", modifier = Modifier.height(20.dp))
          Text(text = "Subtitle", modifier = Modifier.padding(top = 40.dp))
        }
        list {
          Text(text = "Hidden", modifier = Modifier.padding(top = 40.dp).semantics { hideFromAccessibility() })
        }
        list {
          Text(text = "Action", modifier = Modifier.padding(top = 40.dp).clickable {})
        }
        list(modifier = Modifier.focusable()) {
          Text(text = "Not merged", modifier = Modifier.padding(top = 40.dp))
        }
        list {
          Text(text = "Secret", modifier = Modifier.padding(top = 40.dp).semantics { password() })
        }
      }
    }

    assertEquals(
      """
      1. "Top"
      2. "Cut off" · clickable
      3. "Top"
      4. "Title" · clickable
      5. "Top"
      6. ⚠ NO LABEL · clickable
      7. "Top"
      8. clickable · no label
         TalkBack stops only inside it
      9. "Top"
      10. "Top"
      11. "••••••" · clickable
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsTheCutOffLabelInAHiddenParentThatDoesNotMerge() {
    // hideFromAccessibility on a node that doesn't merge hides only that node (B9b).
    composeTestRule.setContent {
      Column(modifier = Modifier.height(100.dp).verticalScroll(rememberScrollState())) {
        Text(text = "Top", modifier = Modifier.height(80.dp))
        Row(modifier = Modifier.fillMaxWidth().clickable {}) {
          Box(modifier = Modifier.padding(top = 40.dp).semantics { hideFromAccessibility() }) {
            Text(text = "Cut off")
          }
        }
      }
    }

    assertEquals(
      """
      1. "Top"
      2. "Cut off" · clickable
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextLeavesOutTheCutOffTextOfAPartlyVisibleGroupThatDoesNotMerge() {
    // TalkBack stops at each text in a Card, so the text that is cut off is not the label of the
    // Card.
    composeTestRule.setContent {
      Column(modifier = Modifier.height(100.dp).verticalScroll(rememberScrollState())) {
        Text(text = "Top", modifier = Modifier.height(40.dp))
        Card {
          Text(text = "In view", modifier = Modifier.height(40.dp))
          Text(text = "Cut off", modifier = Modifier.padding(top = 40.dp))
        }
      }
    }

    assertEquals(
      """
      1. "Top"
      2. "In view"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReportsAnElementThatClipsOutItsOwnLabel() {
    // All of the element is in view, but it never shows its label, so TalkBack doesn't read it. An
    // element drawn smaller than its size is not clipped.
    composeTestRule.setContent {
      Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.size(48.dp).clipToBounds().clickable {}) {
          Text(text = "Clipped", modifier = Modifier.offset(y = 100.dp))
        }
        Box(modifier = Modifier.scale(0.5f).size(48.dp).clipToBounds().clickable {}) {
          Text(text = "Clipped", modifier = Modifier.offset(y = 100.dp))
        }
      }
    }

    assertEquals(
      """
      1. ⚠ NO LABEL · clickable
      2. ⚠ NO LABEL · clickable
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextReportsAnElementThatClipsOutItsOwnLabel() {
    // As in composeLegendTextReportsAnElementThatClipsOutItsOwnLabel.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(LinearLayout(activity).apply {
        addView(FrameLayout(activity).apply {
          setOnClickListener {}
          addView(TextView(activity).apply { text = "Clipped"; translationY = 200f })
        }, LinearLayout.LayoutParams(100, 100))
      })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals("1. ⚠ NO LABEL · clickable", accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())))
  }

  @Test
  fun composeLegendTextLeavesOutTheViewsThatComposeClipsOutOfAnAndroidView() {
    // The Views can't see where Compose clips them, so they report that they are visible. The Box
    // cuts "B2" in half, and "B3" off.
    composeTestRule.setContent {
      Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.size(width = 120.dp, height = 120.dp).clipToBounds()) {
          AndroidView(
            factory = { context ->
              val height = (80 * context.resources.displayMetrics.density).toInt()
              LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                listOf("B1", "B2", "B3").forEach {
                  addView(
                    Button(context).apply { text = it; isAllCaps = false },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height),
                  )
                }
              }
            },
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
      3. "After"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())),
    )
  }

  @Test
  fun viewLegendTextLeavesOutTheNodesOfAComposeViewThatAScrollViewInTheScreenClipsOut() {
    // The ScrollView ends above "After", so the texts it clips out are still inside of the screen.
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(ScrollView(activity).apply {
          addView(ComposeView(activity).apply {
            setContent {
              Column {
                Text(text = "Shown", modifier = Modifier.height(80.dp))
                Text(text = "Partly", modifier = Modifier.height(80.dp))
                Text(text = "Clipped", modifier = Modifier.height(80.dp))
              }
            }
          })
        }, LinearLayout.LayoutParams(300, (120 * activity.resources.displayMetrics.density).toInt()))
        addView(TextView(activity).apply { text = "After"; height = 300 })
      })
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. "Shown"
      2. "Partly"
      3. "After"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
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
  fun composeLegendTextReadsAChildOfAHiddenParentThatMergesAsTheComposeVersionDoes() {
    // From Compose UI 1.13, a hidden parent that merges hides its children too.
    val hidesChildren = try {
      Class.forName("androidx.compose.ui.semantics.AdjustedSemanticsNode")
        .declaredFields.any { it.name == "isInMergingHiddenSubtree" }
    } catch (e: ClassNotFoundException) {
      false
    }
    composeTestRule.setContent {
      Column {
        Text(text = "Shown")
        Row(modifier = Modifier.semantics(mergeDescendants = true) { hideFromAccessibility() }) {
          Text(text = "Child", modifier = Modifier.clickable {})
        }
      }
    }

    val text = accessibilityLegendText(
      RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions()),
    )

    assertEquals(text, !hidesChildren, "Child" in text)
  }

  @Test
  fun composeLegendTextFailsForAnAndroidViewWhoseHolderIsNotFound() {
    // As when a Compose UI version keeps the holder View somewhere else: without it, the Views in
    // the AndroidView would be missing from the legend.
    composeTestRule.setContent {
      AndroidView(factory = { TextView(it).apply { text = "In a View" } }, modifier = Modifier.size(100.dp))
    }
    val node = composeTestRule.onRoot().fetchSemanticsNode()
    val composeView = (node.root as ViewRootForTest).view as ViewGroup
    val holders = (0 until composeView.childCount).map(composeView::getChildAt)
      .single { it.javaClass.simpleName == "AndroidViewsHandler" } as ViewGroup
    holders.removeAllViewsInLayout()

    val failure = assertThrows(IllegalStateException::class.java) {
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions()))
    }

    assertTrue(failure.message, failure.message!!.contains("the View of an AndroidView"))
    assertTrue(failure.message, failure.message!!.contains("not a problem in your app"))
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
  fun viewLegendTextLeavesOutTheChildrenDrawnOutsideOfACapturedViewWithNoSize() {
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
      "",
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
  fun composeLegendTextLeavesOutTheViewsDrawnOutsideOfACapturedAndroidViewWithNoSize() {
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
      "",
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
  fun composeLegendTextFollowsTheTraversalOrderThroughAnElementOutsideOfTheCapturedNode() {
    composeTestRule.setContent {
      Column {
        Column(modifier = Modifier.testTag("captured")) {
          Text(text = "Third", modifier = Modifier.semantics { traversalIndex = 2f })
          Text(text = "First", modifier = Modifier.semantics { traversalIndex = 0f })
        }
        Text(text = "Second", modifier = Modifier.semantics { traversalIndex = 1f })
      }
    }

    val node = composeTestRule.onNodeWithTag("captured").fetchSemanticsNode()

    assertEquals(
      """
      1. "First"
      2. "Third"
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.Compose(node, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextReadsTheLastElementAfterTheAndroidViewBeforeIt() {
    // The last element has no next one to be read before, so Compose links it after the View, and
    // TalkBack moves it there, past the box, which has no link.
    composeTestRule.setContent {
      Column {
        Text(text = "Last", modifier = Modifier.semantics { traversalIndex = 1f })
        Box(modifier = Modifier.size(48.dp).focusable())
        AndroidView(
          factory = { TextView(it).apply { text = "View" } },
          modifier = Modifier.semantics { traversalIndex = 0f },
        )
      }
    }

    val node = composeTestRule.onRoot().fetchSemanticsNode()
    val stops = accessibilityLegendStops(RoboComponent.Compose(node, RoborazziOptions()))

    assertEquals(listOf(null, "View", "Last"), stops.map { it.label })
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
  fun viewLegendTextMarksAFocusOnlyViewWithoutALabel() {
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      fun size() = LinearLayout.LayoutParams(200, 60)
      activity.setContentView(
        LinearLayout(activity).apply {
          orientation = LinearLayout.VERTICAL
          addView(View(activity).apply { ViewCompat.setScreenReaderFocusable(this, true) }, size())
          addView(ImageView(activity).apply { ViewCompat.setScreenReaderFocusable(this, true) }, size())
          addView(View(activity).apply { isFocusable = true }, size())
        },
      )
    }
    composeTestRule.waitForIdle()

    val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)

    assertEquals(
      """
      1. ⚠ NO LABEL
      2. ⚠ NO LABEL · Image
      3. ⚠ NO LABEL
      """.trimIndent(),
      accessibilityLegendText(RoboComponent.View(content, RoborazziOptions())),
    )
  }

  @Test
  fun composeLegendTextMarksAFocusOnlyElementWithoutALabel() {
    composeTestRule.setContent { Box(Modifier.size(48.dp).focusable()) }

    val root = RoboComponent.Compose(composeTestRule.onRoot().fetchSemanticsNode(), RoborazziOptions())
    assertEquals("1. ⚠ NO LABEL", accessibilityLegendText(root))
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

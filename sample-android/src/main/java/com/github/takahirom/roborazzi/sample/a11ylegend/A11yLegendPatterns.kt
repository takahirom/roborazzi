@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalMaterial3Api::class)

package com.github.takahirom.roborazzi.sample.a11ylegend

import android.content.Context
import android.os.Build
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton as ComposeRadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Screens that the accessibility legend is compared against real TalkBack on.
 *
 * Each pattern is shown by [A11yLegendPatternActivity] on a device (see
 * scripts/talkback-oracle/README.md) and in Robolectric by the legend tests, so both see the same UI.
 */
sealed interface A11yLegendPattern {
  /** A short key, such as "D5", that the activity and scripts/talkback-oracle/record.py take. */
  val id: String

  /** What the pattern shows, such as "check-box-switch-and-radio-buttons". */
  val name: String

  /** The name of the files of the pattern, such as its TalkBack recording, and of its tests. */
  val fileName: String get() = "$id-$name"

  class Compose(
    override val id: String,
    override val name: String,
    val content: @Composable () -> Unit,
  ) : A11yLegendPattern

  class Views(
    override val id: String,
    override val name: String,
    val create: (Context) -> View,
  ) : A11yLegendPattern
}

private val share = android.R.drawable.ic_menu_share
private val star = android.R.drawable.btn_star_big_on

val a11yLegendPatterns: List<A11yLegendPattern> = listOf(
  // region A. Compose basics
  A11yLegendPattern.Compose("A1", "text") { Text("Volume") },
  A11yLegendPattern.Compose("A2", "buttons") {
    Column {
      Button(onClick = {}) { Text("Save") }
      TextButton(onClick = {}) { Text("Cancel") }
    }
  },
  A11yLegendPattern.Compose("A3", "button-with-icon-and-text") {
    Button(onClick = {}) {
      Icon(painterResource(share), contentDescription = "Add")
      Text("Item")
    }
  },
  A11yLegendPattern.Compose("A4", "icon-button") {
    IconButton(onClick = {}) { Icon(painterResource(share), contentDescription = "Share") }
  },
  A11yLegendPattern.Compose("A5", "icon-button-without-description") {
    IconButton(onClick = {}) { Icon(painterResource(share), contentDescription = null) }
  },
  A11yLegendPattern.Compose("A5b", "disabled-icon-button-without-description") {
    IconButton(onClick = {}, enabled = false) { Icon(painterResource(share), contentDescription = null) }
  },
  // TalkBack passes over an element that has a child and nothing in it to read: the button, the card
  // whose title is outside of it, and the box that can only be focused. It moves into the last card.
  A11yLegendPattern.Compose("A5c", "clickables-with-nothing-to-read") {
    Column {
      Text("Before")
      IconButton(onClick = {}) { Text("X", modifier = Modifier.clearAndSetSemantics {}) }
      Text("Middle")
      Box(
        modifier = Modifier.size(96.dp).focusable().semantics(mergeDescendants = true) { onClick { true } },
      ) {
        Box(modifier = Modifier.size(48.dp).testTag("thumbnail"))
      }
      Text("Title")
      Box(modifier = Modifier.size(96.dp).focusable()) {
        Box(modifier = Modifier.size(48.dp).testTag("focus-only"))
      }
      Box(modifier = Modifier.size(96.dp).clickable {}) {
        TextButton(onClick = {}) { Text("Open") }
      }
      Text("After")
      Column(modifier = Modifier.clickable {}) {
        TextField(value = "", onValueChange = {}, label = { Text("Name") })
        TextButton(onClick = {}) { Text("Send") }
      }
    }
  },
  A11yLegendPattern.Compose("A6", "images") {
    Column {
      Image(painterResource(star), contentDescription = null)
      Image(painterResource(star), contentDescription = "Logo")
    }
  },
  A11yLegendPattern.Compose("A7", "text-with-description") {
    Text("12", modifier = Modifier.semantics { contentDescription = "12 unread" })
  },
  A11yLegendPattern.Compose("A8", "heading") {
    Column {
      Text("Account", modifier = Modifier.semantics { heading() })
      Text("Body")
    }
  },
  A11yLegendPattern.Compose("A9", "disabled-button") {
    Button(onClick = {}, enabled = false) { Text("Save") }
  },
  A11yLegendPattern.Compose("A10", "fab-card-list-item-and-chip") {
    Column {
      FloatingActionButton(onClick = {}) {
        Icon(painterResource(share), contentDescription = "Compose")
      }
      Card(onClick = {}) { Text("Card title", modifier = Modifier.padding(16.dp)) }
      ListItem(
        headlineContent = { Text("Headline") },
        supportingContent = { Text("Supporting") },
      )
      AssistChip(onClick = {}, label = { Text("Chip") })
    }
  },
  // endregion
  // region B. Compose merging / structure
  A11yLegendPattern.Compose("B1", "clickable-row-of-texts") {
    Row(modifier = Modifier.clickable {}) {
      Text("Alpha")
      Spacer(Modifier.width(16.dp))
      Text("Beta")
    }
  },
  A11yLegendPattern.Compose("B2", "clickable-row-with-icon") {
    Row(modifier = Modifier.clickable {}) {
      Icon(painterResource(star), contentDescription = "Star")
      Text("Favorite")
    }
  },
  A11yLegendPattern.Compose("B3", "clickable-row-with-icon-button") {
    Row(modifier = Modifier.fillMaxWidth().clickable {}) {
      Text("Title")
      Spacer(Modifier.width(16.dp))
      IconButton(onClick = {}) { Icon(painterResource(share), contentDescription = "More") }
    }
  },
  A11yLegendPattern.Compose("B3b", "clickable-row-with-cleared-icon-button") {
    Row(modifier = Modifier.clickable {}) {
      Text("Morning")
      IconButton(onClick = {}) { Text("X", modifier = Modifier.clearAndSetSemantics {}) }
    }
  },
  A11yLegendPattern.Compose("B4", "merged-row-with-click-label") {
    Row(modifier = Modifier.semantics(mergeDescendants = true) {}) {
      Text("Inbox")
      Spacer(Modifier.width(16.dp))
      Text("Open", modifier = Modifier.semantics { onClick(label = "Open inbox") { true } })
    }
  },
  A11yLegendPattern.Compose("B5a", "merged-row-with-switch") {
    Row(modifier = Modifier.semantics(mergeDescendants = true) {}) {
      Text("Wi-Fi")
      Spacer(Modifier.width(16.dp))
      Switch(checked = true, onCheckedChange = {})
    }
  },
  A11yLegendPattern.Compose("B5b", "merged-row-with-long-click") {
    Row(modifier = Modifier.semantics(mergeDescendants = true) {}) {
      Text("Message")
      Spacer(Modifier.width(16.dp))
      Text("Hold", modifier = Modifier.semantics { onLongClick(label = "Copy") { true } })
    }
  },
  A11yLegendPattern.Compose("B5c", "merged-row-with-custom-action") {
    Row(modifier = Modifier.semantics(mergeDescendants = true) {}) {
      Text("Message")
      Spacer(Modifier.width(16.dp))
      Text(
        "More",
        modifier = Modifier.semantics {
          customActions = listOf(CustomAccessibilityAction("Delete") { true })
        },
      )
    }
  },
  A11yLegendPattern.Compose("B6", "merged-row-of-texts") {
    Row(modifier = Modifier.semantics(mergeDescendants = true) {}) {
      Text("Alpha")
      Spacer(Modifier.width(16.dp))
      Text("Beta")
    }
  },
  A11yLegendPattern.Compose("B7", "clear-and-set-semantics") {
    Box(modifier = Modifier.clearAndSetSemantics { contentDescription = "Summary" }) {
      Text("Child text")
    }
  },
  A11yLegendPattern.Compose("B8", "clickable-row-with-hidden-text") {
    Row(modifier = Modifier.clickable {}) {
      Text("Visible")
      Spacer(Modifier.width(16.dp))
      Text("Secret", modifier = Modifier.semantics { hideFromAccessibility() })
    }
  },
  A11yLegendPattern.Compose("B9", "hidden-texts") {
    Column {
      Text("Shown")
      @Suppress("DEPRECATION")
      Text("Invisible to user", modifier = Modifier.semantics { invisibleToUser() })
      Text("Hidden", modifier = Modifier.semantics { hideFromAccessibility() })
      Text("Transparent", modifier = Modifier.alpha(0f))
    }
  },
  A11yLegendPattern.Compose("B9b", "hidden-parent") {
    // hideFromAccessibility on a parent that doesn't merge hides the parent only, in Compose.
    Column {
      Text("Shown")
      Column(modifier = Modifier.semantics { hideFromAccessibility() }) {
        Text("Inside hidden")
        Button(onClick = {}) { Text("Button inside hidden") }
      }
    }
  },
  A11yLegendPattern.Compose("B11a", "traversal-index") {
    Column {
      Text("Second", modifier = Modifier.semantics { traversalIndex = 1f })
      Text("First", modifier = Modifier.semantics { traversalIndex = 0f })
    }
  },
  A11yLegendPattern.Compose("B11b", "traversal-groups") {
    Row {
      Column(modifier = Modifier.semantics { isTraversalGroup = true }) {
        Text("Left top")
        Text("Left bottom")
      }
      Spacer(Modifier.width(32.dp))
      Column(modifier = Modifier.semantics { isTraversalGroup = true }) {
        Text("Right top")
        Text("Right bottom")
      }
    }
  },
  A11yLegendPattern.Compose("B11c", "elements-without-traversal-order") {
    // Compose gives TalkBack no order for the empty box and the columns with a description, so where
    // TalkBack reads them comes from how it puts the others in order.
    Column {
      Text("Before")
      Box(modifier = Modifier.size(48.dp).focusable())
      Column(modifier = Modifier.semantics { contentDescription = "Outer" }) {
        Column(modifier = Modifier.semantics { contentDescription = "Inner" }) { Text("Title") }
        Text("Subtitle")
      }
      Column(modifier = Modifier.semantics { isTraversalGroup = true }) {
        Text("One")
        Column(modifier = Modifier.semantics { contentDescription = "Card" }) { Text("Two") }
      }
      AndroidView(factory = { TextView(it).apply { text = "View" } })
      Text("After")
    }
  },
  A11yLegendPattern.Compose("B12", "lazy-column") {
    LazyColumn {
      items(30) { index ->
        Text(
          "Item $index",
          modifier = Modifier.fillMaxWidth().clickable {}.padding(vertical = 12.dp),
        )
      }
    }
  },
  A11yLegendPattern.Compose("B13", "role-on-a-parent-that-does-not-merge") {
    // The role is on a node TalkBack doesn't stop at, as it neither merges nor is clickable.
    Box(modifier = Modifier.semantics { role = Role.Button }) { Text("Go") }
  },
  // endregion
  // region C. Compose state / actions
  A11yLegendPattern.Compose("C1", "switch-row") {
    Row(modifier = Modifier.toggleable(value = true, role = Role.Switch, onValueChange = {})) {
      Text("Save passwords")
      Spacer(Modifier.width(16.dp))
      Switch(checked = true, onCheckedChange = null)
    }
  },
  A11yLegendPattern.Compose("C2", "checkbox-rows") {
    Column {
      Row(modifier = Modifier.toggleable(value = false, role = Role.Checkbox, onValueChange = {})) {
        Checkbox(checked = false, onCheckedChange = null)
        Text("Remember me")
      }
      Row(
        modifier = Modifier.triStateToggleable(
          state = ToggleableState.Indeterminate,
          role = Role.Checkbox,
          onClick = {},
        ),
      ) {
        TriStateCheckbox(state = ToggleableState.Indeterminate, onClick = null)
        Text("Select all")
      }
    }
  },
  A11yLegendPattern.Compose("C3", "switch-and-checkbox-without-label") {
    Column {
      Switch(checked = true, onCheckedChange = {})
      Checkbox(checked = false, onCheckedChange = {})
    }
  },
  A11yLegendPattern.Compose("C4", "radio-button-rows") {
    Column(modifier = Modifier.selectableGroup()) {
      listOf("Small" to true, "Medium" to false).forEach { (label, selected) ->
        Row(
          modifier = Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = {}),
        ) {
          ComposeRadioButton(selected = selected, onClick = null)
          Text(label)
        }
      }
    }
  },
  A11yLegendPattern.Compose("C5a", "tab-row") {
    TabRow(selectedTabIndex = 0) {
      Tab(selected = true, onClick = {}, text = { Text("Inbox") })
      Tab(selected = false, onClick = {}, text = { Text("Sent") })
    }
  },
  A11yLegendPattern.Compose("C5b", "navigation-bar") {
    NavigationBar {
      NavigationBarItem(
        selected = true,
        onClick = {},
        icon = { Icon(painterResource(star), contentDescription = null) },
        label = { Text("Home") },
      )
      NavigationBarItem(
        selected = false,
        onClick = {},
        icon = { Icon(painterResource(share), contentDescription = null) },
        label = { Text("Share") },
      )
    }
  },
  A11yLegendPattern.Compose("C6", "click-and-long-click-labels") {
    Text(
      "Message",
      modifier = Modifier.combinedClickable(
        onClickLabel = "Open",
        onLongClickLabel = "Copy",
        onLongClick = {},
        onClick = {},
      ),
    )
  },
  A11yLegendPattern.Compose("C7", "click-label") {
    Text("Message", modifier = Modifier.clickable(onClickLabel = "Open") {})
  },
  A11yLegendPattern.Compose("C8", "custom-actions") {
    Row(
      modifier = Modifier.clickable {}.semantics {
        customActions = listOf(
          CustomAccessibilityAction("Delete") { true },
          CustomAccessibilityAction("Archive") { true },
        )
      },
    ) {
      Text("Email from Anna")
    }
  },
  A11yLegendPattern.Compose("C9", "state-description-and-expand") {
    Column {
      Text(
        "Details",
        modifier = Modifier.clickable {}.semantics {
          stateDescription = "Expanded"
          collapse { true }
        },
      )
      Text(
        "History",
        modifier = Modifier.clickable {}.semantics { expand { true } },
      )
    }
  },
  // Expand without a click, and a state description that says "expanded" without an action.
  A11yLegendPattern.Compose("C9b", "expand-without-click") {
    Column {
      Text("More", modifier = Modifier.semantics { expand { true } })
      Text(
        "Status",
        modifier = Modifier.clickable {}.semantics { stateDescription = "expanded" },
      )
    }
  },
  A11yLegendPattern.Compose("C10", "slider") {
    Slider(value = 30f, onValueChange = {}, valueRange = 0f..100f)
  },
  // A thumb with semantics of its own, as every background has from Compose 1.13. It doesn't make
  // the slider a list for TalkBack, though the slider has a child and scroll actions.
  A11yLegendPattern.Compose("C10a", "slider-with-thumb-node") {
    Slider(
      value = 30f,
      onValueChange = {},
      valueRange = 0f..100f,
      thumb = { Box(Modifier.size(20.dp).testTag("thumb")) },
    )
  },
  A11yLegendPattern.Compose("C12", "text-field-with-error") {
    OutlinedTextField(
      value = "anna@",
      onValueChange = {},
      label = { Text("Email") },
      isError = true,
      supportingText = { Text("Invalid address") },
    )
  },
  A11yLegendPattern.Compose("C13", "text-field-placeholder") {
    Column {
      TextField(value = "", onValueChange = {}, placeholder = { Text("Search") })
      Spacer(Modifier.height(16.dp))
      BasicTextField(value = "", onValueChange = {}, modifier = Modifier.width(200.dp))
    }
  },
  A11yLegendPattern.Compose("C14", "password-text-field") {
    TextField(
      value = "secret",
      onValueChange = {},
      label = { Text("Password") },
      visualTransformation = PasswordVisualTransformation(),
    )
  },
  A11yLegendPattern.Compose("C15", "link-in-text") {
    Text(
      buildAnnotatedString {
        append("Read the ")
        withLink(LinkAnnotation.Url("https://example.com/terms")) { append("terms") }
        append(" first")
      },
    )
  },
  A11yLegendPattern.Compose("C16", "live-region-row") {
    Row(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { Text("3 new") }
  },
  A11yLegendPattern.Views("C16b", "live-region-view-row") { context ->
    // A layout that is a live region is important for accessibility, but has no text of its own.
    column(context, label(context, "3 new")).apply {
      accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
  },
  // endregion
  // region D. Views basics
  A11yLegendPattern.Views("D1", "text-views") { context ->
    column(
      context,
      TextView(context).apply {
        text = "Account"
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
      },
      TextView(context).apply { text = "Body" },
    )
  },
  A11yLegendPattern.Views("D2", "buttons") { context ->
    column(
      context,
      Button(context).apply { text = "Send" },
      Button(context).apply {
        text = "Save"
        isAllCaps = false
      },
    )
  },
  A11yLegendPattern.Views("D3", "image-buttons") { context ->
    column(
      context,
      ImageButton(context).apply {
        setImageResource(share)
        contentDescription = "Share"
      },
      ImageButton(context).apply { setImageResource(share) },
    )
  },
  A11yLegendPattern.Views("D3b", "disabled-image-button-without-description") { context ->
    column(context, ImageButton(context).apply {
      setImageResource(share)
      isEnabled = false
    })
  },
  // TalkBack stops at the two Views without a child, and says nothing.
  A11yLegendPattern.Views("D3c", "views-without-label") { context ->
    // TalkBack passes over a View whose child is important for accessibility but has nothing to read.
    fun card(configure: View.() -> Unit) = FrameLayout(context).apply {
      layoutParams = LinearLayout.LayoutParams(200, 200)
      addView(View(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES })
      configure()
    }
    column(
      context,
      label(context, "Before"),
      View(context).apply {
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(200, 200)
      },
      label(context, "Middle"),
      View(context).apply {
        ViewCompat.setScreenReaderFocusable(this, true)
        layoutParams = LinearLayout.LayoutParams(200, 200)
      },
      label(context, "Clickable card"),
      card { setOnClickListener {} },
      label(context, "Focusable card"),
      card { isFocusable = true },
      label(context, "After"),
      column(
        context,
        EditText(context).apply { hint = "Name" },
        Button(context).apply { text = "Send" },
      ).apply { setOnClickListener {} },
    )
  },
  A11yLegendPattern.Views("D4", "image-views") { context ->
    column(
      context,
      ImageView(context).apply {
        setImageResource(star)
        contentDescription = "Logo"
      },
      ImageView(context).apply { setImageResource(star) },
    )
  },
  A11yLegendPattern.Views("D5", "check-box-switch-and-radio-buttons") { context ->
    column(
      context,
      CheckBox(context).apply { text = "Remember me" },
      SwitchCompat(context).apply {
        text = "Wi-Fi"
        isChecked = true
      },
      RadioGroup(context).apply {
        addView(RadioButton(context).apply {
          id = View.generateViewId()
          text = "Small"
        })
        addView(RadioButton(context).apply {
          id = View.generateViewId()
          text = "Medium"
        })
        check(getChildAt(0).id)
      },
    )
  },
  A11yLegendPattern.Views("D6", "edit-texts") { context ->
    column(
      context,
      EditText(context).apply {
        hint = "Email"
        error = "Required"
      },
      EditText(context).apply {
        contentDescription = "Name"
        setText("Taro")
      },
      EditText(context).apply {
        hint = "Password"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        setText("secret")
      },
    )
  },
  A11yLegendPattern.Views("D7", "label-for-edit-text") { context ->
    val edit = EditText(context).apply { id = View.generateViewId() }
    column(
      context,
      TextView(context).apply {
        text = "Email"
        labelFor = edit.id
      },
      edit,
    )
  },
  A11yLegendPattern.Views("D9", "seek-bar-and-progress-bar") { context ->
    column(
      context,
      SeekBar(context).apply {
        max = 100
        progress = 30
      },
      ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progress = 60
      },
    )
  },
  A11yLegendPattern.Views("D10", "disabled-button") { context ->
    column(context, Button(context).apply {
      text = "Save"
      isEnabled = false
    })
  },
  A11yLegendPattern.Views("D11", "state-description-and-actions") { context ->
    column(
      context,
      TextView(context).apply {
        text = "Details"
        setOnClickListener {}
        ViewCompat.setStateDescription(this, "Expanded")
      },
      TextView(context).apply {
        text = "Message"
        setOnClickListener {}
        ViewCompat.replaceAccessibilityAction(
          this,
          AccessibilityActionCompat.ACTION_CLICK,
          "Open",
          null,
        )
      },
      TextView(context).apply {
        text = "Email from Anna"
        setOnClickListener {}
        ViewCompat.addAccessibilityAction(this, "Delete") { _, _ -> true }
      },
    )
  },
  // endregion
  // region E. Views structure
  A11yLegendPattern.Views("E1", "clickable-row-of-texts") { context ->
    row(context, label(context, "Alpha"), label(context, "Beta")).apply { setOnClickListener {} }
  },
  A11yLegendPattern.Views("E2", "focusable-row-of-texts") { context ->
    row(context, label(context, "Alpha"), label(context, "Beta")).apply { isFocusable = true }
  },
  A11yLegendPattern.Views("E3", "clickable-row-with-image-button") { context ->
    row(
      context,
      label(context, "Title"),
      ImageButton(context).apply {
        setImageResource(share)
        contentDescription = "More"
      },
    ).apply { setOnClickListener {} }
  },
  A11yLegendPattern.Views("E4", "clickable-row-with-check-box") { context ->
    row(
      context,
      label(context, "Wi-Fi"),
      CheckBox(context).apply {
        isChecked = true
        isClickable = false
        isFocusable = false
      },
    ).apply { setOnClickListener {} }
  },
  A11yLegendPattern.Views("E5", "clickable-row-with-description") { context ->
    row(context, label(context, "Child text")).apply {
      contentDescription = "Summary"
      setOnClickListener {}
    }
  },
  A11yLegendPattern.Views("E6", "not-important-for-accessibility") { context ->
    column(
      context,
      label(context, "Shown"),
      label(context, "Not important").apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
      },
      row(context, label(context, "Hidden child")).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
      },
    )
  },
  A11yLegendPattern.Views("E7", "screen-reader-focusable-row") { context ->
    row(context, label(context, "Alpha"), label(context, "Beta")).apply {
      ViewCompat.setScreenReaderFocusable(this, true)
    }
  },
  A11yLegendPattern.Views("E9", "recycler-view-clickable-rows") { context ->
    RecyclerView(context).apply {
      layoutManager = LinearLayoutManager(context)
      adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
          object : RecyclerView.ViewHolder(
            TextView(parent.context).apply {
              setPadding(0, 32, 0, 32)
              setOnClickListener {}
            },
          ) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
          (holder.itemView as TextView).text = "Item $position"
        }

        override fun getItemCount() = 30
      }
    }
  },
  A11yLegendPattern.Views("E11", "recycler-view-rows-of-texts") { context ->
    // Rows that are not clickable and hold two texts each.
    RecyclerView(context).apply {
      layoutManager = LinearLayoutManager(context)
      adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
          object : RecyclerView.ViewHolder(
            row(context, label(context, ""), label(context, "")).apply { setPadding(0, 32, 0, 32) },
          ) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
          val row = holder.itemView as ViewGroup
          (row.getChildAt(0) as TextView).text = "Title $position"
          (row.getChildAt(1) as TextView).text = "Detail $position"
        }

        override fun getItemCount() = 30
      }
    }
  },
  A11yLegendPattern.Views("E11b", "recycler-view-short-list") { context ->
    // The rows of E11 in a list that fits on the screen, so it can't scroll.
    RecyclerView(context).apply {
      layoutManager = LinearLayoutManager(context)
      adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
          object : RecyclerView.ViewHolder(
            row(context, label(context, ""), label(context, "")).apply { setPadding(0, 32, 0, 32) },
          ) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
          val row = holder.itemView as ViewGroup
          (row.getChildAt(0) as TextView).text = "Title $position"
          (row.getChildAt(1) as TextView).text = "Detail $position"
        }

        override fun getItemCount() = 2
      }
    }
  },
  // A list with lists inside, a list with a description, and a list of one item.
  A11yLegendPattern.Views("E11e", "nested-recycler-views") { context ->
    val feed = shortList(context, LinearLayoutManager.HORIZONTAL, listOf(label(context, "Item 0"), label(context, "Item 1")))
    feed.contentDescription = "Feed"
    val single = shortList(context, LinearLayoutManager.HORIZONTAL, listOf(label(context, "Only item")))
    column(
      context,
      label(context, "Before"),
      shortList(
        context,
        LinearLayoutManager.VERTICAL,
        listOf(
          label(context, "First row"),
          column(context, label(context, "Second row"), feed),
          column(context, label(context, "Third row"), single),
          label(context, "Last row"),
        ),
      ),
      label(context, "After"),
    )
  },
  A11yLegendPattern.Compose("E11c", "lazy-column-rows-of-texts") {
    // The same in a LazyColumn.
    LazyColumn {
      items(2) { index -> Row { Text("Title $index"); Text("Detail $index") } }
    }
  },
  A11yLegendPattern.Views("E11d", "recycler-view-reverse-layout") { context ->
    // The last item is at the top.
    RecyclerView(context).apply {
      layoutManager = LinearLayoutManager(context, LinearLayoutManager.VERTICAL, true)
      adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
          object : RecyclerView.ViewHolder(label(context, "").apply { setPadding(0, 32, 0, 32) }) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
          (holder.itemView as TextView).text = "Item $position"
        }

        override fun getItemCount() = 3
      }
    }
  },
  A11yLegendPattern.Views("E10", "invisible-views") { context ->
    column(
      context,
      label(context, "Shown"),
      label(context, "Invisible").apply { visibility = View.INVISIBLE },
      label(context, "Gone").apply { visibility = View.GONE },
      label(context, "Transparent").apply { alpha = 0f },
    )
  },
  A11yLegendPattern.Views("E12", "short-scroll-view") { context ->
    // A ScrollView that fits on the screen, so it can't scroll.
    ScrollView(context).apply { addView(column(context, label(context, "First"), label(context, "Second"))) }
  },
  A11yLegendPattern.Compose("E12b", "short-vertical-scroll-with-description") {
    // A Column with verticalScroll that fits on the screen, so it can't scroll. Compose gives it
    // the class name of ScrollView.
    Column(Modifier.verticalScroll(rememberScrollState()).semantics { contentDescription = "Feed" }) {
      Text("First")
      Text("Second")
    }
  },
  A11yLegendPattern.Views("E12c", "short-scroll-view-with-description") { context ->
    // A ScrollView is focusable, unlike the Column of E12b.
    ScrollView(context).apply {
      contentDescription = "Feed"
      addView(column(context, label(context, "First"), label(context, "Second")))
    }
  },
  A11yLegendPattern.Views("E13", "short-horizontal-scroll-view") { context ->
    HorizontalScrollView(context).apply {
      addView(row(context, label(context, "Left"), label(context, "Right").apply { setPadding(32, 0, 0, 0) }))
    }
  },
  // endregion
  // region F. Cross-cutting
  A11yLegendPattern.Compose("F1", "alert-dialog") {
    Text("Inbox")
    AlertDialog(
      onDismissRequest = {},
      title = { Text("Delete the message?") },
      confirmButton = { TextButton(onClick = {}) { Text("Delete") } },
    )
  },
  A11yLegendPattern.Compose("F2a", "dropdown-menu") {
    Box {
      Text("Anchor")
      DropdownMenu(expanded = true, onDismissRequest = {}) {
        DropdownMenuItem(text = { Text("Copy") }, onClick = {})
        DropdownMenuItem(text = { Text("Paste") }, onClick = {})
      }
    }
  },
  A11yLegendPattern.Compose("F2b", "popup") {
    Box {
      Text("Anchor")
      Popup { Text("Popup text") }
    }
  },
  A11yLegendPattern.Compose("F4", "android-view-in-compose") {
    Column {
      Text("Compose text")
      AndroidView(factory = { context -> Button(context).apply { text = "Native" } })
    }
  },
  A11yLegendPattern.Compose("F4b", "android-view-texts-in-compose") {
    Column {
      Text("Compose text")
      AndroidView(factory = { context -> column(context, label(context, "Native first"), label(context, "Native second")) })
    }
  },
  A11yLegendPattern.Compose("F4c", "android-views-over-each-other") {
    Column {
      Text("Compose text")
      Box {
        AndroidView(factory = { context -> Button(context).apply { text = "Under" } }, modifier = Modifier.size(100.dp))
        AndroidView(factory = { context -> Button(context).apply { text = "Over" } }, modifier = Modifier.size(100.dp))
      }
    }
  },
  A11yLegendPattern.Views("F5", "compose-view-in-views") { context ->
    column(
      context,
      label(context, "View top"),
      ComposeView(context).apply { setContent { Text("Compose middle") } },
      label(context, "View bottom"),
    )
  },
  A11yLegendPattern.Views("F5b", "two-compose-views") { context ->
    column(
      context,
      ComposeView(context).apply {
        setContent { Column { Text("Alpha one"); Text("Alpha two"); Text("Alpha three") } }
      },
      label(context, "View middle"),
      ComposeView(context).apply { setContent { Column { Text("Beta one"); Text("Beta two") } } },
    )
  },
  A11yLegendPattern.Views("F5c", "compose-view-over-compose-view") { context ->
    // Two screens of the same size, as when a screen is shown over another one that stays there.
    FrameLayout(context).apply {
      addView(
        ComposeView(context).apply {
          setContent {
            Column(modifier = Modifier.padding(top = 60.dp)) {
              Text("Behind title")
              Text("Behind card", modifier = Modifier.clickable {})
            }
          }
        },
      )
      addView(
        ComposeView(context).apply {
          setContent {
            Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
              Text("Front title")
              Text("Front card", modifier = Modifier.clickable {})
            }
          }
        },
      )
    }
  },
  A11yLegendPattern.Views("F5d", "compose-views-side-by-side") { context ->
    // The content of the right one starts higher than the content of the left one.
    LinearLayout(context).apply {
      val half = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
      addView(
        ComposeView(context).apply {
          setContent {
            Column(modifier = Modifier.padding(top = 100.dp)) { Text("Left one"); Text("Left two") }
          }
        },
        half,
      )
      addView(
        ComposeView(context).apply { setContent { Column { Text("Right one"); Text("Right two") } } },
        half,
      )
    }
  },
  A11yLegendPattern.Views("F5e", "bar-over-scroll-view") { context ->
    // The list is as large as the screen, with a padding for the bar over it.
    FrameLayout(context).apply {
      addView(
        ScrollView(context).apply {
          setPadding(0, 200, 0, 0)
          addView(column(context, label(context, "Item one"), label(context, "Item two")))
        },
      )
      addView(
        column(context, label(context, "Bar title")),
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 200),
      )
    }
  },
  A11yLegendPattern.Views("F5f", "recycler-view-under-bottom-bar") { context ->
    // The last row is under the bar. The rows aren't clickable, but TalkBack stops at each of them.
    val rows = listOf("Row one", "Row two", "Row three").map { text ->
      row(context, label(context, text)).apply { minimumHeight = 200 }
    }
    FrameLayout(context).apply {
      addView(
        shortList(context, LinearLayoutManager.VERTICAL, rows),
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 600),
      )
      addView(
        row(context, Button(context).apply { text = "Home" }, Button(context).apply { text = "Search" }),
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 200).apply { topMargin = 400 },
      )
    }
  },
  A11yLegendPattern.Views("F5g", "transparent-title-over-compose-view") { context ->
    // The title of the front view is transparent until it scrolls, so its content starts at the card.
    FrameLayout(context).apply {
      addView(ComposeView(context).apply { setContent { Text("Behind title", Modifier.padding(top = 60.dp)) } })
      addView(
        ComposeView(context).apply {
          setContent {
            Column {
              Text("Front title", Modifier.alpha(0f))
              Text("Front card", Modifier.padding(top = 120.dp))
            }
          }
        },
      )
    }
  },
  A11yLegendPattern.Compose("F6", "vertical-scroll-column") {
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
      repeat(40) { index -> Text("Line $index", modifier = Modifier.padding(vertical = 8.dp)) }
    }
  },
  A11yLegendPattern.Compose("F6b", "short-vertical-scroll-column") {
    // A Column that fits on the screen, so it can't scroll.
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
      Text("First")
      Text("Second")
    }
  },
  A11yLegendPattern.Compose("F7a", "scaffold") {
    Scaffold(
      topBar = { TopAppBar(title = { Text("Title") }) },
      bottomBar = { BottomAppBar { Text("Bottom") } },
    ) { padding ->
      Text("Content", modifier = Modifier.padding(padding))
    }
  },
  A11yLegendPattern.Compose("F7b", "rtl-row") {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
      Row {
        Text("Start")
        Spacer(Modifier.width(32.dp))
        Text("End")
      }
    }
  },
  A11yLegendPattern.Compose("F7c", "two-columns") {
    Row {
      Column {
        Text("Left top")
        Text("Left bottom")
      }
      Spacer(Modifier.width(32.dp))
      Column {
        Text("Right top")
        Text("Right bottom")
      }
    }
  },
  // endregion
  // region G. What a focus stop reads inside a descendant with a content description
  // TalkBack reads such a descendant by its description. These check whether it also reads the
  // checked box and the text inside it.
  A11yLegendPattern.Views("G1", "views-card-description-over-check-box") { context ->
    column(
      context,
      row(
        context,
        label(context, "Order"),
        FrameLayout(context).apply {
          contentDescription = "Card"
          addView(
            CheckBox(context).apply {
              text = "Gift"
              isChecked = true
              isClickable = false
              isFocusable = false
            },
          )
        },
      ).apply { setOnClickListener {} },
      label(context, "After"),
    )
  },
  A11yLegendPattern.Compose("G2", "compose-card-description-over-checkbox") {
    Column {
      Row(modifier = Modifier.clickable {}) {
        Text("Order")
        Box(modifier = Modifier.semantics { contentDescription = "Card" }) {
          Row {
            Checkbox(checked = true, onCheckedChange = null)
            Text("Gift")
          }
        }
      }
      Text("After")
    }
  },
  // A focus stop with its own content description: whether TalkBack also reads the checked box
  // inside it.
  A11yLegendPattern.Views("G3a", "views-row-description-with-check-box") { context ->
    column(
      context,
      row(
        context,
        CheckBox(context).apply {
          text = "Gift"
          isChecked = true
          isClickable = false
          isFocusable = false
        },
      ).apply {
        contentDescription = "Order"
        setOnClickListener {}
      },
      label(context, "After"),
    )
  },
  A11yLegendPattern.Compose("G3b", "compose-row-description-with-checked-text") {
    Column {
      Row(modifier = Modifier.clickable {}.semantics { contentDescription = "Order" }) {
        Text("Gift", modifier = Modifier.semantics { toggleableState = ToggleableState.On })
      }
      Text("After")
    }
  },
  // A group with a content description that can't be clicked or focused: whether TalkBack also
  // stops at the texts inside it.
  A11yLegendPattern.Views("G4a", "views-description-group-of-texts") { context ->
    column(
      context,
      row(context, label(context, "Title"), label(context, "Body")).apply { contentDescription = "Card" },
      label(context, "After"),
    )
  },
  A11yLegendPattern.Compose("G4b", "compose-description-group-of-texts") {
    Column {
      Row(modifier = Modifier.semantics { contentDescription = "Card" }) {
        Text("Title")
        Text("Body")
      }
      Text("After")
    }
  },
  // endregion
)

fun a11yLegendPattern(id: String): A11yLegendPattern =
  a11yLegendPatterns.firstOrNull { it.id == id } ?: error("Unknown pattern $id")

private fun label(context: Context, text: String) = TextView(context).apply {
  this.text = text
  textSize = 20f
  setPadding(0, 0, 32, 0)
}

private fun column(context: Context, vararg children: View) = linear(context, LinearLayout.VERTICAL, children)

private fun row(context: Context, vararg children: View) = linear(context, LinearLayout.HORIZONTAL, children)

private fun linear(context: Context, orientation: Int, children: Array<out View>) =
  LinearLayout(context).apply {
    this.orientation = orientation
    children.forEach(::addView)
  }

/** A list that shows [items], each as a row or a column of its own. */
private fun shortList(context: Context, orientation: Int, items: List<View>) = RecyclerView(context).apply {
  layoutManager = LinearLayoutManager(context, orientation, false)
  adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    override fun getItemViewType(position: Int) = position

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
      object : RecyclerView.ViewHolder(items[viewType].apply { setPadding(24, 32, 24, 32) }) {}

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit

    override fun getItemCount() = items.size
  }
}

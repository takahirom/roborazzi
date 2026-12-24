@file:OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)

package com.github.takahirom.roborazzi.sample.a11ylegend

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoboComponent
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.accessibility.legend.AccessibilityLegendStop
import com.github.takahirom.roborazzi.accessibility.legend.accessibilityLegendStops
import com.github.takahirom.roborazzi.accessibilityLegendText
import com.github.takahirom.roborazzi.fetchRobolectricWindowRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Collections

/**
 * Checks the legend of each [A11yLegendPattern] against what TalkBack said for it on a device,
 * recorded in src/test/resources/talkback-oracle by scripts/talkback-oracle/record.py.
 *
 * The legend is worded differently from what TalkBack says, so for each focus stop the test checks
 * what both must agree on: the number and order of the stops, that TalkBack says each word of the
 * label, that the legend shows each thing TalkBack says, as the label, the role, a state, the
 * position in a list, the value or the error, unless it is about the screen rather than the stop,
 * that each hint is of a kind the test knows, and that the legend shows an action exactly where
 * TalkBack gives a hint, with the labels
 * TalkBack hints at, and an action TalkBack lists in its actions menu, such as expand or a custom
 * action, exactly where TalkBack says actions are available. The legend itself is pinned in
 * src/test/resources/legend-expected. When it changes on purpose, copy the new one from
 * build/legend-actual.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel4, sdk = [35])
class A11yLegendTalkBackOracleTest(private val patternId: String, private val fileName: String) {
  @get:Rule
  val composeRule = createEmptyComposeRule()

  @Test
  fun legendFollowsTalkBack() {
    val (legend, legendStops) = legendOf(patternId)
    File("build/legend-actual").apply { mkdirs() }.resolve("$fileName.txt").writeText(legend)

    val talkBackStops = resource("talkback-oracle/$fileName.txt").stops()
    // TalkBack scrolls a list longer than the screen and reads items that are not on the
    // screenshot, so only the stops on the screenshot are compared.
    val stopsOnScreen = STOPS_ON_SCREEN[patternId] ?: talkBackStops.size
    assertTrue("TalkBack recorded fewer than the $stopsOnScreen stops on the screen", talkBackStops.size >= stopsOnScreen)
    assertEquals("Number of focus stops", stopsOnScreen, legendStops.size)
    // The legend also lists what TalkBack passes over without a label, which is not a stop.
    val stopBlocks = legend.blocks().filterNot { block -> block.lines().any { it.trim() in PASSED_OVER } }
    legendStops.zip(talkBackStops).forEachIndexed { index, (legendStop, talkBackStop) ->
      val spoken = talkBackStop.substringBefore(" | ")
      val hint = talkBackStop.substringAfter(" | ", missingDelimiterValue = "")
      val stop = "stop ${index + 1}: legend [${legendStop.line}], TalkBack [$talkBackStop]"
      legendStop.label?.let { label ->
        // In order: TalkBack may say states and the role between the words, but not reorder them.
        val spokenWords = WORD.findAll(spoken).map { it.value.lowercase() }.toList()
        WORD.findAll(label).fold(0) { from, word ->
          val at = spokenWords.subList(from, spokenWords.size).indexOf(word.value.lowercase())
          assertTrue("TalkBack doesn't say \"${word.value}\" of the label in order, $stop", at >= 0)
          from + at + 1
        }
      }
      // The label said as a whole is not a state, such as a text "Off", but the same text said
      // again after it is.
      val segments = spoken.split(SEPARATOR).toMutableList().apply {
        indexOfFirst { it.trim().trimEnd('.').equals(legendStop.label, ignoreCase = true) }
          .takeIf { it >= 0 }?.let(::removeAt)
      }
      // Each thing TalkBack says must be one the legend shows for the stop, or one known to be
      // about the screen rather than the stop.
      spoken.split(SEPARATOR).map { it.trim().trimEnd('.') }.filter { it.isNotEmpty() }.forEach { segment ->
        assertTrue(
          "The legend doesn't show \"$segment\" that TalkBack says, $stop",
          isShown(segment, legendStop, stopBlocks[index]),
        )
      }
      hint.split(HINT_SEPARATOR).map { it.trim().trimEnd('.', ',') }.filter { it.isNotEmpty() }.forEach { part ->
        assertTrue("Unknown kind of hint \"$part\", $stop", HINTS.any { it.matches(part) })
      }
      assertEquals(
        "States TalkBack reads, $stop",
        segments.states(),
        legendStop.states.states(),
      )
      // A state of the app's own wording, such as "Loading", is not one of the STATES above.
      legendStop.states.map { it.trim().trimEnd('.') }.filterNot { it.lowercase() in STATES }.forEach { state ->
        assertTrue(
          "TalkBack doesn't say the state \"$state\" the legend shows, $stop",
          segments.any { it.trim().trimEnd('.').equals(state, ignoreCase = true) },
        )
      }
      assertEquals(
        "Position TalkBack reads, $stop",
        // A label such as "2 of 3" is not a position, but the same text said again after it is.
        segments.filter { POSITION.matches(it) },
        listOfNotNull(legendStop.position),
      )
      assertEquals("Action shown where TalkBack gives a hint, $stop", hint.isNotEmpty(), legendStop.hasAction)
      assertEquals(
        "Actions menu shown where TalkBack says actions are available, $stop",
        hint.contains(ACTIONS_AVAILABLE),
        legendStop.hasActionsMenu,
      )
      // Each gesture and its label, such as ("long click", "copy"), or an empty label for none.
      val hinted = HINT_ACTION.findAll(hint).map {
        (if (it.groupValues[1].isEmpty()) "click" else "long click") to it.groupValues[2].lowercase()
      }.toList()
      val shown = legendStop.actions.filter { GESTURE.matches(it) }
        .map { it.substringBefore(": ") to it.substringAfter(": ", "").lowercase() }
      assertEquals(
        "Labels of double tap and long press TalkBack hints at, $stop",
        hinted.filterNot { it.second in DEFAULT_HINTS }.sortedBy { it.toString() },
        // TalkBack says the default wording whether or not the app labels the action with it.
        shown.filterNot { it.second.isEmpty() || it.second in DEFAULT_HINTS }.sortedBy { it.toString() },
      )
      shown.forEach { (gesture, label) ->
        assertTrue(
          "TalkBack doesn't hint at the $gesture ${label.ifEmpty { "without a label" }}, $stop",
          hinted.any { it.first == gesture && (label.isEmpty() || it.second == label) },
        )
      }
      // A double tap hint is for the click of the app, whatever its label, except for opening a
      // link, which TalkBack does itself.
      hinted.filter { it.first == "click" }.forEach { (_, label) ->
        assertTrue(
          "The legend doesn't show the ${label.ifEmpty { "click" }} TalkBack hints at, $stop",
          if (label == "open link") legendStop.actions.any { it.startsWith("link: ") } else legendStop.clickable,
        )
      }
      if (legendStop.clickable) {
        assertTrue(
          "TalkBack gives no double tap hint for the click the legend shows, $stop",
          hinted.any { it.first == "click" && it.second != "open link" },
        )
      }
      if (hinted.any { it.first == "long click" }) {
        assertTrue(
          "The legend doesn't show the long click TalkBack hints at, $stop",
          // Long press of a text field is the system text selection, not an action of the app.
          shown.any { it.first == "long click" } || legendStop.role == ROLES["Edit box"],
        )
      }
      assertEquals(
        "Role TalkBack reads, $stop",
        segments.firstNotNullOfOrNull { segment ->
          ROLES[segment.trim().trimEnd('.')] ?: ROLES["Edit box"].takeIf { segment.startsWith(EDIT_BOX_FOR) }
        },
        legendStop.role?.takeIf { it in ROLES.values },
      )
    }

    assertEquals(resource("legend-expected/$fileName.txt"), legend)
  }

  private fun legendOf(patternId: String): Pair<String, List<AccessibilityLegendStop>> {
    val intent = Intent(
      ApplicationProvider.getApplicationContext(),
      A11yLegendPatternActivity::class.java,
    ).putExtra(A11yLegendPatternActivity.EXTRA_PATTERN, patternId)
    return ActivityScenario.launch<A11yLegendPatternActivity>(intent).use {
      composeRule.waitForIdle()
      val screen = RoboComponent.Screen(
        rootsOrderByDepth = fetchRobolectricWindowRoots(),
        roborazziOptions = RoborazziOptions(),
      )
      accessibilityLegendText(screen) + "\n" to accessibilityLegendStops(screen)
    }
  }

  /**
   * Whether [segment], one of the things TalkBack says for a stop separated by [SEPARATOR], is shown by
   * [stop], whose lines in the legend are [block]: its label or part of it, its role, a state, its
   * position, its value or error, or what TalkBack says about the screen rather than the stop.
   */
  private fun isShown(segment: String, stop: AccessibilityLegendStop, block: String): Boolean {
    if (segment.startsWith(EDIT_BOX_FOR)) {
      return stop.role == ROLES["Edit box"] && isShown(segment.removePrefix(EDIT_BOX_FOR), stop, block)
    }
    val lowercase = segment.lowercase()
    val label = stop.label.orEmpty().let { label -> WORD.findAll(label).map { it.value.lowercase() }.toList() }
    val words = WORD.findAll(segment).map { it.value.lowercase() }.toList()
    return SCREEN.matches(segment) ||
      ROLES[segment]?.let { it == stop.role } == true ||
      lowercase in STATES && lowercase in stop.states.map { it.lowercase() } ||
      stop.states.any { it.trimEnd('.').equals(segment, ignoreCase = true) } ||
      segment == stop.position ||
      // TalkBack says "Unlabelled" for some elements without a label, which the legend marks as a
      // problem.
      segment == "Unlabelled" && stop.problem ||
      // Parts of a label TalkBack reads one by one, such as the texts merged into a list item.
      words.isNotEmpty() && Collections.indexOfSubList(label, words) >= 0 ||
      block.lines().any { line ->
        line.trim() == "value: \"$segment\"" ||
          "error: \"${segment.removePrefix("Error: ")}\"" in line && segment.startsWith("Error: ")
      } ||
      // TalkBack says "password" for the text of a password field.
      segment == "password" && block.lines().any { it.trim() == PASSWORD_LINE }
  }

  private fun resource(path: String): String =
    checkNotNull(javaClass.classLoader!!.getResource(path)) { "$path is missing" }.readText()

  /** Each state as often as it is said, such as "expanded" both from a state description and from
   * the collapse action. */
  private fun List<String>.states(): List<String> =
    map { it.trim().trimEnd('.').lowercase() }.filter { it in STATES }.sorted()

  /** Each stop of the legend with the lines under it, such as its value and error. */
  private fun String.blocks(): List<String> = lines().fold(mutableListOf<String>()) { blocks, line ->
    if (STOP.matches(line)) blocks += line else if (blocks.isNotEmpty()) blocks[blocks.lastIndex] += "\n" + line
    blocks
  }

  private fun String.stops(): List<String> =
    lines().mapNotNull { STOP.matchEntire(it)?.groupValues?.get(1) }

  companion object {
    /** The line of the legend for a clickable element without a label that TalkBack doesn't stop at. */
    internal val PASSED_OVER = setOf("TalkBack skips it: needs its own label", "TalkBack stops only inside it")

    /**
     * The number of focus stops on the screenshot of each list longer than the screen, which
     * TalkBack scrolls through.
     */
    private val STOPS_ON_SCREEN = mapOf(
      "B12" to 17, "E9" to 20, "E11" to 17, "F6" to 20,
    )

    /**
     * What TalkBack says about the screen rather than the stop: entering or leaving a list, with the
     * description of the list (E11e), and its size, the length of a text, and the title of a window
     * it moves to. The legend doesn't show the description of a list.
     */
    private val SCREEN = Regex("""(In|Out of) list( .+)?|\d+ items|\d+ characters|Window .*""")

    /** The role the legend shows for each role TalkBack says. */
    private val ROLES = mapOf(
      "Button" to "Button", "Check box" to "Checkbox", "Radio button" to "RadioButton",
      "Switch" to "Switch", "Tab" to "Tab", "Slider" to "Slider", "Heading" to "Heading",
      "Image" to "Image", "Edit box" to "EditText", "Progress bar" to "ProgressBar",
    )
    private const val PASSWORD_LINE = "password (characters hidden)"

    /**
     * The kinds of hint TalkBack gives: what double tap and long press do, that actions are in its
     * actions menu, and how to adjust a slider.
     */
    private val HINTS = listOf(
      Regex("""Double-tap (and hold )?to .+"""),
      Regex("""Actions available, (use Tap with 3 fingers|swipe up or swipe down and double-tap) to .+"""),
      Regex(""""Swipe up" or "Swipe down" to adjust"""),
    )
    private const val EDIT_BOX_FOR = "Edit box for "

    /** TalkBack says this in the hint for actions it lists in its actions menu. */
    private const val ACTIONS_AVAILABLE = "Actions available"
    // What TalkBack puts between the things it says. The same TalkBack version has used either, and
    // no label of the patterns has one.
    private val SEPARATOR = Regex("""\. |, """)

    // Between the parts of a hint, each of which starts with a gesture or with "Actions available",
    // and may have a ", " of its own.
    private val HINT_SEPARATOR = Regex("""(?:\. |, )(?=Double-tap|Actions available|"Swipe)""")

    private val STOP = Regex("""\d+\. (.*)""")
    private val WORD = Regex("""\w+""")
    /** A double tap or long press action, with or without a label, such as "click: Open". */
    private val GESTURE = Regex("""(?:long )?click(?:: .+)?""")

    /** What TalkBack hints double tap or long press does, such as "Open" of "Double-tap to Open". */
    private val HINT_ACTION = Regex("""Double-tap (and hold )?to (.+?)(?=\. |, |[.,]?$)""")

    /** What TalkBack hints for an action without a label. */
    private val DEFAULT_HINTS = setOf("activate", "toggle", "edit text", "long press", "open link")

    /**
     * A position in a collection, such as "2 of 3". TalkBack also says the size of a list, such as
     * "In list. 30 items", but only when the focus comes from outside the list, so it is not
     * compared.
     */
    private val POSITION = Regex("""\d+ of \d+""")

    /** States both TalkBack and the legend name; the test checks that they agree on these. */
    private val STATES = setOf(
      "checked", "not checked", "partially checked", "selected", "not selected", "expanded",
      "collapsed", "disabled", "on", "off",
    )

    @JvmStatic
    @ParameterizedRobolectricTestRunner.Parameters(name = "{1}")
    fun patterns() = a11yLegendPatterns.map { arrayOf<Any>(it.id, it.fileName) }
  }
}

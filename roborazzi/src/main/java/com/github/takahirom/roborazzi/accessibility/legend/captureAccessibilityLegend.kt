package com.github.takahirom.roborazzi.accessibility.legend

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.platform.ViewRootForTest
import com.github.takahirom.roborazzi.AwtRoboCanvas
import com.github.takahirom.roborazzi.RoboComponent
import com.github.takahirom.roborazzi.RoborazziOptions
import kotlin.math.max
import kotlin.math.roundToInt

internal fun captureAccessibilityLegend(
  rootComponent: RoboComponent,
  recordOptions: RoborazziOptions.RecordOptions,
  failOnNoLabel: Boolean,
  onCanvas: (AwtRoboCanvas) -> Unit,
) {
  val image = rootComponent.image ?: throw IllegalStateException(
    "Unable to find the image of the target root component. Does the rendering element exist?"
  )
  val noLabelError: AssertionError?
  val canvas = try {
    val entries = collectAccessibilityLegendEntries(rootComponent)
    noLabelError = if (failOnNoLabel) noLabelErrorOf(entries) else null
    val legend = renderAccessibilityLegend(
      screenshot = image,
      entries = entries,
      density = rootComponent.density(),
    )
    try {
      AwtRoboCanvas(
        width = legend.width,
        height = legend.height,
        filled = true,
        bufferedImageType = recordOptions.pixelBitConfig.toBufferedImageType(),
      ).apply {
        drawImage(Rect(0, 0, legend.width, legend.height), legend)
      }
    } finally {
      legend.recycle()
    }
  } finally {
    // Like the Screenshot capture type, the root component is created for this capture and the
    // AWT canvas holds copied pixels, so the Bitmaps aren't needed after this.
    image.recycle()
  }
  try {
    onCanvas(canvas)
  } catch (e: Throwable) {
    // Such as a changed image in verify. Report both.
    noLabelError?.let { e.addSuppressed(it) }
    throw e
  }
  // After onCanvas saved the image, so the numbers can be found in it.
  noLabelError?.let { throw it }
}

/** Lists the elements without a label with their numbers in the image, or null when there are none. */
private fun noLabelErrorOf(entries: List<AccessibilityLegendEntry>): AssertionError? {
  val problems = entries.filter { it.container == null }.withIndex().filter { it.value.problem }
  if (problems.isEmpty()) return null
  val lines = problems.flatMap { (index, entry) ->
    listOf("${index + 1}. ${entry.line}") + entry.details.map { "   $it" }
  }
  return AssertionError(
    "The accessibility legend has elements without a label:\n" +
      lines.joinToString("\n") +
      "\nThe numbers are the ones in the image. Give each element a label, or hide it from " +
      "accessibility if a screen reader should not reach it."
  )
}

private fun RoboComponent.density(): Float {
  val view = when (this) {
    is RoboComponent.View -> androidView
    is RoboComponent.Compose -> (semanticsNode.root as? ViewRootForTest)?.view
    is RoboComponent.Screen -> windows.firstOrNull()?.first
  }
  return view?.resources?.displayMetrics?.density ?: 1f
}

/** The text color of an element without a label. Its frame gets a color from [PALETTE]. */
private const val PROBLEM_COLOR = 0xFFE00000.toInt()
private const val CONTAINER_COLOR = 0xFF5F6368.toInt()
private const val DETAILS_COLOR = 0xFF5F6368.toInt()

/** The legend column is as wide as a phone screen, whatever the width of the screenshot. */
private const val LEGEND_WIDTH_DP = 360

private val PALETTE = intArrayOf(
  0xFF1E88E5.toInt(),
  0xFF43A047.toInt(),
  0xFF8E24AA.toInt(),
  0xFFFB8C00.toInt(),
  0xFF00897B.toInt(),
  0xFF6D4C41.toInt(),
  0xFF3949AB.toInt(),
  0xFFC0CA33.toInt(),
  0xFFD81B60.toInt(),
  0xFF546E7A.toInt(),
  0xFF00ACC1.toInt(),
  0xFF7CB342.toInt(),
  0xFF5E35B1.toInt(),
  0xFFF4511E.toInt(),
  0xFF039BE5.toInt(),
  0xFFAD1457.toInt(),
)

/**
 * The top of the number of each of [frames], or null when the image is too small for all of them.
 * The numbers are placed from the top of the image, not in reading order: the element read first
 * can be at the bottom, and would push all the others below it.
 */
internal fun badgeTops(frames: List<Rect>, badgeHeight: Int, gap: Int, height: Int): List<Int?> {
  val tops = frames.map { it.top.coerceAtLeast(0) }.toIntArray()
  val placed = frames.indices.sortedBy { tops[it] }.take((height + gap) / (badgeHeight + gap))
  var minTop = 0
  placed.forEach { index ->
    tops[index] = tops[index].coerceAtLeast(minTop)
    minTop = tops[index] + badgeHeight + gap
  }
  // Numbers that went below the image, such as those of a bottom bar, move up with the ones above.
  var maxTop = height - badgeHeight
  placed.asReversed().forEach { index ->
    tops[index] = tops[index].coerceAtMost(maxTop)
    maxTop = tops[index] - badgeHeight - gap
  }
  return frames.indices.map { index -> tops[index].takeIf { index in placed } }
}

/**
 * The screenshot with outlined elements, their numbers in a column on the left so they never
 * cover the UI, and the legend on the right.
 */
private fun renderAccessibilityLegend(
  screenshot: Bitmap,
  entries: List<AccessibilityLegendEntry>,
  density: Float,
): Bitmap {
  val elements = entries.filter { it.container == null }
  val containers = entries.filter { it.container != null }
  val pad = (12 * density).roundToInt()
  val swatch = (16 * density).roundToInt()
  val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = 11 * density
    color = Color.WHITE
    isFakeBoldText = true
  }
  val badgeHeight = (badgePaint.textSize * 1.4f).roundToInt()
  val badgeWidth = badgePaint.measureText("${max(elements.size, 1)}").roundToInt() + pad / 2
  val gutter = badgeWidth + pad
  val legendLeft = gutter + screenshot.width
  val legendWidth = (LEGEND_WIDTH_DP * density).roundToInt()
  val numberPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = 14 * density
    color = Color.DKGRAY
  }
  val numberColumn = numberPaint.measureText("${elements.size}.").roundToInt() + pad / 2
  val textLeft = legendLeft + pad + swatch + pad + numberColumn
  val textWidth = max(legendLeft + legendWidth - pad - textLeft, pad)

  val colors = elementColors(elements)
  val mainLayouts = elements.map { entry ->
    staticLayout(
      text = entry.line,
      paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 14 * density
        color = if (entry.problem) PROBLEM_COLOR else Color.BLACK
        isFakeBoldText = entry.problem
      },
      width = textWidth,
    )
  }
  val detailLayouts = elements.map { entry ->
    entry.details.takeIf { it.isNotEmpty() }?.let {
      staticLayout(
        text = it.joinToString("\n"),
        paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
          textSize = 12.5f * density
          color = if (entry.problem) PROBLEM_COLOR else DETAILS_COLOR
        },
        width = textWidth,
      )
    }
  }
  val paneLayouts = containers.map {
    staticLayout(
      text = it.container.orEmpty(),
      paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13 * density
        color = CONTAINER_COLOR
      },
      width = textWidth,
    )
  }
  fun entryHeight(index: Int): Int {
    val details = detailLayouts[index]?.let { it.height + pad / 4 } ?: 0
    return max(mainLayouts[index].height + details, swatch)
  }
  val legendHeight = pad + elements.indices.sumOf { entryHeight(it) + pad } +
    (if (paneLayouts.isEmpty()) 0 else pad + paneLayouts.sumOf { max(it.height, swatch) + pad })
  val height = max(screenshot.height, legendHeight)

  val result = Bitmap.createBitmap(legendLeft + legendWidth, height, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(result)
  canvas.drawColor(Color.WHITE)
  canvas.drawBitmap(screenshot, gutter.toFloat(), 0f, null)

  val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = CONTAINER_COLOR
    style = Paint.Style.STROKE
    strokeWidth = 2 * density
    pathEffect = DashPathEffect(floatArrayOf(8 * density, 5 * density), 0f)
  }
  val frames = elements.map { Rect(it.bounds).apply { offset(gutter, 0) } }
  canvas.save()
  canvas.clipRect(gutter, 0, gutter + screenshot.width, screenshot.height)
  containers.forEach {
    canvas.drawRect(Rect(it.bounds).apply { offset(gutter, 0) }, dashed)
  }
  frames.forEachIndexed { index, frame ->
    val fill = Paint().apply {
      color = colors[index]
      alpha = 0x30
    }
    val stroke = Paint().apply {
      color = colors[index]
      style = Paint.Style.STROKE
      strokeWidth = 2 * density
    }
    canvas.drawRect(frame, fill)
    canvas.drawRect(frame, stroke)
  }
  canvas.restore()

  val badgeTops = badgeTops(frames, badgeHeight, gap = (2 * density).roundToInt(), height)
  frames.forEachIndexed { index, frame ->
    val top = badgeTops[index] ?: return@forEachIndexed
    val left = gutter - pad / 2 - badgeWidth
    val badge = Rect(left, top, left + badgeWidth, top + badgeHeight)
    canvas.drawRect(badge, Paint().apply { color = colors[index] })
    val number = "${index + 1}"
    canvas.drawText(
      number,
      left + (badgeWidth - badgePaint.measureText(number)) / 2f,
      top + badgeHeight / 2f - (badgePaint.ascent() + badgePaint.descent()) / 2f,
      badgePaint,
    )
    // A leader line only when no other element lies between the number and its frame.
    val centerY = top + badgeHeight / 2f
    val blocked = frames.any { otherFrame ->
      otherFrame !== frame && otherFrame.left < frame.left &&
        centerY >= otherFrame.top && centerY <= otherFrame.bottom
    }
    if (centerY >= frame.top && centerY <= frame.bottom && !blocked) {
      val leader = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors[index]
        strokeWidth = 1.5f * density
      }
      canvas.drawLine((left + badgeWidth).toFloat(), centerY, frame.left.toFloat(), centerY, leader)
    }
  }

  var y = pad
  elements.indices.forEach { index ->
    val x = legendLeft + pad
    canvas.drawRect(Rect(x, y, x + swatch, y + swatch), Paint().apply { color = colors[index] })
    val baseline = y + mainLayouts[index].getLineBaseline(0)
    canvas.drawText("${index + 1}.", (x + swatch + pad).toFloat(), baseline.toFloat(), numberPaint)
    canvas.save()
    canvas.translate(textLeft.toFloat(), y.toFloat())
    mainLayouts[index].draw(canvas)
    detailLayouts[index]?.let { details ->
      canvas.translate(0f, (mainLayouts[index].height + pad / 4).toFloat())
      details.draw(canvas)
    }
    canvas.restore()
    y += entryHeight(index) + pad
  }
  if (paneLayouts.isNotEmpty()) {
    y += pad
    paneLayouts.forEach { layout ->
      val x = legendLeft + pad
      canvas.drawRect(Rect(x, y, x + swatch, y + swatch), dashed)
      canvas.save()
      canvas.translate(textLeft.toFloat(), y.toFloat())
      layout.draw(canvas)
      canvas.restore()
      y += max(layout.height, swatch) + pad
    }
  }
  return result
}

/**
 * The color of an element with a label comes from a hash of its text, so inserting an element
 * rarely recolors it; if the color is already taken, it gets the next free one.
 *
 * Elements without a label share the same text, so they come last and get the least used colors:
 * their frames can be told apart, and they never recolor the elements with a label.
 */
internal fun elementColors(elements: List<AccessibilityLegendEntry>): List<Int> {
  val uses = IntArray(PALETTE.size)
  val slots = IntArray(elements.size)
  val (problems, others) = elements.indices.partition { elements[it].problem }
  others.forEach { index ->
    val text = elements[index].line.substringBefore(" · ")
    val firstSlot = Math.floorMod(text.hashCode(), PALETTE.size)
    val slot = PALETTE.indices.map { (firstSlot + it) % PALETTE.size }
      .firstOrNull { uses[it] == 0 } ?: firstSlot
    uses[slot]++
    slots[index] = slot
  }
  problems.forEach { index ->
    val slot = PALETTE.indices.minBy { uses[it] }
    uses[slot]++
    slots[index] = slot
  }
  return slots.map { PALETTE[it] }
}

private fun staticLayout(text: String, paint: TextPaint, width: Int): StaticLayout =
  StaticLayout.Builder.obtain(text, 0, text.length, paint, width).build()

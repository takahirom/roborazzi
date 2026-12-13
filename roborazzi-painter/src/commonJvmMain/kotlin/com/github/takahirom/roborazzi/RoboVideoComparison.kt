package com.github.takahirom.roborazzi

import com.dropbox.differ.ImageComparator
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.OutputStream
import kotlin.math.ceil
import kotlin.math.floor

/** How one frame position of a video compares with the golden. */
internal enum class RoboVideoFrameState {
  Unchanged,
  Changed,

  /** The golden has a frame here but the actual video ended earlier. */
  OnlyInGolden,

  /** The actual video has a frame here but the golden ended earlier (or does not exist). */
  OnlyInActual,
}

internal class RoboVideoFrameVerdict(
  val state: RoboVideoFrameState,
  /** The ratio of differing pixels, or null when the pixels were not compared. */
  val diffRatio: Float?,
  /** Whether this frame's delay differs from the golden frame's; such a frame is changed. */
  val isDelayChanged: Boolean = false,
) {
  val isChanged: Boolean get() = state != RoboVideoFrameState.Unchanged
  val isOnOneSideOnly: Boolean
    get() = state == RoboVideoFrameState.OnlyInGolden || state == RoboVideoFrameState.OnlyInActual
}

/**
 * The result of comparing an actual video with its golden frame by frame. Frames are aligned by
 * index; a different frame count, frame size or frame delay is a change by itself.
 */
internal class RoboVideoComparison(
  val golden: DecodedAnimatedImage?,
  val actual: DecodedAnimatedImage,
  val frames: List<RoboVideoFrameVerdict>,
) {
  val isSizeChanged: Boolean =
    golden != null && (golden.width != actual.width || golden.height != actual.height)
  val isDelayChanged: Boolean =
    golden != null && golden.frameDelaysMillis.zip(actual.frameDelaysMillis).any { (g, a) -> g != a }
  val isChanged: Boolean = isSizeChanged || isDelayChanged || frames.any { it.isChanged }

  /** The largest ratio of differing pixels across the compared frames. */
  val maxDiffRatio: Float? = frames.mapNotNull { it.diffRatio }.maxOrNull()

  /** The start time of [frameIndex] in the actual video (or the golden past its end). */
  fun frameStartMillis(frameIndex: Int): Long {
    val delays = if (frameIndex < actual.frameCount || golden == null) {
      actual.frameDelaysMillis
    } else {
      golden.frameDelaysMillis
    }
    return delays.take(frameIndex).sum()
  }

  /** A multi-line explanation of what changed, for the log. */
  fun describe(): String = buildString {
    if (golden == null) {
      append("no golden video; actual: ${actual.describeShape()}")
      return@buildString
    }
    appendLine("golden: ${golden.describeShape()}, actual: ${actual.describeShape()}")
    if (isSizeChanged) {
      appendLine("frame size changed: ${golden.width}x${golden.height} -> ${actual.width}x${actual.height}")
    }
    if (isDelayChanged) {
      appendLine(
        "frame delay changed: ${golden.frameDelaysMillis.distinct().joinToString("/")}ms -> " +
          "${actual.frameDelaysMillis.distinct().joinToString("/")}ms"
      )
    }
    val commonCount = minOf(golden.frameCount, actual.frameCount)
    val changedRuns = runsOf { it.state == RoboVideoFrameState.Changed }
    if (changedRuns.isNotEmpty()) {
      appendLine(
        "changed frames: " + changedRuns.joinToString(", ") { describeRun(it) } +
          maxDiffRatio?.let { ", max diff %.2f%%".format(it * 100) }.orEmpty()
      )
    }
    if (golden.frameCount != actual.frameCount) {
      val side = if (actual.frameCount > golden.frameCount) "actual" else "golden"
      val run = commonCount until maxOf(golden.frameCount, actual.frameCount)
      val commonMatches = frames.take(commonCount).none { it.isChanged } && !isSizeChanged
      appendLine(
        "frame count changed: ${golden.frameCount} -> ${actual.frameCount}; " +
          "${describeRun(run)} only in $side" +
          if (commonMatches) " (all $commonCount common frames match; only the trailing frames differ)" else ""
      )
    }
  }.trimEnd()

  private fun DecodedAnimatedImage.describeShape(): String =
    "$frameCount frames, ${width}x$height, ${frameDelaysMillis.distinct().joinToString("/")}ms/frame"

  private fun describeRun(run: IntRange): String {
    val start = frameStartMillis(run.first)
    return if (run.first == run.last) {
      "#${run.first + 1} (${start}ms)"
    } else {
      "#${run.first + 1}-#${run.last + 1} (${start}-${frameStartMillis(run.last)}ms)"
    }
  }

  private fun runsOf(predicate: (RoboVideoFrameVerdict) -> Boolean): List<IntRange> {
    val runs = mutableListOf<IntRange>()
    var index = 0
    while (index < frames.size) {
      if (!predicate(frames[index])) {
        index++
        continue
      }
      val start = index
      while (index + 1 < frames.size && predicate(frames[index + 1])) index++
      runs.add(start..index)
      index++
    }
    return runs
  }
}

/**
 * Pass 1: compares every frame of [actual] with the frame at the same index of [golden] and keeps
 * only the verdicts, so no decoded frame outlives its comparison.
 */
internal fun compareRoboVideoFrames(
  golden: DecodedAnimatedImage?,
  actual: DecodedAnimatedImage,
  imageComparator: ImageComparator,
  resultValidator: (ImageComparator.ComparisonResult) -> Boolean,
): RoboVideoComparison {
  val goldenCount = golden?.frameCount ?: 0
  val total = maxOf(goldenCount, actual.frameCount)
  val sameSize = golden != null && golden.width == actual.width && golden.height == actual.height
  val goldenFrames = golden?.frames()
  val actualFrames = actual.frames()
  val verdicts = (0 until total).map { index ->
    val goldenFrame = if (index < goldenCount) goldenFrames!!.next() else null
    val actualFrame = if (index < actual.frameCount) actualFrames.next() else null
    when {
      goldenFrame == null -> RoboVideoFrameVerdict(RoboVideoFrameState.OnlyInActual, null)
      actualFrame == null -> RoboVideoFrameVerdict(RoboVideoFrameState.OnlyInGolden, null)
      // Like a still image, frames of a different size are changed without comparing pixels.
      !sameSize -> RoboVideoFrameVerdict(RoboVideoFrameState.Changed, null)
      else -> {
        val result = identicalComparisonResult(actualFrame, goldenFrame)
          ?: imageComparator.compare(DifferBufferedImage(actualFrame), DifferBufferedImage(goldenFrame))
        val ratio = result.pixelDifferences.toFloat() / result.pixelCount
        val isDelayChanged = golden.frameDelaysMillis[index] != actual.frameDelaysMillis[index]
        RoboVideoFrameVerdict(
          state = if (resultValidator(result) && !isDelayChanged) {
            RoboVideoFrameState.Unchanged
          } else {
            RoboVideoFrameState.Changed
          },
          diffRatio = ratio,
          isDelayChanged = isDelayChanged,
        )
      }
    }
  }
  return RoboVideoComparison(golden = golden, actual = actual, frames = verdicts)
}

/**
 * Pass 2: writes the `_compare` video, one frame at a time, to [output] with [encoder]. Each frame
 * is the still-image comparison (golden | diff | actual). Unless [comparisonStyle] is
 * [RoborazziOptions.CompareOptions.ComparisonStyle.Simple], a header line names the frame and its
 * verdict and a strip at the bottom shows the verdict of every frame with the current one framed.
 */
internal fun writeRoboVideoComparison(
  comparison: RoboVideoComparison,
  encoder: AnimatedImageEncoder,
  output: OutputStream,
  oneDpPx: Float?,
  comparisonStyle: RoborazziOptions.CompareOptions.ComparisonStyle,
  backgroundColor: Int,
) {
  val golden = comparison.golden
  val actual = comparison.actual
  val width = maxOf(golden?.width ?: 0, actual.width)
  val height = maxOf(golden?.height ?: 0, actual.height)
  val annotate = comparisonStyle !is RoborazziOptions.CompareOptions.ComparisonStyle.Simple
  val goldenCount = golden?.frameCount ?: 0
  val goldenFrames = golden?.frames()
  val actualFrames = actual.frames()
  encoder.setRepeat(0)
  encoder.start(output)
  encoder.setFrameDelayMillis(actual.frameDelaysMillis.firstOrNull()?.coerceAtLeast(1) ?: 100)
  encoder.setBackground(Color.WHITE.rgb)
  comparison.frames.forEachIndexed { index, verdict ->
    val goldenFrame = if (index < goldenCount) goldenFrames!!.next() else null
    val actualFrame = if (index < actual.frameCount) actualFrames.next() else null
    val goldenCanvas = framePanel(goldenFrame, width, height, backgroundColor)
    val actualCanvas = framePanel(actualFrame, width, height, backgroundColor)
    val comparisonCanvas = AwtRoboCanvas.generateCompareCanvas(
      AwtRoboCanvas.Companion.ComparisonCanvasParameters.create(
        goldenCanvas = goldenCanvas,
        newCanvas = actualCanvas,
        newCanvasResize = 1.0,
        bufferedImageType = BufferedImage.TYPE_INT_ARGB,
        oneDpPx = oneDpPx,
        comparisonComparisonStyle = comparisonStyle,
      )
    )
    val panels = comparisonCanvas.outputImage(1.0)
    val frameImage = if (annotate) annotateFrame(panels, comparison, index) else panels
    val frameCanvas = AwtRoboCanvas(
      width = frameImage.width,
      height = frameImage.height,
      filled = true,
      bufferedImageType = BufferedImage.TYPE_INT_ARGB,
    ).apply { drawImage(frameImage) }
    if (index == 0) {
      encoder.setSize(frameImage.width, frameImage.height)
    }
    encoder.addFrame(frameCanvas, 1.0)
    listOf(goldenCanvas, actualCanvas, comparisonCanvas, frameCanvas).forEach { it.release() }
  }
  encoder.finish()
}

/** Places [frame] at the top-left of a [width] x [height] panel, or draws a "no frame" panel. */
private fun framePanel(frame: BufferedImage?, width: Int, height: Int, backgroundColor: Int): AwtRoboCanvas {
  val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
  val g = image.createGraphics()
  try {
    if (frame != null) {
      g.color = Color(backgroundColor, true)
      g.fillRect(0, 0, width, height)
      g.drawImage(frame, 0, 0, null)
    } else {
      g.color = NO_FRAME_FILL
      g.fillRect(0, 0, width, height)
      g.color = Color.GRAY
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
      g.font = getFont(Font.PLAIN, 13)
      val text = "(no frame)"
      val textWidth = g.fontMetrics.stringWidth(text)
      g.drawString(text, (width - textWidth) / 2, height / 2)
    }
  } finally {
    g.dispose()
  }
  return AwtRoboCanvas(width, height, filled = true, bufferedImageType = BufferedImage.TYPE_INT_ARGB)
    .apply { drawImage(image, AwtRoboCanvas.CompositeMode.Src) }
}

private val NO_FRAME_FILL = Color(230, 230, 230)
private val HEADER_UNCHANGED = Color(40, 40, 40)
private val HEADER_CHANGED = Color(200, 30, 30)
private val STRIP_TRACK = Color(225, 225, 225)
private val STRIP_CHANGED = Color(220, 50, 50)
private val STRIP_ONE_SIDE_ONLY = Color(240, 160, 40)
private val STRIP_CURRENT_BORDER = Color(0x1e, 0x6e, 0xe6)

private const val HEADER_HEIGHT = 34
private const val STRIP_AREA_HEIGHT = 40
private const val STRIP_SIDE_MARGIN = 6
private const val STRIP_TRACK_TOP = 16
private const val STRIP_TRACK_HEIGHT = 8

/** The narrowest mark drawn for a frame, so a single frame stays visible in a long video. */
private const val MIN_MARK_WIDTH = 3

/** Adjacent changed frames get separate marks only when a frame is at least this wide. */
private const val SEPARATE_MARKS_MIN_CELL_WIDTH = 8
private const val CURRENT_BORDER_WIDTH = 4

/** Adds the header line above and the timeline strip below [panels] for frame [index]. */
private fun annotateFrame(panels: BufferedImage, comparison: RoboVideoComparison, index: Int): BufferedImage {
  val total = comparison.frames.size
  val verdict = comparison.frames[index]
  val width = panels.width
  val image = BufferedImage(width, HEADER_HEIGHT + panels.height + STRIP_AREA_HEIGHT, BufferedImage.TYPE_INT_ARGB)
  val g = image.createGraphics()
  try {
    g.color = Color.WHITE
    g.fillRect(0, 0, image.width, image.height)

    // Header line
    g.color = if (verdict.isChanged) HEADER_CHANGED else HEADER_UNCHANGED
    g.fillRect(0, 0, width, HEADER_HEIGHT)
    g.color = Color.WHITE
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    g.font = getFont(Font.BOLD, 16)
    g.drawString(headerText(comparison, index), 12, 23)

    g.drawImage(panels, 0, HEADER_HEIGHT, null)

    // Timeline strip: every frame has the same width; changed frames are red, frames present on
    // only one side are orange, and the current frame is enclosed by a border outside its span.
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF)
    val stripX = STRIP_SIDE_MARGIN
    val stripWidth = width - STRIP_SIDE_MARGIN * 2
    val trackY = HEADER_HEIGHT + panels.height + STRIP_TRACK_TOP
    val cellWidth = stripWidth.toDouble() / total
    g.color = STRIP_TRACK
    g.fillRect(stripX, trackY, stripWidth, STRIP_TRACK_HEIGHT)
    val separateMarks = cellWidth >= SEPARATE_MARKS_MIN_CELL_WIDTH
    fun drawMarks() {
      var start = 0
      while (start < total) {
        val first = comparison.frames[start]
        if (!first.isChanged) {
          start++
          continue
        }
        var end = start
        // Merge runs when frames are too narrow, so 1px gaps do not turn a run into stripes.
        while (!separateMarks && end + 1 < total && comparison.frames[end + 1].isChanged &&
          comparison.frames[end + 1].isOnOneSideOnly == first.isOnOneSideOnly
        ) {
          end++
        }
        var left = start * cellWidth
        var right = (end + 1) * cellWidth
        if (separateMarks) {
          left += 1
          right -= 1
        }
        val (markLeft, markRight) = widenTo(left, right, MIN_MARK_WIDTH.toDouble(), stripWidth.toDouble())
        g.color = if (first.isOnOneSideOnly) STRIP_ONE_SIDE_ONLY else STRIP_CHANGED
        g.fillRect(
          stripX + floor(markLeft).toInt(),
          trackY,
          maxOf(1, ceil(markRight).toInt() - floor(markLeft).toInt()),
          STRIP_TRACK_HEIGHT
        )
        start = end + 1
      }
    }
    drawMarks()

    val (spanLeft, spanRight) =
      widenTo(index * cellWidth, (index + 1) * cellWidth, MIN_MARK_WIDTH.toDouble(), stripWidth.toDouble())
    val boxLeft = stripX + floor(spanLeft).toInt() - CURRENT_BORDER_WIDTH
    val boxRight = stripX + ceil(spanRight).toInt() + CURRENT_BORDER_WIDTH
    val boxTop = trackY - 3 - CURRENT_BORDER_WIDTH
    val boxBottom = trackY + STRIP_TRACK_HEIGHT + 3 + CURRENT_BORDER_WIDTH
    val boxWidth = boxRight - boxLeft
    val boxHeight = boxBottom - boxTop
    g.color = STRIP_CURRENT_BORDER
    g.fillRect(boxLeft, boxTop, boxWidth, CURRENT_BORDER_WIDTH)
    g.fillRect(boxLeft, boxBottom - CURRENT_BORDER_WIDTH, boxWidth, CURRENT_BORDER_WIDTH)
    g.fillRect(boxLeft, boxTop, CURRENT_BORDER_WIDTH, boxHeight)
    g.fillRect(boxRight - CURRENT_BORDER_WIDTH, boxTop, CURRENT_BORDER_WIDTH, boxHeight)
    // Repaint the bar inside the border in the current frame's own color so a neighbor's widened
    // mark does not look like the current frame's verdict, then draw the marks again on top of the
    // border so it never hides a neighbor's mark.
    g.color = when {
      verdict.isOnOneSideOnly -> STRIP_ONE_SIDE_ONLY
      verdict.isChanged -> STRIP_CHANGED
      else -> STRIP_TRACK
    }
    g.fillRect(boxLeft + CURRENT_BORDER_WIDTH, trackY, boxWidth - CURRENT_BORDER_WIDTH * 2, STRIP_TRACK_HEIGHT)
    drawMarks()
  } finally {
    g.dispose()
  }
  return image
}

/** Widens `left..right` symmetrically to at least [minWidth] and clamps it to `0..limit`. */
private fun widenTo(left: Double, right: Double, minWidth: Double, limit: Double): Pair<Double, Double> {
  var l = left
  var r = right
  if (r - l < minWidth) {
    val middle = (l + r) / 2
    l = middle - minWidth / 2
    r = middle + minWidth / 2
  }
  return l.coerceAtLeast(0.0) to r.coerceAtMost(limit)
}

private fun headerText(comparison: RoboVideoComparison, index: Int): String {
  val verdict = comparison.frames[index]
  val state = when (verdict.state) {
    RoboVideoFrameState.Unchanged -> "unchanged"
    RoboVideoFrameState.Changed -> when {
      verdict.diffRatio == null -> "changed (size)"
      verdict.isDelayChanged -> "changed (delay)  diff %.1f%%".format(verdict.diffRatio * 100)
      else -> "changed %.1f%%".format(verdict.diffRatio * 100)
    }
    RoboVideoFrameState.OnlyInGolden -> "only in golden"
    RoboVideoFrameState.OnlyInActual -> "only in actual"
  }
  val notes = buildList {
    val golden = comparison.golden
    if (golden != null && comparison.isSizeChanged) {
      add("size ${golden.width}x${golden.height}->${comparison.actual.width}x${comparison.actual.height}")
    }
    if (golden != null && comparison.isDelayChanged) {
      add(
        "delay ${golden.frameDelaysMillis.firstOrNull()}ms->${comparison.actual.frameDelaysMillis.firstOrNull()}ms"
      )
    }
  }
  return "#${index + 1}/${comparison.frames.size}  ${comparison.frameStartMillis(index)}ms  $state" +
    if (notes.isEmpty()) "" else "  (${notes.joinToString(", ")})"
}

package com.github.takahirom.preview.tests

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import com.github.takahirom.roborazzi.annotations.PreviewVideoOptions
import com.github.takahirom.roborazzi.annotations.RoboComposePreviewOptions
import kotlin.math.PI
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import me.saket.touchrobot.rememberTouchRobot

/**
 * Draws a wave with touch-robot. The line gets corners when the clocks of a video recording don't
 * advance together, because the finger then moves only once per video frame.
 */
@RoboComposePreviewOptions(videoOptions = [PreviewVideoOptions(durationMillis = 1500L, fps = 10)])
@Preview
@Composable
fun PreviewTouchRobotWave() {
  val touchRobot = rememberTouchRobot()
  var canvasBounds by remember { mutableStateOf(IntRect.Zero) }
  val ink = remember { mutableStateListOf<Offset>() }
  LaunchedEffect(Unit) {
    touchRobot.onBounds { canvasBounds }.performGesture {
      val path = Path().apply {
        for (i in 0..120) {
          val t = i / 120f
          val x = bounds.left + 50 + t * (bounds.width - 100)
          val y = bounds.center.y + sin(t * 6 * PI).toFloat() * bounds.height * .32f
          if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
      }
      draw(path, 1200.milliseconds)
    }
  }
  // Fill the window: touch-robot shows the finger in a window of this preview's size, which would
  // be centered on the screen, away from the line, if it were smaller.
  Box(Modifier.fillMaxSize().background(Color.White)) {
    Canvas(
      Modifier
        .size(300.dp, 200.dp)
        .onGloballyPositioned { canvasBounds = it.boundsInWindow().roundToIntRect() }
        .pointerInput(Unit) {
          detectDragGestures(onDragStart = { ink += it }) { change, _ -> ink += change.position }
        }
    ) {
      for (i in 1 until ink.size) {
        drawLine(Color.Black, ink[i - 1], ink[i], 3.dp.toPx(), StrokeCap.Round)
      }
    }
  }
}

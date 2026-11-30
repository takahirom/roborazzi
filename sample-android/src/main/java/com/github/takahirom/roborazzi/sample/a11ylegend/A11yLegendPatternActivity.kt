package com.github.takahirom.roborazzi.sample.a11ylegend

import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Shows one [A11yLegendPattern], chosen by the [EXTRA_PATTERN] extra. */
class A11yLegendPatternActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val id = intent.getStringExtra(EXTRA_PATTERN) ?: error("Missing $EXTRA_PATTERN extra")
    when (val pattern = a11yLegendPattern(id)) {
      is A11yLegendPattern.Compose -> setContent {
        MaterialTheme {
          Surface(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.safeDrawingPadding().padding(16.dp)) { pattern.content() }
          }
        }
      }

      is A11yLegendPattern.Views -> setContentView(
        FrameLayout(this).apply {
          fitsSystemWindows = true
          setPadding(48, 48, 48, 48)
          addView(pattern.create(this@A11yLegendPatternActivity))
        },
      )
    }
  }

  companion object {
    const val EXTRA_PATTERN = "pattern"
  }
}

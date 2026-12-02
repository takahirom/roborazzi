package com.github.takahirom.roborazzi

// The iOS writer does not embed context data, so the pixels alone decide.
internal actual fun roborazziEmbeddedContextDataDiffers(
  path: String,
  contextData: Map<String, Any>,
): Boolean = false

package com.github.takahirom.roborazzi

/**
 * Returns whether the image file at [path] embeds context data other than [contextData], so that
 * saving the new capture would change the file even when its pixels are the same.
 */
internal expect fun roborazziEmbeddedContextDataDiffers(
  path: String,
  contextData: Map<String, Any>,
): Boolean

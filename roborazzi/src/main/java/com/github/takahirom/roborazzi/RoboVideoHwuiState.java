package com.github.takahirom.roborazzi;

/**
 * Holds {@link RoboVideoHardwareRendererShadow}'s process-wide state. Robolectric loads Roborazzi
 * again in every sandbox, so the shadow reads this class from the loader above the sandboxes, where
 * there is one copy per process. A system property would also be shared, but tests that save and
 * restore system properties expect only strings there.
 */
final class RoboVideoHwuiState {
  /** Guarded by synchronizing on it. See {@link RoboVideoHardwareRendererShadow}. */
  static final long[] STATE = new long[3];

  private RoboVideoHwuiState() {}
}

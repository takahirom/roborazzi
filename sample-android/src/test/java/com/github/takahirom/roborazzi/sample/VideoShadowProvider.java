package com.github.takahirom.roborazzi.sample;

import java.util.AbstractMap;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import org.robolectric.internal.ShadowProvider;
import org.robolectric.shadows.GraphicsShadowPicker;
import org.robolectric.shadows.ShadowHardwareRenderer;

@javax.annotation.Priority(100)
public class VideoShadowProvider implements ShadowProvider {
  public static final class Picker extends GraphicsShadowPicker<Object> {
    public Picker() {
      super(ShadowHardwareRenderer.class, chosen(true));
    }
  }

  // EXP: exp.vsyncOff=true picks Robolectric's own shadow, so none of this code runs.
  /** checkShape: only inside a sandbox, where android.graphics.FrameInfo can be loaded. */
  static Class<?> chosen(boolean checkShape) {
    if (Boolean.getBoolean("exp.vsyncOff")) return org.robolectric.shadows.ShadowNativeHardwareRenderer.class;
    if (Boolean.getBoolean("exp.virtual")) return VirtualVsyncHardwareRenderer.class;
    // An unknown shape of Robolectric's shadow: use it as is, so non-recording users are unaffected.
    if (!checkShape) return SpyVsyncHardwareRenderer.class;
    return SpyVsyncHardwareRenderer.shapeSupported() ? SpyVsyncHardwareRenderer.class : org.robolectric.shadows.ShadowNativeHardwareRenderer.class;
  }

  @Override public void reset(org.robolectric.internal.ClassTracker classTracker) { reset(); }

  // Robolectric < 4.17 calls reset() without arguments.
  public void reset() { SpyVsyncHardwareRenderer.resetAfterTest(); }

  @Override public String[] getProvidedPackageNames() { return new String[0]; }

  @Override public Collection<Map.Entry<String, String>> getShadows() {
    return Collections.singletonList(new AbstractMap.SimpleEntry<>(
        "android.graphics.HardwareRenderer", chosen(false).getName()));
  }

  @Override public Map<String, String> getShadowPickerMap() {
    return Collections.singletonMap("android.graphics.HardwareRenderer", Picker.class.getName());
  }
}

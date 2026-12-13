package com.github.takahirom.roborazzi;

import java.util.AbstractMap;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import javax.annotation.Priority;
import org.robolectric.internal.ShadowProvider;
import org.robolectric.shadows.GraphicsShadowPicker;
import org.robolectric.shadows.ShadowHardwareRenderer;
import org.robolectric.shadows.ShadowNativeHardwareRenderer;

/**
 * Registers {@link RoboVideoHardwareRendererShadow} as HardwareRenderer's shadow with native
 * graphics. Robolectric's own shadow is used instead when the property
 * {@link RoboVideoHardwareRendererShadow#ENABLED_PROPERTY} is {@code false}, when Robolectric's
 * shadow has a shape Roborazzi does not know, or when anything here fails, so tests that don't
 * record videos run with Robolectric's implementation as before.
 */
@InternalRoborazziApi
@Priority(100)
public class RoboVideoShadowProvider implements ShadowProvider {
  /** Picks the legacy shadow with legacy graphics, and {@link #nativeShadow} with native graphics. */
  public static final class Picker extends GraphicsShadowPicker<Object> {
    public Picker() {
      super(ShadowHardwareRenderer.class, nativeShadow(true));
    }
  }

  /** checkShape: only inside a sandbox, where android.graphics.FrameInfo can be loaded. */
  static Class<?> nativeShadow(boolean checkShape) {
    try {
      if (!RoboVideoHardwareRendererShadow.isEnabled()) return ShadowNativeHardwareRenderer.class;
      if (checkShape && !RoboVideoHardwareRendererShadow.shapeSupported()) {
        return ShadowNativeHardwareRenderer.class;
      }
      return RoboVideoHardwareRendererShadow.class;
    } catch (Throwable t) {
      // E.g. a Robolectric version this class was not compiled against: keep Robolectric's shadow.
      return ShadowNativeHardwareRenderer.class;
    }
  }

  @Override
  public void reset(org.robolectric.internal.ClassTracker classTracker) {
    reset();
  }

  // Robolectric before 4.17 calls reset() without arguments.
  public void reset() {
    try {
      RoboVideoHardwareRendererShadow.resetAfterTest();
    } catch (Throwable ignored) {
      // The shadow class could not be loaded, so no recording can be active.
    }
  }

  @Override
  public String[] getProvidedPackageNames() {
    return new String[0];
  }

  @Override
  public Collection<Map.Entry<String, String>> getShadows() {
    return Collections.singletonList(
        new AbstractMap.SimpleEntry<>("android.graphics.HardwareRenderer", nativeShadow(false).getName()));
  }

  @Override
  public Map<String, String> getShadowPickerMap() {
    return Collections.singletonMap("android.graphics.HardwareRenderer", Picker.class.getName());
  }
}

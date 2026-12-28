package com.github.takahirom.roborazzi

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.*
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import android.view.Window
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.concurrent.futures.ResolvableFuture
import androidx.core.graphics.withClip
import kotlin.math.min


fun View.fetchImage(recordOptions: RoborazziOptions.RecordOptions): Bitmap? {
  if (this.width <= 0 || this.height <= 0) return null
  val bitmapFuture = ResolvableFuture.create<Bitmap>()
  generateBitmap(bitmapFuture, recordOptions.pixelBitConfig)
  val bitmap = bitmapFuture.get()

  return if (recordOptions.applyDeviceCrop) {
    bitmap?.applyDeviceCrop(resources.configuration, recordOptions.pixelBitConfig)
  } else {
    bitmap
  }
}

/** The image of a window, whose top left is at ([left], [top]) from the top left of the window's view. */
internal class WindowImage(val bitmap: Bitmap, val left: Int, val top: Int)

/**
 * The image of the window this root view is in. A popup draws its shadow outside its view, in a margin
 * its surface has for it, so the image of a popup includes that margin.
 */
internal fun View.fetchWindowImage(recordOptions: RoborazziOptions.RecordOptions): WindowImage? {
  // A round crop is relative to the view.
  val cropsRound = recordOptions.applyDeviceCrop && resources.configuration.isRoundCrop()
  if (cropsRound || !canCopyWindowSurface() || findWindow() != null) {
    return fetchImage(recordOptions)?.let { WindowImage(it, left = 0, top = 0) }
  }
  if (width <= 0 || height <= 0) return null
  val inSurface = IntArray(2).also(::getLocationInSurface)
  val inWindow = IntArray(2).also(::getLocationInWindow)
  val marginX = inSurface[0] - inWindow[0]
  val marginY = inSurface[1] - inWindow[1]
  // The margin is transparent, whatever the format of the recorded image.
  val destBitmap = Bitmap.createBitmap(width + marginX * 2, height + marginY * 2, Bitmap.Config.ARGB_8888)
  val bitmapFuture = ResolvableFuture.create<Bitmap>()
  generateBitmapFromWindowSurface(Rect(-marginX, -marginY, width + marginX, height + marginY), destBitmap, bitmapFuture)
  return WindowImage(bitmapFuture.get(), left = -inSurface[0], top = -inSurface[1])
}

internal fun Bitmap.applyDeviceCrop(
  configuration: Configuration,
  pixelBitConfig: RoborazziOptions.PixelBitConfig
): Bitmap {
  return if (configuration.isRoundCrop()) {
    cropRound(pixelBitConfig)
  } else {
    this
  }
}

private fun Configuration.isRoundCrop(): Boolean =
  Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 && isScreenRound

internal fun Bitmap.cropRound(pixelBitConfig: RoborazziOptions.PixelBitConfig): Bitmap {
  val newBitmap = Bitmap.createBitmap(this.width, this.height, pixelBitConfig.toBitmapConfig())

  val canvas = Canvas(newBitmap)
  val paint = Paint().apply {
    isAntiAlias = true
  }
  canvas.drawColor(Color.TRANSPARENT)

  val width = canvas.width.toFloat()
  val height = canvas.height.toFloat()
  val path = Path().apply {
    addCircle(
      width / 2,
      height / 2,
      min(width / 2, height / 2),
      Path.Direction.CCW
    )
  }

  canvas.withClip(path) {
    drawBitmap(this@cropRound, 0f, 0f, paint)
  }

  return newBitmap
}

// From AOSP: https://cs.android.com/androidx/android-test/+/master:core/java/androidx/test/core/view/WindowCapture.kt;drc=25e2f2b042b283eea3b7ced82fb3c6504b6cca63
private fun View.generateBitmap(
  bitmapFuture: ResolvableFuture<Bitmap>,
  pixelBitConfig: RoborazziOptions.PixelBitConfig
) {
  if (bitmapFuture.isCancelled) {
    return
  }
  val destBitmap = Bitmap.createBitmap(width, height, pixelBitConfig.toBitmapConfig())
  when {
    Build.VERSION.SDK_INT < 26 -> {
      roborazziErrorLog(
        "**Warning from Roborazzi**: Robolectric may not function properly under API 26, " +
          "specifically it may fail to capture accurate screenshots. " +
          "Please add @Config(sdk = [26]) or higher to your test class to ensure proper operation. " +
          "For more details, please refer to https://github.com/takahirom/roborazzi/issues/114 ."
      )
      generateBitmapFromDraw(destBitmap, bitmapFuture)
    }

    this is SurfaceView -> generateBitmapFromSurfaceViewPixelCopy(destBitmap, bitmapFuture)
    else -> {
      val window = findWindow()
      if (window != null) {
        if (Build.VERSION.SDK_INT < 28) {
          // See: https://github.com/robolectric/robolectric/blob/robolectric-4.10.3/shadows/framework/src/main/java/org/robolectric/shadows/ShadowPixelCopy.java#L32
          roborazziReportLog(
            "PixelCopy is not supported for API levels below 28. Falling back to View#draw instead of PixelCopy. " +
              "Consider using API level 28 or higher, e.g., @Config(sdk = [28])."
          )
          generateBitmapFromDraw(destBitmap, bitmapFuture)
        } else {
          generateBitmapFromPixelCopy(window, destBitmap, bitmapFuture)
        }
      } else if (canCopyWindowSurface()) {
        generateBitmapFromWindowSurface(boundsInWindow(), destBitmap, bitmapFuture)
      } else {
        roborazziReportLog(
          "View.captureToImage Could not find window for view. Falling back to View#draw instead of PixelCopy" +
            "(If you are using Material3 dialogs, this is expected).",
        )
        generateBitmapFromDraw(destBitmap, bitmapFuture)
      }
    }
  }
}

/** The window of this view, or null when it has none, as a popup and Material3's ModalBottomSheet do not. */
private fun View.findWindow(): Window? {
  val window = getActivity()?.window ?: findViewById<View>(android.R.id.content)?.getActivity()?.window
  if (window?.decorView == rootView) return window
  // Is there a better way to get the window for a view?
  return try {
    rootView.javaClass
      .getDeclaredField("mWindow")
      .apply { isAccessible = true }
      .get(rootView) as Window
  } catch (e: Exception) {
    roborazziDebugLog {
      e.stackTraceToString()
    }
    null
  }
}

/**
 * Whether [generateBitmapFromWindowSurface] works. Robolectric keeps drawing with View#draw, and before
 * API 29 there is no way to ask where a view is in its surface. A view that is not attached has no surface.
 */
@OptIn(InternalRoborazziApi::class)
@ChecksSdkIntAtLeast(api = 29)
private fun View.canCopyWindowSurface(): Boolean =
  isOnAndroidRuntime() && Build.VERSION.SDK_INT >= 29 && isAttachedToWindow

/**
 * Copies [boundsInWindow] of the surface this view is drawn on, without the [Window] a popup does not have.
 * From AOSP: https://github.com/android/android-test/blob/d32bb14109c3a7dcff24166dbdbe5c13acd0825e/core/java/androidx/test/core/view/ViewCapture.kt
 */
@RequiresApi(29)
private fun View.generateBitmapFromWindowSurface(
  boundsInWindow: Rect,
  destBitmap: Bitmap,
  bitmapFuture: ResolvableFuture<Bitmap>
) {
  requestPixelCopy(
    robolectricHandler = Handler(Looper.getMainLooper()),
    destBitmap = destBitmap,
    bitmapFuture = bitmapFuture,
  ) { listener, listenerHandler ->
    if (Build.VERSION.SDK_INT >= 34) {
      val request = PixelCopy.Request.Builder.ofWindow(this)
        .setSourceRect(boundsInWindow)
        .setDestinationBitmap(destBitmap)
        .build()
      PixelCopy.request(request, listenerHandler::post) { listener.onPixelCopyFinished(it.status) }
    } else {
      val viewRoot = rootView.parent
      val surface = viewRoot.javaClass.getDeclaredField("mSurface").apply { isAccessible = true }.get(viewRoot) as Surface
      val inWindow = IntArray(2).also(rootView::getLocationInWindow)
      val inSurface = IntArray(2).also(rootView::getLocationInSurface)
      val boundsInSurface = Rect(boundsInWindow).apply { offset(inSurface[0] - inWindow[0], inSurface[1] - inWindow[1]) }
      PixelCopy.request(surface, boundsInSurface, destBitmap, listener, listenerHandler)
    }
  }
}

@SuppressWarnings("NewApi")
private fun SurfaceView.generateBitmapFromSurfaceViewPixelCopy(
  destBitmap: Bitmap,
  bitmapFuture: ResolvableFuture<Bitmap>
) {
  requestPixelCopy(robolectricHandler = handler, destBitmap = destBitmap, bitmapFuture = bitmapFuture) { listener, listenerHandler ->
    PixelCopy.request(this, null, destBitmap, listener, listenerHandler)
  }
}

internal fun View.generateBitmapFromDraw(
  destBitmap: Bitmap,
  bitmapFuture: ResolvableFuture<Bitmap>
) {
  destBitmap.density = resources.displayMetrics.densityDpi
  computeScroll()
  val canvas = Canvas(destBitmap)
  canvas.translate((-scrollX).toFloat(), (-scrollY).toFloat())
  draw(canvas)
  bitmapFuture.set(destBitmap)
}

internal fun View.getActivity(): Activity? {
  fun Context.getActivity(): Activity? {
    return when (this) {
      is Activity -> this
      is ContextWrapper -> this.baseContext.getActivity()
      else -> null
    }
  }
  return context.getActivity()
}

private fun View.generateBitmapFromPixelCopy(
  window: Window,
  destBitmap: Bitmap,
  bitmapFuture: ResolvableFuture<Bitmap>
) {
  return window.generateBitmapFromPixelCopy(boundsInWindow(), destBitmap, bitmapFuture)
}

private fun View.boundsInWindow(): Rect {
  val (x, y) = IntArray(2).also(::getLocationInWindow)
  return Rect(x, y, x + width, y + height)
}

@SuppressWarnings("NewApi")
internal fun Window.generateBitmapFromPixelCopy(
  boundsInWindow: Rect? = null,
  destBitmap: Bitmap,
  bitmapFuture: ResolvableFuture<Bitmap>
) {
  requestPixelCopy(
    robolectricHandler = Handler(Looper.getMainLooper()),
    destBitmap = destBitmap,
    bitmapFuture = bitmapFuture,
  ) { listener, listenerHandler ->
    PixelCopy.request(this, boundsInWindow, destBitmap, listener, listenerHandler)
  }
}

/**
 * Requests a PixelCopy and completes [bitmapFuture] from its listener.
 *
 * The caller waits on the future (see [fetchImage]), and on an Android runtime it often waits on the
 * main thread, such as inside an Espresso ViewAction. A listener posted to the main looper would then
 * never run, so there the listener runs on its own thread, which quits after the copy.
 * Robolectric's PixelCopy calls the listener before returning, so the main looper is fine there.
 */
@OptIn(InternalRoborazziApi::class)
@SuppressWarnings("NewApi")
private fun requestPixelCopy(
  robolectricHandler: Handler,
  destBitmap: Bitmap,
  bitmapFuture: ResolvableFuture<Bitmap>,
  request: (PixelCopy.OnPixelCopyFinishedListener, Handler) -> Unit,
) {
  val listenerThread = if (isOnAndroidRuntime()) {
    HandlerThread("roborazzi-pixel-copy").apply { start() }
  } else {
    null
  }
  val listener = PixelCopy.OnPixelCopyFinishedListener { result ->
    try {
      if (result == PixelCopy.SUCCESS) {
        bitmapFuture.set(destBitmap)
      } else {
        bitmapFuture.setException(RuntimeException(String.format("PixelCopy failed: %d", result)))
      }
    } finally {
      listenerThread?.quitSafely()
    }
  }
  try {
    request(listener, listenerThread?.let { Handler(it.looper) } ?: robolectricHandler)
  } catch (e: Throwable) {
    listenerThread?.quitSafely()
    throw e
  }
}

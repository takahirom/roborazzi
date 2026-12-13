package com.github.takahirom.roborazzi

import java.awt.image.BufferedImage
import java.io.File

/**
 * Records, compares, or verifies an image that was produced outside Roborazzi,
 * such as a screenshot pulled from a device or taken by another renderer.
 *
 * The image goes through the same record, compare, and verify pipeline as a captured view,
 * so goldens, `_compare` and `_actual` images, and reports behave the same way.
 * To use a PNG file, read it first, for example with `javax.imageio.ImageIO.read(file)`.
 *
 * This runs on the host JVM, such as in a JVM or Robolectric test. It does not work in a test
 * that runs on a device, because Android has no `java.awt`.
 */
@ExperimentalRoborazziApi
fun BufferedImage.captureRoboImage(
  filePath: String = DefaultFileNameGenerator.generateFilePath(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
) {
  if (!roborazziOptions.taskType.isEnabled()) {
    return
  }
  captureRoboImage(
    file = fileWithRecordFilePathStrategy(filePath),
    roborazziOptions = roborazziOptions,
  )
}

/**
 * Records, compares, or verifies this image against the golden [file].
 *
 * @see BufferedImage.captureRoboImage
 */
@ExperimentalRoborazziApi
fun BufferedImage.captureRoboImage(
  file: File,
  roborazziOptions: RoborazziOptions,
) {
  if (!roborazziOptions.taskType.isEnabled()) {
    return
  }
  val imageIoFormat = roborazziOptions.recordOptions.imageIoFormat
  val canvas = AwtRoboCanvas(
    width = width,
    height = height,
    filled = true,
    bufferedImageType = roborazziOptions.recordOptions.pixelBitConfig.toBufferedImageType(),
  )
  try {
    // Draw with Src, as the golden is loaded with Src, so translucent pixels are kept as they are.
    // https://github.com/takahirom/roborazzi/issues/292
    canvas.drawImage(this, AwtRoboCanvas.CompositeMode.Src)
    processOutputImageAndReport(
      newRoboCanvas = canvas,
      goldenFile = file,
      roborazziOptions = roborazziOptions,
      emptyCanvasFactory = { width, height, filled, bufferedImageType ->
        AwtRoboCanvas(
          width = width,
          height = height,
          filled = filled,
          bufferedImageType = bufferedImageType,
        )
      },
      canvasFactoryFromFile = { file, bufferedImageType ->
        AwtRoboCanvas.load(
          file = file,
          bufferedImageType = bufferedImageType,
          imageIoFormat = imageIoFormat,
        )
      },
      comparisonCanvasFactory = { goldenCanvas, actualCanvas, resizeScale, bufferedImageType ->
        AwtRoboCanvas.generateCompareCanvas(
          AwtRoboCanvas.Companion.ComparisonCanvasParameters.create(
            goldenCanvas = goldenCanvas as AwtRoboCanvas,
            newCanvas = actualCanvas as AwtRoboCanvas,
            newCanvasResize = resizeScale,
            bufferedImageType = bufferedImageType,
            oneDpPx = null,
            comparisonComparisonStyle = roborazziOptions.compareOptions.comparisonStyle,
          )
        )
      },
    )
  } finally {
    canvas.release()
  }
}

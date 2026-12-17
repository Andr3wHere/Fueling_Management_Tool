package cz.ddt.fuelingmanagementtool.feature.camera

import android.graphics.Bitmap
import android.util.Log
import androidx.camera.core.ImageProxy
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "FuelStandImageProcessor"

class FuelStandImageProcessor(
    private val imageCropper: ImageCropper,
    private val textRecognizer: OcrTextRecognizer,
    private val pumpOcrParser: PumpOcrParser
) {
    suspend fun processImage(
        imageProxy: ImageProxy,
        reticleRect: Rect,
        previewViewSize: IntSize
    ): OcrFuelResult {
        val croppedBitmap = try {
            withContext(Dispatchers.Default) {
                val fullSensorSize = "${imageProxy.width}x${imageProxy.height}"
                imageProxy.use { proxy ->
                    imageCropper.cropToRect(
                        imageProxy = proxy,
                        rect = reticleRect,
                        previewViewSize = previewViewSize
                    )
                }.also { cropped ->
                    Log.d(TAG, "ImageProxy closed safely")
                    logCropDetails(
                        frameLabel = "Full sensor frame",
                        frameSize = fullSensorSize,
                        reticleRect = reticleRect,
                        cropped = cropped
                    )
                }
            }
        } catch (e: Throwable) {
            imageProxy.close()
            throw e
        }

        return processBitmap(croppedBitmap)
    }

    suspend fun processPreviewBitmap(
        bitmap: Bitmap,
        reticleRect: Rect,
        previewViewSize: IntSize
    ): OcrFuelResult {
        val croppedBitmap = try {
            withContext(Dispatchers.Default) {
                val fullFrameSize = "${bitmap.width}x${bitmap.height}"
                imageCropper.cropBitmapToRect(
                    sourceBitmap = bitmap,
                    rect = reticleRect,
                    previewViewSize = previewViewSize
                ).also { cropped ->
                    logCropDetails(
                        frameLabel = "Preview fallback frame",
                        frameSize = fullFrameSize,
                        reticleRect = reticleRect,
                        cropped = cropped
                    )
                }
            }
        } catch (e: Throwable) {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
            throw e
        }

        return processBitmap(croppedBitmap)
    }

    private fun logCropDetails(
        frameLabel: String,
        frameSize: String,
        reticleRect: Rect,
        cropped: Bitmap
    ) {
        val uiRatio = if (reticleRect.height > 0f) reticleRect.width / reticleRect.height else 0f
        val bmpRatio = if (cropped.height > 0) cropped.width.toFloat() / cropped.height else 0f
        Log.d(TAG, "$frameLabel: $frameSize")
        Log.d(
            TAG,
            "UI Reticle: ${reticleRect.width.toInt()}x${reticleRect.height.toInt()} (ratio=${"%.3f".format(uiRatio)})"
        )
        Log.d(
            TAG,
            "Cropped Bitmap: ${cropped.width}x${cropped.height} (ratio=${"%.3f".format(bmpRatio)})"
        )
    }

    suspend fun processBitmap(bitmap: Bitmap): OcrFuelResult {
        val rawText = try {
            textRecognizer.recognizeFromBitmap(bitmap)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
        Log.d(TAG, "Raw OCR text:\n$rawText")
        return withContext(Dispatchers.Default) {
            pumpOcrParser.parse(rawText)
        }
    }

    fun close() {
        textRecognizer.close()
    }
}

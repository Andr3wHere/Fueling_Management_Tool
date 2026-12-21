package cz.ddt.fuelingmanagementtool.feature.camera

import android.graphics.Bitmap
import android.util.Log
import androidx.camera.core.ImageProxy
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

private const val TAG = "FuelStandImageProcessor"

enum class OcrPreprocessPass(val id: String) {
    STANDARD("STANDARD"),
    SEGMENTED_DARK("SEGMENTED_DARK"),
    RAW("RAW")
}

data class OcrProcessingDiagnostics(
    val rawOcrText: String,
    val result: OcrFuelResult,
    val selectedPass: OcrPreprocessPass,
    val confidence: OcrParseConfidence = OcrParseConfidence.PARTIAL_OR_UNVERIFIED
)

class FuelStandImageProcessor(
    private val imageCropper: ImageCropper,
    private val textRecognizer: OcrTextRecognizer,
    private val pumpOcrParser: PumpOcrParser,
    private val imagePreprocessor: OcrImagePreprocessor = OcrImagePreprocessor()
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

    suspend fun processBitmap(bitmap: Bitmap): OcrFuelResult =
        processBitmapWithDiagnostics(bitmap).result

    suspend fun processBitmapWithDiagnostics(bitmap: Bitmap): OcrProcessingDiagnostics {
        var normalizedBitmap: Bitmap? = null
        var rawBitmapHandedOff = false
        try {
            normalizedBitmap = withContext(Dispatchers.Default) {
                imagePreprocessor.normalizeSize(bitmap)
            }

            val candidates = mutableListOf<OcrProcessingDiagnostics>()

            // Pass 1 (fast path): standard LCD / glare enhancement
            val standardPass = runPreprocessedPass(
                pass = OcrPreprocessPass.STANDARD,
                sourceBitmap = normalizedBitmap
            ) { src ->
                imagePreprocessor.enhanceStandard(src)
            }
            candidates.add(standardPass)
            if (pumpOcrParser.isHighConfidenceComplete(OcrParseOutcome(standardPass.result, standardPass.confidence))) {
                return logSelectedPass(standardPass)
            }

            // Pass 2 (fallback): dark-display / 7-segment & flip-digit enhancement
            val darkPass = runPreprocessedPass(
                pass = OcrPreprocessPass.SEGMENTED_DARK,
                sourceBitmap = normalizedBitmap
            ) { src ->
                imagePreprocessor.enhanceSegmentedDarkDisplay(src)
            }
            candidates.add(darkPass)
            if (pumpOcrParser.isHighConfidenceComplete(OcrParseOutcome(darkPass.result, darkPass.confidence))) {
                return logSelectedPass(darkPass)
            }

            // Pass 3 (safety fallback): raw unenhanced crop for zero regression
            rawBitmapHandedOff = true
            val rawPass = recognizeAndParse(
                pass = OcrPreprocessPass.RAW,
                passBitmap = bitmap,
                onBitmapReleased = { recycleSafely(bitmap) }
            )
            candidates.add(rawPass)

            val best = selectBestPass(candidates, pumpOcrParser)
            return logSelectedPass(best)
        } finally {
            if (normalizedBitmap != null && normalizedBitmap !== bitmap) {
                recycleSafely(normalizedBitmap)
            }
            if (!rawBitmapHandedOff) {
                recycleSafely(bitmap)
            }
        }
    }

    private suspend fun runPreprocessedPass(
        pass: OcrPreprocessPass,
        sourceBitmap: Bitmap,
        preprocess: (Bitmap) -> Bitmap
    ): OcrProcessingDiagnostics {
        val passBitmap = withContext(Dispatchers.Default) {
            preprocess(sourceBitmap)
        }
        val releasePassBitmap = {
            if (passBitmap !== sourceBitmap) {
                recycleSafely(passBitmap)
            }
        }
        var handedOffToRecognizer = false
        return try {
            handedOffToRecognizer = true
            recognizeAndParse(
                pass = pass,
                passBitmap = passBitmap,
                onBitmapReleased = releasePassBitmap
            )
        } finally {
            if (!handedOffToRecognizer) {
                releasePassBitmap()
            }
        }
    }

    private suspend fun recognizeAndParse(
        pass: OcrPreprocessPass,
        passBitmap: Bitmap,
        onBitmapReleased: () -> Unit = {}
    ): OcrProcessingDiagnostics {
        val rawText = textRecognizer.recognizeFromBitmap(
            bitmap = passBitmap,
            onBitmapReleased = onBitmapReleased
        )
        val outcome = withContext(Dispatchers.Default) {
            pumpOcrParser.parseWithConfidence(rawText)
        }
        return OcrProcessingDiagnostics(
            rawOcrText = rawText,
            result = outcome.result,
            selectedPass = pass,
            confidence = outcome.confidence
        )
    }

    private fun recycleSafely(bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }

    private fun logSelectedPass(diagnostics: OcrProcessingDiagnostics): OcrProcessingDiagnostics {
        Log.d(TAG, "Selected OCR pass: ${diagnostics.selectedPass.id}")
        Log.d(TAG, "Raw OCR text:\n${diagnostics.rawOcrText}")
        return diagnostics
    }

    fun close() {
        textRecognizer.close()
    }

    companion object {
        private const val MIN_PLAUSIBLE_LITERS = 2.0
        private const val MIN_PLAUSIBLE_TOTAL_PRICE = 50.0

        internal fun selectBestPass(
            candidates: List<OcrProcessingDiagnostics>,
            parser: PumpOcrParser
        ): OcrProcessingDiagnostics {
            require(candidates.isNotEmpty()) { "candidates must not be empty" }

            var best = candidates.first()
            for (index in 1 until candidates.size) {
                val candidate = candidates[index]
                if (isBetterPass(candidate, best, parser)) {
                    best = candidate
                }
            }
            return best
        }

        private fun isBetterPass(
            candidate: OcrProcessingDiagnostics,
            current: OcrProcessingDiagnostics,
            parser: PumpOcrParser
        ): Boolean {
            val candidateHighConf = parser.isHighConfidenceComplete(
                OcrParseOutcome(candidate.result, candidate.confidence)
            )
            val currentHighConf = parser.isHighConfidenceComplete(
                OcrParseOutcome(current.result, current.confidence)
            )
            if (candidateHighConf != currentHighConf) return candidateHighConf

            val candidateRank = confidenceRank(candidate.confidence)
            val currentRank = confidenceRank(current.confidence)
            if (candidateRank != currentRank) return candidateRank > currentRank

            return when (candidate.confidence) {
                OcrParseConfidence.VERIFIED_THREE_FIELDS,
                OcrParseConfidence.VERIFIED_UNITLESS_FALLBACK -> {
                    val candidateError = relativeMathError(candidate.result)
                    val currentError = relativeMathError(current.result)
                    candidateError < currentError - 1e-9
                }
                OcrParseConfidence.DERIVED_TWO_FIELDS -> {
                    val candidatePlausible = isPlausibleRefueling(candidate.result)
                    val currentPlausible = isPlausibleRefueling(current.result)
                    candidatePlausible && !currentPlausible
                }
                OcrParseConfidence.PARTIAL_OR_UNVERIFIED -> {
                    val candidateFields = nonNullFieldCount(candidate.result)
                    val currentFields = nonNullFieldCount(current.result)
                    if (candidateFields != currentFields) {
                        candidateFields > currentFields
                    } else {
                        isPlausibleRefueling(candidate.result) && !isPlausibleRefueling(current.result)
                    }
                }
            }
        }

        private fun confidenceRank(confidence: OcrParseConfidence): Int = when (confidence) {
            OcrParseConfidence.VERIFIED_THREE_FIELDS -> 3
            OcrParseConfidence.VERIFIED_UNITLESS_FALLBACK -> 2
            OcrParseConfidence.DERIVED_TWO_FIELDS -> 1
            OcrParseConfidence.PARTIAL_OR_UNVERIFIED -> 0
        }

        private fun isPlausibleRefueling(result: OcrFuelResult): Boolean {
            val liters = result.liters
            val total = result.totalPrice
            return (liters == null || liters >= MIN_PLAUSIBLE_LITERS) &&
                (total == null || total >= MIN_PLAUSIBLE_TOTAL_PRICE)
        }

        private fun nonNullFieldCount(result: OcrFuelResult): Int {
            var count = 0
            if (result.liters != null) count++
            if (result.totalPrice != null) count++
            if (result.pricePerLiter != null) count++
            return count
        }

        private fun relativeMathError(result: OcrFuelResult): Double {
            val liters = result.liters ?: return Double.MAX_VALUE
            val total = result.totalPrice ?: return Double.MAX_VALUE
            val unit = result.pricePerLiter ?: return Double.MAX_VALUE
            return abs(liters * unit - total) / maxOf(total, 1.0)
        }
    }
}

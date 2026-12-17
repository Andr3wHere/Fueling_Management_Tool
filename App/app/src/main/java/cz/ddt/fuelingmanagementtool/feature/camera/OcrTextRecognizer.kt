package cz.ddt.fuelingmanagementtool.feature.camera

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class OcrTextRecognizer(
    private val layoutReconstructor: OcrLayoutReconstructor = OcrLayoutReconstructor()
) {
    private val recognizerLazy = lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private val recognizer get() = recognizerLazy.value

    suspend fun recognizeFromBitmap(bitmap: Bitmap): String =
        suspendCancellableCoroutine { continuation ->
            try {
                val bitmapWidth = bitmap.width
                val image = InputImage.fromBitmap(bitmap, 0)
                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        val boxes = visionText.textBlocks
                            .flatMap { it.lines }
                            .mapNotNull { line ->
                                val box = line.boundingBox ?: return@mapNotNull null
                                OcrTextBox(
                                    text = line.text,
                                    left = box.left,
                                    top = box.top,
                                    right = box.right,
                                    bottom = box.bottom
                                )
                            }
                        val reconstructed = if (boxes.isEmpty()) {
                            visionText.text
                        } else {
                            layoutReconstructor.reconstruct(boxes, imageWidth = bitmapWidth)
                        }
                        if (continuation.isActive) {
                            continuation.resume(reconstructed.ifBlank { visionText.text })
                        }
                    }
                    .addOnFailureListener { e ->
                        if (continuation.isActive) {
                            continuation.resumeWithException(e)
                        }
                    }
            } catch (e: Exception) {
                if (continuation.isActive) {
                    continuation.resumeWithException(e)
                }
            }
        }

    fun close() {
        if (recognizerLazy.isInitialized()) {
            recognizerLazy.value.close()
        }
    }
}
package cz.ddt.fuelingmanagementtool.feature.camera

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal suspend fun awaitWithDeferredRelease(
    onResourceReleased: () -> Unit,
    start: (
        onSuccess: (String) -> Unit,
        onFailure: (Throwable) -> Unit,
        onComplete: () -> Unit
    ) -> Unit
): String = suspendCancellableCoroutine { continuation ->
    val released = AtomicBoolean(false)
    fun releaseOnce() {
        if (released.compareAndSet(false, true)) {
            onResourceReleased()
        }
    }

    if (!continuation.isActive) {
        releaseOnce()
        return@suspendCancellableCoroutine
    }

    try {
        start(
            { result ->
                releaseOnce()
                if (continuation.isActive) {
                    continuation.resume(result)
                }
            },
            { error ->
                releaseOnce()
                if (continuation.isActive) {
                    continuation.resumeWithException(error)
                }
            },
            {
                releaseOnce()
            }
        )
    } catch (e: Throwable) {
        releaseOnce()
        if (continuation.isActive) {
            continuation.resumeWithException(e)
        }
    }
}

class OcrTextRecognizer(
    private val layoutReconstructor: OcrLayoutReconstructor = OcrLayoutReconstructor()
) {
    private val recognizerLazy = lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private val recognizer get() = recognizerLazy.value

    suspend fun recognizeFromBitmap(
        bitmap: Bitmap,
        onBitmapReleased: () -> Unit = {}
    ): String = awaitWithDeferredRelease(onResourceReleased = onBitmapReleased) { onSuccess, onFailure, onComplete ->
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
                onSuccess(reconstructed.ifBlank { visionText.text })
            }
            .addOnFailureListener { e ->
                onFailure(e)
            }
            .addOnCompleteListener {
                onComplete()
            }
    }

    fun close() {
        if (recognizerLazy.isInitialized()) {
            recognizerLazy.value.close()
        }
    }
}
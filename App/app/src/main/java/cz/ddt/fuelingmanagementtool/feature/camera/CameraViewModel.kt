package cz.ddt.fuelingmanagementtool.feature.camera

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CameraViewModel @Inject constructor(
    private val fuelStandImageProcessor: FuelStandImageProcessor
) : ViewModel() {

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun onCaptureStarted() {
        _isProcessing.value = true
        _errorMessage.value = null
    }

    fun onError(message: String) {
        _isProcessing.value = false
        _errorMessage.value = message
    }

    fun processCapturedImage(
        imageProxy: ImageProxy,
        reticleRect: Rect,
        previewViewSize: IntSize,
        onResult: (OcrFuelResult) -> Unit
    ) {
        val closeImage = { imageProxy.close() }
        launchImageProcessing(
            onPreStartCancel = closeImage,
            onCancel = closeImage,
            onResult = onResult
        ) {
            fuelStandImageProcessor.processImage(
                imageProxy = imageProxy,
                reticleRect = reticleRect,
                previewViewSize = previewViewSize
            )
        }
    }

    fun processPreviewBitmap(
        bitmap: Bitmap,
        reticleRect: Rect,
        previewViewSize: IntSize,
        onResult: (OcrFuelResult) -> Unit
    ) {
        val recycleBitmap = {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
        launchImageProcessing(
            onPreStartCancel = recycleBitmap,
            onCancel = {},
            onErrorCleanup = {},
            onResult = onResult
        ) {
            fuelStandImageProcessor.processPreviewBitmap(
                bitmap = bitmap,
                reticleRect = reticleRect,
                previewViewSize = previewViewSize
            )
        }
    }

    private fun launchImageProcessing(
        onPreStartCancel: () -> Unit = {},
        onCancel: () -> Unit = {},
        onErrorCleanup: () -> Unit = {},
        onResult: (OcrFuelResult) -> Unit,
        block: suspend () -> OcrFuelResult
    ) {
        if (!viewModelScope.isActive) {
            onPreStartCancel()
            return
        }

        var started = false
        val job = viewModelScope.launch {
            started = true
            try {
                val result = block()
                _isProcessing.value = false
                onResult(result)
            } catch (e: CancellationException) {
                onCancel()
                throw e
            } catch (e: Exception) {
                onErrorCleanup()
                _isProcessing.value = false
                _errorMessage.value =
                    "Chyba zpracování snímku: ${e.localizedMessage ?: "Neznámá chyba"}"
            }
        }
        job.invokeOnCompletion { cause ->
            if (cause != null && !started) {
                onPreStartCancel()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        fuelStandImageProcessor.close()
    }
}

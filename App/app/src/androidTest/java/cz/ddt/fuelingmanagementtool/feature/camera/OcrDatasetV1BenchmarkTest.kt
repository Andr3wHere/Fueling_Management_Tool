package cz.ddt.fuelingmanagementtool.feature.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class OcrDatasetV1BenchmarkTest {

    @Test
    fun runOcrDatasetBenchmark() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val datasetVersion = args.getString("ocrDatasetVersion")?.takeIf { it.isNotBlank() } ?: "v1"
        val requireDataset = args.getString("requireOcrDataset").equals("true", ignoreCase = true)
        val commitHash = args.getString("ocrCommitHash")?.takeIf { it.isNotBlank() } ?: "unknown"

        val manifestResource = "ocr-dataset/$datasetVersion/manifest.json"
        val manifest = instrumentation.context.assets.open(manifestResource).use { stream ->
            OcrDatasetLoader.parseManifest(stream)
        }

        val externalFilesDir = requireNotNull(
            instrumentation.targetContext.getExternalFilesDir(null)
        ) {
            "App external files directory is unavailable"
        }
        val datasetDir = File(externalFilesDir, "ocr-dataset/$datasetVersion")

        if (!datasetDir.exists() && !requireDataset) {
            Assume.assumeTrue(
                "OCR dataset directory not found on device (${datasetDir.absolutePath}). " +
                    "Run scripts/ocr-benchmark.ps1 to execute the benchmark.",
                false
            )
            return
        }
        assertTrue(
            "Missing OCR dataset directory: ${datasetDir.absolutePath}",
            datasetDir.isDirectory
        )

        val imageCropper = ImageCropper()
        val imagePreprocessor = OcrImagePreprocessor()
        val layoutReconstructor = OcrLayoutReconstructor()
        val textRecognizer = OcrTextRecognizer(layoutReconstructor)
        val pumpOcrParser = PumpOcrParser()
        val imageProcessor = FuelStandImageProcessor(
            imageCropper = imageCropper,
            textRecognizer = textRecognizer,
            pumpOcrParser = pumpOcrParser,
            imagePreprocessor = imagePreprocessor
        )
        val evaluator = OcrBenchmarkEvaluator()

        val evaluationPairs = mutableListOf<Pair<OcrDatasetSample, OcrFuelResult>>()
        val capturedOutputs = mutableListOf<CapturedOcrOutput>()
        val reportSamples = JSONArray()

        try {
            runBlocking {
                for (sample in manifest.samples) {
                    val imageFile = File(datasetDir, sample.fileName)
                    assertTrue(
                        "Missing sample image for ${sample.id}: ${imageFile.absolutePath}",
                        imageFile.isFile
                    )

                    val actualSha256 = sha256Hex(imageFile)
                    assertEquals(
                        "SHA-256 mismatch for ${sample.id} (${sample.fileName})",
                        sample.sha256,
                        actualSha256
                    )

                    val decodedBitmap = decodeOrientedBitmap(imageFile)
                    val bitmapForOcr = when (sample.crop.mode) {
                        CropMode.FULL_IMAGE -> decodedBitmap
                        CropMode.NORMALIZED_RECT -> {
                            val w = decodedBitmap.width
                            val h = decodedBitmap.height
                            val rect = Rect(
                                left = requireNotNull(sample.crop.left) * w,
                                top = requireNotNull(sample.crop.top) * h,
                                right = requireNotNull(sample.crop.right) * w,
                                bottom = requireNotNull(sample.crop.bottom) * h
                            )
                            imageCropper.cropBitmapToRect(
                                sourceBitmap = decodedBitmap,
                                rect = rect,
                                previewViewSize = IntSize(w, h)
                            )
                        }
                    }

                    val startMs = SystemClock.elapsedRealtime()
                    val diagnostics = imageProcessor.processBitmapWithDiagnostics(bitmapForOcr)
                    val durationMs = SystemClock.elapsedRealtime() - startMs
                    val rawText = diagnostics.rawOcrText
                    val parsed = diagnostics.result

                    val evaluation = evaluator.evaluateSample(
                        sampleId = sample.id,
                        expected = sample.expected,
                        actual = parsed
                    )

                    val initialErrorCategory = when {
                        evaluation.verdict == OcrEvaluationVerdict.SUCCESS -> OcrErrorCategory.NONE
                        rawText.isBlank() -> OcrErrorCategory.MLKIT_EMPTY
                        else -> OcrErrorCategory.UNCLASSIFIED
                    }

                    Log.i(
                        TAG,
                        String.format(
                            Locale.ROOT,
                            "[%s] %-12s %-17s [%-14s] (%dms) | expected=(L=%s, T=%s, U=%s) | actual=(L=%s, T=%s, U=%s)",
                            sample.id,
                            sample.pumpBrand,
                            evaluation.verdict.displayNameCz,
                            diagnostics.selectedPass.id,
                            durationMs,
                            sample.expected.liters,
                            sample.expected.totalPrice,
                            sample.expected.pricePerLiter,
                            parsed.liters,
                            parsed.totalPrice,
                            parsed.pricePerLiter
                        )
                    )

                    evaluationPairs.add(sample to parsed)
                    capturedOutputs.add(
                        CapturedOcrOutput(
                            sampleId = sample.id,
                            rawOcrText = rawText,
                            baselineParsed = parsed,
                            errorCategory = initialErrorCategory,
                            notes = sample.notes
                        )
                    )
                    reportSamples.put(
                        buildSampleReportJson(
                            sample = sample,
                            rawOcrText = rawText,
                            evaluation = evaluation,
                            errorCategory = initialErrorCategory,
                            selectedPass = diagnostics.selectedPass,
                            durationMs = durationMs
                        )
                    )
                }
            }
        } finally {
            imageProcessor.close()
        }

        val summary = evaluator.evaluateDataset(evaluationPairs)
        Log.i(TAG, summary.formatSummaryReport(manifest.version))

        val measuredAt = ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        val deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL} (API ${Build.VERSION.SDK_INT})"

        val outputDir = File(externalFilesDir, "ocr-benchmark").apply { mkdirs() }
        val outputsFile = File(outputDir, "baseline-$datasetVersion-outputs.json")
        val reportFile = File(outputDir, "baseline-$datasetVersion-report.json")

        val capturedDataset = CapturedOcrDataset(
            datasetVersion = manifest.version,
            measuredAt = measuredAt,
            commitHash = commitHash,
            device = deviceLabel,
            outputs = capturedOutputs
        )
        outputsFile.writeText(
            OcrDatasetLoader.serializeCapturedOutputs(capturedDataset),
            Charsets.UTF_8
        )

        val reportJson = buildFullReportJson(
            datasetVersion = manifest.version,
            measuredAt = measuredAt,
            commitHash = commitHash,
            device = deviceLabel,
            summary = summary,
            samplesArray = reportSamples
        )
        reportFile.writeText(reportJson.toString(2), Charsets.UTF_8)

        assertEquals(manifest.imageCount, summary.totalSamples)
        assertTrue("Expected outputs file to exist and be non-empty", outputsFile.isFile && outputsFile.length() > 0)
        assertTrue("Expected report file to exist and be non-empty", reportFile.isFile && reportFile.length() > 0)
    }

    private fun decodeOrientedBitmap(imageFile: File): Bitmap {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = requireNotNull(
            BitmapFactory.decodeFile(imageFile.absolutePath, options)
        ) {
            "Failed to decode bitmap: ${imageFile.absolutePath}"
        }

        val orientation = ExifInterface(imageFile.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return decoded
        }

        val transformed = Bitmap.createBitmap(
            decoded,
            0,
            0,
            decoded.width,
            decoded.height,
            matrix,
            true
        )
        if (transformed != decoded) {
            decoded.recycle()
        }
        return transformed
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte ->
            String.format(Locale.ROOT, "%02x", byte)
        }
    }

    private fun buildSampleReportJson(
        sample: OcrDatasetSample,
        rawOcrText: String,
        evaluation: SampleEvaluation,
        errorCategory: OcrErrorCategory,
        selectedPass: OcrPreprocessPass,
        durationMs: Long
    ): JSONObject {
        val expectedObj = JSONObject().apply {
            put("liters", sample.expected.liters ?: JSONObject.NULL)
            put("totalPrice", sample.expected.totalPrice ?: JSONObject.NULL)
            put("pricePerLiter", sample.expected.pricePerLiter ?: JSONObject.NULL)
        }
        val actualObj = JSONObject().apply {
            put("liters", evaluation.actual.liters ?: JSONObject.NULL)
            put("totalPrice", evaluation.actual.totalPrice ?: JSONObject.NULL)
            put("pricePerLiter", evaluation.actual.pricePerLiter ?: JSONObject.NULL)
        }
        return JSONObject().apply {
            put("id", sample.id)
            put("fileName", sample.fileName)
            put("pumpBrand", sample.pumpBrand)
            put("lightingCondition", sample.lightingCondition)
            put("cropMode", sample.crop.mode.name)
            put("expected", expectedObj)
            put("rawOcrText", rawOcrText)
            put("actual", actualObj)
            put("litersStatus", evaluation.litersStatus.name)
            put("totalPriceStatus", evaluation.totalPriceStatus.name)
            put("pricePerLiterStatus", evaluation.pricePerLiterStatus.name)
            put("verdict", evaluation.verdict.name)
            put("verdictCz", evaluation.verdict.displayNameCz)
            put("errorCategory", errorCategory.name)
            put("selectedPass", selectedPass.id)
            put("durationMs", durationMs)
        }
    }

    private fun buildFullReportJson(
        datasetVersion: String,
        measuredAt: String,
        commitHash: String,
        device: String,
        summary: BenchmarkSummary,
        samplesArray: JSONArray
    ): JSONObject {
        val summaryObj = JSONObject().apply {
            put("totalSamples", summary.totalSamples)
            put("successCount", summary.successCount)
            put("partialSuccessCount", summary.partialSuccessCount)
            put("failureCount", summary.failureCount)
            put("successRate", summary.successRate)
            put("partialSuccessRate", summary.partialSuccessRate)
            put("failureRate", summary.failureRate)
            put("litersAccuracy", accuracyJson(summary.litersAccuracy))
            put("totalPriceAccuracy", accuracyJson(summary.totalPriceAccuracy))
            put("pricePerLiterAccuracy", accuracyJson(summary.pricePerLiterAccuracy))
        }
        return JSONObject().apply {
            put("datasetVersion", datasetVersion)
            put("measuredAt", measuredAt)
            put("commitHash", commitHash)
            put("device", device)
            put("summary", summaryObj)
            put("samples", samplesArray)
        }
    }

    private fun accuracyJson(accuracy: FieldAccuracy): JSONObject = JSONObject().apply {
        put("matched", accuracy.matched)
        put("applicable", accuracy.applicable)
        put("percentage", accuracy.percentage)
    }

    private companion object {
        const val TAG = "OcrBenchmark"
    }
}

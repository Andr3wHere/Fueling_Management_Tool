package cz.ddt.fuelingmanagementtool.feature.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PumpOcrDatasetV1Test {

    private val parser = PumpOcrParser()
    private val evaluator = OcrBenchmarkEvaluator()

    @Test
    fun `v1 baseline outputs cover every sample in manifest with classified error categories`() {
        val manifest = OcrDatasetLoader.loadManifestFromClasspath(OcrDatasetLoader.V1_MANIFEST_RESOURCE)
        val captured = OcrDatasetLoader.loadCapturedOutputsFromClasspath(V1_BASELINE_OUTPUTS_RESOURCE)

        assertEquals(manifest.version, captured.datasetVersion)
        assertEquals(manifest.samples.map { it.id }, captured.outputs.map { it.sampleId })

        for (output in captured.outputs) {
            assertNotNull(
                "Missing errorCategory for ${output.sampleId}",
                output.errorCategory
            )
            assertNotEquals(
                "Sample ${output.sampleId} still has UNCLASSIFIED errorCategory",
                OcrErrorCategory.UNCLASSIFIED,
                output.errorCategory
            )
        }
    }

    @Test
    fun `PumpOcrParser meets or exceeds v1 baseline accuracy without regressions`() {
        val manifest = OcrDatasetLoader.loadManifestFromClasspath(OcrDatasetLoader.V1_MANIFEST_RESOURCE)
        val captured = OcrDatasetLoader.loadCapturedOutputsFromClasspath(V1_BASELINE_OUTPUTS_RESOURCE)
        val outputsById = captured.outputs.associateBy { it.sampleId }

        val currentPairs = manifest.samples.map { sample ->
            val capturedOutput = requireNotNull(outputsById[sample.id]) {
                "Missing captured output for ${sample.id}"
            }
            sample to parser.parse(capturedOutput.rawOcrText)
        }

        val summary = evaluator.evaluateDataset(currentPairs)
        println(summary.formatSummaryReport(manifest.version))

        val currentEvalsById = summary.sampleEvaluations.associateBy { it.sampleId }

        for (sample in manifest.samples) {
            val capturedOutput = outputsById.getValue(sample.id)
            val baselineResult = requireNotNull(capturedOutput.baselineParsed) {
                "Missing baselineParsed for ${sample.id}"
            }
            val baselineEval = evaluator.evaluateSample(
                sampleId = sample.id,
                expected = sample.expected,
                actual = baselineResult
            )
            val currentEval = currentEvalsById.getValue(sample.id)

            if (baselineEval.verdict == OcrEvaluationVerdict.SUCCESS) {
                assertEquals(
                    "Regression on baseline SUCCESS sample ${sample.id}",
                    OcrEvaluationVerdict.SUCCESS,
                    currentEval.verdict
                )
            }
            if (baselineEval.litersStatus == FieldMatchStatus.MATCH) {
                assertEquals(
                    "Regression on liters for ${sample.id}",
                    FieldMatchStatus.MATCH,
                    currentEval.litersStatus
                )
            }
            if (baselineEval.totalPriceStatus == FieldMatchStatus.MATCH) {
                assertEquals(
                    "Regression on totalPrice for ${sample.id}",
                    FieldMatchStatus.MATCH,
                    currentEval.totalPriceStatus
                )
            }
            if (baselineEval.pricePerLiterStatus == FieldMatchStatus.MATCH) {
                assertEquals(
                    "Regression on pricePerLiter for ${sample.id}",
                    FieldMatchStatus.MATCH,
                    currentEval.pricePerLiterStatus
                )
            }
        }

        assertTrue(
            "Expected at least $BASELINE_SUCCESS_FLOOR SUCCESS samples, got ${summary.successCount}",
            summary.successCount >= BASELINE_SUCCESS_FLOOR
        )
        assertTrue(
            "Expected at least $BASELINE_LITERS_FLOOR matched liters fields, got ${summary.litersAccuracy.matched}",
            summary.litersAccuracy.matched >= BASELINE_LITERS_FLOOR
        )
        assertTrue(
            "Expected at least $BASELINE_TOTAL_PRICE_FLOOR matched totalPrice fields, got ${summary.totalPriceAccuracy.matched}",
            summary.totalPriceAccuracy.matched >= BASELINE_TOTAL_PRICE_FLOOR
        )
        assertTrue(
            "Expected at least $BASELINE_UNIT_PRICE_FLOOR matched pricePerLiter fields, got ${summary.pricePerLiterAccuracy.matched}",
            summary.pricePerLiterAccuracy.matched >= BASELINE_UNIT_PRICE_FLOOR
        )
    }

    private companion object {
        const val V1_BASELINE_OUTPUTS_RESOURCE = "ocr-dataset/v1/baseline-mlkit-outputs.json"
        const val BASELINE_SUCCESS_FLOOR = 8
        const val BASELINE_LITERS_FLOOR = 13
        const val BASELINE_TOTAL_PRICE_FLOOR = 11
        const val BASELINE_UNIT_PRICE_FLOOR = 15
    }
}

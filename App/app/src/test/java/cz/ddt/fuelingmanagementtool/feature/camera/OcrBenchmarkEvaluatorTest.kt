package cz.ddt.fuelingmanagementtool.feature.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrBenchmarkEvaluatorTest {

    private val evaluator = OcrBenchmarkEvaluator()

    @Test
    fun `evaluateSample returns SUCCESS when all present fields match within tolerance`() {
        val evaluation = evaluator.evaluateSample(
            sampleId = "v1_001",
            expected = ExpectedFuelValues(liters = 56.02, totalPrice = 2627.5, pricePerLiter = 46.90),
            actual = OcrFuelResult(liters = 56.02, totalPrice = 2627.5, pricePerLiter = 46.90)
        )

        assertEquals(OcrEvaluationVerdict.SUCCESS, evaluation.verdict)
        assertEquals(FieldMatchStatus.MATCH, evaluation.litersStatus)
        assertEquals(FieldMatchStatus.MATCH, evaluation.totalPriceStatus)
        assertEquals(FieldMatchStatus.MATCH, evaluation.pricePerLiterStatus)
        assertEquals(3, evaluation.applicableFieldCount)
        assertEquals(3, evaluation.matchedFieldCount)
    }

    @Test
    fun `evaluateSample returns PARTIAL_SUCCESS when some fields match and others are missing or wrong`() {
        val evaluation = evaluator.evaluateSample(
            sampleId = "v1_002",
            expected = ExpectedFuelValues(liters = 39.92, totalPrice = 1892.2, pricePerLiter = 47.40),
            actual = OcrFuelResult(liters = 39.92, totalPrice = null, pricePerLiter = 41.40)
        )

        assertEquals(OcrEvaluationVerdict.PARTIAL_SUCCESS, evaluation.verdict)
        assertEquals(FieldMatchStatus.MATCH, evaluation.litersStatus)
        assertEquals(FieldMatchStatus.MISSING, evaluation.totalPriceStatus)
        assertEquals(FieldMatchStatus.MISMATCH, evaluation.pricePerLiterStatus)
        assertEquals(3, evaluation.applicableFieldCount)
        assertEquals(1, evaluation.matchedFieldCount)
    }

    @Test
    fun `evaluateSample returns FAILURE when output is empty or all fields are wrong`() {
        val emptyEval = evaluator.evaluateSample(
            sampleId = "v1_003",
            expected = ExpectedFuelValues(liters = 45.27, totalPrice = 2136.7, pricePerLiter = 47.20),
            actual = OcrFuelResult()
        )
        assertEquals(OcrEvaluationVerdict.FAILURE, emptyEval.verdict)
        assertEquals(0, emptyEval.matchedFieldCount)

        val wrongEval = evaluator.evaluateSample(
            sampleId = "v1_004",
            expected = ExpectedFuelValues(liters = 14.88, totalPrice = 500.0, pricePerLiter = 33.60),
            actual = OcrFuelResult(liters = 14.00, totalPrice = 505.0, pricePerLiter = 36.00)
        )
        assertEquals(OcrEvaluationVerdict.FAILURE, wrongEval.verdict)
        assertEquals(0, wrongEval.matchedFieldCount)
    }

    @Test
    fun `evaluateSample ignores derived pricePerLiter when unit price is not present on display`() {
        val evaluation = evaluator.evaluateSample(
            sampleId = "v1_custom",
            expected = ExpectedFuelValues(liters = 45.27, totalPrice = 2136.0, pricePerLiter = null),
            actual = OcrFuelResult(liters = 45.27, totalPrice = 2136.0, pricePerLiter = 47.18)
        )

        assertEquals(OcrEvaluationVerdict.SUCCESS, evaluation.verdict)
        assertEquals(FieldMatchStatus.NOT_APPLICABLE, evaluation.pricePerLiterStatus)
        assertEquals(2, evaluation.applicableFieldCount)
        assertEquals(2, evaluation.matchedFieldCount)
    }

    @Test
    fun `evaluateSample respects tolerance boundary`() {
        val withinTolerance = evaluator.evaluateSample(
            sampleId = "v1_tol_ok",
            expected = ExpectedFuelValues(liters = 10.00, totalPrice = 400.0, pricePerLiter = 40.00),
            actual = OcrFuelResult(liters = 10.004, totalPrice = 400.0, pricePerLiter = 40.00)
        )
        assertEquals(FieldMatchStatus.MATCH, withinTolerance.litersStatus)
        assertEquals(OcrEvaluationVerdict.SUCCESS, withinTolerance.verdict)

        val outsideTolerance = evaluator.evaluateSample(
            sampleId = "v1_tol_fail",
            expected = ExpectedFuelValues(liters = 10.00, totalPrice = 400.0, pricePerLiter = 40.00),
            actual = OcrFuelResult(liters = 10.006, totalPrice = 400.0, pricePerLiter = 40.00)
        )
        assertEquals(FieldMatchStatus.MISMATCH, outsideTolerance.litersStatus)
        assertEquals(OcrEvaluationVerdict.PARTIAL_SUCCESS, outsideTolerance.verdict)
    }

    @Test
    fun `evaluateDataset aggregates counts, percentages, and per-field accuracy correctly`() {
        val samples = listOf(
            sample("s1", 10.0, 400.0, 40.0) to OcrFuelResult(10.0, 400.0, 40.0),
            sample("s2", 20.0, 800.0, 40.0) to OcrFuelResult(20.0, null, 40.0),
            sample("s3", 30.0, 1200.0, null) to OcrFuelResult(30.0, 1200.0, 40.0),
            sample("s4", 15.0, 600.0, 40.0) to OcrFuelResult()
        )

        val summary = evaluator.evaluateDataset(samples)

        assertEquals(4, summary.totalSamples)
        assertEquals(2, summary.successCount)
        assertEquals(1, summary.partialSuccessCount)
        assertEquals(1, summary.failureCount)

        assertEquals(50.0, summary.successRate, 0.001)
        assertEquals(25.0, summary.partialSuccessRate, 0.001)
        assertEquals(25.0, summary.failureRate, 0.001)

        assertEquals(FieldAccuracy(matched = 3, applicable = 4), summary.litersAccuracy)
        assertEquals(FieldAccuracy(matched = 2, applicable = 4), summary.totalPriceAccuracy)
        assertEquals(FieldAccuracy(matched = 2, applicable = 3), summary.pricePerLiterAccuracy)
        assertEquals(75.0, summary.litersAccuracy.percentage, 0.001)
        assertEquals(50.0, summary.totalPriceAccuracy.percentage, 0.001)
        assertEquals(66.666, summary.pricePerLiterAccuracy.percentage, 0.01)

        val report = summary.formatSummaryReport("v1")
        assertTrue(report.contains("OCR Benchmark Summary (v1) - Total samples: 4"))
        assertTrue(report.contains("Úspěch: 2/4 (50,0%)"))
        assertTrue(report.contains("Částečný úspěch: 1/4 (25,0%)"))
        assertTrue(report.contains("Neúspěch: 1/4 (25,0%)"))
        assertTrue(report.contains("Jednotková cena (Kč/L): 2/3 (66,7%)"))
    }

    private fun sample(
        id: String,
        liters: Double?,
        totalPrice: Double?,
        pricePerLiter: Double?
    ) = OcrDatasetSample(
        id = id,
        fileName = "$id.jpg",
        sourceFile = "Test/$id.jpg",
        fileSizeBytes = 1000L,
        width = 1000,
        height = 1000,
        exifOrientation = 1,
        sha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
        pumpBrand = "TATSUNO",
        lightingCondition = "DAYLIGHT",
        tags = emptyList(),
        crop = CropConfig(mode = CropMode.FULL_IMAGE),
        expected = ExpectedFuelValues(
            liters = liters,
            totalPrice = totalPrice,
            pricePerLiter = pricePerLiter
        ),
        notes = ""
    )
}

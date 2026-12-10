package cz.ddt.fuelingmanagementtool.feature.camera

import java.util.Locale
import kotlin.math.abs

private val CZECH_LOCALE: Locale = Locale.forLanguageTag("cs-CZ")

enum class OcrEvaluationVerdict(val displayNameCz: String) {
    SUCCESS("Úspěch"),
    PARTIAL_SUCCESS("Částečný úspěch"),
    FAILURE("Neúspěch")
}

enum class OcrErrorCategory(val displayNameCz: String) {
    NONE("Bez chyby"),
    CROP_CUTOFF("Ořez uřízl displej"),
    MLKIT_EMPTY("ML Kit prázdný výstup"),
    MLKIT_CHAR_CONFUSION("Záměna / ztráta 7-segmentových číslic v ML Kitu"),
    MLKIT_MISSING_DECIMAL("Chybějící desetinná tečka/čárka v ML Kitu"),
    MLKIT_MISSING_UNIT("Chybějící jednotka (Kč/L) v ML Kitu"),
    PARSER_REGEX_MISS("Parser nerozpoznal formát textu / jednotek"),
    PARSER_DECIMAL_OR_MATH("Chybné určení desetinné čárky nebo kombinace v parseru"),
    PARSER_NOISE_COLLISION("Kolize s okolním textem / šumem"),
    UNCLASSIFIED("Neklasifikováno")
}

enum class FieldMatchStatus {
    MATCH,
    MISMATCH,
    MISSING,
    NOT_APPLICABLE
}

data class SampleEvaluation(
    val sampleId: String,
    val expected: ExpectedFuelValues,
    val actual: OcrFuelResult,
    val litersStatus: FieldMatchStatus,
    val totalPriceStatus: FieldMatchStatus,
    val pricePerLiterStatus: FieldMatchStatus,
    val verdict: OcrEvaluationVerdict
) {
    val applicableFieldCount: Int
        get() = listOf(litersStatus, totalPriceStatus, pricePerLiterStatus)
            .count { it != FieldMatchStatus.NOT_APPLICABLE }

    val matchedFieldCount: Int
        get() = listOf(litersStatus, totalPriceStatus, pricePerLiterStatus)
            .count { it == FieldMatchStatus.MATCH }
}

data class FieldAccuracy(
    val matched: Int,
    val applicable: Int
) {
    val percentage: Double
        get() = if (applicable == 0) 0.0 else (matched * 100.0) / applicable
}

data class BenchmarkSummary(
    val totalSamples: Int,
    val successCount: Int,
    val partialSuccessCount: Int,
    val failureCount: Int,
    val litersAccuracy: FieldAccuracy,
    val totalPriceAccuracy: FieldAccuracy,
    val pricePerLiterAccuracy: FieldAccuracy,
    val sampleEvaluations: List<SampleEvaluation>
) {
    val successRate: Double
        get() = if (totalSamples == 0) 0.0 else (successCount * 100.0) / totalSamples

    val partialSuccessRate: Double
        get() = if (totalSamples == 0) 0.0 else (partialSuccessCount * 100.0) / totalSamples

    val failureRate: Double
        get() = if (totalSamples == 0) 0.0 else (failureCount * 100.0) / totalSamples

    fun formatSummaryReport(datasetVersion: String): String = buildString {
        appendLine("OCR Benchmark Summary ($datasetVersion) - Total samples: $totalSamples")
        appendLine(
            String.format(
                CZECH_LOCALE,
                "  Úspěch: %d/%d (%.1f%%)",
                successCount,
                totalSamples,
                successRate
            )
        )
        appendLine(
            String.format(
                CZECH_LOCALE,
                "  Částečný úspěch: %d/%d (%.1f%%)",
                partialSuccessCount,
                totalSamples,
                partialSuccessRate
            )
        )
        appendLine(
            String.format(
                CZECH_LOCALE,
                "  Neúspěch: %d/%d (%.1f%%)",
                failureCount,
                totalSamples,
                failureRate
            )
        )
        appendLine(
            String.format(
                CZECH_LOCALE,
                "  Objem (L): %d/%d (%.1f%%)",
                litersAccuracy.matched,
                litersAccuracy.applicable,
                litersAccuracy.percentage
            )
        )
        appendLine(
            String.format(
                CZECH_LOCALE,
                "  Celková cena (Kč): %d/%d (%.1f%%)",
                totalPriceAccuracy.matched,
                totalPriceAccuracy.applicable,
                totalPriceAccuracy.percentage
            )
        )
        append(
            String.format(
                CZECH_LOCALE,
                "  Jednotková cena (Kč/L): %d/%d (%.1f%%)",
                pricePerLiterAccuracy.matched,
                pricePerLiterAccuracy.applicable,
                pricePerLiterAccuracy.percentage
            )
        )
    }
}

class OcrBenchmarkEvaluator(
    private val tolerance: Double = DEFAULT_TOLERANCE
) {
    companion object {
        const val DEFAULT_TOLERANCE = 0.005
    }

    fun evaluateSample(
        sampleId: String,
        expected: ExpectedFuelValues,
        actual: OcrFuelResult
    ): SampleEvaluation {
        val litersStatus = evaluateField(expected.liters, actual.liters)
        val totalPriceStatus = evaluateField(expected.totalPrice, actual.totalPrice)
        val pricePerLiterStatus = evaluateField(expected.pricePerLiter, actual.pricePerLiter)

        val statuses = listOf(litersStatus, totalPriceStatus, pricePerLiterStatus)
        val applicableCount = statuses.count { it != FieldMatchStatus.NOT_APPLICABLE }
        require(applicableCount > 0) {
            "Sample '$sampleId' has no applicable expected fields to evaluate"
        }

        val matchedCount = statuses.count { it == FieldMatchStatus.MATCH }
        val verdict = when {
            matchedCount == applicableCount -> OcrEvaluationVerdict.SUCCESS
            matchedCount > 0 -> OcrEvaluationVerdict.PARTIAL_SUCCESS
            else -> OcrEvaluationVerdict.FAILURE
        }

        return SampleEvaluation(
            sampleId = sampleId,
            expected = expected,
            actual = actual,
            litersStatus = litersStatus,
            totalPriceStatus = totalPriceStatus,
            pricePerLiterStatus = pricePerLiterStatus,
            verdict = verdict
        )
    }

    fun evaluateDataset(
        results: List<Pair<OcrDatasetSample, OcrFuelResult>>
    ): BenchmarkSummary {
        val evaluations = results.map { (sample, actual) ->
            evaluateSample(
                sampleId = sample.id,
                expected = sample.expected,
                actual = actual
            )
        }

        val successCount = evaluations.count { it.verdict == OcrEvaluationVerdict.SUCCESS }
        val partialSuccessCount = evaluations.count { it.verdict == OcrEvaluationVerdict.PARTIAL_SUCCESS }
        val failureCount = evaluations.count { it.verdict == OcrEvaluationVerdict.FAILURE }

        return BenchmarkSummary(
            totalSamples = evaluations.size,
            successCount = successCount,
            partialSuccessCount = partialSuccessCount,
            failureCount = failureCount,
            litersAccuracy = computeFieldAccuracy(evaluations) { it.litersStatus },
            totalPriceAccuracy = computeFieldAccuracy(evaluations) { it.totalPriceStatus },
            pricePerLiterAccuracy = computeFieldAccuracy(evaluations) { it.pricePerLiterStatus },
            sampleEvaluations = evaluations
        )
    }

    private fun evaluateField(expected: Double?, actual: Double?): FieldMatchStatus = when {
        expected == null -> FieldMatchStatus.NOT_APPLICABLE
        actual == null -> FieldMatchStatus.MISSING
        abs(actual - expected) <= tolerance -> FieldMatchStatus.MATCH
        else -> FieldMatchStatus.MISMATCH
    }

    private fun computeFieldAccuracy(
        evaluations: List<SampleEvaluation>,
        selector: (SampleEvaluation) -> FieldMatchStatus
    ): FieldAccuracy {
        val applicable = evaluations.count { selector(it) != FieldMatchStatus.NOT_APPLICABLE }
        val matched = evaluations.count { selector(it) == FieldMatchStatus.MATCH }
        return FieldAccuracy(matched = matched, applicable = applicable)
    }
}

package cz.ddt.fuelingmanagementtool.feature.camera

import kotlin.math.abs

data class OcrFuelResult(
    val liters: Double? = null,
    val totalPrice: Double? = null,
    val pricePerLiter: Double? = null
)

enum class OcrParseConfidence {
    VERIFIED_THREE_FIELDS,
    VERIFIED_UNITLESS_FALLBACK,
    DERIVED_TWO_FIELDS,
    PARTIAL_OR_UNVERIFIED
}

data class OcrParseOutcome(
    val result: OcrFuelResult,
    val confidence: OcrParseConfidence
)

class PumpOcrParser {

    companion object {
        private const val RELATIVE_ERROR_TIE_EPSILON = 1e-9
        private const val STRICT_RELATIVE_ERROR = 0.02
        private const val RELAXED_RELATIVE_ERROR = 0.05
        private const val EARLY_EXIT_RELATIVE_ERROR = 0.002
        private const val EARLY_EXIT_ABSOLUTE_ERROR = 0.5
        private const val MAX_AMBIGUOUS_CHARS_PER_TOKEN = 2
        private const val MAX_VARIANTS_PER_TOKEN = 8

        private val LITERS_RANGE = 0.5..1500.0
        private val TOTAL_PRICE_RANGE = 10.0..100000.0
        private val UNIT_PRICE_RANGE = 15.0..99.9
        private val TYPICAL_CZ_UNIT_PRICE_RANGE = 25.0..65.0

        private const val OCR_CHAR_CLASS = """\dIl|{ODQ${'$'}SZbBtTHAyE"""
        private const val OCR_TOKEN =
            """[$OCR_CHAR_CLASS]+(?:[.,\s]+[$OCR_CHAR_CLASS]+)*"""

        private val MMQ_HEADER_REGEX = Regex("""\bMM[QGO]\b""", RegexOption.IGNORE_CASE)
        private val MMQ_INLINE_REGEX = Regex("""\bMM[QGO]\b(?:\s*[25]\s*[lL]\b)?""", RegexOption.IGNORE_CASE)
        private val MMQ_HAS_INLINE_VOLUME_REGEX = Regex("""[25]\s*[lL]\b""", RegexOption.IGNORE_CASE)
        private val LEADING_MMQ_VOLUME_REGEX = Regex(
            """^\s*[25]\s*[lL](?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ])\s*""",
            RegexOption.IGNORE_CASE
        )

        private val NOISE_PATTERNS = listOf(
            Regex(
                """\b(?:A?\s*TATSUNO|TOKHEIM|WAYNE\w*|GILBARCO|SCHEIDT|BACHMANN|ADAST|HEFA|(?:SC)?H[LI]UMBERGER|VEEDER[-\s]*ROOT|NESTERI(?:\s*1800)?|TSG|ORLEN|EFECTA|DIESEL(?:TIR)?|TIR)\b""",
                RegexOption.IGNORE_CASE
            ),
            MMQ_INLINE_REGEX,
            Regex("""\bMIN\.?\s*ODB[EĚ]R\b.*""", RegexOption.IGNORE_CASE),
            Regex("""\bMINIMUM\s*\d+\s*[lL](?:\s*/\s*\d+\s*[lL])?\b.*""", RegexOption.IGNORE_CASE),
            Regex("""\b(?:MIN|MAX)\.?\s*PR[UŮ]TOK\b.*""", RegexOption.IGNORE_CASE),
            Regex("""\bNEJMEN[SŠ][IÍ]\s*ODM[EĚĒ]R.*""", RegexOption.IGNORE_CASE),
            Regex("""\b(?:DN|PN)\s*\d+.*""", RegexOption.IGNORE_CASE),
            Regex("""\bPRO\s+KAPALN[AÁ]\s+PALIVA\b.*""", RegexOption.IGNORE_CASE),
            Regex("""\bV\s*min\s*:?.*""", RegexOption.IGNORE_CASE),
            Regex("""\bINSTRUMENTOINTI\b.*""", RegexOption.IGNORE_CASE)
        )

        private val CURRENCY_LINE_REGEX = Regex(
            """^(\s*(?:(?:[Cc][Ee][Ll][Kk][Ee][Mm]|[Cc][Ee][Nn][Aa])\s+)?)([\dIl]+(?:[.,\s]+[\dIl]+)*\s*)((?:(?:[Kk][čcČCeëEo]|KčH|[Cc][Zz][Kk]|K)(?:\s*(?:[/|\\1Il]\s*(?:[Ll][Ii][Tt][Rr][ůúu]?|[lLe1I])|[Ll][Ii][Tt][Rr][ůúu]?|[lL]))?|[Kk][I1][Ll])\s*)$"""
        )

        private val PRICE_PER_LITER_REGEX = Regex(
            """(?:cena\s+)?(?<![$OCR_CHAR_CLASS])(\d+(?:[.,\s]+\d+)*)\s*(?:(?:K[čcČCeëE]|CZK)\s*[/|\\]\s*(?:litr[ůúu]?|[lLe1I])|(?:(?:K[čcČCeëE]|CZK)\s*(?:[1Il]\s*(?:litr[ůúu]?|[lLe1I])|litr[ůúu]?|[lL])|K[I1]L)(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ]))""",
            RegexOption.IGNORE_CASE
        )

        private val TOTAL_PRICE_REGEX = Regex(
            """(?:celkem\s+|cena\s+)?(?<![$OCR_CHAR_CLASS])(\d+(?:[.,\s]+\d+)*)\s*(?:celkem\s+)?(?:KčH|K[čcČCeëEo]|CZK|K)(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ/\\])""",
            RegexOption.IGNORE_CASE
        )

        private val LITERS_REGEX = Regex(
            """(?:(?:v[ýy]dej|objem)\s+)?(?<![$OCR_CHAR_CLASS])(\d+(?:[.,\s]+\d+)*)\s*(?:litr[ůúuoi]?|litre|litřo|litřr|litf[ůúu]?|litya|itrd|[lL])(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ/])|(?:v[ýy]dej|objem)\s+(?<![$OCR_CHAR_CLASS])(\d+(?:[.,\s]+\d+)*)\s*e(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ/])|(?<![$OCR_CHAR_CLASS])(\d+(?:[.,\s]+\d+)*)\s+(?:v[ýy]dej|objem)(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ])""",
            RegexOption.IGNORE_CASE
        )

        private val UNIT_PRICE_LABEL_REGEX = Regex(
            """^\s*(?:CENA\s*/\s*LITR(?:\s*K[čcČCeëE])?|CENA\s+ZA(?:\s*1\s*[lLe1])?)\s*$""",
            RegexOption.IGNORE_CASE
        )

        private val UNIT_PRICE_QUALIFIER_LINE_REGEX = Regex(
            """^\s*(?:1\s*[lLe1]|K[čcČCeëE](?:\s*/\s*(?:litr[ůúu]?|[lLe]))?)\s*$""",
            RegexOption.IGNORE_CASE
        )

        private val TOTAL_LABEL_REGEX = Regex(
            """^\s*CELKEM(?:\s*K[čcČCeëE])?\s*$""",
            RegexOption.IGNORE_CASE
        )

        private val LITERS_LABEL_REGEX = Regex(
            """^\s*(?:V[ÝY]DEJ|OBJEM)(?:\s*(?:litr[ůúu]?|[lLe]))?\s*$""",
            RegexOption.IGNORE_CASE
        )

        private val PREFIX_CURRENCY_NUMBER_REGEX = Regex(
            """^\s*(?:K[čcČCeëE]|CZK)\s*(\d+(?:[.,\s]+\d+)*)(\s+CENA\s+ZA.*)?\s*$""",
            RegexOption.IGNORE_CASE
        )

        private val CENA_ZA_LINE_REGEX = Regex(
            """^\s*CENA\s+ZA\b.*""",
            RegexOption.IGNORE_CASE
        )

        private val STANDALONE_NUMBER_REGEX = Regex(
            """^\s*(\d+(?:[.,\s]+\d+)*)\s*$"""
        )

        private val STANDALONE_CURRENCY_REGEX = Regex(
            """^\s*(?:KčH|K[čcČCeëEo]|CZK|K)\s*$""",
            RegexOption.IGNORE_CASE
        )

        // Case-sensitive numeric token regexes (only labels/units use inline (?i:...))
        private val OCR_PRICE_PER_LITER_REGEX = Regex(
            """(?:(?i:cena)\s+)?(?<![$OCR_CHAR_CLASS])($OCR_TOKEN)\s*(?:(?:(?i:K)[čcČCeëE]|(?i:CZK))\s*[/|\\]\s*(?:(?i:litr)[ůúu]?|[lLe1I])|(?:(?:(?i:K)[čcČCeëE]|(?i:CZK))\s*(?:[1Il]\s*(?:(?i:litr)[ůúu]?|[lLe1I])|(?i:litr)[ůúu]?|[lL])|(?i:K)[I1](?i:L))(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ]))"""
        )

        private val OCR_TOTAL_PRICE_REGEX = Regex(
            """(?:(?i:celkem|cena)\s+)?(?<![$OCR_CHAR_CLASS])($OCR_TOKEN)\s*(?:(?i:celkem)\s+)?(?:(?i:K)[čcČC][Hh]|(?i:K)[čcČCeëEo]|(?i:CZK)|(?i:K))(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ/\\])"""
        )

        private val OCR_LITERS_REGEX = Regex(
            """(?:(?:(?i:v)[ýyÝY](?i:dej)|(?i:objem))\s+)?(?<![$OCR_CHAR_CLASS])($OCR_TOKEN)\s*(?:(?i:litr)[ůúuoi]?|(?i:litre)|(?i:lit)[řrŘR][oOrR]|(?i:litf)[ůúu]?|(?i:litya)|(?i:itrd)|[lL])(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ/])|(?:(?i:v)[ýyÝY](?i:dej)|(?i:objem))\s+(?<![$OCR_CHAR_CLASS])($OCR_TOKEN)\s*[eE](?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ/])|(?<![$OCR_CHAR_CLASS])($OCR_TOKEN)\s+(?:(?i:v)[ýyÝY](?i:dej)|(?i:objem))(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ])"""
        )

        private val OCR_PREFIX_CURRENCY_NUMBER_REGEX = Regex(
            """^\s*(?:(?i:K)[čcČCeëE]|(?i:CZK))\s*($OCR_TOKEN)(\s+(?i:CENA)\s+(?i:ZA).*)?\s*$"""
        )

        private val UNITLESS_OCR_NUMBER_REGEX = Regex(
            """^\s*($OCR_TOKEN)\s*$"""
        )
    }

    private enum class CandidateSource(val penalty: Int) {
        EXPLICIT_EXACT(0),
        EXPLICIT_NORMALIZED(1),
        LABEL_MULTILINE(2),
        UNITLESS_FALLBACK(3)
    }

    private data class RawCandidate(
        val raw: String,
        val source: CandidateSource,
        val lineIndex: Int
    )

    private data class NumericCandidate(
        val value: Double,
        val source: CandidateSource,
        val lineIndex: Int,
        val priorityIndex: Int
    )

    private data class TripletScore(
        val isStrict: Boolean,
        val sourcePenaltySum: Int,
        val relError: Double,
        val typicalUnitPenalty: Int,
        val prioritySum: Int
    )

    fun parse(rawText: String): OcrFuelResult =
        parseWithConfidence(rawText).result

    fun parseWithConfidence(rawText: String): OcrParseOutcome {
        if (rawText.isBlank()) {
            return OcrParseOutcome(
                result = OcrFuelResult(),
                confidence = OcrParseConfidence.PARTIAL_OR_UNVERIFIED
            )
        }

        val cleanedLines = filterNoiseLines(rawText.lines())

        val rawTotalCandidates = mutableListOf<RawCandidate>()
        var rawLitersCandidates = mutableListOf<RawCandidate>()
        val rawUnitPriceCandidates = mutableListOf<RawCandidate>()
        val unitlessCandidates = mutableListOf<RawCandidate>()
        val consumedIndices = mutableSetOf<Int>()

        for (i in cleanedLines.indices) {
            if (i in consumedIndices) continue

            val trimmed = cleanedLines[i].trim()
            if (trimmed.isEmpty()) continue

            if (UNIT_PRICE_LABEL_REGEX.matches(trimmed)) {
                var valueIndex = i + 1
                if (valueIndex < cleanedLines.size &&
                    UNIT_PRICE_QUALIFIER_LINE_REGEX.matches(cleanedLines[valueIndex].trim())
                ) {
                    consumedIndices.add(valueIndex)
                    valueIndex++
                }
                val numberMatch = cleanedLines.getOrNull(valueIndex)?.trim()?.let {
                    STANDALONE_NUMBER_REGEX.matchEntire(it)
                }
                if (numberMatch != null) {
                    rawUnitPriceCandidates.add(
                        RawCandidate(
                            raw = numberMatch.groupValues[1],
                            source = CandidateSource.LABEL_MULTILINE,
                            lineIndex = valueIndex
                        )
                    )
                    consumedIndices.add(valueIndex)
                    val trailingLine = cleanedLines.getOrNull(valueIndex + 1)?.trim()
                    if (trailingLine != null && STANDALONE_CURRENCY_REGEX.matches(trailingLine)) {
                        consumedIndices.add(valueIndex + 1)
                    }
                    continue
                }
            }

            PREFIX_CURRENCY_NUMBER_REGEX.matchEntire(trimmed)?.let { match ->
                val inlineCenaZa = match.groupValues[2].isNotBlank()
                val nextLineCenaZa = cleanedLines.getOrNull(i + 1)?.trim()?.let {
                    CENA_ZA_LINE_REGEX.matches(it)
                } == true
                val candidate = RawCandidate(
                    raw = match.groupValues[1],
                    source = CandidateSource.LABEL_MULTILINE,
                    lineIndex = i
                )
                if (inlineCenaZa || nextLineCenaZa) {
                    rawUnitPriceCandidates.add(candidate)
                } else {
                    rawTotalCandidates.add(candidate)
                }
                continue
            }

            OCR_PREFIX_CURRENCY_NUMBER_REGEX.matchEntire(trimmed)?.let { match ->
                val variants = expandSevenSegmentVariants(match.groupValues[1])
                if (variants.isNotEmpty()) {
                    val inlineCenaZa = match.groupValues[2].isNotBlank()
                    val nextLineCenaZa = cleanedLines.getOrNull(i + 1)?.trim()?.let {
                        CENA_ZA_LINE_REGEX.matches(it)
                    } == true
                    val target = if (inlineCenaZa || nextLineCenaZa) {
                        rawUnitPriceCandidates
                    } else {
                        rawTotalCandidates
                    }
                    for (variant in variants) {
                        target.add(
                            RawCandidate(
                                raw = variant,
                                source = CandidateSource.LABEL_MULTILINE,
                                lineIndex = i
                            )
                        )
                    }
                    continue
                }
            }

            if (TOTAL_LABEL_REGEX.matches(trimmed)) {
                val nextMatch = cleanedLines.getOrNull(i + 1)?.trim()?.let {
                    STANDALONE_NUMBER_REGEX.matchEntire(it)
                }
                if (nextMatch != null) {
                    rawTotalCandidates.add(
                        RawCandidate(
                            raw = nextMatch.groupValues[1],
                            source = CandidateSource.LABEL_MULTILINE,
                            lineIndex = i + 1
                        )
                    )
                    consumedIndices.add(i + 1)
                    continue
                }
            }

            if (LITERS_LABEL_REGEX.matches(trimmed)) {
                val nextMatch = cleanedLines.getOrNull(i + 1)?.trim()?.let {
                    STANDALONE_NUMBER_REGEX.matchEntire(it)
                }
                if (nextMatch != null) {
                    rawLitersCandidates.add(
                        RawCandidate(
                            raw = nextMatch.groupValues[1],
                            source = CandidateSource.LABEL_MULTILINE,
                            lineIndex = i + 1
                        )
                    )
                    consumedIndices.add(i + 1)
                    continue
                }
            }

            var matchedExplicitOnLine = false
            var workingLine = normalizePriceOcrTypos(trimmed)

            workingLine = extractAndMask(PRICE_PER_LITER_REGEX, workingLine) { match ->
                matchedExplicitOnLine = true
                rawUnitPriceCandidates.add(
                    RawCandidate(
                        raw = match.groupValues[1],
                        source = CandidateSource.EXPLICIT_EXACT,
                        lineIndex = i
                    )
                )
            }

            workingLine = extractAndMask(TOTAL_PRICE_REGEX, workingLine) { match ->
                matchedExplicitOnLine = true
                rawTotalCandidates.add(
                    RawCandidate(
                        raw = match.groupValues[1],
                        source = CandidateSource.EXPLICIT_EXACT,
                        lineIndex = i
                    )
                )
            }

            workingLine = extractAndMask(LITERS_REGEX, workingLine) { match ->
                val number = match.groupValues[1].ifEmpty { match.groupValues[2] }.ifEmpty { match.groupValues[3] }
                if (number.isNotEmpty()) {
                    matchedExplicitOnLine = true
                    rawLitersCandidates.add(
                        RawCandidate(
                            raw = number,
                            source = CandidateSource.EXPLICIT_EXACT,
                            lineIndex = i
                        )
                    )
                }
            }

            workingLine = extractAndMask(OCR_PRICE_PER_LITER_REGEX, workingLine) { match ->
                val variants = expandSevenSegmentVariants(match.groupValues[1])
                if (variants.isNotEmpty()) {
                    matchedExplicitOnLine = true
                    for (variant in variants) {
                        rawUnitPriceCandidates.add(
                            RawCandidate(
                                raw = variant,
                                source = CandidateSource.EXPLICIT_NORMALIZED,
                                lineIndex = i
                            )
                        )
                    }
                }
            }

            workingLine = extractAndMask(OCR_TOTAL_PRICE_REGEX, workingLine) { match ->
                val variants = expandSevenSegmentVariants(match.groupValues[1])
                if (variants.isNotEmpty()) {
                    matchedExplicitOnLine = true
                    for (variant in variants) {
                        rawTotalCandidates.add(
                            RawCandidate(
                                raw = variant,
                                source = CandidateSource.EXPLICIT_NORMALIZED,
                                lineIndex = i
                            )
                        )
                    }
                }
            }

            extractAndMask(OCR_LITERS_REGEX, workingLine) { match ->
                val token = match.groupValues[1].ifEmpty { match.groupValues[2] }.ifEmpty { match.groupValues[3] }
                if (token.isNotEmpty()) {
                    val variants = expandSevenSegmentVariants(token, allowLeadingZeroDrop = true)
                    if (variants.isNotEmpty()) {
                        matchedExplicitOnLine = true
                        for (variant in variants) {
                            rawLitersCandidates.add(
                                RawCandidate(
                                    raw = variant,
                                    source = CandidateSource.EXPLICIT_NORMALIZED,
                                    lineIndex = i
                                )
                            )
                        }
                    }
                }
            }

            if (!matchedExplicitOnLine) {
                UNITLESS_OCR_NUMBER_REGEX.matchEntire(trimmed)?.let { match ->
                    val token = match.groupValues[1]
                    val digitCount = token.count { it.isDigit() }
                    val hasDecimalSeparator = token.contains('.') || token.contains(',')
                    if (digitCount >= 3 || (digitCount >= 2 && hasDecimalSeparator)) {
                        for (variant in expandSevenSegmentVariants(token)) {
                            unitlessCandidates.add(
                                RawCandidate(
                                    raw = variant,
                                    source = CandidateSource.UNITLESS_FALLBACK,
                                    lineIndex = i
                                )
                            )
                        }
                    }
                }
            }
        }

        if (rawLitersCandidates.size > 1) {
            rawLitersCandidates = rawLitersCandidates.filterNot {
                it.source != CandidateSource.UNITLESS_FALLBACK && it.raw.trim() == "5"
            }.toMutableList()
        }

        val explicitTotalOptions = expandCandidates(rawTotalCandidates, ::generateTotalPriceCandidates)
        val explicitLitersOptions = expandCandidates(rawLitersCandidates, ::generateLitersCandidates)
        val explicitUnitPriceOptions = expandCandidates(rawUnitPriceCandidates, ::generateUnitPriceCandidates)

        val unitlessTotalOptions = expandCandidates(unitlessCandidates, ::generateTotalPriceCandidates)
        val unitlessLitersOptions = expandCandidates(unitlessCandidates, ::generateLitersCandidates)
        val unitlessUnitPriceOptions = expandCandidates(unitlessCandidates, ::generateUnitPriceCandidates)

        return resolveBestCombination(
            explicitLiters = explicitLitersOptions,
            explicitTotals = explicitTotalOptions,
            explicitUnitPrices = explicitUnitPriceOptions,
            allLiters = explicitLitersOptions + unitlessLitersOptions,
            allTotals = explicitTotalOptions + unitlessTotalOptions,
            allUnitPrices = explicitUnitPriceOptions + unitlessUnitPriceOptions
        )
    }

    fun isHighConfidenceComplete(outcome: OcrParseOutcome): Boolean =
        outcome.confidence == OcrParseConfidence.VERIFIED_THREE_FIELDS &&
            isHighConfidenceComplete(outcome.result)

    fun isHighConfidenceComplete(result: OcrFuelResult): Boolean {
        val liters = result.liters ?: return false
        val total = result.totalPrice ?: return false
        val unit = result.pricePerLiter ?: return false
        if (liters !in LITERS_RANGE || total !in TOTAL_PRICE_RANGE || unit !in UNIT_PRICE_RANGE) {
            return false
        }
        val absError = abs(liters * unit - total)
        val relError = absError / maxOf(total, 1.0)
        return absError <= EARLY_EXIT_ABSOLUTE_ERROR && relError <= EARLY_EXIT_RELATIVE_ERROR
    }

    private fun expandCandidates(
        rawCandidates: List<RawCandidate>,
        generator: (String) -> List<Double>
    ): List<NumericCandidate> {
        val result = mutableListOf<NumericCandidate>()
        for (rawCandidate in rawCandidates) {
            val values = generator(rawCandidate.raw)
            values.forEachIndexed { index, value ->
                result.add(
                    NumericCandidate(
                        value = value,
                        source = rawCandidate.source,
                        lineIndex = rawCandidate.lineIndex,
                        priorityIndex = index
                    )
                )
            }
        }
        return result
    }

    private fun expandSevenSegmentVariants(
        rawToken: String,
        allowLeadingZeroDrop: Boolean = false
    ): List<String> {
        if (rawToken.count { it.isDigit() } < 2) return emptyList()

        val nonSeparatorCount = rawToken.count { !it.isWhitespace() && it != '.' && it != ',' }
        val charChoices = ArrayList<List<String>>(rawToken.length)
        var ambiguousCount = 0

        for (index in rawToken.indices) {
            val ch = rawToken[index]
            val choices: List<String> = when {
                ch.isDigit() || ch == '.' || ch == ',' || ch.isWhitespace() -> listOf(ch.toString())
                allowLeadingZeroDrop && index == 0 && nonSeparatorCount >= 5 && (ch == 'I' || ch == 'l') -> {
                    ambiguousCount++
                    listOf("1", "")
                }
                ch == 'I' || ch == 'l' || ch == '|' || ch == '{' -> listOf("1")
                ch == 'O' || ch == 'D' || ch == 'Q' -> listOf("0")
                ch == 'S' || ch == '$' -> listOf("5")
                ch == 'Z' -> listOf("2")
                ch == 'b' -> listOf("6")
                ch == 'H' || ch == 'A' || ch == 'y' -> listOf("4")
                ch == 't' || ch == 'T' -> {
                    ambiguousCount++
                    listOf("1", "7")
                }
                ch == 'B' -> {
                    ambiguousCount++
                    listOf("8", "3")
                }
                ch == 'E' -> {
                    ambiguousCount++
                    listOf("6", "8", "3")
                }
                else -> return emptyList()
            }
            charChoices.add(choices)
        }

        if (ambiguousCount > MAX_AMBIGUOUS_CHARS_PER_TOKEN) {
            val collapsed = buildString(rawToken.length) {
                for (choices in charChoices) {
                    append(choices.first())
                }
            }
            return listOf(collapsed)
        }

        var variants = listOf("")
        for (choices in charChoices) {
            if (choices.size == 1) {
                val suffix = choices[0]
                variants = variants.map { it + suffix }
            } else {
                val next = ArrayList<String>(minOf(variants.size * choices.size, MAX_VARIANTS_PER_TOKEN))
                outer@ for (prefix in variants) {
                    for (choice in choices) {
                        next.add(prefix + choice)
                        if (next.size >= MAX_VARIANTS_PER_TOKEN) break@outer
                    }
                }
                variants = next
            }
        }

        return variants.distinct().take(MAX_VARIANTS_PER_TOKEN)
    }

    private fun extractAndMask(
        regex: Regex,
        input: String,
        onMatch: (MatchResult) -> Unit
    ): String {
        val matches = regex.findAll(input).toList()
        if (matches.isEmpty()) return input

        val masked = input.toCharArray()
        for (match in matches) {
            onMatch(match)
            for (idx in match.range) {
                masked[idx] = ' '
            }
        }
        return String(masked)
    }

    private fun normalizePriceOcrTypos(line: String): String {
        val match = CURRENCY_LINE_REGEX.matchEntire(line) ?: return line
        val prefix = match.groupValues[1]
        val normalizedNumber = match.groupValues[2]
            .replace('I', '1')
            .replace('l', '1')
        return "$prefix$normalizedNumber${match.groupValues[3]}"
    }

    private fun filterNoiseLines(lines: List<String>): List<String> {
        val result = mutableListOf<String>()
        var skipNext5L = false

        for (rawLine in lines) {
            var line = rawLine.trim()
            if (line.isEmpty()) continue

            if (skipNext5L) {
                if (LEADING_MMQ_VOLUME_REGEX.containsMatchIn(line)) {
                    line = line.replaceFirst(LEADING_MMQ_VOLUME_REGEX, "").trim()
                    skipNext5L = false
                    if (line.isEmpty()) continue
                } else {
                    skipNext5L = false
                }
            }

            if (MMQ_HEADER_REGEX.containsMatchIn(line)) {
                val hasInlineVolume = MMQ_HAS_INLINE_VOLUME_REGEX.containsMatchIn(
                    MMQ_INLINE_REGEX.find(line)?.value.orEmpty()
                )
                val stripped = line.replace(MMQ_INLINE_REGEX, "").trim()
                if (stripped.isEmpty()) {
                    skipNext5L = !hasInlineVolume
                    continue
                }
                line = stripped
            }

            for (noise in NOISE_PATTERNS) {
                line = line.replace(noise, "").trim()
            }

            if (line.isNotEmpty()) {
                result.add(line)
            }
        }
        return result
    }

    private fun generateUnitPriceCandidates(raw: String): List<Double> {
        val explicit = parseExplicitDecimal(raw)
        if (raw.contains('.') || raw.contains(',')) {
            return listOfNotNull(explicit?.takeIf { it in UNIT_PRICE_RANGE })
        }
        if (explicit != null && explicit in UNIT_PRICE_RANGE) {
            return listOf(explicit)
        }

        val digits = raw.filter { it.isDigit() }
        val effectiveDigits = digits.trimStart('0').ifEmpty { "0" }
        val candidates = linkedSetOf<Double>()

        if (effectiveDigits.length == 4) {
            candidates.add(effectiveDigits.toDouble() / 100.0)
        }
        if (effectiveDigits.length == 3) {
            candidates.add(effectiveDigits.toDouble() / 10.0)
        }
        candidates.addAll(allDecimalPlacements(effectiveDigits).filter { it in UNIT_PRICE_RANGE })

        return candidates.toList()
    }

    private fun generateLitersCandidates(raw: String): List<Double> {
        val explicit = parseExplicitDecimal(raw)
        val hasExplicitSeparator = raw.contains('.') || raw.contains(',')
        if (hasExplicitSeparator && explicit != null && explicit in LITERS_RANGE) {
            return listOf(explicit)
        }

        val trimmed = raw.trim()
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return emptyList()

        val parts = if (trimmed.any { it.isWhitespace() }) trimmed.split(Regex("""\s+""")) else emptyList()
        val isCleanTwoPartDecimal = !hasExplicitSeparator &&
            parts.size == 2 &&
            parts.last().length in 1..2

        val candidates = linkedSetOf<Double>()
        if (isCleanTwoPartDecimal && explicit != null) {
            candidates.add(explicit)
        }
        if (digits.length >= 3) {
            candidates.add(digits.toDouble() / 100.0)
        }
        if (digits.length >= 2) {
            candidates.add(digits.toDouble() / 10.0)
        }
        candidates.add(digits.toDouble())
        if (!isCleanTwoPartDecimal && explicit != null) {
            candidates.add(explicit)
        }

        return candidates.filter { it in LITERS_RANGE }
    }

    private fun generateTotalPriceCandidates(raw: String): List<Double> {
        val explicit = parseExplicitDecimal(raw)
        val hasExplicitSeparator = raw.contains('.') || raw.contains(',')
        if (hasExplicitSeparator && explicit != null && explicit in TOTAL_PRICE_RANGE) {
            return listOf(explicit)
        }

        val trimmed = raw.trim()
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return emptyList()

        val parts = if (trimmed.any { it.isWhitespace() }) trimmed.split(Regex("""\s+""")) else emptyList()
        val isThousandsGrouped = !hasExplicitSeparator &&
            parts.size >= 2 &&
            parts.last().length == 3
        val isCleanTwoPartDecimal = !hasExplicitSeparator &&
            parts.size == 2 &&
            parts.last().length in 1..2

        val candidates = linkedSetOf<Double>()
        if (isThousandsGrouped) {
            candidates.add(digits.toDouble())
        }
        if (isCleanTwoPartDecimal && explicit != null) {
            candidates.add(explicit)
        }
        if (digits.length >= 2) candidates.add(digits.toDouble() / 10.0)
        if (digits.length >= 3) candidates.add(digits.toDouble() / 100.0)
        candidates.add(digits.toDouble())
        if (!isCleanTwoPartDecimal && explicit != null) {
            candidates.add(explicit)
        }

        return candidates.filter { it in TOTAL_PRICE_RANGE }
    }

    private fun parseExplicitDecimal(raw: String): Double? {
        val trimmed = raw.trim()
        if (trimmed.contains('.') || trimmed.contains(',')) {
            val compact = trimmed
                .replace(Regex("""\s+"""), "")
                .replace(',', '.')
            return compact.toDoubleOrNull()
        }
        if (trimmed.any { it.isWhitespace() }) {
            val parts = trimmed.split(Regex("""\s+"""))
            if (parts.size >= 2 && parts.last().length in 1..2) {
                val integerPart = parts.dropLast(1).joinToString("")
                val fractionalPart = parts.last()
                return "$integerPart.$fractionalPart".toDoubleOrNull()
            }
        }
        return null
    }

    private fun allDecimalPlacements(digits: String): List<Double> {
        if (digits.isEmpty()) return emptyList()
        val list = mutableListOf<Double>()
        list.add(digits.toDouble())
        for (i in 1 until digits.length) {
            val withDot = digits.substring(0, i) + "." + digits.substring(i)
            withDot.toDoubleOrNull()?.let { list.add(it) }
        }
        return list
    }

    private fun resolveBestCombination(
        explicitLiters: List<NumericCandidate>,
        explicitTotals: List<NumericCandidate>,
        explicitUnitPrices: List<NumericCandidate>,
        allLiters: List<NumericCandidate>,
        allTotals: List<NumericCandidate>,
        allUnitPrices: List<NumericCandidate>
    ): OcrParseOutcome {
        if (allLiters.isNotEmpty() && allTotals.isNotEmpty() && allUnitPrices.isNotEmpty()) {
            var bestLiters: Double? = null
            var bestTotal: Double? = null
            var bestUnit: Double? = null
            var bestUsesUnitless = false
            var bestScore: TripletScore? = null

            for (l in allLiters) {
                for (u in allUnitPrices) {
                    if (l.source == CandidateSource.UNITLESS_FALLBACK &&
                        u.source == CandidateSource.UNITLESS_FALLBACK &&
                        l.lineIndex == u.lineIndex
                    ) {
                        continue
                    }

                    val expectedTotal = l.value * u.value
                    for (t in allTotals) {
                        if (t.source == CandidateSource.UNITLESS_FALLBACK &&
                            ((l.source == CandidateSource.UNITLESS_FALLBACK && t.lineIndex == l.lineIndex) ||
                                (u.source == CandidateSource.UNITLESS_FALLBACK && t.lineIndex == u.lineIndex))
                        ) {
                            continue
                        }

                        val hasUnitless = l.source == CandidateSource.UNITLESS_FALLBACK ||
                            t.source == CandidateSource.UNITLESS_FALLBACK ||
                            u.source == CandidateSource.UNITLESS_FALLBACK
                        val maxRelError = if (hasUnitless) STRICT_RELATIVE_ERROR else RELAXED_RELATIVE_ERROR

                        val absError = abs(expectedTotal - t.value)
                        val relError = absError / maxOf(t.value, 1.0)
                        if (relError > maxRelError) continue

                        val candidateScore = TripletScore(
                            isStrict = relError <= STRICT_RELATIVE_ERROR,
                            sourcePenaltySum = l.source.penalty + t.source.penalty + u.source.penalty,
                            relError = relError,
                            typicalUnitPenalty = if (u.value in TYPICAL_CZ_UNIT_PRICE_RANGE) 0 else 1,
                            prioritySum = l.priorityIndex + t.priorityIndex + u.priorityIndex
                        )

                        if (isBetterScore(candidateScore, bestScore)) {
                            bestScore = candidateScore
                            bestLiters = l.value
                            bestTotal = t.value
                            bestUnit = u.value
                            bestUsesUnitless = hasUnitless
                        }
                    }
                }
            }

            if (bestLiters != null && bestTotal != null && bestUnit != null) {
                return OcrParseOutcome(
                    result = OcrFuelResult(
                        liters = bestLiters,
                        totalPrice = bestTotal,
                        pricePerLiter = bestUnit
                    ),
                    confidence = if (bestUsesUnitless) {
                        OcrParseConfidence.VERIFIED_UNITLESS_FALLBACK
                    } else {
                        OcrParseConfidence.VERIFIED_THREE_FIELDS
                    }
                )
            }
        }

        if (explicitLiters.isNotEmpty() && explicitUnitPrices.isNotEmpty() && explicitTotals.isEmpty()) {
            val l = bestCandidate(explicitLiters)!!
            val u = bestCandidate(explicitUnitPrices, preferTypicalUnit = true)!!
            return OcrParseOutcome(
                result = OcrFuelResult(
                    liters = l.value,
                    totalPrice = roundToTwoDecimals(l.value * u.value),
                    pricePerLiter = u.value
                ),
                confidence = OcrParseConfidence.DERIVED_TWO_FIELDS
            )
        }

        if (explicitTotals.isNotEmpty() && explicitUnitPrices.isNotEmpty() && explicitLiters.isEmpty()) {
            val t = bestCandidate(explicitTotals)!!
            val u = bestCandidate(explicitUnitPrices, preferTypicalUnit = true)!!
            return OcrParseOutcome(
                result = OcrFuelResult(
                    liters = roundToTwoDecimals(t.value / u.value),
                    totalPrice = t.value,
                    pricePerLiter = u.value
                ),
                confidence = OcrParseConfidence.DERIVED_TWO_FIELDS
            )
        }

        if (explicitLiters.isNotEmpty() && explicitTotals.isNotEmpty() && explicitUnitPrices.isEmpty()) {
            var bestPairLiters: Double? = null
            var bestPairTotal: Double? = null
            var bestPairUnit: Double? = null
            var bestPairPenalty = Int.MAX_VALUE
            var bestTypicalPenalty = Int.MAX_VALUE
            var bestPrioritySum = Int.MAX_VALUE

            for (l in explicitLiters) {
                for (t in explicitTotals) {
                    val computedUnit = roundToTwoDecimals(t.value / l.value)
                    if (computedUnit !in UNIT_PRICE_RANGE) continue

                    val penaltySum = l.source.penalty + t.source.penalty
                    val typicalPenalty = if (computedUnit in TYPICAL_CZ_UNIT_PRICE_RANGE) 0 else 1
                    val prioritySum = l.priorityIndex + t.priorityIndex

                    val better = penaltySum < bestPairPenalty ||
                        (penaltySum == bestPairPenalty && typicalPenalty < bestTypicalPenalty) ||
                        (penaltySum == bestPairPenalty && typicalPenalty == bestTypicalPenalty && prioritySum < bestPrioritySum)

                    if (better) {
                        bestPairPenalty = penaltySum
                        bestTypicalPenalty = typicalPenalty
                        bestPrioritySum = prioritySum
                        bestPairLiters = l.value
                        bestPairTotal = t.value
                        bestPairUnit = computedUnit
                    }
                }
            }

            if (bestPairLiters != null && bestPairTotal != null && bestPairUnit != null) {
                return OcrParseOutcome(
                    result = OcrFuelResult(
                        liters = bestPairLiters,
                        totalPrice = bestPairTotal,
                        pricePerLiter = bestPairUnit
                    ),
                    confidence = OcrParseConfidence.DERIVED_TWO_FIELDS
                )
            }
        }

        return OcrParseOutcome(
            result = OcrFuelResult(
                liters = bestCandidate(explicitLiters)?.value,
                totalPrice = bestCandidate(explicitTotals)?.value,
                pricePerLiter = bestCandidate(explicitUnitPrices, preferTypicalUnit = true)?.value
            ),
            confidence = OcrParseConfidence.PARTIAL_OR_UNVERIFIED
        )
    }

    private fun isBetterScore(candidate: TripletScore, current: TripletScore?): Boolean {
        if (current == null) return true
        if (candidate.isStrict != current.isStrict) return candidate.isStrict
        if (candidate.sourcePenaltySum != current.sourcePenaltySum) {
            return candidate.sourcePenaltySum < current.sourcePenaltySum
        }
        if (candidate.relError + RELATIVE_ERROR_TIE_EPSILON < current.relError) return true
        if (current.relError + RELATIVE_ERROR_TIE_EPSILON < candidate.relError) return false
        if (candidate.typicalUnitPenalty != current.typicalUnitPenalty) {
            return candidate.typicalUnitPenalty < current.typicalUnitPenalty
        }
        return candidate.prioritySum < current.prioritySum
    }

    private fun bestCandidate(
        candidates: List<NumericCandidate>,
        preferTypicalUnit: Boolean = false
    ): NumericCandidate? = candidates.minWithOrNull(
        compareBy<NumericCandidate>(
            { it.source.penalty },
            { if (preferTypicalUnit && it.value !in TYPICAL_CZ_UNIT_PRICE_RANGE) 1 else 0 },
            { it.priorityIndex }
        )
    )

    private fun roundToTwoDecimals(value: Double): Double =
        kotlin.math.round(value * 100.0) / 100.0
}
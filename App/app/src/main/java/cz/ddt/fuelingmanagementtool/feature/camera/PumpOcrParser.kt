package cz.ddt.fuelingmanagementtool.feature.camera

import kotlin.math.abs

data class OcrFuelResult(
    val liters: Double? = null,
    val totalPrice: Double? = null,
    val pricePerLiter: Double? = null
)

class PumpOcrParser {

    companion object {
        private const val RELATIVE_ERROR_TIE_EPSILON = 1e-9
        private val MMQ_HEADER_REGEX = Regex("""\bMM[QGO]\b""", RegexOption.IGNORE_CASE)

        private val NOISE_PATTERNS = listOf(
            Regex(
                """\b(?:A?\s*TATSUNO|TOKHEIM|WAYNE\w*|GILBARCO|SCHEIDT|BACHMANN|ADAST|HEFA|(?:SC)?H[LI]UMBERGER|VEEDER[-\s]*ROOT|NESTERI(?:\s*1800)?|TSG|ORLEN|EFECTA|DIESEL(?:TIR)?|TIR)\b""",
                RegexOption.IGNORE_CASE
            ),
            Regex("""\bMM[QGO]\b.*""", RegexOption.IGNORE_CASE),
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
            """(?:cena\s+)?(\d+(?:[.,\s]+\d+)*)\s*(?:(?:K[čcČCeëE]|CZK)\s*(?:[/|\\1Il]\s*(?:litr[ůúu]?|[lLe1I])|litr[ůúu]?|[lL])|K[I1]L)(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ])""",
            RegexOption.IGNORE_CASE
        )

        private val TOTAL_PRICE_REGEX = Regex(
            """(?:celkem\s+|cena\s+)?(\d+(?:[.,\s]+\d+)*)\s*(?:KčH|K[čcČCeëEo]|CZK|K)(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ/\\])""",
            RegexOption.IGNORE_CASE
        )

        private val LITERS_REGEX = Regex(
            """(?:(?:v[ýy]dej|objem)\s+)?(\d+(?:[.,\s]+\d+)*)\s*(?:litr[ůúuoi]?|litre|litřo|litya|itrd|[lL])(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ/])|(?:v[ýy]dej|objem)\s+(\d+(?:[.,\s]+\d+)*)\s*e(?![a-zA-ZěščřžýáíéůúĚŠČŘŽÝÁÍÉŮÚ/])""",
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
    }

    fun parse(rawText: String): OcrFuelResult {
        if (rawText.isBlank()) return OcrFuelResult()

        val cleanedLines = filterNoiseLines(rawText.lines())

        val rawTotalCandidates = mutableListOf<String>()
        var rawLitersCandidates = mutableListOf<String>()
        val rawUnitPriceCandidates = mutableListOf<String>()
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
                    rawUnitPriceCandidates.add(numberMatch.groupValues[1])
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
                if (inlineCenaZa || nextLineCenaZa) {
                    rawUnitPriceCandidates.add(match.groupValues[1])
                } else {
                    rawTotalCandidates.add(match.groupValues[1])
                }
                continue
            }

            if (TOTAL_LABEL_REGEX.matches(trimmed)) {
                val nextMatch = cleanedLines.getOrNull(i + 1)?.trim()?.let {
                    STANDALONE_NUMBER_REGEX.matchEntire(it)
                }
                if (nextMatch != null) {
                    rawTotalCandidates.add(nextMatch.groupValues[1])
                    consumedIndices.add(i + 1)
                    continue
                }
            }

            if (LITERS_LABEL_REGEX.matches(trimmed)) {
                val nextMatch = cleanedLines.getOrNull(i + 1)?.trim()?.let {
                    STANDALONE_NUMBER_REGEX.matchEntire(it)
                }
                if (nextMatch != null) {
                    rawLitersCandidates.add(nextMatch.groupValues[1])
                    consumedIndices.add(i + 1)
                    continue
                }
            }

            var workingLine = normalizePriceOcrTypos(trimmed)

            workingLine = extractAndMask(PRICE_PER_LITER_REGEX, workingLine) { match ->
                rawUnitPriceCandidates.add(match.groupValues[1])
            }

            workingLine = extractAndMask(TOTAL_PRICE_REGEX, workingLine) { match ->
                rawTotalCandidates.add(match.groupValues[1])
            }

            for (match in LITERS_REGEX.findAll(workingLine)) {
                val number = match.groupValues[1].ifEmpty { match.groupValues[2] }
                if (number.isNotEmpty()) {
                    rawLitersCandidates.add(number)
                }
            }
        }

        if (rawLitersCandidates.size > 1) {
            rawLitersCandidates = rawLitersCandidates.filterNot { it.trim() == "5" }.toMutableList()
        }

        val rawTotal = rawTotalCandidates.firstOrNull()
        val rawLiters = rawLitersCandidates.firstOrNull()
        val rawUnitPrice = rawUnitPriceCandidates.firstOrNull()

        val totalOptions = rawTotal?.let { generateTotalPriceCandidates(it) } ?: emptyList()
        val litersOptions = rawLiters?.let { generateLitersCandidates(it) } ?: emptyList()
        val unitPriceOptions = rawUnitPrice?.let { generateUnitPriceCandidates(it) } ?: emptyList()

        return resolveBestCombination(
            litersOptions = litersOptions,
            totalOptions = totalOptions,
            unitPriceOptions = unitPriceOptions
        )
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

            if (skipNext5L && line.matches(Regex("""^[25]\s*[lL]$""", RegexOption.IGNORE_CASE))) {
                skipNext5L = false
                continue
            }
            skipNext5L = false

            if (MMQ_HEADER_REGEX.containsMatchIn(line)) {
                skipNext5L = true
                continue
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
            return listOfNotNull(explicit?.takeIf { it in 15.0..99.9 })
        }
        if (explicit != null && explicit in 15.0..99.9) {
            return listOf(explicit)
        }

        val digits = raw.filter { it.isDigit() }
        val candidates = linkedSetOf<Double>()

        if (digits.length == 4) {
            candidates.add(digits.toDouble() / 100.0)
        }
        if (digits.length == 3) {
            candidates.add(digits.toDouble() / 10.0)
        }
        candidates.addAll(allDecimalPlacements(digits).filter { it in 15.0..99.9 })

        return candidates.toList()
    }

    private fun generateLitersCandidates(raw: String): List<Double> {
        val explicit = parseExplicitDecimal(raw)
        if (explicit != null && explicit in 0.5..500.0) {
            return listOf(explicit)
        }

        val digits = raw.filter { it.isDigit() }
        if (digits.isEmpty()) return emptyList()

        val candidates = linkedSetOf<Double>()
        if (digits.length >= 3) {
            candidates.add(digits.toDouble() / 100.0)
        }
        if (digits.length >= 2) {
            candidates.add(digits.toDouble() / 10.0)
        }
        candidates.add(digits.toDouble())

        return candidates.filter { it in 0.5..500.0 }
    }

    private fun generateTotalPriceCandidates(raw: String): List<Double> {
        val explicit = parseExplicitDecimal(raw)
        if (explicit != null && explicit in 10.0..50000.0) {
            return listOf(explicit)
        }

        val trimmed = raw.trim()
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return emptyList()

        val isThousandsGrouped = !trimmed.contains('.') && !trimmed.contains(',') &&
            trimmed.any { it.isWhitespace() } &&
            trimmed.split(Regex("""\s+""")).last().length == 3

        val candidates = linkedSetOf<Double>()
        if (isThousandsGrouped) {
            candidates.add(digits.toDouble())
        }
        if (digits.length >= 2) candidates.add(digits.toDouble() / 10.0)
        if (digits.length >= 3) candidates.add(digits.toDouble() / 100.0)
        candidates.add(digits.toDouble())

        return candidates.filter { it in 10.0..50000.0 }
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
        litersOptions: List<Double>,
        totalOptions: List<Double>,
        unitPriceOptions: List<Double>
    ): OcrFuelResult {
        if (litersOptions.isNotEmpty() && totalOptions.isNotEmpty() && unitPriceOptions.isNotEmpty()) {
            var bestLiters: Double? = null
            var bestTotal: Double? = null
            var bestUnit: Double? = null
            var minRelativeError = Double.MAX_VALUE

            for (l in litersOptions) {
                for (u in unitPriceOptions) {
                    val expectedTotal = l * u
                    for (t in totalOptions) {
                        val absError = abs(expectedTotal - t)
                        val relError = absError / maxOf(t, 1.0)

                        if (relError <= 0.05 && relError + RELATIVE_ERROR_TIE_EPSILON < minRelativeError) {
                            minRelativeError = relError
                            bestLiters = l
                            bestTotal = t
                            bestUnit = u
                        }
                    }
                }
            }

            if (bestLiters != null && bestTotal != null && bestUnit != null) {
                return OcrFuelResult(
                    liters = bestLiters,
                    totalPrice = bestTotal,
                    pricePerLiter = bestUnit
                )
            }
        }

        if (litersOptions.isNotEmpty() && unitPriceOptions.isNotEmpty() && totalOptions.isEmpty()) {
            val l = litersOptions.first()
            val u = unitPriceOptions.first()
            return OcrFuelResult(liters = l, totalPrice = roundToTwoDecimals(l * u), pricePerLiter = u)
        }

        if (totalOptions.isNotEmpty() && unitPriceOptions.isNotEmpty() && litersOptions.isEmpty()) {
            val t = totalOptions.first()
            val u = unitPriceOptions.first()
            return OcrFuelResult(liters = roundToTwoDecimals(t / u), totalPrice = t, pricePerLiter = u)
        }

        if (litersOptions.isNotEmpty() && totalOptions.isNotEmpty() && unitPriceOptions.isEmpty()) {
            for (l in litersOptions) {
                for (t in totalOptions) {
                    val computedUnit = roundToTwoDecimals(t / l)
                    if (computedUnit in 15.0..99.9) {
                        return OcrFuelResult(
                            liters = l,
                            totalPrice = t,
                            pricePerLiter = computedUnit
                        )
                    }
                }
            }
        }

        return OcrFuelResult(
            liters = litersOptions.firstOrNull(),
            totalPrice = totalOptions.firstOrNull(),
            pricePerLiter = unitPriceOptions.firstOrNull()
        )
    }

    private fun roundToTwoDecimals(value: Double): Double =
        kotlin.math.round(value * 100.0) / 100.0
}
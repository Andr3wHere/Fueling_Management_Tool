package cz.ddt.fuelingmanagementtool.feature.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class OcrImagePreprocessorTest {

    @Test
    fun `computeTargetSize upscales small, preserves medium, downscales large, and handles invalid sizes`() {
        assertEquals(1100 to 673, OcrImagePixelOps.computeTargetSize(435, 266))
        assertEquals(1100 to 700, OcrImagePixelOps.computeTargetSize(1100, 700))
        assertEquals(1200 to 1600, OcrImagePixelOps.computeTargetSize(2160, 2880))
        assertEquals(0 to 500, OcrImagePixelOps.computeTargetSize(0, 500))
        assertEquals(-10 to 0, OcrImagePixelOps.computeTargetSize(-10, 0))
    }

    @Test
    fun `percentileContrastStretch expands compressed range despite glare outliers and handles flat image`() {
        val total = 100
        val gray = IntArray(total) { index ->
            when {
                index == 0 -> 0 // 1% dark outlier
                index == total - 1 -> 255 // 1% specular glare outlier
                index < total / 2 -> 80
                else -> 120
            }
        }

        val stretched = OcrImagePixelOps.percentileContrastStretch(
            gray = gray,
            lowPercentile = 0.02f,
            highPercentile = 0.98f
        )
        assertEquals(0, stretched[1])
        assertEquals(255, stretched[total - 2])

        val flat = IntArray(64) { 128 }
        val flatOut = OcrImagePixelOps.percentileContrastStretch(flat)
        assertTrue(flatOut.all { it == 128 })
    }

    @Test
    fun `applyClahe boosts local contrast in dark low-contrast half alongside bright glare half`() {
        val width = 32
        val height = 32
        val gray = IntArray(width * height) { idx ->
            val x = idx % width
            val y = idx / width
            if (x < width / 2) {
                // Dark low-contrast region with subtle horizontal bars
                if (y % 4 < 2) 30 else 42
            } else {
                // Bright glare region
                if (y % 4 < 2) 245 else 255
            }
        }

        val enhanced = OcrImagePixelOps.applyClahe(
            gray = gray,
            width = width,
            height = height,
            tilesX = 4,
            tilesY = 4,
            clipLimit = 2.5f
        )

        var origMin = 255
        var origMax = 0
        var newMin = 255
        var newMax = 0
        for (y in 4 until 28) {
            for (x in 0 until 12) {
                val i = y * width + x
                if (gray[i] < origMin) origMin = gray[i]
                if (gray[i] > origMax) origMax = gray[i]
                if (enhanced[i] < newMin) newMin = enhanced[i]
                if (enhanced[i] > newMax) newMax = enhanced[i]
            }
        }
        assertTrue(
            "Expected CLAHE to increase dark-side contrast range (orig=${origMax - origMin}, new=${newMax - newMin})",
            (newMax - newMin) > (origMax - origMin)
        )
    }

    @Test
    fun `applyUnsharpMask sharpens soft step edge within 0 to 255`() {
        val width = 7
        val height = 5
        val row = intArrayOf(40, 40, 40, 200, 200, 200, 200)
        val gray = IntArray(width * height) { idx -> row[idx % width] }

        val sharpened = OcrImagePixelOps.applyUnsharpMask(gray, width, height, amount = 0.8f)

        val darkEdgeIdx = 2 * width + 2 // 40 on dark side of step edge (blurred = 80)
        val brightEdgeIdx = 2 * width + 3 // 200 on bright side of step edge (blurred = 160)
        assertTrue(sharpened.all { it in 0..255 })
        assertTrue("Expected dark side to decrease", sharpened[darkEdgeIdx] < gray[darkEdgeIdx])
        assertTrue("Expected bright side to increase", sharpened[brightEdgeIdx] > gray[brightEdgeIdx])
    }

    @Test
    fun `enhanceSegmentedDarkDisplayPixels auto-inverts dark background and keeps bright background upright`() {
        val width = 20
        val height = 20

        // Predominantly dark background with small bright yellow digits
        val darkArgb = IntArray(width * height) { idx ->
            val x = idx % width
            val y = idx / width
            val isDigit = x in 8..11 && y in 6..13
            if (isDigit) 0xFFFFFF00.toInt() else 0xFF101010.toInt()
        }
        val darkEnhanced = OcrImagePixelOps.enhanceSegmentedDarkDisplayPixels(darkArgb, width, height)
        val darkBgLuma = darkEnhanced[0] and 0xFF
        val darkDigitLuma = darkEnhanced[10 * width + 9] and 0xFF
        assertTrue("Expected dark background to invert to light ($darkBgLuma)", darkBgLuma > 200)
        assertTrue("Expected bright digit to invert to dark ($darkDigitLuma)", darkDigitLuma < 80)

        // Predominantly bright background with small dark digits
        val brightArgb = IntArray(width * height) { idx ->
            val x = idx % width
            val y = idx / width
            val isDigit = x in 8..11 && y in 6..13
            if (isDigit) 0xFF151515.toInt() else 0xFFEFEFEF.toInt()
        }
        val brightEnhanced = OcrImagePixelOps.enhanceSegmentedDarkDisplayPixels(brightArgb, width, height)
        val brightBgLuma = brightEnhanced[0] and 0xFF
        val brightDigitLuma = brightEnhanced[10 * width + 9] and 0xFF
        assertTrue("Expected bright background to stay light ($brightBgLuma)", brightBgLuma > brightDigitLuma)
    }

    @Test
    fun `morphologicalCloseDarkForeground closes 1px hairline gap and preserves 3px gap`() {
        // 5x5 image with a 3px-thick dark bar (y = 1..3) and a 1px bright hairline gap at x = 2
        val hairlineWidth = 5
        val hairlineHeight = 5
        val hairline = IntArray(hairlineWidth * hairlineHeight) { 255 }
        for (y in 1..3) {
            for (x in 0 until 5) {
                if (x != 2) {
                    hairline[y * hairlineWidth + x] = 0
                }
            }
        }
        val closedHairline = OcrImagePixelOps.morphologicalCloseDarkForeground(
            hairline,
            hairlineWidth,
            hairlineHeight
        )
        assertEquals(0, closedHairline[2 * hairlineWidth + 2])

        // Two dark bars separated by 3 px bright gap (x = 2, 3, 4)
        val gapWidth = 7
        val gapHeight = 5
        val wideGap = IntArray(gapWidth * gapHeight) { 255 }
        for (y in 1..3) {
            wideGap[y * gapWidth + 0] = 0
            wideGap[y * gapWidth + 1] = 0
            wideGap[y * gapWidth + 5] = 0
            wideGap[y * gapWidth + 6] = 0
        }
        val closedWideGap = OcrImagePixelOps.morphologicalCloseDarkForeground(
            wideGap,
            gapWidth,
            gapHeight
        )
        assertEquals(255, closedWideGap[2 * gapWidth + 2])
        assertEquals(255, closedWideGap[2 * gapWidth + 3])
        assertEquals(255, closedWideGap[2 * gapWidth + 4])
    }

    @Test
    fun `selectBestPass ranks verified over derived, tighter math error, and plausible refueling`() {
        val parser = PumpOcrParser()

        val empty = OcrProcessingDiagnostics(
            "empty",
            OcrFuelResult(),
            OcrPreprocessPass.STANDARD,
            OcrParseConfidence.PARTIAL_OR_UNVERIFIED
        )
        val partial = OcrProcessingDiagnostics(
            "partial",
            OcrFuelResult(liters = 45.27, totalPrice = 2136.7, pricePerLiter = null),
            OcrPreprocessPass.SEGMENTED_DARK,
            OcrParseConfidence.PARTIAL_OR_UNVERIFIED
        )
        val derived = OcrProcessingDiagnostics(
            "derived",
            OcrFuelResult(liters = 40.9, totalPrice = 2000.01, pricePerLiter = 48.9),
            OcrPreprocessPass.STANDARD,
            OcrParseConfidence.DERIVED_TWO_FIELDS
        )
        val verified = OcrProcessingDiagnostics(
            "verified",
            OcrFuelResult(liters = 40.9, totalPrice = 2000.0, pricePerLiter = 48.9),
            OcrPreprocessPass.RAW,
            OcrParseConfidence.VERIFIED_THREE_FIELDS
        )

        // v1_006 scenario: VERIFIED_THREE_FIELDS beats DERIVED_TWO_FIELDS
        assertEquals(
            OcrPreprocessPass.RAW,
            FuelStandImageProcessor.selectBestPass(
                listOf(empty, partial, derived, verified),
                parser
            ).selectedPass
        )
        assertEquals(
            OcrPreprocessPass.SEGMENTED_DARK,
            FuelStandImageProcessor.selectBestPass(listOf(empty, partial), parser).selectedPass
        )

        // v1_017 scenario: tighter VERIFIED_THREE_FIELDS beats 1-digit misread
        val looserVerified = OcrProcessingDiagnostics(
            "loose",
            OcrFuelResult(liters = 215.59, totalPrice = 9900.0, pricePerLiter = 45.9),
            OcrPreprocessPass.STANDARD,
            OcrParseConfidence.VERIFIED_THREE_FIELDS
        )
        val tighterVerified = OcrProcessingDiagnostics(
            "tight",
            OcrFuelResult(liters = 215.69, totalPrice = 9900.0, pricePerLiter = 45.9),
            OcrPreprocessPass.RAW,
            OcrParseConfidence.VERIFIED_THREE_FIELDS
        )
        assertTrue(abs(215.69 * 45.9 - 9900.0) <= 0.5)
        assertEquals(
            OcrPreprocessPass.RAW,
            FuelStandImageProcessor.selectBestPass(
                listOf(looserVerified, tighterVerified),
                parser
            ).selectedPass
        )

        // v1_003 scenario: plausible DERIVED_TWO_FIELDS beats implausible <2L derivation
        val implausibleDerived = OcrProcessingDiagnostics(
            "implausible",
            OcrFuelResult(liters = 0.56, totalPrice = 23.6, pricePerLiter = 42.0),
            OcrPreprocessPass.STANDARD,
            OcrParseConfidence.DERIVED_TWO_FIELDS
        )
        val plausibleDerived = OcrProcessingDiagnostics(
            "plausible",
            OcrFuelResult(liters = 45.27, totalPrice = 2127.69, pricePerLiter = 47.0),
            OcrPreprocessPass.RAW,
            OcrParseConfidence.DERIVED_TWO_FIELDS
        )
        assertEquals(
            OcrPreprocessPass.RAW,
            FuelStandImageProcessor.selectBestPass(
                listOf(implausibleDerived, plausibleDerived),
                parser
            ).selectedPass
        )

        // Unitless fallback ranks below grounded VERIFIED_THREE_FIELDS even with 0.0 math error,
        // and above DERIVED_TWO_FIELDS / PARTIAL_OR_UNVERIFIED
        val unitlessFallback = OcrProcessingDiagnostics(
            "unitless",
            OcrFuelResult(liters = 20.0, totalPrice = 800.0, pricePerLiter = 40.0),
            OcrPreprocessPass.STANDARD,
            OcrParseConfidence.VERIFIED_UNITLESS_FALLBACK
        )
        assertEquals(
            OcrPreprocessPass.RAW,
            FuelStandImageProcessor.selectBestPass(
                listOf(unitlessFallback, verified),
                parser
            ).selectedPass
        )
        assertEquals(
            OcrPreprocessPass.STANDARD,
            FuelStandImageProcessor.selectBestPass(
                listOf(partial, derived, unitlessFallback),
                parser
            ).selectedPass
        )
    }
}

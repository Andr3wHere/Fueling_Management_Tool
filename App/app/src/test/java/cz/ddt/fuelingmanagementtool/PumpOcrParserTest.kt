package cz.ddt.fuelingmanagementtool

import cz.ddt.fuelingmanagementtool.feature.camera.OcrFuelResult
import cz.ddt.fuelingmanagementtool.feature.camera.OcrParseConfidence
import cz.ddt.fuelingmanagementtool.feature.camera.PumpOcrParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PumpOcrParserTest {

    private lateinit var parser: PumpOcrParser

    @Before
    fun setUp() {
        parser = PumpOcrParser()
    }

    @Test
    fun `parse ideal state with explicit decimal points`() {
        val raw = "2136.1 Kč\n45.27 L\n47.20 Kč/L"
        val result = parser.parse(raw)

        assertEquals(2136.1, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.20, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse good reading with missing decimal points and merged unit`() {
        val raw = "21361 Kč\n4527 L\n4720 KčL"
        val result = parser.parse(raw)

        assertEquals(2136.1, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.20, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse noisy input with MMQ 5L and TATSUNO brand`() {
        val raw = "MMQ\n5L\n21361 Kč\nTATSUNO\n4527 L\n4720 KčL"
        val result = parser.parse(raw)

        assertEquals(2136.1, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.20, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse noisy input with space instead of decimal point and tight units`() {
        val raw = "MMQ\n5L\n2136 1Kč\nTATSUNO\n4527L\n4720 KčL"
        val result = parser.parse(raw)

        assertEquals(2136.1, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.20, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `calculate missing totalPrice when only liters and pricePerLiter are read`() {
        val raw = "4527 L\n4720 KčL"
        val result = parser.parse(raw)

        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.20, result.pricePerLiter!!, 0.001)
        assertEquals(2136.74, result.totalPrice!!, 0.01)
    }

    @Test
    fun `return nulls on empty or completely invalid input`() {
        val result = parser.parse("TATSUNO\nMMQ\n5L")

        assertNull(result.liters)
        assertNull(result.totalPrice)
        assertNull(result.pricePerLiter)
    }

    @Test
    fun `parse emulator OCR confusion where I replaces 1 before Kc`() {
        val raw = "MMQ\n5L\n2136 IKč\nTATSUNO\n4527L\n4720 KčL"
        val result = parser.parse(raw)

        assertEquals(2136.1, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.20, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse OCR confusion where lowercase l replaces 1 before Kc`() {
        val raw = "2136 lKč\n4527L\n4720 KčL"
        val result = parser.parse(raw)

        assertEquals(2136.1, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.20, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse OCR confusion with tight I before Kc without space`() {
        val raw = "2136IKč\n4527L\n4720 KčL"
        val result = parser.parse(raw)

        assertEquals(2136.1, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.20, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse explicit decimal with I before Kc while preserving lowercase l units`() {
        val raw = "2136.I Kč\n45.27 l\n47.20 Kč/l"
        val result = parser.parse(raw)

        assertEquals(2136.1, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.20, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse emulator Logcat output with thousands space and KcIL slash misread`() {
        val raw = "2 136 Kč\n4527L\n420 KčIL"
        val result = parser.parse(raw)

        assertEquals(2136.0, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(42.0, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse thousands space with decimal point and KcIL`() {
        val raw = "2 136.1 Kč\n45.27 L\n4720 KčIL"
        val result = parser.parse(raw)

        assertEquals(2136.1, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.20, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse thousands space with I before Kc and Kc per 1 misread`() {
        val raw = "2 136 IKč\n4527L\n47.20 Kč/1"
        val result = parser.parse(raw)

        assertEquals(2136.1, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.20, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `calculate missing pricePerLiter when only totalPrice and liters are read`() {
        val raw = "2 136 Kč\n4527L"
        val result = parser.parse(raw)

        assertEquals(2136.0, result.totalPrice!!, 0.001)
        assertEquals(45.27, result.liters!!, 0.001)
        assertEquals(47.18, result.pricePerLiter!!, 0.01)
    }

    @Test
    fun `parse Gilbarco layout with Litru, truncated K, and multiline unit price`() {
        val raw = "99000K\n2 15,69 Litrů\nCena/litr Kč\n45,90\nKč"
        val result = parser.parse(raw)

        assertEquals(215.69, result.liters!!, 0.001)
        assertEquals(9900.0, result.totalPrice!!, 0.001)
        assertEquals(45.90, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse Gilbarco tight crop with Litre and multiline unit price`() {
        val raw = "148,36Litre\nCena/litr Kč\n45,90\nKč\nGILBARCO\nVEEDER-ROOT"
        val result = parser.parse(raw)

        assertEquals(148.36, result.liters!!, 0.001)
        assertEquals(6809.72, result.totalPrice!!, 0.01)
        assertEquals(45.90, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse Gilbarco with Ke currency typo and derive missing liters`() {
        val raw = "40695 Ke\nCena/litr Kč\n45,90\nGILBARCO\nLi"
        val result = parser.parse(raw)

        assertEquals(88.66, result.liters!!, 0.01)
        assertEquals(4069.5, result.totalPrice!!, 0.001)
        assertEquals(45.90, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse Tatsuno with truncated K and derive missing liters`() {
        val raw = "TATSUNO\n2000K\n3690 Kč/L"
        val result = parser.parse(raw)

        assertEquals(5.42, result.liters!!, 0.01)
        assertEquals(200.0, result.totalPrice!!, 0.001)
        assertEquals(36.90, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse Tatsuno with KIL unit price suffix and ATATSUNO noise`() {
        val raw = "1\n18922Kč\n3992 L\n4740 KIL\nATATSUNO\n2\n1i476s\n3\n4"
        val result = parser.parse(raw)

        assertEquals(39.92, result.liters!!, 0.001)
        assertEquals(1892.2, result.totalPrice!!, 0.001)
        assertEquals(47.40, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse Wayne layout with VYDEJ e, multiline CENA ZA, and metrology noise`() {
        val raw = "CELKEM\n5000 Kč\nVÝDEJ 1488 e\nCENA ZA\n1e\n3350\nKč\n3\n" +
            "Min. prutok 5 e/min\nMax prutok 50 /min\nNejmenšI odmēr 2\n" +
            "DN 25- PN 25- V 0.47\nPro kapalná paliva\nWayneoRESSE"
        val result = parser.parse(raw)

        assertEquals(14.88, result.liters!!, 0.001)
        assertEquals(500.0, result.totalPrice!!, 0.001)
        assertEquals(33.50, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse prefix currency before CENA ZA as unit price`() {
        val raw = "Kë 4 150\nCENA ZA\n12"
        val result = parser.parse(raw)

        assertNull(result.liters)
        assertNull(result.totalPrice)
        assertEquals(41.50, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse labeled KE total, litru, and Kc per litr unit price`() {
        val raw = "celkem\n575.6 KE\nvýdej 15.60 litrů\ncena 36.90 Kč/litr\nSchlumberger"
        val result = parser.parse(raw)

        assertEquals(15.60, result.liters!!, 0.001)
        assertEquals(575.6, result.totalPrice!!, 0.001)
        assertEquals(36.90, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `ignore MMG or MMO 5L header and minimum 2L 5L noise without losing real values`() {
        val raw = "MMG\n5L\nminimum 2L/5L\n2627.5 Kč\n56.02 L\n46.90 Kč/L"
        val result = parser.parse(raw)

        assertEquals(56.02, result.liters!!, 0.001)
        assertEquals(2627.5, result.totalPrice!!, 0.001)
        assertEquals(46.90, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `do not match Lm or standalone 1e as liters`() {
        val raw = "25215 Kč\n45.90\nLm\n1e\nminimum 2L/5L\nKč/L"
        val result = parser.parse(raw)

        assertNull(result.liters)
        assertEquals(2521.5, result.totalPrice!!, 0.001)
        assertNull(result.pricePerLiter)
    }

    @Test
    fun `parse Gilbarco leading zero confusions D20000 and I4090`() {
        val raw = "D20000 Kč\nI4090 Litrú\nCena/litr Kč\n48,90\nGILBARCO\nVmin:"
        val result = parser.parse(raw)

        assertEquals(40.90, result.liters!!, 0.001)
        assertEquals(2000.0, result.totalPrice!!, 0.001)
        assertEquals(48.90, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse Tatsuno S42 L with truncated 2000K`() {
        val raw = "TATSUNO\n2000K\nS42 L\n3690 Kč/L"
        val result = parser.parse(raw)

        assertEquals(5.42, result.liters!!, 0.001)
        assertEquals(200.0, result.totalPrice!!, 0.001)
        assertEquals(36.90, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse Tatsuno 5 I5 IL spacing without 10x regression`() {
        val raw = "A TATSUNO\n22098 Kč\n5 I5 IL\n4290 Kč/L"
        val result = parser.parse(raw)

        assertEquals(51.51, result.liters!!, 0.001)
        assertEquals(2209.8, result.totalPrice!!, 0.001)
        assertEquals(42.90, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `resolve multi-candidate liters totalizer collision using math consistency`() {
        val raw = "MMQ\n2L\n1\n2940L\nTATSUNO\n9t15Kč\n2500L\n36.70 Kč/L"
        val result = parser.parse(raw)

        assertEquals(25.00, result.liters!!, 0.001)
        assertEquals(36.70, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse Wayne unitless fallback with Ke y250 CENA ZA`() {
        val raw = "3\n19435\n4573\nWayne\nKe y250 CENA ZA\nCELKEM Kč\nVÝDEJ"
        val result = parser.parse(raw)

        assertEquals(45.73, result.liters!!, 0.001)
        assertEquals(1943.5, result.totalPrice!!, 0.001)
        assertEquals(42.50, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `prefer typical CZ unit price band for TSG B990`() {
        val raw = "B990 Kč/litr"
        val result = parser.parse(raw)

        assertNull(result.liters)
        assertNull(result.totalPrice)
        assertEquals(39.90, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse Schlumberger E confusion in 575 dot E KE`() {
        val raw = "celkem\n575.E KE\nSchlumberger"
        val result = parser.parse(raw)

        assertEquals(575.6, result.totalPrice!!, 0.001)
    }

    @Test
    fun `support TIR truck high-volume bounds above 500 liters`() {
        val raw = "29310.0 Kč\n564.74 L\n51.90 Kč/L"
        val result = parser.parse(raw)

        assertEquals(564.74, result.liters!!, 0.001)
        assertEquals(29310.0, result.totalPrice!!, 0.001)
        assertEquals(51.90, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `isHighConfidenceComplete validates completeness and strict math consistency`() {
        assertTrue(
            parser.isHighConfidenceComplete(
                OcrFuelResult(liters = 45.27, totalPrice = 2136.7, pricePerLiter = 47.20)
            )
        )
        assertFalse(
            parser.isHighConfidenceComplete(
                OcrFuelResult(liters = 45.27, totalPrice = null, pricePerLiter = 47.20)
            )
        )
        assertFalse(
            parser.isHighConfidenceComplete(
                OcrFuelResult(liters = 50.13, totalPrice = 1800.9, pricePerLiter = 55.0)
            )
        )
        // 1-digit misread (v1_017): absError = 4.42 > 0.5 despite small relative error
        assertFalse(
            parser.isHighConfidenceComplete(
                OcrFuelResult(liters = 215.59, totalPrice = 9900.0, pricePerLiter = 45.90)
            )
        )
    }

    @Test
    fun `preserve real values sharing a row with MMQ inline header`() {
        val raw = "95Kč,\nMMQ 2500L\nTATSUNO °3670 Kč/L\n1"
        val result = parser.parse(raw)

        assertEquals(25.00, result.liters!!, 0.001)
        assertEquals(36.70, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `strip leading 2L after MMQ and trailing artifact after Kc per L`() {
        val raw = "MMQ\n2L {690L\nTATSUNO 3550 Kč/LA"
        val result = parser.parse(raw)

        assertEquals(16.90, result.liters!!, 0.001)
        assertEquals(35.50, result.pricePerLiter!!, 0.001)
    }

    @Test
    fun `parse row-reconstructed post-number CELKEM and VYDEJ labels`() {
        val raw = "19435 CELKEM Kč\nWayne 4573 VÝDEJ\n3\nKe y250 CENA ZA"
        val outcome = parser.parseWithConfidence(raw)

        assertEquals(OcrParseConfidence.VERIFIED_THREE_FIELDS, outcome.confidence)
        assertEquals(45.73, outcome.result.liters!!, 0.001)
        assertEquals(1943.5, outcome.result.totalPrice!!, 0.001)
        assertEquals(42.50, outcome.result.pricePerLiter!!, 0.001)
        assertTrue(parser.isHighConfidenceComplete(outcome))
    }

    @Test
    fun `parseWithConfidence rejects early exit on derived two-field result`() {
        val derived = parser.parseWithConfidence("4527 L\n4720 KčL")
        assertEquals(OcrParseConfidence.DERIVED_TWO_FIELDS, derived.confidence)
        assertFalse(parser.isHighConfidenceComplete(derived))

        val verified = parser.parseWithConfidence("2136.7 Kč\n45.27 L\n47.20 Kč/L")
        assertEquals(OcrParseConfidence.VERIFIED_THREE_FIELDS, verified.confidence)
        assertTrue(parser.isHighConfidenceComplete(verified))
    }

    @Test
    fun `parseWithConfidence keeps unitless triplet as fallback candidate without allowing early exit`() {
        val allUnitless = parser.parseWithConfidence("20,00\n40,00\n800,00")
        assertEquals(20.0, allUnitless.result.liters!!, 0.001)
        assertEquals(800.0, allUnitless.result.totalPrice!!, 0.001)
        assertEquals(40.0, allUnitless.result.pricePerLiter!!, 0.001)
        assertEquals(OcrParseConfidence.VERIFIED_UNITLESS_FALLBACK, allUnitless.confidence)
        assertFalse(parser.isHighConfidenceComplete(allUnitless))

        val partialUnitless = parser.parseWithConfidence("3\n19435\n4573\nWayne\nKe y250 CENA ZA\nCELKEM Kč\nVÝDEJ")
        assertEquals(OcrParseConfidence.VERIFIED_UNITLESS_FALLBACK, partialUnitless.confidence)
        assertFalse(parser.isHighConfidenceComplete(partialUnitless))
    }
}

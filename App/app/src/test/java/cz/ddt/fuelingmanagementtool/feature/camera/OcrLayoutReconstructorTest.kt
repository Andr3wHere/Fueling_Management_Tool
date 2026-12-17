package cz.ddt.fuelingmanagementtool.feature.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class OcrLayoutReconstructorTest {

    private val reconstructor = OcrLayoutReconstructor()

    @Test
    fun `reconstruct returns empty string for empty, blank, or zero-area boxes`() {
        assertEquals("", reconstructor.reconstruct(emptyList()))
        assertEquals(
            "",
            reconstructor.reconstruct(
                listOf(
                    OcrTextBox(text = "   ", left = 10, top = 10, right = 100, bottom = 50),
                    OcrTextBox(text = "123", left = 10, top = 10, right = 10, bottom = 50),
                    OcrTextBox(text = "456", left = 10, top = 50, right = 100, bottom = 50)
                )
            )
        )
    }

    @Test
    fun `reconstruct sorts out-of-order single-column boxes top-to-bottom`() {
        val boxes = listOf(
            OcrTextBox(text = "47.40 Kč/L", left = 100, top = 300, right = 350, bottom = 350),
            OcrTextBox(text = "1892.2 Kč", left = 100, top = 100, right = 350, bottom = 160),
            OcrTextBox(text = "39.92 L", left = 100, top = 200, right = 340, bottom = 260)
        )

        assertEquals(
            "1892.2 Kč\n39.92 L\n47.40 Kč/L",
            reconstructor.reconstruct(boxes, imageWidth = 500)
        )
    }

    @Test
    fun `reconstruct aligns multi-column vertically split pump labels, numbers, and units`() {
        // Simulates ML Kit reading left labels column, center digits column, and right units column as separate blocks
        val boxes = listOf(
            // Left labels block
            OcrTextBox(text = "celkem", left = 20, top = 100, right = 140, bottom = 140),
            OcrTextBox(text = "výdej", left = 20, top = 220, right = 120, bottom = 260),
            OcrTextBox(text = "cena", left = 20, top = 340, right = 110, bottom = 380),
            // Center digits block
            OcrTextBox(text = "575.6", left = 220, top = 95, right = 360, bottom = 145),
            OcrTextBox(text = "15.60", left = 220, top = 215, right = 360, bottom = 265),
            OcrTextBox(text = "36.90", left = 220, top = 335, right = 360, bottom = 385),
            // Right units block
            OcrTextBox(text = "Kč", left = 400, top = 105, right = 450, bottom = 145),
            OcrTextBox(text = "litrů", left = 400, top = 225, right = 470, bottom = 265),
            OcrTextBox(text = "Kč/litr", left = 400, top = 345, right = 500, bottom = 385)
        )

        assertEquals(
            "celkem 575.6 Kč\nvýdej 15.60 litrů\ncena 36.90 Kč/litr",
            reconstructor.reconstruct(boxes, imageWidth = 800)
        )
    }

    @Test
    fun `reconstruct merges baseline-aligned small unit box with large 7-segment digits`() {
        val boxes = listOf(
            OcrTextBox(text = "18922", left = 100, top = 100, right = 360, bottom = 220),
            OcrTextBox(text = "Kč", left = 375, top = 165, right = 435, bottom = 220)
        )

        assertEquals(
            "18922 Kč",
            reconstructor.reconstruct(boxes, imageWidth = 600)
        )
    }

    @Test
    fun `reconstruct keeps tightly stacked Gilbarco label and value on separate lines`() {
        val boxes = listOf(
            OcrTextBox(text = "Cena/litr Kč", left = 120, top = 100, right = 320, bottom = 140),
            OcrTextBox(text = "45,90", left = 120, top = 135, right = 290, bottom = 185)
        )

        assertEquals(
            "Cena/litr Kč\n45,90",
            reconstructor.reconstruct(boxes, imageWidth = 500)
        )
    }

    @Test
    fun `reconstruct splits dual-display boxes separated by wide horizontal gap`() {
        val boxes = listOf(
            OcrTextBox(text = "18009", left = 40, top = 100, right = 180, bottom = 160),
            OcrTextBox(text = "Kč", left = 195, top = 115, right = 240, bottom = 160),
            OcrTextBox(text = "0.0", left = 700, top = 100, right = 790, bottom = 160),
            OcrTextBox(text = "Kč", left = 805, top = 115, right = 850, bottom = 160)
        )

        assertEquals(
            "18009 Kč\n0.0 Kč",
            reconstructor.reconstruct(boxes, imageWidth = 1000)
        )
    }

    @Test
    fun `reconstruct merges mildly tilted row boxes`() {
        val boxes = listOf(
            OcrTextBox(text = "18922", left = 100, top = 100, right = 320, bottom = 170),
            OcrTextBox(text = "Kč", left = 340, top = 115, right = 400, bottom = 185)
        )

        assertEquals(
            "18922 Kč",
            reconstructor.reconstruct(boxes, imageWidth = 600)
        )
    }
}

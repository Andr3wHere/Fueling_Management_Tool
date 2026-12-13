package cz.ddt.fuelingmanagementtool.feature.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class OcrDatasetLoaderTest {

    @Test
    fun `load v1 manifest from classpath succeeds and validates all 31 samples`() {
        val manifest = OcrDatasetLoader.loadManifestFromClasspath()

        assertEquals("v1", manifest.version)
        assertEquals(31, manifest.imageCount)
        assertEquals(31, manifest.samples.size)
        assertEquals("Pixel_4_API_29_Fueling_Ref", manifest.referenceDevice)

        val expectedIds = (1..31).map { String.format(Locale.ROOT, "v1_%03d", it) }
        assertEquals(expectedIds, manifest.samples.map { it.id })

        val first = manifest.samples.first()
        assertEquals("v1_001.jpeg", first.fileName)
        assertEquals("ADAST", first.pumpBrand)
        assertEquals(CropMode.NORMALIZED_RECT, first.crop.mode)
        assertEquals(56.02, first.expected.liters!!, 0.001)
        assertEquals(2627.5, first.expected.totalPrice!!, 0.001)
        assertEquals(46.90, first.expected.pricePerLiter!!, 0.001)

        val third = manifest.samples.first { it.id == "v1_003" }
        assertEquals(2136.7, third.expected.totalPrice!!, 0.001)

        val fourth = manifest.samples.first { it.id == "v1_004" }
        assertEquals(CropMode.FULL_IMAGE, fourth.crop.mode)
        assertNull(fourth.crop.left)

        val last = manifest.samples.last()
        assertEquals("v1_031.jpg", last.fileName)
        assertEquals(5.63, last.expected.liters!!, 0.001)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `parseManifest fails when imageCount does not match samples size`() {
        val json = """
            {
              "version": "v1",
              "createdAt": "2026-12-10",
              "imageCount": 2,
              "samples": [
                ${minimalSampleJson(id = "v1_001")}
              ]
            }
        """.trimIndent()

        OcrDatasetLoader.parseManifest(json)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `parseManifest fails on duplicate sample id`() {
        val json = """
            {
              "version": "v1",
              "createdAt": "2026-12-10",
              "imageCount": 2,
              "samples": [
                ${minimalSampleJson(id = "v1_001")},
                ${minimalSampleJson(id = "v1_001")}
              ]
            }
        """.trimIndent()

        OcrDatasetLoader.parseManifest(json)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `parseManifest fails on invalid normalized crop rect`() {
        val json = """
            {
              "version": "v1",
              "createdAt": "2026-12-10",
              "imageCount": 1,
              "samples": [
                ${minimalSampleJson(id = "v1_001", cropJson = """{"mode": "NORMALIZED_RECT", "left": 0.8, "top": 0.2, "right": 0.4, "bottom": 0.7}""")}
              ]
            }
        """.trimIndent()

        OcrDatasetLoader.parseManifest(json)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `parseManifest fails when all expected values are null`() {
        val json = """
            {
              "version": "v1",
              "createdAt": "2026-12-10",
              "imageCount": 1,
              "samples": [
                ${minimalSampleJson(id = "v1_001", expectedJson = """{"liters": null, "totalPrice": null, "pricePerLiter": null}""")}
              ]
            }
        """.trimIndent()

        OcrDatasetLoader.parseManifest(json)
    }

    @Test
    fun `serialize and parse captured outputs round-trips multiline text and null fields`() {
        val dataset = CapturedOcrDataset(
            datasetVersion = "v1",
            measuredAt = "2026-12-10T15:00:00Z",
            commitHash = "abc1234",
            device = "Pixel_4_API_29_Fueling_Ref",
            outputs = listOf(
                CapturedOcrOutput(
                    sampleId = "v1_001",
                    rawOcrText = "  2627.5 Kč\n56.02 L\n46.90 Kč/L \"quoted\"  ",
                    baselineParsed = OcrFuelResult(
                        liters = 56.02,
                        totalPrice = 2627.5,
                        pricePerLiter = null
                    ),
                    errorCategory = null,
                    notes = "Litrů ok"
                ),
                CapturedOcrOutput(
                    sampleId = "v1_002",
                    rawOcrText = "",
                    baselineParsed = null,
                    errorCategory = OcrErrorCategory.MLKIT_EMPTY,
                    notes = "Glare"
                )
            )
        )

        val serialized = OcrDatasetLoader.serializeCapturedOutputs(dataset)
        val parsed = OcrDatasetLoader.parseCapturedOutputs(serialized)

        assertEquals(dataset, parsed)
        assertTrue(serialized.contains("\\n"))
        assertNull(parsed.outputs[0].baselineParsed?.pricePerLiter)
        assertNull(parsed.outputs[0].errorCategory)
        assertEquals(OcrErrorCategory.MLKIT_EMPTY, parsed.outputs[1].errorCategory)
    }

    private fun minimalSampleJson(
        id: String,
        cropJson: String = """{"mode": "FULL_IMAGE"}""",
        expectedJson: String = """{"liters": 10.0, "totalPrice": 400.0, "pricePerLiter": 40.0}"""
    ): String = """
        {
          "id": "$id",
          "fileName": "$id.jpg",
          "sourceFile": "Test/$id.jpg",
          "fileSizeBytes": 12345,
          "width": 1000,
          "height": 1000,
          "exifOrientation": 1,
          "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
          "pumpBrand": "TATSUNO",
          "lightingCondition": "DAYLIGHT",
          "tags": ["daylight"],
          "crop": $cropJson,
          "expected": $expectedJson,
          "notes": "Test sample"
        }
    """.trimIndent()
}

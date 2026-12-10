package cz.ddt.fuelingmanagementtool.feature.camera

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

enum class CropMode {
    FULL_IMAGE,
    NORMALIZED_RECT
}

data class CropConfig(
    val mode: CropMode,
    val left: Float? = null,
    val top: Float? = null,
    val right: Float? = null,
    val bottom: Float? = null
) {
    init {
        if (mode == CropMode.NORMALIZED_RECT) {
            val l = requireNotNull(left) { "NORMALIZED_RECT requires non-null 'left'" }
            val t = requireNotNull(top) { "NORMALIZED_RECT requires non-null 'top'" }
            val r = requireNotNull(right) { "NORMALIZED_RECT requires non-null 'right'" }
            val b = requireNotNull(bottom) { "NORMALIZED_RECT requires non-null 'bottom'" }
            require(l in 0f..1f && r in 0f..1f && l < r) {
                "Invalid horizontal normalized crop bounds: left=$l, right=$r"
            }
            require(t in 0f..1f && b in 0f..1f && t < b) {
                "Invalid vertical normalized crop bounds: top=$t, bottom=$b"
            }
        }
    }
}

data class ExpectedFuelValues(
    val liters: Double? = null,
    val totalPrice: Double? = null,
    val pricePerLiter: Double? = null
) {
    fun hasAnyExpectedValue(): Boolean =
        liters != null || totalPrice != null || pricePerLiter != null
}

data class OcrDatasetSample(
    val id: String,
    val fileName: String,
    val sourceFile: String,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val exifOrientation: Int,
    val sha256: String,
    val pumpBrand: String,
    val lightingCondition: String,
    val tags: List<String>,
    val crop: CropConfig,
    val expected: ExpectedFuelValues,
    val notes: String
)

data class OcrDatasetManifest(
    val version: String,
    val createdAt: String,
    val sourceUrl: String,
    val sharePointSubfolder: String,
    val referenceDevice: String,
    val imageCount: Int,
    val samples: List<OcrDatasetSample>
)

data class CapturedOcrOutput(
    val sampleId: String,
    val rawOcrText: String,
    val baselineParsed: OcrFuelResult? = null,
    val errorCategory: OcrErrorCategory? = null,
    val notes: String = ""
)

data class CapturedOcrDataset(
    val datasetVersion: String,
    val measuredAt: String,
    val commitHash: String,
    val device: String,
    val outputs: List<CapturedOcrOutput>
)

object OcrDatasetLoader {

    const val V1_MANIFEST_RESOURCE = "ocr-dataset/v1/manifest.json"
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    fun loadManifestFromClasspath(
        resourcePath: String = V1_MANIFEST_RESOURCE,
        classLoader: ClassLoader = OcrDatasetLoader::class.java.classLoader!!
    ): OcrDatasetManifest {
        val stream = requireNotNull(classLoader.getResourceAsStream(resourcePath)) {
            "OCR dataset manifest resource not found on classpath: $resourcePath"
        }
        return parseManifest(stream)
    }

    fun parseManifest(inputStream: InputStream): OcrDatasetManifest =
        inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            parseManifest(reader.readText())
        }

    fun parseManifest(jsonText: String): OcrDatasetManifest {
        val root = JSONObject(jsonText)
        val version = root.getString("version").also {
            require(it.isNotBlank()) { "Manifest 'version' must not be blank" }
        }
        val createdAt = root.getString("createdAt")
        val sourceUrl = root.optString("sourceUrl", "")
        val sharePointSubfolder = root.optString("sharePointSubfolder", "")
        val referenceDevice = root.optString("referenceDevice", "")
        val imageCount = root.getInt("imageCount")

        val samplesJson = root.getJSONArray("samples")
        require(samplesJson.length() > 0) { "Manifest 'samples' must not be empty" }
        require(imageCount == samplesJson.length()) {
            "Manifest 'imageCount' ($imageCount) does not match samples count (${samplesJson.length()})"
        }

        val seenIds = mutableSetOf<String>()
        val samples = buildList(samplesJson.length()) {
            for (i in 0 until samplesJson.length()) {
                val sampleObj = samplesJson.getJSONObject(i)
                val sample = parseSample(sampleObj)
                require(seenIds.add(sample.id)) {
                    "Duplicate sample id in manifest: ${sample.id}"
                }
                add(sample)
            }
        }

        return OcrDatasetManifest(
            version = version,
            createdAt = createdAt,
            sourceUrl = sourceUrl,
            sharePointSubfolder = sharePointSubfolder,
            referenceDevice = referenceDevice,
            imageCount = imageCount,
            samples = samples
        )
    }

    fun loadCapturedOutputsFromClasspath(
        resourcePath: String,
        classLoader: ClassLoader = OcrDatasetLoader::class.java.classLoader!!
    ): CapturedOcrDataset {
        val stream = requireNotNull(classLoader.getResourceAsStream(resourcePath)) {
            "Captured OCR outputs resource not found on classpath: $resourcePath"
        }
        return parseCapturedOutputs(stream)
    }

    fun parseCapturedOutputs(inputStream: InputStream): CapturedOcrDataset =
        inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            parseCapturedOutputs(reader.readText())
        }

    fun parseCapturedOutputs(jsonText: String): CapturedOcrDataset {
        val root = JSONObject(jsonText)
        val datasetVersion = root.getString("datasetVersion").also {
            require(it.isNotBlank()) { "Captured dataset 'datasetVersion' must not be blank" }
        }
        val measuredAt = root.getString("measuredAt")
        val commitHash = root.optString("commitHash", "")
        val device = root.optString("device", "")

        val outputsArray = root.getJSONArray("outputs")
        val seenIds = mutableSetOf<String>()
        val outputs = buildList(outputsArray.length()) {
            for (i in 0 until outputsArray.length()) {
                val obj = outputsArray.getJSONObject(i)
                val sampleId = obj.getString("sampleId").also {
                    require(it.isNotBlank()) { "Captured output 'sampleId' must not be blank" }
                    require(seenIds.add(it)) { "Duplicate 'sampleId' in captured outputs: $it" }
                }
                val rawOcrText = obj.getString("rawOcrText")
                val baselineParsed = if (obj.has("baselineParsed") && !obj.isNull("baselineParsed")) {
                    val parsedObj = obj.getJSONObject("baselineParsed")
                    OcrFuelResult(
                        liters = parsedObj.optNullableDouble("liters"),
                        totalPrice = parsedObj.optNullableDouble("totalPrice"),
                        pricePerLiter = parsedObj.optNullableDouble("pricePerLiter")
                    )
                } else {
                    null
                }
                val errorCategory = if (obj.has("errorCategory") && !obj.isNull("errorCategory")) {
                    OcrErrorCategory.valueOf(obj.getString("errorCategory"))
                } else {
                    null
                }
                val notes = obj.optString("notes", "")
                add(
                    CapturedOcrOutput(
                        sampleId = sampleId,
                        rawOcrText = rawOcrText,
                        baselineParsed = baselineParsed,
                        errorCategory = errorCategory,
                        notes = notes
                    )
                )
            }
        }

        return CapturedOcrDataset(
            datasetVersion = datasetVersion,
            measuredAt = measuredAt,
            commitHash = commitHash,
            device = device,
            outputs = outputs
        )
    }

    fun serializeCapturedOutputs(dataset: CapturedOcrDataset): String {
        val root = JSONObject()
        root.put("datasetVersion", dataset.datasetVersion)
        root.put("measuredAt", dataset.measuredAt)
        root.put("commitHash", dataset.commitHash)
        root.put("device", dataset.device)

        val outputsArray = JSONArray()
        for (output in dataset.outputs) {
            val item = JSONObject()
            item.put("sampleId", output.sampleId)
            item.put("rawOcrText", output.rawOcrText)

            if (output.baselineParsed != null) {
                val parsedObj = JSONObject()
                parsedObj.put("liters", output.baselineParsed.liters ?: JSONObject.NULL)
                parsedObj.put("totalPrice", output.baselineParsed.totalPrice ?: JSONObject.NULL)
                parsedObj.put("pricePerLiter", output.baselineParsed.pricePerLiter ?: JSONObject.NULL)
                item.put("baselineParsed", parsedObj)
            } else {
                item.put("baselineParsed", JSONObject.NULL)
            }

            item.put("errorCategory", output.errorCategory?.name ?: JSONObject.NULL)
            item.put("notes", output.notes)
            outputsArray.put(item)
        }
        root.put("outputs", outputsArray)
        return root.toString(2)
    }

    private fun parseSample(obj: JSONObject): OcrDatasetSample {
        val id = obj.getString("id").also {
            require(it.isNotBlank()) { "Sample 'id' must not be blank" }
        }
        val fileName = obj.getString("fileName").also {
            require(it.isNotBlank()) { "Sample '$id' 'fileName' must not be blank" }
        }
        val sha256 = obj.getString("sha256").also {
            require(SHA256_REGEX.matches(it)) {
                "Sample '$id' has invalid sha256: $it"
            }
        }
        val crop = parseCrop(obj.getJSONObject("crop"))
        val expected = parseExpected(id, obj.getJSONObject("expected"))
        val tagsJson = obj.getJSONArray("tags")
        val tags = buildList(tagsJson.length()) {
            for (i in 0 until tagsJson.length()) {
                add(tagsJson.getString(i))
            }
        }

        return OcrDatasetSample(
            id = id,
            fileName = fileName,
            sourceFile = obj.optString("sourceFile", ""),
            fileSizeBytes = obj.getLong("fileSizeBytes"),
            width = obj.getInt("width"),
            height = obj.getInt("height"),
            exifOrientation = obj.optInt("exifOrientation", 1),
            sha256 = sha256,
            pumpBrand = obj.optString("pumpBrand", ""),
            lightingCondition = obj.optString("lightingCondition", ""),
            tags = tags,
            crop = crop,
            expected = expected,
            notes = obj.optString("notes", "")
        )
    }

    private fun parseCrop(obj: JSONObject): CropConfig {
        val mode = CropMode.valueOf(obj.getString("mode"))
        return when (mode) {
            CropMode.FULL_IMAGE -> CropConfig(mode = CropMode.FULL_IMAGE)
            CropMode.NORMALIZED_RECT -> CropConfig(
                mode = CropMode.NORMALIZED_RECT,
                left = obj.optNullableDouble("left")?.toFloat(),
                top = obj.optNullableDouble("top")?.toFloat(),
                right = obj.optNullableDouble("right")?.toFloat(),
                bottom = obj.optNullableDouble("bottom")?.toFloat()
            )
        }
    }

    private fun parseExpected(sampleId: String, obj: JSONObject): ExpectedFuelValues {
        val expected = ExpectedFuelValues(
            liters = obj.optNullableDouble("liters"),
            totalPrice = obj.optNullableDouble("totalPrice"),
            pricePerLiter = obj.optNullableDouble("pricePerLiter")
        )
        require(expected.hasAnyExpectedValue()) {
            "Sample '$sampleId' must have at least one non-null expected field"
        }
        return expected
    }

    private fun JSONObject.optNullableDouble(key: String): Double? =
        if (!has(key) || isNull(key)) null else getDouble(key)
}

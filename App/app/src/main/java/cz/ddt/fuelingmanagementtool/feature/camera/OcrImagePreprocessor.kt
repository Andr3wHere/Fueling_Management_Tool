package cz.ddt.fuelingmanagementtool.feature.camera

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object OcrImagePixelOps {
    const val MIN_TARGET_WIDTH = 900
    const val UPSCALE_TARGET_WIDTH = 1100
    const val MAX_DIMENSION = 1600
    const val DARK_BACKGROUND_MEDIAN_THRESHOLD = 120

    fun computeTargetSize(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return width to height

        val maxDim = max(width, height)
        val scale = when {
            maxDim > MAX_DIMENSION -> MAX_DIMENSION.toFloat() / maxDim
            width < MIN_TARGET_WIDTH -> min(
                UPSCALE_TARGET_WIDTH.toFloat() / width,
                MAX_DIMENSION.toFloat() / maxDim
            )
            else -> 1f
        }

        if (abs(scale - 1f) < 0.01f) return width to height

        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    fun toGrayscaleLuma(argb: IntArray): IntArray {
        val gray = IntArray(argb.size)
        for (i in argb.indices) {
            val p = argb[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            gray[i] = (77 * r + 150 * g + 29 * b) ushr 8
        }
        return gray
    }

    fun toBrightChannelLuma(argb: IntArray): IntArray {
        val gray = IntArray(argb.size)
        for (i in argb.indices) {
            val p = argb[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            gray[i] = (r + g) ushr 1
        }
        return gray
    }

    fun grayToArgb(gray: IntArray): IntArray {
        val argb = IntArray(gray.size)
        for (i in gray.indices) {
            val g = gray[i].coerceIn(0, 255)
            argb[i] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
        }
        return argb
    }

    fun percentileContrastStretch(
        gray: IntArray,
        lowPercentile: Float = 0.02f,
        highPercentile: Float = 0.98f
    ): IntArray {
        if (gray.isEmpty()) return gray.copyOf()

        val hist = IntArray(256)
        for (v in gray) {
            hist[v.coerceIn(0, 255)]++
        }

        val total = gray.size
        val lowTarget = (total * lowPercentile).coerceIn(0f, total.toFloat())
        val highTarget = (total * highPercentile).coerceIn(lowTarget, total.toFloat())

        var cumulative = 0
        var lowBin = 0
        var foundLow = false
        var highBin = 255
        for (bin in 0..255) {
            cumulative += hist[bin]
            if (!foundLow && cumulative >= lowTarget) {
                lowBin = bin
                foundLow = true
            }
            if (cumulative >= highTarget) {
                highBin = bin
                break
            }
        }

        if (highBin <= lowBin) return gray.copyOf()

        val range = (highBin - lowBin).toFloat()
        val lut = IntArray(256) { bin ->
            (((bin - lowBin) * 255f) / range).roundToInt().coerceIn(0, 255)
        }

        return IntArray(gray.size) { i -> lut[gray[i].coerceIn(0, 255)] }
    }

    fun applyClahe(
        gray: IntArray,
        width: Int,
        height: Int,
        tilesX: Int = 8,
        tilesY: Int = 8,
        clipLimit: Float = 2.5f
    ): IntArray {
        if (width < 16 || height < 16 || gray.size != width * height) {
            return gray.copyOf()
        }

        val gridX = tilesX.coerceIn(1, width / 2)
        val gridY = tilesY.coerceIn(1, height / 2)
        val luts = Array(gridY) { Array(gridX) { IntArray(256) } }
        val hist = IntArray(256)

        for (ty in 0 until gridY) {
            val yStart = ty * height / gridY
            val yEnd = (ty + 1) * height / gridY
            for (tx in 0 until gridX) {
                val xStart = tx * width / gridX
                val xEnd = (tx + 1) * width / gridX
                val tilePixels = (xEnd - xStart) * (yEnd - yStart)

                hist.fill(0)
                for (y in yStart until yEnd) {
                    val rowOffset = y * width
                    for (x in xStart until xEnd) {
                        hist[gray[rowOffset + x].coerceIn(0, 255)]++
                    }
                }

                val clipThreshold = max(1, (clipLimit * tilePixels / 256f).roundToInt())
                var excess = 0
                for (bin in 0..255) {
                    if (hist[bin] > clipThreshold) {
                        excess += hist[bin] - clipThreshold
                        hist[bin] = clipThreshold
                    }
                }

                val perBin = excess / 256
                val remainder = excess % 256
                for (bin in 0..255) {
                    hist[bin] += perBin
                }
                if (remainder > 0) {
                    for (k in 0 until remainder) {
                        val bin = (k * 256) / remainder
                        hist[bin]++
                    }
                }

                val lut = luts[ty][tx]
                var cumulative = 0
                for (bin in 0..255) {
                    cumulative += hist[bin]
                    lut[bin] = ((cumulative * 255f) / tilePixels).roundToInt().coerceIn(0, 255)
                }
            }
        }

        val output = IntArray(gray.size)
        for (y in 0 until height) {
            val fy = ((y + 0.5f) * gridY / height) - 0.5f
            val ty0 = floor(fy).toInt().coerceIn(0, gridY - 1)
            val ty1 = (ty0 + 1).coerceIn(0, gridY - 1)
            val wy = (fy - ty0).coerceIn(0f, 1f)
            val rowOffset = y * width

            for (x in 0 until width) {
                val fx = ((x + 0.5f) * gridX / width) - 0.5f
                val tx0 = floor(fx).toInt().coerceIn(0, gridX - 1)
                val tx1 = (tx0 + 1).coerceIn(0, gridX - 1)
                val wx = (fx - tx0).coerceIn(0f, 1f)

                val v = gray[rowOffset + x].coerceIn(0, 255)
                val topLeft = luts[ty0][tx0][v]
                val topRight = luts[ty0][tx1][v]
                val bottomLeft = luts[ty1][tx0][v]
                val bottomRight = luts[ty1][tx1][v]

                val top = topLeft + (topRight - topLeft) * wx
                val bottom = bottomLeft + (bottomRight - bottomLeft) * wx
                output[rowOffset + x] = (top + (bottom - top) * wy).roundToInt().coerceIn(0, 255)
            }
        }
        return output
    }

    fun applyUnsharpMask(
        gray: IntArray,
        width: Int,
        height: Int,
        amount: Float = 0.6f
    ): IntArray {
        if (width < 3 || height < 3 || gray.size != width * height) {
            return gray.copyOf()
        }

        val output = gray.copyOf()
        for (y in 1 until height - 1) {
            val row = y * width
            val rowUp = row - width
            val rowDown = row + width
            for (x in 1 until width - 1) {
                val idx = row + x
                val blurred = (
                    gray[idx] * 4 +
                        (gray[rowUp + x] + gray[rowDown + x] + gray[idx - 1] + gray[idx + 1]) * 2 +
                        gray[rowUp + x - 1] + gray[rowUp + x + 1] +
                        gray[rowDown + x - 1] + gray[rowDown + x + 1]
                    ) ushr 4
                val orig = gray[idx]
                output[idx] = (orig + amount * (orig - blurred)).roundToInt().coerceIn(0, 255)
            }
        }
        return output
    }

    fun computeMedian(gray: IntArray): Int {
        if (gray.isEmpty()) return 128

        val hist = IntArray(256)
        for (v in gray) {
            hist[v.coerceIn(0, 255)]++
        }

        val half = gray.size / 2
        var cumulative = 0
        for (bin in 0..255) {
            cumulative += hist[bin]
            if (cumulative > half) return bin
        }
        return 255
    }

    fun morphologicalCloseDarkForeground(
        gray: IntArray,
        width: Int,
        height: Int
    ): IntArray {
        if (width < 3 || height < 3 || gray.size != width * height) {
            return gray.copyOf()
        }

        val erodedLight = gray.copyOf()
        for (y in 1 until height - 1) {
            val row = y * width
            val rowUp = row - width
            val rowDown = row + width
            for (x in 1 until width - 1) {
                val idx = row + x
                var minVal = gray[idx]
                if (gray[idx - 1] < minVal) minVal = gray[idx - 1]
                if (gray[idx + 1] < minVal) minVal = gray[idx + 1]
                if (gray[rowUp + x] < minVal) minVal = gray[rowUp + x]
                if (gray[rowDown + x] < minVal) minVal = gray[rowDown + x]
                erodedLight[idx] = minVal
            }
        }

        val closed = erodedLight.copyOf()
        for (y in 1 until height - 1) {
            val row = y * width
            val rowUp = row - width
            val rowDown = row + width
            for (x in 1 until width - 1) {
                val idx = row + x
                var maxVal = erodedLight[idx]
                if (erodedLight[idx - 1] > maxVal) maxVal = erodedLight[idx - 1]
                if (erodedLight[idx + 1] > maxVal) maxVal = erodedLight[idx + 1]
                if (erodedLight[rowUp + x] > maxVal) maxVal = erodedLight[rowUp + x]
                if (erodedLight[rowDown + x] > maxVal) maxVal = erodedLight[rowDown + x]
                closed[idx] = maxVal
            }
        }
        return closed
    }

    fun enhanceStandardPixels(argb: IntArray, width: Int, height: Int): IntArray {
        val gray = toGrayscaleLuma(argb)
        val stretched = percentileContrastStretch(gray, lowPercentile = 0.02f, highPercentile = 0.98f)
        val clahe = applyClahe(stretched, width, height, tilesX = 8, tilesY = 8, clipLimit = 2.5f)
        val sharpened = applyUnsharpMask(clahe, width, height, amount = 0.6f)
        return grayToArgb(sharpened)
    }

    fun enhanceSegmentedDarkDisplayPixels(argb: IntArray, width: Int, height: Int): IntArray {
        val brightLuma = toBrightChannelLuma(argb)
        val stretched = percentileContrastStretch(brightLuma, lowPercentile = 0.03f, highPercentile = 0.97f)
        val polarityNormalized = if (computeMedian(stretched) < DARK_BACKGROUND_MEDIAN_THRESHOLD) {
            IntArray(stretched.size) { i -> 255 - stretched[i] }
        } else {
            applyClahe(stretched, width, height, tilesX = 8, tilesY = 8, clipLimit = 3.0f)
        }
        val closed = morphologicalCloseDarkForeground(polarityNormalized, width, height)
        return grayToArgb(closed)
    }
}

class OcrImagePreprocessor {

    fun normalizeSize(source: Bitmap): Bitmap {
        val (targetWidth, targetHeight) = OcrImagePixelOps.computeTargetSize(source.width, source.height)
        if (targetWidth == source.width && targetHeight == source.height) {
            return source
        }
        return Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
    }

    fun enhanceStandard(source: Bitmap): Bitmap = transform(source, OcrImagePixelOps::enhanceStandardPixels)

    fun enhanceSegmentedDarkDisplay(source: Bitmap): Bitmap =
        transform(source, OcrImagePixelOps::enhanceSegmentedDarkDisplayPixels)

    private fun transform(
        source: Bitmap,
        pixelOp: (IntArray, Int, Int) -> IntArray
    ): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val enhanced = pixelOp(pixels, width, height)
        return Bitmap.createBitmap(enhanced, width, height, Bitmap.Config.ARGB_8888)
    }
}

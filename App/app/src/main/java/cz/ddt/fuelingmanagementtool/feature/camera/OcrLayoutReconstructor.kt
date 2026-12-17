package cz.ddt.fuelingmanagementtool.feature.camera

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class OcrTextBox(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerY: Float get() = (top + bottom) / 2f
}

class OcrLayoutReconstructor(
    private val minVerticalOverlapRatio: Float = DEFAULT_MIN_VERTICAL_OVERLAP_RATIO,
    private val maxCenterYDistanceRatio: Float = DEFAULT_MAX_CENTER_Y_DISTANCE_RATIO,
    private val maxHorizontalGapHeightMultiplier: Float = DEFAULT_MAX_HORIZONTAL_GAP_HEIGHT_MULTIPLIER,
    private val maxHorizontalGapWidthRatio: Float = DEFAULT_MAX_HORIZONTAL_GAP_WIDTH_RATIO
) {

    fun reconstruct(boxes: List<OcrTextBox>, imageWidth: Int = 0): String {
        val validBoxes = boxes
            .mapNotNull { box ->
                val trimmed = box.text.trim()
                if (trimmed.isEmpty() || box.width <= 0 || box.height <= 0) {
                    null
                } else {
                    box.copy(text = trimmed)
                }
            }
            .sortedWith(compareBy<OcrTextBox>({ it.centerY }, { it.left }))

        if (validBoxes.isEmpty()) return ""

        val rows = mutableListOf<RowCluster>()
        for (box in validBoxes) {
            var bestRow: RowCluster? = null
            var bestDistance = Float.MAX_VALUE

            for (row in rows) {
                val overlap = min(box.bottom, row.spanBottom) - max(box.top, row.spanTop)
                val minHeight = min(box.height.toFloat(), row.avgHeight)
                val overlapRatio = if (minHeight > 0f) overlap / minHeight else 0f
                val centerDistance = abs(box.centerY - row.meanCenterY)
                val maxAllowedCenterDistance =
                    max(box.height.toFloat(), row.avgHeight) * maxCenterYDistanceRatio

                if (overlapRatio >= minVerticalOverlapRatio &&
                    centerDistance <= maxAllowedCenterDistance &&
                    centerDistance < bestDistance
                ) {
                    bestDistance = centerDistance
                    bestRow = row
                }
            }

            if (bestRow != null) {
                bestRow.items.add(box)
            } else {
                rows.add(RowCluster(mutableListOf(box)))
            }
        }

        val sortedRows = rows.sortedBy { it.meanCenterY }
        val outputLines = mutableListOf<String>()

        for (row in sortedRows) {
            val sortedItems = row.items.sortedWith(compareBy<OcrTextBox>({ it.left }, { it.top }))
            val segmentBuilder = StringBuilder(sortedItems.first().text)
            var prev = sortedItems.first()

            for (index in 1 until sortedItems.size) {
                val next = sortedItems[index]
                val gap = next.left - prev.right
                val refHeight = max(prev.height, next.height).toFloat()
                val exceedsHeightGap = gap > refHeight * maxHorizontalGapHeightMultiplier
                val exceedsImageGap = imageWidth > 0 && gap > imageWidth * maxHorizontalGapWidthRatio

                if (exceedsHeightGap || exceedsImageGap) {
                    outputLines.add(segmentBuilder.toString())
                    segmentBuilder.clear()
                    segmentBuilder.append(next.text)
                } else {
                    segmentBuilder.append(' ').append(next.text)
                }
                prev = next
            }

            outputLines.add(segmentBuilder.toString())
        }

        return outputLines.joinToString("\n")
    }

    private class RowCluster(val items: MutableList<OcrTextBox>) {
        val meanCenterY: Float
            get() {
                var sum = 0f
                for (item in items) sum += item.centerY
                return sum / items.size
            }

        val avgHeight: Float
            get() {
                var sum = 0f
                for (item in items) sum += item.height
                return sum / items.size
            }

        val spanTop: Int
            get() {
                var minTop = Int.MAX_VALUE
                for (item in items) {
                    if (item.top < minTop) minTop = item.top
                }
                return minTop
            }

        val spanBottom: Int
            get() {
                var maxBottom = Int.MIN_VALUE
                for (item in items) {
                    if (item.bottom > maxBottom) maxBottom = item.bottom
                }
                return maxBottom
            }
    }

    companion object {
        const val DEFAULT_MIN_VERTICAL_OVERLAP_RATIO = 0.45f
        const val DEFAULT_MAX_CENTER_Y_DISTANCE_RATIO = 0.65f
        const val DEFAULT_MAX_HORIZONTAL_GAP_HEIGHT_MULTIPLIER = 3.5f
        const val DEFAULT_MAX_HORIZONTAL_GAP_WIDTH_RATIO = 0.35f
    }
}

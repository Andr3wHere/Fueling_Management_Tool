package cz.ddt.fuelingmanagementtool.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

@Suppress("CheckReturnValue")
public val local_gas_station: ImageVector
    get() {
        if (_local_gas_station != null) {
            return _local_gas_station!!
        }
        _local_gas_station =
            ImageVector.Builder(
                name = "local_gas_station",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            )
                .apply {
                    path(
                        fill = SolidColor(Color.Black),
                        fillAlpha = 1f,
                        stroke = null,
                        strokeAlpha = 1f,
                        strokeLineWidth = 1f,
                        strokeLineCap = StrokeCap.Butt,
                        strokeLineJoin = StrokeJoin.Bevel,
                        strokeLineMiter = 1f,
                        pathFillType = PathFillType.NonZero,
                    ) {
                        moveTo(4f, 21f)
                        verticalLineTo(5f)
                        quadToRelative(0f, -0.825f, 0.588f, -1.412f)
                        quadTo(5.175f, 3f, 6f, 3f)
                        horizontalLineToRelative(6f)
                        quadToRelative(0.825f, 0f, 1.413f, 0.588f)
                        quadTo(14f, 4.175f, 14f, 5f)
                        verticalLineToRelative(7f)
                        horizontalLineToRelative(1f)
                        quadToRelative(0.825f, 0f, 1.413f, 0.588f)
                        quadTo(17f, 13.175f, 17f, 14f)
                        verticalLineToRelative(4.5f)
                        quadToRelative(0f, 0.425f, 0.288f, 0.713f)
                        quadTo(17.575f, 19.5f, 18f, 19.5f)
                        quadTo(18.425f, 19.5f, 18.713f, 19.212f)
                        quadTo(19f, 18.925f, 19f, 18.5f)
                        verticalLineToRelative(-7.2f)
                        quadToRelative(-0.225f, 0.125f, -0.475f, 0.163f)
                        quadTo(18.275f, 11.5f, 18f, 11.5f)
                        quadToRelative(-1.05f, 0f, -1.775f, -0.725f)
                        quadTo(15.5f, 10.05f, 15.5f, 9f)
                        quadToRelative(0f, -0.8f, 0.438f, -1.437f)
                        quadTo(16.375f, 6.925f, 17.1f, 6.65f)
                        lineTo(15f, 4.55f)
                        lineToRelative(1.05f, -1.05f)
                        lineToRelative(3.7f, 3.6f)
                        quadToRelative(0.375f, 0.375f, 0.563f, 0.875f)
                        quadTo(20.5f, 8.475f, 20.5f, 9f)
                        verticalLineToRelative(9.5f)
                        quadToRelative(0f, 1.05f, -0.725f, 1.775f)
                        quadTo(19.05f, 21f, 18f, 21f)
                        quadTo(16.95f, 21f, 16.225f, 20.275f)
                        quadTo(15.5f, 19.55f, 15.5f, 18.5f)
                        verticalLineToRelative(-5f)
                        horizontalLineTo(14f)
                        verticalLineTo(21f)
                        close()

                        moveTo(6f, 10f)
                        horizontalLineToRelative(6f)
                        verticalLineTo(5f)
                        horizontalLineTo(6f)
                        close()

                        moveTo(18f, 10f)
                        quadToRelative(0.425f, 0f, 0.713f, -0.288f)
                        quadTo(19f, 9.425f, 19f, 9f)
                        quadTo(19f, 8.575f, 18.712f, 8.288f)
                        quadTo(18.425f, 8f, 18f, 8f)
                        quadTo(17.575f, 8f, 17.288f, 8.288f)
                        quadTo(17f, 8.575f, 17f, 9f)
                        quadTo(17f, 9.425f, 17.288f, 9.713f)
                        quadTo(17.575f, 10f, 18f, 10f)
                        close()

                        moveTo(6f, 19f)
                        horizontalLineToRelative(6f)
                        verticalLineToRelative(-7f)
                        horizontalLineTo(6f)
                        close()
                    }
                }
                .build()
        return _local_gas_station!!
    }

private var _local_gas_station: ImageVector? = null

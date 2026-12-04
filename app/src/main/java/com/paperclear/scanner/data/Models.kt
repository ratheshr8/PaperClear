package com.paperclear.scanner.data

import android.graphics.Bitmap
import android.graphics.PointF
import java.util.UUID

enum class EnhanceMode(val label: String, val description: String) {
    COLOR("Color", "Natural color with print contrast"),
    GRAYSCALE("Gray", "Clean grayscale for text"),
    PRINT_BW("Print B&W", "High-contrast black & white"),
    ORIGINAL("Original", "No enhancement")
}

data class Quad(
    val topLeft: PointF,
    val topRight: PointF,
    val bottomRight: PointF,
    val bottomLeft: PointF
) {
    fun toArray(): FloatArray = floatArrayOf(
        topLeft.x, topLeft.y,
        topRight.x, topRight.y,
        bottomRight.x, bottomRight.y,
        bottomLeft.x, bottomLeft.y
    )

    fun normalizedCopy(
        scaleX: Float = 1f,
        scaleY: Float = 1f
    ): Quad = Quad(
        PointF(topLeft.x * scaleX, topLeft.y * scaleY),
        PointF(topRight.x * scaleX, topRight.y * scaleY),
        PointF(bottomRight.x * scaleX, bottomRight.y * scaleY),
        PointF(bottomLeft.x * scaleX, bottomLeft.y * scaleY)
    )

    companion object {
        fun fullFrame(width: Int, height: Int, insetFraction: Float = 0.06f): Quad {
            val ix = width * insetFraction
            val iy = height * insetFraction
            return Quad(
                PointF(ix, iy),
                PointF(width - ix, iy),
                PointF(width - ix, height - iy),
                PointF(ix, height - iy)
            )
        }
    }
}

data class ScannedPage(
    val id: String = UUID.randomUUID().toString(),
    val sourceBitmap: Bitmap,
    val corners: Quad,
    val enhanceMode: EnhanceMode = EnhanceMode.PRINT_BW,
    val processedBitmap: Bitmap
)

sealed interface ScanDestination {
    data object Home : ScanDestination
    data object Camera : ScanDestination
    data class Edit(val pageId: String? = null, val freshCapture: Boolean = false) : ScanDestination
    data object Privacy : ScanDestination
}

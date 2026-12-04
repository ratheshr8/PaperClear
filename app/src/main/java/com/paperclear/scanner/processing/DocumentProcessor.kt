package com.paperclear.scanner.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import com.paperclear.scanner.data.EnhanceMode
import com.paperclear.scanner.data.Quad
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fully on-device document cleanup: perspective warp + print-oriented enhancement.
 * No network calls, no third-party ML services.
 */
object DocumentProcessor {

    fun process(
        source: Bitmap,
        corners: Quad,
        mode: EnhanceMode,
        maxEdgePx: Int = 2480
    ): Bitmap {
        val warped = perspectiveCorrect(source, corners, maxEdgePx)
        return when (mode) {
            EnhanceMode.ORIGINAL -> warped
            EnhanceMode.COLOR -> enhanceColor(warped)
            EnhanceMode.GRAYSCALE -> enhanceGrayscale(warped)
            EnhanceMode.PRINT_BW -> enhancePrintBw(warped)
        }
    }

    fun perspectiveCorrect(
        source: Bitmap,
        corners: Quad,
        maxEdgePx: Int
    ): Bitmap {
        val widthTop = distance(corners.topLeft, corners.topRight)
        val widthBottom = distance(corners.bottomLeft, corners.bottomRight)
        val heightLeft = distance(corners.topLeft, corners.bottomLeft)
        val heightRight = distance(corners.topRight, corners.bottomRight)

        var outW = max(widthTop, widthBottom).roundToInt().coerceAtLeast(64)
        var outH = max(heightLeft, heightRight).roundToInt().coerceAtLeast(64)

        val longest = max(outW, outH)
        if (longest > maxEdgePx) {
            val scale = maxEdgePx.toFloat() / longest
            outW = (outW * scale).roundToInt().coerceAtLeast(64)
            outH = (outH * scale).roundToInt().coerceAtLeast(64)
        }

        // Prefer A4-ish proportions when the capture is roughly page-shaped.
        val aspect = outW.toFloat() / outH.toFloat()
        if (aspect in 0.65f..0.85f || aspect in 1.2f..1.55f) {
            // Keep captured aspect; only normalize DPI-ish size for print.
        }

        val src = corners.toArray()
        val dst = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )

        val matrix = Matrix().apply {
            setPolyToPoly(src, 0, dst, 0, 4)
        }

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return output
    }

    fun enhanceColor(src: Bitmap): Bitmap {
        val contrast = contrastMatrix(1.18f)
        val sat = ColorMatrix().apply { setSaturation(1.05f) }
        contrast.postConcat(sat)
        val filtered = applyColorMatrix(src, contrast)
        return unsharpMask(filtered, amount = 0.45f)
    }

    fun enhanceGrayscale(src: Bitmap): Bitmap {
        val gray = ColorMatrix().apply { setSaturation(0f) }
        gray.postConcat(contrastMatrix(1.28f))
        val filtered = applyColorMatrix(src, gray)
        return unsharpMask(filtered, amount = 0.55f)
    }

    /**
     * Adaptive block threshold tuned for inkjet/laser printable text docs.
     */
    fun enhancePrintBw(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val luma = IntArray(w * h)
        var globalSum = 0L
        for (i in pixels.indices) {
            val c = pixels[i]
            val y = ((c shr 16 and 0xFF) * 30 + (c shr 8 and 0xFF) * 59 + (c and 0xFF) * 11) / 100
            luma[i] = y
            globalSum += y
        }
        val globalMean = (globalSum / luma.size).toInt()

        val block = max(16, min(w, h) / 18)
        val out = IntArray(w * h)

        var y = 0
        while (y < h) {
            val yEnd = min(h, y + block)
            var x = 0
            while (x < w) {
                val xEnd = min(w, x + block)
                var sum = 0L
                var count = 0
                for (yy in y until yEnd) {
                    val row = yy * w
                    for (xx in x until xEnd) {
                        sum += luma[row + xx]
                        count++
                    }
                }
                val localMean = if (count == 0) globalMean else (sum / count).toInt()
                // Bias darker so faint text stays black on white paper.
                val threshold = ((localMean * 0.88f) + (globalMean * 0.12f)).roundToInt()
                    .coerceIn(70, 200)

                for (yy in y until yEnd) {
                    val row = yy * w
                    for (xx in x until xEnd) {
                        val v = luma[row + xx]
                        out[row + xx] = if (v < threshold) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()
                    }
                }
                x += block
            }
            y += block
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            it.setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Lightweight document-corner guess from luminance edges.
     * Falls back to an inset rectangle when confidence is low.
     */
    fun detectDocumentCorners(source: Bitmap): Quad {
        val maxSide = 480
        val scale = min(1f, maxSide.toFloat() / max(source.width, source.height))
        val sw = max(32, (source.width * scale).roundToInt())
        val sh = max(32, (source.height * scale).roundToInt())
        val small = Bitmap.createScaledBitmap(source, sw, sh, true)

        val pixels = IntArray(sw * sh)
        small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        val gray = FloatArray(sw * sh)
        for (i in pixels.indices) {
            val c = pixels[i]
            gray[i] = ((c shr 16 and 0xFF) * 0.299f +
                (c shr 8 and 0xFF) * 0.587f +
                (c and 0xFF) * 0.114f)
        }

        // Box blur
        val blurred = boxBlur(gray, sw, sh, 2)

        val mag = FloatArray(sw * sh)
        var magSum = 0.0
        for (y in 1 until sh - 1) {
            for (x in 1 until sw - 1) {
                val gx = -blurred[(y - 1) * sw + (x - 1)] - 2 * blurred[y * sw + (x - 1)] - blurred[(y + 1) * sw + (x - 1)] +
                    blurred[(y - 1) * sw + (x + 1)] + 2 * blurred[y * sw + (x + 1)] + blurred[(y + 1) * sw + (x + 1)]
                val gy = -blurred[(y - 1) * sw + (x - 1)] - 2 * blurred[(y - 1) * sw + x] - blurred[(y - 1) * sw + (x + 1)] +
                    blurred[(y + 1) * sw + (x - 1)] + 2 * blurred[(y + 1) * sw + x] + blurred[(y + 1) * sw + (x + 1)]
                val m = hypot(gx.toDouble(), gy.toDouble()).toFloat()
                mag[y * sw + x] = m
                magSum += m
            }
        }
        val magMean = (magSum / ((sw - 2) * (sh - 2))).toFloat()
        val threshold = magMean * 2.2f

        fun bestCorner(x0: Int, y0: Int, x1: Int, y1: Int, preferX: Int, preferY: Int): PointF {
            var bestScore = -1f
            var bestX = (x0 + x1) / 2
            var bestY = (y0 + y1) / 2
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    val edge = mag[y * sw + x]
                    if (edge < threshold) continue
                    val proximity = 1f - (hypot((x - preferX).toDouble(), (y - preferY).toDouble())
                        .toFloat() / hypot(sw.toDouble(), sh.toDouble()).toFloat())
                    val score = edge * (0.55f + 0.45f * proximity)
                    if (score > bestScore) {
                        bestScore = score
                        bestX = x
                        bestY = y
                    }
                }
            }
            return PointF(bestX / scale, bestY / scale)
        }

        val qx = sw / 3
        val qy = sh / 3
        val tl = bestCorner(0, 0, qx, qy, 0, 0)
        val tr = bestCorner(sw - qx, 0, sw, qy, sw - 1, 0)
        val br = bestCorner(sw - qx, sh - qy, sw, sh, sw - 1, sh - 1)
        val bl = bestCorner(0, sh - qy, qx, sh, 0, sh - 1)

        val detected = Quad(tl, tr, br, bl)
        return if (isPlausibleQuad(detected, source.width, source.height)) {
            detected
        } else {
            Quad.fullFrame(source.width, source.height)
        }
    }

    private fun isPlausibleQuad(q: Quad, width: Int, height: Int): Boolean {
        val minSide = min(width, height) * 0.25f
        val sides = listOf(
            distance(q.topLeft, q.topRight),
            distance(q.topRight, q.bottomRight),
            distance(q.bottomRight, q.bottomLeft),
            distance(q.bottomLeft, q.topLeft)
        )
        if (sides.any { it < minSide }) return false

        // Reject crossed quads via simple diagonal midpoint proximity.
        val mid1 = PointF((q.topLeft.x + q.bottomRight.x) / 2f, (q.topLeft.y + q.bottomRight.y) / 2f)
        val mid2 = PointF((q.topRight.x + q.bottomLeft.x) / 2f, (q.topRight.y + q.bottomLeft.y) / 2f)
        return distance(mid1, mid2) < min(width, height) * 0.2f
    }

    private fun boxBlur(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        if (radius <= 0) return src.copyOf()
        val tmp = FloatArray(src.size)
        val out = FloatArray(src.size)
        val diam = radius * 2 + 1

        for (y in 0 until h) {
            var sum = 0f
            for (k in -radius..radius) {
                val x = k.coerceIn(0, w - 1)
                sum += src[y * w + x]
            }
            for (x in 0 until w) {
                tmp[y * w + x] = sum / diam
                val remove = (x - radius).coerceIn(0, w - 1)
                val add = (x + radius + 1).coerceIn(0, w - 1)
                sum += src[y * w + add] - src[y * w + remove]
            }
        }

        for (x in 0 until w) {
            var sum = 0f
            for (k in -radius..radius) {
                val y = k.coerceIn(0, h - 1)
                sum += tmp[y * w + x]
            }
            for (y in 0 until h) {
                out[y * w + x] = sum / diam
                val remove = (y - radius).coerceIn(0, h - 1)
                val add = (y + radius + 1).coerceIn(0, h - 1)
                sum += tmp[add * w + x] - tmp[remove * w + x]
            }
        }
        return out
    }

    private fun applyColorMatrix(src: Bitmap, matrix: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun contrastMatrix(contrast: Float): ColorMatrix {
        val translate = (-0.5f * contrast + 0.5f) * 255f
        return ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    private fun unsharpMask(src: Bitmap, amount: Float): Bitmap {
        val w = src.width
        val h = src.height
        val original = IntArray(w * h)
        src.getPixels(original, 0, w, 0, 0, w, h)
        val soft = Bitmap.createScaledBitmap(src, max(1, w / 2), max(1, h / 2), true)
        val blur = Bitmap.createScaledBitmap(soft, w, h, true)
        val blurred = IntArray(w * h)
        blur.getPixels(blurred, 0, w, 0, 0, w, h)

        val out = IntArray(w * h)
        for (i in original.indices) {
            val o = original[i]
            val b = blurred[i]
            fun channel(shift: Int): Int {
                val ov = (o shr shift) and 0xFF
                val bv = (b shr shift) and 0xFF
                return (ov + amount * (ov - bv)).roundToInt().coerceIn(0, 255)
            }
            val r = channel(16)
            val g = channel(8)
            val bl = channel(0)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            it.setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    private fun distance(a: PointF, b: PointF): Float =
        hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()
}

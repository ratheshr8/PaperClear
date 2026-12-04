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
     * Detect page corners by segmenting the bright paper region, then taking
     * extreme points of the largest blob. Falls back to an inset frame when
     * confidence is low. Fully on-device — no ML Kit / cloud APIs.
     */
    fun detectDocumentCorners(source: Bitmap): Quad {
        val maxSide = 720
        val scale = min(1f, maxSide.toFloat() / max(source.width, source.height))
        val sw = max(64, (source.width * scale).roundToInt())
        val sh = max(64, (source.height * scale).roundToInt())
        val small = Bitmap.createScaledBitmap(source, sw, sh, true)

        val pixels = IntArray(sw * sh)
        small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        val gray = FloatArray(sw * sh)
        for (i in pixels.indices) {
            val c = pixels[i]
            gray[i] = (c shr 16 and 0xFF) * 0.299f +
                (c shr 8 and 0xFF) * 0.587f +
                (c and 0xFF) * 0.114f
        }
        val blurred = boxBlur(gray, sw, sh, 2)
        val mag = sobelMagnitude(blurred, sw, sh)

        val paperMask = buildPaperMask(blurred, sw, sh)
            ?: return Quad.fullFrame(source.width, source.height)

        val closed = morphClose(paperMask, sw, sh, radius = 3)
        val largest = largestComponentMask(closed, sw, sh)
            ?: return Quad.fullFrame(source.width, source.height)

        val area = largest.count { it }
        val coverage = area.toFloat() / (sw * sh)
        if (coverage < 0.08f || coverage > 0.96f) {
            return Quad.fullFrame(source.width, source.height)
        }

        val corners = extremeCorners(largest, sw, sh)
            ?: return Quad.fullFrame(source.width, source.height)

        val refined = refineCornersOnEdges(corners, mag, largest, sw, sh)
        val detected = Quad(
            PointF(refined[0].x / scale, refined[0].y / scale),
            PointF(refined[1].x / scale, refined[1].y / scale),
            PointF(refined[2].x / scale, refined[2].y / scale),
            PointF(refined[3].x / scale, refined[3].y / scale)
        )
        return if (isPlausibleQuad(detected, source.width, source.height)) {
            detected
        } else {
            Quad.fullFrame(source.width, source.height)
        }
    }

    private fun buildPaperMask(blurred: FloatArray, w: Int, h: Int): BooleanArray? {
        val otsu = otsuThreshold(blurred)
        val p55 = percentile(blurred, 0.55f)
        // Paper is usually brighter than jeans / desk / floor.
        val brightCut = max(otsu, p55) * 0.97f
        val bright = BooleanArray(blurred.size) { blurred[it] >= brightCut }

        val darkCut = min(otsu, percentile(blurred, 0.45f)) * 1.03f
        val dark = BooleanArray(blurred.size) { blurred[it] <= darkCut }

        val brightScore = maskQuality(bright, w, h)
        val darkScore = maskQuality(dark, w, h)
        return when {
            brightScore >= darkScore && brightScore > 0f -> bright
            darkScore > 0f -> dark
            else -> null
        }
    }

    private fun maskQuality(mask: BooleanArray, w: Int, h: Int): Float {
        val closed = morphClose(mask, w, h, radius = 2)
        val largest = largestComponentMask(closed, w, h) ?: return 0f
        val area = largest.count { it }.toFloat()
        val coverage = area / (w * h)
        if (coverage < 0.1f || coverage > 0.92f) return 0f
        // Prefer compact central blobs over thin edge noise.
        var minX = w
        var minY = h
        var maxX = 0
        var maxY = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!largest[y * w + x]) continue
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
            }
        }
        val boxArea = ((maxX - minX + 1) * (maxY - minY + 1)).toFloat().coerceAtLeast(1f)
        val fill = area / boxArea
        val centerX = (minX + maxX) / 2f
        val centerY = (minY + maxY) / 2f
        val centered = 1f - (hypot(centerX - w / 2.0, centerY - h / 2.0)
            .toFloat() / hypot(w.toDouble(), h.toDouble()).toFloat())
        return coverage * 0.45f + fill * 0.35f + centered * 0.20f
    }

    private fun extremeCorners(mask: BooleanArray, w: Int, h: Int): Array<PointF>? {
        var tlScore = Float.POSITIVE_INFINITY
        var trScore = Float.NEGATIVE_INFINITY
        var brScore = Float.NEGATIVE_INFINITY
        var blScore = Float.NEGATIVE_INFINITY
        var tl = PointF(0f, 0f)
        var tr = PointF(w - 1f, 0f)
        var br = PointF(w - 1f, h - 1f)
        var bl = PointF(0f, h - 1f)
        var found = false

        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!mask[y * w + x]) continue
                // Keep only boundary pixels for sharper corners.
                if (!isBorderPixel(mask, w, h, x, y)) continue
                found = true
                val xf = x.toFloat()
                val yf = y.toFloat()
                val sum = xf + yf
                val diff = xf - yf
                if (sum < tlScore) {
                    tlScore = sum
                    tl = PointF(xf, yf)
                }
                if (diff > trScore) {
                    trScore = diff
                    tr = PointF(xf, yf)
                }
                if (sum > brScore) {
                    brScore = sum
                    br = PointF(xf, yf)
                }
                if (diff < blScore) {
                    blScore = diff
                    bl = PointF(xf, yf)
                }
            }
        }
        return if (found) arrayOf(tl, tr, br, bl) else null
    }

    private fun isBorderPixel(mask: BooleanArray, w: Int, h: Int, x: Int, y: Int): Boolean {
        if (x == 0 || y == 0 || x == w - 1 || y == h - 1) return true
        for (dy in -1..1) {
            for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                if (!mask[(y + dy) * w + (x + dx)]) return true
            }
        }
        return false
    }

    private fun refineCornersOnEdges(
        corners: Array<PointF>,
        mag: FloatArray,
        mask: BooleanArray,
        w: Int,
        h: Int
    ): Array<PointF> {
        val radius = max(6, min(w, h) / 18)
        return Array(4) { index ->
            val seed = corners[index]
            var best = seed
            var bestScore = -1f
            val cx = seed.x.roundToInt()
            val cy = seed.y.roundToInt()
            for (y in (cy - radius)..(cy + radius)) {
                if (y !in 0 until h) continue
                for (x in (cx - radius)..(cx + radius)) {
                    if (x !in 0 until w) continue
                    if (!mask[y * w + x] || !isBorderPixel(mask, w, h, x, y)) continue
                    val edge = mag[y * w + x]
                    val proximity = 1f - (hypot((x - cx).toDouble(), (y - cy).toDouble())
                        .toFloat() / (radius * 1.5f))
                    val score = edge * (0.65f + 0.35f * proximity.coerceIn(0f, 1f))
                    if (score > bestScore) {
                        bestScore = score
                        best = PointF(x.toFloat(), y.toFloat())
                    }
                }
            }
            best
        }
    }

    private fun sobelMagnitude(src: FloatArray, w: Int, h: Int): FloatArray {
        val mag = FloatArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val gx = -src[(y - 1) * w + (x - 1)] - 2 * src[y * w + (x - 1)] - src[(y + 1) * w + (x - 1)] +
                    src[(y - 1) * w + (x + 1)] + 2 * src[y * w + (x + 1)] + src[(y + 1) * w + (x + 1)]
                val gy = -src[(y - 1) * w + (x - 1)] - 2 * src[(y - 1) * w + x] - src[(y - 1) * w + (x + 1)] +
                    src[(y + 1) * w + (x - 1)] + 2 * src[(y + 1) * w + x] + src[(y + 1) * w + (x + 1)]
                mag[y * w + x] = hypot(gx.toDouble(), gy.toDouble()).toFloat()
            }
        }
        return mag
    }

    private fun otsuThreshold(values: FloatArray): Float {
        val hist = IntArray(256)
        for (v in values) {
            hist[v.roundToInt().coerceIn(0, 255)]++
        }
        val total = values.size
        var sum = 0.0
        for (i in 0..255) sum += i * hist[i]
        var sumB = 0.0
        var wB = 0
        var maxVar = -1.0
        var threshold = 128
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t * hist[t]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > maxVar) {
                maxVar = between
                threshold = t
            }
        }
        return threshold.toFloat()
    }

    private fun percentile(values: FloatArray, p: Float): Float {
        val copy = values.copyOf()
        copy.sort()
        val idx = ((copy.size - 1) * p.coerceIn(0f, 1f)).roundToInt()
        return copy[idx]
    }

    private fun morphClose(mask: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        return morphErode(morphDilate(mask, w, h, radius), w, h, radius)
    }

    private fun morphDilate(mask: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        val out = BooleanArray(mask.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var on = false
                loop@ for (dy in -radius..radius) {
                    val yy = y + dy
                    if (yy !in 0 until h) continue
                    for (dx in -radius..radius) {
                        val xx = x + dx
                        if (xx !in 0 until w) continue
                        if (mask[yy * w + xx]) {
                            on = true
                            break@loop
                        }
                    }
                }
                out[y * w + x] = on
            }
        }
        return out
    }

    private fun morphErode(mask: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        val out = BooleanArray(mask.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var on = true
                loop@ for (dy in -radius..radius) {
                    val yy = y + dy
                    if (yy !in 0 until h) {
                        on = false
                        break
                    }
                    for (dx in -radius..radius) {
                        val xx = x + dx
                        if (xx !in 0 until w || !mask[yy * w + xx]) {
                            on = false
                            break@loop
                        }
                    }
                }
                out[y * w + x] = on
            }
        }
        return out
    }

    private fun largestComponentMask(mask: BooleanArray, w: Int, h: Int): BooleanArray? {
        val labels = IntArray(mask.size)
        var current = 0
        val counts = mutableMapOf<Int, Int>()
        val queueX = IntArray(mask.size)
        val queueY = IntArray(mask.size)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val start = y * w + x
                if (!mask[start] || labels[start] != 0) continue
                current++
                var head = 0
                var tail = 0
                queueX[tail] = x
                queueY[tail] = y
                tail++
                labels[start] = current
                var count = 0
                while (head < tail) {
                    val cx = queueX[head]
                    val cy = queueY[head]
                    head++
                    count++
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nx = cx + dx
                            val ny = cy + dy
                            if (nx !in 0 until w || ny !in 0 until h) continue
                            val ni = ny * w + nx
                            if (!mask[ni] || labels[ni] != 0) continue
                            labels[ni] = current
                            queueX[tail] = nx
                            queueY[tail] = ny
                            tail++
                        }
                    }
                }
                counts[current] = count
            }
        }
        val bestLabel = counts.maxByOrNull { it.value }?.key ?: return null
        return BooleanArray(mask.size) { labels[it] == bestLabel }
    }

    private fun isPlausibleQuad(q: Quad, width: Int, height: Int): Boolean {
        val minSide = min(width, height) * 0.18f
        val sides = listOf(
            distance(q.topLeft, q.topRight),
            distance(q.topRight, q.bottomRight),
            distance(q.bottomRight, q.bottomLeft),
            distance(q.bottomLeft, q.topLeft)
        )
        if (sides.any { it < minSide }) return false

        // Reject crossed / collapsed quads.
        val mid1 = PointF((q.topLeft.x + q.bottomRight.x) / 2f, (q.topLeft.y + q.bottomRight.y) / 2f)
        val mid2 = PointF((q.topRight.x + q.bottomLeft.x) / 2f, (q.topRight.y + q.bottomLeft.y) / 2f)
        if (distance(mid1, mid2) > min(width, height) * 0.25f) return false

        // Require roughly convex order (positive cross products around the ring).
        val pts = arrayOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft)
        var sign = 0
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            val s = if (cross > 0) 1 else if (cross < 0) -1 else 0
            if (s == 0) continue
            if (sign == 0) sign = s
            else if (sign != s) return false
        }
        return true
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

package com.example.util

import android.graphics.Bitmap
import android.graphics.PointF
import kotlin.math.abs
import kotlin.math.max

/** Finds the largest bright page. Falls back to the full image when unsure, so content is never cut. */
object SmartCrop {
    fun full() = DocumentQuad(PointF(0f, 0f), PointF(1f, 0f), PointF(1f, 1f), PointF(0f, 1f))

    fun detect(bitmap: Bitmap): DocumentQuad {
        if (bitmap.width < 20 || bitmap.height < 20) return full()
        val s = 360f / max(bitmap.width, bitmap.height)
        val w = max(20, (bitmap.width * s).toInt())
        val h = max(20, (bitmap.height * s).toInt())
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        val luma = IntArray(w * h) {
            val c = px[it]
            (((c shr 16) and 255) * 3 + ((c shr 8) and 255) * 6 + (c and 255)) / 10
        }

        // Otsu threshold separates the page from the background
        val hist = IntArray(256)
        luma.forEach { hist[it]++ }
        val total = luma.sumOf { it.toDouble() }
        var sumLow = 0.0
        var countLow = 0
        var best = 0.0
        var threshold = 127
        for (t in 0..255) {
            countLow += hist[t]
            sumLow += t.toDouble() * hist[t]
            val countHigh = luma.size - countLow
            if (countLow == 0 || countHigh == 0) continue
            val diff = sumLow / countLow - (total - sumLow) / countHigh
            val score = countLow.toDouble() * countHigh * diff * diff
            if (score > best) {
                best = score
                threshold = t
            }
        }

        val seen = BooleanArray(w * h)
        val stack = IntArray(w * h)
        var bestSize = 0
        var bestCorners = IntArray(4)
        for (start in luma.indices) {
            if (seen[start] || luma[start] <= threshold) continue
            seen[start] = true
            stack[0] = start
            var top = 1
            var size = 0
            val c = intArrayOf(start, start, start, start)
            while (top > 0) {
                val i = stack[--top]
                size++
                val x = i % w
                val y = i / w
                if (x + y < c[0] % w + c[0] / w) c[0] = i
                if (x - y > c[1] % w - c[1] / w) c[1] = i
                if (x + y > c[2] % w + c[2] / w) c[2] = i
                if (x - y < c[3] % w - c[3] / w) c[3] = i
                fun visit(n: Int) {
                    if (!seen[n] && luma[n] > threshold) {
                        seen[n] = true
                        stack[top++] = n
                    }
                }
                if (x > 0) visit(i - 1)
                if (x < w - 1) visit(i + 1)
                if (y > 0) visit(i - w)
                if (y < h - 1) visit(i + w)
            }
            if (size > bestSize) {
                bestSize = size
                bestCorners = c
            }
        }
        if (bestSize < w * h * 0.2f) return full()

        val p = bestCorners.map { PointF((it % w) / (w - 1f), (it / w) / (h - 1f)) }
        var area = 0f
        for (i in 0..3) {
            val a = p[i]
            val b = p[(i + 1) % 4]
            area += a.x * b.y - b.x * a.y
        }
        area = abs(area) / 2f
        val fill = bestSize / max(1f, area * w * h)
        if (area < 0.2f || area > 0.92f || fill < 0.7f || fill > 1.25f) return full()
        return DocumentQuad(p[0], p[1], p[2], p[3])
    }
}

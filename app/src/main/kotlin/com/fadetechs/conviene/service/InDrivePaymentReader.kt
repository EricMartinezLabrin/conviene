package com.fadetechs.conviene.service

import android.graphics.Bitmap
import android.graphics.Color
import com.fadetechs.conviene.core.ScreenText
import kotlin.math.roundToInt

/** Local evidence for the observed green/yellow banknote icon; absence never implies cash. */
internal object InDrivePaymentReader {
    private val fare = Regex("\\bMXN(?:\\s*\\$?\\s*[0-9]|\\s*$)", RegexOption.IGNORE_CASE)
    fun evidence(bitmap: Bitmap, lines: List<ScreenText>): List<ScreenText> {
        val scale = bitmap.width / 720f
        return lines.filter { fare.containsMatchIn(it.text) && it.bounds != null }.mapNotNull { row ->
            val rect = row.bounds!!
            val left = (bitmap.width * 0.60f).roundToInt()
            val right = (bitmap.width * 0.98f).roundToInt().coerceAtMost(bitmap.width)
            val band = maxOf(rect.height, (40 * scale).roundToInt())
            val top = (rect.top - band).coerceAtLeast(0)
            val bottom = (rect.bottom + band).coerceAtMost(bitmap.height)
            if(bottom <= top || right <= left) return@mapNotNull null
            val width = right - left; val height = bottom - top
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, left, top, width, height)
            val visited = BooleanArray(pixels.size)
            val queue = IntArray(pixels.size)
            val candidates = mutableListOf<ScreenText>()
            for(start in pixels.indices) {
                if(visited[start] || !yellow(pixels[start])) continue
                var head = 0; var tail = 1; queue[0] = start; visited[start] = true
                var x0 = start % width; var x1 = x0; var y0 = start / width; var y1 = y0
                while(head < tail) {
                    val p = queue[head++]; val x = p % width; val y = p / width
                    x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y)
                    fun add(n: Int) { if(!visited[n] && yellow(pixels[n])) { visited[n] = true; queue[tail++] = n } }
                    if(x > 0) add(p - 1)
                    if(x + 1 < width) add(p + 1)
                    if(y > 0) add(p - width)
                    if(y + 1 < height) add(p + width)
                }
                val w = x1 - x0 + 1; val h = y1 - y0 + 1
                if(w < 14 * scale || w > 70 * scale || h < 8 * scale || h > 45 * scale || w.toFloat() / h !in 1.3f..3.0f) continue
                if(tail.toFloat() / (w * h) !in 0.35f..0.98f) continue
                if(!green(pixels[((y0 + y1) / 2) * width + (x0 + x1) / 2])) continue
                var greens = 0; var count = 0
                for(y in (y0 - h).coerceAtLeast(0)..(y1 + h).coerceAtMost(height - 1)) {
                    for(x in (x0 - h).coerceAtLeast(0)..(x1 + h).coerceAtMost(width - 1)) {
                        count++; if(green(pixels[y * width + x])) greens++
                    }
                }
                if(greens.toFloat() / count < 0.25f) continue
                candidates += ScreenText("Efectivo", top + y0, left + x0, right = left + x1 + 1, bottom = top + y1 + 1)
            }
            // Multiple lookalike objects in the search region are ambiguous, not proof of payment.
            candidates.singleOrNull()
        }
    }
    private fun yellow(c: Int): Boolean {
        val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
        return r >= 95 && g >= 100 && b < 90 && g >= r * 0.85 && r >= g * 0.4
    }
    private fun green(c: Int): Boolean {
        val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
        return g >= 40 && g > r * 1.25 && g > b * 1.2
    }
}

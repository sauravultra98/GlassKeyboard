package com.glasskeyboard.app.engine

import kotlin.math.abs
import kotlin.math.hypot

/** Where each letter sits, in key widths. Built from the keyboard on screen. */
class KeyMap(val at: Map<Char, FloatArray>) {
    fun near(a: Char, b: Char): Boolean {
        val p = at[a] ?: return false
        val q = at[b] ?: return false
        return hypot(p[0] - q[0], p[1] - q[1]) < 1.45f
    }
}

/** Turns the line a finger draws over the keys into words. */
object Swipe {
    // More points along the line: long words are told apart better
    private const val N = 48

    class Guess(val word: String, val score: Float)

    /** [xs]/[ys] in key widths, like [map]. [bonus] is added for words that fit what was written before. */
    fun decode(dict: Dictionary, extra: List<Pair<String, Int>>, map: KeyMap, xs: FloatArray, ys: FloatArray, bonus: (String) -> Float, limit: Int = 6): List<Guess> {
        if (xs.size < 2) return emptyList()
        val length = length(xs, ys)
        val p = resample(xs, ys, length)
        val corners = corners(p)
        val starts = map.at.filter { hypot(it.value[0] - xs[0], it.value[1] - ys[0]) < 1.35f }.keys
        val out = ArrayList<Guess>()
        val kx = FloatArray(40)
        val ky = FloatArray(40)
        val q = FloatArray(N * 2)
        var before = FloatArray(N)
        var now = FloatArray(N)

        fun consider(word: String, key: String, strength: Int) {
            var n = 0
            for (c in key) {
                val k = map.at[c] ?: return
                if (n > 0 && kx[n - 1] == k[0] && ky[n - 1] == k[1]) continue
                if (n == 40) return
                kx[n] = k[0]; ky[n] = k[1]; n++
            }
            if (n < 2) return
            val end = hypot(kx[n - 1] - xs.last(), ky[n - 1] - ys.last())
            if (end > 1.5f) return
            var ideal = 0f
            for (i in 1 until n) ideal += hypot(kx[i] - kx[i - 1], ky[i] - ky[i - 1])
            if (abs(ideal - length) > maxOf(1.7f, 0.4f * length)) return
            // How well every letter is passed, in order: the cheapest way to visit all keys along the line
            java.util.Arrays.fill(before, 0f)
            for (i in 0 until n) {
                var low = 1e9f
                for (j in 0 until N) {
                    if (before[j] < low) low = before[j]
                    val d = hypot(p[j * 2] - kx[i], p[j * 2 + 1] - ky[i])
                    now[j] = low + (if (d > 1.6f) 50f else maxOf(0f, d - 0.12f))
                }
                val t = before; before = now; now = t
            }
            var miss = before.min()
            if (miss > 40f) return
            miss /= n
            // How well the whole line lies on the word's own line
            resampleInto(kx, ky, n, ideal, q)
            var off = 0f
            for (j in 0 until N) off += hypot(p[j * 2] - q[j * 2], p[j * 2 + 1] - q[j * 2 + 1])
            off /= N
            val start = hypot(kx[0] - xs[0], ky[0] - ys[0])
            // Every sharp turn of the finger should be at one of the word's letters: a turn far from all of them means another word
            var turns = 0f
            for (cn in corners) {
                var near = 1e9f
                for (i in 0 until n) near = minOf(near, hypot(kx[i] - cn[0], ky[i] - cn[1]))
                turns += maxOf(0f, near - 0.55f)
            }
            val s = strength * 0.68f + bonus(word) - off * 95f - miss * 95f - (start + end) * 16f - abs(ideal - length) * 7f - turns * 38f
            out.add(Guess(word, s))
        }
        dict.forEachStarting(starts) { w, k, s -> consider(w, k, s) }
        for ((w, s) in extra) consider(w, Dictionary.fold(w), s)
        out.sortByDescending { it.score }
        val seen = HashSet<String>()
        return out.filter { seen.add(it.word.lowercase()) }.take(limit)
    }

    /** Where the line turns sharply (more than about 60 degrees): the letters a word bends at. */
    private fun corners(p: FloatArray): List<FloatArray> {
        val out = ArrayList<FloatArray>()
        val span = 3
        var last = -10
        for (j in span until N - span) {
            val ax = p[j * 2] - p[(j - span) * 2]; val ay = p[j * 2 + 1] - p[(j - span) * 2 + 1]
            val bx = p[(j + span) * 2] - p[j * 2]; val by = p[(j + span) * 2 + 1] - p[j * 2 + 1]
            val la = hypot(ax, ay); val lb = hypot(bx, by)
            if (la < 0.15f || lb < 0.15f) continue
            val cos = (ax * bx + ay * by) / (la * lb)
            if (cos < 0.5f && j - last > span) { out.add(floatArrayOf(p[j * 2], p[j * 2 + 1])); last = j }
        }
        return out
    }

    private fun length(x: FloatArray, y: FloatArray): Float {
        var l = 0f
        for (i in 1 until x.size) l += hypot(x[i] - x[i - 1], y[i] - y[i - 1])
        return l
    }

    private fun resample(x: FloatArray, y: FloatArray, length: Float) = FloatArray(N * 2).also { resampleInto(x, y, x.size, length, it) }

    private fun resampleInto(x: FloatArray, y: FloatArray, n: Int, length: Float, out: FloatArray) {
        val step = length / (N - 1)
        var i = 1
        var walked = 0f
        for (j in 0 until N) {
            val want = step * j
            while (i < n - 1) {
                val seg = hypot(x[i] - x[i - 1], y[i] - y[i - 1])
                if (walked + seg >= want) break
                walked += seg; i++
            }
            val seg = hypot(x[i] - x[i - 1], y[i] - y[i - 1])
            val t = if (seg <= 0f) 0f else ((want - walked) / seg).coerceIn(0f, 1f)
            out[j * 2] = x[i - 1] + (x[i] - x[i - 1]) * t
            out[j * 2 + 1] = y[i - 1] + (y[i] - y[i - 1]) * t
        }
    }
}

package com.glasskeyboard.app.engine

import java.io.BufferedReader
import java.text.Normalizer
import java.util.PriorityQueue

/** One suggestion. [cost] is how far it is from what was typed (0 = the same letters). */
class Hit(val word: String, val strength: Int, val cost: Float)

/** The words of one language in a letter tree. Nothing changes after loading, so any thread may read it. */
class Dictionary private constructor(
    private val words: Array<String>,
    private val strength: ShortArray,
    private val fixes: Map<String, String>,
    private val next: Map<String, List<String>>,
) {
    // Letter tree: node 0 is the root
    private var letters = CharArray(1 shl 16)
    private var firstChild = IntArray(1 shl 16)
    private var sibling = IntArray(1 shl 16)
    private var best = ShortArray(1 shl 16)
    private var head = IntArray(1 shl 16)          // first word at the node + 1
    private var size = 1
    private val sameKey = IntArray(words.size)     // next word with the same letters + 1
    private val folded = Array(words.size) { "" }
    private val byFirst = HashMap<Char, IntArray>()

    val count get() = words.size

    init {
        val starts = HashMap<Char, ArrayList<Int>>()
        for (i in words.indices) {
            val f = fold(words[i])
            folded[i] = f
            if (f.isEmpty()) continue
            starts.getOrPut(f[0]) { ArrayList() }.add(i)
            var n = 0
            val s = strength[i]
            for (c in f) {
                n = child(n, c, true)
                if (best[n] < s) best[n] = s
            }
            // The list is sorted by strength, so later words go to the end
            if (head[n] == 0) head[n] = i + 1
            else { var w = head[n] - 1; while (sameKey[w] != 0) w = sameKey[w] - 1; sameKey[w] = i + 1 }
        }
        starts.forEach { (c, l) -> byFirst[c] = l.toIntArray() }
    }

    private fun child(node: Int, c: Char, add: Boolean): Int {
        var n = firstChild[node]
        var last = 0
        while (n != 0) { if (letters[n] == c) return n; last = n; n = sibling[n] }
        if (!add) return 0
        if (size == letters.size) {
            val s = size * 2
            letters = letters.copyOf(s); firstChild = firstChild.copyOf(s); sibling = sibling.copyOf(s); best = best.copyOf(s); head = head.copyOf(s)
        }
        n = size++
        letters[n] = c
        if (last == 0) firstChild[node] = n else sibling[last] = n
        return n
    }

    private fun find(key: String): Int {
        var n = 0
        for (c in key) { n = child(n, c, false); if (n == 0) return 0 }
        return n
    }

    private inline fun wordsAt(node: Int, f: (Int) -> Unit) {
        var w = head[node]
        while (w != 0) { f(w - 1); w = sameKey[w - 1] }
    }

    /** Strength of [word] when it is in the dictionary with the same accents (capitals do not matter), else 0. */
    fun strengthOf(word: String): Int {
        val n = find(fold(word))
        var s = 0
        if (n != 0) wordsAt(n) { if (words[it].equals(word, ignoreCase = true)) s = maxOf(s, strength[it].toInt()) }
        return s
    }

    /** The dictionary's own spelling when the only one there is has capitals ("london" -> "London"). */
    fun properCase(word: String): String? {
        val n = find(fold(word))
        var r: String? = null
        if (n != 0) wordsAt(n) { if (r == null && words[it].equals(word, ignoreCase = true)) r = words[it] }
        return r
    }

    /** Some word starts with [prefix]. */
    fun hasPrefix(prefix: String): Boolean = fold(prefix).let { it.isEmpty() || find(it) != 0 }

    fun fix(word: String): String? = fixes[word.lowercase()]
    fun nextWords(prev: String): List<String> = next[prev.lowercase()] ?: next[prev] ?: emptyList()

    fun complete(prefix: String, limit: Int): List<Hit> {
        val key = fold(prefix)
        val n = find(key)
        if (n == 0 || key.isEmpty()) return emptyList()
        return below(n, limit + 1, key.length, 0f).take(limit)
    }

    private fun below(start: Int, limit: Int, depth: Int, cost: Float): List<Hit> {
        val out = ArrayList<Hit>()
        // (strength, node or -(word + 1), depth)
        val q = PriorityQueue<IntArray>(32) { a, b -> b[0] - a[0] }
        q.add(intArrayOf(best[start].toInt(), start, depth))
        while (q.isNotEmpty() && out.size < limit) {
            val e = q.poll()!!
            if (e[1] < 0) { val w = -e[1] - 1; out.add(Hit(words[w], strength[w].toInt(), cost + 0.06f * (e[2] - depth))); continue }
            wordsAt(e[1]) { if (strength[it] > 1) q.add(intArrayOf(strength[it].toInt(), -(it + 1), e[2])) }
            var c = firstChild[e[1]]
            while (c != 0) { q.add(intArrayOf(best[c].toInt(), c, e[2] + 1)); c = sibling[c] }
        }
        return out
    }

    /**
     * Words that [typed] may have been meant to be. [near] says if two letters are neighbours on the keyboard:
     * hitting the key next door is a cheaper mistake.
     */
    fun correct(typed: String, near: (Char, Char) -> Boolean): List<Hit> {
        val t = fold(typed)
        val len = t.length
        if (len == 0 || len > 28) return emptyList()
        val limit = when { len <= 1 -> 0.1f; len == 2 -> 0.75f; len <= 4 -> 1.15f; len <= 7 -> 1.75f; else -> 2.2f }
        val out = ArrayList<Hit>()
        val starts = ArrayList<Pair<Int, Float>>()
        val rows = Array(len + 5) { FloatArray(len + 1) }
        val path = CharArray(len + 5)
        for (i in 1..len) rows[0][i] = rows[0][i - 1] + 0.9f
        fun walk(node: Int, depth: Int) {
            if (depth >= rows.size) return
            var c = firstChild[node]
            while (c != 0) {
                val ch = letters[c]
                path[depth - 1] = ch
                val prev = rows[depth - 1]
                val row = rows[depth]
                row[0] = prev[0] + 0.9f
                var low = row[0]
                for (i in 1..len) {
                    val tc = t[i - 1]
                    var v = prev[i - 1] + if (tc == ch) 0f else (if (near(tc, ch)) 0.6f else 1f) + if (i == 1) 0.25f else 0f
                    // A letter left out (cheaper when it is a double letter)
                    v = minOf(v, prev[i] + if (depth > 1 && path[depth - 2] == ch) 0.3f else 0.75f)
                    // A letter too many
                    v = minOf(v, row[i - 1] + if (i > 1 && t[i - 2] == tc) 0.45f else if (near(tc, ch)) 0.65f else 0.85f)
                    if (i > 1 && depth > 1 && tc == path[depth - 2] && t[i - 2] == ch && tc != ch) v = minOf(v, rows[depth - 2][i - 2] + 0.55f)
                    row[i] = v
                    if (v < low) low = v
                }
                if (row[len] <= limit) {
                    wordsAt(c) { w ->
                        var cost = row[len]
                        if (cost == 0f && !words[w].equals(typed, true)) cost = if (words[w].length == typed.length) 0.08f else 0.05f
                        if (strength[w] > 1 || cost == 0f) out.add(Hit(words[w], strength[w].toInt(), cost))
                    }
                    if (len >= 4 && row[len] in 0.01f..1.1f) starts.add(c to row[len])
                }
                if (low <= limit) walk(c, depth + 1)
                c = sibling[c]
            }
        }
        walk(0, 1)
        // The start of a longer word with a slip in it
        starts.sortBy { it.second * 70 - best[it.first] }
        for ((n, cost) in starts.take(3)) below(n, 2, 0, cost + 0.35f).forEach { out.add(it) }
        return out
    }

    /** Words whose first letter is one of [firsts] (for swiping). */
    fun forEachStarting(firsts: Collection<Char>, f: (word: String, key: String, strength: Int) -> Unit) {
        for (c in firsts) byFirst[c]?.forEach { if (strength[it] > 1) f(words[it], folded[it], strength[it].toInt()) }
    }

    fun top(n: Int): List<String> = words.take(n)

    companion object {
        fun load(dict: BufferedReader, next: BufferedReader?): Dictionary {
            val w = ArrayList<String>(60000)
            val s = ArrayList<Short>(60000)
            val fixes = HashMap<String, String>()
            dict.useLines { lines ->
                for (l in lines) {
                    val t = l.indexOf('\t')
                    if (t > 0) { w.add(l.substring(0, t)); s.add(l.substring(t + 1).toShort()) }
                    else { val g = l.indexOf('>'); if (g > 0) fixes[l.substring(0, g)] = l.substring(g + 1) }
                }
            }
            val nx = HashMap<String, List<String>>()
            next?.useLines { lines -> for (l in lines) { val t = l.indexOf('\t'); if (t > 0) nx[l.substring(0, t)] = l.substring(t + 1).split(' ') } }
            return Dictionary(w.toTypedArray(), s.toShortArray(), fixes, nx)
        }

        private val foldTable = CharArray(0x530) { i ->
            val c = i.toChar().lowercaseChar()
            when (c) {
                'ı' -> 'i'; 'ł' -> 'l'; 'ø' -> 'o'; 'ß' -> 's'; 'æ' -> 'a'; 'œ' -> 'o'; 'đ' -> 'd'; 'й' -> 'й'; 'ё' -> 'е'
                else -> Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0].lowercaseChar()
            }
        }

        /** The plain letters of a word: no capitals, accents, apostrophes or hyphens. */
        fun fold(word: String): String {
            val sb = StringBuilder(word.length)
            for (c in word) when {
                c == '\'' || c == '’' || c == '-' || c in '\u0300'..'\u036f' -> Unit
                c == '\u093c' || c == '\u09bc' || c == '\u200c' || c == '\u200d' || c in '\u064b'..'\u0652' -> Unit
                c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ' -> sb.append('ا')
                c.code < foldTable.size -> sb.append(foldTable[c.code])
                else -> sb.append(c.lowercaseChar())
            }
            return sb.toString()
        }
    }
}

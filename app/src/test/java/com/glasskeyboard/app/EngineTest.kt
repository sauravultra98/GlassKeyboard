package com.glasskeyboard.app

import com.glasskeyboard.app.engine.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Random
import kotlin.math.roundToInt

class EngineTest {
    private val assets = File("src/main/assets")
    private fun dict(id: String) = Dictionary.load(File(assets, "dict/$id.txt").bufferedReader(), File(assets, "next/$id.txt").bufferedReader())

    /** The same places the real keyboard gives the letters. */
    private fun keys(l: Lang): KeyMap {
        val m = HashMap<Char, FloatArray>()
        val units = l.rows.take(2).maxOf { it.size }.coerceAtLeast(10)
        fun put(rows: List<List<String>>) = rows.forEachIndexed { r, row ->
            row.forEachIndexed { i, k -> Dictionary.fold(k).firstOrNull()?.let { c -> m.putIfAbsent(c, floatArrayOf((units - row.size) / 2f + i + .5f, r * 1.36f)) } }
        }
        put(l.rows); l.shifted?.let(::put)
        l.popups.forEach { (k, v) -> val at = m[Dictionary.fold(k).firstOrNull() ?: return@forEach]; if (at != null) v.forEach { s -> if (s.length == 1) Dictionary.fold(s).firstOrNull()?.let { m.putIfAbsent(it, at) } } }
        return KeyMap(m)
    }
    private fun suggester(id: String) = Languages[id].let { Suggester(it, dict(id), UserWords(null), keys(it)) }

    @Test fun everyLanguageCanTypeItsWords() {
        for (l in Languages.all) {
            val d = dict(l.id)
            val can = (l.rows.flatten() + (l.shifted?.flatten() ?: emptyList()) + l.popups.values.flatten()).joinToString("").toSet() + setOf('\'', '-')
            val missing = HashMap<Char, String>()
            for (w in d.top(4000)) for (c in w) if (c.lowercaseChar() !in can && c !in can) missing.putIfAbsent(c, w)
            println("${l.id}: ${d.count} words, not on the keys: ${missing.entries.joinToString { "${it.key}(${"%04x".format(it.key.code)}) in ${it.value}" }}")
            assertTrue("${l.id} $missing", missing.size <= 3)
            l.shifted?.forEachIndexed { i, r -> assertEquals("${l.id} row $i", l.rows[i].size, r.size) }
        }
    }

    @Test fun corrections() {
        val s = suggester("en")
        val want = mapOf("teh" to "the", "helllo" to "hello", "wprld" to "world", "dont" to "don't", "becuase" to "because", "i" to "I", "tommorow" to "tomorrow",
            "thsnk" to "thank", "definately" to "definitely", "Recieve" to "Receive", "london" to "London", "im" to "I'm", "yoi" to "you", "plese" to "please", "monday" to "Monday")
        val bad = want.filter { (a, b) -> s.suggest(a, null, true).auto != b }.map { (a, b) -> "$a -> ${s.suggest(a, null, true).auto}, not $b" }
        println("corrections off: $bad"); assertTrue(bad.toString(), bad.isEmpty())
        val leave = "hello world the keyboard ok lol were its well going android phone cat a us we go".split(" ").mapNotNull { w -> s.suggest(w, null, true).auto?.let { "$w -> $it" } }
        println("changed: $leave"); assertTrue(leave.toString(), leave.isEmpty())
        assertTrue(s.suggest("helo", null, true).words.contains("hello"))
        assertEquals("hel" , s.suggest("hel", null, true).typed)
        assertTrue(s.suggest("keyb", null, false).words.contains("keyboard"))
        assertTrue(s.next("thank").contains("you"))
        val h = suggester("hinglish")
        for (w in "kya hai nahi mujhe tumhe acha theek kaise kar raha ho bhai thank you".split(" ")) assertNull(w, h.suggest(w, null, true).auto)
    }

    @Test fun severalLanguagesAtOnce() {
        assertTrue(Languages.sameAlphabet(Languages["en"], Languages["hinglish"]))
        assertTrue(Languages.sameAlphabet(Languages["ar"], Languages["ur"]))
        assertFalse(Languages.sameAlphabet(Languages["en"], Languages["hi"]))
        val en = Languages["en"]
        val both = Suggester(en, dict("en"), UserWords(null), keys(en), listOf(dict("hinglish")))
        // Hinglish words are known, so they are not "corrected" into English ones
        for (w in "kya nahi mujhe theek kaise".split(" ")) assertNull(w, both.suggest(w, null, true).auto)
        // English still corrects as before
        assertEquals("the", both.suggest("teh", null, true).auto)
        assertTrue(both.suggest("muj", null, false).words.toString(), both.suggest("muj", null, false).words.any { it.startsWith("muj") && it != "muj" })
    }

    @Test fun learns() {
        val f = File.createTempFile("glass", ".txt")
        val u = UserWords(f)
        val s = Suggester(Languages["en"], dict("en"), u, keys(Languages["en"]))
        u.learn(null, "Abhkz", false)
        assertFalse(s.known("Abhkz"))
        u.learn("dear", "Abhkz", false); u.learn("dear", "Abhkz", false)
        assertTrue(s.known("abhkz")); assertEquals("Abhkz", s.next("dear")[0]); assertTrue(s.suggest("abh", null, true).words.contains("Abhkz"))
        u.save(); assertTrue(UserWords(f).all() == listOf("Abhkz"))
        u.forget("abhkz"); assertFalse(s.known("abhkz")); f.delete()
    }

    private fun swipeRate(id: String, words: List<String>, noise: Float): Triple<Float, Float, Long> {
        val s = suggester(id)
        val rnd = Random(7)
        var one = 0; var three = 0; var n = 0; var worst = 0L
        val missed = ArrayList<String>()
        for (w in words) {
            val at = Dictionary.fold(w).mapNotNull { s.keys.at[it] }
            if (at.distinctBy { it[0] to it[1] }.size < 2) continue
            // A finger: aims a little off each key, cuts the corners, never quite still
            val aim = at.map { floatArrayOf(it[0] + rnd.nextGaussian().toFloat() * noise, it[1] + rnd.nextGaussian().toFloat() * noise) }
            val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
            for (i in 1 until aim.size) for (k in 0..11) { val t = k / 12f; xs.add(aim[i - 1][0] * (1 - t) + aim[i][0] * t); ys.add(aim[i - 1][1] * (1 - t) + aim[i][1] * t) }
            xs.add(aim.last()[0]); ys.add(aim.last()[1])
            val sx = FloatArray(xs.size) { i -> (maxOf(0, i - 2)..minOf(xs.size - 1, i + 2)).map { xs[it] }.average().toFloat() + rnd.nextGaussian().toFloat() * .03f }
            val sy = FloatArray(xs.size) { i -> (maxOf(0, i - 2)..minOf(xs.size - 1, i + 2)).map { ys[it] }.average().toFloat() + rnd.nextGaussian().toFloat() * .03f }
            val t0 = System.nanoTime()
            val r = s.swipe(sx, sy, null, false)
            worst = maxOf(worst, System.nanoTime() - t0)
            n++
            if (r.firstOrNull().equals(w, true)) one++ else missed.add("$w:${r.firstOrNull()}")
            if (r.take(3).any { it.equals(w, true) }) three++
        }
        println("swipe $id noise $noise: first ${(100f * one / n).roundToInt()}%, top three ${(100f * three / n).roundToInt()}% of $n, slowest ${worst / 1000000} ms; ${missed.take(12)}")
        return Triple(one.toFloat() / n, three.toFloat() / n, worst)
    }

    @Test fun swiping() {
        for (id in listOf("en", "hinglish", "hi", "es", "ru", "ar")) {
            val top = dict(id).top(600)
            val (a, b, _) = swipeRate(id, top, .22f)
            assertTrue("$id $a $b", a > .6f && b > .75f)
        }
        val (a, b, _) = swipeRate("en", "hello how are you doing today please call me when home tomorrow morning thanks everyone keyboard working great weather meeting office".split(" "), .15f)
        assertTrue("$a $b", a > .8f && b > .9f)
    }
}

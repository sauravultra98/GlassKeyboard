package com.glasskeyboard.app.engine

import java.io.File

/** Words and word pairs picked up while typing. Kept only in the app's private folder. */
class UserWords(private val file: File?) {
    private val words = HashMap<String, Pair<String, Int>>()
    private val pairs = HashMap<String, HashMap<String, Int>>()
    private var dirty = false

    init {
        runCatching {
            file?.takeIf { it.exists() }?.forEachLine { l ->
                val t = l.split('\t')
                if (t[0] == "w" && t.size == 3) words[t[1].lowercase()] = t[1] to t[2].toInt()
                if (t[0] == "p" && t.size == 4) pairs.getOrPut(t[1]) { HashMap() }[t[2]] = t[3].toInt()
            }
        }
    }

    /** A new word counts after it has been typed twice, so a slip is not suggested later. */
    @Synchronized fun strengthOf(w: String): Int = words[w.lowercase()]?.second?.let { if (it < 2) 0 else minOf(190, 110 + it * 8) } ?: 0
    @Synchronized fun complete(prefix: String): List<Hit> {
        val k = Dictionary.fold(prefix)
        return words.values.filter { it.second >= 2 && Dictionary.fold(it.first).startsWith(k) }.map { Hit(it.first, minOf(190, 110 + it.second * 8), 0f) }
    }
    @Synchronized fun next(prev: String): Map<String, Int> = pairs[prev.lowercase()]?.toMap() ?: emptyMap()
    @Synchronized fun list(): List<Pair<String, Int>> = words.values.filter { it.second >= 2 }.map { it.first to minOf(190, 110 + it.second * 8) }
    @Synchronized fun all(): List<String> = words.values.filter { it.second >= 2 }.map { it.first }.sorted()

    @Synchronized fun learn(prev: String?, word: String, known: Boolean, times: Int = 1) {
        if (word.length > 30 || word.isBlank()) return
        if (!known) { val o = words[word.lowercase()]; words[word.lowercase()] = word to ((o?.second ?: 0) + times) }
        if (prev != null) pairs.getOrPut(prev.lowercase()) { HashMap() }.merge(word, 1, Int::plus)
        if (words.size > 6000) words.entries.sortedBy { it.value.second }.take(1000).forEach { words.remove(it.key) }
        if (pairs.size > 6000) pairs.entries.sortedBy { it.value.values.sum() }.take(1000).forEach { pairs.remove(it.key) }
        dirty = true
    }

    @Synchronized fun forget(word: String) {
        words.remove(word.lowercase())
        pairs.values.forEach { m -> m.keys.removeAll { it.equals(word, true) } }
        dirty = true
    }

    @Synchronized fun clear() { words.clear(); pairs.clear(); dirty = true; save() }

    @Synchronized fun save() {
        val file = file ?: return
        if (!dirty) return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.bufferedWriter().use { o ->
                words.values.forEach { o.write("w\t${it.first}\t${it.second}\n") }
                pairs.forEach { (a, m) -> m.forEach { (b, n) -> o.write("p\t$a\t$b\t$n\n") } }
            }
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
            dirty = false
        }
    }
}

/** What the suggestion bar shows. When [auto] is set, space replaces the typed word with it. */
class Suggestions(val typed: String, val words: List<String>, val auto: String? = null)

/** Puts the dictionary, the learned words and the keyboard's shape together.
 *  [extras]: dictionaries of the other chosen languages in the same alphabet, used together with the main one. */
class Suggester(val lang: Lang, val dict: Dictionary, val user: UserWords, @Volatile var keys: KeyMap, val extras: List<Dictionary> = emptyList()) {

    private fun strength(w: String) = maxOf(dict.strengthOf(w), extras.maxOfOrNull { it.strengthOf(w) } ?: 0)
    private fun nextWords(prev: String) =
        if (extras.isEmpty()) dict.nextWords(prev) else (dict.nextWords(prev) + extras.flatMap { it.nextWords(prev) }).distinctBy { it.lowercase() }

    fun inDictionary(w: String) = strength(w) > 1
    fun known(w: String) = inDictionary(w) || user.strengthOf(w) > 0

    private fun context(prev: String?): (String) -> Float {
        val n = nextWords(prev ?: "^")
        val u = if (prev == null) emptyMap() else user.next(prev)
        return { w ->
            val i = n.indexOfFirst { it.equals(w, true) }
            (if (i < 0) 0f else 26f - i * 3) + (u[w]?.let { minOf(40f, 12f + it * 6f) } ?: 0f)
        }
    }

    fun next(prev: String?): List<String> {
        val u = if (prev == null) emptyList() else user.next(prev).entries.filter { it.value >= 2 }.sortedByDescending { it.value }.map { it.key }
        return (u + nextWords(prev ?: "^")).distinctBy { it.lowercase() }.take(3)
    }

    fun suggest(typed: String, prev: String?, correct: Boolean, personal: Boolean = true): Suggestions {
        if (typed.isEmpty()) return Suggestions("", next(prev))
        val bonus = context(prev)
        val score = HashMap<String, Float>()
        val cost = HashMap<String, Float>()
        fun add(h: Hit) {
            val s = h.strength + bonus(h.word) - h.cost * 78f
            if (s > (score[h.word] ?: -1e9f)) { score[h.word] = s; cost[h.word] = h.cost }
        }
        dict.complete(typed, 6).forEach(::add)
        dict.correct(typed, keys::near).forEach(::add)
        if (personal) user.complete(typed).forEach(::add)
        // The other languages: a little behind the main one, so it wins a tie
        for (x in extras) {
            x.complete(typed, 4).forEach { add(Hit(it.word, it.strength - 6, it.cost)) }
            x.correct(typed, keys::near).forEach { add(Hit(it.word, it.strength - 6, it.cost)) }
        }

        val real = maxOf(strength(typed), user.strengthOf(typed))
        val ranked = score.entries.sortedByDescending { it.value }.map { it.key }
        val caps = Caps.of(typed, lang)
        fun shape(w: String) = caps.apply(w, lang)

        var auto: String? = null
        val fix = dict.fix(typed) ?: extras.firstNotNullOfOrNull { it.fix(typed) }
        val oddCaps = typed.drop(1).any { it.isUpperCase() } && !typed.all { !it.isLetter() || it.isUpperCase() }
        if (correct && !oddCaps && typed.none { it.isDigit() }) {
            if (fix != null) auto = shape(fix)
            else if (real <= 1) {
                // "keyb" is on its way to "keyboard": only a small slip may be fixed there
                val started = dict.complete(typed, 1).any { it.strength > 90 }
                val most = if (started) minOf(0.66f, maxCost(typed.length)) else maxCost(typed.length)
                val b = ranked.firstOrNull { w ->
                    val c = cost.getValue(w)
                    val complete = Dictionary.fold(w).length > Dictionary.fold(typed).length + 2
                    !complete && c <= most && score.getValue(w) > 25f && (c >= 0.05f || !w.equals(typed, true))
                }
                // A capital in the middle of a sentence is probably a name
                val name = typed[0].isUpperCase() && prev != null && lang.cased
                if (b != null && (!name || cost.getValue(b) < 0.3f)) auto = shape(b)
            } else dict.properCase(typed)?.let { p -> if (p != typed && typed == typed.lowercase(lang.locale) && strength(typed) >= user.strengthOf(typed)) auto = p }
            if (auto == typed) auto = null
        }
        val out = ArrayList<String>()
        auto?.let { out.add(it) }
        out.add(typed)
        ranked.map(::shape).forEach { if (it !in out) out.add(it) }
        // Middle place first: the word space will write, then the others
        return Suggestions(typed, out.take(3), auto)
    }

    private fun maxCost(n: Int) = when { n <= 2 -> 0.6f; n <= 3 -> 0.8f; n <= 4 -> 1.05f; n <= 7 -> 1.4f; else -> 1.9f }

    fun swipe(xs: FloatArray, ys: FloatArray, prev: String?, personal: Boolean): List<String> {
        val bonus = context(prev)
        val main = Swipe.decode(dict, if (personal) user.list() else emptyList(), keys, xs, ys, bonus)
        if (extras.isEmpty()) return main.map { it.word }
        // Each language guesses on its own; the best guesses of all, the main language first on a tie
        val all = main + extras.flatMap { x -> Swipe.decode(x, emptyList(), keys, xs, ys, bonus).map { Swipe.Guess(it.word, it.score - 0.01f) } }
        return all.sortedByDescending { it.score }.map { it.word }.distinctBy { it.lowercase() }.take(6)
    }
}

/** How a word is written with capitals, to write its replacement the same way. */
enum class Caps {
    NONE, FIRST, ALL;

    fun apply(w: String, lang: Lang): String = when (this) {
        NONE -> w
        FIRST -> if (w.isEmpty()) w else lang.upper(w.take(1)) + w.drop(1)
        ALL -> lang.upper(w)
    }

    companion object {
        fun of(w: String, lang: Lang): Caps = when {
            !lang.cased || w.isEmpty() || !w[0].isUpperCase() -> NONE
            w.length > 1 && w.all { !it.isLetter() || it.isUpperCase() } -> ALL
            else -> FIRST
        }
    }
}

package com.glasskeyboard.app.keyboard

import android.icu.text.BreakIterator
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.glasskeyboard.app.data.Prefs
import com.glasskeyboard.app.engine.Caps
import com.glasskeyboard.app.engine.Lang
import com.glasskeyboard.app.engine.Languages
import com.glasskeyboard.app.engine.Suggester
import com.glasskeyboard.app.engine.Suggestions
import java.util.concurrent.Executor

/**
 * Everything that happens to the text: words being typed, corrections, capitals, deleting and swiping.
 * [background] works out suggestions, [main] brings them back. Knows nothing about drawing.
 */
class Typist(
    private val prefs: Prefs,
    private val connection: () -> InputConnection?,
    private val background: Executor,
    private val main: Executor,
    private val onChange: () -> Unit,
) {
    var lang: Lang = Languages["en"]
    @Volatile var suggester: Suggester? = null
    /** The emoji for a word, set by the keyboard (from the emoji list); null for none. */
    var emojiFor: (String) -> String? = { null }
        set(v) { field = v; refresh() }

    /** 0 off, 1 the next letter, 2 locked. */
    var shift = 0; private set
    var suggestions = Suggestions("", emptyList()); private set
    /** The field takes normal text: words are suggested and swiping works. */
    var predictive = false; private set
    /** Swiping works in any normal text field, also where the app asks for no suggestions (search boxes, many chats). */
    var swipeable = false; private set
    var secret = false; private set
    private var learning = true
    private var searchBox = false
    private val correcting get() = prefs.autoCorrect && !searchBox
    private var inputType = 0

    private val composing = StringBuilder()
    private var swiped = false
    private var prev: String? = null
    private var autoSpace = false
    private var lastSpace = -1000L
    private var lastShift = -1000L
    private var lastEdit = 0L
    private class Undo(val typed: String, val put: String, val after: String)
    private var undo: Undo? = null
    /** A word in the text that was tapped: the bar shows fixes for it. [left] and [right] are its parts before and after the cursor. */
    private class Fix(val word: String, val left: Int, val right: Int, val prev: String?)
    private var fix: Fix? = null

    // Where the cursor should be after our own edits (-1 = the app does not say)
    private var cursor = -1
    private var selection = 0
    private var start = -1
    private var round = 0

    fun begin(info: EditorInfo) {
        inputType = info.inputType
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val v = inputType and InputType.TYPE_MASK_VARIATION
        val text = cls == InputType.TYPE_CLASS_TEXT
        secret = (text && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        val address = text && (v == InputType.TYPE_TEXT_VARIATION_URI || v == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || v == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
        // Many apps (chats, browsers, search boxes) ask for no suggestions only to hide the red underline; Gboard shows them anyway
        val asked = (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0) || (inputType and InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE != 0)
        predictive = text && !secret && !address && prefs.suggestions && (!asked || prefs.suggestEverywhere)
        // Search boxes with their own list: words are offered, but space does not change them
        searchBox = (inputType and InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE != 0) || v == InputType.TYPE_TEXT_VARIATION_FILTER
        swipeable = text && !secret && !address
        learning = prefs.learn && !secret && !address && (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0)
        cursor = info.initialSelEnd
        selection = if (info.initialSelStart >= 0) info.initialSelEnd - info.initialSelStart else 0
        drop()
        shift = 0
        readPrev()
        caps()
        refresh()
    }

    fun end() {
        if (composing.isNotEmpty()) connection()?.finishComposingText()
        drop()
        suggester?.let { s -> background.execute { s.user.save() } }
    }

    /** How well the word being typed goes on with [letter]: the strength of the commonest word it starts (-1: no idea). For taps between two keys. */
    fun fits(letter: String): Int {
        val s = suggester ?: return -1
        if (!predictive || composing.isEmpty()) return -1
        val w = composing.toString() + letter
        return maxOf(s.dict.complete(w, 1).firstOrNull()?.strength ?: 0, s.extras.maxOfOrNull { d -> d.complete(w, 1).firstOrNull()?.strength ?: 0 } ?: 0, s.user.complete(w).maxOfOrNull { it.strength } ?: 0)
    }

    private fun drop() { fix = null; composing.setLength(0); swiped = false; undo = null; autoSpace = false; start = -1 }

    // ---- Writing ----------------------------------------------------------------------------------------------

    private fun put(text: String, compose: Boolean) {
        val ic = connection() ?: return
        fix = null
        val from = if (start >= 0) start else if (cursor < 0) -1 else cursor - maxOf(0, selection)
        if (compose) ic.setComposingText(text, 1) else commit(ic, text)
        cursor = if (from < 0) -1 else from + text.length
        start = if (compose && text.isNotEmpty()) from else -1
        selection = 0
        lastEdit = SystemClock.uptimeMillis()
    }

    /** A long text goes over in pieces: Android drops a message to an app that is too big. */
    private fun commit(ic: InputConnection, text: String) {
        var i = 0
        while (text.length - i > PIECE) {
            // Never between the two halves of an emoji
            val end = i + PIECE - if (text[i + PIECE - 1].isHighSurrogate()) 1 else 0
            ic.commitText(text.substring(i, end), 1)
            // Waits until the app has taken this piece
            ic.getTextBeforeCursor(1, 0)
            i = end
        }
        ic.commitText(if (i == 0) text else text.substring(i), 1)
    }

    private fun batch(f: (InputConnection) -> Unit) {
        val ic = connection() ?: return
        ic.beginBatchEdit()
        try { f(ic) } finally { ic.endBatchEdit() }
    }

    private fun cut(ic: InputConnection, n: Int) {
        fix = null
        ic.deleteSurroundingText(n, 0)
        if (cursor >= 0) cursor = maxOf(0, cursor - n)
        lastEdit = SystemClock.uptimeMillis()
    }

    private fun composable(s: String) = predictive && s.isNotEmpty() &&
        s.all { lang.isWordChar(it) || (composing.isNotEmpty() && it.isDigit()) } && (composing.isNotEmpty() || s[0] != '\'')

    /** A key was typed. [s] already has the right capitals. */
    fun type(s: String) = batch { ic ->
        undo = null
        if (composable(s)) {
            if (swiped) finish(false, " ")
            autoSpace = false
            composing.append(s)
            put(composing.toString(), true)
        } else {
            val ends = s in ENDS
            // After a swiped word, a letter starts a new word (in fields without suggestions letters are not composed)
            if (composing.isNotEmpty()) finish((ends || s == ")") && correcting && !swiped, if (swiped && s.isNotEmpty() && s.all { lang.isWordChar(it) }) " " else "")
            else if ((ends || s == ")") && autoSpace && before(1) == " ") {
                // The space a tapped word brought moves behind the comma
                cut(ic, 1)
                put(if (ends) "$s " else s, false)
                if (s != "," && s != "،" && s != ")") prev = null
                after()
                return@batch
            }
            // A space after . , ! ? when asked for; not inside numbers like 3.5
            val spaced = prefs.punctSpace && predictive && s in ENDS && before(1).let { it.isEmpty() || !it[0].isDigit() }
            put(if (spaced) "$s " else s, false)
            autoSpace = spaced
            if (s != "'" && s != "-") prev = null
        }
        after()
    }

    private fun after() {
        if (shift == 1 && composing.isNotEmpty()) shift = 0
        if (composing.isEmpty()) caps()
        refresh()
    }

    fun space() = batch { ic ->
        val now = SystemClock.uptimeMillis()
        if (composing.isEmpty() && prefs.doubleSpace && !secret && now - lastSpace < 650) {
            val b = before(2)
            if (b.length == 2 && b[1] == ' ' && (b[0].isLetterOrDigit() || lang.isWordChar(b[0]) || b[0] in ")\"”")) {
                cut(ic, 1)
                undo = null
                put(lang.period + " ", false)
                prev = null; lastSpace = -1000; autoSpace = false
                after()
                return@batch
            }
        }
        undo = null
        if (composing.isNotEmpty()) finish(correcting && !swiped, " ") else put(" ", false)
        autoSpace = false
        lastSpace = now
        after()
    }

    /** Ends the word being typed, maybe corrected, and writes [after] behind it. */
    private fun finish(correct: Boolean, after: String) {
        val typed = composing.toString()
        if (typed.isEmpty()) return
        var word = typed
        if (correct) {
            val s = suggestions.takeIf { it.typed == typed } ?: suggester?.suggest(typed, prev, true, learning)
            s?.auto?.let { word = it }
        }
        put(word + after, false)
        composing.setLength(0); swiped = false
        undo = if (word != typed) Undo(typed, word, after) else null
        learn(word)
        prev = word
    }

    private fun learn(word: String, times: Int = 1) {
        val s = suggester ?: return
        if (!learning || word.none { it.isLetter() }) return
        val p = prev
        background.execute { s.user.learn(p, word, s.inDictionary(word), times) }
    }

    /** One of the words in the bar was tapped. */
    fun pick(i: Int) {
        val w = suggestions.words.getOrNull(i) ?: return
        fix?.let { f -> replace(f, w); return }
        if (isEmoji(w)) { pickEmoji(w); return }
        batch {
            val typed = composing.toString()
            put("$w ", false)
            composing.setLength(0); swiped = false; undo = null
            // Choosing exactly what was typed means "yes, this is a word"
            learn(w, if (w == typed) 2 else 1)
            prev = w
            autoSpace = true
            if (shift == 1) shift = 0
            after()
        }
    }

    /** A fix for a tapped word: the whole word goes, the chosen one takes its place. */
    private fun replace(f: Fix, w: String) = batch { ic ->
        ic.deleteSurroundingText(f.left, f.right)
        if (cursor >= 0) cursor = maxOf(0, cursor - f.left)
        put(w, false)
        prev = f.prev
        learn(w)
        prev = w
        after()
    }

    private fun isEmoji(w: String) = w.isNotEmpty() && w.codePointAt(0).let { it >= 0x2190 && !Character.isLetterOrDigit(it) }

    /** The emoji from the bar: the word stays (with its correction), the emoji comes after it. */
    private fun pickEmoji(e: String) = batch {
        val word = suggestions.auto ?: composing.toString()
        put(if (word.isEmpty()) "$e " else "$word $e ", false)
        if (word.isNotEmpty()) learn(word, 1)
        composing.setLength(0); swiped = false; undo = null
        prev = null
        autoSpace = true
        if (shift == 1) shift = 0
        after()
    }

    /** Takes a learned word out again; null when it was not a learned one. */
    fun forget(i: Int): String? {
        val w = suggestions.words.getOrNull(i) ?: return null
        val s = suggester ?: return null
        if (s.user.strengthOf(w) == 0 && s.user.next(prev ?: "").keys.none { it.equals(w, true) }) return null
        s.user.forget(w); s.user.save()
        refresh()
        return w
    }

    /** A line drawn over the keys, in key widths. */
    fun swipe(xs: FloatArray, ys: FloatArray): Boolean {
        val s = suggester ?: return false
        if (!swipeable) return false
        val words = s.swipe(xs, ys, if (composing.isNotEmpty()) composing.toString() else prev, learning)
        if (words.isEmpty()) return false
        batch {
            if (composing.isNotEmpty()) finish(!swiped && correcting, " ")
            else before(1).let { b -> if (b.isNotEmpty() && (b[0].isLetterOrDigit() || lang.isWordChar(b[0]) || b in ENDS || b == ")")) put(" ", false) }
            undo = null; autoSpace = false
            val c = when { !lang.cased || shift == 0 -> Caps.NONE; shift == 2 -> Caps.ALL; else -> Caps.FIRST }
            val shaped = words.map { c.apply(it, lang) }
            composing.append(shaped[0]); swiped = true
            put(shaped[0], true)
            if (shift == 1) shift = 0
            round++
            suggestions = Suggestions(shaped[0], shaped.take(3))
            onChange()
        }
        return true
    }

    @Volatile private var previewing = false

    /** The swipe so far: its best word goes in the bar, nothing is written yet. */
    fun preview(xs: FloatArray, ys: FloatArray) {
        val s = suggester ?: return
        if (!swipeable || previewing) return
        previewing = true
        val n = ++round
        val p = if (composing.isNotEmpty() && !swiped) composing.toString() else prev
        val c = when { !lang.cased || shift == 0 -> Caps.NONE; shift == 2 -> Caps.ALL; else -> Caps.FIRST }
        val l = lang
        background.execute {
            val words = runCatching { s.swipe(xs, ys, p, learning) }.getOrDefault(emptyList())
            previewing = false
            if (words.isNotEmpty()) main.execute { if (n == round) { suggestions = Suggestions("", words.take(3).map { c.apply(it, l) }); onChange() } }
        }
    }

    /** Emoji and pasted text: ends the word without correcting it. */
    fun insert(s: String) = batch {
        undo = null
        if (composing.isNotEmpty()) finish(false, "")
        undo = null
        put(s, false)
        prev = null; autoSpace = false
        after()
    }

    fun enter(info: EditorInfo?) {
        if (composing.isNotEmpty()) batch { finish(false, "") }
        undo = null
        val o = info?.imeOptions ?: 0
        val action = o and EditorInfo.IME_MASK_ACTION
        val plain = o and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0 || action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED
        val ic = connection() ?: return
        when {
            info == null || info.inputType == InputType.TYPE_NULL -> key(KeyEvent.KEYCODE_ENTER)
            info.actionLabel != null && info.actionId != 0 -> ic.performEditorAction(info.actionId)
            plain -> put("\n", false)
            else -> ic.performEditorAction(action)
        }
        prev = null; autoSpace = false
        after()
    }

    // ---- Deleting ---------------------------------------------------------------------------------------------

    fun delete() = batch { ic ->
        val u = undo
        undo = null; autoSpace = false
        if (u != null && composing.isEmpty() && before(u.put.length + u.after.length) == u.put + u.after) {
            // Straight after a correction: take it back, and do not correct this word again
            cut(ic, u.put.length + u.after.length)
            put(u.typed + u.after, false)
            prev = null
            learn(u.typed, 2)
            prev = u.typed
            after()
            return@batch
        }
        var known: String? = null
        when {
            composing.isNotEmpty() -> {
                if (swiped) composing.setLength(0) else composing.setLength(composing.length - Character.charCount(composing.codePointBefore(composing.length)))
                swiped = false
                put(composing.toString(), true)
                if (composing.isEmpty()) { ic.finishComposingText(); start = -1 }
            }
            selection > 0 || !ic.getSelectedText(0).isNullOrEmpty() -> put("", false)
            else -> {
                val t = before(40)
                if (t.isEmpty()) key(KeyEvent.KEYCODE_DEL)
                else { val n = lastPiece(t); cut(ic, n); known = t.dropLast(n); resume(ic, known) }
            }
        }
        if (composing.isEmpty()) readPrev(known)
        after()
    }

    fun deleteWord() = batch { ic ->
        undo = null; autoSpace = false
        if (composing.isNotEmpty()) {
            composing.setLength(0); swiped = false
            put("", true)
            ic.finishComposingText(); start = -1
        } else {
            val t = before(64)
            var i = t.length
            while (i > 0 && t[i - 1].isWhitespace()) i--
            val end = i
            while (i > 0 && (lang.isWordChar(t[i - 1]) || t[i - 1].isDigit())) i--
            if (i == end && i > 0) i -= lastPiece(t.substring(0, i))
            if (t.isEmpty()) key(KeyEvent.KEYCODE_DEL) else cut(ic, t.length - i)
            readPrev(t.substring(0, i))
            after()
            return@batch
        }
        readPrev()
        after()
    }

    /** Length of the last thing a person would call one character: a whole emoji, or one sign of an Indian script. */
    private fun lastPiece(t: String): Int {
        val cp = t.codePointBefore(t.length)
        if (cp in 0x600..0xdff) return 1
        val b = BreakIterator.getCharacterInstance()
        b.setText(t)
        val last = b.last()
        return (last - b.previous()).coerceIn(Character.charCount(cp), t.length)
    }

    /** After deleting back into a word, pick it up again so it gets suggestions. */
    private fun resume(ic: InputConnection, rest: String) {
        if (!predictive || cursor < 0) return
        val w = rest.takeLastWhile { lang.isWordChar(it) }.trimStart('\'')
        if (w.isEmpty() || w.length >= 39 || w.length > cursor) return
        val next = ic.getTextAfterCursor(1, 0)
        if (!next.isNullOrEmpty() && lang.isWordChar(next[0])) return
        // Take the word out and write it back as the word being typed: no counting of places, which some apps
        // report late or wrongly (then the space before the word went with it)
        ic.deleteSurroundingText(w.length, 0)
        cursor -= w.length
        start = -1; selection = 0
        composing.append(w)
        put(w, true)
    }

    // ---- Cursor and capitals ----------------------------------------------------------------------------------

    /** The app reports where the cursor is now. */
    fun moved(oldStart: Int, newStart: Int, newEnd: Int) {
        if (newStart == newEnd && newStart == cursor) { selection = 0; return }
        // A late report about one of our own edits
        if (newStart == newEnd && cursor >= 0 && SystemClock.uptimeMillis() - lastEdit < 500 && (newStart - oldStart).toLong() * (cursor - newStart) >= 0) return
        if (composing.isNotEmpty()) connection()?.finishComposingText()
        drop()
        cursor = newEnd
        selection = newEnd - newStart
        readPrev(); caps()
        if (selection == 0) fix = tapped()
        refresh()
    }

    /** The word the cursor was put in (or just after), when it is long enough to have fixes. */
    private fun tapped(): Fix? {
        if (!predictive || suggester == null) return null
        val ic = connection() ?: return null
        val b = before(48)
        val a = ic.getTextAfterCursor(48, 0)?.toString() ?: ""
        val left = b.takeLastWhile { lang.isWordChar(it) }.trimStart('\'')
        val right = a.takeWhile { lang.isWordChar(it) }.trimEnd('\'')
        val word = left + right
        if (word.length < 2 || left.length >= 47 || right.length >= 47 || word.any { it.isDigit() }) return null
        val p = b.dropLast(left.length).trimEnd(' ').takeLastWhile { lang.isWordChar(it) }.ifEmpty { null }
        return Fix(word, left.length, right.length, p)
    }

    fun arrow(d: Int) {
        if (composing.isNotEmpty()) batch { finish(false, "") }
        key(if (d < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
    }

    fun key(code: Int, meta: Int = 0) {
        val ic = connection() ?: return
        val t = SystemClock.uptimeMillis()
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta))
    }

    fun tapShift() {
        val now = SystemClock.uptimeMillis()
        val quick = now - lastShift < 400
        shift = when {
            shift == 2 -> 0
            quick -> 2
            shift == 1 -> 0
            else -> 1
        }
        lastShift = now
        onChange()
    }

    fun lockShift() { shift = 2; onChange() }

    private fun caps() {
        if (shift == 2) return
        val text = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT
        shift = if (lang.cased && prefs.autoCaps && !secret && text && (connection()?.getCursorCapsMode(inputType) ?: 0) != 0) 1 else 0
    }

    private fun before(n: Int): String = connection()?.getTextBeforeCursor(n, 0)?.toString() ?: ""

    private fun readPrev(known: String? = null) {
        prev = null
        if (!predictive) return
        val t = known ?: before(60)
        val s = t.trimEnd(' ')
        if (s.length < t.length) prev = s.takeLastWhile { lang.isWordChar(it) }.ifEmpty { null }
    }

    fun switchLanguage(l: Lang) {
        if (composing.isNotEmpty()) batch { finish(false, "") }
        undo = null
        lang = l
        shift = 0
        caps()
        refresh()
    }

    // ---- Suggestions ------------------------------------------------------------------------------------------

    private fun refresh() {
        val s = suggester
        val n = ++round
        if (s == null || !predictive) { suggestions = Suggestions("", emptyList()); onChange(); return }
        onChange()
        if (swiped) return
        fix?.let { f ->
            val l = lang
            background.execute {
                // Fixes first; the tapped word itself is left out unless nothing better comes
                val r = s.suggest(f.word.lowercase(l.locale), f.prev, true, false)
                val up = f.word[0].isUpperCase()
                val all = (listOfNotNull(r.auto) + r.words).map { if (up) Caps.FIRST.apply(it, l) else it }.distinct().filter { !it.equals(f.word, true) }
                val shown = Suggestions(f.word, (if (all.isEmpty()) listOf(f.word) else all).take(3))
                main.execute { if (n == round) { suggestions = shown; onChange() } }
            }
            return
        }
        val typed = composing.toString()
        val p = prev
        val quiet = typed.isEmpty() && (!prefs.nextWords || p == null && before(1).isEmpty())
        val up = typed.isEmpty() && shift == 1 && lang.cased
        val l = lang
        background.execute {
            var r = if (quiet) Suggestions("", emptyList()) else s.suggest(typed, p, correcting, learning)
            // An emoji for the word, in the last place of the bar
            if (prefs.emojiSuggest && typed.length >= 3) runCatching { emojiFor(r.auto ?: typed) }.getOrNull()?.let { e -> r = Suggestions(r.typed, r.words.take(2) + e, r.auto) }
            // Next words at the start of a sentence get their capital
            val shown = if (up) Suggestions("", r.words.map { Caps.FIRST.apply(it, l) }) else r
            main.execute { if (n == round) { suggestions = shown; onChange() } }
        }
    }

    private companion object {
        const val PIECE = 30_000  // letters per message
        val ENDS = setOf(".", ",", "!", "?", ";", ":", "।", "۔", "؟", "،")
    }
}

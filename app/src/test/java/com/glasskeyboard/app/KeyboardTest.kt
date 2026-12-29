package com.glasskeyboard.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import android.widget.FrameLayout
import com.glasskeyboard.app.data.Packs
import com.glasskeyboard.app.data.Prefs
import com.glasskeyboard.app.engine.*
import com.glasskeyboard.app.keyboard.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Taps and swipes on the real keyboard view, writing into a real text field. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi", application = Application::class)
class KeyboardTest {
    private lateinit var c: Context
    private lateinit var p: Prefs
    private lateinit var field: EditText
    private lateinit var ic: InputConnection
    private lateinit var info: EditorInfo
    private lateinit var typist: Typist
    private lateinit var v: KeyboardView
    private val acts = ArrayList<String>()

    private val words = HashMap<String, Dictionary>()
    private fun dict(id: String) = words.getOrPut(id) { Dictionary.load(c.assets.open("dict/$id.txt").bufferedReader(), c.assets.open("next/$id.txt").bufferedReader()) }

    @Before fun start() {
        c = RuntimeEnvironment.getApplication()
        p = Prefs.get(c)
        p.sp.edit().clear().commit()
        type(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
    }

    private fun type(inputType: Int, lang: String = "en") {
        field = EditText(c).apply { this.inputType = inputType; layout(0, 0, 1000, 300) }
        info = EditorInfo()
        ic = field.onCreateInputConnection(info)!!
        info.inputType = inputType
        info.initialSelStart = 0; info.initialSelEnd = 0
        val direct = java.util.concurrent.Executor { it.run() }
        typist = Typist(p, { ic }, direct, direct) { sync() }
        v = KeyboardView(c, object : Actions {
            override fun type(s: String) = typist.type(s)
            override fun space() = typist.space()
            override fun enter() = typist.enter(info)
            override fun delete() = typist.delete()
            override fun deleteWord() = typist.deleteWord()
            override fun shift() = typist.tapShift()
            override fun lockShift() = typist.lockShift()
            override fun arrow(d: Int) { acts.add("arrow$d") }
            override fun swipe(xs: FloatArray, ys: FloatArray) { typist.swipe(xs, ys) }
            override fun preview(xs: FloatArray, ys: FloatArray) = typist.preview(xs, ys)
            override fun fits(letter: String) = typist.fits(letter)
            override fun pick(i: Int) = typist.pick(i)
            override fun forget(i: Int) = Unit
            override fun act(name: String) { acts.add(name); if (name in listOf("abc", "sym", "sym2")) v.setKeys(page = name) }
            override fun feedback(kind: Int) = Unit
        })
        typist.lang = Languages[lang]
        v.setKeys(lang = typist.lang)
        lay(v)
        typist.suggester = Suggester(typist.lang, dict(lang), UserWords(null), v.keyMap)
        typist.begin(info)
        sync()
    }
    private fun sync() { if (!::v.isInitialized) return; v.setKeys(lang = typist.lang, shift = typist.shift); v.canSwipe = typist.swipeable; typist.suggestions.let { v.setBar(it.words, it.auto != null) } }
    private fun lay(v: View, w: Int = 1080) { v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); v.layout(0, 0, v.measuredWidth, v.measuredHeight) }

    private var t = 1000L
    private fun touch(a: Int, x: Float, y: Float) { val e = MotionEvent.obtain(t, t, a, x, y, 0); v.dispatchTouchEvent(e); e.recycle() }
    private fun tap(k: String, hold: Long = 0) {
        val (x, y) = v.find(k) ?: error("no key $k on ${v.page}")
        touch(MotionEvent.ACTION_DOWN, x, y)
        if (hold > 0) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(hold))
        touch(MotionEvent.ACTION_UP, x, y)
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 30)
    }
    private fun write(s: String) = s.forEach { tap(if (it == ' ') "space" else it.toString()); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(if (it == ' ') 700 else 30)) }
    private fun swipe(w: String) {
        val pts = w.map { v.find(it.toString())!! }
        touch(MotionEvent.ACTION_DOWN, pts[0].first, pts[0].second)
        for (i in 1 until pts.size) for (k in 1..12) touch(MotionEvent.ACTION_MOVE, pts[i - 1].first + (pts[i].first - pts[i - 1].first) * k / 12, pts[i - 1].second + (pts[i].second - pts[i - 1].second) * k / 12)
        touch(MotionEvent.ACTION_UP, pts.last().first, pts.last().second)
    }
    private val text get() = field.text.toString()

    private fun shot(name: String, view: View = v) {
        val dir = File(System.getProperty("shots")!!).apply { mkdirs() }
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun lightAndDarkLooksAndPacks() {
        val blue = 0xFF2266FF.toInt(); val orange = 0xFFFF8800.toInt(); val green = 0xFF00AA55.toInt()
        p.accent = blue
        assertSame("one look until split", p, p.forDark(true))
        p.day.copyLook(p.night); p.split = true
        assertEquals("the dark look starts as a copy", blue, p.night.accent)
        p.night.accent = orange; p.night.pitchBlack = true
        assertEquals(blue, p.accent); assertFalse(p.pitchBlack)
        assertEquals(orange, Look(c, p.forDark(true), true).p.accent)
        assertEquals("shared settings stay shared", p.autoCorrect, p.night.autoCorrect)
        val saved = Packs.save(c, p.packJson("Test pack"))
        p.accent = green; p.night.accent = green; p.split = false
        p.applyPack(Packs.read(saved)!!)
        assertTrue(p.split); assertEquals(blue, p.accent); assertEquals(orange, p.night.accent); assertTrue(p.night.pitchBlack)
        assertNotNull(Packs.parse(saved.file.readText()))
        assertNull("not a pack", Packs.parse("{\"a\":1}"))
        assertTrue(Packs.list(c).any { it.name == "Test pack" })
        assertTrue(Packs.rename(saved, "  My red look "))
        assertTrue("renamed", Packs.list(c).any { it.name == "My red look" })
        assertFalse("no empty names", Packs.rename(saved, "   "))
    }

    @Test fun resetEachSetting() {
        assertNull("nothing to reset at the start", p.resetFor("glass"))
        p.glass = 80; p.autoCorrect = false; p.icons = "plumpy"
        p.resetFor("glass")!!(); p.resetFor("autoCorrect")!!(); p.resetFor("icons")!!()
        assertEquals(45, p.glass); assertTrue(p.autoCorrect); assertEquals("glass", p.icons)
        assertNull(p.resetFor("glass"))
        // The dark look resets on its own
        p.split = true; p.glass = 70; p.night.glass = 10
        p.night.resetFor("glass")!!()
        assertEquals(45, p.night.glass); assertEquals(70, p.glass)
        assertNull("unknown names do nothing", p.resetFor("nope"))
    }

    @Test fun tappedWordGetsFixes() {
        field.setText("I like teh cat")
        field.setSelection(9)
        typist.moved(0, 9, 9)
        sync()
        val i = typist.suggestions.words.indexOf("the")
        assertTrue("fixes for the tapped word: ${typist.suggestions.words}", i >= 0)
        typist.pick(i)
        assertEquals("I like the cat", text)
    }

    @Test fun deletingKeepsTheSpaceBeforeTheWord() {
        write("hello there ")
        tap("delete"); tap("delete")
        assertEquals("Hello ther", text)
        tap("delete"); tap("delete"); tap("delete"); tap("delete")
        assertEquals("Hello ", text)
        tap("delete")
        assertEquals("Hello", text)
        // The cursor the keyboard knows is wrong (an app that reports late): the space must still stay
        field.setText("good morning")
        field.setSelection(12)
        typist.moved(0, 14, 14)
        field.setSelection(12)
        tap("delete"); tap("delete")
        assertEquals("good morni", text)
    }

    /** Like many apps: inside a batch edit, reading the text gives what it was before the batch began. */
    private class Stale(base: InputConnection) : android.view.inputmethod.InputConnectionWrapper(base, true) {
        private var depth = 0
        private var before: CharSequence? = null
        override fun beginBatchEdit(): Boolean { if (depth++ == 0) before = super.getTextBeforeCursor(1000, 0); return super.beginBatchEdit() }
        override fun endBatchEdit(): Boolean { if (--depth == 0) before = null; return super.endBatchEdit() }
        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? = before?.let { it.subSequence(maxOf(0, it.length - n), it.length) } ?: super.getTextBeforeCursor(n, flags)
    }

    @Test fun deletingKeepsTheSpaceWhenTheAppReportsOldText() {
        ic = Stale(ic)
        field.setText("hello world")
        field.setSelection(11)
        typist.moved(0, 11, 11)
        tap("delete"); assertEquals("hello worl", text)
        tap("delete"); assertEquals("hello wor", text)
        tap("delete"); tap("delete"); tap("delete"); assertEquals("hello ", text)
        tap("delete"); assertEquals("hello", text)
        tap("delete"); assertEquals("hell", text)
    }

    @Test fun swipeTrailPicture() {
        val pts = "hello".map { v.find(it.toString())!! }
        touch(MotionEvent.ACTION_DOWN, pts[0].first, pts[0].second)
        for (i in 1 until pts.size) for (k in 1..12) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(9))
            touch(MotionEvent.ACTION_MOVE, pts[i - 1].first + (pts[i].first - pts[i - 1].first) * k / 12, pts[i - 1].second + (pts[i].second - pts[i - 1].second) * k / 12)
        }
        sync()
        shot("swipe_trail")
        assertTrue("words show while swiping", typist.suggestions.words.isNotEmpty())
        touch(MotionEvent.ACTION_UP, pts.last().first, pts.last().second)
    }

    @Test fun liquidGlassPictures() {
        for (dark in listOf(false, true)) for ((name, keys, back) in listOf(Triple("half", 50, 50), Triple("full", 100, 100))) {
            p.sp.edit().clear().commit()
            p.mode = if (dark) 2 else 1
            p.liquid = keys; p.liquidBg = back
            v.setLook(Look.of(c, p)); lay(v)
            shot("look_liquid_${name}_" + if (dark) "dark" else "light")
        }
        p.sp.edit().clear().commit()
        p.applyPack(Packs.builtIn()[0].second)
        for (dark in listOf(false, true)) { p.mode = if (dark) 2 else 1; v.setLook(Look.of(c, p)); lay(v); shot("look_liquid_crimson_" + if (dark) "dark" else "light") }
    }

    @Test fun tapBetweenKeysMakesAWord() {
        write("q")
        val (yx, yy) = v.find("y")!!; val (ux, _) = v.find("u")!!
        // Inside y, near its edge with u: "qy" starts no word, "qu" does
        val x = yx + (ux - yx) * .4f
        touch(MotionEvent.ACTION_DOWN, x, yy); touch(MotionEvent.ACTION_UP, x, yy)
        assertEquals("Qu", text)
        p.smartTouch = false
        write(" q")
        touch(MotionEvent.ACTION_DOWN, x, yy); touch(MotionEvent.ACTION_UP, x, yy)
        assertTrue("off: the key under the finger: $text", text.endsWith("qy") || text.endsWith("Qy"))
    }

    @Test fun packPreviewLeavesSettingsAlone() {
        p.accent = 0xFF2266FF.toInt()
        val s = Prefs.scratch(c)
        s.applyPack(Packs.builtIn()[0].second)
        assertEquals("the real settings stay", 0xFF2266FF.toInt(), p.accent)
        assertEquals("crimson", s.preset)
        v.setLook(Look(c, s.forDark(true), true)); lay(v)
        shot("pack_preview_dark")
    }

    @Test fun thickSwipeTrailPicture() {
        p.trailWidth = 200
        v.setLook(Look.of(c, p)); lay(v)
        val pts = "keyboard".map { v.find(it.toString())!! }
        touch(MotionEvent.ACTION_DOWN, pts[0].first, pts[0].second)
        for (i in 1 until pts.size) for (k in 1..10) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(6))
            touch(MotionEvent.ACTION_MOVE, pts[i - 1].first + (pts[i].first - pts[i - 1].first) * k / 10, pts[i - 1].second + (pts[i].second - pts[i - 1].second) * k / 10)
        }
        shot("swipe_trail_thick")
        touch(MotionEvent.ACTION_UP, pts.last().first, pts.last().second)
    }

    @Test fun spaceBarPops() {
        p.spacePop = true
        v.setLook(Look.of(c, p)); lay(v)
        val (x, y) = v.find("space")!!
        touch(MotionEvent.ACTION_DOWN, x, y)
        shot("space_bubble")
        touch(MotionEvent.ACTION_UP, x, y)
    }

    @Test fun iconNamesFromALauncherPack() {
        val x = android.util.Xml.newPullParser()
        x.setInput("<resources><category title=\"A\"/><item drawable=\"camera\"/><item component=\"b\" drawable=\"maps\"/><item drawable=\"camera\"/><item component=\"c\"/></resources>".reader())
        val names = LinkedHashSet<String>()
        com.glasskeyboard.app.data.LauncherIcons.read(x, names)
        assertEquals(listOf("camera", "maps"), names.toList())
    }

    @Test fun rainbowTrailPicture() {
        p.trailColor = 2
        v.setLook(Look.of(c, p)); lay(v)
        val pts = "glass".map { v.find(it.toString())!! }
        touch(MotionEvent.ACTION_DOWN, pts[0].first, pts[0].second)
        for (i in 1 until pts.size) for (k in 1..10) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(6))
            touch(MotionEvent.ACTION_MOVE, pts[i - 1].first + (pts[i].first - pts[i - 1].first) * k / 10, pts[i - 1].second + (pts[i].second - pts[i - 1].second) * k / 10)
        }
        shot("swipe_trail_rainbow")
        touch(MotionEvent.ACTION_UP, pts.last().first, pts.last().second)
    }

    @Test fun suggestionsInAppsThatAskForNone() {
        type(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        write("keyb")
        assertTrue("words also where the app asks for none: ${typist.suggestions.words}", typist.suggestions.words.isNotEmpty())
        // A search box: words are offered, but space keeps what was typed
        type(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE)
        write("wprld ")
        assertEquals("wprld ", text)
        p.suggestEverywhere = false
        type(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        write("keyb")
        assertTrue("off when asked", typist.suggestions.words.isEmpty())
    }

    @Test fun codesFromCopiedText() {
        assertEquals("482913", Otp.find("482913 is your verification code. Do not share it."))
        assertEquals("482913", Otp.find("Rs. 5,000 debited from a/c XX1234. OTP for the payment is 482913, valid 10 min"))
        assertEquals("123456", Otp.find("G-123456 is your Google verification code."))
        assertEquals("938271", Otp.find("Your login code: 938 271"))
        assertEquals("4821", Otp.find(" 4821 "))
        assertNull("no code word", Otp.find("Meet at 1830 near gate 4"))
        assertNull("a phone number is not a code", Otp.find("Call me on 9876543210 for the code"))
    }

    @Test fun copiedCodeAndPasswordsInTheBar() {
        v.chip = "482913"
        shot("bar_copied_code")
        v.chip = "https://github.com/sauravultra98/Gla…"
        shot("bar_copied_text")
        tap("chip_close"); assertEquals("chip_close", acts.last())
        tap("chip"); assertEquals("chip", acts.last())
        v.chip = null
        v.covered = true
        shot("bar_covered_for_passwords")
        val m = v.barMiddle()
        assertTrue("room between the grid and the microphone: $m", m.width() > 600 && m.left > 0)
    }

    @Test fun screenshotChipHasNoAccent() {
        p.mode = 1; p.plain = true
        fun middle(): Int {
            v.setLook(Look.of(c, p)); lay(v); v.chip = "Screenshot"
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            val (x, y) = v.find("chip")!!
            // Inside the pill, above its text
            return b.getPixel(x.toInt(), (y - v.barMiddle().height() * .26f).toInt())
        }
        p.accent = 0xFF2266FF.toInt(); p.colorSource = 2; p.accentOnly = true
        val blue = middle(); shot("bar_screenshot")
        p.accent = 0xFFFF2200.toInt()
        assertEquals("the pill is the same with any theme colour", blue, middle())
        // Also when the buttons themselves are in the theme colour
        p.barFill = 1; val red = middle(); p.accent = 0xFF2266FF.toInt()
        assertEquals("not in the theme colour with coloured buttons", red, middle())
        p.barFill = 2; middle(); shot("bar_screenshot_outline")
    }

    @Test fun deletedScreenshotsStayAway() {
        val now = System.currentTimeMillis() / 1000
        com.glasskeyboard.app.data.Shots.dismiss(c)
        assertTrue("remembered", p.sp.getLong(com.glasskeyboard.app.data.Shots.GONE, 0L) >= now)
    }

    @Test fun typesAndCorrects() {
        assertEquals("starts with a capital", 1, typist.shift)
        write("hello wprld ")
        assertEquals("Hello world ", text)
        tap("delete"); assertEquals("delete takes the correction back", "Hello wprld ", text)
        write("i dont know"); tap("."); assertEquals("Hello wprld I don't know.", text)
        write(" t"); assertEquals("Hello wprld I don't know. T", text)
    }

    @Test fun longLogIsKeptAndPasted() {
        val log = (1..12_000).joinToString("\n") { "12-27 10:15:$it E/App: 😀 something failed" }
        assertTrue("long enough to need pieces", log.length > 400_000)
        val store = com.glasskeyboard.app.data.ClipStore.get(c)
        store.add(log)
        assertTrue("kept whole", store.list().any { it.text == log })
        // A box of one line takes 5,000 letters at most: Android's own limit
        type(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        typist.insert(log)
        assertEquals("pasted whole", log.length, text.length)
        assertTrue("pasted unchanged", text == log)
        for (i in 1..10) store.add("$i$log")
        assertTrue("old long texts make way", store.list().sumOf { it.text.length } <= 3_000_000)
        store.clear()
    }

    @Test fun suggestions() {
        write("keyb"); assertTrue(typist.suggestions.words.toString(), typist.suggestions.words.contains("Keyboard"))
        shot("suggest")
        tap("Keyboard"); assertEquals("Keyboard ", text)
        tap(","); assertEquals("the space moves behind the comma", "Keyboard, ", text)
        write("thank "); assertEquals("you", typist.suggestions.words[0])
    }

    @Test fun deleting() {
        write("hello there"); tap("delete"); tap("delete"); assertEquals("Hello the", text)
        typist.deleteWord(); assertEquals("Hello ", text)
        typist.insert("👨‍👩‍👧"); tap("delete"); assertEquals("a family emoji goes in one", "Hello ", text)
        tap("delete"); tap("delete"); assertEquals("Hell", text)
        write("o"); assertEquals("Hello", text); tap("delete", 2500); assertEquals("", text)
    }

    @Test fun swiping() {
        swipe("hello"); assertEquals("Hello", text)
        swipe("how"); swipe("are"); swipe("you"); assertEquals("Hello how are you", text)
        tap("delete"); assertEquals("delete removes a swiped word", "Hello how are ", text)
        swipe("they"); tap("?"  .let { if (v.find(it) == null) "." else it }); assertEquals("Hello how are they.", text)
        write("x"); assertEquals("Hello how are they.x", text.lowercase().replaceFirst("h", "H"))
    }

    @Test fun emojiSuggestion() {
        typist.emojiFor = { if (it.equals("pizza", true)) "🍕" else null }
        write("pizza")
        val i = typist.suggestions.words.indexOf("🍕")
        assertTrue(typist.suggestions.words.toString(), i >= 0)
        typist.pick(i)
        assertEquals("Pizza 🍕 ", text)
    }

    @Test fun slowSwipeStart() {
        // The finger leaves "h" slowly, longer than the hold time, before drawing the rest: still a swipe, no symbol menu
        val pts = "hello".map { v.find(it.toString())!! }
        touch(MotionEvent.ACTION_DOWN, pts[0].first, pts[0].second)
        for (k in 1..6) { touch(MotionEvent.ACTION_MOVE, pts[0].first + (pts[1].first - pts[0].first) * k / 12, pts[0].second + (pts[1].second - pts[0].second) * k / 12); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120)) }
        for (k in 7..12) touch(MotionEvent.ACTION_MOVE, pts[0].first + (pts[1].first - pts[0].first) * k / 12, pts[0].second + (pts[1].second - pts[0].second) * k / 12)
        for (i in 2 until pts.size) for (k in 1..12) touch(MotionEvent.ACTION_MOVE, pts[i - 1].first + (pts[i].first - pts[i - 1].first) * k / 12, pts[i - 1].second + (pts[i].second - pts[i - 1].second) * k / 12)
        touch(MotionEvent.ACTION_UP, pts.last().first, pts.last().second)
        assertEquals("Hello", text)
    }

    @Test fun holdsSymbolsAndShift() {
        fun rest() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        rest(); tap("shift"); assertEquals(0, typist.shift); rest()
        tap("a", 400); assertEquals("@", text)
        tap("shift"); tap("shift"); assertEquals(2, typist.shift); write("ok"); assertEquals("@OK", text)
        rest(); tap("shift"); tap("sym"); assertEquals("sym", v.page); shot("symbols"); tap("₹"); assertEquals("@OK₹", text)
        tap("sym2"); tap("€"); tap("abc"); assertEquals("abc", v.page)
        val (x, y) = v.find("e")!!
        touch(MotionEvent.ACTION_DOWN, x, y); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)); shot("hold"); touch(MotionEvent.ACTION_MOVE, x + 130, y - 100); touch(MotionEvent.ACTION_UP, x + 130, y - 100)
        assertEquals("@OK₹€é", text)
    }

    @Test fun doubleSpaceAndCursor() {
        write("hi"); tap("space"); tap("space"); assertEquals("Hi. ", text)
        val (x, y) = v.find("space")!!
        touch(MotionEvent.ACTION_DOWN, x, y); for (i in 1..20) touch(MotionEvent.ACTION_MOVE, x - i * 10, y); touch(MotionEvent.ACTION_UP, x - 200, y)
        assertTrue(acts.count { it == "arrow-1" } in 3..8); assertEquals("Hi. ", text)
    }

    @Test fun secretFieldsLearnNothing() {
        type(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        assertFalse(typist.predictive); assertTrue(typist.secret)
        write("teh dont"); assertEquals("teh dont", text); assertTrue(typist.suggestions.words.isEmpty()); assertTrue(typist.suggester!!.user.all().isEmpty())
    }

    @Test fun otherLanguages() {
        type(InputType.TYPE_CLASS_TEXT, "hi")
        for (k in listOf("न", "म", "स", "्", "त", "े")) tap(k)
        assertEquals("नमस्ते", text); assertNull("a real word stays", typist.suggestions.auto)
        shot("hindi"); tap("delete"); assertEquals("नमस्त", text)
        for (id in listOf("ar", "ru", "de", "ta", "ur", "bn")) { type(InputType.TYPE_CLASS_TEXT, id); shot("lang_$id") }
        type(InputType.TYPE_CLASS_TEXT, "hinglish"); write("kya haal hai "); assertEquals("kya haal hai ", text)
        type(InputType.TYPE_CLASS_TEXT, "en"); write("keyb "); assertEquals("half a word is left alone", "keyb ", text)
    }

    @Test fun looks() {
        fun look(name: String, dark: Boolean, f: Prefs.() -> Unit) {
            p.sp.edit().clear().commit(); p.mode = if (dark) 2 else 1; p.f(); v.setLook(Look.of(c, p)); lay(v); shot("look_$name")
        }
        v.setKeys(shift = 0)
        look("light", false) {}
        look("plumpy_labels", false) { icons = "plumpy" }
        look("plumpy_labels_dark", true) { icons = "plumpy" }
        look("key_width_70", false) { keyWidth = 70 }
        look("plates_circle_border", true) { applyPack(Packs.builtIn()[0].second); mode = 2; night.apply { plates = "label,shift,delete,enter,emoji"; plateShape = 2; plateBorder = true; plateAlpha = 40 } }
        look("emoji_row_hints", false) { emojiRow = true; hintSize = 150; hintPlace = 1; topPad = 20 }
        assertNotNull(v.find("emo:😂"))
        look("hints_bottom_dark", true) { hintPlace = 3; hintSize = 130 }
        look("bar_small_circles_padded", false) { barStyle = 1; barButtons = 2; barFill = 2; barFillCentre = 2; barRing = 70; barRingLine = 250; barPad = 8 }
        look("plumpy_body_red", false) { icons = "plumpy"; iconBody = 200; iconBodyColor = 0xFFE53935.toInt() }
        look("plumpy_no_body_dark", true) { icons = "plumpy"; iconBody = 0 }
        look("plates_liquid_dark", true) { applyPack(Packs.builtIn()[0].second); mode = 2; night.apply { plateShape = 2; plateLiquid = 90; platePad = 14 } }
        look("plates_offset", false) { icons = "plumpy"; plates = "label,shift,delete,enter,emoji"; plateShift = 25 }
        for (s in 0..2) look("plates_all_$s", true) { icons = "plumpy"; plates = "label,shift,delete,enter,emoji,space"; plateShape = s; logo = "google" }
        look("space_plate_text", false) { plates = "space"; plateShape = 2; logo = "text"; logoText = "Hello" }
        fun space(f: Prefs.() -> Unit): Prefs.() -> Unit = {
            val b = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
            for (x in 0 until 400) for (y in 0 until 100) b.setPixel(x, y, if ((x / 25 + y / 25) % 2 == 0) 0xFF1565C0.toInt() else 0xFFFFC107.toInt())
            spaceFile.parentFile?.mkdirs(); spaceFile.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            spaceFill = 3; f()
        }
        look("space_picture", false, space {})
        look("space_picture_part", false, space { spaceX = 0; spaceY = 1000; spaceZoom = 300 })
        look("space_picture_faint_blurred", false, space { spaceAlpha = 50; spaceBlur = 60 })
        fun keysPic(f: Prefs.() -> Unit): Prefs.() -> Unit = {
            val b = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
            for (x in 0 until 800) for (y in 0 until 600) b.setPixel(x, y, android.graphics.Color.rgb(x * 200 / 800, 60 + y * 120 / 600, if ((x / 100 + y / 100) % 2 == 0) 200 else 90))
            keysFile.parentFile?.mkdirs(); keysFile.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            keysPic = 1; f()
        }
        look("keys_picture_across", false, keysPic {})
        look("keys_picture_each_letters", true, keysPic { keysPic = 2; keysPicOn = 1; keysZoom = 200; keysX = 0 })
        look("keys_picture_faint_blurred", false, keysPic { keysAlpha = 45; keysBlur = 60 })
        look("like_space_all", false) { likeKeys = true; likeColoured = true; likeBar = true }
        look("like_space_all_dark_filled", true) { likeKeys = true; likeColoured = true; likeBar = true; badgeStyle = 1; spaceRound = 100 }
        look("like_space_accent_no_badge", true) { likeColoured = true; likeBar = true; badge = false; spaceFill = 1 }
        look("like_space_picture", false, space { likeKeys = true; likeColoured = true; likeBar = true })
        look("like_space_no_logo", false, space { likeKeys = true; likeBar = true; likeText = false; spaceBlur = 50 })
        look("like_space_behind", false, space { likeKeys = true; likeBar = true; likeBack = true })
        look("like_space_behind_glass_keys_dark", true, space { likeBack = true; spaceBlur = 40 })
        look("like_space_behind_accent", false) { likeBack = true; spaceFill = 1 }
        look("like_space_behind_plain", false) { likeBack = true }
        look("plates_square", false) { plates = "label,shift,delete,enter"; plateShape = 1 }
        look("key_width_130_height_80", false) { keyWidth = 130; keyHeight = 80 }
        look("translucent_glass_off_dark", true) { glassOn = false; keyClear = 100; preset = "crimson" }
        look("plumpy_crimson_dark", true) { applyPack(Packs.builtIn()[0].second); mode = 2 }
        look("bar_solid_gradient_buttons", false) { barStyle = 2; barButtons = 2; barFill = 5; barFillCentre = 6 }
        look("bar_fade_neon", true) { barStyle = 5; barButtons = 2; barFill = 7; barFillCentre = 8; barSideSize = 70; barIconSize = 130 }
        look("translucent_keys", false) { keyClear = 100 }
        look("translucent_keys_dark", true) { keyClear = 70 }
        look("coloured_keys_own", false) { accentKeyColor = 0xFF2E7D32.toInt(); accentKeyText = 0xFFFFEB3B.toInt() }
        look("space_solid", false) { spaceGlass = 1; keyClear = 80 }
        look("bar_icons_big", false) { barIconSize = 150; barButtons = 2 }
        look("border_exact_035", true) { borderExact = 35; border = 1; borderStyle = 1 }
        look("dark", true) {}
        look("black", true) { pitchBlack = true }
        look("ocean_squircle_plump", false) { preset = "ocean"; shape = "squircle"; icons = "plump"; logo = "nature" }
        look("sunset_leaf_dark", true) { preset = "sunset"; shape = "leaf"; roundness = 80; icons = "solid"; logo = "text"; logoText = "Glass"; border = 50 }
        look("own_colour", false) { colorSource = 2; accent = 0xFF7C4DE0.toInt(); tint = 100; shape = "circle"; logo = "language"; icons = "duo" }
        look("clear_cut", true) { preset = "aurora"; glass = 95; frost = 0; shape = "cut"; borderColor = 0xFF12897F.toInt(); special = 1; spaceFill = 1; icons = "line" }
        look("one_hand", false) { oneHand = 1; numberRow = false; height = 85 }
        look("g_plate", false) { logo = "google" }
        look("g_plate_dark", true) { logo = "google" }
        look("g_plain_glow_dark", true) { logo = "google"; badge = false; border = 40; borderStyle = 2 }
        look("solid_letters_deep", false) { border = 40; borderStyle = 1; borderOn = 1; depth = 100 }
        look("flat", false) { depth = 0 }
        look("accent_only", false) { colorSource = 2; accent = 0xFF1467C8.toInt(); accentOnly = true }
        look("black_keys", true) { pitchBlack = true; blackKeys = true; border = 30; icons = "plumpy" }
        look("glass_off_plumpy", false) { glassOn = false; icons = "plumpy"; logo = "smile"; tools = "translate,clip,emoji,gif,undo" }
        look("plumpy_dark_bold", true) { icons = "plumpy"; fontBold = true; font = "sans-serif-condensed" }
        look("plain_white_plumpy", false) { plain = true; icons = "plumpy"; logo = "google"; badgeStyle = 1; roundAccent = true; emojiKey = false; iconSize = 120 }
        look("plain_black_plumpy", true) { plain = true; icons = "plumpy"; keyDark = 70; badgeStyle = 2; logo = "smile"; tools = "clip,emoji,translate,undo" }
        look("light_grey_keys", false) { keyLight = 60; border = 8; icons = "plumpy" }
        look("plumpy_light_no_ends", false) { icons = "plumpy"; barGrid = false; barMic = false; border = -100 }
        look("plumpy_dark", true) { icons = "plumpy" }
        look("plumpy_light", false) { icons = "plumpy" }
        look("glass_bar_thin_border", false) { barStyle = 1; border = 6; accentSat = 40 }
        look("bar_all_colour", false) { barButtons = 2; barFill = 1; barFillCentre = 1 }
        look("bar_all_outline_dark", true) { barButtons = 2; barFill = 2; barFillCentre = 2; icons = "plumpy" }
        look("bar_none_dark", true) { barButtons = 0 }
        look("bar_centre_tinted_big", false) { barButtons = 3; barFillCentre = 4; iconSize = 160 }
        look("bar_all_colour_plumpy_big", false) { barButtons = 2; barFill = 1; barFillCentre = 3; icons = "plumpy"; iconSize = 150 }
        look("aurora_light", false) { icons = "aurora" }
        look("pitch_black_light_keys", true) { pitchBlack = true; keyDark = 0 }
        look("pitch_black_keys_grey", true) { pitchBlack = true; blackKeys = true; keyBlack = 55; border = 10 }
        look("space_corners_20", false) { spaceRound = 20 }
        look("glass_light_only_dark", true) { glassWhen = 1; depthWhen = 1 }
        look("crimson_light", false) { applyPack(Packs.builtIn()[0].second) }
        for (dark in listOf(false, true)) {
            val n = if (dark) "dark" else "light"
            val pack = Packs.builtIn()[1].second
            look("liquid_theme_$n", dark) { applyPack(pack) }
            // tries
            look("liquid_try_filled_$n", dark) { applyPack(pack); forDark(dark).special = 0 }
            look("liquid_try_clearer_$n", dark) { applyPack(pack); forDark(dark).keyClear = 65; forDark(dark).shape = "rounded"; forDark(dark).prism = 100 }
            look("liquid_try_bar_$n", dark) { applyPack(pack); forDark(dark).barStyle = 0; forDark(dark).barButtons = 2; forDark(dark).barFillCentre = 0; forDark(dark).shape = "circle" }
        }
        look("crimson_dark", true) { applyPack(Packs.builtIn()[0].second) }
        v.navInset = 130
        look("crimson_dark_navbar", true) { applyPack(Packs.builtIn()[0].second) }
        look("crimson_light_navbar", false) { applyPack(Packs.builtIn()[0].second) }
        v.navInset = 0
        look("glow_big_accent_glow", false) { glowSize = 200; accentGlow = 90 }
        look("space_pack_icon_big", false) { logo = "icon:palette"; logoSize = 150; icons = "aurora" }
        look("separate_dark_look", true) { split = true; night.preset = "sunset"; night.shape = "pill"; night.icons = "plumpy"; night.accent = 0xFF22AA66.toInt(); night.colorSource = 2 }
        look("separate_light_look", false) { split = true; night.preset = "sunset"; night.shape = "pill" }
        look("bar_split_big_icons", false) { barButtons = 2; barFill = 1; barFillCentre = 3; iconSize = 160 }
        look("aurora_dark", true) { icons = "aurora"; barButtons = 2; barFill = 3 }
        look("monet_tint_theme", false) { monetTint = true; monetLevel = 60 }
        look("monet_tint_own_accent_dark", true) { monetTint = true; monetLevel = 50; monetAccent = false }
        look("popup", false) {}; v.find("g")!!.let { (x, y) -> touch(MotionEvent.ACTION_DOWN, x, y); shot("look_popup_g"); touch(MotionEvent.ACTION_UP, x, y) }
        look("resize", false) {}; v.startResize(); lay(v); shot("look_resize_mode"); v.stopResize()
        // A photo behind the glass
        val photo = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint()
        for (i in 0 until 12) for (j in 0 until 12) { paint.color = android.graphics.Color.HSVToColor(floatArrayOf((i * 31 + j * 17) % 360f, .7f, .9f)); Canvas(photo).drawRect(i * 75f, j * 75f, i * 75f + 75, j * 75f + 75, paint) }
        p.photoFile.parentFile!!.mkdirs(); p.photoFile.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        look("photo", false) { this.photo = true; frost = 60; photoDim = 0; glass = 60; spaceFill = 0 }
        v.setKeys(page = "num"); look("numbers", true) {}
    }

    @Test fun panels() {
        val host = object : PanelHost {
            override fun insert(s: String) = Unit
            override fun act(name: String) = Unit
            override fun feedback(kind: Int) = Unit
            override fun sendImage(f: File) = Unit
            override fun language(id: String) = Unit
            override fun reopen() = Unit
        }
        val store = com.glasskeyboard.app.data.ClipStore.get(c)
        store.add("Meeting moved to 4 PM"); store.add("https://example.com/a/long/link/that/goes/on"); store.add("See you tomorrow!"); store.add("Meeting moved to 4 PM")
        assertEquals(3, store.list().size); store.pin(store.list().last()); assertTrue(store.list()[0].pinned)
        p.languages = "en,hi,hinglish"
        for (dark in listOf(false, true)) {
            p.mode = if (dark) 2 else 1
            for (name in listOf("emoji", "clip", "grid", "palette", "edit", "sticker", "languages")) {
                v = KeyboardView(c, v.actions); v.setKeys(panel = true, languageCount = 3); lay(v)
                val f = FrameLayout(c)
                f.addView(v)
                f.addView(Panels(c, v.look, host).build(name), FrameLayout.LayoutParams(-1, v.panelBottom - v.panelTop).apply { topMargin = v.panelTop })
                lay(f); shot("panel_${name}_${if (dark) "dark" else "light"}", f)
            }
        }
        assertTrue(Emoji.search(c, "heart", 6).isNotEmpty()); assertEquals("🐶", Emoji.search(c, "dog face", 6)[0])
    }
}

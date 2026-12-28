package com.glasskeyboard.app.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.SparseArray
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.glasskeyboard.app.engine.Dictionary
import com.glasskeyboard.app.engine.KeyMap
import com.glasskeyboard.app.engine.Lang
import com.glasskeyboard.app.engine.Languages
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** What the keys do. */
interface Actions {
    fun type(s: String)
    fun space()
    fun enter()
    fun delete()
    fun deleteWord()
    fun shift()
    fun lockShift()
    fun arrow(d: Int)
    fun swipe(xs: FloatArray, ys: FloatArray)
    /** The word so far while a swipe is still going, for the bar. */
    fun preview(xs: FloatArray, ys: FloatArray) {}
    fun pick(i: Int)
    fun forget(i: Int)
    /** A button: "sym", "emoji", "clip", "gear"... */
    fun act(name: String)
    /** 0 a key, 1 a long press or step. */
    fun feedback(kind: Int)
    /** How well the word being typed goes on with this letter: the strength of the commonest word it starts; -1 no idea. */
    fun fits(letter: String): Int = -1
}

class Key(
    val out: String, val upper: String = out, val hint: String? = null, val more: List<String> = emptyList(),
    val act: String? = null, val icon: String? = null, val label: String? = null, val accent: Boolean = false,
) {
    val r = RectF()
    lateinit var path: Path
    val letter get() = act == null && !accent
    val digit get() = out.length == 1 && out[0].isDigit()
}

/** Draws the whole keyboard and turns fingers into [Actions]. */
@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, var actions: Actions) : View(context) {
    var look: Look = Look.of(context); private set
    var lang: Lang = Languages["en"]; private set
    /** abc, sym, sym2 or num. */
    var page = "abc"; private set
    var shift = 0; private set
    /** A panel covers the letters. */
    var panel = false; private set
    private var enterIcon = "enter"
    private var languageCount = 1
    private var words: List<String> = emptyList()
    private var autoWord = false
    private var search: String? = null
    private var showTools = false
    private var dot = false

    private val p get() = look.p
    private val dp = resources.displayMetrics.density
    private var u = dp                                // 1/412 of the width: every size follows it
    private var keys: List<Key> = emptyList()
    private class Item(val r: RectF, val act: String, val icon: String? = null, val text: String? = null, val word: Int = -1)
    private var bar: List<Item> = emptyList()
    private val barRect = RectF()
    private val handRect = RectF()
    private var stepX = 1f

    /** Where panels go: under the bar, above the bottom row. */
    var panelTop = 0; private set
    /** Room under the keys for the navigation bar: the background goes on under it, so the glows reach the bottom. */
    var navInset = 0
        set(v) { if (field != v) { field = v; pictures.clear(); requestLayout(); invalidate() } }
    var panelBottom = 0; private set
    var keyMap = KeyMap(emptyMap()); private set
    var onKeyMap: (KeyMap) -> Unit = {}
    /** Set by the keyboard: swiping only makes sense in normal text fields. */
    var canSwipe = true

    // Most recently used last, so the letters with and without shift both stay kept
    private val pictures = LinkedHashMap<String, Bitmap>(8, .75f, true)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val fingers = SparseArray<Finger>()
    private var pressedItem: Item? = null
    private val timer = Handler(Looper.getMainLooper())

    // ---- State ------------------------------------------------------------------------------------------------

    fun setLook(l: Look) { look = l; l.anchor = this; cancel(); layoutKeys(); layoutBar(); requestLayout(); redraw() }

    fun setKeys(
        lang: Lang = this.lang, page: String = this.page, shift: Int = this.shift, panel: Boolean = this.panel,
        enterIcon: String = this.enterIcon, languageCount: Int = this.languageCount,
    ) {
        val same = lang === this.lang && page == this.page && panel == this.panel && enterIcon == this.enterIcon && languageCount == this.languageCount
        if (same && shift == this.shift) return
        this.lang = lang; this.page = page; this.shift = shift; this.panel = panel; this.enterIcon = enterIcon; this.languageCount = languageCount
        if (!same) { cancel(); layoutKeys(); layoutBar(); requestLayout() }
        redraw()
    }

    fun setBar(words: List<String>, autoWord: Boolean, search: String? = null, dot: Boolean = this.dot) {
        if (words == this.words && autoWord == this.autoWord && search == this.search && dot == this.dot) return
        this.words = words; this.autoWord = autoWord; this.search = search; this.dot = dot
        layoutBar(); invalidate()
    }

    /** What was just copied, shown in the bar to paste with one tap (a code from a message on its own); null for none. */
    var chip: String? = null
        set(v) { if (field != v) { field = v; layoutBar(); invalidate() } }
    var chipIcon = "clip"
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Saved passwords cover the middle of the bar: only the grid and the microphone stay. */
    var covered = false
        set(v) { if (field != v) { field = v; layoutBar(); invalidate() } }

    /** The part of the bar between the grid and the microphone, where saved passwords go. */
    fun barMiddle(): android.graphics.Rect {
        val h = barRect.height()
        return android.graphics.Rect((barRect.left + if (p.barGrid) h else 0f).toInt(), barRect.top.toInt(), (barRect.right - if (p.barMic) h else 0f).toInt(), barRect.bottom.toInt())
    }

    private fun redraw() { invalidate(); access.invalidateRoot() }

    // ---- Layout -----------------------------------------------------------------------------------------------

    private val landscape get() = resources.configuration.let { it.screenWidthDp > it.screenHeightDp && it.screenHeightDp < 500 }

    /** Room between the top bar and the first row of keys. */
    private val under get() = p.topPad.coerceIn(0, 40).toFloat()

    private fun rowHeights(): FloatArray = rowHeightsAt(p.height)

    private fun rowHeightsAt(height: Int): FloatArray {
        val k = height / 100f * if (landscape) .74f else 1f
        val n = if (p.numberRow || page == "num") 44f else 0f
        val e = if (p.emojiRow) 40f * k else 0f
        return floatArrayOf(n * k, 47f * k, 47f * k, 47f * k, 50f * k, e)
    }

    private fun scale(width: Int) = if (landscape) dp * 1.02f else (width / 412f).coerceIn(dp * .72f, dp * 1.45f)

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        u = scale(w)
        val rows = rowHeights()
        val gap = 7.5f * p.gap / 50f
        val h = TOP + BAR + under + rows.sum() + gap * (rows.count { it > 0 } - 1) + 4f + p.bottomSpace
        setMeasuredDimension(w, (h * u).toInt() + navInset)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { u = scale(w); layoutKeys(); layoutBar() }

    private fun layoutKeys() {
        pictures.clear()
        if (width == 0) return
        val side = 5f * u
        var left = side
        var right = width - side
        val max = 700 * dp
        if (right - left > max) { val c = (left + right) / 2; left = c - max / 2; right = c + max / 2 }
        val hand = p.oneHand != 0 && !landscape
        if (hand) { val cut = (right - left) * .16f; if (p.oneHand < 0) right -= cut else left += cut }
        val gx = 5f * p.gap / 50f * u
        val gy = 7.5f * p.gap / 50f * u
        val h = rowHeights()
        val out = ArrayList<Key>()
        var y = (TOP + BAR + under) * u
        panelTop = (y - 2 * u).toInt()

        fun row(list: List<Pair<Key, Float>>, units: Float, height: Float) {
            val unit = (right - left + gx) / units
            var x = left + (units - list.map { it.second }.sum()) * unit / 2
            for ((k, w) in list) {
                k.r.set(x, y, x + unit * w - gx, y + height * u)
                // Narrower keys: each keeps its place (and its touch area), drawn thinner
                if (p.keyWidth < 100) k.r.inset(k.r.width() * (100 - p.keyWidth.coerceIn(50, 100)) / 200f, 0f)
                // Wider than 100: the keys grow into the gaps, up to touching
                else if (p.keyWidth > 100) k.r.inset(-gx / 2 * (p.keyWidth.coerceAtMost(130) - 100) / 30f, 0f)
                if (p.keyHeight < 100) k.r.inset(0f, k.r.height() * (100 - p.keyHeight.coerceIn(50, 100)) / 200f)
                k.path = if (like(k) && p.spaceRound >= 0) look.pill(k.r, minOf(k.r.width(), k.r.height()) / 2 * p.spaceRound / 100f)
                    else if (p.roundAccent && k.accent) look.pill(k.r)
                    else if (k.act == "space" && p.spaceRound >= 0) look.pill(k.r, k.r.height() / 2 * p.spaceRound / 100f)
                    else look.shape(k.r, k.act in ROUND, k.act == null && w <= 1.01f)
                x += unit * w
                out.add(k)
            }
        }
        fun del(w: Float) = Key("", act = "delete", icon = "del", accent = true) to w
        // The emoji row: the recent ones first, then the usual ones
        if (p.emojiRow) {
            if (!panel) {
                val recent = p.recentEmoji.split(' ').filter { it.isNotEmpty() }
                val list = (recent + EMOJI_ROW).distinct().take(8)
                row(list.map { Key(it, act = "emo:$it") to 1f }, 8f, h[5])
            }
            y += h[5] * u + gy
        }

        val abc = page == "abc"
        val units = if (abc) maxOf(10, lang.rows[0].size, lang.rows[1].size).toFloat() else 10f
        if (page == "num") {
            val pad = listOf("1 2 3 + -", "4 5 6 / (", "7 8 9 , )", "* 0 # =")
            for (i in 0..3) {
                if (!panel) {
                    val l = pad[i].split(" ").mapIndexed { n, s -> Key(s, more = NUM_MORE[s] ?: emptyList()) to if (n < 3) 2.2f else 1.2f }
                    row(if (i == 3) l + del(1.2f) else l, 9f, h[i])
                }
                y += h[i] * u + gy
            }
        } else {
            if (p.numberRow) {
                if (!panel) row((1..10).map { n ->
                    val d = n % 10
                    Key(d.toString(), more = listOfNotNull(lang.digit(d)) + Languages.digitPopups[d]) to units / 10f
                }, units, h[0])
                y += h[0] * u + gy
            }
            val content = if (abc) lang.rows else Languages.symbols[if (page == "sym") 0 else 1]
            for (r in 0..2) {
                if (!panel) {
                    val list = content[r]
                    val l = ArrayList<Pair<Key, Float>>()
                    val edge = if (abc) ((units - list.size) / 2f).coerceIn(1f, 1.5f) else 1.5f
                    if (r == 2) {
                        if (!abc) l.add(Key("", act = if (page == "sym") "sym2" else "sym", label = if (page == "sym") "=\\<" else "?123", accent = true) to edge)
                        else if (lang.hasShift) l.add(Key("", act = "shift", icon = "shift", accent = true) to edge)
                    }
                    list.forEachIndexed { i, s -> l.add((if (abc) letterKey(s, r, i) else Key(s, more = Languages.symbolPopups[s] ?: emptyList())) to 1f) }
                    if (r == 2) l.add(del(edge))
                    row(l, units, h[r + 1])
                }
                y += h[r + 1] * u + gy
            }
        }
        panelBottom = (y - gy / 2).toInt()

        val letters = panel || !abc
        row(listOf(
            Key("", act = if (letters) "abc" else "sym", label = if (letters) LETTERS[lang.id] ?: "ABC" else "?123", accent = true) to 1.5f,
            Key(lang.comma, accent = true, more = listOf(lang.question, ";", ":", "'", "\"")) to 1f,
            if (p.emojiKey) Key("", act = "emoji", icon = "smile") to 1f else null,
            Key(" ", act = "space") to if (p.emojiKey) 4f else 5f,
            Key(lang.period, accent = true, more = listOf(lang.question, "!", if (lang.period == ".") ":" else ".", "…", "@", "/")) to 1f,
            if (panel) del(1.5f) else Key("", act = "enter", icon = enterIcon, accent = true) to 1.5f,
        ).filterNotNull(), 10f, h[4])
        keys = out
        if (abc && !panel) mapKeys((right - left + gx) / units)

        handRect.setEmpty()
        if (hand) {
            val s = 21 * u
            val cx = if (p.oneHand < 0) (right + width) / 2 else left / 2
            val cy = (panelTop + panelBottom) / 2f
            handRect.set(cx - s, cy - s, cx + s, cy + s)
        }
    }

    private fun letterKey(s: String, r: Int, i: Int): Key {
        val hint = Languages.hints[r].getOrNull(i)
        val number = if (!p.numberRow && r == 0 && i < 10) ((i + 1) % 10).toString() else null
        val second = lang.shifted?.get(r)?.get(i)
        // In scripts with a second layer, the letter behind the key comes first
        val more = (listOf(second, number, hint) + (lang.popups[s] ?: emptyList())).filterNotNull().distinct()
        return Key(s, second ?: lang.upper(s), second ?: number ?: hint, more)
    }

    /** Tells the typing engine where every letter is. */
    private fun mapKeys(step: Float) {
        stepX = step
        val at = HashMap<Char, FloatArray>()
        val letters = keys.filter { it.letter && !it.digit }
        fun add(s: String, k: Key) {
            val c = Dictionary.fold(s).firstOrNull() ?: return
            if (lang.isWordChar(c)) at.putIfAbsent(c, floatArrayOf(k.r.centerX() / step, k.r.centerY() / step))
        }
        for (k in letters) add(k.out, k)
        for (k in letters) { add(k.upper, k); lang.popups[k.out]?.forEach { if (it.length == 1) add(it, k) } }
        keyMap = KeyMap(at)
        onKeyMap(keyMap)
    }

    private fun layoutBar() {
        if (width == 0) return
        barRect.set(4f * u, TOP * u, width - 4f * u, (TOP + BAR) * u)
        // The buttons can keep clear of the bar's edge: its background stays full size
        val pad = p.barPad.coerceIn(0, 16) * u
        val r = RectF(barRect).apply { inset(pad, minOf(pad * .5f, 6 * u)) }
        val h = r.height()
        fun at(x: Float, w: Float) = RectF(x, r.top, x + w, r.bottom)
        val l = ArrayList<Item>()
        val q = search
        if (q != null) {
            l.add(Item(at(r.left, h), "search_close", "back"))
            val field = r.width() * .3f
            l.add(Item(at(r.left + h, field), "none", text = q))
            val w = min(h * 1.2f, (r.width() - h * 1.2f - field) / words.size.coerceAtLeast(1))
            words.forEachIndexed { i, s -> l.add(Item(at(r.left + h + field + w * i, w), "word", text = s, word = i)) }
        } else if (words.isNotEmpty() && !showTools && !covered) {
            val mic = if (p.barMic) h else 0f
            l.add(Item(at(r.left, h), "tools", "back"))
            if (p.barMic) l.add(Item(at(r.right - h, h), "mic", "mic"))
            val w = (r.width() - h - mic) / 3
            // The word that space will write sits in the middle
            words.take(3).forEachIndexed { i, s -> l.add(Item(at(r.left + h + w * MIDDLE[i], w), "word", text = s, word = i)) }
        } else {
            // The buttons the user picked, at most five
            val tools = ArrayList(p.tools.split(",").filter { it in Toolbar.icons }.distinct().take(Toolbar.MAX))
            // The grid and the microphone can be taken off too; the others then share their room
            val grid = if (p.barGrid) h else 0f
            val mic = if (p.barMic) h else 0f
            if (p.barGrid) l.add(Item(at(r.left, h), "grid", "grid"))
            if (p.barMic) l.add(Item(at(r.right - h, h), "mic", "mic"))
            val copied = chip
            // Like Gboard: something just copied takes the place of the buttons, ready to paste
            if (covered) Unit
            else if (copied != null) {
                // A tap beside it, or on its cross, only takes it off the bar: it stays in the clipboard
                val room = r.width() - grid - mic
                ink.textSize = 15 * u; ink.typeface = look.font; ink.isFakeBoldText = false
                val w = min(room - 24 * u, 72 * u + ink.measureText(copied.replace('\n', ' ')))
                val x = r.left + grid + (room - w) / 2
                val cross = 32 * u
                l.add(Item(at(x, w - cross), "chip", "clip", copied))
                l.add(Item(at(x + w - cross, r.left + grid + room - (x + w - cross)), "chip_close", "close"))
                l.add(Item(at(r.left + grid, x - r.left - grid), "chip_close"))
            }
            else {
                val w = (r.width() - grid - mic) / tools.size.coerceAtLeast(1)
                tools.forEachIndexed { i, s ->
                    l.add(Item(at(r.left + grid + w * i, w), s, Toolbar.icons[s]))
                }
            }
        }
        bar = l
        access.invalidateRoot()
    }

    // ---- Drawing ----------------------------------------------------------------------------------------------

    private fun drawText(c: Canvas, s: String, x: Float, cy: Float, size: Float, color: Int, max: Float, bold: Boolean = false, left: Boolean = false) {
        ink.style = Paint.Style.FILL
        ink.typeface = look.font
        ink.isFakeBoldText = bold
        ink.color = color
        ink.textAlign = if (left) Paint.Align.LEFT else Paint.Align.CENTER
        ink.textSize = size
        val w = ink.measureText(s)
        if (w > max) ink.textSize = size * max / w
        val f = ink.fontMetrics
        c.drawText(s, x, cy - (f.ascent + f.descent) / 2, ink)
    }

    private fun drawIcon(c: Canvas, name: String, cx: Float, cy: Float, size: Float, color: Int, solid: Boolean = false) {
        ink.color = color; ink.style = Paint.Style.FILL
        Icons.draw(c, context, p.icons, name, cx, cy, size, ink, solid, p.iconBody.coerceIn(0, 200) / 100f, p.iconBodyColor)
    }

    /** Plumpy: the label in a soft rounded body of its own colour, the letters solid and bold over it. */
    private fun plumpyLabel(c: Canvas, s: String, r: RectF, size0: Float, color: Int) {
        // Small and tidy, well inside the key (also a round one): letters bold, a soft body just behind them, set off a little like Plumpy's
        val size = size0 * .96f
        ink.typeface = look.font; ink.isFakeBoldText = true; ink.textSize = size
        // Round ends take little at mid-height: the body keeps 5 dp clear of the sides
        val room = r.width() - 24 * u
        var tw = minOf(ink.measureText(s), room)
        val h = size * 1.3f
        val b = plate(c, r, tw + (p.platePad.coerceIn(0, 80) + 3) * u, h, color, false)
        // In a circle the letters keep inside the round
        if (p.plateShape == 2) tw = minOf(tw, b.width() * .74f)
        drawText(c, s, r.centerX(), r.centerY(), size, color, tw, bold = true)
    }

    /** Which keys have a plate: chosen in Icons → Key plates. */
    private fun plateFor(k: Key): Boolean {
        val id = when { k.label == "=\\<" -> "sym2"; k.label != null -> "label"; else -> k.act ?: return false }
        return id in p.plateKeys
    }

    /** The soft plate behind a key's icon or label: rounded, square or round, maybe with a fine border. Set off a little in Plumpy. */
    private fun plate(c: Canvas, r: RectF, w0: Float, h0: Float, color: Int, icon: Boolean, most: Float = .7f, wide: Boolean = false): RectF {
        val inset = p.platePad.coerceIn(0, 80)
        val pad = inset * u
        // Up to 30 a plate keeps well inside its key; from there to 80 it grows until it fills the key
        val grow = (inset - 30).coerceAtLeast(0) / 50f
        val tall = r.height() * (most + (1f - most) * grow)
        var w = if (icon) w0 + pad else w0
        var h = if (icon) h0 + pad else h0 + (inset - 9).coerceAtLeast(0) * u
        // Well inside the key: at most 70% of its height. A circle stays round, also on a narrow key
        if (p.plateShape == 2 && !wide) { val d = minOf(maxOf(w, h), tall, r.width() - 10 * u * (1f - grow)); w = d; h = d }
        else { h = minOf(h, tall); w = minOf(w, r.width() - 14 * u * (1f - grow)) }
        val b = RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2)
        // Centred on the icon unless asked to sit off a little, like a shadow
        val shift = p.plateShift.coerceIn(0, 40) / 10f * u
        b.offset(shift, shift)
        val rad = when (p.plateShape) { 1 -> 3 * u; 2 -> minOf(w, h) / 2; else -> minOf(w, h) * .38f }
        ink.style = Paint.Style.FILL
        ink.color = ColorUtils.setAlphaComponent(color, (Color.alpha(color) * p.plateAlpha.coerceIn(0, 100) / 100f).toInt())
        c.drawRoundRect(b, rad, rad, ink)
        if (p.plateLiquid > 0) look.gloss(c, Path().apply { addRoundRect(b, rad, rad, Path.Direction.CW) }, b, p.plateLiquid.coerceIn(0, 100) / 100f)
        if (p.plateBorder) {
            ink.style = Paint.Style.STROKE; ink.strokeWidth = 1.3f * u
            ink.color = ColorUtils.setAlphaComponent(color, (Color.alpha(color) * .75f).toInt())
            c.drawRoundRect(RectF(b).apply { inset(.65f * u, .65f * u) }, rad, rad, ink)
            ink.style = Paint.Style.FILL
        }
        return b
    }

    private fun drawKey(c: Canvas, k: Key, pressed: Boolean = false) {
        val r = k.r
        if (k.act == "space") { drawSpace(c, k, pressed); return }
        if (k.act?.startsWith("emo:") == true) {
            // Flat on the background, like the emoji in Gboard's row
            if (pressed) { ink.style = Paint.Style.FILL; ink.color = if (look.dark) 0x26FFFFFF else 0x16000000; c.drawRoundRect(r, r.height() / 2, r.height() / 2, ink) }
            drawText(c, k.out, r.centerX(), r.centerY(), minOf(r.height() * .58f, 24 * u), look.text, r.width() * .9f)
            return
        }
        val like = like(k)
        // The keys' own picture: also under the space bar's look, unless that brings a colour or picture itself
        val pic = if (!like || p.spaceFill == 0) keysPicture(k) else null
        val ground = if (like) spaceGround(c, k.path, r, pressed, look.edgeFor(k.accent), spaceWindow(r)) else {
            look.glass(c, k.path, r, if (k.accent) look.accentFill() else null, pressed, edge = look.edgeFor(k.accent)); 0
        }
        if (pic != null) drawKeysPicture(c, k, pic, pressed)
        val overPhoto = like && look.spacePicture != null
        val color = when {
            ground != 0 || overPhoto -> onGround(ground)
            pic != null -> if (k.accent && p.accentKeyText != 0) p.accentKeyText else if (p.textColor != 0) look.text else if (k.accent && !like) look.keysInkColoured else look.keysInk
            like -> look.text
            k.accent -> look.accentText()
            else -> look.text
        }
        val hintColor = if (overPhoto || ground != 0 || pic != null) ColorUtils.setAlphaComponent(color, 200) else look.text2
        if (overPhoto || pic != null) halo(color)
        val fs = p.fontSize / 100f * u
        val up = shift > 0 && page == "abc"
        // A plate that fills the key keeps to the key's own shape
        c.save(); if (p.platePad > 30 && plateFor(k)) c.clipPath(k.path)
        when {
            like && p.likeText -> keyLogo(c, k, ground, overPhoto || pic != null, color, hintColor)
            k.icon != null && plateFor(k) -> { val full = 24 * u * (.5f + p.fontSize / 200f) * p.iconSize / 100f; plate(c, r, full, full, color, true)
                // The emoji face is a smaller icon, on a plate as big as the others
                val s = if (k.act == "emoji") full * EMOJI else full
                // Delete is a lopsided shape: what is drawn is centred on the plate, not its box
                val (mx, my) = if (k.icon == "del") Icons.middle(context, p.icons, "del", p.plateShape == 2) else 0f to 0f
                drawIcon(c, if (k.act == "shift" && shift == 2) "caps" else k.icon, r.centerX() - mx * s, r.centerY() - my * s, s, color) }
            k.icon != null -> drawIcon(c, if (k.act == "shift" && shift == 2) "caps" else k.icon, r.centerX(), r.centerY(), 24 * u * (.5f + p.fontSize / 200f) * p.iconSize / 100f * (if (k.act == "emoji") EMOJI else 1f), color)
            k.label != null && plateFor(k) -> plumpyLabel(c, k.label, r, 17 * fs, color)
            k.label != null -> drawText(c, k.label, r.centerX(), r.centerY(), 17 * fs, color, r.width() * .8f)
            else -> {
                val hint = k.hint?.takeIf { p.hints && !(up && lang.shifted != null) }
                val hs = (if (lang.shifted != null) 11.5f else 10f) * u * p.hintSize.coerceIn(50, 200) / 100f
                // The letter makes way for the symbol: down from one at the top, up from one at the bottom
                val away = when { hint == null -> 0f; p.hintPlace == 3 -> -2.5f * u; p.hintPlace == 2 -> 2.5f * u + hs * .25f; else -> 2.5f * u }
                val y = r.centerY() + if (k.accent) 5 * u else away
                drawText(c, if (up) k.upper else k.out, r.centerX(), y, 23 * fs, color, r.width() * .92f)
                if (hint != null) drawHint(c, hint, r, hs, hintColor)
            }
        }
        c.restore()
        ink.clearShadowLayer()
        if (k.act == "shift" && shift == 1) { ink.color = color; c.drawCircle(r.centerX(), r.bottom - 7 * u, 2 * u, ink) }
    }

    /** A soft halo keeps letters readable over any picture. */
    private fun halo(color: Int) = ink.setShadowLayer(2.5f * u, 0f, 0f, if (ColorUtils.calculateLuminance(color or 0xFF000000.toInt()) > .45) 0xB0000000.toInt() else 0xB0FFFFFF.toInt())

    private fun drawHint(c: Canvas, hint: String, r: RectF, hs: Float, color: Int) {
        val side = 4 * u + hs * .35f; val top = 3 * u + hs * .6f
        val (hx, hy) = when (p.hintPlace) {
            1 -> r.left + side to r.top + top
            2 -> r.centerX() to r.top + top
            3 -> r.right - side to r.bottom - top
            else -> r.right - side to r.top + top
        }
        drawText(c, hint, hx, hy, hs, color, hs * 1.3f)
    }

    // ---- The space bar's look on other keys, and a picture on the keys ----------------------------------------

    /** Whether this key is dressed like the space bar. */
    private fun like(k: Key) = k.act != "space" && k.act?.startsWith("emo:") != true && if (k.accent) p.likeColoured else p.likeKeys

    /** Can be read on [ground], or on a picture when that is 0. */
    private fun onGround(ground: Int) = if (ground != 0 && ColorUtils.calculateLuminance(ground or 0xFF000000.toInt()) > .45) 0xFF16181A.toInt() else Color.WHITE

    /** A key's letter or icon the way the space bar's logo is drawn: its colour and size, on its plate. */
    private fun keyLogo(c: Canvas, k: Key, ground: Int, photo: Boolean, quiet: Int, hintColor: Int) {
        val r = k.r
        val fs = p.fontSize / 100f * u
        val size = p.logoSize.coerceIn(50, 250) / 100f
        val up = shift > 0 && page == "abc"
        val hint = k.hint?.takeIf { p.hints && !(up && lang.shifted != null) }
        val hs = (if (lang.shifted != null) 11.5f else 10f) * u * p.hintSize.coerceIn(50, 200) / 100f
        val cx = r.centerX()
        // With a small symbol in the corner the badge is a little smaller and makes way for it
        val rad = min(20 * u * size, min(r.width(), r.height()) / 2 - 2 * u) * (if (p.badge && hint != null) .92f else 1f)
        val away = if (p.badge) min(5 * u, (r.height() / 2 - rad - 1.5f * u).coerceAtLeast(0f)) else 2.5f * u
        val cy = r.centerY() + when { hint == null -> 0f; p.hintPlace == 3 -> -away; else -> away }
        val word = k.label ?: if (k.icon != null) null else if (up) k.upper else k.out
        val color = if (p.logoColor != 0) p.logoColor else if (p.badge && p.badgeStyle == 1) look.onAccent else if (ground != 0 || (photo && !p.badge)) quiet else look.accentOnGlass
        val tall = (if (k.label != null) 17 else 23) * fs * size
        if (p.badge) {
            // The badge hides the picture: no halo on it
            ink.clearShadowLayer()
            // A long label gets a wider plate with the same round ends
            var half = rad
            if (k.label != null) { ink.typeface = look.font; ink.isFakeBoldText = false; ink.textSize = min(tall, rad * 1.1f); half = (ink.measureText(k.label) / 2 + 7 * u).coerceIn(rad, maxOf(rad, r.width() / 2 - 3 * u)) }
            plate(c, RectF(cx - half, cy - rad, cx + half, cy + rad), if (ground != 0) 0x26FFFFFF else null, quiet)
            // An outline lets the picture through
            if (photo && p.badgeStyle == 2) halo(color)
            if (word == null) drawIcon(c, if (k.act == "shift" && shift == 2) "caps" else k.icon!!, cx, cy, rad * (if (k.act == "emoji") 1.2f * EMOJI else 1.2f), color)
            else {
                val s = min(tall, rad * (if (k.label != null) 1.1f else 1.4f))
                // A comma or full stop sits low in its line: here its own middle goes in the middle of the plate
                var y = cy
                if (k.accent && k.label == null) {
                    ink.typeface = look.font; ink.isFakeBoldText = false; ink.textSize = s
                    val b = Rect(); ink.getTextBounds(word, 0, word.length, b)
                    val f = ink.fontMetrics
                    y = cy + (f.ascent + f.descent) / 2 - (b.top + b.bottom) / 2f
                }
                drawText(c, word, cx, y, s, color, half * 2 - (if (k.label != null) 8 else 4) * u)
            }
        } else if (word == null) drawIcon(c, if (k.act == "shift" && shift == 2) "caps" else k.icon!!, cx, cy, min(24 * u * p.iconSize / 100f * size, min(r.width(), r.height()) * .8f) * (if (k.act == "emoji") EMOJI else 1f), color)
        else drawText(c, word, cx, if (k.accent && k.label == null) cy + 5 * u else cy, min(tall, r.height() * .8f), color, r.width() * (if (k.label != null) .8f else .92f))
        if (photo) halo(hintColor)
        if (hint != null) drawHint(c, hint, r, hs, hintColor)
    }

    /** The picture for this key, when it has one. The space bar takes part while it looks like the keys. */
    private fun keysPicture(k: Key): Bitmap? {
        if (p.keysPic == 0 || k.act == "space" && p.spaceFill != 0) return null
        return if (when (p.keysPicOn) { 1 -> !k.accent; 2 -> k.accent; else -> true }) look.keysPicture else null
    }

    private fun drawKeysPicture(c: Canvas, k: Key, b: Bitmap, pressed: Boolean) {
        val r = k.r
        if (k.letter && r.height() > 0) keyRatio = r.width() / r.height()
        // Across them all: every key is a window on the same big picture
        val area = if (p.keysPic == 1) RectF().apply { for (o in keys) if (o.act?.startsWith("emo:") != true) union(o.r) } else r
        if (p.keysPic == 1 && area.height() > 0) keysRatio = area.width() / area.height()
        val pen = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 255 * p.keysAlpha.coerceIn(0, 100) / 100 }
        c.save(); c.clipPath(k.path)
        Look.cover(c, b, area, pen, p.keysX.coerceIn(0, 1000) / 1000f, p.keysY.coerceIn(0, 1000) / 1000f, p.keysZoom.coerceIn(100, 400) / 100f)
        c.restore()
        if (pressed) pressOver(c, k.path)
    }

    /** A picture covers the glass's own pressed look: the press shows on top of it. */
    private fun pressOver(c: Canvas, path: Path) { ink.style = Paint.Style.FILL; ink.color = if (look.dark) 0x33FFFFFF else 0x22000000; c.drawPath(path, ink) }

    /** Where the space bar's picture lies for the key at [r]: as big as on the space bar, so the key shows a piece of it and not all of it made tiny. */
    private fun spaceWindow(r: RectF): RectF {
        val s = keys.firstOrNull { it.act == "space" }?.r
        if (s == null || p.spaceFit == 1) return r
        val w = maxOf(s.width(), r.width()); val h = maxOf(s.height(), r.height())
        // Keys on the left show its left part, keys on the right its right part
        val left = keys.minOf { it.r.left }; val room = keys.maxOf { it.r.right } - left - r.width()
        val x = r.left - (w - r.width()) * (if (room > 0) ((r.left - left) / room).coerceIn(0f, 1f) else .5f)
        val y = r.centerY() - h / 2
        return RectF(x, y, x + w, y + h)
    }

    /** The space bar's background, on itself or on another key or the top bar; returns its colour, 0 for glass or a picture. */
    private fun spaceGround(c: Canvas, path: Path, r: RectF, pressed: Boolean, edge: Boolean, area: RectF = r): Int {
        val ground = when (p.spaceFill) { 1 -> look.accent; 2 -> p.spaceColor; else -> 0 }
        look.glass(c, path, r, if (ground != 0) ground else if (p.spaceGlass == 1) look.solidKey else null, pressed, edge = edge)
        val photo = look.spacePicture
        if (photo != null) {
            val pen = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 255 * p.spaceAlpha.coerceIn(0, 100) / 100 }
            c.save(); c.clipPath(path); if (p.spaceFit == 1) Look.contain(c, photo, r, pen) else Look.cover(c, photo, area, pen, p.spaceX.coerceIn(0, 1000) / 1000f, p.spaceY.coerceIn(0, 1000) / 1000f, p.spaceZoom.coerceIn(100, 400) / 100f); c.restore()
            if (pressed) pressOver(c, path)
        }
        return ground
    }

    private fun drawSpace(c: Canvas, k: Key, pressed: Boolean) {
        val r = k.r
        if (r.height() > 0) spaceRatio = r.width() / r.height()
        val ground = spaceGround(c, k.path, r, pressed, look.edgeFor(false))
        val pic = keysPicture(k)
        if (pic != null) drawKeysPicture(c, k, pic, pressed)
        // A plate that fills the key keeps to the key's own shape
        c.save(); if (p.platePad > 30) c.clipPath(k.path)
        spaceFace(c, r, ground, look.spacePicture != null || pic != null)
        c.restore()
    }

    /** What stands on the space bar: its logo or words. [bubble]: the same in the bubble above it, without plates. */
    private fun spaceFace(c: Canvas, r: RectF, ground: Int, photo: Boolean, bubble: Boolean = false) {
        val onGround = if (photo && look.spacePicture == null) look.keysInk else onGround(ground)
        val quiet = if (ground != 0 || photo) onGround else if (bubble) look.text else look.text2
        val plated = !bubble && "space" in p.plateKeys
        val badge = p.badge && !bubble && !plated
        val cx = r.centerX(); val cy = r.centerY()
        val word = when (p.logo) { "language" -> lang.name; "text" -> p.logoText; "none" -> if (bubble) lang.name else null; else -> null }
        val badgeFill = if (ground != 0) 0x26FFFFFF else null
        val logoShown = look.spacePicture == null || p.spaceLogo
        if (word != null && word.isNotBlank() && logoShown) {
            if (plated) {
                ink.typeface = look.font; ink.isFakeBoldText = false; ink.textSize = 14.5f * u
                plate(c, r, ink.measureText(word).coerceAtMost(r.width() * .8f) + (p.platePad.coerceIn(0, 80) + 3) * u, 24 * u, quiet, false, wide = true)
            }
            if (badge && p.logo == "text") {
                ink.typeface = look.font; ink.textSize = 14.5f * u
                val w = (ink.measureText(word) + 28 * u).coerceAtMost(r.width() - 12 * u)
                val b = RectF(cx - w / 2, cy - 15 * u, cx + w / 2, cy + 15 * u)
                plate(c, b, badgeFill, quiet)
            }
            val filled = badge && p.logo == "text" && p.badgeStyle == 1
            drawText(c, word, cx, cy, 14.5f * u, if (p.logoColor != 0) p.logoColor else if (filled) look.onAccent else quiet, r.width() * .8f)
        } else if (word == null && p.logo != "none" && logoShown) {
            var rad = min(20 * u * p.logoSize / 100f, r.height() / 2 - 2 * u)
            if (plated) {
                // The logo keeps inside its plate, however big it is asked to be
                val b = plate(c, r, rad * 1.2f, rad * 1.2f, quiet, true, most = .88f)
                rad = min(rad, b.height() * .82f / 1.2f)
            }
            if (badge) {
                val b = RectF(cx - rad, cy - rad, cx + rad, cy + rad)
                // The G sits on a white plate, like a button
                plate(c, b, badgeFill, quiet, if (p.logo == "google") (if (look.dark) 0xFF2B2B2B.toInt() else Color.WHITE) else look.accent)
            }
            val own = look.logoPicture
            if (p.logo == "google") drawG(c, cx, cy, rad * (if (badge || plated) .62f else .9f))
            else if (p.logo == "picture" && own != null) {
                // An icon from a pack is shown whole; a photo is cut round to fill its plate
                val cut = badge && !p.logoWhole
                val q = if (cut) rad * .92f else if (badge || plated) rad * .66f else rad
                c.save()
                if (cut) c.clipPath(look.pill(RectF(cx - q, cy - q, cx + q, cy + q)))
                val s = if (cut) 2 * q / min(own.width, own.height) else 2 * q / maxOf(own.width, own.height)
                c.drawBitmap(own, null, RectF(cx - own.width * s / 2, cy - own.height * s / 2, cx + own.width * s / 2, cy + own.height * s / 2), Paint(Paint.FILTER_BITMAP_FLAG))
                c.restore()
            } else {
                val color = if (p.logoColor != 0) p.logoColor else if (badge && p.badgeStyle == 1) look.onAccent
                    else if (ground != 0 || (photo && !badge)) onGround else look.accentOnGlass
                drawIcon(c, if (p.logo == "picture") "star" else p.logo.removePrefix("icon:"), cx, cy, rad * 1.2f, color)
            }
        }
        // With more than one language and no logo, show which one is on
        if (!bubble && languageCount > 1 && p.logo == "none" && r.width() > 130 * u) drawText(c, lang.short, r.right - 21 * u, cy, 11 * u, quiet, 26 * u)
    }

    /** The round plate behind a logo: glass, filled with [solid], or only an outline in [line]. */
    private fun plate(c: Canvas, b: RectF, glassFill: Int?, line: Int, solid: Int = look.accent) {
        when (p.badgeStyle) {
            1 -> look.glass(c, look.pill(b), b, solid, flat = true)
            2 -> {
                ink.style = Paint.Style.STROKE; ink.strokeWidth = 1.6f * u; ink.color = line
                c.drawRoundRect(b, b.height() / 2, b.height() / 2, ink)
                ink.style = Paint.Style.FILL
            }
            else -> look.glass(c, look.pill(b), b, glassFill)
        }
    }

    /** A "G" in four colours: a thick ring open on the right, with a bar into the middle. [rad] is its outer radius. */
    private fun drawG(c: Canvas, cx: Float, cy: Float, rad: Float) {
        val t = rad * .38f
        val rr = rad - t / 2
        val o = RectF(cx - rr, cy - rr, cx + rr, cy + rr)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = t; strokeCap = Paint.Cap.BUTT }
        // Angles start at 3 o'clock and go clockwise
        fun arc(color: Long, from: Float, sweep: Float) { pen.color = color.toInt(); c.drawArc(o, from, sweep, false, pen) }
        arc(0xFFEA4335, -138f, 98f)   // red, the top
        arc(0xFFFBBC05, 148f, 74f)    // yellow, the left
        arc(0xFF34A853, 40f, 110f)    // green, the bottom
        arc(0xFF4285F4, 0f, 42f)      // blue, lower right
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4285F4.toInt() }
        c.drawRect(cx - t * .05f, cy - t / 2, cx + rad, cy + t / 2, bar)
    }

    /** Everything that stays the same while fingers move is kept as one picture. */
    private fun still(): Bitmap {
        val id = "$page/${lang.id}/$shift/$panel"
        pictures[id]?.let { return it }
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        look.drawBackground(c, width, height)
        // A panel's words stand right on the background: the space bar's picture is held back there
        if (p.likeBack && panel) c.drawColor(ColorUtils.setAlphaComponent(look.top, 175))
        // Flat like Gboard: the buttons sit on the background; or a glass bar behind them
        // Or the same as the space bar
        if (p.likeBar) spaceGround(c, look.pill(barRect, barRect.height() / 2 * (if (p.spaceRound >= 0) p.spaceRound else 100) / 100f), barRect, false, look.edgeFor(false))
        else when (p.barStyle) {
            1 -> look.glass(c, look.pill(barRect), barRect)
            // A solid bar, one tinted with the theme colour, an outline, or the theme colour fading out
            2 -> look.glass(c, look.pill(barRect), barRect, look.solidKey, flat = true)
            3 -> look.glass(c, look.pill(barRect), barRect, ColorUtils.setAlphaComponent(look.accent, if (look.dark) 70 else 50), flat = true)
            4 -> { ink.style = Paint.Style.STROKE; ink.strokeWidth = 1.3f * u; ink.color = ColorUtils.setAlphaComponent(look.text, 90); c.drawRoundRect(RectF(barRect).apply { inset(.7f * u, .7f * u) }, barRect.height() / 2, barRect.height() / 2, ink); ink.style = Paint.Style.FILL }
            5 -> { ink.shader = android.graphics.LinearGradient(barRect.left, 0f, barRect.right, 0f, intArrayOf(ColorUtils.setAlphaComponent(look.accent, 110), ColorUtils.setAlphaComponent(look.accent, 25), ColorUtils.setAlphaComponent(look.accent, 110)), null, android.graphics.Shader.TileMode.CLAMP); c.drawRoundRect(barRect, barRect.height() / 2, barRect.height() / 2, ink); ink.shader = null }
        }
        for (k in keys) if (k.accent) look.accentGlow(c, k.r)
        for (k in keys) drawKey(c, k)
        if (!handRect.isEmpty) { look.glass(c, look.pill(handRect), handRect); drawIcon(c, "close", handRect.centerX(), handRect.centerY(), 20 * u, look.text) }
        if (pictures.size >= 4) pictures.remove(pictures.keys.first())
        pictures[id] = b
        return b
    }

    // ---- Resizing from the keyboard ---------------------------------------------------------------------------

    /** On: a handle to drag the keyboard taller or shorter, and a Done button. */
    var resizing = false; private set
    private var dragY = Float.NaN
    private var dragFrom = 100
    private var dragged = false
    private val doneRect = RectF()
    private val handleRect = RectF()

    fun startResize() { cancel(); resizing = true; invalidate() }
    fun stopResize() { if (resizing) endResize() }
    private fun endResize() { resizing = false; dragY = Float.NaN; invalidate() }

    private fun drawResize(c: Canvas) {
        val top = (TOP + BAR + under) * u
        ink.style = Paint.Style.FILL
        ink.color = ColorUtils.setAlphaComponent(if (look.dark) Color.BLACK else Color.WHITE, 170)
        c.drawRect(0f, top - 4 * u, width.toFloat(), height.toFloat(), ink)
        // The handle along the top edge of the keys
        handleRect.set(width / 2f - 60 * u, top - 4 * u, width / 2f + 60 * u, top + 24 * u)
        look.glass(c, look.pill(handleRect), handleRect, look.accent, flat = true)
        drawIcon(c, "height", handleRect.centerX(), handleRect.centerY(), 20 * u, look.onAccent)
        drawText(c, "Drag up or down to resize", width / 2f, top + 58 * u, 16 * u, look.text, width - 40 * u)
        drawText(c, "${p.height}%", width / 2f, top + 84 * u, 14 * u, look.text2, 100 * u)
        val w = 120 * u; val cy = (top + height) / 2f + 40 * u
        doneRect.set(width / 2f - w / 2, cy - 22 * u, width / 2f + w / 2, cy + 22 * u)
        look.glass(c, look.pill(doneRect), doneRect, look.accent, flat = true)
        drawText(c, "Done", doneRect.centerX(), doneRect.centerY(), 16 * u, look.onAccent, w, bold = true)
    }

    /** Dragging anywhere changes the height; the keyboard stays put at the bottom, so its top follows the finger. */
    private fun resizeTouch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dragY = e.rawY; dragFrom = p.height; dragged = false }
            MotionEvent.ACTION_MOVE -> if (!dragY.isNaN()) {
                val dy = dragY - e.rawY
                if (abs(dy) > 8 * dp) dragged = true
                if (dragged) {
                    // The rows at 100% are this many pixels tall: moving that far changes the height by 100 points
                    val rows = rowHeightsAt(100).sum() * u
                    p.height = (dragFrom + dy / rows * 100).toInt().coerceIn(75, 140)
                }
            }
            MotionEvent.ACTION_UP -> { if (!dragged && doneRect.contains(e.x, e.y)) endResize(); dragY = Float.NaN }
            MotionEvent.ACTION_CANCEL -> dragY = Float.NaN
        }
    }

    override fun onDraw(c: Canvas) {
        if (width == 0 || height == 0) return
        c.drawBitmap(still(), 0f, 0f, null)
        if (resizing) { drawBar(c); drawResize(c); return }
        drawBar(c)
        for (i in 0 until fingers.size()) { val f = fingers.valueAt(i); val k = f.key; if (k != null && !f.swiping) drawKey(c, k, true) }
        if (p.trail) {
            // Like Gboard: the line follows the finger and its tail fades away, also after the finger lifts
            val now = SystemClock.uptimeMillis()
            var live = false
            // On a layer of its own, each piece replacing what is under it: where pieces overlap the line does not get darker
            // A soft wide glow first, on its own layer, then the line itself over it
            for (glow in if (p.trailGlow) listOf(true, false) else listOf(false)) {
                val layer = c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
                ink.xfermode = REPLACE
                for (i in 0 until fingers.size()) if (drawTrail(c, fingers.valueAt(i), now, glow)) live = true
                if (glow) { for (f in fading) drawTrail(c, f, now, true) }
                else { val it = fading.iterator(); while (it.hasNext()) if (drawTrail(c, it.next(), now)) live = true else it.remove() }
                ink.xfermode = null
                c.restoreToCount(layer)
            }
            if (live) postInvalidateOnAnimation()
        }
        for (i in 0 until fingers.size()) drawBubble(c, fingers.valueAt(i))
    }

    /** What stands on the top bar: readable on the space bar's background when the bar has that. */
    private fun barInk(): Int {
        // Straight on the background, or on a bar it shows through
        if (!p.likeBar) return if (p.likeBack && !panel && p.barStyle != 1 && p.barStyle != 2) look.backInk else look.text
        val ground = when (p.spaceFill) { 1 -> look.accent; 2 -> p.spaceColor; else -> 0 }
        return if (ground != 0 || look.spacePicture != null) onGround(ground) else look.text
    }

    private fun drawBar(c: Canvas) {
        val main = barInk()
        val faint = if (main == look.text) look.text2 else ColorUtils.setAlphaComponent(main, 190)
        val ground = if (!p.likeBar) 0 else when (p.spaceFill) { 1 -> look.accent; 2 -> p.spaceColor; else -> 0 }
        ink.style = Paint.Style.FILL
        val h = barRect.height()
        val line = ColorUtils.setAlphaComponent(main, 50)
        for (it in bar) {
            val r = it.r
            val cx = r.centerX(); val cy = r.centerY()
            if (it.act == "chip") { drawChip(c, it); continue }
            if (it.act == "chip_close") { if (it.icon != null) drawIcon(c, it.icon, r.left + 14 * u, cy, 12 * u, if (it === pressedItem) chipInk() else ColorUtils.setAlphaComponent(chipInk(), 190)); continue }
            if (p.likeBar && p.likeText && it.word < 0 && it.icon != null) {
                // Its buttons the way the space bar's logo is drawn
                val rad = min(20 * u * p.logoSize.coerceIn(50, 250) / 100f, min(r.width(), r.height()) / 2 - 2 * u)
                if (p.badge) plate(c, RectF(cx - rad, cy - rad, cx + rad, cy + rad), if (ground != 0) 0x26FFFFFF else null, main)
                if (it === pressedItem) { ink.color = if (look.dark) 0x26FFFFFF else 0x16000000; c.drawCircle(cx, cy, rad, ink) }
                val col = if (p.logoColor != 0) p.logoColor else if (p.badge && p.badgeStyle == 1) look.onAccent else if (main != look.text && (ground != 0 || !p.badge)) main else look.accentOnGlass
                drawIcon(c, it.icon, cx, cy, rad * 1.2f, col)
                if (dot && it.act == "gear") { ink.color = look.accent; c.drawCircle(cx + 10 * u, cy - 9 * u, 3.5f * u, ink) }
                continue
            }
            // The ends sit in round buttons; the back arrow before the words is filled with the theme colour, like Gboard
            val back = it.act == "tools" && p.barStyle == 0
            val end = it.act in ENDS
            val centre = !end && it.word < 0 && it.icon != null
            val filled = back || when (p.barButtons) { 1 -> end; 2 -> end || centre; 3 -> centre; else -> false }
            // The corner buttons and the centre ones can each have their own background
            val style = if (end) p.barFill else p.barFillCentre
            val onColour = filled && (back || style == 1 || style == 5)
            val tinted = filled && !back && (style == 4 || style == 7)
            // Compact: the background keeps clear of its neighbours, and the icon keeps clear of the background's edge
            val iconPx = 18 * u * p.iconSize / 100f * (if (end) p.barSideSize else p.barIconSize) / 100f
            val room = minOf(r.height(), r.width()) / 2
            // The background grows with a bigger icon, as far as there is room
            val base = minOf(room - 2 * u, maxOf(19 * u, iconPx / 2 + 6 * u))
            // Its own size on top: the icon does not shrink with it, and it never leaves the bar
            val d = (base * p.barRing.coerceIn(40, 140) / 100f).coerceAtMost(room)
            val ringLine = p.barRingLine.coerceIn(30, 300) / 100f
            val shown = if (filled) minOf(iconPx, (base - 5.5f * u) * 2) else minOf(iconPx, room * 2 - 4 * u)
            if (filled) {
                val q = RectF(cx - d, cy - d, cx + d, cy + d)
                when {
                    onColour -> look.glass(c, look.pill(q), q, look.accent, flat = true)
                    style == 2 -> { ink.style = Paint.Style.STROKE; ink.strokeWidth = 1.3f * u * ringLine; ink.color = ColorUtils.setAlphaComponent(look.text, 110); c.drawCircle(cx, cy, d - .7f * u, ink); ink.style = Paint.Style.FILL }
                    style == 3 -> { ink.color = ColorUtils.setAlphaComponent(look.text, if (look.dark) 34 else 22); c.drawCircle(cx, cy, d, ink) }
                    style == 4 -> { ink.color = ColorUtils.setAlphaComponent(look.accent, if (look.dark) 70 else 52); c.drawCircle(cx, cy, d, ink) }
                    // Gradient: the theme colour, lighter at the top
                    style == 5 -> { ink.shader = android.graphics.LinearGradient(cx, cy - d, cx, cy + d, ColorUtils.blendARGB(look.accent, Color.WHITE, .3f), ColorUtils.blendARGB(look.accent, Color.BLACK, .15f), android.graphics.Shader.TileMode.CLAMP); c.drawCircle(cx, cy, d, ink); ink.shader = null }
                    // Frosted white
                    style == 6 -> { ink.color = if (look.dark) 0x38FFFFFF else 0xC8FFFFFF.toInt(); c.drawCircle(cx, cy, d, ink); ink.style = Paint.Style.STROKE; ink.strokeWidth = u * ringLine; ink.color = 0x66FFFFFF; c.drawCircle(cx, cy, d - .5f * u, ink); ink.style = Paint.Style.FILL }
                    // Neon: a glowing ring of the theme colour
                    style == 7 -> { ink.style = Paint.Style.STROKE; for (i in 3 downTo 1) { ink.strokeWidth = (1.4f + i * 2f) * u * ringLine; ink.color = ColorUtils.setAlphaComponent(look.accent, 40 / i); c.drawCircle(cx, cy, d - u, ink) }; ink.strokeWidth = 1.6f * u * ringLine; ink.color = look.accent; c.drawCircle(cx, cy, d - u, ink); ink.style = Paint.Style.FILL }
                    // Like the keys: their glass, depth and border
                    style == 8 -> look.glass(c, look.pill(q), q)
                    else -> look.glass(c, look.pill(q), q, null, flat = true)
                }
            }
            if (it === pressedItem) { ink.color = if (look.dark) 0x26FFFFFF else 0x16000000; c.drawRoundRect(r.left, r.top + 2 * u, r.right, r.bottom - 2 * u, h / 2, h / 2, ink) }
            when {
                it.word >= 0 && search != null -> drawText(c, it.text!!, cx, cy, 22 * u, main, r.width())
                it.word >= 0 -> {
                    drawText(c, it.text!!, cx, cy, 16 * u, main, r.width() - 14 * u, bold = it.word == 0 && autoWord)
                    if (words.size > 1 && it.word == 0) for (x in listOf(r.left, r.right)) { ink.color = line; c.drawRect(x - .5f * u, r.top + h * .27f, x + .5f * u, r.bottom - h * .27f, ink) }
                }
                it.act == "none" -> drawText(c, it.text!!.ifEmpty { "Search emoji" }, r.left + 6 * u, cy, 15 * u, if (it.text.isEmpty()) faint else main, r.width() - 10 * u, left = true)
                it.icon != null -> drawIcon(c, it.icon, cx, cy, shown, if (onColour) look.onAccent else if (tinted) look.accent else if (filled && style != 2 && style != 3) look.text else main)
            }
            if (dot && it.act == "gear") { ink.color = look.accent; c.drawCircle(cx + 10 * u, cy - 9 * u, 3.5f * u, ink) }
        }
    }

    /** The background of the bar's buttons, for the pill between them; -1 when they have none. */
    private fun chipStyle() = when (p.barButtons) { 1, 2 -> p.barFill; 3 -> p.barFillCentre; else -> -1 }
    /** Glass and frosted white are the theme's own ground; the others let the bar through. */
    private fun chipInk() = when (chipStyle()) { -1, 2, 3 -> barInk(); else -> look.text }

    /** The copied text in a soft pill: the clipboard icon, then the text on one line. */
    private fun drawChip(c: Canvas, it: Item) {
        val r = it.r
        val text = it.text!!.replace('\n', ' ')
        // The cross at its end is a button of its own
        val q = RectF(r.left, r.top + 7 * u, r.right + 32 * u, r.bottom - 7 * u)
        ink.style = Paint.Style.FILL
        // The background the bar's buttons have, never in the theme colour
        val main = chipInk()
        val rad = q.height() / 2
        when (chipStyle()) {
            -1 -> { ink.color = ColorUtils.setAlphaComponent(main, if (look.dark) 36 else 26); c.drawRoundRect(q, rad, rad, ink) }
            2 -> {
                ink.style = Paint.Style.STROKE; ink.strokeWidth = 1.3f * u * p.barRingLine.coerceIn(30, 300) / 100f; ink.color = ColorUtils.setAlphaComponent(main, 110)
                c.drawRoundRect(q, rad, rad, ink); ink.style = Paint.Style.FILL
            }
            3 -> { ink.color = ColorUtils.setAlphaComponent(main, if (look.dark) 34 else 22); c.drawRoundRect(q, rad, rad, ink) }
            6 -> { ink.color = if (look.dark) 0x38FFFFFF else 0xC8FFFFFF.toInt(); c.drawRoundRect(q, rad, rad, ink) }
            8 -> look.glass(c, look.pill(q), q)
            else -> look.glass(c, look.pill(q), q, null, flat = true)
        }
        if (it === pressedItem) { ink.color = if (look.dark) 0x26FFFFFF else 0x16000000; c.drawRoundRect(q, q.height() / 2, q.height() / 2, ink) }
        drawIcon(c, chipIcon, q.left + 19 * u, q.centerY(), 16 * u, main)
        drawText(c, text, q.left + 34 * u, q.centerY(), 15 * u, main, r.width() - 38 * u, left = true)
    }

    private fun drawBubble(c: Canvas, f: Finger) {
        val k = f.key ?: return
        if (f.swiping || f.done && f.choices.isEmpty()) return
        if (f.choices.isEmpty()) {
            if (p.popup && p.spacePop && k.act == "space" && !f.moved) {
                // The space bar pops too: a wide bubble with its logo
                val h = maxOf(k.r.height() * 1.12f, 50 * u); val w = minOf(110 * u, k.r.width())
                val top = (k.r.top - 4 * u - h).coerceAtLeast(u)
                val b = RectF(k.r.centerX() - w / 2, top, k.r.centerX() + w / 2, top + h)
                look.glass(c, look.pill(b, 16 * u), b, ColorUtils.setAlphaComponent(look.float, 255), flat = true)
                spaceFace(c, b, 0, false, bubble = true)
                return
            }
            if (!p.popup || k.act != null || hidden) return
            // Like Gboard: a rounded box of the key's own colour just above the key, the letter big in it
            val w = maxOf(k.r.width(), 40 * u); val h = maxOf(k.r.height() * 1.12f, 50 * u)
            val x = k.r.centerX().coerceIn(w / 2 + 2 * u, width - w / 2 - 2 * u)
            val top = (k.r.top - 4 * u - h).coerceAtLeast(u)
            val r = RectF(x - w / 2, top, x + w / 2, top + h)
            look.glass(c, look.pill(r, minOf(12 * u, w / 3)), r, ColorUtils.setAlphaComponent(look.float, 255), flat = true)
            drawText(c, if (shift > 0 && page == "abc") k.upper else k.out, x, r.centerY(), 30 * u, look.text, w - 6 * u)
            return
        }
        val r = f.box
        look.glass(c, look.pill(r, 18 * u), r, look.float)
        f.choices.forEachIndexed { i, s ->
            val cell = f.cell(i)
            val on = i == f.chosen
            if (on) { ink.color = look.accent; ink.style = Paint.Style.FILL; c.drawRoundRect(cell.left + 3 * u, cell.top + 3 * u, cell.right - 3 * u, cell.bottom - 3 * u, 14 * u, 14 * u, ink) }
            drawText(c, SHOWN[s] ?: s, cell.centerX(), cell.centerY(), 22 * u, if (on) look.onAccent else look.text, cell.width() - 6 * u)
        }
    }

    /** No letter bubbles while a password is typed. */
    var hidden = false

    private val fading = ArrayList<Finger>()
    private val ribbon = Path()

    /** A tapering, fading line; false when nothing of it is left to draw. */
    private fun drawTrail(c: Canvas, f: Finger, now: Long, glow: Boolean = false): Boolean {
        if (!f.swiping) return false
        val n = f.xs.size
        // Thick like Gboard's, and as thick as asked for; the glow wider and faint
        val head = 12f * u * p.trailWidth.coerceIn(30, 250) / 100f * (if (glow) 2.4f else 1f)
        val strength = if (glow) 60f else 235f
        ink.style = Paint.Style.FILL
        var any = false
        var dist = 0f
        fun age(t: Float) = 1f - (now - t).coerceIn(0f, TRAIL_MS.toFloat()) / TRAIL_MS
        fun colour(a: Float, at: Float): Int {
            val base = when (p.trailColor) {
                1 -> if (look.dark || glow) Color.WHITE else 0xFF3A3F47.toInt()
                2 -> Color.HSVToColor(floatArrayOf((at / (u * 3f)) % 360f, .75f, 1f))
                else -> look.accent
            }
            return ColorUtils.setAlphaComponent(base, (strength * a).toInt())
        }
        // Catmull-Rom between the touch points: a smooth curve, not a line of straight pieces
        fun curve(v: List<Float>, j: Int, t: Float): Float {
            val p0 = v[maxOf(j - 2, 0)]; val p1 = v[j - 1]; val p2 = v[j]; val p3 = v[minOf(j + 1, n - 1)]
            return .5f * (2 * p1 + (p2 - p0) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (3 * p1 - p0 - 3 * p2 + p3) * t * t * t)
        }
        for (j in 1 until n) {
            val x0 = f.xs[j - 1]; val y0 = f.ys[j - 1]
            val step = hypot(f.xs[j] - x0, f.ys[j] - y0)
            if (now - f.ts[j] >= TRAIL_MS) { dist += step; continue }
            any = true
            val parts = if (step > 6 * u) 4 else if (step > 2 * u) 2 else 1
            var px = x0; var py = y0; var pa = age(f.ts[j - 1].toFloat())
            for (s in 1..parts) {
                val t = s / parts.toFloat()
                val x = curve(f.xs, j, t); val y = curve(f.ys, j, t)
                val a = age(f.ts[j - 1] + (f.ts[j] - f.ts[j - 1]) * t)
                val w1 = head / 2 * (.12f + .88f * pa); val w2 = head / 2 * (.12f + .88f * a)
                val len = hypot(x - px, y - py)
                dist += len
                if (len >= .01f) {
                    val nx = -(y - py) / len; val ny = (x - px) / len
                    ribbon.rewind()
                    ribbon.moveTo(px + nx * w1, py + ny * w1); ribbon.lineTo(x + nx * w2, y + ny * w2)
                    ribbon.lineTo(x - nx * w2, y - ny * w2); ribbon.lineTo(px - nx * w1, py - ny * w1); ribbon.close()
                    ink.color = colour(a, dist)
                    c.drawPath(ribbon, ink)
                    // Round joints, so a thick line has no notches at its bends
                    c.drawCircle(x, y, w2, ink)
                }
                px = x; py = y; pa = a
            }
        }
        // The dot under a finger held still needs no new frames: moving it redraws by itself
        if (!f.done) { ink.color = colour(1f, dist); c.drawCircle(f.xs.last(), f.ys.last(), head / 2, ink) }
        return any
    }

    // ---- Fingers ----------------------------------------------------------------------------------------------

    private inner class Finger(val key: Key?, val item: Item?, val x0: Float, val y0: Float) {
        val xs = arrayListOf(x0)
        val ts = arrayListOf(SystemClock.uptimeMillis())
        var shown = 0L
        val ys = arrayListOf(y0)
        var swiping = false
        var done = false
        var moved = false
        var last = x0
        var repeats = 0
        var choices: List<String> = emptyList()
        var chosen = 0
        val box = RectF()
        private var columns = 1
        private val ch get() = 48 * u
        val hold = Runnable { held(this) }

        fun open(list: List<String>) {
            choices = list
            val k = key!!
            columns = min(list.size, 6)
            val cw = 42 * u
            val w = cw * columns; val h = ch * ((list.size + columns - 1) / columns)
            val left = (k.r.centerX() - cw / 2).coerceIn(3 * u, maxOf(3 * u, width - w - 3 * u))
            val top = (k.r.top - h - 4 * u).coerceAtLeast(u)
            box.set(left, top, left + w, top + h)
        }
        fun cell(i: Int): RectF {
            val cw = box.width() / columns
            val x = box.left + cw * place(i % columns); val y = box.top + ch * (i / columns)
            return RectF(x, y, x + cw, y + ch)
        }
        /** The first choice sits right above the finger, even when the box had to move left. */
        private val first get() = ((key!!.r.centerX() - box.left) / (box.width() / columns)).toInt().coerceIn(0, columns - 1)
        private fun place(i: Int) = (i + first) % columns
        fun choose(x: Float, y: Float) {
            val col = ((x - box.left) / (box.width() / columns)).toInt().coerceIn(0, columns - 1)
            val rows = (choices.size + columns - 1) / columns
            val row = if (rows == 1) 0 else ((y + 40 * u - box.top) / ch).toInt().coerceIn(0, rows - 1)
            chosen = (row * columns + (col - first + columns) % columns).coerceAtMost(choices.size - 1)
        }
    }

    private fun choices(k: Key): List<String> = when {
        shift == 0 || page != "abc" || !k.letter -> k.more
        lang.shifted != null -> (listOf(k.out) + k.more.drop(1)).distinct()
        else -> k.more.map { lang.upper(it) }
    }

    /** Like Gboard: a tap near the edge of a key that makes no word goes to the neighbour that does. */
    private fun better(k: Key, x: Float, y: Float): Key {
        if (!p.smartTouch || !k.letter || page != "abc" || k.out.length != 1) return k
        val inner = RectF(k.r).apply { inset(k.r.width() * .2f, k.r.height() * .16f) }
        if (inner.contains(x, y)) return k
        val own = actions.fits(k.out)
        if (own < 0) return k
        // Only for a much better word: a rare word that starts with the key under the finger still loses to a common one
        return keys.filter { o -> o !== k && o.letter && o.out.length == 1 && RectF(o.r).apply { inset(-o.r.width() * .3f, -o.r.height() * .22f) }.contains(x, y) }
            .map { it to actions.fits(it.out) }.filter { (_, w) -> w > own + 60 && (own == 0 || w > own * 2) }
            .maxByOrNull { it.second }?.first ?: k
    }

    private fun keyAt(x: Float, y: Float): Key? {
        var best: Key? = null
        var bd = (30 * u) * (30 * u)
        for (k in keys) {
            val dx = maxOf(k.r.left - x, x - k.r.right, 0f); val dy = maxOf(k.r.top - y, y - k.r.bottom, 0f)
            val d = dx * dx + dy * dy
            if (d < bd) { bd = d; best = k }
        }
        return best
    }

    private fun cancel() {
        for (i in 0 until fingers.size()) fingers.valueAt(i).let { it.done = true; timer.removeCallbacks(it.hold) }
        fingers.clear(); fading.clear(); pressedItem = null; invalidate()
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); cancel(); pictures.clear() }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (resizing) { resizeTouch(e); return true }
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) cancel()
                // The next finger lands before the last one lifts: the first letter counts now
                (0 until fingers.size()).map { fingers.valueAt(it) }.forEach { f -> if (!f.done && !f.swiping && f.key != null && (f.key.act == null || f.key.act == "space")) finish(f) }
                down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (j in 0 until e.pointerCount) {
                val f = fingers[e.getPointerId(j)] ?: continue
                for (h in 0 until e.historySize) move(f, e.getHistoricalX(j, h), e.getHistoricalY(j, h))
                move(f, e.getX(j), e.getY(j))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(i)
                val f = fingers[id]
                fingers.remove(id)
                if (f != null && !f.done) finish(f)
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> cancel()
        }
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        if (handRect.contains(x, y)) { actions.feedback(0); actions.act("one"); return }
        if (y < barRect.bottom + 4 * u) {
            val it = bar.filter { b -> b.act != "none" }.minByOrNull { b -> maxOf(b.r.left - x, x - b.r.right, 0f) } ?: return
            pressedItem = it
            val f = Finger(null, it, x, y)
            fingers.put(id, f)
            // Holding a word forgets it; holding a button takes it off the bar
            if (it.word >= 0 && search == null || it.act in Toolbar.icons) timer.postDelayed(f.hold, 600)
            invalidate()
            return
        }
        val k = keyAt(x, y)?.let { better(it, x, y) } ?: return
        val f = Finger(k, null, x, y)
        fingers.put(id, f)
        actions.feedback(0)
        when (k.act) {
            "delete" -> { timer.postDelayed(f.hold, 380); actions.delete() }
            "space", "shift", "emoji", "enter" -> timer.postDelayed(f.hold, 450)
            null -> if (k.more.isNotEmpty()) timer.postDelayed(f.hold, p.holdMs.toLong())
        }
        invalidate()
    }

    /** The finger stayed down. */
    private fun held(f: Finger) {
        if (f.done || f.swiping) return
        val k = f.key
        if (k == null) {
            f.done = true; pressedItem = null; actions.feedback(1)
            val item = f.item!!
            if (item.word >= 0) actions.forget(item.word) else actions.act("unpin:" + item.act)
            invalidate(); return
        }
        when (k.act) {
            "delete" -> {
                f.repeats++
                if (f.repeats > 22) { timer.postDelayed(f.hold, 190); actions.deleteWord() } else { timer.postDelayed(f.hold, 52); actions.delete() }
                actions.feedback(1)
            }
            "space" -> { f.done = true; actions.feedback(1); actions.act("languages") }
            "shift" -> { f.done = true; actions.feedback(1); actions.lockShift() }
            "emoji" -> { f.done = true; actions.feedback(1); actions.act("sticker") }
            "enter" -> { f.done = true; actions.feedback(1); actions.type("\n") }
            null -> { f.open(choices(k)); actions.feedback(1) }
        }
        invalidate()
    }

    private fun move(f: Finger, x: Float, y: Float) {
        if (f.done) return
        val k = f.key
        if (k == null) {
            // Sliding off the bar cancels the tap
            if (abs(y - f.y0) > 40 * u || abs(x - f.x0) > 60 * u) { f.done = true; timer.removeCallbacks(f.hold); pressedItem = null; invalidate() }
            return
        }
        if (f.choices.isNotEmpty()) { val o = f.chosen; f.choose(x, y); if (o != f.chosen) { actions.feedback(1); invalidate() }; return }
        when (k.act) {
            "space" -> if (p.spaceCursor) {
                if (!f.moved && abs(x - f.x0) > 14 * u) { f.moved = true; f.last = x; timer.removeCallbacks(f.hold) }
                if (f.moved) {
                    val step = 10 * u
                    while (abs(x - f.last) >= step) { val d = if (x > f.last) 1 else -1; f.last += d * step; actions.arrow(d); actions.feedback(1) }
                }
            }
            "delete" -> if (f.repeats == 0 && p.deleteSwipe) {
                if (!f.moved && f.x0 - x > 26 * u) { f.moved = true; timer.removeCallbacks(f.hold) }
                if (f.moved && f.last - x > 30 * u) { f.last -= 30 * u; actions.deleteWord(); actions.feedback(1) }
            }
            null -> {
                if (!k.letter || k.digit || page != "abc" || !p.swipe || !canSwipe || fingers.size() > 1) return
                // A finger on its way somewhere is a swipe starting, not a hold: no symbol menu, even when it starts slowly
                if (hypot(x - f.x0, y - f.y0) > stepX * .35f) timer.removeCallbacks(f.hold)
                if (hypot(x - f.xs.last(), y - f.ys.last()) > 1.5f * dp) { f.xs.add(x); f.ys.add(y); f.ts.add(SystemClock.uptimeMillis()) }
                if (!f.swiping && hypot(x - f.x0, y - f.y0) > stepX * .85f && !k.r.contains(x, y)) { f.swiping = true; timer.removeCallbacks(f.hold) }
                if (f.swiping) {
                    invalidate()
                    // The word so far shows in the bar while the finger is still moving
                    val now = SystemClock.uptimeMillis()
                    if (now - f.shown > 140 && f.xs.size > 4) { f.shown = now; actions.preview(FloatArray(f.xs.size) { i -> f.xs[i] / stepX }, FloatArray(f.ys.size) { i -> f.ys[i] / stepX }) }
                }
            }
        }
    }

    private fun finish(f: Finger) {
        f.done = true
        timer.removeCallbacks(f.hold)
        val it = f.item
        if (it != null) { pressedItem = null; actions.feedback(0); press(it); invalidate(); return }
        val k = f.key ?: return
        when {
            f.swiping -> if (f.xs.size > 3) { fading.add(f); showTools = false; actions.swipe(FloatArray(f.xs.size) { i -> f.xs[i] / stepX }, FloatArray(f.ys.size) { i -> f.ys[i] / stepX }) }
            f.choices.isNotEmpty() -> actions.type(f.choices[f.chosen])
            k.act == "delete" || k.act == "space" && f.moved -> Unit
            else -> press(k)
        }
    }

    private fun press(k: Key) {
        if (k.act == null || k.act == "space") { if (showTools) { showTools = false; layoutBar() } }
        when (k.act) {
            null -> actions.type(if (shift > 0 && page == "abc" && k.letter) k.upper else k.out)
            "space" -> actions.space()
            "enter" -> actions.enter()
            "delete" -> actions.delete()
            "shift" -> actions.shift()
            else -> actions.act(k.act)
        }
    }

    private fun press(it: Item) {
        if (it.word >= 0) actions.pick(it.word)
        else if (it.act == "tools") { showTools = true; layoutBar(); invalidate() }
        else actions.act(it.act)
    }

    // ---- TalkBack ---------------------------------------------------------------------------------------------

    private val access: ExploreByTouchHelper = object : ExploreByTouchHelper(this) {
        override fun getVirtualViewAt(x: Float, y: Float): Int {
            bar.forEachIndexed { i, b -> if (b.r.contains(x, y)) return 1000 + i }
            return keyAt(x, y)?.let { keys.indexOf(it) } ?: INVALID_ID
        }
        override fun getVisibleVirtualViews(ids: MutableList<Int>) { bar.indices.forEach { ids.add(1000 + it) }; ids.addAll(keys.indices) }
        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val r = if (id >= 1000) bar.getOrNull(id - 1000)?.r else keys.getOrNull(id)?.r
            node.contentDescription = nameOf(id)
            val b = Rect(0, 0, 1, 1)
            r?.round(b)
            @Suppress("DEPRECATION")
            node.setBoundsInParent(b)
            node.className = "android.widget.Button"
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
        }
        override fun onPopulateEventForVirtualView(id: Int, event: AccessibilityEvent) { event.contentDescription = nameOf(id) }
        override fun onPerformActionForVirtualView(id: Int, action: Int, args: Bundle?): Boolean {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            actions.feedback(0)
            if (id >= 1000) bar.getOrNull(id - 1000)?.let { press(it) } else keys.getOrNull(id)?.let { press(it) }
            return true
        }
    }

    init {
        look.anchor = this
        isFocusable = false
        ViewCompat.setAccessibilityDelegate(this, access)
    }

    override fun dispatchHoverEvent(event: MotionEvent) = access.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    private fun nameOf(id: Int): String {
        if (id >= 1000) { val b = bar.getOrNull(id - 1000) ?: return "key"; return if (b.word >= 0) b.text!! else if (b.act == "chip") "Paste " + b.text else NAMES[b.act] ?: b.act }
        val k = keys.getOrNull(id) ?: return "key"
        if (k.act?.startsWith("emo:") == true) return k.out
        return k.act?.let { NAMES[it] ?: it } ?: SPOKEN[k.out] ?: if (shift > 0) k.upper else k.out
    }

    /** For tests: the middle of a key or bar button. */
    fun find(what: String): Pair<Float, Float>? =
        (keys.firstOrNull { it.act == what || it.act == null && it.out == what }?.r ?: bar.firstOrNull { it.act == what || it.text == what }?.r)?.let { it.centerX() to it.centerY() }

    companion object {
        /** The shape of the space bar as last drawn, for choosing the part of a picture in the settings. */
        @Volatile var spaceRatio = 4.4f
            private set
        /** The same for all the keys together, and for one letter key. */
        @Volatile var keysRatio = 1.4f
            private set
        @Volatile var keyRatio = .74f
            private set
        val EMOJI_ROW = listOf("😂", "❤️", "👍", "😊", "🙏", "😭", "🔥", "😍", "🥰", "😅")
        private const val EMOJI = .8f
        const val TOP = 5f
        const val BAR = 36f
        val MIDDLE = intArrayOf(1, 0, 2)
        val ROUND = setOf("sym", "abc", "enter", "space")
        val ENDS = setOf("grid", "mic", "tools", "search_close")
        const val TRAIL_MS = 320L
        private val REPLACE = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC)
        val LETTERS = mapOf("ru" to "АБВ", "ar" to "أبج", "ur" to "ابپ", "hi" to "कखग", "bn" to "কখগ", "ta" to "கஙச", "te" to "కఖగ", "ml" to "കഖഗ")
        val SHOWN = mapOf("\u200c" to "ZWNJ", "\u200d" to "ZWJ")
        val NUM_MORE = mapOf("0" to listOf("+"), "*" to listOf("."), "," to listOf("."), "#" to listOf("%"))
        val NAMES = mapOf(
            "space" to "Space", "enter" to "Enter", "delete" to "Delete", "shift" to "Shift", "sym" to "Symbols", "sym2" to "More symbols", "abc" to "Letters", "emoji" to "Emoji",
            "grid" to "All tools", "clip" to "Clipboard", "sticker" to "Stickers", "gif" to "GIFs", "gear" to "Settings", "palette" to "Themes", "mic" to "Voice typing",
            "tools" to "Show tools", "language" to "Next language", "search_close" to "Close search", "chip_close" to "Hide what was copied", "none" to "Emoji search",
        )
        val SPOKEN = mapOf(
            "," to "Comma", "." to "Full stop", "?" to "Question mark", "!" to "Exclamation mark", "'" to "Apostrophe", "@" to "At", "#" to "Hash", "-" to "Dash", "_" to "Underscore",
            "/" to "Slash", "\"" to "Quote", ":" to "Colon", ";" to "Semicolon", "(" to "Open bracket", ")" to "Close bracket", "&" to "And", "*" to "Star",
        )
    }
}

/** The buttons the top bar can show between the grid and the microphone: action to icon, and their names. */
object Toolbar {
    const val MAX = 5
    val icons = linkedMapOf(
        "clip" to "clip", "sticker" to "sticker", "gear" to "gear", "palette" to "palette",
        "emoji" to "smile", "translate" to "translate", "edit" to "edit", "undo" to "undo", "redo" to "redo",
        "one" to "hand", "numbers" to "numbers", "dark" to "moon", "resize" to "height",
    )
    val names = mapOf(
        "clip" to "Clipboard", "sticker" to "Stickers", "gear" to "Settings", "palette" to "Themes",
        "emoji" to "Emoji", "translate" to "Translate", "edit" to "Edit text", "undo" to "Undo", "redo" to "Redo",
        "one" to "One hand", "numbers" to "Number row", "dark" to "Dark mode", "resize" to "Resize",
    )
}

package com.glasskeyboard.app.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.glasskeyboard.app.data.Clip
import com.glasskeyboard.app.data.ClipStore
import com.glasskeyboard.app.data.Prefs
import com.glasskeyboard.app.data.Shots
import com.glasskeyboard.app.data.StickerStore
import com.glasskeyboard.app.engine.Languages
import java.io.File

/** The emoji list from assets/emoji.txt. */
object Emoji {
    class One(val text: String, val words: String, val tones: Boolean)

    @Volatile private var groups: List<Pair<String, List<One>>>? = null
    private val TONES = listOf("", "🏻", "🏼", "🏽", "🏾", "🏿")

    @Synchronized fun load(context: Context): List<Pair<String, List<One>>> = groups ?: run {
        val out = ArrayList<Pair<String, ArrayList<One>>>()
        val paint = Paint()
        context.assets.open("emoji.txt").bufferedReader().forEachLine { l ->
            if (l.startsWith("#") && '\t' !in l) out.add(l.drop(1) to ArrayList())
            else {
                val e = l.substringBefore('\t')
                val s = e.removeSuffix("~")
                // Newer emoji than this phone knows would show as empty boxes
                if (paint.hasGlyph(s)) out.last().second.add(One(s, l.substringAfter('\t'), e.endsWith("~")))
            }
        }
        out.also { groups = it }
    }

    /** With a skin tone: it goes right after the first person or hand. */
    fun tone(e: One, tone: Int): String {
        if (tone == 0 || !e.tones) return e.text
        val n = Character.charCount(e.text.codePointAt(0))
        val rest = e.text.substring(n).removePrefix("\ufe0f")
        return e.text.substring(0, n) + TONES[tone] + rest
    }
    fun tones(e: One) = TONES.indices.map { tone(e, it) }

    @Volatile private var byWord: Map<String, String>? = null

    /** The emoji for a typed word ("love" -> 🥰), or null. Words that fit many emoji ("face", "with") count for none. */
    fun forWord(context: Context, word: String): String? {
        if (word.length < 3) return null
        val m = byWord ?: synchronized(this) {
            byWord ?: run {
                val count = HashMap<String, Int>()
                val first = HashMap<String, String>()
                for (e in load(context).flatMap { it.second }) for (w in e.words.split(' ').distinct()) {
                    if (w.length < 3) continue
                    count.merge(w, 1, Int::plus)
                    first.putIfAbsent(w, e.text)
                }
                first.filterKeys { (count[it] ?: 0) <= 6 && it !in COMMON }.also { byWord = it }
            }
        }
        return m[word.lowercase()]
    }
    private val COMMON = setOf("the", "and", "with", "for", "you", "not", "but", "all", "out", "off", "one", "two", "big", "little", "small", "open", "closed", "sign", "button", "symbol", "mark")

    fun search(context: Context, q: String, limit: Int): List<String> {
        val parts = q.lowercase().split(' ').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptyList()
        val all = load(context).flatMap { it.second }
        fun rank(e: One): Int {
            val w = e.words.split(' ')
            var r = 0
            for (s in parts) r += when { w.first() == s -> 0; s in w -> 1; w.any { it.startsWith(s) } -> 3; else -> return 99 }
            return r
        }
        return all.map { it to rank(it) }.filter { it.second < 99 }.sortedBy { it.second }.take(limit).map { it.first.text }
    }
}

/** Glass behind a card in a panel, lined up with the keyboard's background. */
private class GlassDrawable(private val look: Look, private val radius: Float, private val host: View, private val color: Int? = null) : Drawable() {
    private val at = IntArray(2)
    private val root = IntArray(2)
    override fun draw(c: Canvas) {
        val b = bounds
        val inset = look.density
        val r = RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        host.getLocationInWindow(at)
        look.anchor?.getLocationInWindow(root)
        look.panelGlass(c, r, radius, (at[0] - root[0]).toFloat(), (at[1] - root[1]).toFloat(), color)
    }
    override fun setAlpha(a: Int) = Unit
    override fun setColorFilter(f: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** An icon from the chosen pack as a drawable. */
class PackIcon(private val context: Context, private val pack: String, private val name: String, private val size: Int, color: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    override fun draw(c: Canvas) = Icons.draw(c, context, pack, name, bounds.exactCenterX(), bounds.exactCenterY(), size.toFloat(), paint)
    override fun setAlpha(a: Int) { paint.alpha = a }
    override fun setColorFilter(f: ColorFilter?) { paint.colorFilter = f }
    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** What a panel can ask the keyboard to do. */
interface PanelHost {
    fun insert(s: String)
    fun act(name: String)
    fun feedback(kind: Int)
    fun sendImage(f: File)
    fun language(id: String)
    /** Keeps the panel open and redraws everything after a change of settings. */
    fun reopen()
}

/** Builds the panels that cover the letters. Plain Android views, so they open at once. */
class Panels(private val context: Context, private val look: Look, private val host: PanelHost) {
    private val p: Prefs = look.p
    private val d = look.density
    private fun dp(v: Float) = (v * d).toInt()
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    fun build(name: String): View = when (name) {
        "emoji" -> emoji()
        "clip" -> clips()
        "sticker" -> stickers(false)
        "gif" -> stickers(true)
        "palette" -> themes()
        "edit" -> edit()
        "languages" -> languages()
        else -> tools()
    }

    // ---- Pieces -----------------------------------------------------------------------------------------------

    private fun text(s: String, size: Float = 14f, color: Int = look.text) = TextView(context).apply {
        text = s; textSize = size; setTextColor(color); typeface = look.font; includeFontPadding = false
    }

    private fun ripple(radius: Float) = RippleDrawable(ColorStateList.valueOf(if (look.dark) 0x33FFFFFF else 0x22000000), null, GradientDrawable().apply { cornerRadius = radius; setColor(-1) })

    private fun card(v: View, radius: Float = 16f, color: Int? = null): View {
        v.background = GlassDrawable(look, dp(radius).toFloat(), v, color)
        v.foreground = ripple(dp(radius).toFloat())
        return v
    }

    private fun tap(v: View, f: () -> Unit) { v.setOnClickListener { host.feedback(0); f() } }

    private fun iconButton(name: String, label: String, size: Float = 21f, color: Int = look.text, f: () -> Unit) = ImageView(context).apply {
        setImageDrawable(PackIcon(context, p.icons, name, dp(size), color))
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = label
        foreground = ripple(dp(14f).toFloat())
        tap(this, f)
    }

    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun scroll(v: View) = ScrollView(context).apply { isVerticalScrollBarEnabled = false; clipToPadding = false; setPadding(dp(8f), 0, dp(8f), dp(4f)); addView(v) }

    private fun head(title: String, vararg buttons: View) = row().apply {
        setPadding(dp(10f), 0, dp(4f), 0)
        addView(text(title, 13f, look.text2), LinearLayout.LayoutParams(0, wrap, 1f))
        buttons.forEach { addView(it, LinearLayout.LayoutParams(dp(42f), dp(34f))) }
    }

    /** Equal columns that wrap. */
    private fun grid(columns: Int, views: List<View>, height: Int, gap: Float = 7f) = column().apply {
        views.chunked(columns).forEach { line ->
            addView(row().apply {
                for (i in 0 until columns) {
                    val v = line.getOrNull(i) ?: View(context)
                    addView(v, LinearLayout.LayoutParams(0, height, 1f).apply { if (i > 0) marginStart = dp(gap) })
                }
            }, LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(gap) })
        }
    }

    // ---- Tools ------------------------------------------------------------------------------------------------

    private fun tools(): View {
        class T(val act: String, val icon: String, val name: String, val on: Boolean = false)
        val list = listOf(
            T("clip", "clip", "Clipboard"), T("edit", "edit", "Edit text"), T("palette", "palette", "Themes"), T("languages", "globe", "Languages"),
            T("one", "hand", "One hand", p.oneHand != 0), T("numbers", "numbers", "Number row", p.numberRow), T("dark", "moon", "Dark", look.dark), T("translate", "translate", "Translate"),
            T("sticker", "sticker", "Stickers"), T("undo", "undo", "Undo"), T("redo", "redo", "Redo"), T("resize", "height", "Resize"),
            T("gear", "gear", "Settings"),
        )
        // Compact, like Gboard: a small round icon with its name under it, five in a line
        val columns = if (context.resources.configuration.screenWidthDp > 560) 8 else 5
        return scroll(grid(columns, list.map { t ->
            column().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(6f), 0, 0)
                val icon = ImageView(context).apply {
                    setImageDrawable(PackIcon(context, p.icons, t.icon, dp(19f), if (t.on) look.onAccent else look.text))
                    scaleType = ImageView.ScaleType.CENTER
                }
                addView(card(icon, 21f, if (t.on) look.accent else null), LinearLayout.LayoutParams(dp(42f), dp(42f)))
                addView(text(t.name, 10.5f, look.text).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(1f), dp(4f), dp(1f), 0) }, LinearLayout.LayoutParams(match, wrap))
                contentDescription = t.name + if (t.on) ", on" else ""
                foreground = ripple(dp(14f).toFloat())
                tap(this) { host.act(t.act) }
                // Holding a tool puts it in the top bar
                val bar = if (t.act == "languages") "language" else t.act
                if (bar in Toolbar.icons) setOnLongClickListener { host.feedback(1); host.act("pin:$bar"); true }
            }
        }, dp(70f), 4f))
    }

    // ---- Emoji ------------------------------------------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    private fun emoji(): View {
        val groups = Emoji.load(context)
        val columns = (context.resources.configuration.screenWidthDp / 46).coerceIn(7, 16)
        val recent = p.recentEmoji.split(' ').filter { it.isNotEmpty() }.take(columns * 3).map { Emoji.One(it, "recent", false) }
        // Every group starts on a new line, so empty places fill the last one
        val cells = ArrayList<Emoji.One?>()
        val starts = ArrayList<Int>()
        for (g in listOf("Recent" to recent) + groups) {
            starts.add(cells.size)
            cells.addAll(g.second)
            while (cells.size % columns != 0) cells.add(null)
        }
        val icons = listOf("clock" to "Recent", "smile" to "Smileys", "people" to "People", "nature" to "Animals and nature", "food" to "Food", "travel" to "Travel", "sport" to "Activities", "object" to "Objects", "symbol" to "Symbols", "flag" to "Flags")
        val tabs = row()
        val list = GridView(context).apply {
            numColumns = columns
            isVerticalScrollBarEnabled = false
            selector = ripple(dp(12f).toFloat())
            setPadding(dp(4f), 0, dp(4f), 0)
            adapter = object : BaseAdapter() {
                override fun getCount() = cells.size
                override fun getItem(i: Int) = cells[i]
                override fun getItemId(i: Int) = i.toLong()
                override fun isEnabled(i: Int) = cells[i] != null
                override fun areAllItemsEnabled() = false
                override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                    val v = old as? TextView ?: TextView(context).apply { textSize = 25f; gravity = Gravity.CENTER; includeFontPadding = false; layoutParams = AbsListView.LayoutParams(match, dp(43f)); setTextColor(look.text) }
                    val e = cells[i]
                    v.text = e?.let { Emoji.tone(it, p.skinTone) } ?: ""
                    v.contentDescription = e?.words?.substringBefore(' ')
                    return v
                }
            }
            setOnItemClickListener { _, _, i, _ -> cells[i]?.let { use(Emoji.tone(it, p.skinTone)) } }
            setOnItemLongClickListener { _, v, i, _ ->
                val e = cells[i]
                if (e == null || !e.tones) false else { host.feedback(1); toneMenu(v, e); true }
            }
        }
        val marks = ArrayList<View>()
        icons.forEachIndexed { i, (icon, name) ->
            val b = iconButton(icon, name, 19f) { list.setSelection(starts[i]) }
            marks.add(b)
            tabs.addView(b, LinearLayout.LayoutParams(0, dp(32f), 1f).apply { marginStart = dp(1f); marginEnd = dp(1f) })
        }
        tabs.addView(iconButton("search", "Search emoji", 19f) { host.act("search") }, LinearLayout.LayoutParams(0, dp(32f), 1f))
        fun mark(first: Int) {
            val now = starts.indexOfLast { it <= first && (it != 0 || recent.isNotEmpty()) }.coerceAtLeast(0)
            marks.forEachIndexed { i, v -> v.background = if (i == now) GradientDrawable().apply { cornerRadius = dp(16f).toFloat(); setColor(look.card) } else null }
        }
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: AbsListView?, s: Int) = Unit
            override fun onScroll(v: AbsListView?, first: Int, visible: Int, total: Int) = mark(first + 1)
        })
        mark(if (recent.isEmpty()) starts[1] else 0)
        return column().apply {
            setPadding(dp(4f), 0, dp(4f), 0)
            addView(tabs, LinearLayout.LayoutParams(match, wrap))
            addView(list, LinearLayout.LayoutParams(match, 0, 1f))
        }
    }

    private fun use(e: String) {
        host.feedback(0)
        remember(p, e)
        host.insert(e)
    }

    private fun toneMenu(at: View, e: Emoji.One) {
        val r = row().apply { setPadding(dp(6f), dp(4f), dp(6f), dp(4f)); background = GradientDrawable().apply { cornerRadius = dp(18f).toFloat(); setColor(look.float) } }
        val pop = PopupWindow(r, wrap, wrap, false)
        Emoji.tones(e).forEachIndexed { i, s ->
            r.addView(TextView(context).apply { text = s; textSize = 26f; setTextColor(look.text); setPadding(dp(5f), dp(4f), dp(5f), dp(4f)); setOnClickListener { p.sp.edit().putInt("skin_tone", i).apply(); use(s); pop.dismiss() } })
        }
        pop.isOutsideTouchable = true
        pop.elevation = dp(6f).toFloat()
        runCatching { pop.showAsDropDown(at, -dp(60f), -dp(92f)) }
    }

    // ---- Clipboard --------------------------------------------------------------------------------------------

    private fun clips(): View {
        val store = ClipStore.get(context)
        val clips = store.list()
        val clear = iconButton("trash", "Delete all that are not pinned", 18f, look.text2) { store.clear(); host.act("shot_gone") }
        if (!p.clipboard) return empty("Clipboard history is off", "Turn on") { p.clipboard = true; host.reopen() }
        // Like Gboard: the screenshots just taken come first
        val askShots = p.clipShots && !Shots.allowed(context)
        // Only the screenshot just taken, like Gboard: not the whole gallery
        val shots = if (p.clipShots && !askShots) listOfNotNull(Shots.latest(context, Shots.KEEP_S)) else emptyList()
        if (clips.isEmpty() && shots.isEmpty() && !askShots) return empty("What you copy shows up here, and a screenshot right after you take it", null) {}
        val columns = if (context.resources.configuration.screenWidthDp > 560) 3 else 2
        val sides = List(columns) { column() }
        clips.forEachIndexed { i, c -> sides[i % columns].addView(clip(store, c), LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(7f) }) }
        val body = column().apply {
            if (shots.isNotEmpty()) addView(shotRow(shots), LinearLayout.LayoutParams(match, dp(92f)).apply { bottomMargin = dp(7f) })
            if (askShots) addView(card(row().apply {
                setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
                addView(text("See a screenshot here right after you take it", 13.5f), LinearLayout.LayoutParams(0, wrap, 1f))
                addView(text("Allow", 13.5f, look.accentOnGlass).apply { typeface = android.graphics.Typeface.create(look.font, android.graphics.Typeface.BOLD) })
                tap(this) { host.act("allow_shots") }
            }), LinearLayout.LayoutParams(match, dp(48f)).apply { bottomMargin = dp(7f) })
            if (clips.isEmpty()) addView(text("What you copy shows up here", 13.5f, look.text2).apply { gravity = Gravity.CENTER; setPadding(0, dp(14f), 0, 0) }, LinearLayout.LayoutParams(match, wrap))
            addView(row().apply {
                gravity = Gravity.TOP
                sides.forEachIndexed { i, s -> addView(s, LinearLayout.LayoutParams(0, wrap, 1f).apply { if (i > 0) marginStart = dp(7f) }) }
            }, LinearLayout.LayoutParams(match, wrap))
        }
        return column().apply {
            addView(head("Tap to paste", clear))
            addView(scroll(body), LinearLayout.LayoutParams(match, 0, 1f))
        }
    }

    /** Recent screenshots in a line that scrolls sideways; a tap sends one. */
    private fun shotRow(shots: List<android.net.Uri>): View {
        val line = row()
        shots.forEach { uri ->
            val v = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = GradientDrawable().apply { cornerRadius = dp(14f).toFloat(); setColor(look.card) }
                foreground = ripple(dp(14f).toFloat())
                contentDescription = "Screenshot"
                tap(this) { Shots.copy(context, uri)?.let { host.sendImage(it) } }
            }
            line.addView(v, LinearLayout.LayoutParams(dp(62f), match).apply { marginEnd = dp(7f) })
            line.addView(text("Screenshot just taken\nTap to send", 12.5f, look.text2).apply { setLineSpacing(0f, 1.15f) })
            line.addView(iconButton("close", "Delete from the clipboard", 14f, look.text2) { host.act("shot_gone") }, LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { marginStart = dp(8f) })
            // Small pictures are read in the background, so the panel opens at once
            LOADER.execute { val b = Shots.thumb(context, uri, dp(140f)); if (b != null) v.post { v.setImageBitmap(b) } }
        }
        return HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(line, ViewGroup.LayoutParams(wrap, match)) }
    }

    private fun clip(store: ClipStore, c: Clip) = card(row().apply {
        setPadding(dp(12f), dp(4f), dp(2f), dp(4f))
        minimumHeight = dp(52f)
        val img = c.image
        if (img != null) {
            setPadding(dp(4f), dp(4f), dp(2f), dp(4f))
            addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = GradientDrawable().apply { cornerRadius = dp(12f).toFloat(); setColor(look.card) }
                contentDescription = "Copied picture"
                setImageBitmap(thumb(File(img)))
            }, LinearLayout.LayoutParams(0, dp(96f), 1f))
        } else
        addView(text(c.text.trim().take(300), 13.5f).apply { maxLines = 3; ellipsize = TextUtils.TruncateAt.END; setLineSpacing(0f, 1.1f) }, LinearLayout.LayoutParams(0, wrap, 1f))
        addView(column().apply {
            addView(iconButton("pin", if (c.pinned) "Unpin" else "Pin", 15f, if (c.pinned) look.accentOnGlass else look.text2) { store.pin(c); host.reopen() }, LinearLayout.LayoutParams(dp(34f), dp(30f)))
            addView(iconButton("close", "Delete", 14f, look.text2) { store.remove(c); host.reopen() }, LinearLayout.LayoutParams(dp(34f), dp(30f)))
        })
        tap(this) { if (img != null) host.sendImage(File(img)) else host.insert(c.text) }
    })

    private fun empty(message: String, button: String?, f: () -> Unit) = column().apply {
        gravity = Gravity.CENTER
        addView(text(message, 14f, look.text2).apply { gravity = Gravity.CENTER; setPadding(dp(24f), 0, dp(24f), dp(14f)) })
        if (button != null) addView(card(text(button, 14f, look.onAccent).apply { gravity = Gravity.CENTER; setPadding(dp(22f), 0, dp(22f), 0); tap(this, f) }, 20f, look.accent), LinearLayout.LayoutParams(wrap, dp(40f)))
    }

    // ---- Stickers and GIFs ------------------------------------------------------------------------------------

    private fun stickers(gifs: Boolean): View {
        val files = StickerStore.list(context, gifs)
        val add = if (gifs) "add_gif" else "add_sticker"
        if (files.isEmpty()) return empty(if (gifs) "Add your own GIFs and send them with one tap" else "Turn your own pictures into stickers", if (gifs) "Add GIFs" else "Add pictures") { host.act(add) }
        val columns = (context.resources.configuration.screenWidthDp / 98).coerceIn(4, 9)
        val views = files.map { f ->
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = GradientDrawable().apply { cornerRadius = dp(16f).toFloat(); setColor(look.card) }
                foreground = ripple(dp(16f).toFloat())
                contentDescription = if (gifs) "GIF" else "Sticker"
                show(this, f)
                tap(this) { host.sendImage(f) }
                setOnLongClickListener { host.feedback(1); f.delete(); host.reopen(); true }
            }
        }
        return column().apply {
            addView(head("Tap to send, hold to delete", iconButton("plus", "Add", 20f) { host.act(add) }))
            addView(scroll(grid(columns, views, dp(84f))), LinearLayout.LayoutParams(match, 0, 1f))
        }
    }

    private fun show(v: ImageView, f: File) {
        if (f.extension == "gif" && Build.VERSION.SDK_INT >= 28) {
            val dr = runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)) { de, info, _ -> val s = maxOf(1, minOf(info.size.width, info.size.height) / 200); de.setTargetSampleSize(s) } }.getOrNull()
            v.setImageDrawable(dr)
            (dr as? AnimatedImageDrawable)?.start()
        } else v.setImageBitmap(thumb(f))
    }

    private fun thumb(f: File): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = maxOf(1, minOf(o.outWidth, o.outHeight) / 200) })
    }

    // ---- Themes -----------------------------------------------------------------------------------------------

    private fun themes(): View {
        val swatches = Presets.all.map { s ->
            val pal = if (look.dark) s.dark else s.light
            val on = s.id == p.preset && !p.photo
            FrameLayout(context).apply {
                background = object : Drawable() {
                    override fun draw(c: Canvas) {
                        val a = Paint(Paint.ANTI_ALIAS_FLAG)
                        val b = RectF(bounds).apply { inset(d * 1.5f, d * 1.5f) }
                        val rad = 16 * d
                        a.color = pal.top; c.drawRoundRect(b, rad, rad, a)
                        val g = pal.glows[1]
                        a.color = ColorUtils.setAlphaComponent(g.color, 200); c.drawCircle(b.left + b.width() * .74f, b.top + b.height() * .32f, b.height() * .2f, a)
                        a.color = pal.accent; c.drawCircle(b.left + b.width() * .26f, b.top + b.height() * .32f, b.height() * .2f, a)
                        a.style = Paint.Style.STROKE; a.strokeWidth = (if (on) 2.5f else 1f) * d; a.color = if (on) look.accentOnGlass else ColorUtils.setAlphaComponent(look.text, 50)
                        c.drawRoundRect(b, rad, rad, a)
                    }
                    override fun setAlpha(a: Int) = Unit
                    override fun setColorFilter(f: ColorFilter?) = Unit
                    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
                }
                foreground = ripple(dp(16f).toFloat())
                contentDescription = s.name
                addView(text(s.name, 12f, if (look.dark) 0xFFE9E9E8.toInt() else 0xFF1D2629.toInt()), FrameLayout.LayoutParams(wrap, wrap, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(9f) })
                tap(this) { p.photo = false; p.preset = s.id; host.reopen() }
            }
        }
        fun chip(name: String, on: Boolean, f: () -> Unit) = card(text(name, 13f, if (on) look.onAccent else look.text).apply { gravity = Gravity.CENTER; setPadding(dp(14f), 0, dp(14f), 0); tap(this) { f(); host.reopen() } }, 18f, if (on) look.accent else null)
        val chips = row().apply {
            val list = arrayListOf(
                chip("Phone", p.mode == 0) { p.mode = 0 }, chip("Light", p.mode == 1) { p.mode = 1 }, chip("Dark", p.mode == 2 && !p.pitchBlack) { p.mode = 2; p.pitchBlack = false },
                chip("Pitch black", p.mode == 2 && p.pitchBlack) { p.mode = 2; p.pitchBlack = true }, chip("Wallpaper colours", p.colorSource == 1) { p.colorSource = if (p.colorSource == 1) 0 else 1 },
            )
            if (p.photoFile.exists()) list.add(chip("My photo", p.photo) { p.photo = !p.photo })
            list.forEach { addView(it, LinearLayout.LayoutParams(wrap, dp(36f)).apply { marginEnd = dp(6f) }) }
        }
        return column().apply {
            addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; setPadding(dp(8f), 0, dp(8f), 0); addView(chips) }, LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(8f) })
            addView(scroll(column().apply {
                addView(grid(if (context.resources.configuration.screenWidthDp > 560) 6 else 4, swatches, dp(70f)))
                addView(card(text("More: shape, border, frost, icons...", 13f).apply { gravity = Gravity.CENTER; tap(this) { host.act("theme_app") } }, 18f), LinearLayout.LayoutParams(match, dp(42f)))
            }), LinearLayout.LayoutParams(match, 0, 1f))
        }
    }

    // ---- Languages --------------------------------------------------------------------------------------------

    private fun languages(): View = scroll(column().apply {
        for (id in p.languageList) {
            val l = Languages[id]
            val on = id == p.language
            addView(card(row().apply {
                setPadding(dp(18f), 0, dp(14f), 0)
                addView(text(l.name, 16f, if (on) look.onAccent else look.text), LinearLayout.LayoutParams(0, wrap, 1f))
                if (l.name != l.english) addView(text(l.english, 12f, if (on) look.onAccent else look.text2))
                tap(this) { host.language(id) }
            }, 18f, if (on) look.accent else null), LinearLayout.LayoutParams(match, dp(46f)).apply { bottomMargin = dp(6f) })
        }
        addView(card(text("Add languages", 14f).apply { gravity = Gravity.CENTER; tap(this) { host.act("languages_app") } }, 18f), LinearLayout.LayoutParams(match, dp(44f)))
    })

    // ---- Editing ----------------------------------------------------------------------------------------------

    private fun edit(): View {
        fun b(icon: String, name: String, act: String, words: Boolean = true) = card(if (words) row().apply {
            gravity = Gravity.CENTER
            addView(ImageView(context).apply { setImageDrawable(PackIcon(context, p.icons, icon, dp(19f), look.text)) }, LinearLayout.LayoutParams(dp(22f), dp(22f)))
            addView(text(name, 13f).apply { setPadding(dp(8f), 0, 0, 0) })
            tap(this) { host.act(act) }
        } else iconButton(icon, name, 24f) { host.act(act) }, 18f)
        val h = dp(49f)
        return scroll(column().apply {
            addView(grid(4, listOf(b("left", "Left", "left", false), b("up", "Up", "up", false), b("downarrow", "Down", "down", false), b("right", "Right", "right", false)), h))
            addView(grid(2, listOf(b("back", "Start of line", "home"), b("next", "End of line", "end")), h))
            addView(grid(4, listOf(b("all", "All", "all"), b("cut", "Cut", "cut"), b("copy", "Copy", "copy"), b("paste", "Paste", "paste")), h))
        })
    }

    companion object {
        private val LOADER = java.util.concurrent.Executors.newSingleThreadExecutor()
        fun remember(p: Prefs, e: String) {
            val l = listOf(e) + p.recentEmoji.split(' ').filter { it.isNotEmpty() && it != e }
            // Straight to storage: it must not redraw the keyboard
            p.sp.edit().putString("recent_emoji", l.take(48).joinToString(" ")).apply()
        }
    }
}

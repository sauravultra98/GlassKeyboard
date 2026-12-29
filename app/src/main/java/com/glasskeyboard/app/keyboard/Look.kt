package com.glasskeyboard.app.keyboard

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.core.graphics.ColorUtils
import com.glasskeyboard.app.data.Prefs
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** A soft spot of colour behind the keys. Places are parts of the keyboard's width. */
class Glow(val color: Int, val x: Float, val y: Float, val r: Float)
class Pal(val top: Int, val bottom: Int, val accent: Int, val glows: List<Glow>)
class Preset(val id: String, val name: String, val light: Pal, val dark: Pal)

object Presets {
    private fun c(v: Long) = v.toInt()
    private fun of(id: String, name: String, lt: Long, lb: Long, la: Long, dt: Long, db: Long, da: Long, vararg g: Long) = Preset(
        id, name,
        Pal(c(lt), c(lb), c(la), listOf(Glow(c(g[0]), .28f, .12f, .34f), Glow(c(g[1]), .52f, .10f, .30f), Glow(c(g[2]), .92f, .12f, .30f), Glow(c(g[3]), .12f, .62f, .34f), Glow(c(g[1]), .74f, .66f, .36f))),
        Pal(c(dt), c(db), c(da), listOf(Glow(c(g[4]), .3f, .1f, .4f), Glow(c(g[5]), .85f, .2f, .4f), Glow(c(g[4]), .7f, .65f, .4f))),
    )
    val all = listOf(
        of("glass", "Glass", 0xFFD2D8DF, 0xFFC9D3D5, 0xFFD23355, 0xFF171716, 0xFF121211, 0xFFC82145, 0xCCB5CBDD, 0xE6A4DCCB, 0xB3E3B9C4, 0x80B9D6D4, 0x40353A52, 0x33304038),
        of("ocean", "Ocean", 0xFFCFE0EE, 0xFFC2DAE6, 0xFF1467C8, 0xFF0D1822, 0xFF0A141C, 0xFF2D7FDB, 0xCC9CC9F0, 0xCC9FE3E6, 0xB3B4C4F5, 0x99A8DDE8, 0x80104B78, 0x800E5C66),
        of("aurora", "Aurora", 0xFFD9E3E4, 0xFFCFE0DC, 0xFF0F766E, 0xFF0F1716, 0xFF0C1312, 0xFF12897F, 0xCCA9E6C8, 0xCCC5B8F2, 0xB39FE8DD, 0x99CDEBB4, 0x80145C48, 0x804A3482),
        of("sunset", "Sunset", 0xFFF0DDD6, 0xFFEBD3CE, 0xFFD9480F, 0xFF1D1312, 0xFF170F10, 0xFFDD5520, 0xCCFFC59A, 0xCCFFB3B3, 0xB3F3B0DB, 0x99FFDCA0, 0x807A3216, 0x80702048),
        of("lavender", "Lavender", 0xFFE0DBEE, 0xFFD8D3E9, 0xFF6D3FD0, 0xFF15121E, 0xFF110E19, 0xFF7C4DE0, 0xCCC6B5F5, 0xCCB9C6F8, 0xB3EDB9E6, 0x99CDBDF0, 0x80402C82, 0x80612B6E),
        of("rose", "Rose", 0xFFF1DBE2, 0xFFEBD2DB, 0xFFC2185B, 0xFF1C1216, 0xFF170E12, 0xFFC92566, 0xCCFFB6CB, 0xCCF6C3DE, 0xB3FFCDBE, 0x99F2B8CF, 0x80762144, 0x80572A66),
        of("forest", "Forest", 0xFFD9E3D3, 0xFFCDDBC8, 0xFF2E7D32, 0xFF111711, 0xFF0D130D, 0xFF358A3A, 0xCCB4DBA2, 0xCCD6E6A0, 0xB3A4D8C1, 0x99C0DDAC, 0x80224F25, 0x80495018),
        of("sand", "Sand", 0xFFEBE2D3, 0xFFE3D8C6, 0xFF9A5B1E, 0xFF191510, 0xFF14110D, 0xFFA96A2C, 0xCCF2D6A8, 0xCCF6E5BD, 0xB3EBC4AC, 0x99E8D3AE, 0x80574018, 0x80573020),
        // Bright white glass with soft pastel light, or dark glass with a red glow under it; red keys
        Preset("crimson", "Crimson",
            Pal(c(0xFFF8F8FA), c(0xFFF2F2F5), c(0xFFF2224A), listOf(Glow(c(0xE6AFC6F7), .22f, .52f, .36f), Glow(c(0xE6F8BCD0), .80f, .50f, .36f), Glow(c(0xB3C6EFD2), .55f, .98f, .34f), Glow(c(0xCCFFA8BA), .03f, .84f, .28f), Glow(c(0xCCFFA8BA), .97f, .84f, .28f))),
            Pal(c(0xFF1E1E21), c(0xFF151517), c(0xFFF0203F), listOf(Glow(c(0xF2B0122F), .55f, .82f, .58f), Glow(c(0xB38F0F28), .96f, .55f, .34f), Glow(c(0x808F0F28), .06f, .72f, .32f))),
        ),
        // Vivid colours flowing into each other: something for liquid glass to bend
        Preset("liquid", "Liquid",
            Pal(c(0xFFDCE8FC), c(0xFFEBDDF8), c(0xFF0A6CFF), listOf(Glow(c(0xF27CC4FF), .14f, .20f, .42f), Glow(c(0xE6B79BFF), .62f, .12f, .38f), Glow(c(0xE6FF9FCB), .98f, .45f, .36f), Glow(c(0xD98AF0D8), .05f, .82f, .36f), Glow(c(0xD9FFC59A), .60f, .84f, .36f))),
            Pal(c(0xFF0C1030), c(0xFF150A26), c(0xFF2E8BFF), listOf(Glow(c(0xF01F5BFF), .14f, .20f, .46f), Glow(c(0xE07A2BFF), .66f, .14f, .42f), Glow(c(0xD0D4268F), .98f, .58f, .38f), Glow(c(0xC0079E9E), .05f, .82f, .40f), Glow(c(0xB03A2FD0), .55f, .84f, .40f))),
        ),
        of("graphite", "Graphite", 0xFFD9DBDE, 0xFFD0D2D6, 0xFF50565F, 0xFF161719, 0xFF111214, 0xFF5D646E, 0x66FFFFFF, 0x66F2F4F7, 0x66FFFFFF, 0x66E6E8EC, 0x40383B40, 0x40303338),
    )
    operator fun get(id: String) = all.firstOrNull { it.id == id } ?: all[0]
}

val SHAPES = listOf("rounded" to "Rounded", "squircle" to "Squircle", "pill" to "Pill", "circle" to "Bubble", "leaf" to "Leaf", "cut" to "Cut corners", "square" to "Square")

/** All colours and sizes for one drawing of the keyboard, worked out from the settings. */
class Look(val context: Context, val p: Prefs, val dark: Boolean) {
    val density = context.resources.displayMetrics.density
    /** The keyboard this look is on: panels line their glass up with it. */
    var anchor: android.view.View? = null
    private val preset = Presets[p.preset]
    private val pal = if (dark) preset.dark else preset.light
    val black = dark && p.pitchBlack

    /** Monet tint over the theme's own colours: any theme, leaning to the wallpaper by the chosen level. */
    private val wall: Int? = if (p.colorSource == 0 && p.monetTint) wallpaperColor(context, dark) else null
    private val source = when (p.colorSource) { 1 -> wallpaperColor(context, dark) ?: pal.accent; 2 -> p.accent; else -> wall ?: 0 }
    val accent: Int = saturate(if (source == 0 || wall != null && !p.monetAccent) pal.accent else readable(source))
    val onAccent = if (ColorUtils.calculateContrast(Color.WHITE, accent) >= 2.7) Color.WHITE else 0xFF16181A.toInt()
    private val t = if (source == 0) 0f else if (wall != null) p.monetLevel / 100f else if (p.accentOnly) 0f else p.tint / 100f
    /** Monet's three accent families (Android 12+), for glows in the wallpaper's own colours. */
    private val monet: List<Int>? = if (p.colorSource == 1 && p.monetStyle == 1 && !p.accentOnly && Build.VERSION.SDK_INT >= 31) runCatching {
        val ids = if (dark) listOf(android.R.color.system_accent1_700, android.R.color.system_accent2_700, android.R.color.system_accent3_700)
        else listOf(android.R.color.system_accent1_200, android.R.color.system_accent2_200, android.R.color.system_accent3_200)
        ids.map { context.getColor(it) }
    }.getOrNull() else null
    /** Colour the whole keyboard leans to when a wallpaper or own colour is picked. */
    private fun tint(c: Int, most: Float): Int {
        if (t == 0f) return c
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(source, hsl)
        val own = FloatArray(3)
        ColorUtils.colorToHSL(ColorUtils.setAlphaComponent(c, 255), own)
        val full = ColorUtils.HSLToColor(floatArrayOf(hsl[0], min(hsl[1], if (dark) .55f else .75f), if (dark) own[2] + .05f else own[2] - .04f))
        return ColorUtils.setAlphaComponent(ColorUtils.blendARGB(ColorUtils.setAlphaComponent(c, 255), full, t * most), Color.alpha(c))
    }
    /** A plain colour behind the keys, chosen for light and for dark. */
    private val plain = p.plain && !black
    val top = if (black) Color.BLACK else if (plain) (if (dark) p.plainDark else p.plainLight).let { if (wall != null) tint(it, 1f) else it } else tint(pal.top, 1f)
    val bottom = if (plain) top else if (black) Color.BLACK else tint(pal.bottom, 1f)
    private val glows = if (black || plain) emptyList() else pal.glows.mapIndexed { i, g ->
        val m = monet
        if (m != null) Glow(ColorUtils.setAlphaComponent(m[i % 3], Color.alpha(g.color)), g.x, g.y, g.r) else Glow(tint(g.color, .92f), g.x, g.y, g.r)
    }

    private val clear = p.glass / 100f
    private val milk = p.frost / 100f
    /** Liquid glass: the keys turn into clear lenses, the background into a sheet of glass. */
    private val liquid = p.liquid / 100f
    /** Translucency: on top of the glass level, how much more of the background comes through the keys, unblurred. */
    private val see = p.keyClear / 100f
    private val liquidBg = p.liquidBg / 100f
    /** Pitch black keys: black, solid, no tint. Only their border shows where they are. */
    val blackKeys = black && p.blackKeys
    /** Keys that let nothing through: glass off, or black keys. */
    private val glassHere = p.glassWhen == 0 || (p.glassWhen == 2) == dark
    // Translucency works on its own: also with the glass off, or black keys
    private val opaque = (!p.glassOn || !glassHere || blackKeys) && see == 0f
    // Pitch black: the darkness slider has its full range there too (keys a little more solid, so it shows on black)
    private val keyBase = if (p.keyColor != 0) p.keyColor else if (blackKeys) grey(0x5A * (1f - p.keyBlack / 100f))
        else if (dark) tint(grey((if (black) 0x5A else 0x4A) * (1f - p.keyDark / 100f)), .7f)
        else tint(ColorUtils.blendARGB(0xFFFBFFFF.toInt(), 0xFFC4CACD.toInt(), p.keyLight / 100f), .35f)
    /** Glass level: how much of the background shows through. */
    val keyFill: Int = if (opaque) ColorUtils.setAlphaComponent(keyBase, 255)
        else ColorUtils.setAlphaComponent(keyBase, (255 * (if (black) 1f - clear * .6f else if (dark) 1f - clear * .92f else 1f - clear * .95f) * (1f - .55f * liquid) * (1f - see)).toInt())
    // Translucent keys keep a faint sheen of glass, so they show even over black
    private val haze = ColorUtils.setAlphaComponent(Color.WHITE, (255 * maxOf(milk * (if (dark) .055f else .16f), see * (if (dark) .07f else .10f))).toInt())
    val text = if (p.textColor != 0) p.textColor else if (dark) 0xFFE9E9E8.toInt() else 0xFF1D2629.toInt()
    val text2 = ColorUtils.setAlphaComponent(text, if (dark) 170 else 190)
    val card = if (dark) 0x1FFFFFFF else 0x8CFFFFFF.toInt()
    /** For bubbles and pop-ups, which must cover what is behind them. */
    val float: Int = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(keyBase, if (dark) 235 else 245), top)

    val font: Typeface = run {
        val base = if (p.font == "own") runCatching { Typeface.createFromFile(p.fontFile) }.getOrNull() ?: Typeface.DEFAULT else Typeface.create(p.font, Typeface.NORMAL)
        if (p.fontBold) Typeface.create(base, Typeface.BOLD) else base
    }
    val spec = p.special
    val shine = p.shine / 100f
    /** Black keys always keep a thin border, or they would vanish into the black. */
    private val borderW = maxOf(if (p.borderExact >= 0) p.borderExact / 100f * density else p.border / 100f * 4f * density, if (blackKeys && p.border >= 0) 1f * density else 0f)
    /** Border below 0: the light along the edge and the dark rim fade too, down to keys with no edge at all (-100). */
    private val edgeLight = if (p.border < 0) (1f + p.border / 100f).coerceIn(0f, 1f) else 1f
    private val shadow = p.shadow / 100f
    private val depth = if (p.depthWhen == 0 || (p.depthWhen == 2) == dark) p.depth / 100f else 0f

    /** The coloured keys' own colour (shift, enter...), or the theme colour. */
    val keyAccent = if (p.accentKeyColor != 0) p.accentKeyColor else accent
    private val onKeyAccent = if (p.accentKeyText != 0) p.accentKeyText else if (ColorUtils.calculateContrast(Color.WHITE, keyAccent) >= 2.7) Color.WHITE else 0xFF16181A.toInt()
    fun accentFill() = when (spec) { 0 -> keyAccent; 1 -> ColorUtils.setAlphaComponent(keyAccent, if (dark) 90 else 70); else -> keyFill }
    fun accentText() = if (p.accentKeyText != 0) p.accentKeyText else when (spec) { 0 -> onKeyAccent; else -> ColorUtils.blendARGB(readable(keyAccent), if (dark) Color.WHITE else Color.BLACK, if (dark) .5f else .2f) }
    /** A key with no glass: for a solid space bar. */
    val solidKey: Int get() = ColorUtils.setAlphaComponent(keyBase, 255)

    val accentOnGlass get() = readable(accent)

    /** The accent, moved until it can be read on this background. */
    private fun readable(c: Int): Int {
        val h = FloatArray(3)
        ColorUtils.colorToHSL(c, h)
        repeat(20) {
            val now = ColorUtils.HSLToColor(h)
            if (ColorUtils.calculateContrast(now, if (dark) 0xFF262626.toInt() else 0xFFE4EAEE.toInt()) >= if (dark) 2.4 else 2.6) return now
            h[2] = (h[2] + if (dark) .03f else -.03f).coerceIn(0f, 1f)
        }
        return ColorUtils.HSLToColor(h)
    }

    // ---- Background -------------------------------------------------------------------------------------------

    private var w = 0
    private var h = 0
    private var sharp: Bitmap? = null
    private var frosted: Bitmap? = null
    private var frostShader: BitmapShader? = null
    private var sharpShader: BitmapShader? = null

    private fun prepare(width: Int, height: Int) {
        if (width == w && height == h && sharp != null) return
        w = width; h = height
        val space = if (p.likeBack) spacePicture else null
        val photo = if (p.photo && !black) decode(p.photoFile, width) else null
        // Soft colours need few pixels; a photo is drawn sharp
        val s = if (photo != null && p.photoBlur == 0 || space != null && p.spaceBlur == 0) 1f else 4f
        val b = Bitmap.createBitmap((width / s).toInt().coerceAtLeast(1), (height / s).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(1 / s, 1 / s)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (photo != null) {
            cover(c, photo, RectF(0f, 0f, width.toFloat(), height.toFloat()), paint)
            c.drawColor(ColorUtils.setAlphaComponent(if (dark) Color.BLACK else Color.WHITE, (255 * p.photoDim / 100f).toInt()))
            if (p.photoBlur > 0) blur(b, (p.photoBlur / 100f * 24 * density / s).toInt())
        } else {
            paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), top, bottom, Shader.TileMode.CLAMP)
            paint.isDither = true
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            for (g in glows) {
                val col = ColorUtils.setAlphaComponent(g.color, (Color.alpha(g.color) * p.glow / 100f).toInt().coerceIn(0, 255))
                paint.shader = RadialGradient(g.x * width, g.y * width, g.r * width * p.glowSize / 100f, col, ColorUtils.setAlphaComponent(col, 0), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            }
        }
        if (p.likeBack) spaceBack(c, space, RectF(0f, 0f, width.toFloat(), height.toFloat()))
        sharp = b
        sharpShader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { it.setLocalMatrix(Matrix().apply { setScale(s, s) }) }
        // What the keys show: the same picture, blurred by the frost level
        val f = Bitmap.createBitmap((width / 4).coerceAtLeast(1), (height / 4).coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        Canvas(f).drawBitmap(b, null, RectF(0f, 0f, f.width.toFloat(), f.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        blur(f, (milk * 20 * density / 4).toInt())
        frosted = f
        frostShader = if (p.frost == 0) BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { it.setLocalMatrix(Matrix().apply { setScale(s, s) }) }
        else BitmapShader(f, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { it.setLocalMatrix(Matrix().apply { setScale(width / f.width.toFloat(), height / f.height.toFloat()) }) }
    }

    /** The space bar's background over the whole keyboard; the glass of the keys then shows it too. */
    private fun spaceBack(c: Canvas, photo: Bitmap?, r: RectF) {
        when {
            p.spaceFill == 1 -> c.drawColor(ColorUtils.setAlphaComponent(accent, 255))
            p.spaceFill == 2 -> c.drawColor(p.spaceColor)
            p.spaceGlass == 1 -> c.drawColor(solidKey)
            photo == null -> { c.drawColor(haze); c.drawColor(keyFill) }
        }
        if (photo == null) return
        val pen = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 255 * p.spaceAlpha.coerceIn(0, 100) / 100 }
        if (p.spaceFit == 1) contain(c, photo, r, pen)
        else cover(c, photo, r, pen, p.spaceX.coerceIn(0, 1000) / 1000f, p.spaceY.coerceIn(0, 1000) / 1000f, p.spaceZoom.coerceIn(100, 400) / 100f)
    }

    /** What can be read straight on the background, at its top where the bar is. */
    val backInk: Int by lazy {
        val b = sharp
        if (!p.likeBack || b == null) text else {
            var sum = 0.0
            for (i in 0 until 16) for (j in 0 until 4) sum += ColorUtils.calculateLuminance(b.getPixel(b.width * (2 * i + 1) / 32, b.height * (2 * j + 1) / 64) or 0xFF000000.toInt())
            val light = sum / 64 > .36
            // The theme's own colour where that can be read
            if (light == ColorUtils.calculateLuminance(text or 0xFF000000.toInt()) < .36) text else if (light) 0xFF16181A.toInt() else Color.WHITE
        }
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** A soft light of the theme colour around a coloured key, on the background behind it. */
    fun accentGlow(c: Canvas, r: RectF) {
        if (p.accentGlow <= 0 || black) return
        val rad = maxOf(r.width(), r.height()) * (.75f + .6f * p.glowSize / 100f)
        val col = ColorUtils.setAlphaComponent(keyAccent, (170 * p.accentGlow / 100f).toInt().coerceIn(0, 255))
        glowPaint.shader = RadialGradient(r.centerX(), r.centerY(), rad, intArrayOf(col, ColorUtils.setAlphaComponent(col, Color.alpha(col) / 3), ColorUtils.setAlphaComponent(col, 0)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(r.centerX(), r.centerY(), rad, glowPaint)
    }

    fun drawBackground(c: Canvas, width: Int, height: Int) {
        prepare(width, height)
        c.drawBitmap(sharp!!, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
        if (liquidBg > 0 && !black) sheet(c, width.toFloat(), height.toFloat())
    }

    /** The background as one sheet of liquid glass: a bright top edge, its thickness under it, light on the sides and a soft streak across. */
    private fun sheet(c: Canvas, w: Float, h: Float) {
        val l = liquidBg
        val d = density
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val rim = if (dark) .42f else .95f
        // The edge's thickness: light caught just under the top
        p.shader = LinearGradient(0f, 0f, 0f, 22 * d, white(l * (if (dark) .14f else .40f)), white(0f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, 22 * d, p)
        // A streak of light across, like a curved sheet catching a window
        p.shader = LinearGradient(0f, 0f, w, h, intArrayOf(white(0f), white(l * (if (dark) .07f else .16f)), white(0f), white(l * (if (dark) .04f else .10f)), white(0f)), floatArrayOf(0f, .3f, .46f, .6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        // The sides bend the light
        for (left in listOf(true, false)) {
            val x0 = if (left) 0f else w; val x1 = if (left) 14 * d else w - 14 * d
            p.shader = LinearGradient(x0, 0f, x1, 0f, white(l * (if (dark) .10f else .26f)), white(0f), Shader.TileMode.CLAMP)
            c.drawRect(minOf(x0, x1), 0f, maxOf(x0, x1), h, p)
        }
        // A bright line along the top, fading at the ends
        p.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(white(l * rim * .3f), white(l * rim), white(l * rim * .75f), white(l * rim), white(l * rim * .3f)), floatArrayOf(0f, .2f, .5f, .8f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, 1.4f * d, p)
    }

    // ---- Glass ------------------------------------------------------------------------------------------------

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** Whether a key of this kind gets the border, from "Border on". */
    fun edgeFor(accentKey: Boolean) = when (p.borderOn) { 1 -> !accentKey; 2 -> accentKey; else -> true }

    /** One piece of glass. [color] null = the normal key fill. [edge] false leaves the border off. */
    fun glass(c: Canvas, path: Path, r: RectF, color: Int? = null, pressed: Boolean = false, flat: Boolean = false, edge: Boolean = true) {
        val solid = color != null && Color.alpha(color) > 250
        // Black keys stay pure black: no light or gloss on them
        val raised = if (flat || (blackKeys && color == null)) 0f else depth * (if (pressed) .4f else 1f)
        if (shadow > 0 && !flat) {
            // Three faint, growing outlines: a soft shadow that also works in software drawing. Depth lifts the key higher.
            line.shader = null
            c.save(); c.translate(0f, (1.6f + 1.6f * raised) * density)
            for (i in 1..3) {
                line.strokeWidth = i * (1.7f + .5f * raised) * density
                line.color = ColorUtils.setAlphaComponent(if (dark) Color.BLACK else 0xFF6E7B86.toInt(), (shadow * (if (dark) 70 else 34) * (1f + .35f * raised)).toInt().coerceAtMost(255))
                c.drawPath(path, line)
            }
            c.restore()
        }
        if (!solid && !(opaque && color == null)) {
            // Translucent: the clear background first, the frost over it only in part
            if (see > 0) aligned { s -> fill.color = Color.BLACK; fill.alpha = 255; fill.shader = s; c.drawPath(path, fill) }
            fill.color = Color.BLACK; fill.alpha = (255 * (1f - see * .9f)).toInt()
            fill.shader = frostShader
            c.drawPath(path, fill)
            fill.shader = null
            fill.color = haze
            c.drawPath(path, fill)
            fill.alpha = 255
            if (liquid > 0) lens(c, path, r)
        }
        fill.shader = null
        fill.color = color ?: keyFill
        c.drawPath(path, fill)
        if (pressed) { fill.color = if (dark) 0x33FFFFFF else 0x22000000; c.drawPath(path, fill) }
        if (raised > 0) {
            // Thick glass: light from above, a darker belly, and a gloss over the top half
            c.save(); c.clipPath(path)
            val hi = raised * (if (solid) .30f else if (dark) .16f else .42f)
            val lo = raised * (if (solid) .22f else if (dark) .30f else .10f)
            fill.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(white(hi), white(0f), shade(0f), shade(lo)), floatArrayOf(0f, .45f, .6f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(r, fill)
            val g = RectF(r.left + r.width() * .08f, r.top + 1.5f * density, r.right - r.width() * .08f, r.top + r.height() * .5f)
            fill.shader = LinearGradient(0f, g.top, 0f, g.bottom, white(raised * (if (dark && !solid) .10f else .28f)), white(0f), Shader.TileMode.CLAMP)
            c.drawRoundRect(g, g.height() / 2, g.height() / 2, fill)
            fill.shader = null
            // A dark rim along the bottom edge, like the side of a thick key
            line.shader = null
            line.strokeWidth = 2.5f * density
            line.color = shade(raised * (if (dark) .45f else .16f) * edgeLight)
            c.save(); c.clipRect(r.left, r.centerY(), r.right, r.bottom + 2 * density)
            c.drawPath(path, line)
            c.restore()
            c.restore()
        }
        if (shine > 0 && !(blackKeys && color == null)) {
            // Light caught on the inside of the edge
            c.save(); c.clipPath(path)
            line.strokeWidth = 5f * density
            val a = shine * (if (dark) .10f else .55f) * (if (solid) .35f else 1f) * edgeLight
            line.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(white(a), white(a * .15f), white(a * (if (dark) .5f else .7f))), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
            c.drawPath(path, line)
            c.restore()
        }
        if (liquid > 0 && !(blackKeys && color == null)) { specular(c, path, r, solid); if (p.prism > 0) prism(c, path, r) }
        if (borderW > 0 && edge) {
            val o = p.borderAlpha / 100f
            line.shader = null
            when (p.borderStyle) {
                1 -> {
                    // A plain line in one colour
                    line.strokeWidth = borderW
                    line.color = ColorUtils.setAlphaComponent(if (p.borderColor != 0) p.borderColor else text, (255 * o * .8f).toInt())
                }
                2 -> {
                    // Glow: a soft halo of colour outside the edge, with a bright line on top
                    val col = if (p.borderColor != 0) p.borderColor else accentOnGlass
                    for (i in 3 downTo 1) {
                        line.strokeWidth = borderW + i * 2.4f * density
                        line.color = ColorUtils.setAlphaComponent(col, (255 * o * .16f / i).toInt())
                        c.drawPath(path, line)
                    }
                    line.strokeWidth = borderW
                    line.color = ColorUtils.setAlphaComponent(col, (255 * o).toInt())
                }
                else -> {
                    line.strokeWidth = borderW
                    if (p.borderColor != 0) line.color = ColorUtils.setAlphaComponent(p.borderColor, (255 * o).toInt())
                    else {
                        line.color = Color.BLACK
                        val k = (if (solid) .4f else 1f) * o * (if (dark) 1f + .7f * raised else 1f)
                        line.shader = if (dark) LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(white(.27f * k), white(.10f * k), white(.21f * k)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
                        else LinearGradient(0f, r.top, 0f, r.bottom, white(.95f * k), white(.7f * k), Shader.TileMode.CLAMP)
                    }
                }
            }
            c.drawPath(path, line)
            line.shader = null
        }
    }

    /** The clear background, lined up the way the frosted one is (panels move it). */
    private inline fun aligned(f: (BitmapShader) -> Unit) {
        val s = sharpShader ?: return
        val keep = Matrix(); s.getLocalMatrix(keep)
        val base = Matrix(); frostShader?.getLocalMatrix(base)
        val a = FloatArray(9).also { base.getValues(it) }; val b = FloatArray(9).also { keep.getValues(it) }
        val m = Matrix(keep)
        if (frostShader != null) m.postTranslate(a[Matrix.MTRANS_X] - b[Matrix.MTRANS_X], a[Matrix.MTRANS_Y] - b[Matrix.MTRANS_Y])
        s.setLocalMatrix(m)
        f(s)
        fill.shader = null
        s.setLocalMatrix(keep)
    }

    /** Liquid glass: what is behind the key, clear and a little magnified, bent more strongly near the rim. */
    private fun lens(c: Canvas, path: Path, r: RectF) {
        val s = sharpShader ?: return
        val base = Matrix(); frostShader?.getLocalMatrix(base)
        // Panels move the frost picture to line it up: the clear one moves the same way
        val own = Matrix(); s.getLocalMatrix(own)
        val moved = FloatArray(9).also { base.getValues(it) }
        val keep = Matrix(own)
        val m = Matrix(own)
        val f = FloatArray(9).also { own.getValues(it) }
        if (frostShader != null) m.postTranslate(moved[Matrix.MTRANS_X] - f[Matrix.MTRANS_X], moved[Matrix.MTRANS_Y] - f[Matrix.MTRANS_Y])
        val zoom = 1f + .12f * liquid
        m.postScale(zoom, zoom, r.centerX(), r.centerY())
        c.save(); c.clipPath(path)
        s.setLocalMatrix(m)
        // Like Apple's liquid glass, the colours behind come through more vivid
        val vivid = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(1f + 1.1f * liquid) })
        fill.shader = s; fill.color = Color.BLACK; fill.colorFilter = vivid
        fill.alpha = (255 * liquid * .9f).toInt().coerceIn(0, 255)
        c.drawPath(path, fill)
        // The rim: bent much more, so the background seems to slide round the edge
        val rim = Matrix(m); val more = 1f + .32f * liquid
        rim.postScale(more, more, r.centerX(), r.centerY())
        s.setLocalMatrix(rim)
        line.shader = s; line.color = Color.BLACK; line.colorFilter = vivid
        line.alpha = (255 * liquid).toInt().coerceIn(0, 255)
        line.strokeWidth = minOf(r.width(), r.height()) * .34f
        c.drawPath(path, line)
        line.alpha = 255; line.shader = null; line.colorFilter = null
        fill.alpha = 255; fill.shader = null; fill.colorFilter = null
        s.setLocalMatrix(keep)
        c.restore()
    }

    /** Liquid glass: light caught on two corners (top left strongest), a soft bright inner rim. */
    private fun specular(c: Canvas, path: Path, r: RectF, solid: Boolean) {
        val l = liquid * (if (solid) .7f else 1f)
        c.save(); c.clipPath(path)
        line.shader = null
        // Light keys: a faint darker band inside the edge, so the clear glass has an outline
        if (!dark && !solid) {
            line.strokeWidth = 7f * density
            line.color = ColorUtils.setAlphaComponent(0xFF46505A.toInt(), (255 * l * .10f).toInt())
            c.drawPath(path, line)
        }
        // Soft inner rim, a little light all round the inside of the edge
        for (i in 1..3) {
            line.strokeWidth = i * 3.2f * density
            line.color = white(l * (if (dark) .08f else .22f) / i)
            c.drawPath(path, line)
        }
        // A glare over the top of the glass
        fill.shader = LinearGradient(0f, r.top, 0f, r.top + r.height() * .42f, white(l * (if (dark) .12f else .30f)), white(0f), Shader.TileMode.CLAMP)
        c.drawRect(r.left, r.top, r.right, r.top + r.height() * .42f, fill)
        fill.shader = null
        // Bright light caught on two corners: top left strongest, bottom right
        val a = l
        line.shader = android.graphics.SweepGradient(r.centerX(), r.centerY(),
            intArrayOf(white(0f), white(a * .7f), white(0f), white(0f), white(a), white(0f), white(0f)),
            floatArrayOf(0f, .125f, .25f, .5f, .625f, .75f, 1f))
        line.strokeWidth = (2f + 2f * liquid) * density
        c.drawPath(path, line)
        line.shader = null
        c.restore()
    }

    /** Thick glass splits the light at its edge: a faint rainbow round the inside of the rim. */
    private fun prism(c: Canvas, path: Path, r: RectF) {
        val a = (255 * p.prism.coerceIn(0, 100) / 100f * liquid).toInt()
        c.save(); c.clipPath(path)
        line.shader = android.graphics.SweepGradient(r.centerX(), r.centerY(), IntArray(PRISM.size) { ColorUtils.setAlphaComponent(PRISM[it], if (it % 3 == 0) a / 4 else a) }, null)
        for ((width, part) in listOf(5.5f to 90, 2.4f to 200)) {
            line.color = Color.BLACK; line.alpha = part
            line.strokeWidth = width * density
            c.drawPath(path, line)
        }
        line.alpha = 255; line.shader = null
        c.restore()
    }

    /** Liquid glass on a small shape (a key plate): a glare over the top, a bright inner rim and light caught on two corners. */
    fun gloss(c: Canvas, path: Path, r: RectF, amount: Float) {
        if (amount <= 0f) return
        c.save(); c.clipPath(path)
        line.shader = null
        for (i in 1..2) {
            line.strokeWidth = i * 2f * density
            line.color = white(amount * .28f / i)
            c.drawPath(path, line)
        }
        fill.shader = LinearGradient(0f, r.top, 0f, r.top + r.height() * .5f, white(amount * .45f), white(0f), Shader.TileMode.CLAMP)
        c.drawRect(r.left, r.top, r.right, r.top + r.height() * .5f, fill)
        fill.shader = null
        line.shader = android.graphics.SweepGradient(r.centerX(), r.centerY(),
            intArrayOf(white(0f), white(amount * .7f), white(0f), white(0f), white(amount), white(0f), white(0f)),
            floatArrayOf(0f, .125f, .25f, .5f, .625f, .75f, 1f))
        line.strokeWidth = (1.5f + 1.5f * amount) * density
        c.drawPath(path, line)
        line.shader = null
        c.restore()
    }

    private fun white(a: Float) = ColorUtils.setAlphaComponent(Color.WHITE, (255 * a).toInt().coerceIn(0, 255))
    private fun shade(a: Float) = ColorUtils.setAlphaComponent(Color.BLACK, (255 * a).toInt().coerceIn(0, 255))
    /** The coloured keys' saturation setting: 0 grey, 100 as picked, up to 150 more vivid. */
    private fun saturate(c: Int): Int {
        if (p.accentSat == 100) return c
        val h = FloatArray(3)
        ColorUtils.colorToHSL(c, h)
        h[1] = (h[1] * p.accentSat / 100f).coerceIn(0f, 1f)
        return ColorUtils.HSLToColor(h)
    }
    private fun grey(level: Float) = level.toInt().coerceIn(0, 255).let { Color.rgb(it, it, it) }

    /** The outline of a key. [round] keys (?123, enter, space) stay fully round in the rounded shapes. */
    fun shape(r: RectF, round: Boolean = false, letter: Boolean = false): Path {
        val path = Path()
        val most = min(r.width(), r.height()) / 2
        val rad = most * p.roundness / 100f
        when (p.shape) {
            "square" -> path.addRoundRect(r, 2 * density, 2 * density, Path.Direction.CW)
            "pill" -> path.addRoundRect(r, most, most, Path.Direction.CW)
            "circle" -> if (letter) path.addCircle(r.centerX(), r.centerY(), min(min(r.width() * .56f, r.height() / 2), r.width() / 2 + 2 * density), Path.Direction.CW)
            else path.addRoundRect(r, most, most, Path.Direction.CW)
            "leaf" -> { val s = most * .22f; val b = maxOf(rad * 1.35f, s).coerceAtMost(most); path.addRoundRect(r, floatArrayOf(b, b, s, s, b, b, s, s), Path.Direction.CW) }
            "cut" -> {
                val k = rad * .75f
                path.moveTo(r.left + k, r.top); path.lineTo(r.right - k, r.top); path.lineTo(r.right, r.top + k); path.lineTo(r.right, r.bottom - k)
                path.lineTo(r.right - k, r.bottom); path.lineTo(r.left + k, r.bottom); path.lineTo(r.left, r.bottom - k); path.lineTo(r.left, r.top + k); path.close()
            }
            "squircle" -> {
                val n = 2f + (100 - p.roundness) / 14f
                val wide = r.width() - 2 * most
                for (i in 0..72) {
                    val a = i / 72f * 2 * Math.PI
                    val cs = cos(a).toFloat(); val sn = sin(a).toFloat()
                    val x = sign(cs) * abs(cs).pow(2 / n) * most + sign(cs) * maxOf(0f, wide / 2)
                    val y = sign(sn) * abs(sn).pow(2 / n) * r.height() / 2
                    if (i == 0) path.moveTo(r.centerX() + x, r.centerY() + y) else path.lineTo(r.centerX() + x, r.centerY() + y)
                }
                path.close()
            }
            else -> (if (round && p.roundness > 15) most else rad).let { path.addRoundRect(r, it, it, Path.Direction.CW) }
        }
        return path
    }

    fun pill(r: RectF, radius: Float = r.height() / 2) = Path().apply { addRoundRect(r, radius, radius, Path.Direction.CW) }

    /** Another part of the same glass, drawn at an offset inside the keyboard (panels). */
    fun panelGlass(c: Canvas, r: RectF, radius: Float, dx: Float, dy: Float, color: Int? = null) {
        frostShader?.let { s ->
            val m = Matrix(); s.getLocalMatrix(m)
            val old = Matrix(m)
            m.postTranslate(-dx, -dy); s.setLocalMatrix(m)
            glass(c, pill(r, radius), r, color, flat = true)
            s.setLocalMatrix(old)
        } ?: glass(c, pill(r, radius), r, color ?: float, flat = true)
    }

    val logoPicture: Bitmap? by lazy { if (p.logo == "picture") decode(p.logoFile, 256) else null }
    val spacePicture: Bitmap? by lazy { if (p.spaceFill == 3) soft(decode(p.spaceFile, 900), p.spaceBlur) else null }
    val keysPicture: Bitmap? by lazy { if (p.keysPic != 0) soft(decode(p.keysFile, 900), p.keysBlur) else null }
    /** Letters over the keys' picture: dark on a light picture, white on a dark one. */
    val keysInk: Int by lazy { inkOver(if (dark) .02 else .8) }
    /** The same for the coloured keys, whose own colour shows through a faint picture. */
    val keysInkColoured: Int by lazy { if (spec == 0) inkOver(ColorUtils.calculateLuminance(keyAccent or 0xFF000000.toInt())) else keysInk }
    private fun inkOver(base: Double): Int {
        val b = keysPicture
        return if (b == null) text else {
            var sum = 0.0
            for (i in 0 until 16) for (j in 0 until 16) sum += ColorUtils.calculateLuminance(b.getPixel(b.width * (2 * i + 1) / 32, b.height * (2 * j + 1) / 32) or 0xFF000000.toInt())
            val a = p.keysAlpha.coerceIn(0, 100) / 100.0
            if (sum / 256 * a + base * (1 - a) > .36) 0xFF16181A.toInt() else Color.WHITE
        }
    }
    private fun soft(b: Bitmap?, amount: Int): Bitmap? {
        return if (b == null || amount <= 0) b else {
            // Blurred small: quicker, and nothing sharp is lost
            val s = minOf(1f, 360f / maxOf(b.width, b.height))
            Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), (b.height * s).toInt().coerceAtLeast(1), true)
                .copy(Bitmap.Config.ARGB_8888, true).also { blur(it, (maxOf(it.width, it.height) * .05f * amount.coerceIn(0, 100) / 100f).toInt().coerceAtLeast(1)) }
        }
    }

    companion object {
        /** Round the rim and back to the first; every third one faint, so the colours come in patches like light in a lens. */
        private val PRISM = intArrayOf(0xFF6FE3FF.toInt(), 0xFF7FA8FF.toInt(), 0xFFC38BFF.toInt(), 0xFFFF8FD0.toInt(), 0xFFFFB27A.toInt(), 0xFFFFE47A.toInt(), 0xFF6FE3FF.toInt())

        fun isDark(context: Context, p: Prefs) = when (p.mode) {
            1 -> false; 2 -> true
            else -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }

        fun of(context: Context, p: Prefs = Prefs.get(context)): Look { val dark = isDark(context, p); return Look(context, p.forDark(dark), dark) }

        /** The phone's Monet colour (Android 12+), or the wallpaper's main colour before that. */
        fun wallpaperColor(context: Context, dark: Boolean): Int? = runCatching {
            if (Build.VERSION.SDK_INT >= 31) context.getColor(if (dark) android.R.color.system_accent1_400 else android.R.color.system_accent1_600)
            else if (Build.VERSION.SDK_INT >= 27) WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb()
            else null
        }.getOrNull()

        fun decode(f: File, wide: Int): Bitmap? = runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            var s = 1
            while (o.outWidth / (s * 2) >= wide) s *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
        }.getOrNull()

        /** The whole picture, as big as fits, in the middle of [r]. */
        fun contain(c: Canvas, b: Bitmap, r: RectF, paint: Paint) {
            val s = minOf(r.width() / b.width, r.height() / b.height)
            val w = b.width * s; val h = b.height * s
            c.drawBitmap(b, null, RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2), paint)
        }

        /** Fills [r] with the picture, cutting off what does not fit. [x], [y]: which part stays, 0 to 1; [zoom]: how much bigger than needed. */
        fun cover(c: Canvas, b: Bitmap, r: RectF, paint: Paint, x: Float = .5f, y: Float = .5f, zoom: Float = 1f) {
            val s = maxOf(r.width() / b.width, r.height() / b.height) * zoom
            val w = b.width * s; val h = b.height * s
            val left = r.left + (r.width() - w) * x; val top = r.top + (r.height() - h) * y
            c.save(); c.clipRect(r)
            c.drawBitmap(b, null, RectF(left, top, left + w, top + h), paint)
            c.restore()
        }

        /** Three box blurs, which together look like a smooth blur. */
        fun blur(b: Bitmap, radius: Int) {
            if (radius < 1) return
            val w = b.width; val h = b.height
            val a = IntArray(w * h); val t = IntArray(w * h)
            b.getPixels(a, 0, w, 0, 0, w, h)
            repeat(3) { boxPass(a, t, w, h, radius); boxPass(t, a, h, w, radius) }
            b.setPixels(a, 0, w, 0, 0, w, h)
        }

        /** Blurs along the rows and writes the result turned by a quarter. */
        private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, rad: Int) {
            val n = rad * 2 + 1
            for (y in 0 until h) {
                val o = y * w
                var r = 0; var g = 0; var bl = 0
                for (i in -rad..rad) { val p = src[o + i.coerceIn(0, w - 1)]; r += p shr 16 and 255; g += p shr 8 and 255; bl += p and 255 }
                for (x in 0 until w) {
                    dst[x * h + y] = (255 shl 24) or (r / n shl 16) or (g / n shl 8) or (bl / n)
                    val i = src[o + (x + rad + 1).coerceAtMost(w - 1)]; val e = src[o + (x - rad).coerceAtLeast(0)]
                    r += (i shr 16 and 255) - (e shr 16 and 255); g += (i shr 8 and 255) - (e shr 8 and 255); bl += (i and 255) - (e and 255)
                }
            }
        }
    }
}

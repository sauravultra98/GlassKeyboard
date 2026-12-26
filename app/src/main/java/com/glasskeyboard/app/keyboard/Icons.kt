package com.glasskeyboard.app.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.PathParser

/** The icon packs in assets/icons.txt (made by tool/make_icons.py). */
object Icons {
    class Icon(val x: Float, val y: Float, val size: Float, val layers: List<Pair<Float, Path>>)

    val packs = listOf("glass" to "Glass", "plump" to "Plump", "plumpy" to "Plumpy", "aurora" to "Colourful glass", "duo" to "Two-tone", "solid" to "Solid", "line" to "Thin line", "sharp" to "Sharp")
    val logos = listOf("star" to "Star", "symbol" to "Heart", "nature" to "Paw", "smile" to "Smiley", "globe" to "Globe", "sport" to "Ball", "food" to "Food", "mic" to "Microphone")

    private var lines: Map<String, String>? = null
    private val cache = HashMap<String, Icon?>()
    private val matrix = Matrix()
    private val out = Path()
    private val star = Icon(0f, 0f, 24f, listOf(1f to PathParser.createPathFromPathData("M12 1.5C12.9 8 16 11.100 22.500 12C16 12.900 12.900 16 12 22.500C11.100 16 8 12.900 1.500 12C8 11.100 11.100 8 12 1.500z")!!))

    @Synchronized fun get(context: Context, pack: String, name: String): Icon? {
        if (name == "star") return star
        return cache.getOrPut("$pack/$name") {
            val all = lines ?: context.assets.open("icons.txt").bufferedReader().useLines { l -> l.filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t') } }.also { lines = it }
            // Colourful glass is drawn from the Plumpy shapes
            val key = listOfNotNull("$pack/$name", if (pack == "aurora") "plumpy/$name" else null, "glass/$name").firstOrNull { it in all } ?: return@getOrPut null
            val row = all[key] ?: return@getOrPut null
            // Material Symbols (24 box) need even-odd for their holes; the Plumpy shapes drawn for this app overlap on purpose
            val evenOdd = row.startsWith("0 0 24\t") && !key.startsWith("plumpy/")
            val (box, paths) = row.split('\t')
            val b = box.split(' ').map { it.toFloat() }
            val layers = paths.split('|').map { it.substringBefore(':').toFloat() to PathParser.createPathFromPathData(it.substringAfter(':')).apply { if (evenOdd) fillType = Path.FillType.EVEN_ODD } }
            Icon(b[0], b[1], b[2], if (layers.any { it.first < 0 }) details(layers) else layers)
        }
    }

    /** Plumpy from Phosphor: the largest piece is the body (soft); pieces inside it are details (-1, solid); pieces beside it are body too.
     *  With no detail inside, the whole icon is drawn solid. */
    private fun details(layers: List<Pair<Float, Path>>): List<Pair<Float, Path>> {
        val soft = layers.firstOrNull { it.first > 0 && it.first < 1 }?.first ?: .45f
        val bounds = layers.map { RectF().also { r -> it.second.computeBounds(r, true) } }
        val big = bounds.indices.maxBy { bounds[it].width() * bounds[it].height() }
        val body = RectF(bounds[big]).apply { val s = width() * .02f; inset(-s, -s) }
        val marked = layers.mapIndexed { i, (_, p) -> (if (i == big) soft else if (body.contains(bounds[i])) -1f else soft) to p }
        val out = if (marked.none { it.first < 0 }) marked.map { 1f to it.second } else marked
        // The body first, so the details are drawn over it
        return out.sortedBy { if (it.first < 0) 1 else 0 }
    }

    /** Every icon name there is (each one has a Glass version, which other packs fall back to). */
    @Synchronized fun names(context: Context): List<String> {
        get(context, "glass", "star")
        val all = lines ?: context.assets.open("icons.txt").bufferedReader().useLines { l -> l.filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t') } }.also { lines = it }
        return all.keys.filter { it.startsWith("glass/") }.map { it.removePrefix("glass/") }.sorted()
    }

    private val middles = HashMap<String, Pair<Float, Float>>()

    /** How far the middle of what is drawn lies from the middle of the icon's box, as a part of its size.
     *  [round]: the middle of the smallest circle round it, which is what looks centred on a round plate. */
    @Synchronized fun middle(context: Context, pack: String, name: String, round: Boolean): Pair<Float, Float> = middles.getOrPut("$pack/$name/$round") {
        val icon = get(context, pack, name) ?: return@getOrPut 0f to 0f
        val all = RectF(); val one = RectF()
        for ((_, p) in icon.layers) { p.computeBounds(one, true); all.union(one) }
        var x = all.centerX(); var y = all.centerY()
        if (round) {
            val pts = icon.layers.flatMap { (_, p) -> p.approximate(icon.size / 200f).toList().chunked(3).map { it[1] to it[2] } }
            // Steps towards the farthest point, each smaller than the last, settle on the circle's middle
            for (i in 1..400) { val far = pts.maxByOrNull { (a, b) -> (a - x) * (a - x) + (b - y) * (b - y) } ?: break; x += (far.first - x) / (i + 1); y += (far.second - y) / (i + 1) }
        }
        (x - icon.x) / icon.size - .5f to (y - icon.y) / icon.size - .5f
    }

    /** Draws [name] centred on [cx],[cy]. */
    @Synchronized fun draw(c: Canvas, context: Context, pack: String, name: String, cx: Float, cy: Float, size: Float, paint: Paint, solid: Boolean = false, bodyAmount: Float = 1f, bodyColor: Int = 0) {
        val icon = get(context, pack, name) ?: return
        val a = paint.alpha
        val s = size / icon.size
        matrix.setScale(s, s)
        matrix.preTranslate(-icon.x, -icon.y)
        matrix.postTranslate(cx - size / 2, cy - size / 2)
        val hasDetail = icon.layers.any { it.first < 0 || it.first >= 1 }
        val hasBody = icon.layers.any { it.first > 0 && it.first < 1 }
        val colourful = pack == "aurora"
        if (colourful) {
            // Colourful glass: a bright coloured body, with frosted white parts over it
            val (top, bottom) = colours(name)
            val l = cx - size / 2; val t = cy - size / 2
            fill.shader = LinearGradient(l, t, l + size, t + size, intArrayOf(lighter(top), top, bottom), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
        }
        for ((o, p) in icon.layers) {
            val body = o > 0 && o < 1
            // On a round background, a round soft body would only make a second circle: leave it out
            if (solid && body && hasDetail) continue
            p.transform(matrix, out)
            out.fillType = p.fillType
            if (colourful) {
                if (body || !hasBody) { fill.alpha = a; c.drawPath(out, fill) }
                else { frost.alpha = a * 235 / 255; c.drawPath(out, frost) }
                continue
            }
            // Plumpy: soft shapes and solid details in the same colour; details (-1) are solid
            if (body && (bodyAmount != 1f || bodyColor != 0)) {
                // The soft body, as strong and in the colour asked for
                if (bodyAmount <= 0f) continue
                soft.color = if (bodyColor != 0) bodyColor else paint.color
                soft.alpha = (a * o * bodyAmount).toInt().coerceIn(0, 255)
                c.drawPath(out, soft)
                continue
            }
            paint.alpha = (a * (if (o < 0) 1f else o)).toInt()
            c.drawPath(out, paint)
        }
        paint.alpha = a
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frost = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; setShadowLayer(1.2f, 0f, .6f, 0x40000000) }

    private fun lighter(c: Int) = androidx.core.graphics.ColorUtils.blendARGB(c, Color.WHITE, .35f)

    /** Each icon has its own two colours, like the glass app icons on new phones. */
    private fun colours(name: String): Pair<Int, Int> = when (name) {
        "clip", "paste", "copy", "cut" -> 0xFFFFB547.toInt() to 0xFFFF7A1A.toInt()
        "sticker", "smile", "emoji" -> 0xFFFFD34E.toInt() to 0xFFFF9F1C.toInt()
        "translate", "globe", "language" -> 0xFF4FC3F7.toInt() to 0xFF2F6BFF.toInt()
        "gear", "settings" -> 0xFF9AA5B8.toInt() to 0xFF56627A.toInt()
        "palette", "theme" -> 0xFFE879F9.toInt() to 0xFF8B5CF6.toInt()
        "mic" -> 0xFFFF6B8B.toInt() to 0xFFE5254B.toInt()
        "grid" -> 0xFF8C9EFF.toInt() to 0xFF5B4BFF.toInt()
        "shift", "caps" -> 0xFF5EEAD4.toInt() to 0xFF10A37F.toInt()
        "del", "close" -> 0xFFFF8A80.toInt() to 0xFFE53935.toInt()
        "enter", "back", "search" -> 0xFF60A5FA.toInt() to 0xFF4F46E5.toInt()
        "moon", "dark" -> 0xFF818CF8.toInt() to 0xFF312E81.toInt()
        else -> PAIRS[(name.hashCode() and 0x7fffffff) % PAIRS.size]
    }
    private val PAIRS = listOf(
        0xFF4FC3F7.toInt() to 0xFF2F6BFF.toInt(), 0xFFFFB547.toInt() to 0xFFFF7A1A.toInt(), 0xFFE879F9.toInt() to 0xFF8B5CF6.toInt(),
        0xFF5EEAD4.toInt() to 0xFF10A37F.toInt(), 0xFFFF6B8B.toInt() to 0xFFE5254B.toInt(), 0xFF8C9EFF.toInt() to 0xFF5B4BFF.toInt(),
    )
}

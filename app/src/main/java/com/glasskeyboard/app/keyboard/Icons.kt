package com.glasskeyboard.app.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.PathParser

/** The icon packs in assets/icons.txt (made by tool/make_icons.py). */
object Icons {
    class Icon(val x: Float, val y: Float, val size: Float, val layers: List<Pair<Float, Path>>)

    val packs = listOf("glass" to "Glass", "plump" to "Plump", "plumpy" to "Plumpy", "duo" to "Two-tone", "solid" to "Solid", "line" to "Thin line", "sharp" to "Sharp")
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
            val key = if ("$pack/$name" in all) "$pack/$name" else "glass/$name"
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

    /** Draws [name] centred on [cx],[cy]. */
    @Synchronized fun draw(c: Canvas, context: Context, pack: String, name: String, cx: Float, cy: Float, size: Float, paint: Paint) {
        val icon = get(context, pack, name) ?: return
        val a = paint.alpha
        val s = size / icon.size
        matrix.setScale(s, s)
        matrix.preTranslate(-icon.x, -icon.y)
        matrix.postTranslate(cx - size / 2, cy - size / 2)
        for ((o, p) in icon.layers) {
            p.transform(matrix, out)
            out.fillType = p.fillType
            // Plumpy: soft shapes and solid details in the same colour; details (-1) are solid
            paint.alpha = (a * (if (o < 0) 1f else o)).toInt()
            c.drawPath(out, paint)
        }
        paint.alpha = a
    }
}

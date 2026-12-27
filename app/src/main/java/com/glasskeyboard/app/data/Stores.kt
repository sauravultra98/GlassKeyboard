package com.glasskeyboard.app.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A copied text, or a copied picture ([image] is then its file in the app's folder). */
class Clip(val text: String, val time: Long, val pinned: Boolean, val image: String? = null) {
    val key get() = image ?: text
}

/** Copied texts and pictures, newest first, pinned ones on top. Only in the app's private folder; never backed up. */
class ClipStore private constructor(context: Context) {
    private val file = File(context.noBackupFilesDir, "clips.json")
    private val pictures = File(context.filesDir, "clips")
    private val prefs = Prefs.get(context)
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var clips: List<Clip> = runCatching {
        JSONArray(file.readText()).let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { Clip(it.getString("t"), it.getLong("at"), it.getBoolean("p"), it.optString("i").ifEmpty { null }) } } }
    }.getOrDefault(emptyList())

    @Synchronized fun list(now: Long = System.currentTimeMillis()): List<Clip> {
        val old = prefs.clipHours.takeIf { it > 0 }?.let { now - it * 3600_000L } ?: 0
        val keep = clips.filter { (it.pinned || it.time >= old) && (it.image == null || File(it.image).exists()) }
        if (keep.size != clips.size) save(keep)
        return keep.sortedWith(compareByDescending<Clip> { it.pinned }.thenByDescending { it.time })
    }
    @Synchronized fun add(text: String) {
        if (!prefs.clipboard || text.isBlank()) return
        put(Clip(text.take(MAX_TEXT), System.currentTimeMillis(), false))
    }
    /** A copied picture: kept as a file of its own. */
    fun addImage(context: Context, uri: Uri) {
        if (!prefs.clipboard) return
        val f = runCatching {
            val type = context.contentResolver.getType(uri) ?: "image/png"
            val ext = when { "gif" in type -> "gif"; "webp" in type -> "webp"; "jpeg" in type || "jpg" in type -> "jpg"; else -> "png" }
            // Copied first next to the app, then moved in: a save meanwhile does not take it for an old one
            val out = File(context.cacheDir, "${System.currentTimeMillis()}.$ext")
            context.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
            if (out.length() > 15_000_000L || out.length() == 0L) { out.delete(); null } else out
        }.getOrNull() ?: return
        synchronized(this) {
            pictures.mkdirs()
            val dest = File(pictures, f.name)
            if (!f.renameTo(dest)) { f.delete(); return }
            put(Clip("", System.currentTimeMillis(), false, dest.path))
        }
    }
    private fun put(c: Clip) {
        val old = clips.firstOrNull { it.key == c.key }
        val rest = clips.filter { it.key != c.key }
        // Long logs add up: the oldest that are not pinned make way
        var room = MAX_ALL - c.text.length - rest.filter { it.pinned }.sumOf { it.text.length }
        val others = rest.filter { !it.pinned }.sortedByDescending { it.time }.take(39).takeWhile { room -= it.text.length; room >= 0 }
        save(listOf(Clip(c.text, c.time, old?.pinned == true, c.image)) + rest.filter { it.pinned } + others)
    }
    @Synchronized fun pin(c: Clip) = save(clips.map { if (it.key == c.key) Clip(it.text, System.currentTimeMillis(), !it.pinned, it.image) else it })
    @Synchronized fun remove(c: Clip) = save(clips.filter { it.key != c.key })
    @Synchronized fun clear() = save(clips.filter { it.pinned })

    private fun save(l: List<Clip>) {
        clips = l
        // Written in the background, one after the other: long texts would hold up the typing
        writer.execute {
            if (clips !== l) return@execute
            runCatching {
                val part = File(file.path + ".part")
                part.writeText(JSONArray(l.map { JSONObject().put("t", it.text).put("at", it.time).put("p", it.pinned).apply { it.image?.let { i -> put("i", i) } } }).toString())
                part.renameTo(file)
            }
        }
        // Pictures no longer in the list are deleted
        val used = l.mapNotNull { it.image }.toSet()
        pictures.listFiles()?.forEach { if (it.path !in used) it.delete() }
    }

    companion object {
        /** The longest text kept, in letters: more than Android lets an app copy as plain text. */
        const val MAX_TEXT = 1_000_000
        private const val MAX_ALL = 3_000_000
        @Volatile private var it: ClipStore? = null
        fun get(context: Context): ClipStore = it ?: synchronized(this) { it ?: ClipStore(context.applicationContext).also { s -> it = s } }
    }
}

/** The user's own stickers and GIFs, copied into the app's folder. */
object StickerStore {
    private fun dir(context: Context) = File(context.filesDir, "stickers").apply { mkdirs() }
    fun list(context: Context, gifs: Boolean): List<File> =
        dir(context).listFiles().orEmpty().filter { it.extension.equals("gif", true) == gifs }.sortedByDescending { it.lastModified() }

    /** Copies the pictures in; returns how many worked. */
    fun add(context: Context, uris: List<Uri>): Int = uris.count { uri ->
        runCatching {
            val type = context.contentResolver.getType(uri) ?: "image/png"
            val ext = when { "gif" in type -> "gif"; "webp" in type -> "webp"; "jpeg" in type || "jpg" in type -> "jpg"; else -> "png" }
            val out = File(dir(context), "${System.nanoTime()}.$ext")
            context.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
            if (out.length() > 12_000_000L) { out.delete(); error("too large") }
        }.isSuccess
    }
    fun mime(f: File) = when (f.extension.lowercase()) { "gif" -> "image/gif"; "webp" -> "image/webp"; "jpg" -> "image/jpeg"; else -> "image/png" }
}

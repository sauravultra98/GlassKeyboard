package com.glasskeyboard.app.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Clip(val text: String, val time: Long, val pinned: Boolean)

/** Copied texts, newest first, pinned ones on top. Only in the app's private folder; never backed up. */
class ClipStore private constructor(context: Context) {
    private val file = File(context.noBackupFilesDir, "clips.json")
    private val prefs = Prefs.get(context)
    private var clips: List<Clip> = runCatching {
        JSONArray(file.readText()).let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { Clip(it.getString("t"), it.getLong("at"), it.getBoolean("p")) } } }
    }.getOrDefault(emptyList())

    @Synchronized fun list(now: Long = System.currentTimeMillis()): List<Clip> {
        val old = prefs.clipHours.takeIf { it > 0 }?.let { now - it * 3600_000L } ?: 0
        val keep = clips.filter { it.pinned || it.time >= old }
        if (keep.size != clips.size) save(keep)
        return keep.sortedWith(compareByDescending<Clip> { it.pinned }.thenByDescending { it.time })
    }
    @Synchronized fun add(text: String) {
        if (!prefs.clipboard || text.isBlank() || text.length > 20_000) return
        val old = clips.firstOrNull { it.text == text }
        val rest = clips.filter { it.text != text }
        save(listOf(Clip(text, System.currentTimeMillis(), old?.pinned == true)) + rest.filter { it.pinned } + rest.filter { !it.pinned }.take(39))
    }
    @Synchronized fun pin(c: Clip) = save(clips.map { if (it.text == c.text) Clip(it.text, System.currentTimeMillis(), !it.pinned) else it })
    @Synchronized fun remove(c: Clip) = save(clips.filter { it.text != c.text })
    @Synchronized fun clear() = save(clips.filter { it.pinned })

    private fun save(l: List<Clip>) {
        clips = l
        runCatching { file.writeText(JSONArray(l.map { JSONObject().put("t", it.text).put("at", it.time).put("p", it.pinned) }).toString()) }
    }

    companion object {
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

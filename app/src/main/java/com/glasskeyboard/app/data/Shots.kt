package com.glasskeyboard.app.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import java.io.File

/** The phone's recent screenshots, for the clipboard panel. Read only when the user allowed it. */
object Shots {
    /** How long a new screenshot stays in the clipboard. */
    const val KEEP_S = 15 * 60L
    /** And in the bar. */
    const val CHIP_S = 2 * 60L

    fun permissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun allowed(c: Context) = permissions().any { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Like Gboard: only the screenshot just taken, in the last [seconds]; null when there is none. */
    fun latest(c: Context, seconds: Long): Uri? = recent(c, seconds, 1).firstOrNull()

    /** Deleted from the clipboard: what was taken up to now does not come back. The pictures themselves stay in the gallery. */
    fun dismiss(c: Context) = Prefs.get(c).sp.edit().putLong(GONE, System.currentTimeMillis() / 1000).apply()
    const val GONE = "shots_gone"

    /** False once the picture was deleted from the phone. */
    fun exists(c: Context, uri: Uri): Boolean = runCatching {
        c.contentResolver.query(uri, arrayOf(MediaStore.Images.Media._ID), null, null, null)?.use { it.moveToFirst() }
    }.getOrNull() ?: true

    /** Newest first, taken in the last [seconds]. */
    fun recent(c: Context, seconds: Long, max: Int = 12): List<Uri> {
        if (!allowed(c)) return emptyList()
        val now = System.currentTimeMillis() / 1000
        // A time still to come means the clock was set back: it counts for nothing
        val gone = Prefs.get(c).sp.getLong(GONE, 0L).takeIf { it <= now } ?: 0L
        val since = maxOf(now - seconds, gone + 1)
        val col = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val (where, args) = if (Build.VERSION.SDK_INT >= 29)
            "(${MediaStore.Images.Media.RELATIVE_PATH} LIKE ? OR ${MediaStore.Images.Media.BUCKET_DISPLAY_NAME} LIKE ?) AND ${MediaStore.Images.Media.DATE_ADDED} >= ?" to arrayOf("%Screenshot%", "%Screenshot%", "$since")
        else @Suppress("DEPRECATION") "${MediaStore.Images.Media.DATA} LIKE ? AND ${MediaStore.Images.Media.DATE_ADDED} >= ?" to arrayOf("%Screenshot%", "$since")
        val out = ArrayList<Uri>()
        runCatching {
            c.contentResolver.query(col, arrayOf(MediaStore.Images.Media._ID), where, args, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { q ->
                while (q.moveToNext() && out.size < max) out.add(ContentUris.withAppendedId(col, q.getLong(0)))
            }
        }
        return out
    }

    fun thumb(c: Context, uri: Uri, px: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 29) c.contentResolver.loadThumbnail(uri, Size(px, px), null)
        else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = maxOf(1, minOf(o.outWidth, o.outHeight) / px) }) }
        }
    }.getOrNull()

    /** A copy in the app's own folder, which can be handed to the app being typed in. */
    fun copy(c: Context, uri: Uri): File? = runCatching {
        val dir = File(c.filesDir, "shots").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val type = c.contentResolver.getType(uri) ?: "image/png"
        val out = File(dir, "screenshot-${System.currentTimeMillis()}." + if ("jpeg" in type || "jpg" in type) "jpg" else if ("webp" in type) "webp" else "png")
        c.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        out
    }.getOrNull()
}

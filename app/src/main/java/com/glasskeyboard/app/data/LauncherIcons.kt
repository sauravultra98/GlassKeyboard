package com.glasskeyboard.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File

/** Icon packs made for launchers (Nova, ADW, Apex and others) that are installed on this phone. */
object LauncherIcons {
    class Pack(val id: String, val name: String)

    /** The same list is in the manifest's queries: without it Android hides the packs. */
    private val ACTIONS = listOf("org.adw.launcher.THEMES", "org.adw.launcher.icons.ACTION_PICK_ICON", "com.novalauncher.THEME", "com.gau.go.launcherex.theme", "com.anddoes.launcher.THEME", "com.fede.launcher.THEME_ICONPACK", "com.dlto.atom.launcher.THEME")

    fun packs(c: Context): List<Pack> {
        val pm = c.packageManager
        return ACTIONS.flatMap { a -> runCatching { pm.queryIntentActivities(Intent(a), PackageManager.GET_META_DATA) }.getOrDefault(emptyList()) }
            .distinctBy { it.activityInfo.packageName }
            .map { Pack(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(pm).toString()) }
            .sortedBy { it.name.lowercase() }
    }

    /** The names of a pack's icons, from its list for pickers and its list of apps. */
    fun names(c: Context, pack: String): List<String> {
        val res = runCatching { c.packageManager.getResourcesForApplication(pack) }.getOrNull() ?: return emptyList()
        val all = LinkedHashSet<String>()
        for (file in listOf("drawable", "appfilter")) {
            val before = all.size
            runCatching { val id = res.getIdentifier(file, "xml", pack); if (id != 0) res.getXml(id).use { read(it, all) } }
            if (all.size == before) runCatching { res.assets.open("$file.xml").use { s -> read(Xml.newPullParser().apply { setInput(s, null) }, all) } }
        }
        return all.toList()
    }

    /** Collects the drawable of every item; a broken end of the file keeps what was read before it. */
    fun read(x: XmlPullParser, into: MutableSet<String>) {
        while (true) {
            val e = x.next()
            if (e == XmlPullParser.END_DOCUMENT) return
            if (e == XmlPullParser.START_TAG && x.name == "item") x.getAttributeValue(null, "drawable")?.trim()?.takeIf { it.isNotEmpty() }?.let { into.add(it) }
        }
    }

    fun picture(c: Context, pack: String, name: String, side: Int): Bitmap? = runCatching {
        val res = c.packageManager.getResourcesForApplication(pack)
        val id = res.getIdentifier(name, "drawable", pack).takeIf { it != 0 } ?: res.getIdentifier(name, "mipmap", pack)
        if (id == 0) return null
        val d = res.getDrawable(id, null)
        val w = d.intrinsicWidth.coerceAtLeast(1); val h = d.intrinsicHeight.coerceAtLeast(1)
        val s = side.toFloat() / maxOf(w, h)
        val dw = (w * s).toInt().coerceAtLeast(1); val dh = (h * s).toInt().coerceAtLeast(1)
        Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also {
            d.setBounds((side - dw) / 2, (side - dh) / 2, (side + dw) / 2, (side + dh) / 2)
            d.draw(Canvas(it))
        }
    }.getOrNull()

    fun save(c: Context, pack: String, name: String, out: File): Boolean = runCatching {
        val b = picture(c, pack, name, 256) ?: return false
        out.parentFile?.mkdirs()
        out.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }.getOrDefault(false)
}

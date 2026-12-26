package com.glasskeyboard.app.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Theme packs: a light look and a dark look together, kept as files in the app and shared as .json files. */
object Packs {
    class Pack(val file: File, val name: String)

    private fun dir(context: Context) = File(context.filesDir, "packs").apply { mkdirs() }

    fun list(context: Context): List<Pack> = dir(context).listFiles { f -> f.extension == "json" }.orEmpty()
        .sortedBy { it.lastModified() }
        .mapNotNull { f -> runCatching { Pack(f, JSONObject(f.readText()).optString("name", f.nameWithoutExtension)) }.getOrNull() }

    /** A name not used yet: "Theme pack 1", "Theme pack 2"... */
    fun nextName(context: Context): String {
        val used = list(context).map { it.name }.toSet()
        return generateSequence(1) { it + 1 }.map { "Theme pack $it" }.first { it !in used }
    }

    fun save(context: Context, pack: JSONObject): Pack {
        val name = pack.optString("name").ifBlank { nextName(context) }
        val safe = name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifEmpty { "pack" }
        var f = File(dir(context), "$safe.json"); var i = 2
        while (f.exists() && runCatching { JSONObject(f.readText()).optString("name") }.getOrNull() != name) f = File(dir(context), "$safe $i.json").also { i++ }
        f.writeText(pack.put("name", name).toString(2))
        return Pack(f, name)
    }

    fun read(p: Pack): JSONObject? = runCatching { JSONObject(p.file.readText()) }.getOrNull()

    /** A file someone shared: only a real Glass Keyboard pack is taken. */
    fun parse(text: String): JSONObject? = runCatching { JSONObject(text) }.getOrNull()?.takeIf { it.has("glassKeyboardPack") && it.optJSONObject("light") != null }

    fun delete(p: Pack) { p.file.delete() }
}

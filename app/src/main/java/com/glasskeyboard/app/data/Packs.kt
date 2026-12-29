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

    /** A new name; the file stays where it is. */
    fun rename(p: Pack, name: String): Boolean {
        val n = name.trim().take(40)
        if (n.isEmpty()) return false
        val o = read(p) ?: return false
        p.file.writeText(o.put("name", n).toString(2))
        return true
    }

    /** Packs that come with the app. */
    fun builtIn(): List<Pair<String, JSONObject>> = listOf("Crimson glass" to crimson(), "Liquid glass" to liquid())

    /** Liquid glass all over: clear lenses for keys, tinted glass for the coloured ones, a glass bar, and one sheet of glass behind them. */
    private fun liquid(): JSONObject {
        val common = listOf(
            "preset" to "sliquid", "color_source" to "i0", "icons" to "sglass", "logo" to "sstar", "badge" to "btrue", "badge_style" to "i0",
            "bar_style" to "i1", "bar_buttons" to "i0", "shape" to "srounded", "roundness" to "i74", "space_round" to "i100", "gap" to "i56",
            "glass_on" to "btrue", "liquid_bg" to "i85", "special" to "i1", "space_fill" to "i0",
            "border_style" to "i0", "glow_size" to "i110",
        )
        fun look(vararg extra: Pair<String, String>) = JSONObject().apply { (common + extra).forEach { (k, v) -> put(k, v) } }
        return JSONObject().apply {
            put("glassKeyboardPack", 1); put("name", "Liquid glass")
            put("light", look("liquid" to "i100", "prism" to "i80", "glow" to "i100", "accent_key_text" to "i${0xFF10246B.toInt()}", "glass" to "i90", "frost" to "i14", "key_clear" to "i45", "shine" to "i55", "depth" to "i22", "shadow" to "i30", "border" to "i16"))
            // Darker, calmer glass: at full strength the lenses turn the colours into paint
            put("dark", look("liquid" to "i62", "prism" to "i100", "glow" to "i80", "accent_key_text" to "i${0xFFFFFFFF.toInt()}", "glass" to "i74", "frost" to "i30", "key_clear" to "i25", "shine" to "i45", "depth" to "i22", "shadow" to "i35", "border" to "i14"))
        }
    }

    private fun crimson(): JSONObject {
        val common = listOf(
            "preset" to "scrimson", "color_source" to "i0", "icons" to "splumpy", "logo" to "sgoogle", "badge" to "btrue", "badge_style" to "i0",
            "bar_style" to "i1", "bar_buttons" to "i2", "bar_fill" to "i1", "bar_fill_centre" to "i3", "shape" to "srounded",
            // Thin soft glass: almost no raised edge, a light shadow, a fine bright outline
            "roundness" to "i40", "glass_on" to "btrue", "shine" to "i55", "depth" to "i12", "shadow" to "i28", "border" to "i18", "border_style" to "i0", "space_fill" to "i0", "special" to "i0", "accent_glow" to "i45", "liquid" to "i60", "liquid_bg" to "i50",
        )
        fun look(vararg extra: Pair<String, String>) = JSONObject().apply { (common + extra).forEach { (k, v) -> put(k, v) } }
        return JSONObject().apply {
            put("glassKeyboardPack", 1); put("name", "Crimson glass")
            put("light", look("glass" to "i84", "frost" to "i55", "key_light" to "i0", "font_bold" to "bfalse"))
            put("dark", look("glass" to "i52", "frost" to "i35", "key_dark" to "i0", "font_bold" to "btrue"))
        }
    }

}

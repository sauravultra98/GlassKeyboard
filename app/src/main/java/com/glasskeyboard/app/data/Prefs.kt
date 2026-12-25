package com.glasskeyboard.app.data

import android.content.Context
import android.content.SharedPreferences
import com.glasskeyboard.app.engine.Languages
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Every choice the user can make. The keyboard and the settings app share one instance; [version] goes up on each change. */
class Prefs private constructor(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("glass", Context.MODE_PRIVATE)
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version
    private val dir = File(context.filesDir, "pics")

    // Theme
    var mode by int("mode", 0)                      // 0 phone, 1 light, 2 dark
    var preset by string("preset", "glass")
    var colorSource by int("color_source", 0)       // 0 the theme's own, 1 wallpaper (Monet), 2 own colour
    var accent by int("accent", 0xFFD23355.toInt())
    var accentSat by int("accent_sat", 100)         // saturation of the coloured keys, 100 = as picked
    var tint by int("tint", 40)                     // how strongly the colour fills the whole keyboard
    var accentOnly by bool("accent_only", false)    // the picked colour goes on the coloured keys only
    var monetStyle by int("monet_style", 0)         // 0 one colour, 1 the wallpaper's whole palette
    var monetTint by bool("monet_tint", false)      // with the theme's own colours: lean them to the wallpaper (Monet)
    var monetLevel by int("monet_level", 35)        // how far they lean
    var monetAccent by bool("monet_accent", true)   // coloured keys take the Monet colour too
    var pitchBlack by bool("pitch_black", false)
    var glow by int("glow", 100)
    var photo by bool("photo", false)
    var photoDim by int("photo_dim", 20)
    var photoBlur by int("photo_blur", 0)
    var plain by bool("plain", false)               // one plain colour behind the keys instead of glows
    var plainLight by int("plain_light", 0xFFEEEEEE.toInt())
    var plainDark by int("plain_dark", 0xFF000000.toInt())

    // Keys
    var shape by string("shape", "rounded")
    var roundness by int("roundness", 53)
    var glassWhen by int("glass_when", 0)         // glass in 0 light and dark, 1 light only, 2 dark only
    var depthWhen by int("depth_when", 0)         // 3D depth in the same way
    var dayNight by bool("day_night", false)       // the saved day theme when the phone is light, the night theme when dark
    var glassOn by bool("glass_on", true)           // off = solid keys, nothing shows through
    var blackKeys by bool("black_keys", false)      // with pitch black: keys black too, no tint
    var glass by int("glass", 45)
    var frost by int("frost", 50)
    var shine by int("shine", 60)
    var border by int("border", 25)                 // width, 100 = 4 dp
    var borderColor by int("border_color", 0)       // 0 = automatic
    var borderAlpha by int("border_alpha", 100)
    var borderStyle by int("border_style", 0)       // 0 glass edge, 1 solid line, 2 glow
    var borderOn by int("border_on", 0)             // 0 every key, 1 letter keys, 2 coloured keys
    var shadow by int("shadow", 40)
    var depth by int("depth", 60)                   // raised, thick glass
    var gap by int("gap", 50)
    var height by int("height", 104)
    var keyColor by int("key_color", 0)
    var keyDark by int("key_dark", 19)              // dark mode: how black the keys are
    var keyBlack by int("key_black", 100)          // black keys: how black (100 = pure black)
    var spaceRound by int("space_round", -1)       // space bar corners, % of fully round; -1 = like the other keys
    var keyLight by int("key_light", 0)             // light mode: how grey the keys are (0 = white)
    var roundAccent by bool("round_accent", false)  // coloured keys fully round
    var textColor by int("text_color", 0)
    var special by int("special", 0)                // red keys: 0 filled, 1 tinted glass, 2 plain
    var font by string("font", "sans-serif-medium")
    var fontSize by int("font_size", 100)
    var fontBold by bool("font_bold", false)
    var bottomSpace by int("bottom_space", 6)

    // Space bar
    var logo by string("logo", "star")              // none, star, language, text, picture or an icon name
    var logoText by string("logo_text", "")
    var logoColor by int("logo_color", 0)
    var badge by bool("badge", true)
    var badgeStyle by int("badge_style", 0)         // the round plate: 0 glass, 1 filled, 2 outline
    var spaceFill by int("space_fill", 0)           // 0 like the keys, 1 accent, 2 own colour, 3 picture
    var spaceColor by int("space_color", 0xFF3D4FC4.toInt())

    var icons by string("icons", "glass")
    var iconSize by int("icon_size", 100)
    var tools by string("tools", "clip,sticker,translate,gear,palette")   // up to five, between the grid and the microphone
    var barGrid by bool("bar_grid", true)           // the grid button at the left end of the top bar
    var barMic by bool("bar_mic", true)             // the microphone at the right end
    var barStyle by int("bar_style", 0)             // 0 flat like Gboard, 1 a glass bar
    var barButtons by int("bar_buttons", 1)         // backgrounds behind bar icons: 0 none, 1 the two ends, 2 every button, 3 only the middle ones
    var barFillCentre by int("bar_fill_centre", 3)  // the same for the buttons between them
    var barFill by int("bar_fill", 0)               // 0 glass, 1 theme colour, 2 outline, 3 soft tint, 4 tinted with the theme colour

    // Layout
    var languages by string("languages", "en")
    var language by string("language", "en")
    var numberRow by bool("number_row", true)
    var hints by bool("hints", true)
    var oneHand by int("one_hand", 0)               // -1 left, 0 off, 1 right
    var emojiKey by bool("emoji_key", true)
    var multiLanguage by bool("multi_language", false)  // suggestions from all chosen languages in the same alphabet

    // Typing
    var suggestions by bool("suggestions", true)
    var autoCorrect by bool("autocorrect", true)
    var autoCaps by bool("autocaps", true)
    var doubleSpace by bool("double_space", true)
    var nextWords by bool("next_words", true)     // words to follow, before a letter is typed
    var punctSpace by bool("punct_space", false)  // a space comes by itself after . , ! ? and the like
    var spaceCursor by bool("space_cursor", true) // slide on the space bar to move the cursor
    var deleteSwipe by bool("delete_swipe", true) // slide left from delete to delete words
    var swipe by bool("swipe", true)
    var trail by bool("trail", true)
    var learn by bool("learn", true)
    var popup by bool("popup", true)
    var emojiSuggest by bool("emoji_suggest", true)   // an emoji for the word in the suggestion bar
    var vibrate by int("vibrate", 35)
    var sound by int("sound", 0)
    var holdMs by int("hold_ms", 320)

    // Clipboard
    var clipboard by bool("clipboard", true)
    var clipHours by int("clip_hours", 24)
    var skinTone by int("skin_tone", 0)
    var recentEmoji by string("recent_emoji", "")

    // The app itself
    var autoUpdate by bool("auto_update", true)

    val languageList: List<String> get() = languages.split(",").filter { Languages.has(it) }.ifEmpty { listOf("en") }

    val photoFile get() = File(dir, "background.jpg")
    val logoFile get() = File(dir, "logo.png")
    val spaceFile get() = File(dir, "space.jpg")
    val fontFile get() = File(dir, "font.ttf")

    /** For changes that are not a value here, like a new picture in the same file. */
    fun touch() { _version.value++; changes.intValue++ }

    /** Read by every value, so a settings screen that shows one is drawn again when anything changes.
     *  (Compose skips a screen whose only input is this same Prefs object, so the reads must tell it.) */
    private val changes = androidx.compose.runtime.mutableIntStateOf(0)

    fun resetLook() {
        sp.edit().apply {
            LOOK.forEach { remove(it) }
        }.apply()
        touch()
    }

    private fun <T> pref(get: () -> T, set: (T) -> Unit) = object : ReadWriteProperty<Any?, T> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): T { changes.intValue; return get() }
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) { if (get() != value) { set(value); touch() } }
    }
    private fun int(k: String, d: Int) = pref({ sp.getInt(k, d) }, { sp.edit().putInt(k, it).apply() })
    private fun bool(k: String, d: Boolean) = pref({ sp.getBoolean(k, d) }, { sp.edit().putBoolean(k, it).apply() })
    private fun string(k: String, d: String) = pref({ sp.getString(k, d) ?: d }, { sp.edit().putString(k, it).apply() })

    // ---- Day and night themes: the whole look saved twice, put back when the phone turns light or dark ----

    fun hasTheme(slot: String) = sp.contains("theme_$slot")

    fun saveTheme(slot: String) {
        val o = org.json.JSONObject()
        for ((k, v) in sp.all) if (k in LOOK) o.put(k, when (v) { is Int -> "i$v"; is Boolean -> "b$v"; is Float -> "f$v"; is Long -> "l$v"; else -> "s$v" })
        sp.edit().putString("theme_$slot", o.toString()).putString("theme_applied", slot).apply()
        touch()
    }

    fun applyTheme(slot: String) {
        val o = runCatching { org.json.JSONObject(sp.getString("theme_$slot", null) ?: return) }.getOrNull() ?: return
        sp.edit().apply {
            LOOK.forEach { remove(it) }
            for (k in o.keys()) {
                val s = o.getString(k); val v = s.drop(1)
                when (s[0]) { 'i' -> putInt(k, v.toInt()); 'b' -> putBoolean(k, v.toBoolean()); 'f' -> putFloat(k, v.toFloat()); 'l' -> putLong(k, v.toLong()); else -> putString(k, v) }
            }
            putString("theme_applied", slot)
        }.commit()
        touch()
    }

    /** With day and night on: changes made since keep going with the theme they were made in, then the other one comes. */
    fun syncDayNight(dark: Boolean): Boolean {
        if (!dayNight) return false
        val slot = if (dark) "night" else "day"
        val now = sp.getString("theme_applied", "") ?: ""
        if (now == slot || !hasTheme(slot)) return false
        if (now.isNotEmpty()) saveTheme(now)
        applyTheme(slot)
        return true
    }

    companion object {
        /** Everything that makes up the look, for reset and for the saved day and night themes. */
        val LOOK = listOf("preset", "color_source", "accent", "accent_sat", "bar_buttons", "bar_fill", "bar_fill_centre", "tint", "accent_only", "monet_style", "monet_tint", "monet_level", "monet_accent", "pitch_black", "glow", "photo", "photo_dim", "photo_blur", "plain", "plain_light", "plain_dark", "key_dark", "key_black", "space_round", "key_light", "round_accent", "badge_style", "icon_size", "shape", "roundness", "glass_on", "glass_when", "depth_when", "black_keys", "glass", "frost",
                "shine", "border", "border_color", "border_alpha", "border_style", "border_on", "shadow", "depth", "gap", "height", "key_color", "text_color", "special", "font", "font_size", "font_bold", "bottom_space",
                "logo", "logo_text", "logo_color", "badge", "space_fill", "space_color", "icons")

        @Volatile private var it: Prefs? = null
        fun get(context: Context): Prefs = it ?: synchronized(this) { it ?: Prefs(context.applicationContext).also { p -> it = p } }
    }
}

package com.glasskeyboard.app.data

import android.content.Context
import android.content.SharedPreferences
import com.glasskeyboard.app.engine.Languages
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import kotlin.properties.PropertyDelegateProvider
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Every choice the user can make. The keyboard and the settings app share one instance; [version] goes up on each change. */
class Prefs private constructor(context: Context, private val base: Prefs? = null, file: String = "glass") {
    val sp: SharedPreferences = base?.sp ?: context.getSharedPreferences(file, Context.MODE_PRIVATE)
    private val _version: MutableStateFlow<Int> = base?._version ?: MutableStateFlow(0)
    val version: StateFlow<Int> = _version
    private val dir = File(context.filesDir, "pics")
    /** Each setting's stored name and default, by the name of its property here: for the reset buttons. */
    private val known = HashMap<String, Pair<String, Any>>()

    /** This is the dark look (with [split] on): its look values are kept under their own names, the rest is shared. */
    val isNight get() = base != null
    private fun key(k: String) = if (base != null && k in LOOK_SET) "n_$k" else k
    /** The dark look's values; the same as this one until [split] is turned on. */
    val night: Prefs by lazy { if (base != null) this else Prefs(context, this) }
    /** The light look, from either. */
    val day: Prefs get() = base ?: this
    /** The values to draw with in light or dark. */
    fun forDark(dark: Boolean): Prefs = if (dark && day.split) day.night else day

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
    var glowSize by int("glow_size", 100)          // how far the soft colours spread
    var accentGlow by int("accent_glow", 0)        // a soft light of the theme colour around the coloured keys
    var liquid by int("liquid", 0)                 // liquid glass on the keys: a clear lens with bright corners
    var prism by int("prism", 0)                   // liquid glass: how much the edges split the light into colours
    var keyClear by int("key_clear", 0)            // translucency of the keys on top of the glass level: 100 lets everything through
    var accentKeyColor by int("accent_key_color", 0)   // shift, enter and the other coloured keys; 0 the theme colour
    var accentKeyText by int("accent_key_text", 0)     // the letters and icons on them; 0 automatic
    var borderExact by int("border_exact", -1)     // border in hundredths of a dp (0.01 steps); -1 uses the thickness slider
    var keyWidth by int("key_width", 100)          // how much of its place a key fills sideways, in %
    var spaceGlass by int("space_glass", 0)        // 0 the space bar is glass like the keys, 1 solid
    var barIconSize by int("bar_icon_size", 100)   // the top bar's icons between the ends, in %
    var barSideSize by int("bar_side_size", 100)   // the grid and the microphone at the ends, in %
    var keyHeight by int("key_height", 100)
    var plates by string("plates", "auto")         // keys with a soft plate behind their icon or label: label, sym2, shift, delete, enter, emoji; "auto" Plumpy's own
    var plateShape by int("plate_shape", 0)        // 0 rounded, 1 square, 2 circle
    var plateBorder by bool("plate_border", false) // a fine line round the plate
    var plateAlpha by int("plate_alpha", 32)       // how strong the plate is, in %
    var platePad by int("plate_pad", 9)            // room round the icon inside its plate, in dp
    var plateShift by int("plate_shift", 0)        // the plate set off down and right, in tenths of a dp; 0 centred on the icon
    var plateLiquid by int("plate_liquid", 0)      // liquid glass on the plate: a glare, a bright rim and light on two corners, in %
    var barRing by int("bar_ring", 100)            // the round backgrounds of the top bar's buttons, in %
    var barRingLine by int("bar_ring_line", 100)   // the line of the outline and neon backgrounds, in %
    var barPad by int("bar_pad", 0)                // room between the bar's edge and its buttons, in dp
    var iconBody by int("icon_body", 100)          // the soft body of Plumpy-like icons, in %: 0 leaves only the solid lines
    var iconBodyColor by int("icon_body_color", 0) // its colour; 0 the icon's own
    var hintSize by int("hint_size", 100)          // the corner symbols on the keys, in %
    var hintPlace by int("hint_place", 0)          // 0 top right, 1 top left, 2 top middle, 3 bottom right
    var topPad by int("top_pad", 9)                // room between the top bar and the first row of keys, in dp
    var liquidBg by int("liquid_bg", 0)            // liquid glass on the keyboard's background: a sheet with a bright edge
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
    var split by bool("split", false)             // a look of its own for dark mode (see [night])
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
    var spaceFit by int("space_fit", 0)           // space bar picture: 0 fills the bar, 1 the whole picture centred
    var spaceX by int("space_x", 500)              // which part of the picture fills the bar: 0 its left end, 1000 its right end
    var spaceY by int("space_y", 500)              // 0 its top, 1000 its bottom
    var spaceZoom by int("space_zoom", 100)        // 100 = as much of the picture as fits
    var spaceAlpha by int("space_alpha", 100)      // how strong the space bar picture is, in %; below 100 the key shows through
    var spaceBlur by int("space_blur", 0)          // how blurred it is, in %
    var likeKeys by bool("like_keys", false)       // the space bar's look on the letter and number keys
    var likeColoured by bool("like_coloured", false) // ... on shift, enter and the other coloured keys
    var likeBar by bool("like_bar", false)         // ... on the top bar
    var likeBack by bool("like_back", false)       // ... behind the keys, on the whole keyboard
    var likeText by bool("like_text", true)        // ... and their letters and icons drawn the way its logo is
    var keysPic by int("keys_pic", 0)              // a picture on the keys: 0 none, 1 one across them all, 2 the same on each
    var keysPicOn by int("keys_pic_on", 0)         // 0 every key, 1 letter keys, 2 coloured keys
    var keysX by int("keys_x", 500)                // the part of it that shows, like spaceX, spaceY and spaceZoom
    var keysY by int("keys_y", 500)
    var keysZoom by int("keys_zoom", 100)
    var keysAlpha by int("keys_alpha", 100)
    var keysBlur by int("keys_blur", 0)
    var logoWhole by bool("logo_whole", false)     // the logo picture is an icon: shown whole, not cut round
    var spaceLogo by bool("space_logo", true)      // the logo stays on top of the space bar picture
    var logoSize by int("logo_size", 100)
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
    var suggestEverywhere by bool("suggest_everywhere", true)  // also where the app asks for none (many chats and search boxes)
    var autoCorrect by bool("autocorrect", true)
    var autoCaps by bool("autocaps", true)
    var doubleSpace by bool("double_space", true)
    var nextWords by bool("next_words", true)     // words to follow, before a letter is typed
    var punctSpace by bool("punct_space", false)  // a space comes by itself after . , ! ? and the like
    var spaceCursor by bool("space_cursor", true) // slide on the space bar to move the cursor
    var deleteSwipe by bool("delete_swipe", true) // slide left from delete to delete words
    var swipe by bool("swipe", true)
    var trail by bool("trail", true)
    var smartTouch by bool("smart_touch", true)   // a tap near the edge of two keys goes to the one that makes a word
    var trailWidth by int("trail_width", 100)     // how thick the swipe line is, in %
    var trailColor by int("trail_color", 0)       // 0 the theme colour, 1 white, 2 rainbow
    var trailGlow by bool("trail_glow", true)     // a soft light round the line
    var emojiRow by bool("emoji_row", false)      // a row of emoji above the keys: the recent ones first
    var learn by bool("learn", true)
    var popup by bool("popup", true)
    var spacePop by bool("space_pop", false)       // the space bar's logo pops up above it too; off, a tap only lights the key up
    var emojiSuggest by bool("emoji_suggest", true)   // an emoji for the word in the suggestion bar
    var vibrate by int("vibrate", 35)
    var sound by int("sound", 0)
    var holdMs by int("hold_ms", 320)

    // Clipboard
    var clipboard by bool("clipboard", true)
    var clipHours by int("clip_hours", 24)
    var clipChip by bool("clip_chip", true)       // what was just copied shows in the bar; a code from a message shows on its own
    var clipShots by bool("clip_shots", true)     // recent screenshots in the clipboard panel
    var autofill by bool("autofill", true)        // saved passwords and sign-ins from the password app, in the bar
    var skinTone by int("skin_tone", 0)
    var recentEmoji by string("recent_emoji", "")

    // The app itself
    // The settings app's own look
    var appColors by int("app_colors", 0)          // 0 like the keyboard, 1 Monet (wallpaper), 2 my colours
    var appAccentLight by int("app_accent_light", 0xFFD23355.toInt())
    var appAccentDark by int("app_accent_dark", 0xFFF0506E.toInt())
    var appBlack by bool("app_black", false)        // pitch black app in dark mode
    var autoUpdate by bool("auto_update", true)

    val languageList: List<String> get() = languages.split(",").filter { Languages.has(it) }.ifEmpty { listOf("en") }

    private val tag get() = if (isNight) "-dark" else ""
    val photoFile get() = File(dir, "background$tag.jpg")
    val logoFile get() = File(dir, "logo$tag.png")
    val spaceFile get() = File(dir, "space$tag.jpg")
    val keysFile get() = File(dir, "keys$tag.jpg")
    val fontFile get() = File(dir, "font$tag.ttf")
    private val files get() = listOf(photoFile, logoFile, spaceFile, keysFile, fontFile)

    /** For changes that are not a value here, like a new picture in the same file. */
    fun touch() { _version.value++; changes.intValue++ }

    /** Read by every value, so a settings screen that shows one is drawn again when anything changes.
     *  (Compose skips a screen whose only input is this same Prefs object, so the reads must tell it.) */
    private val changes: androidx.compose.runtime.MutableIntState = base?.changes ?: androidx.compose.runtime.mutableIntStateOf(0)

    /** Puts the setting called [name] (its property here) back to its default; null when it has its default already. */
    fun resetFor(name: String): (() -> Unit)? {
        changes.intValue
        val (k, d) = known[name] ?: return null
        val stored = key(k)
        val v = sp.all[stored] ?: return null
        if (v == d) return null
        return { sp.edit().remove(stored).apply(); touch() }
    }

    /** The keys that get a plate behind their icon or label. */
    val plateKeys: Set<String> get() = (if (plates == "auto") (if (icons == "plumpy") "label,sym2" else "") else plates).split(",").filter { it.isNotEmpty() }.toSet()

    fun resetLook() {
        sp.edit().apply {
            LOOK.forEach { remove(key(it)) }
        }.apply()
        touch()
    }

    private fun <T> pref(get: () -> T, set: (T) -> Unit) = object : ReadWriteProperty<Any?, T> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): T { changes.intValue; return get() }
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) { if (get() != value) { set(value); touch() } }
    }
    private fun <T : Any> known(k: String, d: T, make: () -> ReadWriteProperty<Any?, T>) = PropertyDelegateProvider<Any?, ReadWriteProperty<Any?, T>> { _, prop -> known[prop.name] = k to d; make() }
    private fun int(k: String, d: Int) = known(k, d) { pref({ sp.getInt(key(k), d) }, { sp.edit().putInt(key(k), it).apply() }) }
    private fun bool(k: String, d: Boolean) = known(k, d) { pref({ sp.getBoolean(key(k), d) }, { sp.edit().putBoolean(key(k), it).apply() }) }
    private fun string(k: String, d: String) = known(k, d) { pref({ sp.getString(key(k), d) ?: d }, { sp.edit().putString(key(k), it).apply() }) }

    // ---- Whole looks: copied, saved in theme packs, put back ----------------------------------------------

    /** This look's values, by their plain names, each with its kind in front (i, b, f, l, s). */
    fun lookJson(): org.json.JSONObject {
        val o = org.json.JSONObject()
        val all = sp.all
        for (k in LOOK) all[key(k)]?.let { v -> o.put(k, when (v) { is Int -> "i$v"; is Boolean -> "b$v"; is Float -> "f$v"; is Long -> "l$v"; else -> "s$v" }) }
        return o
    }

    /** Puts a whole look in place of this one; what it does not have goes back to the start. */
    fun loadLook(o: org.json.JSONObject, touch: Boolean = true) {
        sp.edit().apply {
            LOOK.forEach { remove(key(it)) }
            for (k in o.keys()) {
                if (k !in LOOK_SET) continue
                val s = o.optString(k); if (s.isEmpty()) continue
                val v = s.drop(1)
                runCatching { when (s[0]) { 'i' -> putInt(key(k), v.toInt()); 'b' -> putBoolean(key(k), v.toBoolean()); 'f' -> putFloat(key(k), v.toFloat()); 'l' -> putLong(key(k), v.toLong()); else -> putString(key(k), v) } }
            }
        }.commit()
        if (touch) touch()
    }

    /** Copies this look and its pictures to [to]. */
    fun copyLook(to: Prefs) {
        to.loadLook(lookJson(), false)
        files.zip(to.files).forEach { (a, b) -> if (a.exists()) runCatching { a.copyTo(b, true) } else b.delete() }
        touch()
    }

    /** Light and dark looks as one theme pack. */
    fun packJson(name: String): org.json.JSONObject = org.json.JSONObject().apply {
        put("glassKeyboardPack", 1); put("name", name)
        put("light", day.lookJson()); put("dark", if (day.split) day.night.lookJson() else day.lookJson())
    }

    /** Uses a theme pack: its light look for light mode, its dark look for dark mode. */
    fun applyPack(o: org.json.JSONObject) {
        val light = o.optJSONObject("light") ?: return
        day.loadLook(light, false)
        day.night.loadLook(o.optJSONObject("dark") ?: light, false)
        sp.edit().putBoolean("split", true).commit()
        touch()
    }

    /** The day and night themes of 1.10 become a theme pack. */
    private fun migrate(context: Context) {
        val d = sp.getString("theme_day", null); val n = sp.getString("theme_night", null)
        if (d == null && n == null) return
        runCatching {
            val pack = org.json.JSONObject().apply { put("glassKeyboardPack", 1); put("name", "My day and night"); put("light", org.json.JSONObject(d ?: n!!)); put("dark", org.json.JSONObject(n ?: d!!)) }
            Packs.save(context, pack)
            if (sp.getBoolean("day_night", false)) applyPack(pack)
        }
        sp.edit().remove("theme_day").remove("theme_night").remove("theme_applied").remove("day_night").apply()
    }

    companion object {
        /** Everything that makes up the look: reset, the dark look and theme packs work with these. */
        val LOOK = listOf("preset", "color_source", "accent", "accent_sat", "bar_buttons", "bar_fill", "bar_fill_centre", "tint", "accent_only", "monet_style", "monet_tint", "monet_level", "monet_accent", "pitch_black", "glow", "photo", "photo_dim", "photo_blur", "plain", "plain_light", "plain_dark", "key_dark", "key_black", "space_round", "key_light", "round_accent", "badge_style", "icon_size", "shape", "roundness", "glass_on", "glass_when", "depth_when", "black_keys", "glass", "frost",
                "shine", "border", "border_color", "border_alpha", "border_style", "border_on", "shadow", "depth", "gap", "height", "key_color", "text_color", "special", "font", "font_size", "font_bold", "bottom_space",
                "logo", "logo_text", "logo_color", "badge", "space_fill", "space_color", "icons", "bar_style", "glow_size", "accent_glow", "space_fit", "space_logo", "logo_size", "liquid", "liquid_bg", "prism", "key_clear", "accent_key_color", "accent_key_text", "key_width", "border_exact", "space_glass", "bar_icon_size", "bar_side_size", "key_height", "plates", "plate_shape", "plate_border", "plate_alpha",
                "space_alpha", "space_blur", "space_x", "space_y", "space_zoom", "like_keys", "like_coloured", "like_bar", "like_back", "like_text", "keys_pic", "keys_pic_on", "keys_x", "keys_y", "keys_zoom", "keys_alpha", "keys_blur", "logo_whole", "plate_pad", "plate_shift", "plate_liquid", "bar_ring", "bar_ring_line", "bar_pad", "icon_body", "icon_body_color", "hint_size", "hint_place", "top_pad")
        private val LOOK_SET = LOOK.toHashSet()

        @Volatile private var it: Prefs? = null
        /** Settings of their own, apart from the real ones: to show a theme pack before it is used. */
        fun scratch(context: Context): Prefs = Prefs(context.applicationContext, null, "glass_preview").also { it.sp.edit().clear().commit() }
        fun get(context: Context): Prefs = it ?: synchronized(this) { it ?: Prefs(context.applicationContext).also { p -> it = p; p.migrate(context.applicationContext) } }
    }
}

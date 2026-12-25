package com.glasskeyboard.app.engine

import java.util.Locale

/**
 * A language and its keys. [rows] are three rows of space separated keys. [shifted] holds the second layer
 * for scripts without capitals; null means capitals (or, when [cased] is false, no shift key at all).
 */
class Lang(
    val id: String, val name: String, val english: String, val short: String, tag: String,
    rows: String, shifted: String? = null, popups: String = "",
    val cased: Boolean = true, val rtl: Boolean = false,
    val comma: String = ",", val period: String = ".", val question: String = "?",
    private val zero: Char? = null,
) {
    val locale: Locale = Locale.forLanguageTag(tag)
    val rows: List<List<String>> = rows.split("/").map { it.trim().split(" ") }
    val shifted: List<List<String>>? = shifted?.split("/")?.map { it.trim().split(" ") }
    val hasShift get() = cased || shifted != null

    /** Extra characters shown when a key is held: "a=à á;e=è é". */
    val popups: Map<String, List<String>> = popups.split(";").filter { it.contains("=") }
        .associate { it.substringBefore("=").trim() to it.substringAfter("=").trim().split(" ") }

    fun digit(n: Int): String? = zero?.let { (it + n).toString() }
    fun upper(s: String): String = if (!cased) s else if (s == "ß") "ẞ" else s.uppercase(locale)

    /** True when [c] can be part of a word being typed. */
    fun isWordChar(c: Char): Boolean = c.isLetter() || c == '\'' || c == '’' ||
        c.category.let { it == CharCategory.NON_SPACING_MARK || it == CharCategory.COMBINING_SPACING_MARK } || c == '\u200c' || c == '\u200d'
}

object Languages {
    private const val QWERTY = "q w e r t y u i o p/a s d f g h j k l/z x c v b n m"

    val all: List<Lang> = listOf(
        Lang("en", "English", "English", "EN", "en", QWERTY, popups = "a=à á â ä æ ã å;e=é è ê ë;i=í î ï ì;o=ó ô ö ò œ õ;u=ú û ü ù;c=ç;n=ñ;s=ß"),
        Lang("hinglish", "Hinglish", "Hindi in English letters", "HE", "en-IN", QWERTY, popups = "a=à á â;e=é è ê;n=ñ"),
        Lang(
            "hi", "हिन्दी", "Hindi", "हि", "hi",
            "ौ ै ा ी ू ब ह ग द ज ड/ो े ् ि ु प र क त च ट/ृ ं म न व ल स य",
            "औ ऐ आ ई ऊ भ ङ घ ध झ ढ/ओ ए अ इ उ फ ऋ ख थ छ ठ/़ ँ ण ञ ः ळ श ष",
            "ो=ॉ ऑ;े=ॅ ऍ;क=क्ष क़;त=त्र;ज=ज्ञ ज़;ड=ड़;ढ=ढ़;फ=फ़;ख=ख़;ग=ग़;स=श्र;र=ऱ;ं=ॐ", cased = false, period = "।", zero = '०',
        ),
        Lang(
            "bn", "বাংলা", "Bengali", "বা", "bn",
            "ৌ ৈ া ী ূ ব হ গ দ জ ড/ো ে ্ ি ু প র ক ত চ ট/ৃ ং ম ন য় ল স য",
            "ঔ ঐ আ ঈ ঊ ভ ঙ ঘ ধ ঝ ঢ/ও এ অ ই উ ফ ড় খ থ ছ ঠ/ঋ ঁ ণ ঞ ঃ ঢ় শ ষ",
            "ত=ৎ ত্র;ক=ক্ষ;জ=জ্ঞ;ং=়", cased = false, period = "।", zero = '০',
        ),
        Lang(
            "ta", "தமிழ்", "Tamil", "த", "ta",
            "ௌ ை ா ீ ூ ஹ ங ஜ ற ஞ ழ/ோ ே ் ி ு ப ர க த ச ட/ொ ெ ம ந ன வ ல ய",
            "ஔ ஐ ஆ ஈ ஊ ஶ ஷ ஸ ஃ ஶ்ரீ ள/ஓ ஏ அ இ உ ன ற ங ந ஞ ண/ஒ எ ண ௗ ண ழ ள ஸ",
            "க=க்ஷ", cased = false, zero = '௦',
        ),
        Lang(
            "te", "తెలుగు", "Telugu", "తె", "te",
            "ౌ ై ా ీ ూ బ హ గ ద జ డ/ో ే ్ ి ు ప ర క త చ ట/ొ ె ం మ న వ ల స య",
            "ఔ ఐ ఆ ఈ ఊ భ ఙ ఘ ధ ఝ ఢ/ఓ ఏ అ ఇ ఉ ఫ ఱ ఖ థ ఛ ఠ/ఒ ఎ ఁ ణ ఞ ః ళ శ ష",
            "ు=ృ ఋ;క=క్ష;జ=జ్ఞ", cased = false, zero = '౦',
        ),
        Lang(
            "ml", "മലയാളം", "Malayalam", "മ", "ml",
            "ൌ ൈ ാ ീ ൂ ബ ഹ ഗ ദ ജ ഡ/ോ േ ് ി ു പ ര ക ത ച ട/ൊ െ ം മ ന വ ല സ യ",
            "ഔ ഐ ആ ഈ ഊ ഭ ങ ഘ ധ ഝ ഢ/ഓ ഏ അ ഇ ഉ ഫ റ ഖ ഥ ഛ ഠ/ഒ എ ഃ ണ ഞ ഴ ള ശ ഷ",
            "ൌ=ൗ;ു=ൃ ഋ;ന=ൻ;ല=ൽ ൾ;ര=ർ റ്റ;മ=ൺ;ക=ക്ഷ ൿ;്=\u200c \u200d", cased = false, zero = '൦',
        ),
        Lang(
            "ur", "اردو", "Urdu", "ار", "ur",
            "ق و ع ر ت ے ء ی ہ پ/ا س د ف گ ح ج ک ل/ز ش چ ط ب ن م",
            "ْ ؤ ٰ ڑ ٹ َ ئ ِ ۃ ُ/آ ص ڈ ً غ ھ ض خ ّ/ذ ژ ث ظ ٔ ں ؂",
            "ا=أ;ے=ۓ;ہ=ۂ;و=ؤ", cased = false, rtl = true, comma = "،", period = "۔", question = "؟", zero = '۰',
        ),
        Lang(
            "ar", "العربية", "Arabic", "ع", "ar",
            "ض ص ث ق ف غ ع ه خ ح ج/ش س ي ب ل ا ت ن م ك ط/ئ ء ؤ ر ى ة و ز ظ د",
            popups = "ا=أ إ آ ٱ;د=ذ;ل=لا لأ لإ لآ;ي=ئ ى;ه=ة;و=ؤ;ء=َ ُ ِ ّ ْ ً ٌ ٍ;ك=گ;ج=چ;ب=پ", cased = false, rtl = true, comma = "،", question = "؟", zero = '٠',
        ),
        Lang("es", "Español", "Spanish", "ES", "es", "q w e r t y u i o p/a s d f g h j k l ñ/z x c v b n m", popups = "a=á à ä ª;e=é è ë;i=í ï;o=ó ò ö º;u=ú ü;c=ç;n=ñ"),
        Lang("fr", "Français", "French", "FR", "fr", "a z e r t y u i o p/q s d f g h j k l m/w x c v b n '", popups = "a=à â æ ä á;e=é è ê ë;i=î ï;o=ô œ ö;u=ù û ü;c=ç;y=ÿ"),
        Lang("de", "Deutsch", "German", "DE", "de", "q w e r t z u i o p ü/a s d f g h j k l ö ä/y x c v b n m", popups = "s=ß;e=é è;a=à á;o=ó;u=ú"),
        Lang("it", "Italiano", "Italian", "IT", "it", QWERTY, popups = "a=à á;e=è é;i=ì í;o=ò ó;u=ù ú"),
        Lang("pt", "Português", "Portuguese", "PT", "pt-BR", QWERTY, popups = "a=ã á â à ª;e=é ê;i=í;o=õ ó ô º;u=ú ü;c=ç"),
        Lang("tr", "Türkçe", "Turkish", "TR", "tr", "q w e r t y u ı o p ğ ü/a s d f g h j k l ş i/z x c v b n m ö ç", popups = "a=â;i=î;u=û"),
        Lang("ru", "Русский", "Russian", "RU", "ru", "й ц у к е н г ш щ з х/ф ы в а п р о л д ж э/я ч с м и т ь б ю", popups = "е=ё;ь=ъ"),
        Lang("id", "Indonesia", "Indonesian", "ID", "id", QWERTY, popups = "e=é è"),
        Lang("nl", "Nederlands", "Dutch", "NL", "nl", QWERTY, popups = "e=ë é è ê;i=ï í;o=ö ó;u=ü ú;a=ä á"),
        Lang("pl", "Polski", "Polish", "PL", "pl", QWERTY, popups = "a=ą;c=ć;e=ę;l=ł;n=ń;o=ó;s=ś;z=ż ź"),
    )

    private val byId = all.associateBy { it.id }
    operator fun get(id: String): Lang = byId[id] ?: all[0]
    fun has(id: String) = id in byId

    /** Written in the same letters (Latin, Devanagari, Arabic...), so one keyboard types both. */
    fun sameAlphabet(a: Lang, b: Lang): Boolean {
        fun script(l: Lang) = l.rows.flatten().firstNotNullOfOrNull { s -> s.firstOrNull { it.isLetter() } }?.let { Character.UnicodeScript.of(it.code) }
        return script(a) == script(b)
    }

    /** Corner symbols by key position, as on the design picture. */
    val hints = listOf(
        listOf("%", "\\", "|", "=", "[", "]", "<", ">", "{", "}", "~", "^"),
        listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/", "€", "£"),
        listOf("*", "\"", "'", ":", ";", "!", "?", "…", "•"),
    )

    val symbols = listOf(
        listOf("@ # ₹ _ & - + ( ) /", "* \" ' : ; ! ? ~ |", "• √ π ÷ × ¶ ∆"),
        listOf("£ € $ ¢ ^ ° = { } \\", "% © ® ™ ✓ [ ] < >", "« » ¿ ¡ … – §"),
    ).map { p -> p.map { it.split(" ") } }

    val symbolPopups = mapOf(
        "₹" to listOf("$", "€", "£", "¥", "৳", "₺"), "-" to listOf("–", "—", "·"), "+" to listOf("±"), "/" to listOf("÷"),
        "*" to listOf("★", "†"), "\"" to listOf("“", "”", "„", "«", "»"), "'" to listOf("‘", "’", "‚"), "!" to listOf("¡"), "?" to listOf("¿", "‽"),
        "(" to listOf("[", "{", "<"), ")" to listOf("]", "}", ">"), "%" to listOf("‰"), "=" to listOf("≠", "≈", "∞"), "<" to listOf("≤", "‹"), ">" to listOf("≥", "›"),
    )
    val digitPopups = listOf("⁰ ∅", "¹ ½ ¼", "² ⅔", "³ ¾", "⁴", "⁵", "⁶", "⁷", "⁸", "⁹").map { it.split(" ") }
}

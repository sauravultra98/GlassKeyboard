package com.glasskeyboard.app.keyboard

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.util.Log
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.ImageViewStyle
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.core.graphics.ColorUtils
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import com.glasskeyboard.app.core.Updater
import com.glasskeyboard.app.data.ClipStore
import com.glasskeyboard.app.data.Prefs
import com.glasskeyboard.app.data.Shots
import com.glasskeyboard.app.data.StickerStore
import com.glasskeyboard.app.engine.Dictionary
import com.glasskeyboard.app.engine.Languages
import com.glasskeyboard.app.engine.Otp
import com.glasskeyboard.app.engine.Suggester
import com.glasskeyboard.app.engine.UserWords
import com.glasskeyboard.app.ui.Learned
import com.glasskeyboard.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

/** The keyboard as Android sees it: connects the view, the typing and the panels. */
class GlassKeyboardService : InputMethodService(), Actions, PanelHost {
    private lateinit var prefs: Prefs
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var typist: Typist
    private var view: KeyboardView? = null
    private var root: FrameLayout? = null
    private var panel: View? = null
    private var panelName = ""
    private var shown = false
    private var search: StringBuilder? = null
    private var info: EditorInfo? = null
    private var loaded = ""
    private var wiped = 0
    private val vibrator by lazy { getSystemService(Vibrator::class.java) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { saveClip() }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs.get(this)
        typist = Typist(prefs, { currentInputConnection }, worker, { main.post(it) }, ::sync)
        typist.emojiFor = { Emoji.forWord(this, it) }
        load()
        getSystemService(ClipboardManager::class.java)?.addPrimaryClipChangedListener(clipListener)
        lookSig = sig()
        // Only a change that shows redraws the keyboard: a new recent emoji and the like does not (a redraw blurs the whole background again)
        scope.launch { prefs.version.drop(1).collect { val s = sig(); if (s != lookSig) { lookSig = s; restyle() } } }
    }

    private var lookSig = 0
    private fun sig() = prefs.sp.all.filterKeys { it !in QUIET }.hashCode() * 31 + Learned.cleared

    override fun onDestroy() {
        getSystemService(ClipboardManager::class.java)?.removePrimaryClipChangedListener(clipListener)
        watchShots(false)
        scope.cancel()
        worker.shutdown()
        super.onDestroy()
    }

    /** Reads the language's words in the background. Typing works meanwhile, only without suggestions. */
    private fun load() {
        val l = Languages[prefs.language.takeIf { it in prefs.languageList } ?: prefs.languageList[0]]
        typist.lang = l
        // "Forget all learned words" in the settings: read the emptied file again
        if (wiped != Learned.cleared) { wiped = Learned.cleared; loaded = "" }
        // Typing in several languages at once: the others chosen that use the same alphabet
        val others = if (prefs.multiLanguage) prefs.languageList.filter { it != l.id && Languages.has(it) && Languages.sameAlphabet(Languages[it], l) } else emptyList()
        val id = (listOf(l.id) + others).joinToString("+")
        if (loaded == id) return
        loaded = id
        typist.suggester = null
        worker.execute {
            runCatching {
                fun dict(x: String) = Dictionary.load(assets.open("dict/$x.txt").bufferedReader(), assets.open("next/$x.txt").bufferedReader())
                val d = dict(l.id)
                val extras = others.mapNotNull { x -> runCatching { dict(x) }.getOrNull() }
                val user = UserWords(File(filesDir, "words/${l.id}.txt"))
                main.post { if (loaded == id) typist.suggester = Suggester(l, d, user, view?.keyMap ?: com.glasskeyboard.app.engine.KeyMap(emptyMap()), extras) }
            }.onFailure { Log.e("GlassKeyboard", "Could not load the words of $id", it) }
        }
    }

    // ---- Views ------------------------------------------------------------------------------------------------

    override fun onCreateInputView(): View {
        val v = KeyboardView(this, this)
        v.onKeyMap = { typist.suggester?.keys = it }
        view = v
        panel = null
        inline = null
        val f = FrameLayout(this)
        f.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        // Newer Android draws the keyboard behind the navigation bar
        f.setOnApplyWindowInsetsListener { w, i -> pad(w, i); i }
        // After a light/dark switch Android makes this view again but may not send the insets to it:
        // take them from the window now, and ask again once it is attached
        window?.window?.decorView?.rootWindowInsets?.let { pad(f, it) }
        f.post { f.requestApplyInsets() }
        root = f
        restyle()
        return f
    }

    override fun onEvaluateFullscreenMode() = false

    /** Room under the keys for the navigation bar, which newer Android draws over the keyboard. */
    private fun pad(w: View, i: WindowInsets) {
        val b = if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.captionBar()).bottom
        else @Suppress("DEPRECATION") i.systemWindowInsetBottom
        // The keyboard draws its background on under the navigation bar
        view?.navInset = b
        if (w.paddingBottom != 0) w.setPadding(0, 0, 0, 0)
    }

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); restyle() }

    private fun restyle() {
        val v = view ?: return
        load()
        val look = Look.of(this, prefs)
        v.setLook(look)
        v.setKeys(lang = typist.lang, languageCount = prefs.languageList.size)
        root?.setBackgroundColor(look.bottom)
        root?.requestApplyInsets()
        window?.window?.let { w ->
            @Suppress("DEPRECATION")
            w.navigationBarColor = look.bottom
            if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility = if (look.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        if (panel != null) open(panelName)
        sync()
    }

    /** Shows what the typing engine knows. */
    private fun sync() {
        val v = view ?: return
        v.setKeys(lang = typist.lang, shift = typist.shift)
        v.canSwipe = typist.swipeable && search == null
        v.hidden = typist.secret
        v.chip = chip?.takeIf { search == null }?.let { if (chipShot != null) it else shortChip(it) }
        v.chipIcon = if (chipShot != null) "sticker" else "clip"
        v.covered = inline != null
        val q = search
        if (q != null) v.setBar(if (q.isEmpty()) recent() else Emoji.search(this, q.toString(), 6), false, q.toString(), hasUpdate())
        else typist.suggestions.let { v.setBar(it.words, it.auto != null, null, hasUpdate()) }
    }

    private fun hasUpdate() = Updater.waiting(this)
    private fun recent() = prefs.recentEmoji.split(' ').filter { it.isNotEmpty() }.take(6)

    override fun onStartInput(i: EditorInfo, restarting: Boolean) {
        super.onStartInput(i, restarting)
        info = i
        if (shown) typist.begin(i)
    }

    override fun onStartInputView(i: EditorInfo, restarting: Boolean) {
        super.onStartInputView(i, restarting)
        info = i
        shown = true
        watchShots(true)
        load()
        search = null
        if (!restarting) close()
        typist.begin(i)
        val number = when (i.inputType and InputType.TYPE_MASK_CLASS) { InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> true; else -> false }
        val v = view ?: return
        if (v.look.dark != Look.isDark(this, prefs)) restyle()
        if (!restarting || number != (v.page == "num")) v.setKeys(page = if (number) "num" else "abc")
        v.setKeys(enterIcon = enterIcon(i), languageCount = prefs.languageList.size)
        saveClip()
        sync()
    }

    override fun onFinishInputView(finishing: Boolean) {
        super.onFinishInputView(finishing)
        shown = false
        watchShots(false)
        hideInline()
        view?.stopResize()
        search = null
        typist.end()
        close()
    }

    private fun enterIcon(i: EditorInfo): String {
        if (i.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "enter"
        return when (i.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEARCH -> "search"
            EditorInfo.IME_ACTION_SEND -> "send"
            EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT -> "next"
            EditorInfo.IME_ACTION_DONE -> "done"
            else -> "enter"
        }
    }

    override fun onUpdateSelection(oldStart: Int, oldEnd: Int, newStart: Int, newEnd: Int, composeStart: Int, composeEnd: Int) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, composeStart, composeEnd)
        typist.moved(oldStart, newStart, newEnd)
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (code == KeyEvent.KEYCODE_BACK && shown && (panel != null || search != null)) { search = null; close(); sync(); return true }
        return super.onKeyDown(code, e)
    }

    // ---- Panels -----------------------------------------------------------------------------------------------

    private fun open(name: String) {
        val v = view ?: return
        val f = root ?: return
        panel?.let { f.removeView(it) }
        panelName = name
        search = null
        v.setKeys(panel = true)
        panel = Panels(this, v.look, this).build(name).also {
            it.setPadding(it.paddingLeft + sideLeft(), it.paddingTop, it.paddingRight + sideRight(), it.paddingBottom)
            f.addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, v.panelBottom - v.panelTop).apply { topMargin = v.panelTop })
        }
        sync()
    }

    // In one hand mode the panel leaves the same side free as the keys
    private fun sideLeft() = if (prefs.oneHand > 0 && panelNarrow()) (resources.displayMetrics.widthPixels * .16f).toInt() else 0
    private fun sideRight() = if (prefs.oneHand < 0 && panelNarrow()) (resources.displayMetrics.widthPixels * .16f).toInt() else 0
    private fun panelNarrow() = resources.configuration.screenWidthDp < resources.configuration.screenHeightDp

    private fun close() {
        panel?.let { root?.removeView(it) }
        panel = null
        view?.setKeys(panel = false)
    }

    override fun reopen() { if (panel != null) open(panelName) }

    override fun insert(s: String) = typist.insert(s)

    override fun language(id: String) {
        prefs.language = id
        load()
        typist.switchLanguage(Languages[id])
        close()
        view?.setKeys(lang = typist.lang, page = "abc")
        sync()
    }

    override fun sendImage(f: File) {
        val i = info ?: return
        val ic = currentInputConnection ?: return
        val mime = StickerStore.mime(f)
        val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
        // Apps that take no pictures from keyboards still paste them: the picture goes on the clipboard
        if (EditorInfoCompat.getContentMimeTypes(i).none { ClipDescription.compareMimeTypes(mime, it) }) { copyPicture(uri, mime); return }
        val c = InputContentInfoCompat(uri, ClipDescription(if (mime == "image/gif") "GIF" else "Picture", arrayOf(mime)), null)
        if (!InputConnectionCompat.commitContent(ic, i, c, InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)) copyPicture(uri, mime)
    }

    private fun copyPicture(uri: android.net.Uri, mime: String) {
        runCatching {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData("Picture", arrayOf(mime), ClipData.Item(uri)))
            say("Picture copied: hold the text box and tap Paste")
        }.onFailure { say("This app does not take pictures") }
    }

    companion object {
        const val CHIP_MS = 90_000L
        /** Settings that change nothing on the keys. */
        private val QUIET = setOf("recent_emoji", "skin_tone", "night_made", Shots.GONE, "last_clip")
    }

    private fun say(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun pin(tool: String, on: Boolean) {
        val now = prefs.tools.split(",").filter { it in Toolbar.icons }
        val name = Toolbar.names[tool] ?: return
        when {
            !on -> { prefs.tools = (now - tool).joinToString(","); say("$name taken off the bar. Hold a tool in the grid to put it back.") }
            tool in now -> say("$name is in the bar already")
            now.size >= Toolbar.MAX -> say("The bar is full: hold a button there to take it off first")
            else -> { prefs.tools = (now + tool).joinToString(","); say("$name put in the bar") }
        }
    }

    // ---- Keys -------------------------------------------------------------------------------------------------

    override fun type(s: String) {
        typed()
        search?.let { q -> if (s != "\n") q.append(s.lowercase()); sync(); return }
        typist.type(s)
        if (view?.page == "sym" && s == "'") view?.setKeys(page = "abc")
    }
    override fun space() {
        typed()
        search?.let { it.append(' '); sync(); return }
        typist.space()
        if (view?.page?.startsWith("sym") == true) view?.setKeys(page = "abc")
    }
    override fun enter() { if (search != null) { search = null; sync() } else typist.enter(info) }
    override fun delete() { search?.let { if (it.isNotEmpty()) it.setLength(it.length - 1); sync(); return }; typist.delete() }
    override fun deleteWord() { search?.let { it.setLength(0); sync(); return }; typist.deleteWord() }
    override fun shift() = typist.tapShift()
    override fun lockShift() = typist.lockShift()
    override fun arrow(d: Int) = typist.arrow(d)
    override fun swipe(xs: FloatArray, ys: FloatArray) { typed(); typist.swipe(xs, ys) }
    override fun preview(xs: FloatArray, ys: FloatArray) = typist.preview(xs, ys)
    override fun fits(letter: String) = typist.fits(letter)
    override fun pick(i: Int) {
        val q = search ?: return typist.pick(i)
        val e = (if (q.isEmpty()) recent() else Emoji.search(this, q.toString(), 6)).getOrNull(i) ?: return
        Panels.remember(prefs, e)
        typist.insert(e)
        sync()
    }
    override fun forget(i: Int) { say(typist.forget(i)?.let { "\"$it\" forgotten" } ?: "Not one of your learned words") }

    override fun act(name: String) {
        // Holding a button in the bar takes it off; holding a tool in the grid puts it in the bar
        if (name.startsWith("unpin:") || name.startsWith("pin:")) { pin(name.substringAfter(":"), name.startsWith("pin:")); return }
        // A tap in the emoji row: written, and kept as a recent one (the row reorders the next time it is laid out)
        if (name.startsWith("emo:")) { val e = name.removePrefix("emo:"); type(e); Panels.remember(prefs, e); return }
        when (name) {
            "abc" -> { val num = panel != null && view?.page == "num"; close(); if (!num) view?.setKeys(page = "abc"); sync() }
            "sym", "sym2" -> view?.setKeys(page = name)
            "tools" -> Unit
            "chip" -> {
                val shot = chipShot
                if (shot != null) { chipShot = null; chip = null; main.removeCallbacks(chipGone); worker.execute { val f = Shots.copy(this, shot); main.post { if (f != null) sendImage(f); sync() } } }
                else chip?.let { s -> chip = null; main.removeCallbacks(chipGone); typed(); typist.insert(s); sync() }
            }
            // Only off the bar: the clipboard keeps it
            "chip_close" -> { main.removeCallbacks(chipGone); chipGone.run() }
            // Deleted in the clipboard: off the bar too
            "shot_gone" -> { Shots.dismiss(this); if (chipShot != null) { main.removeCallbacks(chipGone); chipGone.run() }; reopen() }
            "allow_shots" -> app("shots")
            "grid", "clip", "sticker", "gif", "palette", "edit", "languages", "emoji" -> if (panel != null && panelName == name) { close(); sync() } else open(name)
            "search" -> { close(); search = StringBuilder(); view?.setKeys(page = "abc"); sync() }
            "search_close" -> { search = null; open("emoji") }
            "language" -> { val l = prefs.languageList; language(l[(l.indexOf(prefs.language) + 1) % l.size]) }
            "one" -> prefs.oneHand = when (prefs.oneHand) { 0 -> 1; 1 -> -1; else -> 0 }
            "numbers" -> prefs.numberRow = !prefs.numberRow
            "dark" -> prefs.mode = if (view?.look?.dark == true) 1 else 2
            "mic" -> voice()
            "gear" -> app("")
            "theme_app" -> app("theme")
            "languages_app" -> app("languages")
            "add_sticker", "add_gif" -> app(name)
            "translate" -> translate()
            "resize" -> { close(); view?.setKeys(page = "abc"); view?.startResize(); sync() }
            "undo" -> typist.key(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
            "redo" -> typist.key(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)
            "left" -> typist.arrow(-1)
            "right" -> typist.arrow(1)
            "up" -> typist.key(KeyEvent.KEYCODE_DPAD_UP)
            "down" -> typist.key(KeyEvent.KEYCODE_DPAD_DOWN)
            "home" -> typist.key(KeyEvent.KEYCODE_MOVE_HOME)
            "end" -> typist.key(KeyEvent.KEYCODE_MOVE_END)
            "all" -> currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
            "cut" -> currentInputConnection?.performContextMenuAction(android.R.id.cut)
            "copy" -> currentInputConnection?.performContextMenuAction(android.R.id.copy)
            "paste" -> currentInputConnection?.performContextMenuAction(android.R.id.paste)
        }
    }

    private fun app(page: String) {
        requestHideSelf(0)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("page", page))
    }

    /** Hands over to the phone's voice typing; its own keyboard button comes back here. */
    private fun voice() {
        val imm = getSystemService(InputMethodManager::class.java)
        for (m in imm.enabledInputMethodList) {
            if (m.packageName == packageName) continue
            val subs = imm.getEnabledInputMethodSubtypeList(m, true) + (0 until m.subtypeCount).map { m.getSubtypeAt(it) }
            val s = subs.firstOrNull { it.mode == "voice" } ?: continue
            if (Build.VERSION.SDK_INT >= 28) switchInputMethod(m.id, s) else @Suppress("DEPRECATION") imm.setInputMethodAndSubtype(window?.window?.attributes?.token ?: return, m.id, s)
            return
        }
        say("No voice typing found. Turn on Google voice typing in the phone's keyboard settings.")
    }

    /** Opens the text (the selected part, or all of it) in the phone's translate app. */
    private fun translate() {
        val ic = currentInputConnection ?: return
        val t = ic.getSelectedText(0)?.toString()?.takeIf { it.isNotBlank() }
            ?: ((ic.getTextBeforeCursor(2000, 0)?.toString() ?: "") + (ic.getTextAfterCursor(2000, 0)?.toString() ?: ""))
        if (typist.secret || t.isBlank()) { say("Type something first"); return }
        val look = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
        val found = packageManager.queryIntentActivities(look, 0).filter { "translat" in it.activityInfo.packageName.lowercase() || "translat" in it.loadLabel(packageManager).toString().lowercase() }
        val a = found.firstOrNull()?.activityInfo ?: run { say("No translate app found. Install Google Translate."); return }
        runCatching {
            startActivity(look.setClassName(a.packageName, a.name).putExtra(Intent.EXTRA_PROCESS_TEXT, t).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { say("Could not open the translate app") }
    }

    override fun feedback(kind: Int) {
        val v = view ?: return
        val ms = prefs.vibrate
        if (ms > 0) {
            val vib = vibrator
            if (vib != null && vib.hasVibrator() && Build.VERSION.SDK_INT >= 29 && vib.hasAmplitudeControl())
                vib.vibrate(VibrationEffect.createOneShot(if (kind == 0) 12L else 7L, (ms * 2.2f).toInt().coerceIn(8, 255)))
            else v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        if (prefs.sound > 0 && kind == 0) audio?.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, prefs.sound / 100f)
    }

    // ---- Clipboard --------------------------------------------------------------------------------------------

    /** Remembered when the keyboard starts anew: what was deleted from the history is not taken in again. */
    private var lastClip: Long
        get() = prefs.sp.getLong("last_clip", 0L)
        set(v) = prefs.sp.edit().putLong("last_clip", v).apply()
    private fun saveClip() {
        if (!prefs.clipboard && !prefs.clipChip) return
        runCatching {
            val c = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val d = c.primaryClipDescription ?: return
            if (d.timestamp == lastClip) return
            lastClip = d.timestamp
            // Password managers mark what they copy
            if (d.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
            val clip = c.primaryClip ?: return
            val item = clip.getItemAt(0)
            val uri = item.uri
            // A copied picture (not the keyboard's own): kept in the history too
            if (uri != null && d.hasMimeType("image/*")) {
                if (uri.authority == "$packageName.files" || !prefs.clipboard) return
                worker.execute { ClipStore.get(this).addImage(this, uri); main.post { if (panelName == "clip") reopen() } }
                return
            }
            // Some apps hand over a long text, like a log, as a file: read in the background
            if (item.text == null && uri != null && uri.scheme == "content" && (d.hasMimeType("text/plain") || d.hasMimeType("text/html"))) {
                worker.execute {
                    val t = runCatching { contentResolver.openInputStream(uri)!!.bufferedReader().use { r ->
                        val b = CharArray(ClipStore.MAX_TEXT); var n = 0
                        while (n < b.size) { val k = r.read(b, n, b.size - n); if (k < 0) break; n += k }
                        String(b, 0, n)
                    } }.getOrNull() ?: return@execute
                    main.post { if (lastClip == d.timestamp) keep(t, d.timestamp) }
                }
                return
            }
            // Several lines can come as several pieces
            val all = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).text }
            keep(if (all.size > 1) all.joinToString("\n") else item.text?.toString() ?: item.coerceToText(this)?.toString() ?: return, d.timestamp)
        }.onFailure { lastClip = 0L }  // Not read: tried again when the keyboard opens next
    }

    private fun keep(t: String, at: Long) {
        if (t.isBlank()) return
        if (prefs.clipboard) ClipStore.get(this).add(t)
        // Only what was copied just now goes in the bar, not something from long ago
        if (prefs.clipChip && System.currentTimeMillis() - at < CHIP_MS) offer(t)
        if (panelName == "clip") main.post { reopen() }
    }

    // ---- What was just copied, in the bar ---------------------------------------------------------------------

    private var chip: String? = null
    private var chipShot: android.net.Uri? = null
    private val chipGone = Runnable { chip = null; chipShot = null; sync() }

    // A screenshot just taken goes in the bar for two minutes, like in Gboard
    private var lastShot: android.net.Uri? = null
    private val shotWatcher = object : android.database.ContentObserver(main) {
        private var lastLook = 0L
        override fun onChange(self: Boolean) {
            checkShot()
            // Many changes come at once when a picture is saved: look at most once a second
            val now = android.os.SystemClock.uptimeMillis()
            if (now - lastLook < 1000) return
            lastLook = now
            if (!prefs.clipShots || !prefs.clipChip || !Shots.allowed(this@GlassKeyboardService)) return
            worker.execute {
                val u = Shots.latest(this@GlassKeyboardService, 20) ?: return@execute
                main.post {
                    if (u == lastShot) return@post
                    lastShot = u
                    chip = "Screenshot"; chipShot = u
                    main.removeCallbacks(chipGone); main.postDelayed(chipGone, Shots.CHIP_S * 1000)
                    if (panelName == "clip") reopen()
                    sync()
                }
            }
        }
    }
    /** A screenshot deleted from the phone leaves the bar as well. */
    private fun checkShot() {
        val u = chipShot ?: return
        worker.execute { if (!Shots.exists(this, u)) main.post { if (chipShot == u) { main.removeCallbacks(chipGone); chipGone.run(); if (panelName == "clip") reopen() } } }
    }
    /** Only while the keyboard is open: a watcher running all the time would wake for every picture any app saves. */
    private var watching = false
    private fun watchShots(on: Boolean) {
        if (on == watching) return
        if (on && (!prefs.clipShots || !prefs.clipChip || !Shots.allowed(this))) return
        watching = on
        runCatching {
            if (on) {
                contentResolver.registerContentObserver(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, shotWatcher)
                checkShot()
                // A screenshot taken just before the keyboard opened
                worker.execute {
                    val u = Shots.latest(this, Shots.CHIP_S) ?: return@execute
                    main.post { if (u != lastShot && shown) { lastShot = u; chip = "Screenshot"; chipShot = u; main.removeCallbacks(chipGone); main.postDelayed(chipGone, Shots.CHIP_S * 1000); sync() } }
                }
            } else contentResolver.unregisterContentObserver(shotWatcher)
        }
    }

    /** Like Gboard: a code from a message goes in the bar on its own, anything else as it is. */
    private fun offer(t: String) {
        chip = Otp.find(t) ?: t.trim()
        chipShot = null
        main.removeCallbacks(chipGone)
        main.postDelayed(chipGone, CHIP_MS)
        main.post { sync() }
    }

    private fun shortChip(s: String) = s.take(200).replace(Regex("\\s+"), " ").let { if (it.length > 32) it.take(30).trimEnd() + "…" else it }

    // ---- Saved passwords, from the phone's password app (Android 11 and newer) ----------------------------------

    private var inline: View? = null

    private fun typed() { if (inline != null) { hideInline(); sync() } }

    private fun hideInline() {
        inline?.let { root?.removeView(it) }
        inline = null
        view?.covered = false
    }

    @RequiresApi(30)
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? {
        if (!prefs.autofill) return null
        val v = view ?: return null
        val look = v.look
        val d = resources.displayMetrics.density
        fun px(x: Float) = (x * d).toInt()
        val bar = v.barMiddle()
        val h = (if (bar.height() > 0) bar.height() else px(46f)) - px(12f)
        val back = Icon.createWithResource(this, com.glasskeyboard.app.R.drawable.autofill_chip).setTint(ColorUtils.compositeColors(ColorUtils.setAlphaComponent(look.accent, if (look.dark) 70 else 46), look.bottom))
        val chipStyle = ViewStyle.Builder().setBackground(back).setPadding(px(12f), 0, px(12f), 0).build()
        val style = InlineSuggestionUi.newStyleBuilder()
            .setSingleIconChipStyle(ViewStyle.Builder().setBackground(back).setPadding(px(8f), 0, px(8f), 0).build())
            .setChipStyle(chipStyle)
            .setStartIconStyle(ImageViewStyle.Builder().setLayoutMargin(0, 0, px(6f), 0).build())
            .setTitleStyle(TextViewStyle.Builder().setLayoutMargin(px(2f), 0, px(2f), 0).setTextColor(look.text).setTextSize(15f).build())
            .setSubtitleStyle(TextViewStyle.Builder().setLayoutMargin(px(4f), 0, px(2f), 0).setTextColor(look.text2).setTextSize(13f).build())
            .setEndIconStyle(ImageViewStyle.Builder().setLayoutMargin(px(4f), 0, 0, 0).build())
            .build()
        val styles = UiVersions.newStylesBuilder().addStyle(style).build()
        val wide = if (bar.width() > 0) bar.width() else resources.displayMetrics.widthPixels
        val spec = InlinePresentationSpec.Builder(Size(px(48f), h), Size(wide, h)).setStyle(styles).build()
        return InlineSuggestionsRequest.Builder(listOf(spec)).setMaxSuggestionCount(6).build()
    }

    @RequiresApi(30)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        val list = response.inlineSuggestions
        if (list.isEmpty() || !prefs.autofill) { hideInline(); sync(); return true }
        // Pinned ones (the password app's own button) go first, the others after
        val order = list.sortedByDescending { it.info.isPinned }
        val made = arrayOfNulls<View>(order.size)
        var left = order.size
        fun done() { if (--left == 0) showInline(made.filterNotNull()) }
        order.forEachIndexed { i, s ->
            runCatching { s.inflate(this, Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), mainExecutor) { v -> made[i] = v; done() } }
                .onFailure { done() }
        }
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showInline(views: List<View>) {
        hideInline()
        val v = view ?: return
        val f = root ?: return
        if (views.isEmpty() || !shown) { sync(); return }
        val d = resources.displayMetrics.density
        val bar = v.barMiddle()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL; setPadding((4 * d).toInt(), 0, (4 * d).toInt(), 0) }
        views.forEach { row.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = (6 * d).toInt() }) }
        val strip = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            // Taps between the chips stay here: the bar under them is empty
            isClickable = true
            addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        val h = if (bar.height() > 0) bar.height() else (46 * d).toInt()
        f.addView(strip, FrameLayout.LayoutParams(if (bar.width() > 0) bar.width() else ViewGroup.LayoutParams.MATCH_PARENT, h).apply { leftMargin = bar.left; topMargin = bar.top })
        inline = strip
        sync()
    }
}

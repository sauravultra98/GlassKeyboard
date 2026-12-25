package com.glasskeyboard.app.keyboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import com.glasskeyboard.app.core.Updater
import com.glasskeyboard.app.data.ClipStore
import com.glasskeyboard.app.data.Prefs
import com.glasskeyboard.app.data.StickerStore
import com.glasskeyboard.app.engine.Dictionary
import com.glasskeyboard.app.engine.Languages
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
        scope.launch { prefs.version.drop(1).collect { restyle() } }
    }

    override fun onDestroy() {
        getSystemService(ClipboardManager::class.java)?.removePrimaryClipChangedListener(clipListener)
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
        if (w.paddingBottom != b) w.setPadding(0, 0, 0, b)
    }

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); restyle() }

    private fun restyle() {
        val v = view ?: return
        load()
        // Day and night themes: putting one back changes the settings, which brings us here again
        if (prefs.syncDayNight(Look.isDark(this, prefs))) return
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
        if (EditorInfoCompat.getContentMimeTypes(i).none { ClipDescription.compareMimeTypes(mime, it) }) { say("This app does not take pictures from the keyboard"); return }
        val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
        val c = InputContentInfoCompat(uri, ClipDescription(if (mime == "image/gif") "GIF" else "Sticker", arrayOf(mime)), null)
        if (!InputConnectionCompat.commitContent(ic, i, c, InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)) say("This app did not take the picture")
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
        search?.let { q -> if (s != "\n") q.append(s.lowercase()); sync(); return }
        typist.type(s)
        if (view?.page == "sym" && s == "'") view?.setKeys(page = "abc")
    }
    override fun space() {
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
    override fun swipe(xs: FloatArray, ys: FloatArray) { typist.swipe(xs, ys) }
    override fun preview(xs: FloatArray, ys: FloatArray) = typist.preview(xs, ys)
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
        when (name) {
            "abc" -> { val num = panel != null && view?.page == "num"; close(); if (!num) view?.setKeys(page = "abc"); sync() }
            "sym", "sym2" -> view?.setKeys(page = name)
            "tools" -> Unit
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

    private var lastClip = 0L
    private fun saveClip() {
        if (!prefs.clipboard) return
        runCatching {
            val c = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val d = c.primaryClipDescription ?: return
            if (Build.VERSION.SDK_INT >= 26 && d.timestamp == lastClip) return
            lastClip = d.timestamp
            // Password managers mark what they copy
            if (d.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
            if (!d.hasMimeType("text/*")) return
            val t = c.primaryClip?.getItemAt(0)?.text?.toString() ?: return
            ClipStore.get(this).add(t)
            if (panelName == "clip") main.post { reopen() }
        }
    }
}

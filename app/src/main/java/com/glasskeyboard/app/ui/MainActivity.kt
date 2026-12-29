package com.glasskeyboard.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.viewinterop.AndroidView
import com.glasskeyboard.app.App
import com.glasskeyboard.app.BuildConfig
import com.glasskeyboard.app.core.UpdateJob
import com.glasskeyboard.app.core.UpdateState
import com.glasskeyboard.app.core.Updater
import com.glasskeyboard.app.data.LauncherIcons
import com.glasskeyboard.app.data.Packs
import com.glasskeyboard.app.data.Prefs
import com.glasskeyboard.app.data.Shots
import com.glasskeyboard.app.data.StickerStore
import com.glasskeyboard.app.engine.Languages
import com.glasskeyboard.app.engine.UserWords
import com.glasskeyboard.app.keyboard.Actions
import com.glasskeyboard.app.keyboard.KeyboardView
import com.glasskeyboard.app.keyboard.Look
import com.glasskeyboard.app.keyboard.Presets
import com.glasskeyboard.app.keyboard.SHAPES
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.glasskeyboard.app.keyboard.Icons as PackIcons

class MainActivity : ComponentActivity() {
    private val page = mutableStateOf("")
    /** The notification's Install button was tapped. */
    private val wantInstall = mutableStateOf(false)
    /** Goes up whenever the app comes back to the front: the setup steps look again. */
    private val resumed = mutableIntStateOf(0)
    private val updater get() = (application as App).updater

    /** The settings app is drawn at 80% of the phone's display size, dialogs too. The keyboard itself is not touched. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(android.content.res.Configuration().apply {
            fontScale = 0f // not set: the phone's own text size stays
            densityDpi = (base.resources.configuration.densityDpi * .8f).toInt()
        })
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        open(intent)
        val p = Prefs.get(this)
        updater.dailyCheck(p.autoUpdate)
        setContent {
            val v by p.version.collectAsState()
            val dark = remember(v, resumed.intValue) { Look.isDark(this, p) }
            LaunchedEffect(dark) {
                val s = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(s, s)
            }
            val seed = remember(v, dark) { Look.of(this, p).accent }
            val appWall = when (p.appColors) { 1 -> true; 2 -> false; else -> p.colorSource == 1 }
            val appSeed = if (p.appColors == 2) (if (dark) p.appAccentDark else p.appAccentLight) else seed
            GlassTheme(dark, appWall, appSeed, p.appBlack || (p.appColors == 0 && p.pitchBlack)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { Pages(p, v, page.value, { page.value = it }, resumed.intValue, updater) }
            }
        }
    }

    private fun open(i: Intent?) {
        if (i?.getBooleanExtra(UpdateJob.EXTRA_INSTALL, false) == true) updater.installWhenReady()
        if (i?.hasExtra(UpdateJob.EXTRA_UPDATE) == true) page.value = "updates" else i?.getStringExtra("page")?.let { page.value = it }
        UpdateJob.clear(this)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); open(intent) }
    override fun onStart() { super.onStart(); Updater.foreground = true }
    override fun onStop() { super.onStop(); Updater.foreground = false }
    override fun onResume() { super.onResume(); resumed.intValue++; updater.onResumed() }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) resumed.intValue++ }
}

private val TITLES = mapOf(
    "" to "Glass Keyboard", "theme" to "Theme", "keys" to "Keys", "space" to "Space bar", "icons" to "Icons", "languages" to "Languages", "typing" to "Typing", "layout" to "Layout",
    "feel" to "Sound and vibration", "clipboard" to "Clipboard", "stickers" to "Stickers and GIFs", "updates" to "App updates", "app" to "App look", "about" to "About",
)
private val WITH_PREVIEW = setOf("theme", "keys", "space", "icons", "layout")

@Composable
private fun Pages(p: Prefs, version: Int, page: String, go: (String) -> Unit, resumed: Int, updater: Updater) {
    val adding = page == "add_sticker" || page == "add_gif"
    val now = if (adding) "stickers" else if (page == "shots") "clipboard" else page
    // With separate light and dark looks: which one the look pages change
    val ctx = LocalContext.current
    var editDark by remember { mutableStateOf(Look.isDark(ctx, p)) }
    val edit = if (p.split && editDark) p.night else p
    // Kept here, so that going back from a setting shows the results again
    var search by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    BackHandler(now == "" && search.isNotEmpty()) { search = "" }
    BackHandler(now != "") { go("") }
    LaunchedEffect(now) { if (now == "") Jump.clear() }
    // The setting picked in the search is not on its page (it belongs to one that is off): show its group, and say why
    LaunchedEffect(Jump.title) {
        val t = Jump.title ?: return@LaunchedEffect
        kotlinx.coroutines.delay(900)
        if (!Jump.found) {
            Jump.toGroup = true
            Toast.makeText(ctx, "\"${t.substringBefore('|')}\" shows up here once the setting it belongs to is on", Toast.LENGTH_LONG).show()
            kotlinx.coroutines.delay(3000)
            Jump.clear()
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (now == "") {
            // Home: a big title, like Android 16's own apps
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Glass Keyboard", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
                    Text("Version ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
                    Icon(Icons.Rounded.Keyboard, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        } else Row(Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            // A round back button with a soft rim, then the page's title, big
            Box(Modifier.size(54.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).border(1.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = .5f), CircleShape).clickable { go("") }, Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", Modifier.size(26.dp))
            }
            Spacer(Modifier.width(18.dp))
            Text(TITLES[now] ?: "", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }
        UpdatePopup(updater, now != "updates")
        if (now in WITH_PREVIEW) Preview(edit, if (p.split) editDark else null, version)
        if (now in WITH_PREVIEW && p.split) ChoiceRow(null, listOf(false to "Light look", true to "Dark look"), editDark) { editDark = it }
        AnimatedContent(now, Modifier.weight(1f), transitionSpec = { (fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 60 }) togetherWith fadeOut(tween(120)) }, label = "page") { at ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 640.dp)) {
                    // Reading the version redraws the page after every change
                    version.let { _ ->
                        when (at) {
                            "" -> Home(p, edit, if (p.split) (if (editDark) "Dark look" else "Light look") else null, search, { search = it }, go, resumed, updater)
                            "theme" -> ThemePage(edit)
                            "keys" -> KeysPage(edit)
                            "space" -> SpacePage(edit)
                            "icons" -> IconsPage(edit)
                            "languages" -> LanguagesPage(p)
                            "typing" -> TypingPage(p)
                            "layout" -> LayoutPage(edit)
                            "feel" -> FeelPage(p)
                            "clipboard" -> ClipboardPage(p, page == "shots")
                            "stickers" -> StickersPage(if (adding) page else null) { go("stickers") }
                            "updates" -> UpdatesPage(p, updater)
                            "about" -> AboutPage()
                            "app" -> AppPage(p)
                        }
                    }
                }
            }
        }
    }
}

private object NoActions : Actions {
    override fun type(s: String) = Unit
    override fun space() = Unit
    override fun enter() = Unit
    override fun delete() = Unit
    override fun deleteWord() = Unit
    override fun shift() = Unit
    override fun lockShift() = Unit
    override fun arrow(d: Int) = Unit
    override fun swipe(xs: FloatArray, ys: FloatArray) = Unit
    override fun pick(i: Int) = Unit
    override fun forget(i: Int) = Unit
    override fun act(name: String) = Unit
    override fun feedback(kind: Int) = Unit
}

/** A theme pack shown on the real keyboard, light and dark, before it is used. */
@Composable
private fun PackPreview(name: String, pack: org.json.JSONObject, close: () -> Unit, apply: () -> Unit) {
    val c = LocalContext.current
    val look = remember(pack) { Prefs.scratch(c).also { it.applyPack(pack) } }
    var dark by remember { mutableStateOf(Look.isDark(c, Prefs.get(c))) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = close,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 520.dp),
        title = { Text(name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceRow(null, listOf(false to "Light", true to "Dark"), dark) { dark = it }
                val shape = RoundedCornerShape(22.dp)
                Box(Modifier.align(Alignment.CenterHorizontally).shrunk(.8f).clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)) {
                    AndroidView({ KeyboardView(it.applicationContext, NoActions) }, Modifier.fillMaxWidth()) { v -> v.setLook(Look(v.context, look.forDark(dark), dark)); v.setKeys(lang = Languages[look.language]) }
                }
            }
        },
        confirmButton = { Button(apply) { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Apply") } },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

/** The real keyboard, a little smaller, following every change. */
@Composable
private fun Preview(p: Prefs, dark: Boolean?, version: Int) {
    val shape = RoundedCornerShape(24.dp)
    Box(Modifier.padding(horizontal = 40.dp, vertical = 4.dp).widthIn(max = 480.dp).shrunk(.8f).clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)) {
        // The phone's own density, not the smaller one of this app: the preview looks like the real keyboard
        AndroidView({ KeyboardView(it.applicationContext, NoActions) }, Modifier.fillMaxWidth()) { v ->
            version.let { _ -> v.setLook(if (dark == null) Look.of(v.context, p) else Look(v.context, p, dark)); v.setKeys(lang = Languages[p.language], languageCount = p.languageList.size) }
        }
    }
}

private fun enabled(c: Context) = c.getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == c.packageName }
private fun chosen(c: Context) = Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith(c.packageName + "/") == true

@Composable
private fun Home(p: Prefs, edit: Prefs, look: String?, q: String, find: (String) -> Unit, go: (String) -> Unit, resumed: Int, updater: Updater) {
    val c = LocalContext.current
    val on = remember(resumed) { enabled(c) }
    val active = remember(resumed) { chosen(c) }
    if (!on || !active) {
        Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (!on) "Step 1 of 2: turn the keyboard on" else "Step 2 of 2: choose it", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(
                if (!on) "Android warns about every keyboard that is not its own. Glass Keyboard keeps what you type on this phone; it goes online only to look for updates." else "Pick Glass Keyboard in the list that opens.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Button({ if (!on) c.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) else c.getSystemService(InputMethodManager::class.java).showInputMethodPicker() }) { Text(if (!on) "Open keyboard settings" else "Choose keyboard") }
        }
    } else {
        var t by remember { mutableStateOf("") }
        OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), placeholder = { Text("Try it here") }, shape = RoundedCornerShape(24.dp), maxLines = 4)
    }
    SearchField(q, "Search settings", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), find)
    if (q.isNotBlank()) { SearchResults(q, p, edit, look, go); return }
    val s by updater.state.collectAsState()
    if (s is UpdateState.Available || s is UpdateState.Downloaded) Group(null) {
        row { LinkRow(Icons.Rounded.SystemUpdate, "Version ${s.let { (it as? UpdateState.Available)?.release ?: (it as UpdateState.Downloaded).release }.version} is out", "Tap to see what is new") { go("updates") } }
    }
    Group("Look") {
        row { LinkRow(Icons.Rounded.Palette, "Theme", "Colours, wallpaper colours, photo, dark mode", if (p.photo) "Photo" else Presets[p.preset].name) { go("theme") } }
        row { LinkRow(Icons.Rounded.Keyboard, "Keys", "Shape, border, glass, frost, size", SHAPES.first { it.first == p.shape }.second) { go("keys") } }
        row { LinkRow(Icons.Rounded.SpaceBar, "Space bar", "Logo and background") { go("space") } }
        row { LinkRow(Icons.Rounded.Interests, "Icons", "Icon packs", PackIcons.packs.first { it.first == p.icons }.second) { go("icons") } }
        row { LinkRow(Icons.Rounded.ViewWeek, "Top bar", "Its buttons: add, take off, flat or glass") { go("layout") } }
    }
    Group("Typing") {
        row { LinkRow(Icons.Rounded.Language, "Languages", null, p.languageList.joinToString { Languages[it].short }) { go("languages") } }
        row { LinkRow(Icons.Rounded.Spellcheck, "Typing", "Swipe, correction, suggestions, learned words") { go("typing") } }
        row { LinkRow(Icons.Rounded.GridView, "Layout", "Number row, corner symbols, one hand") { go("layout") } }
        row { LinkRow(Icons.Rounded.Vibration, "Sound and vibration") { go("feel") } }
    }
    Group("More") {
        row { LinkRow(Icons.Rounded.ContentPaste, "Clipboard", null, if (p.clipboard) "On" else "Off") { go("clipboard") } }
        row { LinkRow(Icons.Rounded.EmojiEmotions, "Stickers and GIFs", "Your own pictures") { go("stickers") } }
        row { LinkRow(Icons.Rounded.SystemUpdate, "App updates", null, BuildConfig.VERSION_NAME) { go("updates") } }
        row { LinkRow(Icons.Rounded.DarkMode, "App look", "Colours and pitch black for this app") { go("app") } }
        row { LinkRow(Icons.Rounded.Info, "About", "Privacy, licences") { go("about") } }
    }
}

/** Picks one picture and hands back a copy no larger than [side] pixels. */
@Composable
private fun picturePicker(side: Int, png: Boolean, file: () -> File, done: () -> Unit): () -> Unit {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            if (withContext(Dispatchers.IO) { savePicture(c, uri, file(), side, png) }) done() else Toast.makeText(c, "Could not open that picture", Toast.LENGTH_SHORT).show()
        }
    }
    return { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

private fun savePicture(c: Context, uri: Uri, out: File, side: Int, png: Boolean): Boolean = runCatching {
    val b = if (Build.VERSION.SDK_INT >= 28) android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(c.contentResolver, uri)) { d, i, _ ->
        d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        val s = side.toFloat() / maxOf(i.size.width, i.size.height)
        if (s < 1) d.setTargetSize((i.size.width * s).toInt().coerceAtLeast(1), (i.size.height * s).toInt().coerceAtLeast(1))
    } else c.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it)!! }.let { o ->
        val s = side.toFloat() / maxOf(o.width, o.height)
        if (s < 1) android.graphics.Bitmap.createScaledBitmap(o, (o.width * s).toInt().coerceAtLeast(1), (o.height * s).toInt().coerceAtLeast(1), true) else o
    }
    out.parentFile?.mkdirs()
    out.outputStream().use { b.compress(if (png) android.graphics.Bitmap.CompressFormat.PNG else android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
}.getOrDefault(false)

@OptIn(ExperimentalLayoutApi::class)
private val WHEN = listOf(0 to "Light and dark", 1 to "Light only", 2 to "Dark only")

@Composable
private fun ThemePage(p: Prefs) {
    val c = LocalContext.current
    // The look being changed: the dark one, the light one, or whichever the phone shows
    val dark = if (p.isNight) true else if (p.split) false else Look.isDark(c, p)
    val photo = picturePicker(1600, false, { p.photoFile }) { p.photo = true; p.pitchBlack = false; p.touch() }
    // One place for your own colour: it goes on the light and the dark look at once
    Group("Accent") {
        row {
            val mine = if (p.colorSource == 2) p.accent else 0
            ColourRow("Accent colour", mine, true, "Your own colour for shift, enter, the glows and this app, in light and dark. Automatic uses the theme's colour.", reset = if (mine != 0) ({ for (l in listOf(p.day, p.day.night)) { l.colorSource = 0; l.accentKeyColor = 0 } }) else null) { c ->
                for (l in listOf(p.day, p.day.night)) {
                    if (c == 0) l.colorSource = 0 else { l.colorSource = 2; l.accent = c; l.accentOnly = true; l.accentKeyColor = 0 }
                }
            }
        }
        // The coloured keys can have a colour of their own, apart from the accent
        row {
            ColourRow("Accent keys colour", p.accentKeyColor, true, "Shift, delete, enter, ?123 and the other coloured keys, in light and dark. Automatic uses the accent colour.", reset = if (p.accentKeyColor != 0) ({ for (l in listOf(p.day, p.day.night)) l.accentKeyColor = 0 }) else null) { c ->
                for (l in listOf(p.day, p.day.night)) l.accentKeyColor = c
            }
        }
        if (p.accentKeyColor != 0) row {
            ColourRow("Letters on accent keys", p.accentKeyText, true, "Automatic picks black or white, whichever reads best", reset = if (p.accentKeyText != 0) ({ for (l in listOf(p.day, p.day.night)) l.accentKeyText = 0 }) else null) { c ->
                for (l in listOf(p.day, p.day.night)) l.accentKeyText = c
            }
        }
    }
    Group("Mode") {
        row { ChoiceRow(null, listOf(0 to "Follow phone", 1 to "Light", 2 to "Dark"), p.mode, reset = p.resetFor("mode")) { p.mode = it } }
        row { SwitchRow(null, "Pitch black in dark", "A fully black background, best on OLED screens", p.pitchBlack, reset = p.resetFor("pitchBlack")) { p.pitchBlack = it } }
        if (p.pitchBlack) row { SwitchRow(null, "Black keys", "Keys black too, with no tint. Their border shows where they are (Keys → Border)", p.blackKeys, reset = p.resetFor("blackKeys")) { p.blackKeys = it } }
    }
    Group("Light and dark") {
        row {
            SwitchRow(Icons.Rounded.Brightness4, "Separate light and dark looks", "Everything on Theme, Keys, Space bar, Icons and the top bar can be different in dark mode. Choose Light look or Dark look above the settings.", p.split) { on ->
                // The dark look starts as a copy of the light one
                if (on && !p.sp.getBoolean("night_made", false)) { p.day.copyLook(p.day.night); p.sp.edit().putBoolean("night_made", true).apply() }
                p.split = on
            }
        }
    }
    Group("Theme packs") { row { PackList(p) } }
    Group("Background") {
        row {
            FlowRow(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (s in Presets.all) {
                    val pal = if (dark) s.dark else s.light
                    val on = !p.photo && p.preset == s.id
                    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { p.photo = false; p.preset = s.id }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(70.dp, 50.dp).clip(RoundedCornerShape(14.dp)).background(Color(pal.top)).border(if (on) 2.5.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))) {
                            Box(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).size(20.dp).clip(CircleShape).background(Color(pal.glows[1].color)))
                            Box(Modifier.align(Alignment.CenterStart).padding(start = 12.dp).size(20.dp).clip(CircleShape).background(Color(pal.accent)))
                        }
                        Text(s.name, Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        row { LinkRow(Icons.Rounded.Image, "My photo", if (p.photoFile.exists()) "Tap to choose another" else "Put a picture behind the keys") { photo() } }
        if (p.photoFile.exists()) row { SwitchRow(null, "Show the photo", null, p.photo, reset = p.resetFor("photo")) { p.photo = it } }
        if (p.photoFile.exists()) row { LinkRow(Icons.Rounded.Delete, "Remove the photo", null) { p.photoFile.delete(); p.photo = false; p.touch() } }
        if (p.photo) {
            row { SliderRow("Photo blur", p.photoBlur, reset = p.resetFor("photoBlur")) { p.photoBlur = it } }
            row { SliderRow(if (dark) "Darken the photo" else "Lighten the photo", p.photoDim, 0..90, reset = p.resetFor("photoDim")) { p.photoDim = it } }
        } else {
            row { SwitchRow(null, "Plain colour", "One colour behind the keys instead of the soft glows", p.plain, reset = p.resetFor("plain")) { p.plain = it } }
            if (p.plain) {
                row { ColourRow("In light mode", p.plainLight, false, "White, light grey or any colour", reset = p.resetFor("plainLight")) { p.plainLight = it } }
                row { ColourRow("In dark mode", p.plainDark, false, "Black, dark grey or any colour", reset = p.resetFor("plainDark")) { p.plainDark = it } }
            } else {
                row { SliderRow("Glow", p.glow, hint = "The soft colours behind the glass", reset = p.resetFor("glow")) { p.glow = it } }
                row { SliderRow("Glow size", p.glowSize, 4..220, "How far and how softly the colours spread", reset = p.resetFor("glowSize")) { p.glowSize = it } }
            }
        }
    }
    Group("Colour") {
        row { SliderRow("Coloured key glow", p.accentGlow, hint = "A soft light of the theme colour around shift, enter and the other coloured keys", reset = p.resetFor("accentGlow")) { p.accentGlow = it } }
        row { ChoiceRow("Colour from", listOf(0 to "The theme", 1 to "Wallpaper (Monet)", 2 to "My own"), p.colorSource, reset = p.resetFor("colorSource")) { p.colorSource = it } }
        if (p.colorSource == 2) row { ColourRow("My colour", p.accent, false, reset = p.resetFor("accent")) { p.accent = it } }
        if (p.colorSource == 0) row { SwitchRow(null, "Monet tint", "Lean any theme to your wallpaper's colours", p.monetTint, reset = p.resetFor("monetTint")) { p.monetTint = it } }
        if (p.colorSource == 0 && p.monetTint) {
            row { SliderRow("Tint level", p.monetLevel, hint = "How far the theme leans to the wallpaper", reset = p.resetFor("monetLevel")) { p.monetLevel = it } }
            row { SwitchRow(null, "Monet coloured keys", "Off keeps the theme's own colour on shift, enter and the rest", p.monetAccent, reset = p.resetFor("monetAccent")) { p.monetAccent = it } }
        }
        row { SliderRow("Coloured keys saturation", p.accentSat, 0..150, "0 is grey, 100 as picked, above 100 more vivid", reset = p.resetFor("accentSat")) { p.accentSat = it } }
        if (p.colorSource != 0) row { ChoiceRow("Colour goes on", listOf(true to "Coloured keys only", false to "The whole keyboard"), p.accentOnly, reset = p.resetFor("accentOnly")) { p.accentOnly = it } }
        if (p.colorSource == 1 && !p.accentOnly && android.os.Build.VERSION.SDK_INT >= 31)
            row { ChoiceRow("Monet colours", listOf(0 to "One colour", 1 to "Full palette"), p.monetStyle, "Full palette uses all of your wallpaper's colours for the glows", reset = p.resetFor("monetStyle")) { p.monetStyle = it } }
        if (p.colorSource != 0 && !p.accentOnly) row { SliderRow("Intensity", p.tint, hint = "How strongly the colour fills the keyboard", reset = p.resetFor("tint")) { p.tint = it } }
    }
    Group(null) { row { LinkRow(Icons.Rounded.RestartAlt, "Reset the look", "Theme, keys, space bar and icons back to the start") { p.resetLook() } } }
}

@Composable
private fun KeysPage(p: Prefs) {
    var wanted by remember { mutableIntStateOf(1) }
    val picture = picturePicker(1600, false, { p.keysFile }) { p.keysX = 500; p.keysY = 500; p.keysZoom = 100; if (p.keysPic == 0) p.keysPic = wanted; p.touch() }
    Group("Shape") {
        row { ChoiceRow(null, SHAPES, p.shape, reset = p.resetFor("shape")) { p.shape = it } }
        if (p.shape in listOf("rounded", "squircle", "leaf", "cut")) row { SliderRow("Roundness", p.roundness, reset = p.resetFor("roundness")) { p.roundness = it } }
        row { SwitchRow(null, "Round coloured keys", "Shift, delete, enter and the others fully round", p.roundAccent, reset = p.resetFor("roundAccent")) { p.roundAccent = it } }
        row { SliderRow("Space between keys", p.gap, reset = p.resetFor("gap")) { p.gap = it } }
        row { SliderRow("Key width", p.keyWidth, 50..130, "Below 100 thinner keys; above 100 they grow into the gaps", reset = p.resetFor("keyWidth")) { p.keyWidth = it } }
        row { SliderRow("Key height", p.keyHeight, 50..100, "Shorter keys with more room between the rows", reset = p.resetFor("keyHeight")) { p.keyHeight = it } }
        row { ChoiceRow("Keyboard height", HEIGHTS, HEIGHTS.minByOrNull { kotlin.math.abs(it.first - p.height) }!!.first, reset = p.resetFor("height")) { p.height = it } }
        row { SliderRow("Fine height", p.height, 75..140, reset = p.resetFor("height")) { p.height = it } }
        row { SliderRow("Space under the keyboard", p.bottomSpace, 0..60, unit = " dp", reset = p.resetFor("bottomSpace")) { p.bottomSpace = it } }
    }
    Group("Glass") {
        row { SwitchRow(null, "Glass effect", "Off makes the keys solid, with nothing showing through", p.glassOn, reset = p.resetFor("glassOn")) { p.glassOn = it } }
        if (p.glassOn) {
            row { ChoiceRow("Glass in", WHEN, p.glassWhen, reset = p.resetFor("glassWhen")) { p.glassWhen = it } }
            row { SliderRow("Glass level", p.glass, hint = "How much of the background shows through", reset = p.resetFor("glass")) { p.glass = it } }
            row { SliderRow("Frost level", p.frost, hint = "How blurred and milky the glass is", reset = p.resetFor("frost")) { p.frost = it } }
            row { SliderRow("Liquid glass on keys", p.liquid, hint = "Clear lenses: what is behind bends at the edges, light on two corners", reset = p.resetFor("liquid")) { p.liquid = it } }
        }
        if (p.glassOn && p.liquid > 0) row { SliderRow("Rainbow edge", p.prism, hint = "Liquid glass splits the light into faint colours round each key", reset = p.resetFor("prism")) { p.prism = it } }
        row { SliderRow("Translucency", p.keyClear, hint = "How see-through the keys are, also with the glass off: 100 lets the background through clear, with a faint sheen", reset = p.resetFor("keyClear")) { p.keyClear = it } }
        row { SliderRow("Liquid glass on background", p.liquidBg, hint = "The keyboard as one sheet of glass: a bright top edge and a soft streak of light", reset = p.resetFor("liquidBg")) { p.liquidBg = it } }
        row { SliderRow("Shine", p.shine, hint = "Light along the edges", reset = p.resetFor("shine")) { p.shine = it } }
        row { SliderRow("Depth", p.depth, hint = "How thick and raised the glass looks", reset = p.resetFor("depth")) { p.depth = it } }
        if (p.depth > 0) row { ChoiceRow("3D in", WHEN, p.depthWhen, reset = p.resetFor("depthWhen")) { p.depthWhen = it } }
        row { SliderRow("Shadow", p.shadow, reset = p.resetFor("shadow")) { p.shadow = it } }
    }
    Group("Picture on the keys") {
        row { ChoiceRow(null, listOf(0 to "None", 1 to "One picture across the keys", 2 to "The same on every key"), p.keysPic, reset = p.resetFor("keysPic")) { if (it != 0 && !p.keysFile.exists()) { wanted = it; picture() } else p.keysPic = it } }
        if (p.keysPic != 0) {
            row { LinkRow(Icons.Rounded.Image, "Choose another picture") { picture() } }
            row { ChoiceRow("Picture on", listOf(0 to "Every key", 1 to "Letter keys", 2 to "Coloured keys"), p.keysPicOn, "The space bar joins in while its own background is Like the keys", reset = p.resetFor("keysPicOn")) { p.keysPicOn = it } }
            row { KeysPart(p) }
            row { SliderRow("Picture zoom", p.keysZoom, 100..400, "Bigger shows a smaller part of the picture", reset = p.resetFor("keysZoom")) { p.keysZoom = it } }
            row { SliderRow("Picture opacity", p.keysAlpha, 0..100, "Lower lets the keys' glass show through", reset = p.resetFor("keysAlpha")) { p.keysAlpha = it } }
            row { SliderRow("Picture blur", p.keysBlur, 0..100, "Softens the picture on the keys", reset = p.resetFor("keysBlur")) { p.keysBlur = it } }
        }
        if (p.keysFile.exists()) row { LinkRow(Icons.Rounded.Delete, "Remove the picture", "Deletes it; the keys look as before") { p.keysFile.delete(); p.keysPic = 0; p.touch() } }
    }
    Group("Border") {
        row {
            SliderRow("Thickness", p.border, -100..200, "Steps of 0.04 dp: very thin outlines below 1 dp. Below 0 the light along the edges fades too, down to no edge at all.",
                format = { if (it < 0) "no edge ${-it}%" else "%.2f dp".format(it * .04f) }, reset = p.resetFor("border")) { p.border = it; p.borderExact = -1 }
        }
        // Hundredths of a dp: the − and + buttons move 0.01 dp
        row { SliderRow("Exact thickness", maxOf(p.borderExact, 0), 0..300, "0.01 dp steps with − and +, for hairline outlines like 0.35 dp", format = { if (p.borderExact < 0) "off" else "%.2f dp".format(it / 100f) }, reset = p.resetFor("borderExact")) { p.borderExact = it; if (p.border <= 0) p.border = 1 } }
        if (p.border > 0 || p.borderExact > 0) {
            row { ChoiceRow("Style", listOf(0 to "Glass edge", 1 to "Solid line", 2 to "Glow"), p.borderStyle, reset = p.resetFor("borderStyle")) { p.borderStyle = it } }
            row { ChoiceRow("On", listOf(0 to "Every key", 1 to "Letter keys", 2 to "Coloured keys"), p.borderOn, reset = p.resetFor("borderOn")) { p.borderOn = it } }
            row { SliderRow("Strength", p.borderAlpha, reset = p.resetFor("borderAlpha")) { p.borderAlpha = it } }
            row { ColourRow("Border colour", p.borderColor, true, if (p.borderStyle == 2) "Automatic uses the theme colour" else null, reset = p.resetFor("borderColor")) { p.borderColor = it } }
        }
    }
    Group("Colours") {
        row { ChoiceRow("Shift, delete, enter", listOf(0 to "Filled", 1 to "Tinted glass", 2 to "Like the others"), p.special, reset = p.resetFor("special")) { p.special = it } }
        if (p.special != 2) {
            row { ColourRow("Coloured keys", p.accentKeyColor, true, "Shift, delete, enter, ?123 and the others. Automatic uses the theme colour", reset = p.resetFor("accentKeyColor")) { p.accentKeyColor = it } }
            row { ColourRow("Letters on coloured keys", p.accentKeyText, true, reset = p.resetFor("accentKeyText")) { p.accentKeyText = it } }
        }
        row { ColourRow("Key colour", p.keyColor, true, reset = p.resetFor("keyColor")) { p.keyColor = it } }
        if (p.keyColor == 0) {
            row { SliderRow("Key darkness in dark mode", p.keyDark, hint = "100 is black. Works with pitch black too", reset = p.resetFor("keyDark")) { p.keyDark = it } }
            if (p.pitchBlack && p.blackKeys) row { SliderRow("Black keys darkness", p.keyBlack, hint = "100 is pure black", reset = p.resetFor("keyBlack")) { p.keyBlack = it } }
            row { SliderRow("Key greyness in light mode", p.keyLight, hint = "0 is white", reset = p.resetFor("keyLight")) { p.keyLight = it } }
        }
        row { ColourRow("Letter colour", p.textColor, true, reset = p.resetFor("textColor")) { p.textColor = it } }
    }
    val fontPick = fontPicker(p)
    Group("Letters") {
        row { ChoiceRow("Font", FONTS + ("own" to "My font"), p.font, "My font: any .ttf or .otf file on your phone", reset = p.resetFor("font")) { if (it == "own") fontPick() else p.font = it } }
        if (p.font == "own") row { LinkRow(Icons.Rounded.Image, "Choose another font file") { fontPick() } }
        row { SwitchRow(null, "Bold", "Thicker letters in any font", p.fontBold, reset = p.resetFor("fontBold")) { p.fontBold = it } }
        row { SliderRow("Size", p.fontSize, 70..135, reset = p.resetFor("fontSize")) { p.fontSize = it } }
    }
}

@Composable
private fun SpacePage(p: Prefs) {
    val logo = picturePicker(512, true, { p.logoFile }) { p.logoWhole = false; p.logo = "picture"; p.touch() }
    var packs by remember { mutableStateOf(false) }
    if (packs) LauncherIconDialog(p) { packs = false }
    val back = picturePicker(1200, false, { p.spaceFile }) { p.spaceX = 500; p.spaceY = 500; p.spaceZoom = 100; p.spaceFill = 3; p.touch() }
    Group("Logo") {
        row { ChoiceRow(null, listOf("none" to "None", "google" to "G") + PackIcons.logos + listOf("icon" to "Pack icon", "language" to "Language", "text" to "My text", "picture" to "My picture"), if (p.logo.startsWith("icon:")) "icon" else p.logo, reset = p.resetFor("logo")) {
            when { it == "picture" && !p.logoFile.exists() -> logo(); it == "icon" -> { if (!p.logo.startsWith("icon:")) p.logo = "icon:smile" }; else -> p.logo = it }
        } }
        if (p.logo.startsWith("icon:")) row { IconChooser(p) }
        if (p.logo != "none" && p.logo != "language" && p.logo != "text") row { SliderRow("Logo size", p.logoSize, 50..250, reset = p.resetFor("logoSize")) { p.logoSize = it } }
        if (p.logo == "text") row {
            var t by remember { mutableStateOf(p.logoText) }
            OutlinedTextField(t, { t = it.take(24); p.logoText = t }, Modifier.fillMaxWidth().padding(14.dp), label = { Text("Text on the space bar") }, singleLine = true)
        }
        row { LinkRow(Icons.Rounded.Apps, "Icon from a launcher icon pack", "Any icon of the icon packs installed on this phone") { packs = true } }
        if (p.logo == "picture") row { LinkRow(Icons.Rounded.Image, "Choose another picture") { logo() } }
        if (p.logoFile.exists()) row { LinkRow(Icons.Rounded.Delete, "Remove my picture", "Deletes it; the star comes back") { p.logoFile.delete(); if (p.logo == "picture") p.logo = "star"; p.touch() } }
        if (p.logo != "none" && p.logo != "language") row { SwitchRow(null, if (p.logo == "google") "Round plate" else "Glass badge", "A round plate behind the logo", p.badge, reset = p.resetFor("badge")) { p.badge = it } }
        if (p.badge && p.logo != "none" && p.logo != "language") row { ChoiceRow("Plate", listOf(0 to "Glass", 1 to "Filled", 2 to "Outline"), p.badgeStyle, reset = p.resetFor("badgeStyle")) { p.badgeStyle = it } }
        if (p.logo != "none" && p.logo != "picture" && p.logo != "google") row { ColourRow("Logo colour", p.logoColor, true, reset = p.resetFor("logoColor")) { p.logoColor = it } }
    }
    Group("Shape") {
        row { SliderRow("Corner radius", p.spaceRound, -1..100, "How round the space bar's corners are", format = { if (it < 0) "Like the keys" else "$it%" }, reset = p.resetFor("spaceRound")) { p.spaceRound = it } }
    }
    Group("Background") {
        row { ChoiceRow(null, listOf(0 to "Like the keys", 1 to "Theme colour", 2 to "My own colour", 3 to "My picture"), p.spaceFill, reset = p.resetFor("spaceFill")) { if (it == 3 && !p.spaceFile.exists()) back() else p.spaceFill = it } }
        if (p.spaceFill == 0) row { ChoiceRow("Glass", listOf(0 to "Glass, like the keys", 1 to "Normal, solid"), p.spaceGlass, "Solid shows nothing through the space bar", reset = p.resetFor("spaceGlass")) { p.spaceGlass = it } }
        if (p.spaceFill == 2) row { ColourRow("Space bar colour", p.spaceColor, false, reset = p.resetFor("spaceColor")) { p.spaceColor = it } }
        if (p.spaceFill == 3) {
            row { LinkRow(Icons.Rounded.Image, "Choose another picture") { back() } }
            row { ChoiceRow("Picture", listOf(0 to "Fill the space bar", 1 to "Whole picture, centred"), p.spaceFit, reset = p.resetFor("spaceFit")) { p.spaceFit = it } }
            if (p.spaceFit == 0) {
                row { SpacePart(p) }
                row { SliderRow("Picture zoom", p.spaceZoom, 100..400, "Bigger shows a smaller part of the picture", reset = p.resetFor("spaceZoom")) { p.spaceZoom = it } }
            }
            row { SliderRow("Picture opacity", p.spaceAlpha, 0..100, "Lower lets the key's glass show through", reset = p.resetFor("spaceAlpha")) { p.spaceAlpha = it } }
            row { SliderRow("Picture blur", p.spaceBlur, 0..100, "Softens the space bar picture", reset = p.resetFor("spaceBlur")) { p.spaceBlur = it } }
            row { SwitchRow(null, "Logo on top of the picture", "The logo you chose above, over the picture", p.spaceLogo, reset = p.resetFor("spaceLogo")) { p.spaceLogo = it } }
        }
        if (p.spaceFile.exists()) row { LinkRow(Icons.Rounded.Delete, "Remove the picture", "Deletes it; the space bar looks like the keys again") { p.spaceFile.delete(); if (p.spaceFill == 3) p.spaceFill = 0; p.touch() } }
    }
    Group("Same look elsewhere") {
        row { SwitchRow(null, "Other keys", "The space bar's background and corners on the letter and number keys", p.likeKeys, reset = p.resetFor("likeKeys")) { p.likeKeys = it } }
        row { SwitchRow(null, "Coloured keys", "The same on shift, delete, enter, ?123 and the others", p.likeColoured, reset = p.resetFor("likeColoured")) { p.likeColoured = it } }
        row { SwitchRow(null, "Top bar", "The same behind the suggestions and buttons", p.likeBar, reset = p.resetFor("likeBar")) { p.likeBar = it } }
        row { SwitchRow(null, "Behind the keys", "The same as the keyboard's background", p.likeBack, reset = p.resetFor("likeBack")) { p.likeBack = it } }
        if (p.likeKeys || p.likeColoured || p.likeBar) row { SwitchRow(null, "Letters and icons as a logo", "In the logo's colour and size, on its badge", p.likeText, reset = p.resetFor("likeText")) { p.likeText = it } }
    }
}

@Composable
private fun IconsPage(p: Prefs) {
    Group("Size") { row { SliderRow("Icon size", p.iconSize, 70..150, "Icons on the keys and in the top bar", reset = p.resetFor("iconSize")) { p.iconSize = it } } }
    // A soft plate behind the icon or label of the keys picked here, in any icon pack
    Group("Key plates") {
        row {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Keys with a plate", style = MaterialTheme.typography.bodyLarge)
                        Text("A soft shape behind the icon or label, like Plumpy's", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    ResetButton(p.resetFor("plates"))
                }
                val on = p.plateKeys
                FlowRow(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    for ((id, name) in listOf("label" to "?123 / ABC", "sym2" to "=\\<", "shift" to "Shift", "delete" to "Delete", "enter" to "Enter", "emoji" to "Emoji", "space" to "Space bar")) {
                        androidx.compose.material3.FilterChip(id in on, { p.plates = (if (id in on) on - id else on + id).joinToString(",") }, { Text(name) },
                            leadingIcon = if (id in on) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null, shape = RoundedCornerShape(18.dp))
                    }
                }
            }
        }
        if (p.plateKeys.isNotEmpty()) {
            row { ChoiceRow("Shape", listOf(0 to "Rounded", 1 to "Square", 2 to "Circle"), p.plateShape, reset = p.resetFor("plateShape")) { p.plateShape = it } }
            row { SwitchRow(null, "Border", "A fine line round the plate", p.plateBorder, reset = p.resetFor("plateBorder")) { p.plateBorder = it } }
            row { SliderRow("Strength", p.plateAlpha, 5..100, "How strong the plate's colour is", reset = p.resetFor("plateAlpha")) { p.plateAlpha = it } }
            row { SliderRow("Plate inset", p.platePad, 0..80, "Room round the icon inside its plate; near 80 the plate fills the key", " dp", reset = p.resetFor("platePad")) { p.platePad = it } }
            row { SliderRow("Plate offset", p.plateShift, 0..40, "0 keeps the plate centred on the icon; more sets it off down and right, like a shadow", format = { "%.1f dp".format(it / 10f) }, reset = p.resetFor("plateShift")) { p.plateShift = it } }
            row { SliderRow("Plate liquidity", p.plateLiquid, 0..100, "Liquid glass on the plate: a glare, a bright rim and light on its corners", reset = p.resetFor("plateLiquid")) { p.plateLiquid = it } }
        }
    }
    // The soft second layer inside Plumpy's icons (and the other two-tone packs)
    Group("Icon background") {
        row { SliderRow("Icon background strength", p.iconBody, 0..200, "The soft shape inside two-tone icons like Plumpy's. 0 leaves only the lines", "%", reset = p.resetFor("iconBody")) { p.iconBody = it } }
        row { ColourRow("Icon background colour", p.iconBodyColor, true, "Automatic uses the icon's own colour", reset = p.resetFor("iconBodyColor")) { p.iconBodyColor = it } }
    }
    Group("Icon packs") {
        for ((id, name) in PackIcons.packs) row {
            Column(Modifier.fillMaxWidth().clickable { p.icons = id }.padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = if (p.icons == id) FontWeight.SemiBold else null)
                    if (p.icons == id) Icon(Icons.Rounded.CheckCircle, "Chosen", tint = MaterialTheme.colorScheme.primary) else Spacer(Modifier.size(24.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { for (n in listOf("shift", "del", "enter", "smile", "clip", "sticker", "gear", "palette", "mic")) PackIconImage(id, n) }
            }
        }
    }
}

@Composable
private fun LanguagesPage(p: Prefs) {
    fun toggle(id: String) {
        val l = p.languageList
        if (id in l && l.size == 1) return
        val n = if (id in l) l - id else l + id
        p.languages = n.joinToString(",")
        if (p.language !in n) p.language = n[0]
    }
    Text("Switch with the button in the bar, or hold the space bar.", Modifier.padding(horizontal = 22.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    Group(null) { row { SwitchRow(null, "Type in all of them at once", "Suggestions and swiping from every language here that uses the same letters, like English and Hinglish", p.multiLanguage, reset = p.resetFor("multiLanguage")) { p.multiLanguage = it } } }
    Group("In use") { for (id in p.languageList) row { Languages[id].let { l -> SwitchRow(null, l.name, l.english.takeIf { it != l.name }, true) { toggle(id) } } } }
    val rest = Languages.all.filter { it.id !in p.languageList }
    if (rest.isNotEmpty()) Group("Add") { for (l in rest) row { SwitchRow(null, l.name, l.english.takeIf { it != l.name }, false) { toggle(l.id) } } }
}

@Composable
private fun TypingPage(p: Prefs) {
    val c = LocalContext.current
    // Laid out like Gboard's Text correction and Glide typing pages
    Group("Suggestions") {
        row { SwitchRow(Icons.Rounded.Lightbulb, "Show suggestion strip", "Words above the keys while you type", p.suggestions, reset = p.resetFor("suggestions")) { p.suggestions = it } }
        if (p.suggestions) {
            row { SwitchRow(null, "Suggestions in every app", "Also where the app asks for none, like many chats and search boxes. Space does not correct words in search boxes.", p.suggestEverywhere, reset = p.resetFor("suggestEverywhere")) { p.suggestEverywhere = it } }
            row { SwitchRow(null, "Next-word suggestions", "Words that may come next, before you type a letter", p.nextWords, reset = p.resetFor("nextWords")) { p.nextWords = it } }
            row { SwitchRow(Icons.Rounded.EmojiEmotions, "Emoji suggestions", "Like 🍕 for pizza; tapping it adds it after the word", p.emojiSuggest, reset = p.resetFor("emojiSuggest")) { p.emojiSuggest = it } }
        }
    }
    Group("Accuracy") {
        row { SwitchRow(Icons.Rounded.TouchApp, "Smart key targeting", "A tap between two keys goes to the one that makes a word, like Gboard", p.smartTouch, reset = p.resetFor("smartTouch")) { p.smartTouch = it } }
    }
    Group("Saved passwords") {
        row { SwitchRow(Icons.Rounded.Key, "Passwords in the bar", "Sign-ins saved in your password app (Google, Bitwarden, 1Password...) show above the keys, like in Gboard. Android 11 and newer.", p.autofill, reset = p.resetFor("autofill")) { p.autofill = it } }
    }
    Group("Corrections") {
        row { SwitchRow(Icons.Rounded.Spellcheck, "Auto-correction", "Space fixes a misspelt word; delete right after takes it back. Tap a word in your text for fixes.", p.autoCorrect, reset = p.resetFor("autoCorrect")) { p.autoCorrect = it } }
        row { SwitchRow(Icons.Rounded.TextFields, "Auto-capitalization", "Capital letter at the start of sentences", p.autoCaps, reset = p.resetFor("autoCaps")) { p.autoCaps = it } }
        row { SwitchRow(null, "Auto-space after punctuation", "A space after . , ! ? by itself", p.punctSpace, reset = p.resetFor("punctSpace")) { p.punctSpace = it } }
        row { SwitchRow(Icons.Rounded.SpaceBar, "Double-space period", "Two taps on space write a full stop and a space", p.doubleSpace, reset = p.resetFor("doubleSpace")) { p.doubleSpace = it } }
    }
    Group("Glide typing") {
        row { SwitchRow(Icons.Rounded.Gesture, "Enable glide typing", "Slide through the letters of a word", p.swipe, reset = p.resetFor("swipe")) { p.swipe = it } }
        if (p.swipe) row { SwitchRow(null, "Show gesture trail", null, p.trail, reset = p.resetFor("trail")) { p.trail = it } }
        if (p.swipe && p.trail) row { SliderRow("Trail thickness", p.trailWidth, 40..200, reset = p.resetFor("trailWidth")) { p.trailWidth = it } }
        if (p.swipe && p.trail) row { ChoiceRow("Trail colour", listOf(0 to "Theme", 1 to "White", 2 to "Rainbow"), p.trailColor, reset = p.resetFor("trailColor")) { p.trailColor = it } }
        if (p.swipe && p.trail) row { SwitchRow(null, "Trail glow", "A soft light round the gesture line", p.trailGlow, reset = p.resetFor("trailGlow")) { p.trailGlow = it } }
        row { SwitchRow(null, "Enable gesture delete", "Slide left from the delete key to delete whole words", p.deleteSwipe, reset = p.resetFor("deleteSwipe")) { p.deleteSwipe = it } }
        row { SwitchRow(null, "Enable gesture cursor control", "Slide along the space bar to move the cursor", p.spaceCursor, reset = p.resetFor("spaceCursor")) { p.spaceCursor = it } }
    }
    Group("Learning") {
        row { SwitchRow(Icons.Rounded.School, "Learn my words", "Stays on this phone. Never in password fields or private tabs.", p.learn, reset = p.resetFor("learn")) { p.learn = it } }
        row {
            LinkRow(Icons.Rounded.DeleteSweep, "Forget all learned words", "Or hold one word in the bar to forget it") {
                File(c.filesDir, "words").listFiles()?.forEach { UserWords(it).clear() }
                Learned.cleared++
                Toast.makeText(c, "Forgotten", Toast.LENGTH_SHORT).show()
                p.touch()
            }
        }
    }
}

/** Tells the running keyboard that the learned words were wiped. */
object Learned { @Volatile var cleared = 0 }

@Composable
private fun LayoutPage(p: Prefs) {
    Group("Layout") {
        row { SwitchRow(null, "Number row", null, p.numberRow, reset = p.resetFor("numberRow")) { p.numberRow = it } }
        row { SwitchRow(null, "Emoji row", "A row of emoji above the keys, your recent ones first", p.emojiRow, reset = p.resetFor("emojiRow")) { p.emojiRow = it } }
        row { SwitchRow(null, "Emoji key", "Next to the space bar; without it the space bar is wider", p.emojiKey, reset = p.resetFor("emojiKey")) { p.emojiKey = it } }
        row { SwitchRow(null, "Corner symbols", "Hold a key to type them, shown or not", p.hints, reset = p.resetFor("hints")) { p.hints = it } }
        if (p.hints) row { SliderRow("Corner symbol size", p.hintSize, 50..200, "The small symbols on the letter keys", "%", reset = p.resetFor("hintSize")) { p.hintSize = it } }
        if (p.hints) row { ChoiceRow("Corner symbol place", listOf(0 to "Top right", 1 to "Top left", 2 to "Top middle", 3 to "Bottom right"), p.hintPlace, reset = p.resetFor("hintPlace")) { p.hintPlace = it } }
        row { SliderRow("Top row padding", p.topPad, 0..30, "Room between the top bar and the first row of keys", " dp", reset = p.resetFor("topPad")) { p.topPad = it } }
        row { SwitchRow(null, "Letter bubble", "Shows the letter above your finger", p.popup, reset = p.resetFor("popup")) { p.popup = it } }
        if (p.popup) row { SwitchRow(null, "Space bar bubble", "The space bar's logo pops up when you tap it", p.spacePop, reset = p.resetFor("spacePop")) { p.spacePop = it } }
        row { ChoiceRow("One hand", listOf(-1 to "Left", 0 to "Off", 1 to "Right"), p.oneHand, reset = p.resetFor("oneHand")) { p.oneHand = it } }
        row { SliderRow("Hold time", p.holdMs, 180..700, "Before a held key shows its symbols", " ms", reset = p.resetFor("holdMs")) { p.holdMs = it } }
    }
    Group("Top bar") {
        row { ChoiceRow("Bar background", listOf(0 to "Flat, like Gboard", 1 to "Glass", 2 to "Solid", 3 to "Theme tint", 4 to "Outline", 5 to "Colour fade"), p.barStyle, reset = p.resetFor("barStyle")) { p.barStyle = it } }
        row { SliderRow("Middle icon size", p.barIconSize, 60..160, "The buttons between the ends; their backgrounds grow with them", reset = p.resetFor("barIconSize")) { p.barIconSize = it } }
        row { SliderRow("Side icon size", p.barSideSize, 60..160, "The grid and the microphone at the ends", reset = p.resetFor("barSideSize")) { p.barSideSize = it } }
        row { SliderRow("Bar padding", p.barPad, 0..16, "Keeps the buttons and their circles clear of the bar background's edge", " dp", reset = p.resetFor("barPad")) { p.barPad = it } }
        row { ChoiceRow("Icon backgrounds", listOf(0 to "None", 1 to "Corners", 3 to "Centre", 2 to "All"), p.barButtons, "Corners: the grid and microphone; centre: the buttons between them", reset = p.resetFor("barButtons")) { p.barButtons = it } }
        val styles = listOf(0 to "Glass", 1 to "Colour", 5 to "Gradient", 4 to "Tinted", 7 to "Neon", 6 to "Frosted white", 8 to "Like the keys", 2 to "Outline", 3 to "Soft")
        if (p.barButtons == 1 || p.barButtons == 2) row { ChoiceRow("Corner buttons", styles, p.barFill, "The grid and the microphone", reset = p.resetFor("barFill")) { p.barFill = it } }
        if (p.barButtons == 2 || p.barButtons == 3) row { ChoiceRow("Centre buttons", styles, p.barFillCentre, "The buttons between them", reset = p.resetFor("barFillCentre")) { p.barFillCentre = it } }
        if (p.barButtons != 0) row { SliderRow("Circle size", p.barRing, 40..140, "The round backgrounds only: the icons keep their own size", "%", reset = p.resetFor("barRing")) { p.barRing = it } }
        if (p.barButtons != 0) row { SliderRow("Circle line", p.barRingLine, 30..300, "How thick the outline, neon and frosted circles are", "%", reset = p.resetFor("barRingLine")) { p.barRingLine = it } }
        row { Text("On the keyboard: hold a button in the bar to take it off, hold a tool in the grid to put it in the bar.", Modifier.padding(horizontal = 18.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        row { SwitchRow(null, "Grid button", "At the left end; all tools are also in Settings", p.barGrid, reset = p.resetFor("barGrid")) { p.barGrid = it } }
        row { SwitchRow(null, "Microphone button", "At the right end", p.barMic, reset = p.resetFor("barMic")) { p.barMic = it } }
        row { ToolsRow(p) }
    }
}

@Composable
private fun FeelPage(p: Prefs) {
    Group("When you type") {
        row { SliderRow("Vibration", p.vibrate, reset = p.resetFor("vibrate")) { p.vibrate = it } }
        row { SliderRow("Sound", p.sound, reset = p.resetFor("sound")) { p.sound = it } }
    }
}

@Composable
private fun ClipboardPage(p: Prefs, askShots: Boolean = false) {
    val c = LocalContext.current
    var allowed by remember { mutableStateOf(Shots.allowed(c)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = Shots.allowed(c)
        if (!allowed) Toast.makeText(c, "Not allowed: screenshots will not show", Toast.LENGTH_SHORT).show()
    }
    // Opened from the keyboard's Allow button
    LaunchedEffect(askShots) { if (askShots && !allowed) ask.launch(Shots.permissions()) }
    Group("Clipboard") {
        row { SwitchRow(Icons.Rounded.ContentPaste, "Keep what I copy", "Texts and pictures, on this phone. What password apps mark as secret is skipped.", p.clipboard, reset = p.resetFor("clipboard")) { p.clipboard = it } }
        if (p.clipboard) row { ChoiceRow("Delete after", listOf(1 to "1 hour", 24 to "1 day", 168 to "1 week", 0 to "Never"), p.clipHours, "Pinned texts stay", reset = p.resetFor("clipHours")) { p.clipHours = it } }
        if (p.clipboard) row {
            SwitchRow(Icons.Rounded.Screenshot, "Show recent screenshots", if (p.clipShots && !allowed) "Tap Allow so the keyboard can see them" else "In the clipboard, ready to send with one tap", p.clipShots, reset = p.resetFor("clipShots")) {
                p.clipShots = it
                if (it && !allowed) ask.launch(Shots.permissions())
            }
        }
        if (p.clipboard && p.clipShots && !allowed) row { LinkRow(Icons.Rounded.Lock, "Allow access to screenshots", "Only read to show them in the keyboard") { ask.launch(Shots.permissions()) } }
        row { SwitchRow(Icons.Rounded.ContentPasteGo, "Copied text and codes in the bar", "What you just copy shows above the keys for a minute and a half. A code from a message (OTP) shows on its own.", p.clipChip, reset = p.resetFor("clipChip")) { p.clipChip = it } }
        row { LinkRow(Icons.Rounded.DeleteSweep, "Clear now", "Pinned texts stay") { com.glasskeyboard.app.data.ClipStore.get(c).clear(); Shots.dismiss(c); Toast.makeText(c, "Cleared", Toast.LENGTH_SHORT).show() } }
    }
}

@Composable
private fun StickersPage(add: String?, added: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var n by remember { mutableIntStateOf(0) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        scope.launch {
            val ok = withContext(Dispatchers.IO) { StickerStore.add(c, uris) }
            if (uris.isNotEmpty()) Toast.makeText(c, if (ok == uris.size) "$ok added" else "$ok of ${uris.size} added (12 MB is the limit)", Toast.LENGTH_SHORT).show()
            n++
        }
        added()
    }
    val gif = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.SingleMimeType("image/gif"))
    val any = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    LaunchedEffect(add) { if (add != null) pick.launch(if (add == "add_gif") gif else any) }
    val counts = remember(n) { StickerStore.list(c, false).size to StickerStore.list(c, true).size }
    Text("Your own pictures and GIFs, sent from the keyboard with one tap. Hold one in the keyboard to delete it.", Modifier.padding(horizontal = 22.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    Group(null) {
        row { LinkRow(Icons.Rounded.EmojiEmotions, "Add stickers", null, "${counts.first}") { pick.launch(any) } }
        row { LinkRow(Icons.Rounded.Gif, "Add GIFs", null, "${counts.second}") { pick.launch(gif) } }
    }
}

/** Every setting whose name, explanation or page has all the words typed. */
@Composable
private fun SearchResults(q: String, p: Prefs, edit: Prefs, look: String?, go: (String) -> Unit) {
    val words = q.lowercase().split(' ').filter { it.isNotBlank() }
    val found = remember(q) {
        SEARCH.filter { f -> val all = "${f.title} ${f.hint} ${f.group} ${f.more} ${TITLES[f.page]}".lowercase(); words.all { it in all } }
            // Settings with the words in their own name come first
            .sortedByDescending { f -> words.count { it in f.title.lowercase() } }.take(30)
    }
    if (found.isEmpty()) { Text("Nothing found for \"$q\"", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    Text("Change a setting right here, or tap its name to go to it", Modifier.padding(start = 30.dp, end = 30.dp, top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    Group(if (found.size == 1) "1 setting found" else "${found.size} settings found") {
        for (f in found) row {
            androidx.compose.runtime.key(f.page, f.group, f.title) {
                val jump = { Jump.to(f.title, f.group); go(f.page) }
                // The look pages change the light or the dark look, like when they are open
                val own = f.page in WITH_PREVIEW
                val path = listOfNotNull(TITLES[f.page], f.group.takeIf { it.isNotEmpty() && it != f.title }, look.takeIf { own }).joinToString(" › ")
                val control = f.control
                if (control == null) androidx.compose.runtime.CompositionLocalProvider(LocalJump provides jump) { LinkRow(null, f.title.substringBefore('|'), path, onClick = jump) }
                else Column {
                    Row(Modifier.fillMaxWidth().clickable(onClick = jump).padding(start = 18.dp, end = 14.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        // A choice without a name of its own goes by its group's
                        Text(if (f.title == f.group) "${f.title}  ·  $path" else path, Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Go to it", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    androidx.compose.runtime.CompositionLocalProvider(LocalJump provides jump) { control(if (own) edit else p) }
                }
            }
        }
    }
}

/** When a new version is out: a pop-up with its news, then the download's progress, then Install. Once per version per opening. */
@Composable
private fun UpdatePopup(u: Updater, allowed: Boolean) {
    val s by u.state.collectAsState()
    var closed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val r = when (val x = s) { is UpdateState.Available -> x.release; is UpdateState.Downloading -> x.release; is UpdateState.Downloaded -> x.release; else -> null } ?: return
    if (!allowed || closed == r.version) return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { closed = r.version },
        icon = { Icon(Icons.Rounded.SystemUpdate, null) },
        title = { Text("Version ${r.version} is out") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(r.notes.trim().replace("**", "").lines().take(8).joinToString("\n"), Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodyMedium)
                when (val x = s) {
                    is UpdateState.Downloading -> {
                        WavyProgress(if (x.total > 0) x.progress else null)
                        Text(if (x.total > 0) "${(x.progress * 100).toInt()}% of ${"%.1f".format(x.total / 1_048_576f)} MB" else "Starting...", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    is UpdateState.Downloaded -> Text(x.note ?: "Downloaded. Tap Install to update.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (val x = s) {
                is UpdateState.Available -> Button({ u.download(x.release) }) { Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Download") }
                is UpdateState.Downloaded -> Button({ u.install(x.release) }) { Icon(Icons.Rounded.InstallMobile, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Install") }
                else -> Unit
            }
        },
        dismissButton = {
            if (s is UpdateState.Downloading) androidx.compose.material3.OutlinedButton({ u.cancel() }) { Text("Cancel") }
            else TextButton({ closed = r.version }) { Text("Later") }
        },
    )
}

@Composable
private fun UpdatesPage(p: Prefs, u: Updater) {
    val c = LocalContext.current
    val s by u.state.collectAsState()
    val wifi by u.autoWifi.collectAsState()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val r = when (val x = s) { is UpdateState.Available -> x.release; is UpdateState.Downloading -> x.release; is UpdateState.Downloaded -> x.release; is UpdateState.Installing -> x.release; is UpdateState.Error -> x.release; else -> null }
    Group("Glass Keyboard ${BuildConfig.VERSION_NAME}") {
        row {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    when (val x = s) {
                        UpdateState.Idle -> "Look for a new version on GitHub."
                        UpdateState.Checking -> "Looking..."
                        UpdateState.UpToDate -> "You have the newest version."
                        is UpdateState.Available -> "Version ${x.release.version} is out."
                        is UpdateState.Downloading -> "Downloading ${x.release.version}: ${(x.progress * 100).toInt()}%"
                        is UpdateState.Downloaded -> x.note ?: "Version ${x.release.version} is ready to install."
                        is UpdateState.Installing -> "Installing ${x.release.version}..."
                        is UpdateState.Error -> x.message
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
                (s as? UpdateState.Downloading)?.let { WavyProgress(if (it.total > 0) it.progress else null) }
                if (r != null && r.notes.isNotBlank()) Text(r.notes.trim().replace("**", ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (val x = s) {
                    is UpdateState.Available -> Button({ u.download(x.release) }, Modifier.fillMaxWidth().height(52.dp)) { Icon(Icons.Rounded.Download, null); Spacer(Modifier.width(8.dp)); Text("Download") }
                    is UpdateState.Downloading -> androidx.compose.material3.OutlinedButton({ u.cancel() }, Modifier.fillMaxWidth().height(52.dp)) { Text("Cancel") }
                    is UpdateState.Downloaded -> Button({ u.install(x.release) }, Modifier.fillMaxWidth().height(52.dp)) { Icon(Icons.Rounded.InstallMobile, null); Spacer(Modifier.width(8.dp)); Text("Install") }
                    UpdateState.Checking -> WavyProgress(null)
                    is UpdateState.Installing -> Unit
                    else -> androidx.compose.material3.FilledTonalButton({ u.check() }, Modifier.fillMaxWidth().height(52.dp)) { Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Check now") }
                }
            }
        }
        row {
            SwitchRow(null, "Check by itself", "A few times a day, with a notification", p.autoUpdate, reset = p.resetFor("autoUpdate")) {
                p.autoUpdate = it
                UpdateJob.schedule(c)
                if (it && Build.VERSION.SDK_INT >= 33 && !UpdateJob.canNotify(c)) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        row { SwitchRow(null, "Download on Wi-Fi", "You still tap Install", wifi) { u.setAutoWifi(it) } }
    }
}

@Composable
private fun AboutPage() {
    val c = LocalContext.current
    fun web(u: String) = runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }
    Group("Privacy") {
        row {
            Text(
                "What you type, copy and teach the keyboard stays in this app's private folder on this phone. The internet is used for one thing: asking GitHub if there is a new version. There are no ads and no tracking.",
                Modifier.padding(18.dp), style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    Group("Made with") {
        row {
            Text(
                "Words: Android Open Source Project dictionaries (Apache 2.0), FrequencyWords by Hermit Dave (CC BY-SA 4.0), Tatoeba sentences (CC BY 2.0).\n\n" +
                    "Icons: Material Symbols by Google (Apache 2.0), Phosphor (MIT).\n\nEmoji names: Unicode CLDR.",
                Modifier.padding(18.dp), style = MaterialTheme.typography.bodyMedium,
            )
        }
        row { LinkRow(Icons.Rounded.Code, "Project page") { web("https://github.com/${Updater.REPO}") } }
    }
}

/** Keyboard heights in steps, from extra short to extra tall. */
private val HEIGHTS = listOf(80 to "Extra short", 88 to "Short", 96 to "Mid-short", 104 to "Normal", 112 to "Mid-tall", 120 to "Tall", 130 to "Extra tall")

/** The phone's own font families. */
private val FONTS = listOf(
    "sans-serif-medium" to "Medium", "sans-serif" to "Regular", "sans-serif-light" to "Light", "sans-serif-thin" to "Thin", "sans-serif-black" to "Heavy",
    "sans-serif-condensed" to "Narrow", "sans-serif-condensed-light" to "Narrow light", "sans-serif-smallcaps" to "Small caps", "serif" to "Serif",
    "monospace" to "Mono", "serif-monospace" to "Typewriter", "casual" to "Casual", "cursive" to "Handwriting",
)

/** Lets the user pick a .ttf or .otf file, keeps a copy and switches to it. */
@Composable
private fun fontPicker(p: Prefs): () -> Unit {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val tmp = File(p.fontFile.path + ".new")
                    tmp.parentFile?.mkdirs()
                    c.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                    // Only keep files Android can read as a font
                    android.graphics.Typeface.Builder(tmp).build() ?: error("not a font")
                    tmp.renameTo(p.fontFile)
                }.getOrDefault(false)
            }
            if (ok) { p.font = "own"; p.touch() } else Toast.makeText(c, "Could not open that font", Toast.LENGTH_SHORT).show()
        }
    }
    return { pick.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream")) }
}

/** Picks the buttons of the keyboard's top bar, in the order tapped, at most five. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolsRow(p: Prefs) {
    val c = LocalContext.current
    val chosen = p.tools.split(",").filter { it in com.glasskeyboard.app.keyboard.Toolbar.icons }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Text("Buttons between the grid and the microphone", style = MaterialTheme.typography.bodyLarge)
        Text("${chosen.size} of ${com.glasskeyboard.app.keyboard.Toolbar.MAX} chosen. Tap a chosen one to take it off; none at all is fine too.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        FlowRow(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            for ((id, icon) in com.glasskeyboard.app.keyboard.Toolbar.icons) {
                val on = id in chosen
                Row(
                    Modifier.clip(RoundedCornerShape(18.dp)).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable {
                            when {
                                on -> p.tools = (chosen - id).joinToString(",")
                                chosen.size >= com.glasskeyboard.app.keyboard.Toolbar.MAX -> Toast.makeText(c, "Five at most: take one off first", Toast.LENGTH_SHORT).show()
                                else -> p.tools = (chosen + id).joinToString(",")
                            }
                        }.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PackIconImage(p.icons, icon, 18)
                    Text(com.glasskeyboard.app.keyboard.Toolbar.names[id] ?: id, Modifier.padding(start = 6.dp), color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** Saved theme packs: light and dark looks together. Tap one to use it; share it as a file; import one. */
@Composable
private fun PackList(p: Prefs) {
    val c = LocalContext.current
    var changed by remember { mutableIntStateOf(0) }
    val packs = remember(changed) { Packs.list(c) }
    var sending by remember { mutableStateOf<Packs.Pack?>(null) }
    var naming by remember { mutableStateOf<Packs.Pack?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val pk = sending ?: return@rememberLauncherForActivityResult
        if (uri != null) runCatching { c.contentResolver.openOutputStream(uri)!!.use { it.write(pk.file.readBytes()) } }
            .onSuccess { Toast.makeText(c, "Exported", Toast.LENGTH_SHORT).show() }.onFailure { Toast.makeText(c, "Could not save the file", Toast.LENGTH_SHORT).show() }
        sending = null
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pack = runCatching { c.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull()?.let { Packs.parse(it) }
        if (pack == null) { Toast.makeText(c, "That is not a Glass Keyboard theme pack", Toast.LENGTH_SHORT).show(); return@rememberLauncherForActivityResult }
        val saved = Packs.save(c, pack)
        p.applyPack(pack); changed++
        Toast.makeText(c, "${saved.name} is in use", Toast.LENGTH_SHORT).show()
    }
    var showing by remember { mutableStateOf<Pair<String, org.json.JSONObject>?>(null) }
    Column {
        showing?.let { (name, pack) -> PackPreview(name, pack, { showing = null }) { p.applyPack(pack); showing = null; Toast.makeText(c, "$name is in use: its light look in light mode, its dark look in dark mode", Toast.LENGTH_SHORT).show() } }
        naming?.let { pk ->
            var text by remember(pk) { mutableStateOf(pk.name) }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { naming = null },
                title = { Text("Rename theme pack") },
                text = { OutlinedTextField(text, { text = it.take(40) }, singleLine = true, label = { Text("Name") }) },
                confirmButton = { androidx.compose.material3.TextButton({ if (Packs.rename(pk, text)) changed++; naming = null }, enabled = text.isNotBlank()) { Text("Save") } },
                dismissButton = { androidx.compose.material3.TextButton({ naming = null }) { Text("Cancel") } },
            )
        }
        LinkRow(Icons.Rounded.Save, "Save as a theme pack", "Your light and dark looks together. Pictures and your own font stay on this phone.") {
            val saved = Packs.save(c, p.packJson(Packs.nextName(c))); changed++
            Toast.makeText(c, "Saved as ${saved.name}", Toast.LENGTH_SHORT).show()
        }
        LinkRow(Icons.Rounded.FileOpen, "Import a theme pack", "A .json file exported from Glass Keyboard") { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
        for ((name, pack) in Packs.builtIn()) Row(
            Modifier.fillMaxWidth().clickable { showing = name to pack }
                .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.AutoAwesome, null, Modifier.padding(end = 14.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Text("Comes with the app. Tap to see it, then Apply", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        for (pk in packs) Row(
            Modifier.fillMaxWidth().clickable { Packs.read(pk)?.let { showing = pk.name to it } }
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Palette, null, Modifier.padding(end = 14.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(pk.name, style = MaterialTheme.typography.bodyLarge)
                Text("Tap to see it, then Apply", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            IconButton({ naming = pk }) { Icon(Icons.Rounded.Edit, "Rename ${pk.name}") }
            IconButton({ sending = pk; create.launch(pk.name + ".json") }) { Icon(Icons.Rounded.Share, "Export ${pk.name}") }
            IconButton({ Packs.delete(pk); changed++ }) { Icon(Icons.Rounded.Delete, "Delete ${pk.name}") }
        }
    }
}

/** Any icon of the chosen pack, for the space bar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IconChooser(p: Prefs) {
    val c = LocalContext.current
    val names = remember { PackIcons.names(c) }
    FlowRow(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (n in names) {
            val on = p.logo == "icon:$n"
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(13.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable(onClickLabel = n) { p.logo = "icon:$n" },
                Alignment.Center,
            ) { PackIconImage(p.icons, n, 24) }
        }
    }
}

/** Laid out at full size, then drawn smaller as a whole: everything in it keeps its proportions. */
private fun Modifier.shrunk(by: Float) = layout { inner, room ->
    val full = inner.measure(room.copy(minWidth = 0, minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
    layout((full.width * by).toInt(), (full.height * by).toInt()) {
        full.placeWithLayer(0, 0) { scaleX = by; scaleY = by; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
    }
}

/** Picks an icon of an installed launcher icon pack for the space bar. */
@Composable
private fun LauncherIconDialog(p: Prefs, close: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var packs by remember { mutableStateOf<List<LauncherIcons.Pack>?>(null) }
    var pack by remember { mutableStateOf<LauncherIcons.Pack?>(null) }
    var names by remember { mutableStateOf<List<String>?>(null) }
    var find by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { val l = withContext(Dispatchers.IO) { LauncherIcons.packs(c) }; packs = l; pack = l.firstOrNull() }
    LaunchedEffect(pack) { names = null; pack?.let { k -> names = withContext(Dispatchers.IO) { LauncherIcons.names(c, k.id) } } }
    val shown = remember(names, find) { val q = find.trim().replace(' ', '_'); names.orEmpty().filter { q.isEmpty() || it.contains(q, true) } }
    androidx.compose.material3.AlertDialog(close, confirmButton = { androidx.compose.material3.TextButton(close) { Text("Close") } }, title = { Text("Launcher icon packs") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val all = packs
            if (all == null) Text("Looking for icon packs…")
            else if (all.isEmpty()) Text("No icon pack found. Install one made for launchers like Nova from the Play Store, then come back here.")
            else {
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(all.size) { i -> androidx.compose.material3.FilterChip(all[i].id == pack?.id, { pack = all[i] }, { Text(all[i].name) }) }
                }
                SearchField(find, "Search icons") { find = it }
                if (names == null) Text("Loading…") else if (shown.isEmpty()) Text("No icons found")
                val k = pack
                if (k != null) androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Adaptive(56.dp), Modifier.fillMaxWidth().height(340.dp)) {
                    items(shown.size, key = { k.id + "/" + shown[it] }) { i ->
                        val name = shown[i]
                        var b by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
                        LaunchedEffect(Unit) { b = withContext(Dispatchers.IO) { LauncherIcons.picture(c, k.id, name, 112) } }
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = name) {
                            scope.launch {
                                if (withContext(Dispatchers.IO) { LauncherIcons.save(c, k.id, name, p.logoFile) }) { p.logoWhole = true; p.logo = "picture"; p.touch(); close() }
                                else Toast.makeText(c, "Could not open that icon", Toast.LENGTH_SHORT).show()
                            }
                        }, Alignment.Center) { b?.let { androidx.compose.foundation.Image(it.asImageBitmap(), name, Modifier.size(44.dp)) } }
                    }
                }
            }
        }
    })
}

/** The settings app's own colours, apart from the keyboard's. */
@Composable
private fun AppPage(p: Prefs) {
    Group("Colours") {
        row { ChoiceRow("App colours", listOf(0 to "Like the keyboard", 1 to "Monet (wallpaper)", 2 to "My colours"), p.appColors, if (android.os.Build.VERSION.SDK_INT < 31) "Monet needs Android 12" else null, reset = p.resetFor("appColors")) { p.appColors = it } }
        if (p.appColors == 2) {
            row { ColourRow("Accent in light mode", p.appAccentLight, false, reset = p.resetFor("appAccentLight")) { p.appAccentLight = it } }
            row { ColourRow("Accent in dark mode", p.appAccentDark, false, reset = p.resetFor("appAccentDark")) { p.appAccentDark = it } }
        }
    }
    Group("Dark mode") {
        row { SwitchRow(null, "Pitch black", "A fully black app in dark mode, best on OLED screens", p.appBlack, reset = p.resetFor("appBlack")) { p.appBlack = it } }
    }
}

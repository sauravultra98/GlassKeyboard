package com.glasskeyboard.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glasskeyboard.app.keyboard.Icons as PackIcons

val COLOURS = listOf(
    "Cherry" to 0xFFD23355, "Red" to 0xFFE53935, "Coral" to 0xFFFF6F61, "Orange" to 0xFFF4511E, "Amber" to 0xFFFFB300, "Gold" to 0xFFD4AF37, "Lime" to 0xFF7CB342,
    "Green" to 0xFF43A047, "Emerald" to 0xFF10B981, "Teal" to 0xFF00897B, "Cyan" to 0xFF00ACC1, "Blue" to 0xFF1E88E5, "Indigo" to 0xFF3D4FC4, "Violet" to 0xFF7C4DE0,
    "Purple" to 0xFF8E24AA, "Pink" to 0xFFD81B60, "Rose" to 0xFFE91E63, "Brown" to 0xFF6D4C41, "Slate" to 0xFF546E7A, "White" to 0xFFFFFFFF, "Black" to 0xFF111111,
).map { it.first to it.second.toInt() }

@Composable
fun GlassTheme(dark: Boolean, wallpaper: Boolean, seed: Int, black: Boolean, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var s = when {
        wallpaper && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        else -> remember(seed, dark) { com.materialkolor.dynamicColorScheme(seedColor = Color(seed), isDark = dark, isAmoled = false) }
    }
    // The chosen colour itself leads, not a softened tone of it: switches, sliders and buttons show it as picked
    if (!(wallpaper && Build.VERSION.SDK_INT >= 31)) {
        val lead = readableOn(seed, if (dark) s.surface.toArgb() else s.surface.toArgb(), dark)
        val on = if (androidx.core.graphics.ColorUtils.calculateContrast(android.graphics.Color.WHITE, lead) >= 3.0) Color.White else Color(0xFF16181A)
        s = s.copy(primary = Color(lead), onPrimary = on, surfaceTint = Color(lead))
    }
    if (dark && black) s = s.copy(
        background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0B0B0B),
        surfaceContainer = Color(0xFF111111), surfaceContainerHigh = Color(0xFF181818), surfaceContainerHighest = Color(0xFF202020),
    )
    MaterialTheme(colorScheme = s, content = content)
}

/** The colour, lightened or darkened until it stands out on [back]. */
private fun readableOn(c: Int, back: Int, dark: Boolean): Int {
    val h = FloatArray(3)
    androidx.core.graphics.ColorUtils.colorToHSL(c, h)
    repeat(20) {
        val now = androidx.core.graphics.ColorUtils.HSLToColor(h)
        if (androidx.core.graphics.ColorUtils.calculateContrast(now, back or 0xFF000000.toInt()) >= 3.0) return now
        h[2] = (h[2] + if (dark) .03f else -.03f).coerceIn(0f, 1f)
    }
    return androidx.core.graphics.ColorUtils.HSLToColor(h)
}

/** Rows that belong together, with the app's rounded ends. */
class GroupScope { val rows = ArrayList<@Composable () -> Unit>(); fun row(f: @Composable () -> Unit) { rows.add(f) } }

/** The setting picked in the search: its page scrolls to it and lights it up for a moment. */
object Jump {
    var title by mutableStateOf<String?>(null); private set
    var group = ""; private set
    /** The setting is not on its page just now (it depends on another one): its group is shown instead. */
    var toGroup by mutableStateOf(false)
    var found = false
    fun to(title: String, group: String) { found = false; toGroup = false; this.group = group; this.title = title }
    fun clear() { title = null; toGroup = false }
}

/** Inside the search results: what a tap on a setting does there (go to its place), instead of changing it. */
val LocalJump = compositionLocalOf<(() -> Unit)?> { null }
private val LocalGroup = compositionLocalOf { "" }

/** Scrolls here and lights up when this is the setting picked in the search. */
@Composable
private fun Modifier.spot(title: String?, isGroup: Boolean = false): Modifier {
    val asker = remember { BringIntoViewRequester() }
    val light = remember { androidx.compose.animation.core.Animatable(0f) }
    val size = remember { floatArrayOf(0f, 0f) }
    val inResults = LocalJump.current != null
    val group = LocalGroup.current
    val wanted = title != null && !inResults && Jump.title.let { t ->
        if (t == null) false
        else if (isGroup) title == Jump.group && (t == title || Jump.toGroup)
        else title in t.split('|') && (Jump.group == "" || Jump.group == group)
    }
    LaunchedEffect(wanted) {
        if (!wanted) { light.snapTo(0f); return@LaunchedEffect }
        Jump.found = true
        // After the page has slid in and the keyboard is gone
        kotlinx.coroutines.delay(420)
        // With some room above and below, so it does not end up at the very edge
        val room = size[0] * .35f
        asker.bringIntoView(androidx.compose.ui.geometry.Rect(0f, -room, size[0], size[1] + room))
        repeat(2) { light.animateTo(1f, androidx.compose.animation.core.tween(260)); light.animateTo(0f, androidx.compose.animation.core.tween(520)) }
        Jump.clear()
    }
    val c = MaterialTheme.colorScheme.primary
    return this.bringIntoViewRequester(asker).onSizeChanged { size[0] = it.width.toFloat(); size[1] = it.height.toFloat() }.drawBehind { if (light.value > 0f) drawRect(c, alpha = .3f * light.value) }
}

/** Where the line under a row starts: under its text, past the icon when it has one. */
private val LocalLine = compositionLocalOf<MutableState<Dp>?> { null }

@Composable
fun Group(title: String?, build: GroupScope.() -> Unit) {
    val rows = GroupScope().apply(build).rows
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = if (title == null) 10.dp else 22.dp)) {
        if (title != null) Text(title, Modifier.spot(title, true).padding(start = 14.dp, bottom = 12.dp), color = cs.onSurface, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        // One card with a soft bright rim, the rows in it parted by fine lines that start under the text
        val shape = RoundedCornerShape(30.dp)
        val rim = Brush.verticalGradient(listOf(cs.outline.copy(alpha = .55f), cs.outlineVariant.copy(alpha = .35f), cs.outline.copy(alpha = .45f)))
        Column(Modifier.fillMaxWidth().clip(shape).background(cs.surfaceContainer).border(1.6.dp, rim, shape).padding(vertical = 4.dp)) {
            val lines = remember(rows.size) { List(rows.size) { mutableStateOf(18.dp) } }
            rows.forEachIndexed { i, r ->
                if (i > 0) Box(Modifier.fillMaxWidth().padding(start = lines[i - 1].value, end = 22.dp).height(1.dp).background(cs.outlineVariant.copy(alpha = .6f)))
                CompositionLocalProvider(LocalLine provides lines[i], LocalGroup provides (title ?: "")) { Box(Modifier.fillMaxWidth()) { r() } }
            }
        }
    }
}

@Composable
fun IconCircle(icon: ImageVector) {
    // A round badge of the theme colour: a deep tint inside, a brighter ring, the icon in the colour itself
    val c = MaterialTheme.colorScheme.primary
    Box(Modifier.size(50.dp).clip(CircleShape).background(c.copy(alpha = .2f)).border(1.6.dp, c.copy(alpha = .38f), CircleShape), Alignment.Center) {
        Icon(icon, null, Modifier.size(24.dp), tint = c)
    }
}

@Composable
fun BaseRow(icon: ImageVector?, title: String, hint: String?, onClick: (() -> Unit)?, end: @Composable RowScope.() -> Unit) {
    val tap = LocalJump.current ?: onClick
    Row(
        Modifier.fillMaxWidth().spot(title).then(if (tap != null) Modifier.clickable(onClick = tap) else Modifier).heightIn(min = 72.dp).padding(start = if (icon != null) 22.dp else 18.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val line = LocalLine.current
        androidx.compose.runtime.SideEffect { line?.value = if (icon != null) 22.dp + 50.dp + 20.dp else 18.dp }
        if (icon != null) { IconCircle(icon); Spacer(Modifier.width(20.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Normal)
            if (!hint.isNullOrEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        end()
    }
}

@Composable
fun LinkRow(icon: ImageVector?, title: String, hint: String? = null, value: String? = null, onClick: () -> Unit) = BaseRow(icon, title, hint, onClick) {
    if (value != null) Text(value, Modifier.padding(start = 10.dp).widthIn(max = 140.dp), color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.padding(start = 6.dp).size(28.dp), tint = MaterialTheme.colorScheme.onSurface)
}

@Composable
fun SwitchRow(icon: ImageVector?, title: String, hint: String? = null, on: Boolean, reset: (() -> Unit)? = null, change: (Boolean) -> Unit) = BaseRow(icon, title, hint, { change(!on) }) {
    ResetButton(reset)
    Spacer(Modifier.width(10.dp))
    ModernSwitch(on, change)
}

/** A switch with a tick in its thumb when on, and a cross when off. */
@Composable
fun ModernSwitch(on: Boolean, change: (Boolean) -> Unit) {
    Switch(on, change, thumbContent = {
        Icon(if (on) Icons.Rounded.Check else Icons.Rounded.Close, null, Modifier.size(androidx.compose.material3.SwitchDefaults.IconSize))
    })
}

/** A progress bar that waves while it fills, like Android 16. [progress] null: still waiting to start. */
@Composable
fun WavyProgress(progress: Float?, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.secondaryContainer
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.LinearEasing)), label = "phase")
    val shown by androidx.compose.animation.core.animateFloatAsState(progress ?: .15f, label = "progress")
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val w = size.width; val h = size.height; val mid = h / 2
        val stroke = 4.dp.toPx()
        val end = w * shown.coerceIn(0f, 1f)
        val start = if (progress == null) w * phase * .85f else 0f
        val path = androidx.compose.ui.graphics.Path()
        val wave = 22.dp.toPx(); val amp = 3.dp.toPx()
        var x = start
        path.moveTo(x, mid)
        while (x < start + end) {
            x += 2f
            path.lineTo(minOf(x, w), mid + amp * kotlin.math.sin(((x / wave) - phase) * 2 * Math.PI).toFloat())
        }
        val gap = 6.dp.toPx()
        if (start + end + gap < w) drawLine(track, androidx.compose.ui.geometry.Offset(start + end + gap, mid), androidx.compose.ui.geometry.Offset(w, mid), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
        drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}

/** A round search box. */
@Composable
fun SearchField(text: String, hint: String, modifier: Modifier = Modifier, change: (String) -> Unit) {
    androidx.compose.material3.TextField(
        text, change, modifier.fillMaxWidth().heightIn(min = 56.dp),
        placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = { if (text.isNotEmpty()) IconButton({ change("") }) { Icon(Icons.Rounded.Close, "Clear") } },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        colors = androidx.compose.material3.TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    )
}

/** A slider with its value; saves while moving, so the preview follows. */
@Composable
fun SliderRow(title: String, value: Int, range: IntRange = 0..100, hint: String? = null, unit: String = "%", format: ((Int) -> String)? = null, reset: (() -> Unit)? = null, change: (Int) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
    fun step(d: Int) { val n = (v.toInt() + d).coerceIn(range.first, range.last); v = n.toFloat(); change(n) }
    val tap = LocalJump.current
    Column(Modifier.fillMaxWidth().spot(title).padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).then(if (tap != null) Modifier.clickable(onClick = tap) else Modifier)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (hint != null) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            ResetButton(reset)
            // The value in a small pill
            Text(
                format?.invoke(v.toInt()) ?: "${v.toInt()}$unit",
                Modifier.padding(start = 6.dp, end = 8.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 10.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.labelLarge,
            )
        }
        // − and + move one step at a time, for exact values
        Row(verticalAlignment = Alignment.CenterVertically) {
            Slider(v, { v = it; change(it.toInt()) }, Modifier.weight(1f), valueRange = range.first.toFloat()..range.last.toFloat())
            androidx.compose.material3.FilledTonalIconButton({ step(-1) }, Modifier.padding(start = 6.dp).size(34.dp)) { Icon(Icons.Rounded.Remove, "Less", Modifier.size(18.dp)) }
            androidx.compose.material3.FilledTonalIconButton({ step(1) }, Modifier.padding(start = 4.dp).size(34.dp)) { Icon(Icons.Rounded.Add, "More", Modifier.size(18.dp)) }
        }
    }
}

/** Shown when a setting is not at its default: puts the default back. */
@Composable
fun ResetButton(reset: (() -> Unit)?) {
    if (reset != null) IconButton(reset, Modifier.size(36.dp)) { Icon(Icons.Rounded.RestartAlt, "Reset to default", Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** Choices that wrap: the picked one is filled. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceRow(title: String?, options: List<Pair<T, String>>, value: T, hint: String? = null, reset: (() -> Unit)? = null, change: (T) -> Unit) {
    val tap = LocalJump.current
    Column(Modifier.fillMaxWidth().spot(title).padding(horizontal = 18.dp, vertical = 12.dp)) {
        if (title != null || reset != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title ?: "", Modifier.weight(1f).then(if (tap != null) Modifier.clickable(onClick = tap) else Modifier), style = MaterialTheme.typography.bodyLarge)
            ResetButton(reset)
        }
        if (hint != null) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        FlowRow(Modifier.padding(top = if (title != null) 9.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            for ((v, name) in options) {
                val on = v == value
                Text(
                    name,
                    Modifier.clip(RoundedCornerShape(18.dp)).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable(role = Role.RadioButton) { change(v) }.padding(horizontal = 15.dp, vertical = 8.dp),
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
fun Dot(colour: Int, on: Boolean, name: String, size: Int = 36, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Color(colour)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).clickable(onClickLabel = name, onClick = onClick),
        Alignment.Center,
    ) { if (on) Icon(Icons.Rounded.Check, name, tint = if (Color(colour).run { red * .3f + green * .59f + blue * .11f } > .6f) Color.Black else Color.White) }
}

/** A row that opens the colour picker. 0 means automatic when [auto] is set. */
@Composable
fun ColourRow(title: String, value: Int, auto: Boolean, hint: String? = null, reset: (() -> Unit)? = null, change: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    BaseRow(null, title, hint ?: if (auto && value == 0) "Automatic" else null, { open = true }) {
        ResetButton(reset)
        // In the search a tap on the row goes to its page: there the colour itself opens the picker
        val inResults = LocalJump.current != null
        if (value != 0 || inResults) Box(Modifier.size(if (inResults) 36.dp else 28.dp).clip(CircleShape).then(if (inResults) Modifier.clickable(onClickLabel = "Choose the colour") { open = true } else Modifier).background(if (value != 0) Color(value) else MaterialTheme.colorScheme.surfaceContainerHighest).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape), Alignment.Center) { if (value == 0) Text("Auto", style = MaterialTheme.typography.labelSmall) }
        else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) ColourDialog(title, value, auto, { open = false }) { change(it); open = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColourDialog(title: String, start: Int, auto: Boolean, close: () -> Unit, done: (Int) -> Unit) {
    val first = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(if (start == 0) 0xFFD23355.toInt() else start, it) } }
    var h by remember { mutableFloatStateOf(first[0]) }
    var s by remember { mutableFloatStateOf(first[1]) }
    var v by remember { mutableFloatStateOf(first[2]) }
    val colour = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
    var hex by remember { mutableStateOf<String?>(null) }
    fun set(c: Int) { val a = FloatArray(3); android.graphics.Color.colorToHSV(c, a); h = a[0]; s = a[1]; v = a[2]; hex = null }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = {
            Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    for ((n, c) in COLOURS) Dot(c, c == colour, n, 32) { set(c) }
                }
                Spacer(Modifier.size(6.dp))
                Text("Colour", style = MaterialTheme.typography.bodySmall)
                Slider(h, { h = it; hex = null }, valueRange = 0f..360f)
                Text("Strength", style = MaterialTheme.typography.bodySmall)
                Slider(s, { s = it; hex = null })
                Text("Brightness", style = MaterialTheme.typography.bodySmall)
                Slider(v, { v = it; hex = null })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color(colour)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    Spacer(Modifier.width(12.dp))
                    OutlinedTextField(hex ?: "%06X".format(colour and 0xFFFFFF), { t ->
                        val c = t.trim().removePrefix("#").take(6).uppercase()
                        hex = c
                        if (c.length == 6) c.toLongOrNull(16)?.let { val a = FloatArray(3); android.graphics.Color.colorToHSV((0xFF000000 or it).toInt(), a); h = a[0]; s = a[1]; v = a[2] }
                    }, prefix = { Text("#") }, singleLine = true)
                }
            }
        },
        confirmButton = { TextButton({ done(colour) }) { Text("Use") } },
        dismissButton = { if (auto) TextButton({ done(0) }) { Text("Automatic") } else TextButton(close) { Text("Cancel") } },
    )
}

/** An icon of one of the keyboard's packs. */
@Composable
fun PackIconImage(pack: String, name: String, size: Int = 24) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme.onSurface.toArgb()
    val px = (size * ctx.resources.displayMetrics.density).toInt()
    val b = remember(pack, name, c) {
        Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { PackIcons.draw(Canvas(it), ctx, pack, name, px / 2f, px / 2f, px.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }) }
    }
    androidx.compose.foundation.Image(b.asImageBitmap(), name, Modifier.size(size.dp))
}

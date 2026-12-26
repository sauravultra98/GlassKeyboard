package com.glasskeyboard.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.runtime.Composable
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
    if (dark && black) s = s.copy(
        background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0B0B0B),
        surfaceContainer = Color(0xFF111111), surfaceContainerHigh = Color(0xFF181818), surfaceContainerHighest = Color(0xFF202020),
    )
    MaterialTheme(colorScheme = s, content = content)
}

/** Rows that belong together, with the app's rounded ends. */
class GroupScope { val rows = ArrayList<@Composable () -> Unit>(); fun row(f: @Composable () -> Unit) { rows.add(f) } }

@Composable
fun Group(title: String?, build: GroupScope.() -> Unit) {
    val rows = GroupScope().apply(build).rows
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = if (title == null) 10.dp else 18.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (title != null) Text(title, Modifier.padding(start = 6.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        rows.forEachIndexed { i, r ->
            val a = if (i == 0) 22.dp else 6.dp
            val b = if (i == rows.size - 1) 22.dp else 6.dp
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(a, a, b, b)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) { r() }
        }
    }
}

@Composable
fun IconCircle(icon: ImageVector) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
fun BaseRow(icon: ImageVector?, title: String, hint: String?, onClick: (() -> Unit)?, end: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { IconCircle(icon); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!hint.isNullOrEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        end()
    }
}

@Composable
fun LinkRow(icon: ImageVector?, title: String, hint: String? = null, value: String? = null, onClick: () -> Unit) = BaseRow(icon, title, hint, onClick) {
    if (value != null) Text(value, Modifier.padding(start = 10.dp).widthIn(max = 140.dp), color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun SwitchRow(icon: ImageVector?, title: String, hint: String? = null, on: Boolean, reset: (() -> Unit)? = null, change: (Boolean) -> Unit) = BaseRow(icon, title, hint, { change(!on) }) {
    ResetButton(reset)
    Spacer(Modifier.width(10.dp))
    Switch(on, change)
}

/** A slider with its value; saves while moving, so the preview follows. */
@Composable
fun SliderRow(title: String, value: Int, range: IntRange = 0..100, hint: String? = null, unit: String = "%", format: ((Int) -> String)? = null, reset: (() -> Unit)? = null, change: (Int) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 11.dp, bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (hint != null) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            ResetButton(reset)
            Text(format?.invoke(v.toInt()) ?: "${v.toInt()}$unit", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        }
        Slider(v, { v = it; change(it.toInt()) }, valueRange = range.first.toFloat()..range.last.toFloat())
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        if (title != null || reset != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title ?: "", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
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
        if (value != 0) Box(Modifier.size(28.dp).clip(CircleShape).background(Color(value)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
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

package com.glasskeyboard.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import com.glasskeyboard.app.ui.GlassTheme
import com.glasskeyboard.app.ui.Group
import com.glasskeyboard.app.ui.LinkRow
import com.glasskeyboard.app.ui.SliderRow
import com.glasskeyboard.app.ui.SwitchRow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** A picture of the settings rows, to see how they look. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-night-420dpi", application = android.app.Application::class)
class SettingsLookTest {
    @Test fun settingsRows() {
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        a.setContent {
            GlassTheme(true, false, 0xFFE53950.toInt(), true) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Group("Backup & sync") {
                        row { LinkRow(Icons.Rounded.Backup, "Photo & video backup", "No folders · Wi-Fi only · up to date") {} }
                        row { LinkRow(Icons.Rounded.Sync, "File sync", "0 kept in sync") {} }
                    }
                    Group("App") {
                        row { LinkRow(Icons.Rounded.Palette, "Appearance", "Theme, colour, pure black") {} }
                        row { SwitchRow(Icons.Rounded.Info, "Glide typing", "Slide through the letters of a word", true) {} }
                        row { SwitchRow(null, "Number row", null, false) {} }
                        row { SliderRow("Trail thickness", 100, 40..200) {} }
                    }
                }
            }
        }
        repeat(4) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)) }
        val v = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = File(System.getProperty("shots")!!).apply { mkdirs() }
        File(dir, "settings_rows.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

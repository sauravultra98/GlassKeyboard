package com.glasskeyboard.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import com.glasskeyboard.app.data.Prefs
import com.glasskeyboard.app.ui.MainActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Pictures of the settings pages, to see how their rows look. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-night-420dpi", application = App::class)
class SettingsLookTest {
    private fun shot(page: String, name: String) {
        val c = org.robolectric.RuntimeEnvironment.getApplication() as App
        Prefs.get(c).autoUpdate = false
        val a = Robolectric.buildActivity(MainActivity::class.java, Intent(c, MainActivity::class.java).putExtra("page", page)).setup().get()
        repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300)) }
        val v: View = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = File(System.getProperty("shots")!!).apply { mkdirs() }
        File(dir, "settings_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun home() = shot("", "home")
    @Test fun space() = shot("space", "space")
    @Test fun typing() = shot("typing", "typing")
}

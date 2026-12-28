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
    @Config(qualifiers = "w412dp-h2000dp-night-420dpi")
    @Test fun spacePicture() {
        val p = Prefs.get(org.robolectric.RuntimeEnvironment.getApplication())
        val b = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        for (x in 0 until 800) for (y in 0 until 600) b.setPixel(x, y, android.graphics.Color.rgb(x * 255 / 800, y * 255 / 600, if ((x / 100 + y / 100) % 2 == 0) 200 else 60))
        p.spaceFile.parentFile?.mkdirs(); p.spaceFile.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        p.spaceFill = 3; p.spaceX = 200; p.spaceY = 800; p.spaceZoom = 150; p.spaceLogo = false
        shot("space", "space_picture")
    }
    @Config(qualifiers = "w412dp-h2600dp-night-420dpi")
    @Test fun keysPicture() {
        val p = Prefs.get(org.robolectric.RuntimeEnvironment.getApplication())
        val b = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        for (x in 0 until 800) for (y in 0 until 600) b.setPixel(x, y, android.graphics.Color.rgb(x * 200 / 800, y * 200 / 600, if ((x / 100 + y / 100) % 2 == 0) 200 else 60))
        p.keysFile.parentFile?.mkdirs(); p.keysFile.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        p.keysPic = 1; p.keysZoom = 150
        shot("keys", "keys_picture")
    }
    @Test fun typing() = shot("typing", "typing")
}

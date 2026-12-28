package com.glasskeyboard.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glasskeyboard.app.data.Prefs
import com.glasskeyboard.app.keyboard.KeyboardView
import com.glasskeyboard.app.keyboard.Look
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.roundToInt

@Composable
internal fun SpacePart(p: Prefs) = PicturePart(p.spaceFile, KeyboardView.spaceRatio, .3f, "Drag the frame to what the space bar should show, pinch to zoom", p.spaceX, p.spaceY, p.spaceZoom) { x, y, z -> p.spaceX = x; p.spaceY = y; p.spaceZoom = z }

@Composable
internal fun KeysPart(p: Prefs) = PicturePart(
    p.keysFile, if (p.keysPic == 2) KeyboardView.keyRatio else KeyboardView.keysRatio, if (p.keysPic == 2) .2f else .05f,
    if (p.keysPic == 2) "Drag the frame to what each key should show, pinch to zoom" else "Drag the frame to what the keys should show together, pinch to zoom", p.keysX, p.keysY, p.keysZoom,
) { x, y, z -> p.keysX = x; p.keysY = y; p.keysZoom = z }

/** The whole picture with a frame of the shape [ratio] (width by height): what is inside the frame is what shows. [sx] and [sy] go to 1000, [sz] is in %. */
@Composable
private fun PicturePart(file: File, ratio: Float, corner: Float, hint: String, sx: Int, sy: Int, sz: Int, change: (Int, Int, Int) -> Unit) {
    val stamp = file.lastModified()
    val b = remember(file.path, stamp) { Look.decode(file, 900) } ?: return
    val save by rememberUpdatedState(change)
    val image = remember(b) { b.asImageBitmap() }
    var x by remember { mutableFloatStateOf(sx / 1000f) }
    var y by remember { mutableFloatStateOf(sy / 1000f) }
    var zoom by remember { mutableFloatStateOf(sz / 100f) }
    // Changed elsewhere: the zoom slider, a new picture, a reset
    LaunchedEffect(sx, sy, sz) { x = sx / 1000f; y = sy / 1000f; zoom = sz / 100f }
    // The keyboard follows when the finger rests: it reads the picture anew each time
    LaunchedEffect(x, y, zoom) {
        delay(120)
        save((x * 1000).roundToInt(), (y * 1000).roundToInt(), (zoom * 100).roundToInt())
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Part of the picture", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge)
        Text(hint, Modifier.fillMaxWidth().padding(bottom = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        BoxWithConstraints(Modifier.fillMaxWidth(), Alignment.Center) {
            val s = minOf(maxWidth.value / b.width, 260f / b.height)
            /** The size of the frame on a picture shown [w] by [h]. */
            fun frame(w: Float, h: Float, z: Float): Size {
                return (if (w / h > ratio) Size(h * ratio, h) else Size(w, w / ratio)) / z
            }
            Canvas(
                Modifier.size((b.width * s).dp, (b.height * s).dp).clip(RoundedCornerShape(10.dp))
                    .semantics { contentDescription = "Your picture, with a frame around the part that shows" }
                    .pointerInput(b, ratio) {
                        detectTransformGestures { _, pan, pinch, _ ->
                            zoom = (zoom * pinch).coerceIn(1f, 4f)
                            val f = frame(size.width.toFloat(), size.height.toFloat(), zoom)
                            val roomX = size.width - f.width; val roomY = size.height - f.height
                            if (roomX > 1f) x = (x + pan.x / roomX).coerceIn(0f, 1f)
                            if (roomY > 1f) y = (y + pan.y / roomY).coerceIn(0f, 1f)
                        }
                    },
            ) {
                drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                val f = frame(size.width, size.height, zoom)
                val r = Rect(Offset((size.width - f.width) * x, (size.height - f.height) * y), f)
                val round = CornerRadius(f.height * corner)
                val path = Path().apply { addRoundRect(RoundRect(r, round)) }
                clipPath(path, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = .55f)) }
                drawPath(path, Color.Black.copy(alpha = .5f), style = Stroke(4.dp.toPx()))
                drawPath(path, Color.White, style = Stroke(2.dp.toPx()))
            }
        }
    }
}

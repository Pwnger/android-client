package com.pwnall.pwnger

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.createBitmap
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** The longer side of a photo while it is being edited: something has to be left after a crop. */
private const val EDITED = 3072

/** The core makes photos no bigger than this. */
private const val SENT = 2048

/** The smallest part of a side that a crop leaves. */
private const val LEAST = 0.1f

private val WHOLE = Rect(0f, 0f, 1f, 1f)

/** Turned the way the camera was held, without anything else that lies in the file. */
fun openPhoto(files: ContentResolver, uri: Uri): Bitmap = shrunk(ImageDecoder.createSource(files, uri.theirs()), EDITED)

fun openPhoto(file: ByteArray): Bitmap = shrunk(ImageDecoder.createSource(ByteBuffer.wrap(file)), EDITED)

/** The colour for a place on the two strips: which one, and how far from white (0) to black (1). */
fun shade(hue: Float, depth: Float) = Color.hsv(hue * 360, (depth * 2).coerceAtMost(1f), (2 - depth * 2).coerceAtMost(1f))

/** A line drawn with a finger. `width` is a share of the shorter side of the photo. */
class Line(val color: Color, val width: Float, start: Offset) {
    val points = mutableStateListOf(start)
}

/** What the person does to a photo before sending. All places are shares of the photo as it is turned now. */
class Sketch(photo: Bitmap) {
    private val photo = photo.asImageBitmap()

    /** Quarter turns clockwise. */
    private var turns by mutableIntStateOf(0)
    var crop by mutableStateOf(WHOLE)
        private set
    val lines = mutableStateListOf<Line>()

    val touched get() = turns != 0 || crop != WHOLE || lines.isNotEmpty()

    /** The size of the whole photo in points, as it is turned now. */
    val size get() = Size(photo.width.toFloat(), photo.height.toFloat()).let { if (turns % 2 == 0) it else Size(it.height, it.width) }

    /** Everything drawn turns together with the photo. */
    fun turn() {
        fun Offset.turned() = Offset(1 - y, x)
        turns = (turns + 1) % 4
        crop = Rect(crop.bottomLeft.turned(), crop.topRight.turned())
        for (line in lines) line.points.indices.forEach { line.points[it] = line.points[it].turned() }
    }

    /** Moves one corner of the crop. */
    fun pull(left: Boolean, top: Boolean, by: Offset) {
        val c = crop
        crop = Rect(
            if (left) (c.left + by.x).coerceIn(0f, (c.right - LEAST).coerceAtLeast(0f)) else c.left,
            if (top) (c.top + by.y).coerceIn(0f, (c.bottom - LEAST).coerceAtLeast(0f)) else c.top,
            if (left) c.right else (c.right + by.x).coerceIn((c.left + LEAST).coerceAtMost(1f), 1f),
            if (top) c.bottom else (c.bottom + by.y).coerceIn((c.top + LEAST).coerceAtMost(1f), 1f),
        )
    }

    fun shift(by: Offset) {
        // Rounding may leave a side a hair outside the photo.
        crop = crop.translate(by.x.coerceIn(minOf(-crop.left, 0f), maxOf(1 - crop.right, 0f)), by.y.coerceIn(minOf(-crop.top, 0f), maxOf(1 - crop.bottom, 0f)))
    }

    fun uncrop() {
        crop = WHOLE
    }

    /** Draws this part of the photo over the whole canvas. */
    fun paint(on: DrawScope, part: Rect) = with(on) {
        // What is transparent would turn black in a JPEG, and it is seen here as it will be there.
        drawRect(Color.White)
        val (w, h) = size.width / part.width to size.height / part.height
        translate(-part.left * w, -part.top * h) {
            val (x, y) = listOf(0f to 0f, w to 0f, w to h, 0f to h)[turns]
            val side = if (turns % 2 == 0) IntSize(w.roundToInt(), h.roundToInt()) else IntSize(h.roundToInt(), w.roundToInt())
            withTransform({
                translate(x, y)
                rotate(90f * turns, Offset.Zero)
            }) { drawImage(photo, dstSize = side, filterQuality = FilterQuality.High) }
            for (line in lines) draw(line, w, h)
        }
    }

    private fun DrawScope.draw(line: Line, w: Float, h: Float) {
        val all = line.points.map { Offset(it.x * w, it.y * h) }
        val pen = line.width * minOf(w, h)
        if (all.size == 1) return drawCircle(line.color, pen / 2, all[0])
        val path = Path().apply {
            moveTo(all[0].x, all[0].y)
            // Curves through the middles: a finger gives few points when it moves fast.
            for (i in 1 until all.size) ((all[i - 1] + all[i]) / 2f).let { quadraticTo(all[i - 1].x, all[i - 1].y, it.x, it.y) }
            lineTo(all.last().x, all.last().y)
        }
        drawPath(path, line.color, style = Stroke(pen, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    /** What will be sent. */
    fun render(): Bitmap {
        val full = Size(size.width * crop.width, size.height * crop.height)
        val scale = (SENT / full.maxDimension).coerceAtMost(1f)
        val out = createBitmap((full.width * scale).roundToInt().coerceAtLeast(1), (full.height * scale).roundToInt().coerceAtLeast(1))
        val canvas = Canvas(out.asImageBitmap())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, canvas, Size(out.width.toFloat(), out.height.toFloat())) { paint(this, crop) }
        return out
    }
}

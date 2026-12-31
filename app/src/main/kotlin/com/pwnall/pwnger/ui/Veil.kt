package com.pwnall.pwnger.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.pwnall.pwnger.core
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import uniffi.msgr.Mark

/** The side of the piece of sand that is laid out like tiles, in grains. */
private const val TILE = 96

/** Where each of the three layers of sand goes, in grains a second. */
private val WINDS = listOf(9f to 4f, -7f to 6f, 3f to -8f)

/** White: the colour comes from the text around. */
private val sand by lazy {
    WINDS.indices.map { seed ->
        val random = Random(seed)
        val grains = IntArray(TILE * TILE) { if (random.nextInt(11) == 0) Color.White.copy(alpha = 0.43f + random.nextFloat() * 0.57f).toArgb() else 0 }
        ShaderBrush(ImageShader(Bitmap.createBitmap(grains, TILE, TILE, Bitmap.Config.ARGB_8888).asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
}

/** Where the marked words stand, line by line: a mark over several lines would take in their empty ends too. */
fun TextLayoutResult.places(m: Mark): List<Path> = (getLineForOffset(m.start)..getLineForOffset(m.end - 1)).mapNotNull { line ->
    val (from, to) = maxOf(m.start, getLineStart(line)) to minOf(m.end, getLineEnd(line, visibleEnd = true))
    if (from < to) getPathForRange(from, to) else null
}

/** Hidden words take their places as usual, so nothing moves when they are uncovered. Until then sand drifts there. */
@Composable
fun Modifier.veiled(hidden: List<Mark>, covered: Boolean, laid: () -> TextLayoutResult?): Modifier {
    if (hidden.isEmpty()) return this
    val core = core
    val color = LocalContentColor.current
    val cover = remember { Animatable(if (covered) 1f else 0f) }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(covered) { cover.animateTo(if (covered) 1f else 0f, tween(420)) }
    LaunchedEffect(covered) {
        // Slower than the screen: sand needs no more, and the battery lives longer. Without animations it lies still.
        if (ValueAnimator.areAnimatorsEnabled()) core.visible.collectLatest { here ->
            while (here && cover.value > 0f) {
                delay(40)
                time += 0.04f
            }
        }
    }
    val found = remember(hidden) { arrayOfNulls<Pair<TextLayoutResult, Path>>(1) }
    // Cut out of the picture, not painted over: an emoji has colours of its own.
    return graphicsLayer { compositingStrategy = if (cover.value > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent {
        drawContent()
        val now = cover.value
        val text = laid()
        if (now <= 0f || text == null) return@drawWithContent
        val place = found[0]?.takeIf { it.first === text }?.second
            ?: Path().apply { for (m in hidden) for (line in text.places(m)) addPath(line) }.also { found[0] = text to it }
        drawPath(place, Color.Black, now, blendMode = BlendMode.DstOut)
        // Slanted letters lean out of their places.
        drawPath(place, Color.Black, now, Stroke(2.dp.toPx()), blendMode = BlendMode.DstOut)
        val grain = 1.dp.toPx()
        // Blown away faster and faster while the words come out.
        val blown = 40 * (1 - now) * (1 - now)
        clipPath(place) {
            sand.forEachIndexed { n, layer ->
                val (dx, dy) = WINDS[n]
                fun at(speed: Float) = (speed * time + speed.sign * blown) % TILE
                withTransform({
                    scale(grain, grain, Offset.Zero)
                    translate(at(dx), at(dy))
                }) {
                    val whole = Size(size.width / grain + 2 * TILE, size.height / grain + 2 * TILE)
                    drawRect(layer, Offset(-TILE.toFloat(), -TILE.toFloat()), whole, now * (0.7f + 0.3f * sin(time * 1.7f + n * 2.1f)), colorFilter = ColorFilter.tint(color))
                }
            }
        }
    }
}

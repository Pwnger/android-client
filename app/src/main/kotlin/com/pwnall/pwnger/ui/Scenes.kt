package com.pwnall.pwnger.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A small film of the first start: [t] goes from 0 to 1, and its last frame says the same as the whole. A field of 100 by 100. */
typealias Scene = DrawScope.(t: Float, colors: ColorScheme) -> Unit

fun DrawScope.play(scene: Scene, t: Float, colors: ColorScheme) =
    scale(size.minDimension / 100, Offset.Zero) { scene(t, colors) }

/** How much of the way between two moments is behind, soft at both ends. */
private fun Float.part(from: Float, to: Float) = FastOutSlowInEasing.transform(((this - from) / (to - from)).coerceIn(0f, 1f))

/** The same with a leap over the end and back. */
private fun Float.pop(from: Float, to: Float): Float {
    val x = ((this - from) / (to - from)).coerceIn(0f, 1f) - 1
    return 1 + 2.7f * x * x * x + 1.7f * x * x
}

private fun pen(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.bar(color: Color, from: Offset, to: Offset, width: Float) = drawLine(color, from, to, width, StrokeCap.Round)

private fun DrawScope.card(color: Color, at: Rect, round: Float = 6f) = drawRoundRect(color, at.topLeft, at.size, CornerRadius(round))

private fun around(angle: Float, far: Float) = Offset(50 + far * cos(angle * PI.toFloat() / 180), 50 + far * sin(angle * PI.toFloat() / 180))

/** Something bright falls over a conversation, is struck out and drops away. */
val noAds: Scene = { t, c ->
    for ((i, at) in listOf(Rect(14f, 24f, 62f, 40f), Rect(36f, 46f, 86f, 62f), Rect(14f, 68f, 50f, 82f)).withIndex()) {
        val grown = t.pop(i * 0.07f, 0.25f + i * 0.07f)
        scale(grown, Offset(if (i == 1) at.right else at.left, at.bottom)) { card(if (i == 1) c.secondary else c.primary, at, 8f) }
    }
    val (falls, struck, gone) = Triple(t.pop(0.25f, 0.45f), t.part(0.5f, 0.62f), t.part(0.68f, 1f))
    if (falls > 0.01f && gone < 1f) withTransform({
        translate(0f, -90 * (1 - falls) + 80 * gone)
        rotate(-6 + 40 * gone, Offset(50f, 50f))
        // It is gone before it reaches the list below.
        scale(1 - gone, 1 - gone, Offset(50f, 50f))
    }) {
        card(c.tertiary, Rect(16f, 24f, 84f, 74f), 7f)
        card(c.onTertiary, Rect(24f, 32f, 44f, 52f), 4f)
        for ((i, right) in listOf(74f, 68f, 76f).withIndex()) bar(c.onTertiary, Offset(52f, 35f + i * 8), Offset(right, 35f + i * 8), 3f)
        card(c.onTertiary, Rect(24f, 60f, 60f, 67f), 3.5f)
        if (struck > 0) bar(c.error, Offset(12f, 80f), lerp(Offset(12f, 80f), Offset(88f, 18f), struck), 6f)
    }
}

/** An eye looks about and closes. */
val noEyes: Scene = { t, c ->
    val open = (t.pop(0f, 0.2f).coerceAtMost(1f) * (1 - t.part(0.6f, 0.82f)))
    val lid = Path().apply {
        moveTo(12f, 52f)
        quadraticTo(50f, 52 - 52 * open, 88f, 52f)
        // The lower lid stays where it is, the upper one comes down to it.
        quadraticTo(50f, 92f, 12f, 52f)
    }
    if (open > 0.02f) {
        drawPath(lid, c.surface)
        val look = 11 * (t.part(0.18f, 0.32f) - 2 * t.part(0.36f, 0.5f) + t.part(0.52f, 0.62f))
        scale(1f, open, Offset(50f, 56f)) {
            drawCircle(c.primary, 14f, Offset(50 + look, 52f))
            drawCircle(c.secondary, 6f, Offset(50 + look, 52f))
        }
        drawPath(lid, c.primary, style = pen(5f))
    }
    val lashes = t.pop(0.8f, 1f)
    if (open <= 0.02f) {
        drawPath(Path().apply { moveTo(12f, 52f); quadraticTo(50f, 92f, 88f, 52f) }, c.primary, style = pen(6f))
        for ((x, y, way) in listOf(Triple(24f, 63f, -7f), Triple(41f, 71f, -3f), Triple(59f, 71f, 3f), Triple(76f, 63f, 7f)))
            bar(c.primary, Offset(x, y), Offset(x + way * lashes, y + 12 * lashes), 5f)
    }
}

/** The lines of a questionnaire shrink to nothing, and a key is left. */
val noForms: Scene = { t, c ->
    for (i in 0..2) {
        val here = t.pop(i * 0.06f, 0.2f + i * 0.06f) * (1 - t.part(0.36f + i * 0.09f, 0.52f + i * 0.09f))
        if (here <= 0.01f) continue
        val y = 28f + i * 22
        drawCircle(c.secondary, 7f * here, Offset(20f, y))
        bar(c.primary, Offset(34f, y), Offset(34 + (52 - i * 9) * here, y), 8f * here.coerceAtMost(1f))
    }
    val key = t.pop(0.68f, 0.95f)
    if (key > 0.01f) withTransform({
        rotate(-35 * key, Offset(50f, 50f))
        scale(key, key, Offset(50f, 50f))
    }) {
        drawCircle(c.primary, 13f, Offset(30f, 50f), style = pen(8f))
        for ((from, to) in listOf(Offset(44f, 50f) to Offset(84f, 50f), Offset(70f, 50f) to Offset(70f, 62f), Offset(83f, 50f) to Offset(83f, 60f)))
            bar(c.primary, from, to, 8f)
        drawCircle(c.secondary, 4f, Offset(30f, 50f))
    }
}

/** Everybody hangs on one middle; it goes, and they hold on to each other. */
val noCentre: Scene = { t, c ->
    val all = List(6) { around(it * 60f - 90, 36f) }
    val (left, joined) = 1 - t.part(0.38f, 0.56f) to t.part(0.5f, 0.85f)
    for ((i, one) in all.withIndex()) {
        val near = t.part(0.1f + i * 0.03f, 0.3f + i * 0.03f) * left
        if (near > 0.01f) bar(c.onPrimaryContainer.copy(alpha = 0.6f * left), Offset(50f, 50f), lerp(Offset(50f, 50f), one, near), 2.5f)
        if (joined > 0.01f) for (step in 1..2) bar(c.primary.copy(alpha = if (step == 1) 1f else 0.45f), one, lerp(one, all[(i + step) % 6], joined), if (step == 1) 3f else 2f)
    }
    if (left > 0.01f) drawCircle(c.error, 13 * t.pop(0f, 0.18f) * left, Offset(50f, 50f))
    for ((i, one) in all.withIndex()) drawCircle(if (i % 3 == 0) c.secondary else c.primary, 7.5f * t.pop(0.08f + i * 0.03f, 0.3f + i * 0.03f), one)
}

/** A lock snaps shut, and two rings close around it: the classical cipher and the one that withstands a quantum computer. */
val strong: Scene = { t, c ->
    val (here, shut) = t.pop(0f, 0.22f) to t.pop(0.3f, 0.48f)
    scale(here, Offset(50f, 55f)) {
        val up = 44 - 11 * (1 - shut)
        drawPath(Path().apply {
            moveTo(38f, up + 6)
            lineTo(38f, up - 6)
            cubicTo(38f, up - 23, 62f, up - 23, 62f, up - 6)
            lineTo(62f, if (shut > 0.6f) up + 6 else up)
        }, c.primary, style = pen(6f))
        card(c.primary, Rect(29f, 46f, 71f, 77f), 8f)
        drawCircle(c.primaryContainer, 4.5f, Offset(50f, 59f))
        bar(c.primaryContainer, Offset(50f, 61f), Offset(50f, 67f), 3.5f)
    }
    for ((far, color, from) in listOf(Triple(44f, c.secondary, -90f), Triple(50f, c.primary, 90f))) {
        val round = t.part(if (far < 50) 0.48f else 0.6f, if (far < 50) 0.85f else 1f)
        if (round > 0.01f) drawArc(color, from, 360 * round, false, Offset(50 - far, 54 - far), Size(far * 2, far * 2), style = pen(3f))
    }
}

/** A letter goes from one stop to another and rests at each. */
val slow: Scene = { t, c ->
    val stops = listOf(Offset(8f, 66f), Offset(29f, 32f), Offset(50f, 66f), Offset(71f, 32f), Offset(92f, 66f))
    val way = Path().apply { stops.forEachIndexed { i, at -> if (i == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y) } }
    drawPath(way, c.onTertiaryContainer.copy(alpha = 0.35f), style = Stroke(2.5f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 6f))))
    val legs = List(4) { t.part(0.12f + it * 0.21f, 0.28f + it * 0.21f) }
    legs.forEachIndexed { i, done -> if (done > 0) bar(c.secondary, stops[i], lerp(stops[i], stops[i + 1], done), 3.5f) }
    for (i in 1..3) {
        val here = t.pop(0.02f * i, 0.14f + 0.02f * i)
        // It swells when the letter is in it.
        val rests = legs[i - 1] * (1 - legs[i])
        for ((k, color) in listOf(c.tertiary, c.tertiaryContainer, c.tertiary).withIndex()) drawCircle(color, (9.5f - k * 3 + rests * 1.5f) * here, stops[i])
    }
    val at = legs.foldIndexed(stops[0]) { i, now, done -> if (done > 0) lerp(stops[i], stops[i + 1], done) else now }
    card(c.primary, Rect(at.x - 9, at.y - 6.5f, at.x + 9, at.y + 6.5f), 2.5f)
    drawPath(Path().apply { moveTo(at.x - 7, at.y - 4); lineTo(at.x, at.y + 1.5f); lineTo(at.x + 7, at.y - 4) }, c.onPrimary, style = pen(1.8f))
}

/** A field of empty places, and a few of them light up around us. */
val few: Scene = { t, c ->
    fun place(i: Int) = Offset(14f + i % 5 * 18, 14f + i / 5 * 18)
    for (i in 0..24) drawCircle(c.onTertiaryContainer.copy(alpha = 0.22f), 3f * t.pop(i * 0.008f, 0.15f + i * 0.008f), place(i))
    val here = listOf(6, 8, 16, 19)
    for ((i, one) in here.withIndex()) {
        val found = t.part(0.35f + i * 0.1f, 0.55f + i * 0.1f)
        if (found <= 0.01f) continue
        bar(c.primary.copy(alpha = 0.5f), place(12), lerp(place(12), place(one), found), 2f)
        drawCircle(c.primary, 6.5f * t.pop(0.45f + i * 0.1f, 0.65f + i * 0.1f), place(one))
    }
    drawCircle(c.secondary, 9f * t.pop(0.18f, 0.38f), place(12))
}

/** The phone stays in touch by itself, wave after wave, and its charge runs down. */
val hungry: Scene = { t, c ->
    val here = t.pop(0f, 0.18f)
    val left = 1 - 0.78f * t.part(0.2f, 0.9f)
    scale(here, Offset(50f, 62f)) {
        drawRoundRect(c.primary, Offset(14f, 44f), Size(66f, 36f), CornerRadius(9f), style = pen(5f))
        card(c.primary, Rect(84f, 55f, 90f, 69f), 3f)
        card(if (left > 0.35f) c.primary else c.error, Rect(21f, 51f, 21f + 52 * left, 73f), 4f)
    }
    for (i in 0..2) {
        // Three times over; the last wave stays.
        val out = if (t > 0.85f) 1f else (t * 3.5f - i * 0.22f).mod(1f)
        val far = 8f + i * 8
        drawArc(c.secondary.copy(alpha = here.coerceIn(0f, 1f) * out), 225f, 90f, false, Offset(47 - far, 34 - far), Size(2 * far, 2 * far), style = pen(3.5f))
    }
}

/** A small letter gets one wrapping after another, and all of it goes up and down the wire. */
val heavy: Scene = { t, c ->
    for (i in 2 downTo 0) {
        // The innermost has the colour of the ground: it is the gap inside the first wrapping.
        val from = if (i == 2) 0.48f else 0.26f
        val on = t.pop(from, from + 0.18f)
        val (w, h) = Pair(16f + i * 7.5f, 12f + i * 7.5f)
        val color = listOf(c.tertiaryContainer, c.secondary, c.tertiary)[i]
        if (on > 0.01f) scale(on, Offset(50f, 50f)) { card(color, Rect(50 - w, 50 - h, 50 + w, 50 + h), 5f + i * 2) }
    }
    scale(t.pop(0.02f, 0.2f), Offset(50f, 50f)) {
        card(c.primary, Rect(39f, 42f, 61f, 58f), 3f)
        drawPath(Path().apply { moveTo(41.5f, 45f); lineTo(50f, 52f); lineTo(58.5f, 45f) }, c.onPrimary, style = pen(2f))
    }
    for ((x, up) in listOf(6f to true, 94f to false)) {
        val long = 40 * t.part(0.6f, 0.9f)
        if (long < 1) continue
        val (tail, tip) = if (up) Pair(70f, 70 - long) else Pair(30f, 30 + long)
        val back = if (up) 8f else -8f
        bar(c.primary, Offset(x, tail), Offset(x, tip), 4.5f)
        for (side in listOf(-6f, 6f)) bar(c.primary, Offset(x, tip), Offset(x + side, tip + back), 4.5f)
    }
}

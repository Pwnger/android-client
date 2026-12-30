package com.pwnall.pwnger.ui

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.pwnall.pwnger.R
import uniffi.msgr.Link
import uniffi.msgr.Status

enum class Mood { Resting, Seeking, Linked, Blocked }

fun mood(s: Status?) = when {
    s == null -> Mood.Resting
    s.link is Link.Ready || s.carried -> Mood.Linked
    s.link is Link.Blocked -> Mood.Blocked
    s.link is Link.Starting -> Mood.Seeking
    else -> Mood.Resting
}

/** The connection state in words: the main line and the details. */
fun Resources.words(s: Status): Pair<String, String> {
    val link = s.link
    val main = when {
        link is Link.Ready -> getString(R.string.link_ready)
        s.carried -> getString(R.string.link_carried)
        link is Link.Starting -> getString(R.string.link_starting, link.percent)
        link is Link.Offline -> getString(R.string.link_offline)
        else -> getString(R.string.link_off)
    }
    val more = buildList {
        if (s.mailbox == false) add(getString(R.string.mailbox_silent))
        if (s.offline) add(getString(R.string.nearby_count, s.nearby))
        if (s.waiting > 0) add(getString(R.string.waiting_count, s.waiting))
    }
    return main to more.joinToString(" · ")
}

/**
  * The app's mark, which is also the connection state. Three layers, like the Tor onion: while the connection is being
  * sought they spin against each other, once found they stop and smooth out, when blocked they bristle.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Emblem(mood: Mood, modifier: Modifier = Modifier) {
    val calm by animateFloatAsState(if (mood == Mood.Linked) 0.5f else 0f, spring(0.55f, 90f), label = "calm")
    val angry by animateFloatAsState(if (mood == Mood.Blocked) 1f else 0f, spring(0.5f, 160f), label = "angry")
    val colors = MaterialTheme.colorScheme
    val outer by animateColorAsState(if (mood == Mood.Blocked) colors.errorContainer else colors.primaryContainer, label = "outer")
    val middle by animateColorAsState(if (mood == Mood.Blocked) colors.error else colors.primary, label = "middle")
    val heart by animateColorAsState(if (mood == Mood.Blocked) colors.onError else colors.secondary, label = "heart")
    // No endless motion without a reason: it lasts only while the connection is being sought.
    val turn = if (mood == Mood.Seeking) turning() else 0f
    val layers = remember { listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Cookie6Sided, MaterialShapes.Cookie4Sided).map(::Layer) }
    Canvas(modifier.aspectRatio(1f)) {
        layer(layers[0], outer, 1f, turn, calm, angry)
        layer(layers[1], middle, 0.68f, -2 * turn, calm, angry)
        layer(layers[2], heart, 0.3f, 3 * turn, calm, angry)
    }
}

/** The mark with a ring: while the connection is being sought, it shows how much is done. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Beacon(status: Status?, modifier: Modifier = Modifier, emblem: Modifier = Modifier) = Box(modifier, Alignment.Center) {
    val percent = (status?.link as? Link.Starting)?.percent
    val done by animateFloatAsState((percent ?: 100) / 100f, spring(1f, 60f), label = "done")
    Emblem(mood(status), emblem.fillMaxSize(0.72f))
    AnimatedVisibility(percent != null, enter = fadeIn() + scaleIn(initialScale = 0.8f), exit = fadeOut() + scaleOut(targetScale = 1.2f)) {
        CircularWavyProgressIndicator({ done }, Modifier.fillMaxSize())
    }
}

@Composable
private fun turning(): Float {
    val turn by rememberInfiniteTransition(label = "seek")
        .animateFloat(0f, 360f, infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "turn")
    return turn
}

/** One layer: its resting shape, an almost circle for connected and spikes for blocked. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class Layer(shape: RoundedPolygon) {
    val calm = Morph(shape.normalized(), MaterialShapes.Circle.normalized())
    val angry = Morph(shape.normalized(), MaterialShapes.SoftBurst.normalized())
    val path = Path()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun DrawScope.layer(layer: Layer, color: Color, part: Float, turn: Float, calm: Float, angry: Float) {
    val morph = if (angry > 0f) layer.angry else layer.calm
    morph.toPath(if (angry > 0f) angry else calm, layer.path)
    val side = size.minDimension * part
    withTransform({
        rotate(turn)
        translate((size.width - side) / 2, (size.height - side) / 2)
        scale(side, side, Offset.Zero)
    }) { drawPath(layer.path, color) }
}

package com.pwnall.pwnger.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.pwnall.pwnger.Line
import com.pwnall.pwnger.OURS
import com.pwnall.pwnger.R
import com.pwnall.pwnger.Sketch
import com.pwnall.pwnger.foreign
import com.pwnall.pwnger.shade
import java.io.IOException
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Tool { Look, Crop, Draw }

/** What the finger draws with. `width` is from 0 to 1. */
private class Pen {
    var hue by mutableFloatStateOf(0f)
    var depth by mutableFloatStateOf(0.5f)
    var width by mutableFloatStateOf(0.25f)
    val color get() = shade(hue, depth)

    /** As a share of the shorter side of the photo. */
    val share get() = 0.004f + width * 0.06f
}

/** A chosen photo before it is sent: turn it, cut it, draw on it, let it be seen only once. */
@Composable
fun EditPage(page: Page.Edit) {
    val core = core
    val damaged = stringResource(R.string.damaged)
    LaunchedEffect(page) {
        if (page.sketch != null) return@LaunchedEffect
        val photo: Bitmap? = withContext(Dispatchers.IO) {
            try {
                foreign(page.read)
            } catch (_: IOException) {
                null
            }
        }
        if (photo != null) return@LaunchedEffect run { page.sketch = Sketch(photo) }
        core.say(damaged)
        if (core.pages.last() == page) core.back()
    }
    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides Color.White) { page.sketch?.let { Editor(page, it) } ?: Waiting() }
    }
}

@Composable
private fun Editor(page: Page.Edit, sketch: Sketch) {
    val core = core
    val scope = rememberCoroutineScope()
    var tool by remember { mutableStateOf(Tool.Look) }
    val pen = remember { Pen() }
    var leaving by remember { mutableStateOf(false) }
    val spin = remember { Animatable(0f) }
    fun choose(new: Tool) {
        tool = if (tool == new) Tool.Look else new
    }
    fun leave() = if (sketch.touched) leaving = true else core.back()
    BackHandler(sketch.touched, ::leave)
    if (leaving) Sure(stringResource(R.string.leave_edit), stringResource(R.string.leave_edit_about), stringResource(R.string.close), { leaving = false }) { core.back() }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Tap(R.drawable.ic_arrow_back, stringResource(R.string.back), onClick = ::leave)
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(sketch.lines.isNotEmpty()) { Tap(R.drawable.ic_undo, stringResource(R.string.undo)) { sketch.lines.removeLastOrNull() } }
            Tap(R.drawable.ic_rotate_90_degrees_cw, stringResource(R.string.turn)) {
                sketch.turn()
                scope.launch {
                    spin.snapTo(-90f)
                    spin.animateTo(0f, spring(0.7f, 300f))
                }
            }
            Choice(R.drawable.ic_crop, stringResource(R.string.crop), tool == Tool.Crop) { choose(Tool.Crop) }
            Choice(R.drawable.ic_draw, stringResource(R.string.draw), tool == Tool.Draw) { choose(Tool.Draw) }
        }
        // On its side a phone has no room for the paints below the photo.
        val wide = LocalWindowInfo.current.containerSize.run { width > height }
        Row(Modifier.weight(1f)) {
            Box(Modifier.weight(1f).fillMaxHeight().padding(24.dp).graphicsLayer { rotationZ = spin.value }, Alignment.Center) { Board(sketch, tool, pen) }
            AnimatedVisibility(wide && tool == Tool.Draw) { Paints(pen, Modifier.width(280.dp).verticalScroll(rememberScrollState())) }
        }
        AnimatedVisibility(!wide && tool == Tool.Draw) { Paints(pen, Modifier.fillMaxWidth()) }
        Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (remember { core.mayVanish(page.chat) }) OnceMark(page.once, R.string.once_about) { page.once = it }
            Spacer(Modifier.weight(1f))
            Main(stringResource(if (page.face) R.string.set_photo else if (page.chat == OURS) R.string.publish else R.string.send)) {
                // Pressed twice by a screen reader: this page is on its way out already.
                if (core.pages.last() != page) return@Main
                // The chat may have been deleted or hidden meanwhile, and the photo with it.
                val lost = { if (page.chat == OURS || core.talks.value.orEmpty().any { it.id == page.chat }) core.giveBack(page) }
                core.studio.answered(page.chat, page.to)
                if (page.face) core.studio.face(sketch, lost) else core.studio.photo(page.chat, page.to, sketch, page.once, lost)
                core.back()
            }
        }
    }
}

@Composable
private fun Choice(icon: Int, label: String, on: Boolean, click: () -> Unit) =
    IconToggleButton(on, { click() }, colors = IconButtonDefaults.iconToggleButtonColors(checkedContainerColor = Color.White, checkedContentColor = Color.Black)) { Glyph(icon, spoken = label) }

/** The photo with everything drawn on it. While it is being cut, all of it is seen. */
@Composable
private fun Board(sketch: Sketch, tool: Tool, pen: Pen) {
    val part = if (tool == Tool.Crop) Rect(0f, 0f, 1f, 1f) else sketch.crop
    val ratio = sketch.size.width * part.width / (sketch.size.height * part.height)
    val spoken = stringResource(R.string.photo)
    Box(Modifier.aspectRatio(ratio)) {
        Canvas(Modifier.fillMaxSize().clipToBounds().semantics { contentDescription = spoken }) { sketch.paint(this, part) }
        if (tool == Tool.Draw) Box(Modifier.fillMaxSize().systemGestureExclusion().pointerInput(sketch) {
            awaitEachGesture {
                val down = awaitFirstDown().also { it.consume() }
                val crop = sketch.crop
                fun place(at: Offset) = Offset(crop.left + at.x / size.width * crop.width, crop.top + at.y / size.height * crop.height)
                val line = Line(pen.color, pen.share, place(down.position))
                sketch.lines += line
                drag(down.id) {
                    line.points += place(it.position)
                    it.consume()
                }
            }
        })
        if (tool == Tool.Crop) Frame(sketch)
    }
}

/** The edges of the cut: a corner is pulled, the whole frame is moved by its middle. */
@Composable
private fun Frame(sketch: Sketch) {
    val cuts = listOf(
        Triple(stringResource(R.string.cut_left), true, Offset(0.05f, 0f)), Triple(stringResource(R.string.cut_right), false, Offset(-0.05f, 0f)),
        Triple(stringResource(R.string.cut_top), true, Offset(0f, 0.05f)), Triple(stringResource(R.string.cut_bottom), false, Offset(0f, -0.05f)),
    )
    val (whole, frame) = stringResource(R.string.uncrop) to stringResource(R.string.crop_frame)
    Canvas(
        Modifier.fillMaxSize().systemGestureExclusion().semantics {
            contentDescription = frame
            customActions = cuts.map { (label, first, by) -> CustomAccessibilityAction(label) { sketch.pull(first, first, by); true } } +
                CustomAccessibilityAction(whole) { sketch.uncrop(); true }
        }.pointerInput(sketch) {
            awaitEachGesture {
                val down = awaitFirstDown().also { it.consume() }
                val (w, h) = size.width.toFloat() to size.height.toFloat()
                val (x, y) = down.position
                val crop = sketch.crop
                val left = abs(x - crop.left * w) <= abs(x - crop.right * w)
                val top = abs(y - crop.top * h) <= abs(y - crop.bottom * h)
                val corner = Offset((if (left) crop.left else crop.right) * w, (if (top) crop.top else crop.bottom) * h)
                val near = (down.position - corner).getDistance() < 48.dp.toPx()
                drag(down.id) {
                    val by = it.positionChange().let { p -> Offset(p.x / w, p.y / h) }
                    if (near) sketch.pull(left, top, by) else sketch.shift(by)
                    it.consume()
                }
            }
        },
    ) {
        val crop = sketch.crop
        val at = Offset(crop.left * size.width, crop.top * size.height)
        val side = Size(crop.width * size.width, crop.height * size.height)
        clipRect(at.x, at.y, at.x + side.width, at.y + side.height, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.6f)) }
        drawRect(Color.White, at, side, style = Stroke(1.5.dp.toPx()))
        for (i in 1..2) {
            val (x, y) = at.x + side.width * i / 3 to at.y + side.height * i / 3
            drawLine(Color.White.copy(alpha = 0.4f), Offset(x, at.y), Offset(x, at.y + side.height))
            drawLine(Color.White.copy(alpha = 0.4f), Offset(at.x, y), Offset(at.x + side.width, y))
        }
        for (x in listOf(at.x, at.x + side.width)) for (y in listOf(at.y, at.y + side.height)) drawCircle(Color.White, 8.dp.toPx(), Offset(x, y))
    }
}

/** The colour and the thickness of the line, with a dot that shows both. */
@Composable
private fun Paints(pen: Pen, modifier: Modifier) = Row(modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Canvas(Modifier.size(48.dp)) {
        drawCircle(Color.White.copy(alpha = 0.25f))
        drawCircle(pen.color, size.minDimension * (0.06f + pen.width * 0.4f))
    }
    Column(Modifier.weight(1f)) {
        Strip(stringResource(R.string.pen_color), pen.hue, List(7) { shade(it / 6f, 0.5f) }) { pen.hue = it }
        Strip(stringResource(R.string.pen_shade), pen.depth, listOf(Color.White, shade(pen.hue, 0.5f), Color.Black)) { pen.depth = it }
        val label = stringResource(R.string.pen_width)
        Dial(pen.width, { pen.width = it }, Modifier.semantics { contentDescription = label })
    }
}

/** A colour is taken from a strip with a finger. */
@Composable
private fun Strip(label: String, at: Float, colors: List<Color>, change: (Float) -> Unit) {
    val now by rememberUpdatedState(change)
    Canvas(Modifier.fillMaxWidth().height(48.dp).semantics {
        contentDescription = label
        progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f)
        setProgress { now(it.coerceIn(0f, 1f)); true }
    }.systemGestureExclusion().pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown().also { it.consume() }
            fun move(x: Float) = now((x / size.width).coerceIn(0f, 1f))
            move(down.position.x)
            drag(down.id) {
                move(it.position.x)
                it.consume()
            }
        }
    }) {
        val half = 10.dp.toPx()
        drawRoundRect(Brush.horizontalGradient(colors), Offset(0f, center.y - half), Size(size.width, half * 2), CornerRadius(half))
        val x = half + (size.width - half * 2) * at
        drawCircle(Color.White, half * 1.4f, Offset(x, center.y))
        drawCircle(Color.Black.copy(alpha = 0.4f), half * 1.4f, Offset(x, center.y), style = Stroke(1.dp.toPx()))
    }
}

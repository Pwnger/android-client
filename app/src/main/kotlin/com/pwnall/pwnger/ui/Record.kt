package com.pwnall.pwnger.ui

import android.Manifest
import android.view.TextureView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.graphics.shapes.Morph
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.roundToInt
import com.pwnall.pwnger.After
import com.pwnall.pwnger.Cinema
import com.pwnall.pwnger.Clip
import com.pwnall.pwnger.Filmer
import com.pwnall.pwnger.Inset
import com.pwnall.pwnger.LONGEST_FILM
import com.pwnall.pwnger.Player
import com.pwnall.pwnger.OURS
import com.pwnall.pwnger.R
import com.pwnall.pwnger.Recorder
import com.pwnall.pwnger.SHORTEST_MS
import com.pwnall.pwnger.Take
import com.pwnall.pwnger.allowed
import com.pwnall.pwnger.blobUri
import com.pwnall.pwnger.part
import com.pwnall.pwnger.waiting
import com.pwnall.pwnger.waves
import uniffi.msgr.Shape
import uniffi.msgr.Unsent

/** Longer than this is not a tap any more. */
private const val HOLD_MS = 200L

/** How far up the finger goes to leave the recording alone. */
private val LIFT = 72.dp

/** What the round button does now. */
class Press(
    val icon: Int,
    val label: String,
    val tap: () -> Unit,
    /** Starts recording under the finger; `false` — it cannot now. Without it the button is an ordinary one. */
    val hold: (() -> Boolean)? = null,
    /** The finger went up (`After.Send`), or something else took it away (`After.Keep`). */
    val release: (After) -> Unit = {},
    val lock: () -> Unit = {},
    /** What it is about: with the same icon the button sends a text, the recording that goes on and the one that waits. */
    val about: Any? = null,
) {
    /** Between a finger going down and up the button may turn into another one: that was not what was tapped. */
    fun same(other: Press) = icon == other.icon && about == other.about
}

/**
 * The round button at the end of the line. It stays the same element whatever it turns into:
 * a finger may be lying on it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Trigger(press: Press, take: Take?, lift: (Float) -> Unit) {
    val now by rememberUpdatedState(press)
    val hand = LocalHapticFeedback.current
    val held = take != null && !take.locked
    val morph = remember { Morph(MaterialShapes.Circle.normalized(), MaterialShapes.Cookie7Sided.normalized()) }
    val part by animateFloatAsState(if (take != null) 1f else 0f, spring(0.45f, 260f), label = "morph")
    val loud by animateFloatAsState((take as? Recorder)?.levels?.lastOrNull() ?: 0f, spring(0.7f, 600f), label = "loud")
    val grown by animateFloatAsState(if (held) 1.35f else 1f, spring(0.5f, 400f), label = "grown")
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(if (take != null) colors.secondary else colors.primary, label = "back")
    val ink by animateColorAsState(if (take != null) colors.onSecondary else colors.onPrimary, label = "ink")
    val aloud = stringResource(R.string.record_hands_free)
    var pressed by remember { mutableStateOf<Press?>(null) }
    fun alone(): Boolean {
        if (now.hold?.invoke() == true) now.lock()
        return true
    }
    Box(
        Modifier.size(56.dp).graphicsLayer {
            scaleX = grown + loud * 0.16f
            scaleY = grown + loud * 0.16f
            shape = MorphShape(morph, part.coerceIn(0f, 1f))
            clip = true
        }.background(back).semantics {
            role = Role.Button
            contentDescription = press.label
            onClick(press.label) { now.tap(); true }
            // Nobody holds a finger on the screen with a screen reader: there the recording runs by itself.
            if (press.hold != null) {
                onLongClick(aloud, ::alone)
                customActions = listOf(CustomAccessibilityAction(aloud, ::alone))
            }
        }.onKeyEvent {
            val ours = it.key == Key.Enter || it.key == Key.DirectionCenter || it.key == Key.Spacebar
            if (ours && it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) pressed = now
            if (ours && it.type == KeyEventType.KeyUp && pressed?.same(now) == true) now.tap()
            ours
        }.focusable().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown().also { it.consume() }
                val meant = now
                val quick = try {
                    val up = if (meant.hold == null) waitForUpOrCancellation() else withTimeout(HOLD_MS) { waitForUpOrCancellation() }
                    if (up != null) {
                        up.consume()
                        if (meant.same(now)) now.tap()
                    }
                    // A quick slide up leaves the button before the time is over: that is a hold as well.
                    // A gesture taken away by the system is not: there is no finger any more.
                    up != null || meant.hold == null || currentEvent.changes.none { it.id == down.id && it.pressed }
                } catch (_: PointerEventTimeoutCancellationException) {
                    false
                }
                if (quick || !meant.same(now) || now.hold?.invoke() != true) return@awaitEachGesture
                hand.performHapticFeedback(HapticFeedbackType.LongPress)
                var end: After? = After.Keep
                while (true) {
                    val finger = awaitPointerEvent().changes.find { it.id == down.id } ?: break
                    if (!finger.pressed) {
                        // A gesture taken away by the system comes already used: the person has not decided to send.
                        if (!finger.isConsumed) end = After.Send
                        break
                    }
                    finger.consume()
                    val up = (down.position.y - finger.position.y) / LIFT.toPx()
                    lift(up.coerceIn(0f, 1f))
                    if (up >= 1f) {
                        hand.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        end = null
                        break
                    }
                }
                lift(0f)
                end?.let { now.release(it) } ?: now.lock()
            }
        },
        Alignment.Center,
    ) {
        AnimatedContent(press.icon, transitionSpec = {
            (scaleIn(spring(0.5f, 400f), 0.2f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.2f) + fadeOut())
        }, contentAlignment = Alignment.Center, label = "icon") { Glyph(it, Modifier.size(26.dp), tint = ink) }
    }
}

/** What is being recorded in this chat, and what waits there for a decision. Whoever leaves in the middle finds it here later. */
@Composable
fun taken(chat: Long): Pair<Take?, Review?> {
    val studio = core.studio
    LaunchedEffect(chat) { studio.look(chat) }
    DisposableEffect(chat) { onDispose { studio.take?.takeIf { it.chat == chat }?.stop() } }
    val take = studio.take?.takeIf { it.chat == chat }
    val waiting = studio.drafts[chat]?.takeIf { it.waiting && take == null && studio.makings.none { m -> m.chat == chat && m.draft } }
    return take to remember(waiting?.blob) { waiting?.let { studio.review(chat, it) } }
}

/** Starts a voice message or a circle, whichever is chosen, and asks for what it needs. */
@Composable
fun recording(chat: Long): () -> Boolean {
    val core = core
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val words = LocalResources.current
    val ask = rememberErrand(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        val denied = answers.filterValues { !it }.keys
        if (denied.isNotEmpty()) core.say(words.getString(if (Manifest.permission.RECORD_AUDIO in denied) R.string.no_mic else R.string.no_camera))
    }
    return start@{
        val session = core.session.value ?: return@start false
        val circle = chat == OURS || core.settings.circle
        val needed = listOfNotNull(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA.takeIf { circle }).filterNot(context::allowed)
        if (needed.isNotEmpty()) {
            ask.launch(needed.toTypedArray())
            return@start false
        }
        if (core.studio.take != null) return@start false
        if (core.studio.makings.any { it.chat == chat && it.draft }) return@start false.also { core.say(words.getString(R.string.making_first)) }
        // Another recording may be waiting here, and a new one would take its place.
        val draft = core.studio.drafts[chat] ?: return@start false.also { core.studio.look(chat) }
        if (draft.waiting) return@start false
        core.studio.start(if (circle) Filmer(context.applicationContext, session, chat, owner) else Recorder(session, chat))
        true
    }
}

/** The line while something is being recorded. */
@Composable
fun Recording(take: Take, mark: @Composable () -> Unit, stop: () -> Unit) = Surface(Modifier.keepScreenOn(), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
    Row(Modifier.heightIn(min = 56.dp).fillMaxWidth().padding(start = 20.dp, end = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        val pulse by rememberInfiniteTransition(label = "dot").animateFloat(1f, 0.3f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")
        val red = MaterialTheme.colorScheme.error
        Canvas(Modifier.size(10.dp)) { drawCircle(red, alpha = pulse) }
        Text(length(take.ms), style = MaterialTheme.typography.titleMedium)
        Box(Modifier.weight(1f).heightIn(min = 32.dp), Alignment.CenterStart) {
            if (take is Recorder) Sound(take, Modifier.matchParentSize())
            else if (!take.locked) Text(stringResource(R.string.lift_to_lock), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
        AnimatedVisibility(take.locked, enter = scaleIn(spring(0.5f, 400f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
            Row {
                // Stopped, it goes as it was marked then, though a circle is still being put together.
                if (take.on) mark()
                Tap(R.drawable.ic_stop, stringResource(R.string.stop), onClick = stop)
            }
        }
    }
}

@Composable
private fun Sound(take: Recorder, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.secondary
    Canvas(modifier) {
        val step = 5.dp.toPx()
        take.levels.asReversed().forEachIndexed { i, level ->
            val x = size.width - i * step
            if (x < 0) return@Canvas
            val half = (16.dp.toPx() * level).coerceAtLeast(1.5.dp.toPx())
            drawLine(color, Offset(x, center.y - half), Offset(x, center.y + half), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** Shows where to move the finger so that the recording goes on without it. */
@Composable
fun BoxScope.LockHint(take: Take?, lift: Float) = AnimatedVisibility(
    take != null && take.on && !take.locked, Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 20.dp),
    scaleIn(spring(0.5f, 400f)) + fadeIn(), scaleOut() + fadeOut(),
) {
    Surface(Modifier.graphicsLayer { translationY = -lift * 40.dp.toPx() }, CircleShape, MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 4.dp) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Glyph(R.drawable.ic_lock, spoken = stringResource(R.string.lift_to_lock), tint = if (lift > 0.7f) MaterialTheme.colorScheme.primary else Color.Unspecified)
            Glyph(R.drawable.ic_keyboard_arrow_down, Modifier.graphicsLayer { rotationZ = 180f })
        }
    }
}

/** A dark sheet over the chat with a big circle in the middle. Touches do not get through it. */
@Composable
private fun Stage(below: @Composable () -> Unit, circle: @Composable BoxScope.() -> Unit) = Column(
    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f)).pointerInput(Unit) { detectDragGestures { change, _ -> change.consume() } }.padding(16.dp),
    Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Box(Modifier.weight(1f, false).widthIn(max = 380.dp).aspectRatio(1f), content = circle)
    CompositionLocalProvider(LocalContentColor provides Color.White, content = below)
}

@Composable
private fun Lap(part: () -> Float) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize()) {
        val pen = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
        val inset = pen.width / 2
        drawCircle(Color.White.copy(alpha = 0.25f), size.minDimension / 2 - inset, style = pen)
        drawArc(color, -90f, 360 * part(), false, Offset(inset, inset), Size(size.width - pen.width, size.height - pen.width), style = pen)
    }
}

/** What the cameras see while a circle is being recorded. */
@Composable
fun Shooting(take: Filmer) = Stage({
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        if (take.flips) Tap(R.drawable.ic_cameraswitch, stringResource(R.string.flip_camera), onClick = take::flip)
        if (take.paired) Tap(R.drawable.ic_picture_in_picture, stringResource(if (take.both) R.string.one_camera else R.string.both_cameras), onClick = take::pair)
    }
}) {
    Eye(take, true, Modifier.fillMaxSize().padding(8.dp).clip(CircleShape))
    Lap { take.ms.toFloat() / LONGEST_FILM }
    val spot = remember { Inset() }
    if (take.both) Window(spot) { Eye(take, false, Modifier.fillMaxSize().clip(CircleShape).border(2.dp, Color.White, CircleShape)) }
}

@Composable
private fun Eye(take: Filmer, main: Boolean, modifier: Modifier) = AndroidEmbeddedExternalSurface(modifier) {
    onSurface { surface, width, _ ->
        take.show(main, surface, width)
        surface.onChanged { side, _ -> take.show(main, surface, side) }
        surface.onDestroyed { take.show(main, null) }
    }
}

/** The place of the second camera on the circle. The film is the same in every language, so nothing is mirrored here. */
@Composable
private fun Window(spot: Inset, content: @Composable BoxScope.(side: Int) -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)) {
        val side = constraints.maxWidth
        Box(
            Modifier.offset { IntOffset(((spot.at.x - spot.half) * side).roundToInt(), ((spot.at.y - spot.half) * side).roundToInt()) }
                .size(maxWidth * (spot.half * 2)),
        ) { content(side) }
    }
}

/** A recording that waits for a decision and what has already been decided. */
@OptIn(ExperimentalMaterial3Api::class)
class Review(unsent: Unsent) {
    val blob = unsent.blob!!
    val circle = unsent.shape is Shape.Circle
    var ms by mutableLongStateOf((unsent.shape as? Shape.Voice)?.ms ?: 0)
    var clip by mutableStateOf<Clip?>(null)
    var broken by mutableStateOf(false)
    val inset = Inset()

    /** The chosen part, from 0 to 1. */
    val trim = RangeSliderState()
    val part get() = trim.startValue..trim.endValue
    val span get() = at(part.start)..at(part.endInclusive)
    val cut get() = span.takeIf { part != 0f..1f }

    /** The core cuts a voice between its frames of 20 ms: what is heard here must be what goes. */
    private fun at(share: Float) = (share * ms).toLong().let { if (circle) it else (it + 19) / 20 * 20 }

    /** At least half a second has to be left. */
    fun choose(next: ClosedFloatingPointRange<Float>) {
        if ((next.endInclusive - next.start) * ms < SHORTEST_MS) return
        // The end first when both move to the right: the beginning may not pass it.
        if (next.start > trim.endValue) trim.endValue = next.endInclusive
        trim.startValue = next.start
        trim.endValue = next.endInclusive
    }
}

/** The line where a recording is listened to, cut and sent or thrown away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Reviewing(review: Review, player: Player, cinema: Cinema, mark: @Composable () -> Unit, drop: () -> Unit) {
    val core = core
    var bars by remember { mutableStateOf(List(36) { 0f }) }
    LaunchedEffect(review) {
        if (review.circle) {
            // The end of a letter heard before must not take the recording off the player.
            player.stop()
            player.letter = null
            val clip = core.clip(review.blob)
            review.clip = clip
            review.ms = clip?.ms ?: 0
            if (clip != null) cinema.open(blobUri(review.blob), if (clip.tall) listOf(review.inset) else emptyList(), false)
            review.cut?.let(cinema::cut)
        } else core.ask { s -> s.voice(review.blob).let { it.size / 32L to waves(it) } }?.let { (ms, drawn) ->
            review.ms = ms
            bars = drawn
        }
        review.broken = review.ms == 0L
    }
    val on = if (review.circle) cinema.playing else player.playing == review.blob
    fun play() = when {
        review.circle -> if (on) cinema.pause() else cinema.replay()
        on -> player.stop()
        else -> {
            player.letter = null
            // Without a cut the whole: how long it is may not be known yet.
            player.play(review.blob) { core.ask { s -> s.voice(review.blob).let { all -> review.cut?.let(all::part) ?: all } } }
        }
    }
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Tap(R.drawable.ic_delete, stringResource(R.string.discard), onClick = drop)
                if (review.broken) Text(stringResource(R.string.damaged_record), Modifier.padding(12.dp))
                else {
                    MorphButton(on, stringResource(if (!on) R.string.play else if (review.circle) R.string.pause else R.string.stop), R.drawable.ic_play_arrow, if (review.circle) R.drawable.ic_pause else R.drawable.ic_stop, 40, ::play)
                    if (review.circle) Box(Modifier.weight(1f)) else Waves(bars, {
                        if (on) review.part.start + player.progress * (review.part.endInclusive - review.part.start) else 0f
                    }, Modifier.weight(1f).heightIn(min = 32.dp))
                    Text(length(review.span.last - review.span.first), style = MaterialTheme.typography.titleMedium)
                    mark()
                }
            }
            val trim = stringResource(R.string.trim)
            // A recording runs from left to right in every language, like the waves above.
            // It has its place even if there is nothing to cut: the length is known later, and the buttons would move under the finger.
            if (!review.broken) CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                RangeSlider(
                    review.trim,
                    {
                        player.stop()
                        review.choose(it)
                        if (review.circle) cinema.cut(review.span)
                    },
                    Modifier.padding(horizontal = 16.dp).semantics { contentDescription = trim },
                    enabled = review.ms > 2 * SHORTEST_MS,
                )
            }
        }
    }
}

/** The recorded circle as it will be sent. The second camera can be moved and resized. */
@Composable
fun Screening(review: Review, cinema: Cinema) {
    val clip = review.clip ?: return
    Stage({ if (clip.tall) Text(stringResource(R.string.move_window), style = MaterialTheme.typography.bodyMedium) }) {
        Picture(cinema, Modifier.fillMaxSize().padding(8.dp).clip(CircleShape))
        Lap { (cinema.ms.toFloat() / review.ms.coerceAtLeast(1)).coerceIn(0f, 1f) }
        if (!clip.tall) return@Stage
        val spot = review.inset
        fun move(by: Offset, zoom: Float = 1f) {
            spot.move(by, zoom)
            cinema.redraw()
        }
        val (bigger, smaller, corner) = Triple(stringResource(R.string.window_bigger), stringResource(R.string.window_smaller), stringResource(R.string.window_corner))
        Box(Modifier.fillMaxSize().padding(8.dp).semantics {
            customActions = listOf(
                CustomAccessibilityAction(bigger) { move(Offset.Zero, 1.25f); true },
                CustomAccessibilityAction(smaller) { move(Offset.Zero, 0.8f); true },
                CustomAccessibilityAction(corner) { move(Offset(0.5f - (spot.at.y - 0.5f), spot.at.x) - spot.at); true },
            )
        }.pointerInput(spot) {
            detectTransformGestures { _, pan, zoom, _ -> move(Offset(pan.x / size.width, pan.y / size.height), zoom) }
        })
        Window(spot) { side ->
            Canvas(Modifier.fillMaxSize()) { drawCircle(Color.White, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())))) }
            Box(Modifier.align(Alignment.BottomEnd).size(28.dp).background(MaterialTheme.colorScheme.primary, CircleShape).pointerInput(spot, side) {
                detectDragGestures { change, by ->
                    change.consume()
                    move(Offset.Zero, 1 + (by.x + by.y) / (2 * spot.half * side))
                }
            })
        }
    }
}

/** Where the cinema shows its video. */
@Composable
fun Picture(cinema: Cinema, modifier: Modifier) {
    val context = LocalContext.current
    val view = remember { TextureView(context) }
    AndroidView({ view }, if (cinema.playing) modifier.keepScreenOn() else modifier)
    DisposableEffect(cinema) {
        cinema.show(view)
        onDispose { cinema.hide(view) }
    }
}

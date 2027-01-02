package com.pwnall.pwnger.ui

import android.animation.ValueAnimator
import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import com.pwnall.pwnger.CHATTED
import com.pwnall.pwnger.R
import com.pwnall.pwnger.blurred
import com.pwnall.pwnger.core
import com.pwnall.pwnger.shrunk
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import uniffi.msgr.Content
import uniffi.msgr.Letter
import uniffi.msgr.Moving as Reel
import uniffi.msgr.Picture
import uniffi.msgr.StickerAbout
import uniffi.msgr.StickerFit
import uniffi.msgr.StickerPlace
import uniffi.msgr.ourSticker
import uniffi.msgr.stickerName

/** The longer side in a chat and in the panel. */
private val SIDE = 176.dp
internal val SMALL = 72.dp

/** No sharper than this, whatever the screen is: every point is counted by the processor. */
private const val SHARP = 320

/** So many begin to move by themselves at once, and each plays so many times. */
private const val MOST = 2
private const val ROUNDS = 3
private val lanes = Semaphore(MOST)

/** Two pictures in turn: the screen may still be drawing the one before. */
private class Film {
    private val pair = arrayOfNulls<Bitmap>(2)
    private var turn = 0

    fun take(p: Picture): ImageBitmap {
        turn = 1 - turn
        val now = pair[turn]?.takeIf { it.width == p.width && it.height == p.height } ?: createBitmap(p.width, p.height).also { pair[turn] = it }
        // Bytes of red, green, blue and alpha that is multiplied in already: just what Android keeps in memory.
        now.copyPixelsFromBuffer(ByteBuffer.wrap(p.rgba))
        return now.asImageBitmap()
    }
}

/** How a sticker plays, and that it may play once more. */
class Play(rounds: Int) {
    var left by mutableIntStateOf(rounds)

    /** Somebody has asked for it, so it does not wait for its turn. */
    var asked = false

    fun again() {
        asked = true
        left = maxOf(left, 1)
    }
}

/** A sticker, frame by frame. The frames are drawn on demand: all of them would take tens of megabytes. */
@Composable
internal fun Sticker(id: Any, size: DpSize, play: Play, modifier: Modifier = Modifier, still: ImageBitmap? = null, foggy: Boolean = false, keep: (ImageBitmap) -> Unit = {}, open: suspend () -> Reel?) {
    val core = core
    val side = with(LocalDensity.current) { maxOf(size.width, size.height).roundToPx().coerceAtMost(SHARP) }
    var shown by remember(id) { mutableStateOf(still) }
    val moves = remember { ValueAnimator.areAnimatorsEnabled() }
    LaunchedEffect(id) {
        // It is known how it looks, and to open it means to check it whole.
        if (still != null) snapshotFlow { play.left > 0 }.first { it }
        val reel = open() ?: return@LaunchedEffect
        reel.use {
            val film = Film()
            suspend fun stand() = withContext(Dispatchers.Default) { reel.still(side) }?.let { film.take(it.picture) }
            // Kept by others, it must not be one of the two that change.
            if (shown == null) shown = stand()?.also { keep(it.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false).asImageBitmap()) }
            while (moves) {
                snapshotFlow { play.left > 0 }.first { it }
                core.visible.first { it }
                val turn = lanes.tryAcquire()
                if (!turn && !play.asked) {
                    play.left = 0
                    continue
                }
                try {
                    while (play.left > 0 && core.visible.value) {
                        val begun = System.nanoTime()
                        val shot = withContext(Dispatchers.Default) { reel.next(side) }
                        if (shot == null) {
                            play.left--
                            continue
                        }
                        shown = film.take(shot.picture)
                        delay(shot.ms - (System.nanoTime() - begun) / 1_000_000)
                    }
                } finally {
                    if (turn) lanes.release()
                }
                if (play.left <= 0) {
                    play.asked = false
                    shown = stand()
                }
            }
        }
    }
    val fog = remember(shown, foggy) { shown?.takeIf { foggy }?.let { blurred(it.asAndroidBitmap()).asImageBitmap() } }
    Canvas(modifier.size(size)) {
        val now = shown ?: return@Canvas
        // Whole and in the middle: the place may be a square, and the sticker is not.
        val by = minOf(this.size.width / now.width, this.size.height / now.height)
        val room = IntSize((now.width * by).roundToInt(), (now.height * by).roundToInt())
        val at = IntOffset((this.size.width.toInt() - room.width) / 2, (this.size.height.toInt() - room.height) / 2)
        drawImage(fog ?: now, dstOffset = at, dstSize = room, filterQuality = FilterQuality.Medium)
    }
}

/** A sticker is the whole letter. One of the program is only looked at. A picture can be kept for oneself. */
@Composable
fun Stuck(m: Letter, chat: Long, own: Boolean, hold: () -> Unit) {
    val core = core
    when (val body = m.content) {
        is Content.Sticker -> {
            val name = remember(body) { stickerName(body.set, body.number) }
            // A newer version of the program has more of them.
            if (name == null) return Text(body.emoji, Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.displayLarge)
            val spoken = stringResource(R.string.sticker_of, name)
            val play = remember(m.seq) { Play(ROUNDS) }
            Sticker(body, DpSize(SIDE, SIDE), play, Modifier.semantics { contentDescription = spoken }) { withContext(Dispatchers.Default) { ourSticker(body.set, body.number) } }
        }
        is Content.OwnSticker -> {
            val spoken = stringResource(R.string.sticker)
            val size = room(body.width, body.height)
            if (!body.ready) return Box(Modifier.size(size), Alignment.Center) { Moving(m, chat, 0) }
            // A picture from somebody may show anything. What one sends oneself is known.
            var clear by remember(m.seq) { mutableStateOf(own || !core.settings.blur) }
            val play = remember(m.seq) { Play(if (clear && body.ms > 0) ROUNDS else 0) }
            var asking by remember(m.seq) { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            // One's own is only looked at. Drawn over nothing: a ripple would show the corners of the square.
            val touched = if (own) Modifier else Modifier.combinedClickable(
                null, null, onClickLabel = stringResource(if (clear) R.string.pack_add else R.string.open),
                onLongClickLabel = stringResource(R.string.actions), onLongClick = hold,
            ) {
                if (clear) scope.launch { asking = core.ask { it.hasSticker(chat, m.seq) } == false }
                else {
                    clear = true
                    if (body.ms > 0) play.again()
                }
            }
            val words = LocalResources.current
            if (asking) Keeping({ asking = false }) {
                // It goes on when the chat is left: the panel must learn of it.
                core.scope.launch {
                    core.ask { it.addSticker(chat, m.seq) } ?: return@launch
                    core.sets++
                    core.say(words.getString(R.string.sticker_added))
                }
            }
            var since = -1
            Box(contentAlignment = Alignment.Center) {
                Sticker(
                    body.blob, size, play, Modifier.semantics { contentDescription = spoken }.then(touched),
                    core.ready(body.blob, CHATTED), !clear, { core.keep(since, body.blob, it) },
                ) {
                    since = core.emptied
                    core.ask { it.openSticker(chat, m.seq) }
                }
                if (m.percent != null) Moving(m, chat, 0, bare = true)
            }
        }
        else -> {}
    }
}

/** Asks whether to keep somebody's sticker. */
@Composable
private fun Keeping(close: () -> Unit, keep: () -> Unit) {
    if (core.hidden) return
    AlertDialog(
        close, { Main(stringResource(R.string.sticker_add)) { close(); keep() } },
        dismissButton = { Quiet(stringResource(R.string.cancel), onClick = close) },
        title = { Text(stringResource(R.string.sticker_add_sure)) },
        text = { Text(stringResource(R.string.sticker_add_about)) },
    )
}

/** No larger than others and no larger than it is. */
internal fun room(width: Int, height: Int): DpSize {
    val (w, h) = width.coerceAtLeast(1) to height.coerceAtLeast(1)
    val most = maxOf(w, h, SIDE.value.toInt())
    return DpSize(SIDE * (w.toFloat() / most), SIDE * (h.toFloat() / most))
}

/** Its word in the set, and the emoji that bring it up. A single one has neither. */
internal val StickerAbout.spoken @Composable get() = if (name.isEmpty()) stringResource(R.string.sticker) else "$name ${emoji.joinToString("")}"

/** One to choose. A tap sends it, and holding tells its name and plays it, or does [hold]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Pick(id: Any, words: String, side: Dp, rounds: Int, tap: (Play) -> Unit, hold: (() -> Unit)? = null, open: suspend () -> Reel?) {
    val hint = rememberTooltipState()
    val play = remember { Play(rounds) }
    LaunchedEffect(hint.isVisible) { if (hint.isVisible) play.again() }
    val removal = stringResource(R.string.remove)
    TooltipBox(TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above), { PlainTooltip { Text(words) } }, hint, enableUserInput = hold == null) {
        Box(
            Modifier.clip(RoundedCornerShape(16.dp)).combinedClickable(onLongClickLabel = removal.takeIf { hold != null }, onLongClick = hold) { tap(play) }
                .semantics { contentDescription = words }.padding(4.dp),
            Alignment.Center,
        ) { Sticker(id, DpSize(side, side), play, open = open) }
    }
}

/** What goes with the only emoji in the field. */
@Composable
fun Matching(fits: List<StickerFit>, send: (StickerPlace) -> Unit) = LazyRow(Modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    items(fits, { it.place.toString() }) { fit ->
        val core = core
        Pick(fit.place, fit.about.spoken, SMALL, 1, { send(fit.place) }) { core.ask { it.stickerAt(fit.place) } }
    }
}

/** What the others will see, before it is sent. */
@Composable
fun OwnSticker(file: Uri, close: () -> Unit, send: () -> Unit) {
    if (core.hidden) return
    val files: ContentResolver = LocalContext.current.contentResolver
    val look by produceState<Result<ImageBitmap>?>(null, file) {
        value = withContext(Dispatchers.IO) {
            try {
                Result.success(shrunk(files, file).asImageBitmap())
            } catch (e: IOException) {
                Result.failure(e)
            }
        }
    }
    AlertDialog(
        close, { if (look?.isSuccess == true) Main(stringResource(R.string.send)) { close(); send() } },
        dismissButton = { Quiet(stringResource(R.string.cancel), onClick = close) },
        title = { Text(stringResource(R.string.own_sticker)) },
        text = {
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                val now = look
                when {
                    now == null -> Waiting()
                    now.isFailure -> Text(stringResource(R.string.damaged))
                    else -> now.getOrThrow().let { Image(it, stringResource(R.string.sticker), Modifier.size(room(it.width, it.height))) }
                }
            }
        },
    )
}

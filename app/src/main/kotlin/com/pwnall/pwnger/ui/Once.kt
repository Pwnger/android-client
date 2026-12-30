package com.pwnall.pwnger.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import com.pwnall.pwnger.Core
import com.pwnall.pwnger.OURS
import com.pwnall.pwnger.Player
import com.pwnall.pwnger.R
import com.pwnall.pwnger.Talk
import com.pwnall.pwnger.Viewing
import com.pwnall.pwnger.audible
import com.pwnall.pwnger.blobUri
import com.pwnall.pwnger.waves
import uniffi.msgr.Content
import uniffi.msgr.Fate
import uniffi.msgr.Letter

/** A channel keeps everything for all its readers: nothing can vanish there. A story lives for a day as it is. */
fun Core.mayVanish(chat: Long) = chat != OURS && talks.value?.find { it.id == chat } !is Talk.Feed

/** Under another page it goes silently: nobody must find it empty on the way back. */
fun Core.leave(page: Page) {
    if (pages.last() == page) back() else pages.remove(page)
}

/** Turns «for one viewing» on and off for what is about to be sent. */
@Composable
fun OnceMark(on: Boolean, about: Int, change: (Boolean) -> Unit) {
    val core = core
    val words = LocalResources.current
    val turn by animateFloatAsState(if (on) 360f else 0f, spring(0.5f, 200f), label = "once")
    FilledTonalIconToggleButton(on, {
        change(it)
        if (it) core.say(words.getString(about))
    }) { Glyph(R.drawable.ic_counter_1, Modifier.graphicsLayer { rotationZ = turn }, stringResource(R.string.once)) }
}

/** An attachment for one viewing. Nothing of it can be seen in the chat, only what it is. */
@Composable
fun Sealed(m: Letter, chat: Long, hold: () -> Unit) {
    val core = core
    val waits = !m.outgoing && !m.content.savable
    val open = !m.outgoing && !m.spent && !waits
    val colors = MaterialTheme.colorScheme
    val state = stringResource(
        when {
            m.fate == Fate.FAILED || m.fate == Fate.CANCELLED || waits -> R.string.once
            open -> R.string.once_open
            m.outgoing -> R.string.once
            // Seen, or it did not come back with a backup.
            else -> R.string.once_gone
        },
    )
    val touch = if (!open) Modifier else Modifier.clip(RoundedCornerShape(18.dp)).combinedClickable(onLongClickLabel = stringResource(R.string.actions), onLongClick = hold) {
        core.go(Page.Once(chat, m.seq, m.content))
    }
    Row(touch.padding(6.dp).widthIn(min = 200.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        val (back, ink) = if (open) colors.primary to colors.onPrimary else colors.surfaceContainerHighest to colors.onSurfaceVariant
        Glyph(R.drawable.ic_counter_1, Modifier.background(back, CircleShape).padding(10.dp), tint = ink)
        Column(Modifier.weight(1f, false).padding(end = 8.dp)) {
            Text(LocalResources.current.gist(m.content), style = MaterialTheme.typography.titleSmall)
            // A big one is not loaded until the person agrees: they have to know what to.
            val size = when (val what = m.content) {
                is Content.Video -> what.size
                is Content.Circle -> what.size
                else -> 0
            }
            Text(if (waits && size > 0) "$state · ${size(size)}" else state, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (waits || m.percent != null) Moving(m, chat, 0, bare = true)
    }
}

/** The only time a one-time attachment is seen. It is already gone from the disk, and with this page it goes from memory. */
@Composable
fun OncePage(page: Page.Once) {
    Private()
    val core = core
    val context = LocalContext.current
    val silent = stringResource(R.string.no_sound)
    val viewing by produceState<Viewing?>(null) {
        // There is no second time: not opened while there is a call and nothing would be heard.
        if (page.content !is Content.Voice || context.audible()) value = core.view(page) else core.say(silent)
        if (value == null) core.leave(page)
    }
    WhileHere(page, page.chat, page.seq)
    // A dark screen closes the page, and that destroys the letter.
    Box(Modifier.fillMaxSize().background(Color.Black).keepScreenOn(), Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            val now = viewing
            if (now == null) Waiting() else when (val what = page.content) {
                is Content.Photo -> Glimpse(now, page)
                is Content.Voice -> Hearing(now, page)
                is Content.Place -> Found(now, page)
                is Content.Video -> Showing(now, page, what.width.coerceAtLeast(1).toFloat() / what.height.coerceAtLeast(1), false)
                else -> Showing(now, page, 1f, true)
            }
            Tap(R.drawable.ic_close, stringResource(R.string.close), Modifier.align(Alignment.TopStart).systemBarsPadding().padding(4.dp)) { core.leave(page) }
            Text(
                stringResource(if (page.content is Content.Voice) R.string.once_ending else R.string.once_closing),
                Modifier.align(Alignment.TopCenter).systemBarsPadding().padding(start = 56.dp, end = 56.dp, top = 18.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun Glimpse(now: Viewing, page: Page) {
    val core = core
    val photo by produceState<ImageBitmap?>(null) {
        value = core.picture(now)?.asImageBitmap()
        if (value == null) core.leave(page)
    }
    photo?.let { Zoomed(it) } ?: Waiting()
}

/** Plays at once, and when it is over there is nothing left to come back to. */
@Composable
private fun Hearing(now: Viewing, page: Page.Once) {
    val core = core
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = remember { Player(context, scope).also { now.onEnd(it::stop) } }
    var bars by remember { mutableStateOf(List(36) { 0f }) }
    var sound by remember { mutableStateOf<ByteArray?>(null) }
    fun play() {
        // Closed meanwhile: what was heard is already erased.
        sound?.takeIf { core.viewing === now }?.let { player.play(now.blob) { it } }
    }
    LaunchedEffect(Unit) {
        val (heard, drawn) = core.ask { s -> s.voice(now.blob).let { it to waves(it) } } ?: return@LaunchedEffect core.leave(page)
        now.onEnd { heard.fill(0) }
        bars = drawn
        sound = heard
        play()
    }
    LaunchedEffect(player.ended) { if (player.ended) core.leave(page) }
    val whole = (page.content as Content.Voice).ms
    Column(Modifier.padding(32.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
        Waves(bars, { player.progress }, Modifier.widthIn(max = 420.dp).fillMaxWidth().height(96.dp))
        Text(length((whole * (1 - player.progress)).toLong()), style = MaterialTheme.typography.headlineMedium)
        // A call or the headphones have broken it off: that is not listening, and it cannot be opened again.
        if (sound != null && player.playing == null && !player.ended) MorphButton(false, stringResource(R.string.play), R.drawable.ic_play_arrow, R.drawable.ic_stop, 56, ::play)
    }
}

@Composable
private fun BoxScope.Showing(now: Viewing, page: Page, ratio: Float, round: Boolean) {
    val core = core
    val broken = stringResource(R.string.cannot_play)
    val cinema = rememberCinema() ?: return
    LaunchedEffect(Unit) {
        now.onEnd(cinema::close)
        cinema.open(blobUri(now.blob))
        snapshotFlow { cinema.broken }.first { it }
        core.say(broken)
        core.leave(page)
    }
    Picture(cinema, if (round) Modifier.padding(24.dp).widthIn(max = 480.dp).aspectRatio(1f).clip(CircleShape) else Modifier.aspectRatio(ratio))
    Controls(cinema, cinema.length, Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(16.dp))
}

@Composable
private fun Found(open: Viewing, page: Page.Once) {
    val core = core
    val spot by produceState<Content.Spot?>(null) {
        value = core.ask { it.place(open.blob) } as? Content.Spot
        if (value == null) core.leave(page)
    }
    spot?.let { Surface(shape = MaterialTheme.shapes.extraLarge) { Box(Modifier.padding(12.dp)) { Pin(it) {} } } }
}

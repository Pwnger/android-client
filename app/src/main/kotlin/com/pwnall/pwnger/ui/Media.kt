package com.pwnall.pwnger.ui

import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.After
import com.pwnall.pwnger.CHATTED
import com.pwnall.pwnger.Cinema
import com.pwnall.pwnger.Clip
import com.pwnall.pwnger.ENTIRE
import com.pwnall.pwnger.LISTED
import com.pwnall.pwnger.OURS
import com.pwnall.pwnger.Player
import com.pwnall.pwnger.Quality
import com.pwnall.pwnger.R
import com.pwnall.pwnger.blobUri
import com.pwnall.pwnger.blurred
import com.pwnall.pwnger.slices
import com.pwnall.pwnger.stories
import com.pwnall.pwnger.storySize
import com.pwnall.pwnger.waves
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import uniffi.msgr.Content
import uniffi.msgr.Fate
import uniffi.msgr.Letter
import uniffi.msgr.largest
import uniffi.msgr.mostStories

/** The place of a photo is taken at once: otherwise the chat would jump under the hand. */
@Composable
private fun Modifier.frame(width: Int, height: Int): Modifier {
    val ratio = (width.coerceAtLeast(1).toFloat() / height.coerceAtLeast(1)).coerceIn(0.4f, 2.5f)
    return widthIn(max = 312.dp).heightIn(max = 360.dp).aspectRatio(ratio).clip(RoundedCornerShape(18.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
}

/** Shows a photo. `Result.failure` means the file is damaged, `null` that it is still being decoded. */
@Composable
fun picture(blob: Long, side: Int = ENTIRE): Result<ImageBitmap>? {
    val core = core
    // With another key alone the state would go on showing the photo before this one.
    return key(blob) {
        // Until the right one is there, a smaller one stands in its place.
        produceState(remember { core.ready(blob, LISTED)?.let { Result.success(it) } }) {
            value = core.picture(blob, side)?.let { Result.success(it) } ?: Result.failure(IOException())
        }.value
    }
}

@Composable
fun Photo(m: Letter, photo: Content.Photo, chat: Long, hold: () -> Unit) {
    val core = core
    val ready = if (photo.ready) picture(photo.blob, CHATTED) else null
    // A blurred one is opened by a tap: nobody makes it out over a shoulder.
    var clear by rememberSaveable { mutableStateOf(!core.settings.blur) }
    Box(Modifier.frame(photo.width, photo.height), Alignment.Center) {
        if (!photo.ready) return@Box Moving(m, chat, 0)
        AnimatedContent(ready to clear, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "photo") { (now, open) ->
            when {
                now == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { Waiting() }
                now.isFailure -> Text(stringResource(R.string.damaged), Modifier.padding(16.dp))
                else -> {
                    val whole = now.getOrThrow()
                    val image = if (open) whole else remember(whole) { blurred(whole.asAndroidBitmap()).asImageBitmap() }
                    val flight = if (open) Modifier.flies("photo-${photo.blob}") else Modifier
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Image(
                            image, stringResource(if (open) R.string.photo else R.string.photo_blurred),
                            Modifier.fillMaxSize().then(flight).combinedClickable(onLongClickLabel = stringResource(R.string.actions), onLongClick = hold) {
                                if (open) core.go(Page.Photo(chat, m.seq, photo.blob)) else clear = true
                            },
                            contentScale = ContentScale.Crop, filterQuality = FilterQuality.High,
                        )
                        if (m.percent != null) Over { Moving(m, chat, 0) }
                        else if (!open) Glyph(R.drawable.ic_visibility_off, Modifier.background(Color.Black.copy(alpha = 0.35f), CircleShape).padding(10.dp), tint = Color.White)
                    }
                }
            }
        }
    }
}

/** A photo as wide as the screen; a pinch zooms it. */
@Composable
fun Zoomed(photo: ImageBitmap, modifier: Modifier = Modifier) {
    val zoom = remember { Animatable(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        detectTransformGestures { _, pan, by, _ ->
            val next = (zoom.value * by).coerceIn(1f, 6f)
            val (x, y) = size.width * (next - 1) / 2 to size.height * (next - 1) / 2
            shift = Offset((shift.x + pan.x).coerceIn(-x, x), (shift.y + pan.y).coerceIn(-y, y))
            scope.launch { zoom.snapTo(next) }
        }
    }, Alignment.Center) {
        Image(photo, stringResource(R.string.photo), Modifier.aspectRatio(photo.width.toFloat() / photo.height).then(modifier).graphicsLayer {
            scaleX = zoom.value
            scaleY = zoom.value
            translationX = shift.x
            translationY = shift.y
        })
    }
}

/** Closes the page when its letter is deleted or its time is up. */
@Composable
fun WhileHere(page: Page, chat: Long, seq: Long, blob: Long? = null) {
    val core = core
    val here by remember { core.here(chat, seq) }.collectAsStateWithLifecycle(true)
    LaunchedEffect(here) {
        if (here) return@LaunchedEffect
        blob?.let(core::forget)
        core.leave(page)
    }
}

@Composable
fun PhotoPage(page: Page.Photo) {
    val core = core
    val save = saver()
    val blob = page.blob
    WhileHere(page, page.chat, page.seq, blob)
    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        picture(blob)?.getOrNull()?.let { Zoomed(it, Modifier.flies("photo-$blob")) }
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().systemBarsPadding().padding(4.dp), Arrangement.SpaceBetween) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
                Tap(R.drawable.ic_arrow_back, stringResource(R.string.back), onClick = core::back)
                Tap(R.drawable.ic_download, stringResource(R.string.to_phone)) { save(Content.Photo(blob, 0, 0, true)) }
            }
        }
    }
}

/** What has been deleted or has run out of its time must not sound on by itself, off the screen either. */
@Composable
fun HushGone(player: Player, chat: Long, also: () -> Unit = {}) {
    val core = core
    val heard = player.letter
    LaunchedEffect(heard) {
        if (heard == null) return@LaunchedEffect
        core.here(chat, heard).first { !it }
        // Something else may have been started meanwhile.
        if (player.letter != heard) return@LaunchedEffect
        player.stop()
        also()
    }
}

@Composable
fun Voice(m: Letter, voice: Content.Voice, chat: Long, player: Player) {
    val core = core
    val scope = rememberCoroutineScope()
    var bars by remember { mutableStateOf(List(36) { 0f }) }
    LaunchedEffect(voice.blob) {
        // The sound itself is not kept: in a long conversation it is tens of megabytes.
        core.ask { waves(it.voice(voice.blob)) }?.let { bars = it }
    }
    val on = player.playing == voice.blob
    Row(Modifier.padding(4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        val label = stringResource(if (on) R.string.stop else R.string.play)
        MorphButton(on, label, R.drawable.ic_play_arrow, R.drawable.ic_stop, 44) {
            // It would be heard in the recording that goes on below: the first tap ends that, and it waits by the field.
            core.studio.take?.takeIf { it.on }?.let { return@MorphButton it.end(After.Keep) }
            // By now another one may sound: what is drawn here is a moment old.
            if (player.playing == voice.blob) return@MorphButton player.stop()
            player.letter = m.seq
            player.play(voice.blob) { core.ask { it.voice(voice.blob) } }
        }
        Column {
            Waves(bars, { if (on) player.progress else 0f }, Modifier.size(170.dp, 30.dp))
            // With large letters, or when somebody has not got it, the time goes to the next line.
            FlowRow(Modifier.width(170.dp), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Text(length(voice.ms), style = MaterialTheme.typography.labelSmall)
                Foot(m, Modifier)
            }
        }
        if (m.percent != null) Moving(m, chat, 0, bare = true)
    }
}

/** The picture of a voice: the bars grow, and the fill floats along them with the sound. */
@Composable
fun Waves(bars: List<Float>, done: () -> Float, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val grown by animateFloatAsState(if (bars.any { it > 0 }) 1f else 0f, spring(0.6f, 120f), label = "waves")
    Canvas(modifier) {
        val step = size.width / bars.size
        fun draw(alpha: Float) = bars.forEachIndexed { i, level ->
            val half = (size.height * level * grown / 2).coerceAtLeast(1.5.dp.toPx())
            val x = step * (i + 0.5f)
            drawLine(color.copy(alpha = alpha), Offset(x, center.y - half), Offset(x, center.y + half), step * 0.55f, StrokeCap.Round)
        }
        // The share is read only here: a frame redraws this picture alone.
        val edge = size.width * done()
        clipRect(left = edge) { draw(0.38f) }
        clipRect(right = edge) { draw(1f) }
    }
}


/** White signs on a dark spot are readable on any picture. */
@Composable
private fun Over(content: @Composable () -> Unit) = Surface(shape = RoundedCornerShape(28.dp), color = Color.Black.copy(alpha = 0.55f), contentColor = Color.White, content = content)

@Composable
fun size(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** An attachment on its way: how much has passed, and a button that stops it or lets it go on. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Moving(m: Letter, chat: Long, size: Long, modifier: Modifier = Modifier, bare: Boolean = false) {
    val core = core
    val style = MaterialTheme.typography.bodyMedium
    if (m.fate == Fate.FAILED) return Text(stringResource(R.string.not_loaded), modifier.padding(12.dp), style = style)
    if (m.fate == Fate.CANCELLED) return Text(stringResource(R.string.given_up), modifier.padding(12.dp), style = style)
    val percent = m.percent ?: 0
    val part by animateFloatAsState(percent / 100f, spring(1f, 200f), label = "part")
    val (icon, label) = when {
        m.outgoing -> R.drawable.ic_close to R.string.cancel_sending
        m.held -> R.drawable.ic_download to R.string.download
        else -> R.drawable.ic_pause to R.string.pause
    }
    Row(modifier.padding(4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.size(48.dp), Alignment.Center) {
            if (!m.held || percent > 0) CircularWavyProgressIndicator({ part }, Modifier.matchParentSize())
            Tap(icon, stringResource(label)) {
                if (m.outgoing) core.scope.launch { if (core.ask { it.cancelSending(chat, m.seq) } != null) core.forgetAll() }
                else core.tell { it.hold(chat, m.seq, !m.held) }
            }
        }
        if (bare) return@Row
        val going = stringResource(if (m.outgoing) R.string.sending else R.string.loading)
        val text = listOfNotNull(stringResource(R.string.percent, percent).takeIf { !m.held || percent > 0 }, size(size).takeIf { size > 0 }).joinToString(" · ")
        Text(text, Modifier.padding(end = 12.dp).semantics { if (!m.held) contentDescription = "$going, $text" }, style = style)
    }
}

/** The first frame of a video, blurred if the person asked for it. */
@Composable
private fun Still(blob: Long, blur: Boolean, spoken: String, modifier: Modifier) {
    val core = core
    val frame by produceState<ImageBitmap?>(null, blob, blur) {
        value = core.frame(blob)?.let { if (blur) blurred(it.asAndroidBitmap()).asImageBitmap() else it }
    }
    Crossfade(frame, modifier.semantics { contentDescription = spoken }, label = "still") {
        if (it != null) Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest))
    }
}

/** A small picture of a story. It does not stay in memory: the story ends, and nothing would take it from there. */
@Composable
fun Thumb(scene: Content, modifier: Modifier) {
    val core = core
    val (blob, spoken) = when (scene) {
        is Content.Photo -> scene.blob to stringResource(R.string.photo)
        is Content.Video -> scene.blob to stringResource(R.string.video_of, length(scene.ms))
        is Content.Circle -> scene.blob to stringResource(R.string.circle_of, length(scene.ms))
        else -> return
    }
    DisposableEffect(blob) { onDispose { core.forget(blob) } }
    val shape = modifier.clip(if (scene is Content.Circle) CircleShape else RoundedCornerShape(10.dp))
    if (scene !is Content.Photo) return Still(blob, core.settings.blur, spoken, shape)
    val photo = picture(blob, CHATTED)?.getOrNull()
    val shown = remember(photo, core.settings.blur) { if (photo != null && core.settings.blur) blurred(photo.asAndroidBitmap()).asImageBitmap() else photo }
    Crossfade(shown, shape.semantics { contentDescription = spoken }, label = "thumb") {
        if (it != null) Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest))
    }
}

/** A circle plays right in the chat, one at a time. */
@Composable
fun Circle(m: Letter, circle: Content.Circle, chat: Long, cinema: Cinema, player: Player, hold: () -> Unit) {
    val core = core
    val uri = remember(circle.blob) { blobUri(circle.blob) }
    val here = circle.ready && cinema.now == uri && !cinema.broken
    val color = MaterialTheme.colorScheme.primary
    val side by animateDpAsState(if (here) 280.dp else 220.dp, spring(0.7f, 400f), label = "side")
    Box(Modifier.size(side), Alignment.Center) {
        Box(Modifier.matchParentSize().padding(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
            if (!circle.ready) return@Box Moving(m, chat, circle.size)
            Still(circle.blob, core.settings.blur, stringResource(R.string.circle_of, length(circle.ms)), Modifier.fillMaxSize())
            if (here) Picture(cinema, Modifier.fillMaxSize())
            val label = stringResource(if (here && cinema.playing) R.string.pause else R.string.play)
            Box(Modifier.fillMaxSize().combinedClickable(onClickLabel = label, onLongClickLabel = stringResource(R.string.actions), onLongClick = hold) {
                core.studio.take?.takeIf { it.on }?.let { return@combinedClickable it.end(After.Keep) }
                player.stop()
                player.letter = m.seq
                if (cinema.now == uri && !cinema.broken) cinema.toggle() else cinema.open(uri)
            })
            if (m.percent != null) Over { Moving(m, chat, circle.size) }
            else if (!here || !cinema.playing) Glyph(R.drawable.ic_play_arrow, Modifier.background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(12.dp).size(28.dp), tint = Color.White)
        }
        if (here) Canvas(Modifier.matchParentSize()) {
            val pen = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
            val part = cinema.ms.toFloat() / circle.ms.coerceAtLeast(1)
            drawArc(color, -90f, 360 * part.coerceIn(0f, 1f), false, Offset(pen.width / 2, pen.width / 2), Size(size.width - pen.width, size.height - pen.width), style = pen)
        }
        if (circle.ready && cinema.now == uri && cinema.broken) Over { Text(stringResource(R.string.cannot_play), Modifier.padding(12.dp)) }
    }
}

@Composable
fun Video(m: Letter, video: Content.Video, chat: Long, hold: () -> Unit) {
    val core = core
    Box(Modifier.frame(video.width, video.height), Alignment.Center) {
        if (!video.ready) return@Box Moving(m, chat, video.size)
        Still(video.blob, core.settings.blur, stringResource(R.string.video_of, length(video.ms)), Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().combinedClickable(onClickLabel = stringResource(R.string.play), onLongClickLabel = stringResource(R.string.actions), onLongClick = hold) {
            core.go(Page.Watch(chat, m.seq, video.blob, video.width, video.height))
        })
        if (m.percent != null) Over { Moving(m, chat, video.size) }
        else Glyph(R.drawable.ic_play_arrow, Modifier.background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(12.dp).size(32.dp), tint = Color.White)
        Text(
            length(video.ms), Modifier.align(Alignment.TopStart).padding(8.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
            Color.White, style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** A file is only kept here. It is never opened: that is for the person and other programs. */
@Composable
fun Document(m: Letter, file: Content.File, chat: Long, save: (Content) -> Unit) = Column(Modifier.widthIn(min = 220.dp).padding(6.dp)) {
    Row(Modifier.padding(6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Glyph(R.drawable.ic_draft, Modifier.background(MaterialTheme.colorScheme.secondaryContainer, CircleShape).padding(10.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        Column(Modifier.weight(1f, false)) {
            Text(file.name, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(size(file.size), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (!file.ready || m.percent != null) Moving(m, chat, 0)
    if (file.ready) Quiet(stringResource(R.string.to_phone)) { save(file) }
}

/** The usual controls: play, where we are, how long it is. */
@Composable
fun Controls(cinema: Cinema, length: Long, modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    MorphButton(cinema.playing, stringResource(if (cinema.playing) R.string.pause else R.string.play), R.drawable.ic_play_arrow, R.drawable.ic_pause, 48, cinema::toggle)
    val whole = length.coerceAtLeast(1).toFloat()
    val place = stringResource(R.string.place)
    // A recording runs from left to right in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Dial((cinema.ms / whole).coerceIn(0f, 1f), { cinema.seek((it * whole).toLong()) }, Modifier.weight(1f).semantics { contentDescription = place })
    }
    Text(length(cinema.ms), style = MaterialTheme.typography.labelLarge)
}

/** One player for one screen. */
@Composable
fun rememberCinema(): Cinema? {
    val core = core
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session = remember { core.session.value }
    val cinema = remember { session?.let { Cinema(context.applicationContext, it, scope) } }
    DisposableEffect(cinema) { onDispose { cinema?.close() } }
    LaunchedEffect(cinema) { core.visible.collect { if (!it) cinema?.pause() } }
    // Logged out while the app is off the screen, this page is not taken away until somebody comes back.
    LaunchedEffect(cinema) {
        core.session.first { it !== session }
        cinema?.close()
    }
    return cinema
}

/** A video across the whole screen. */
@Composable
fun WatchPage(page: Page.Watch) {
    val core = core
    WhileHere(page, page.chat, page.seq, page.blob)
    val cinema = rememberCinema() ?: return
    val save = saver()
    LaunchedEffect(cinema) { cinema.open(blobUri(page.blob)) }
    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Picture(cinema, Modifier.aspectRatio(page.width.coerceAtLeast(1).toFloat() / page.height.coerceAtLeast(1)))
            if (cinema.broken) Text(stringResource(R.string.cannot_play), Modifier.padding(32.dp), textAlign = TextAlign.Center)
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth().systemBarsPadding().padding(4.dp), Arrangement.SpaceBetween) {
                Tap(R.drawable.ic_arrow_back, stringResource(R.string.back), onClick = core::back)
                Tap(R.drawable.ic_download, stringResource(R.string.to_phone)) { save(Content.Video(page.blob, 0, 0, 0, 0, true)) }
            }
            Controls(cinema, cinema.length, Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(16.dp))
        }
    }
}

/** A chosen video before it is sent: how it looks and how strongly to compress it. */
@Composable
fun PreparePage(page: Page.Prepare) {
    val core = core
    val cinema = rememberCinema() ?: return
    val words = LocalResources.current
    var clip by remember { mutableStateOf<Clip?>(null) }
    var quality by rememberSaveable { mutableStateOf(Quality.Medium) }
    var once by rememberSaveable { mutableStateOf(false) }
    val tale = page.chat == OURS
    val advised by produceState(Long.MAX_VALUE) { if (!tale) value = core.ask { it.advised(page.chat) } ?: Long.MAX_VALUE }
    val free by produceState<Int?>(null) { if (tale) core.own().collect { value = mostStories() - it.size } }
    LaunchedEffect(cinema) {
        val found = core.clip(page.file)
        if (found == null) {
            core.say(words.getString(R.string.cannot_play))
            // Closed by the person meanwhile: what is open now is another page.
            if (core.pages.last() == page) core.back()
            return@LaunchedEffect
        }
        clip = found
        cinema.open(page.file, play = false)
    }
    Sheet(stringResource(if (tale) R.string.new_story else R.string.send_video)) {
        val now = clip ?: return@Sheet Box(Modifier.fillMaxWidth(), Alignment.Center) { Waiting() }
        Box(Modifier.fillMaxWidth().heightIn(max = 380.dp), Alignment.Center) {
            Picture(cinema, Modifier.aspectRatio(now.width.toFloat() / now.height).clip(MaterialTheme.shapes.large))
        }
        Controls(cinema, now.ms)
        if (tale) {
            val count = stories(now.ms)
            Note((if (count > 1) pluralStringResource(R.plurals.story_parts, count, count) + "\n" else "") + stringResource(R.string.story_size, size(storySize(now))))
            val room = free
            Warning(if (room != null && count > room) stringResource(R.string.story_many, room.coerceAtLeast(0)) else null)
            Main(stringResource(R.string.publish), Modifier.fillMaxWidth(), room != null && count <= room) {
                // Pressed twice by a screen reader: this page is on its way out already.
                if (core.pages.last() != page) return@Main
                core.studio.story(page.file, now)
                core.back()
            }
            return@Sheet
        }
        val label = stringResource(R.string.quality)
        // More points than the video has would change nothing.
        val choices = Quality.entries.filter { it.ordinal == 0 || it.short <= minOf(now.width, now.height) || it.ordinal == Quality.entries.indexOfLast { q -> q.short < minOf(now.width, now.height) } + 1 }
        if (quality !in choices) quality = choices.last()
        val weight = quality.size(now)
        Cards(label) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp)) {
                val chosen = "${minOf(quality.short, now.width, now.height)}p · ≈ ${size(weight)}"
                Text(chosen, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
                // With two of them a slider has no steps, and a screen reader could not move it.
                if (choices.size == 2) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (each in choices) FilterChip(each == quality, { quality = each }, { Text("${minOf(each.short, now.width, now.height)}p") })
                } else if (choices.size > 2) Dial(
                    choices.indexOf(quality).toFloat(), { quality = choices[it.roundToInt()] }, Modifier.semantics { contentDescription = label },
                    0f..choices.lastIndex.toFloat(), choices.size - 2,
                )
            }
        }
        val heavy = weight > largest()
        Warning(
            if (heavy) stringResource(R.string.too_big)
            else if (weight > advised) stringResource(R.string.heavy_about, size(weight), size(advised)) else null,
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (remember { core.mayVanish(page.chat) }) OnceMark(once, R.string.once_about) { once = it }
            Main(stringResource(R.string.send), Modifier.weight(1f), !heavy) {
                // Pressed twice by a screen reader: this page is on its way out already.
                if (core.pages.last() != page) return@Main
                core.studio.answered(page.chat, page.to)
                core.studio.video(page.chat, page.to, page.file, now, quality, once)
                core.back()
            }
        }
    }
}

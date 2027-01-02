package com.pwnall.pwnger.ui

import android.content.ClipData
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateSet
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.graphics.shapes.Morph
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.After
import com.pwnall.pwnger.Along
import com.pwnall.pwnger.Cinema
import com.pwnall.pwnger.Filmer
import com.pwnall.pwnger.Player
import com.pwnall.pwnger.R
import com.pwnall.pwnger.Studio
import com.pwnall.pwnger.Take
import com.pwnall.pwnger.Talk
import com.pwnall.pwnger.blobUri
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import uniffi.msgr.Address
import uniffi.msgr.Content
import uniffi.msgr.Fate
import uniffi.msgr.Letter
import uniffi.msgr.Standing
import uniffi.msgr.StickerFit
import uniffi.msgr.StickerPlace
import uniffi.msgr.Tale
import uniffi.msgr.Turned
import uniffi.msgr.brief
import uniffi.msgr.usualReactions

/** How many messages to show at once and how many to add when scrolling up. */
private const val STEP = 60

/** A message in the feed: the first of a day carries the date, consecutive ones from one person stick together. */
data class Item(val letter: Letter, val day: LocalDate?, val first: Boolean, val last: Boolean)

/** Newest to oldest: the feed grows from the bottom. */
fun rows(letters: List<Letter>, zone: ZoneId = ZoneId.systemDefault()): List<Item> {
    fun day(m: Letter) = Instant.ofEpochMilli(m.timeMs).atZone(zone).toLocalDate()
    fun together(a: Letter?, b: Letter?) = a != null && b != null && a.outgoing == b.outgoing && a.from == b.from &&
        day(a) == day(b) && b.timeMs - a.timeMs < 5 * 60_000
    return letters.mapIndexed { i, m ->
        val (before, after) = letters.getOrNull(i - 1) to letters.getOrNull(i + 1)
        Item(m, day(m).takeIf { before == null || day(before) != it }, !together(before, m), !together(m, after))
    }.asReversed()
}

/** One can write here. */
val Talk.ready
    get() = when (this) {
        is Talk.Person -> contact.confirmed && !contact.blocked
        is Talk.Crowd -> group.standing == Standing.MEMBER && !group.unsure
        is Talk.Feed -> channel.mine
    }

/** What goes on in the chat besides the messages themselves. */
private class Desk(at: Long?, val chat: Long, private val studio: Studio, val whole: SnapshotStateSet<Long>, open: MutableState<Panel?>) {
    /** The message being answered. */
    var reply
        get() = studio.replies[chat]
        set(value) {
            if (value == null) studio.replies.remove(chat) else studio.replies[chat] = value
        }

    /** The letters on the page. A chosen one keeps no name of its own: whoever wrote it may be hidden later. */
    var letters by mutableStateOf(emptyList<Letter>())

    /** The message to scroll to. */
    var aim by mutableStateOf(at)

    /** What is being typed. It outlives the field: a recording takes its place for a while. */
    val text = TextFieldState()

    /** How far the finger on the record button has gone up, from 0 to 1. */
    var lift by mutableFloatStateOf(0f)

    /** The recording goes for one viewing. The mark belongs to the recording that waits, not to this screen. */
    var once
        get() = studio.once[chat] == true
        set(value) = studio.once.set(chat, value)

    /** Gives the quoted letter to what is being sent and forgets it. */
    fun answer() = reply.also { reply = null }

    /** The same for a recording. The mark goes with it, but is not forgotten until it has gone: it may yet have to stay. */
    fun along() = Along(reply, once).also { reply = null }

    /** The recording has not gone. A letter chosen meanwhile stays. */
    fun back(along: Along) {
        reply = reply ?: along.reply
    }

    /** A language that has to be downloaded before the chosen letter can be translated. */
    var lacks by mutableStateOf<String?>(null)

    /** Letters whose hidden words have been uncovered. Until another page is opened. */
    val bare = mutableStateSetOf<Long>()

    /** A letter that is just growing to its full length. */
    var growing: Long? = null

    /** The pinned letters. */
    var pins by mutableStateOf(emptyList<Letter>())

    /** What is open instead of the keyboard, whether somebody types in it, and whether it goes away for the keyboard. */
    var panel by open
    var typing by mutableStateOf(false)
    var recalled by mutableStateOf(false)

    /** Closes the panel. The [keyboard] takes its place. */
    fun shut(keyboard: Boolean = false) {
        recalled = keyboard
        panel = null
        typing = false
    }

    /** The search is open. */
    var seeking by mutableStateOf(false)
    val sought = TextFieldState()

    fun close() {
        seeking = false
        sought.clearText()
    }
}

/** `at` is the message to open the chat at. */
@Composable
fun ChatPage(id: Long, at: Long?) {
    val core = core
    val talks by core.talks.collectAsStateWithLifecycle()
    val talk = talks?.find { it.id == id } ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = remember { Player(context, scope) }
    val studio = core.studio
    // Once is enough: back from another page, the person finds the chat where they have left it.
    var aimed by rememberSaveable { mutableStateOf(at == null) }
    // Long letters shown in full. Cut again while another page was open, they would move what is being read.
    val whole = rememberSaveable(saver = listSaver({ it.toList() }, { mutableStateSetOf(*it.toTypedArray()) })) { mutableStateSetOf<Long>() }
    // A set is opened from the panel and leads back to it.
    val open = rememberSaveable { mutableStateOf<Panel?>(null) }
    val desk = remember { Desk(at.takeIf { !aimed }, id, studio, whole, open) }
    desk.lacks?.let { Missing(it) { desk.lacks = null } }
    LaunchedEffect(desk.aim) { if (desk.aim == null) aimed = true }
    val cinema = rememberCinema() ?: return
    val (take, review) = taken(id)
    val returned = studio.returned[id]
    LaunchedEffect(returned) { if (returned != null) studio.returned.remove(id)?.let(desk::back) }
    // At once, also if the voice cannot be read: nobody would stop the circle when its letter goes.
    SideEffect { player.hush = cinema::pause }
    HushGone(player, id) { cinema.stop() }
    // A recording that has not gone yet is no letter, and it must not sound on either once the chat is hidden.
    LaunchedEffect(Unit) {
        core.talks.first { all -> all != null && all.none { it.id == id } }
        player.stop()
        cinema.stop()
    }
    DisposableEffect(player) {
        onDispose { player.stop() }
    }
    LaunchedEffect(Unit) { core.watch(id) { it.pinned(id) }.collect { desk.pins = it } }
    BackHandler(desk.seeking) { desk.close() }
    BackHandler(desk.panel != null) { desk.shut() }
    Scaffold(
        topBar = {
            Column {
                AnimatedContent(desk.seeking, label = "top") { if (it) Seek(id, desk) else Top(talk) { desk.seeking = true } }
                Pins(id, desk.pins, talk.ready) { desk.aim = it }
            }
        },
        bottomBar = { Bottom(talk, at, player, cinema, desk, take, review) },
    ) { room ->
        Box(Modifier.padding(room).fillMaxSize()) {
            // A damaged circle or one that can no longer be sent draws nothing, and the letters are in plain sight.
            val stage = if (take is Filmer) take else review?.takeIf { it.circle && !it.broken && talk.ready }
            // Under the sheet with the circle a screen reader must not find them either.
            Box(if (stage != null) Modifier.clearAndSetSemantics {} else Modifier) { Letters(talk, player, cinema, desk, stage != null) }
            AnimatedContent(stage, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "stage") {
                when (it) {
                    is Filmer -> Shooting(it)
                    is Review -> Screening(it, cinema)
                }
            }
            LockHint(take, desk.lift)
        }
    }
}

/** The search in a chat: from new messages to old ones. */
@Composable
private fun Seek(chat: Long, desk: Desk) {
    val core = core
    val words = desk.sought.string
    var chosen by remember(words) { mutableStateOf<Long?>(null) }
    val found by produceState<List<Long>?>(null, words) {
        delay(250)
        value = null
        // Letters come and disappear while the search is open.
        if (words.isNotBlank()) core.visible.collectLatest { here ->
            if (here) core.watch(chat) { it.search(words, chat).map { f -> f.letter.seq } }.collect {
                if (chosen !in it) chosen = it.firstOrNull()
                value = it
                delay(1_000)
            }
        }
    }
    val all = found.orEmpty()
    LaunchedEffect(chosen) { chosen?.let { desk.aim = it } }
    val place = all.indexOf(chosen).coerceAtLeast(0)
    val spoken = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
        SeekBar(desk.sought, desk::close) {
            if (all.isEmpty()) return@SeekBar
            Text("${place + 1}/${all.size}", spoken, style = MaterialTheme.typography.labelLarge)
            Tap(R.drawable.ic_keyboard_arrow_down, stringResource(R.string.older), Modifier.graphicsLayer { rotationZ = 180f }, place < all.lastIndex) { chosen = all[place + 1] }
            Tap(R.drawable.ic_keyboard_arrow_down, stringResource(R.string.newer), enabled = place > 0) { chosen = all[place - 1] }
        }
        // Under the field: beside it, large letters would leave no room for what is typed.
        if (found?.isEmpty() == true) Text(stringResource(R.string.not_found), spoken.fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 12.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Top(talk: Talk, seek: () -> Unit) {
    val core = core
    val words = LocalResources.current
    val more = stringResource(R.string.details)
    TopAppBar(
        navigationIcon = { Tap(R.drawable.ic_arrow_back, stringResource(R.string.back), onClick = core::back) },
        title = {
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable(onClickLabel = more) { core.go(Page.About(talk.id)) }.padding(4.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Face(talk, 42.dp, Modifier.flies("face-${talk.id}"))
                Column {
                    Text(words.title(talk), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    val standing = words.standing(talk)
                    if (standing.isNotEmpty()) AnimatedContent(standing, transitionSpec = {
                        (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
                    }, label = "standing") {
                        Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        actions = {
            val timer by remember { core.watch(talk.id) { it.timer(talk.id) } }.collectAsStateWithLifecycle(0)
            AnimatedVisibility(timer > 0, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                Tap(R.drawable.ic_timer, stringResource(R.string.fading)) { core.go(Page.About(talk.id)) }
            }
            Tap(R.drawable.ic_search, stringResource(R.string.search), onClick = seek)
        },
    )
}

/**
 * Whether there is something to report as read when the letters [now] are on the screen, the lowest one first: one that
 * was not there [before], or a lower end than [low]. A disappearing letter whose file has just come was not counted then,
 * and its time has to start.
 */
fun news(rows: List<Item>, now: List<Long>, before: Set<Long>, low: Long?): Boolean {
    // An invitation to a group has no letters, but it has a badge.
    if (now.isEmpty()) return rows.isEmpty() && low == null
    fun place(seq: Long?) = rows.indexOfFirst { it.letter.seq == seq }
    val due = rows.any { (m) ->
        val over = m.content.savable || m.content.seen || m.fate == Fate.FAILED || m.fate == Fate.CANCELLED
        m.seq in now && m.unseen && over
    }
    return due || now.any { it !in before } || place(now.first()) < place(low)
}

/** Somebody's disappearing letter whose time has not started. */
val Letter.unseen get() = !outgoing && lasts > 0 && dueMs == null

/** The file whose picture is kept in memory. */
private val Content.look
    get() = when (this) {
        is Content.Photo -> blob
        is Content.Video -> blob
        is Content.Circle -> blob
        is Content.OwnSticker -> blob
        else -> null
    }

/** Nothing has to come after such a letter before it can be read. */
private val Content.seen get() = this is Content.Text || this is Content.Spot || this is Content.Checklist || this is Content.Sticker ||
    (this as? Content.OwnSticker)?.ready == true || (this as? Content.Pack)?.ready == true

/** A finger may break it off: then the list stays where the person wants it, and the way is over all the same. */
private suspend fun LazyListState.jump(place: Int, inset: Int = 0) = try {
    scrollToItem(place, inset)
} catch (_: CancellationException) {
    currentCoroutineContext().ensureActive()
}

@Composable
private fun Letters(talk: Talk, player: Player, cinema: Cinema, desk: Desk, covered: Boolean) {
    val core = core
    val save = saver()
    val lost = stringResource(R.string.no_original)
    var limit by rememberSaveable { mutableIntStateOf(STEP) }
    val letters by remember(limit) { core.letters(talk.id, limit) }.collectAsStateWithLifecycle(null)
    val present by core.visible.collectAsStateWithLifecycle()
    // A circle being shot or looked through lies over the letters, and so may the curtain with the notifications.
    // Nor is it seen from the page above it, when that one only begins to go back under a finger.
    val foremost = (core.pages.last() as? Page.Chat)?.id == talk.id
    val visible = present && !covered && foremost && LocalWindowInfo.current.isWindowFocused
    val shown = letters ?: return
    SideEffect { desk.letters = shown }
    val rows = remember(shown) { rows(shown) }
    // The photos of letters that are gone, deleted or out of their time, do not stay in memory.
    val photos = remember(shown) { shown.mapNotNullTo(HashSet()) { it.content.look } }
    val before = remember { mutableSetOf<Long>() }
    LaunchedEffect(photos) {
        (before - photos).forEach(core::forget)
        before.clear()
        before += photos
    }
    // Nobody will see their time run out from another page.
    val fading by rememberUpdatedState(shown.filter { it.lasts > 0 })
    DisposableEffect(Unit) { onDispose { fading.forEach { it.content.look?.let(core::forget) } } }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Only messages that arrived while we watched come alive: old ones are already in place.
    val old = remember { mutableLongStateOf(shown.lastOrNull()?.seq ?: -1) }
    // Only what has been on the screen counts as read: letters below stay new and do not start to fade.
    // Invited to the same group once more: the badge is there again, but no letter.
    val standing = (talk as? Talk.Crowd)?.group?.standing
    var read by remember(standing) { mutableStateOf(emptySet<Long>()) }
    var newest by remember { mutableLongStateOf(0) }
    // The date and the gap above a letter may be on the screen while the letter itself is still below, and its reactions while it
    // is above.
    val dates = remember { mutableStateMapOf<Long, Int>() }
    val smiles = remember { mutableStateMapOf<Long, Int>() }
    val (gap, near) = with(LocalDensity.current) { GAP.roundToPx() to NEAR.roundToPx() }
    var low by remember(standing) { mutableStateOf<Long?>(null) }
    // The list itself remembers only the number of the row, and new letters may have come while another page was here.
    var stood by rememberSaveable { mutableStateOf<Long?>(null) }
    // How far into that letter: a long one takes several screens.
    var inset by rememberSaveable { mutableIntStateOf(0) }
    var back by remember { mutableStateOf(stood?.takeIf { rows.getOrNull(list.firstVisibleItemIndex)?.letter?.seq != it && desk.aim == null }?.also { desk.aim = it }) }
    LaunchedEffect(desk.aim == null) {
        // The row the list itself holds on to, not one that is only in the margin below it. At the very end there is
        // nothing to come back to: new letters have to be seen.
        if (desk.aim == null) snapshotFlow {
            val first = list.firstVisibleItemIndex
            val offset = list.firstVisibleItemScrollOffset
            list.layoutInfo.visibleItemsInfo.find { it.index == first && first + offset > 0 }?.key as? Long to offset
        }.collect { (seq, offset) -> stood = seq; inset = offset }
    }
    // On the way to a letter found by the search nothing is read yet, though the newest ones are laid out for a moment.
    val aiming = desk.aim != null
    LaunchedEffect(rows, visible, standing, aiming, gap, near) {
        // By the letters that have been laid out: the list already knows of a new one before it has made room for it.
        val places = rows.associateBy { it.letter.seq }
        dates.keys.retainAll(places.keys)
        smiles.keys.retainAll(places.keys)
        fun LazyListLayoutInfo.seen(row: LazyListItemInfo): Boolean {
            val item = places[row.key]
            val above = (if (item?.first == false) near else gap) + (dates[row.key].takeIf { _ -> item?.day != null } ?: 0)
            val below = smiles[row.key].takeIf { _ -> item?.letter?.reactions?.isEmpty() == false } ?: 0
            return crosses(row.offset + below, row.size - above - below, viewportStartOffset, viewportEndOffset)
        }
        if (visible && !aiming) snapshotFlow { list.layoutInfo.run { visibleItemsInfo.mapNotNull { row -> (row.key as? Long)?.takeIf { seen(row) } } } }.collectLatest { now ->
            if (!news(rows, now, read, low)) {
                // What is being translated depends on it, and how many have seen a post of a channel.
                core.ask { it.onScreen(talk.id, now) }
                return@collectLatest
            }
            // Not those that were here before: a photo may have been still loading when it was scrolled away.
            val last = maxOf(newest, now.maxOrNull() ?: 0)
            val end = now.firstOrNull() ?: 0
            if (core.ask { it.markRead(talk.id, end, last, now); true } != true) return@collectLatest
            // Without those that are gone: a chat may stay open for days.
            read = rows.mapNotNullTo(HashSet()) { row -> row.letter.seq.takeIf { it in read || it in now } }
            newest = last
            low = end
        }
    }
    // The quoted letter has been deleted or has disappeared: its text must not stay above the field.
    LaunchedEffect(desk.reply) {
        val quoted = desk.reply ?: return@LaunchedEffect
        core.here(talk.id, quoted).first { !it }
        // Another one may have been chosen meanwhile.
        if (desk.reply != quoted) return@LaunchedEffect
        desk.reply = null
        // Off the screen it may only have been hidden again.
        if (core.visible.value) core.say(lost)
    }
    // The newest letter when the list last stood at its end. Letters that come in a bunch break off the scrolling
    // to the ones before them, so the place is counted from here.
    var end by remember { mutableLongStateOf(shown.lastOrNull()?.seq ?: -1) }
    val latest by rememberUpdatedState(shown.lastOrNull()?.seq ?: -1)
    // Late letters take their places between the others, and the last one stays the same.
    val lines by rememberUpdatedState(rows)
    // A finger may break off that scrolling before it has begun: the bunch stays behind, the next letter must not pull down.
    LaunchedEffect(Unit) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) end = latest } }
    LaunchedEffect(shown.lastOrNull()?.seq) {
        // Nothing new: the person has come back from another page to where they were.
        if (latest == end) return@LaunchedEffect
        // Whoever moves the list goes first; then it is seen where they have stopped.
        snapshotFlow { list.isScrollInProgress }.first { !it }
        // More than a screen into a long letter is not its end either.
        val deep = list.firstVisibleItemScrollOffset > list.layoutInfo.viewportSize.height
        if (lines.isNotEmpty() && lines.follows(end, if (deep) Int.MAX_VALUE else list.firstVisibleItemIndex, talk.ours)) try {
            list.animateScrollToItem(0)
        } catch (_: CancellationException) {
            // By the next letter, which counts from the same place, or by the person, who stays where they want to be.
            currentCoroutineContext().ensureActive()
        }
        end = latest
    }
    val top by remember { derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - 5 } }
    LaunchedEffect(top, shown.size) { if (top && shown.size >= limit) limit += STEP }
    // The message reached from the search or by a quote: it flashes to be noticed.
    var lit by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(desk.aim, rows) {
        val seq = desk.aim ?: return@LaunchedEffect
        // Whoever moves the list goes first.
        snapshotFlow { list.isScrollInProgress }.first { !it }
        val place = rows.map { it.letter.seq }.place(seq, seq == back)
        if (place < 0) {
            val depth = core.ask { it.depth(talk.id, seq) } ?: 0
            if (depth > shown.size) {
                limit = maxOf(limit, depth + STEP / 2)
                return@LaunchedEffect
            }
            // All that are here have come after the letter that is gone: the last of them stood next to it.
            if (seq != back) core.say(lost) else if (rows.isNotEmpty()) list.jump(rows.lastIndex)
        } else if (seq == back) {
            list.jump(place, if (rows[place].letter.seq == seq) inset else 0)
        } else {
            list.jump(place, -list.layoutInfo.viewportSize.height / 3)
            lit = seq
        }
        back = null
        desk.aim = null
    }
    LaunchedEffect(lit) {
        delay(1200)
        lit = null
    }
    if (shown.isEmpty()) return Quietness(talk)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(horizontal = 12.dp, vertical = 8.dp), reverseLayout = true) {
            items(rows, { it.letter.seq }) { row ->
                val glow by animateColorAsState(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = if (lit == row.letter.seq) 0.6f else 0f), label = "lit")
                val tall = remember { IntArray(1) }
                val grows = Modifier.onSizeChanged {
                    val by = it.height - tall[0]
                    tall[0] = it.height
                    if (desk.growing != row.letter.seq || by <= 0) return@onSizeChanged
                    desk.growing = null
                    // The list holds on to the lower end, and the person reads on from where the letter was cut.
                    scope.launch { list.scrollBy(by.toFloat()) }
                }
                Column(Modifier.animateItem().then(grows).fillMaxWidth().drawBehind { drawRoundRect(glow, cornerRadius = CornerRadius(20.dp.toPx())) }) {
                    row.day?.let { key(row.letter.seq) { Day(row.letter.timeMs, Modifier.onSizeChanged { dates[row.letter.seq] = it.height }) } }
                    when (row.letter.content) {
                        Content.Joined, Content.Left, is Content.Timer, is Content.Called, is Content.Pinned -> Event(row.letter, talk) { desk.aim = it }
                        else -> Bubble(row, talk, player, cinema, desk, save, row.letter.seq > old.longValue) { smiles[row.letter.seq] = it.height }
                    }
                }
            }
        }
        val far by remember { derivedStateOf { list.firstVisibleItemIndex > 6 } }
        AnimatedVisibility(far, Modifier.align(Alignment.BottomEnd).padding(16.dp), scaleIn(spring(0.5f, 400f)) + fadeIn(), scaleOut() + fadeOut()) {
            SmallFloatingActionButton({ scope.launch { list.animateScrollToItem(0) } }, shape = CircleShape) {
                Glyph(R.drawable.ic_keyboard_arrow_down, spoken = stringResource(R.string.to_latest))
            }
        }
    }
}

/**
 * Where letter [seq] stands, the newest first. If it is gone, [near] gives the one above it; only then, as letters that
 * have overtaken each other do not stand by their numbers.
 */
internal fun List<Long>.place(seq: Long, near: Boolean): Int {
    val exact = indexOf(seq)
    return if (exact < 0 && near) indexOfFirst { it < seq } else exact
}

/** Whether a list with row [first] at its lower edge goes down. [end] was the newest letter when it stood there, -1 in an empty chat. In a channel of [ours] all of them are our own. */
internal fun List<Item>.follows(end: Long, first: Int, ours: Boolean = false): Boolean {
    // Only a new one of our own: the letters after it may have disappeared, and then it is the last one again. Whoever pins an
    // old letter goes on looking at it.
    if (end < 0 || any { (ours || it.letter.outgoing) && it.letter.seq > end && it.letter.content !is Content.Pinned }) return true
    // Not found: so much has come meanwhile that it is not among the rows, and its place is not known.
    return first <= map { it.letter.seq }.place(end, true).coerceAtLeast(0) + 2
}

/** An empty conversation says what to do next. */
@Composable
private fun Quietness(talk: Talk) = Column(
    Modifier.fillMaxSize().padding(40.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Face(talk, 96.dp)
    val text = when {
        talk is Talk.Person && talk.contact.expired -> R.string.expired
        talk is Talk.Person && !talk.contact.confirmed -> R.string.empty_awaiting
        talk is Talk.Feed && talk.channel.mine -> R.string.empty_mine
        talk is Talk.Feed -> R.string.empty_channel
        talk is Talk.Crowd && talk.group.standing != Standing.MEMBER -> null
        else -> R.string.empty_chat
    }
    if (text == null) Text(talk.name, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineLarge)
    else Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
private fun Day(ms: Long, modifier: Modifier) = Box(modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
    val format = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Text(DateUtils.formatDateTime(LocalContext.current, ms, format), Modifier.padding(horizontal = 14.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium)
    }
}

/** Above the first letter of a person. */
private val GAP = 10.dp

/** The same inside a run of letters by one person. */
private val NEAR = 3.dp

/** Whether some of the letter, without what stands above and below it, lies between the edges of the list, which grows upwards. With the keyboard in a low window there may be no room at all. */
internal fun crosses(offset: Int, size: Int, start: Int, end: Int) = maxOf(offset, start) < minOf(offset + size, end)

@Composable
private fun Event(m: Letter, talk: Talk, go: (Long) -> Unit) = Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), Alignment.Center) {
    val who = m.from ?: if (m.outgoing) stringResource(R.string.you) else LocalResources.current.title(talk)
    val pin = m.content as? Content.Pinned
    val leads = if (pin == null) Modifier else Modifier.clip(CircleShape).clickable(onClickLabel = stringResource(R.string.to_original)) { go(pin.seq) }.padding(horizontal = 14.dp, vertical = 6.dp)
    Text("$who: ${LocalResources.current.gist(m.content)}", leads, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
}

/** Whose message it is. */
@Composable
private fun author(outgoing: Boolean, from: String?, talk: Talk) =
    if (outgoing) stringResource(R.string.you) else from ?: LocalResources.current.title(talk)

@Composable
private fun Bubble(row: Item, talk: Talk, player: Player, cinema: Cinema, desk: Desk, save: (Content) -> Unit, fresh: Boolean, smiles: (IntSize) -> Unit) {
    val m = row.letter
    val colors = MaterialTheme.colorScheme
    // A message grows out of the corner it came from.
    val grown = remember { Animatable(if (fresh) 0.4f else 1f) }
    LaunchedEffect(Unit) { grown.animateTo(1f, spring(0.62f, 420f)) }
    val (big, small) = 22.dp to 7.dp
    val shape = if (m.outgoing) RoundedCornerShape(big, if (row.first) big else small, if (row.last) big else small, big)
    else RoundedCornerShape(if (row.first) big else small, big, big, if (row.last) big else small)
    val author = author(m.outgoing, m.from, talk)
    var picking by remember { mutableStateOf(false) }
    val pick = { picking = true }
    val reacts = if (talk is Talk.Feed) m.open else talk.ready
    // In a channel there is no one to reply to.
    val reply = { desk.reply = m.seq }.takeIf { talk !is Talk.Feed && talk.ready }
    val label = stringResource(if (reacts) R.string.react else R.string.actions)
    var deleting by remember { mutableStateOf(false) }
    var complaining by remember { mutableStateOf(false) }
    // Nobody complains of themselves.
    val report = { complaining = true }.takeIf { !m.outgoing && (talk as? Talk.Feed)?.channel?.mine != true }
    val held = Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { pick() }) }.semantics { onLongClick(label) { pick(); true } }
    val right = m.outgoing != (LocalLayoutDirection.current == LayoutDirection.Rtl)
    Column(Modifier.fillMaxWidth().swiped(reply).padding(top = if (row.first) GAP else NEAR), horizontalAlignment = if (m.outgoing) Alignment.End else Alignment.Start) {
        if (picking) Palette(m, talk.id, reacts, talk.ready, reply, save, desk, { deleting = true }, report) { picking = false }
        if (complaining) Complain { complaining = false }
        if (deleting) Erase(m, talk.id) { deleting = false }
        Surface(
            Modifier.widthIn(max = 320.dp).semantics(mergeDescendants = true) { contentDescription = author }.then(held).graphicsLayer {
                scaleX = grown.value
                scaleY = grown.value
                alpha = ((grown.value - 0.4f) * 3).coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(if (right) 1f else 0f, 1f)
            },
            shape, if ((m.content is Content.Circle || m.content is Content.Sticker || m.content is Content.OwnSticker) && !m.once) Color.Transparent else if (m.outgoing) colors.primaryContainer else colors.surfaceContainerLow,
        ) {
            Column(Modifier.padding(4.dp)) {
                if (row.first && !m.outgoing) m.from?.let {
                    Text(it, Modifier.padding(start = 10.dp, end = 10.dp, top = 4.dp), colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                }
                if (m.answers) m.quote.let { q ->
                    if (q == null) Quoted("", stringResource(R.string.no_original))
                    else Quoted(author(q.outgoing, q.from, talk), LocalResources.current.gist(q.content), Modifier.clickable(onClickLabel = stringResource(R.string.to_original)) { desk.aim = q.seq })
                }
                m.tale?.let { Told(m.outgoing, it) }
                val body = m.content
                if (body is Content.Text) {
                    if (m.tale?.reaction == true) {
                        Smile(body.words.text)
                        Foot(m, Modifier.align(Alignment.End))
                    } else Worded(m, body, desk, pick)
                } else {
                    Body(m, talk.id, m.outgoing || talk.ours, talk.ready, player, cinema, save, pick)
                    if (body !is Content.Voice || !body.ready || m.once) Foot(m, Modifier.align(Alignment.End))
                }
            }
        }
        // The list takes a row that has gone for another letter: with the same reactions nothing would be measured again. So with a date.
        if (m.reactions.isNotEmpty()) key(m.seq) { Reactions(m, talk.id, reacts, Modifier.onSizeChanged(smiles)) }
    }
}

/** Which story the letter is about. The picture is our own copy and ends together with the story. */
@Composable
private fun Told(ours: Boolean, tale: Tale) = Row(
    Modifier.padding(4.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)).padding(6.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    tale.scene?.let { Thumb(it, Modifier.size(44.dp, 60.dp)) }
    Text(
        LocalResources.current.about(ours, tale), Modifier.weight(1f, false).padding(end = 6.dp), MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

/** A smile in answer to a story is the whole letter. */
@Composable
private fun Smile(emoji: String) {
    val grown = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { grown.animateTo(1f, spring(0.4f, 300f)) }
    Text(emoji, Modifier.padding(horizontal = 10.dp).graphicsLayer { scaleX = grown.value; scaleY = grown.value }, style = MaterialTheme.typography.displaySmall)
}

/** A message is pulled aside to answer it. Either side will do. */
@Composable
private fun Modifier.swiped(reply: (() -> Unit)?): Modifier {
    if (reply == null) return this
    val scope = rememberCoroutineScope()
    val hand = LocalHapticFeedback.current
    val now by rememberUpdatedState(reply)
    val pulled = remember { Animatable(0f) }
    val arrow = painterResource(R.drawable.ic_reply)
    val color = MaterialTheme.colorScheme.primary
    val spoken = stringResource(R.string.reply)
    return semantics { customActions = listOf(CustomAccessibilityAction(spoken) { now(); true }) }.pointerInput(Unit) {
        val edge = 56.dp.toPx()
        var at = 0f
        fun done(count: Boolean) {
            if (count && abs(at) >= edge) now()
            at = 0f
            scope.launch { pulled.animateTo(0f, spring(0.6f, 500f)) }
        }
        detectHorizontalDragGestures(onDragEnd = { done(true) }, onDragCancel = { done(false) }) { change, by ->
            change.consume()
            val next = (at + by * 0.7f).coerceIn(-edge * 1.3f, edge * 1.3f)
            // A click under the finger: it can be let go from here.
            if (abs(at) < edge && abs(next) >= edge) hand.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            at = next
            scope.launch { pulled.snapTo(at) }
        }
    }.drawBehind {
        val part = (abs(pulled.value) / 56.dp.toPx()).coerceIn(0f, 1f)
        if (part == 0f) return@drawBehind
        val side = 24.dp.toPx() * part
        val x = if (pulled.value > 0) 4.dp.toPx() else size.width - side - 4.dp.toPx()
        translate(x, (size.height - side) / 2) { with(arrow) { draw(Size(side, side), part, ColorFilter.tint(color)) } }
    }.absoluteOffset { IntOffset(pulled.value.toInt(), 0) }
}

/** The message being answered: whose and what about. */
@Composable
private fun Quoted(who: String, what: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Column(
        Modifier.padding(4.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)).then(modifier)
            .drawBehind { 3.dp.toPx().let { drawRect(color, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - it else 0f, 0f), Size(it, size.height)) } }.widthIn(min = 96.dp).padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
    ) {
        if (who.isNotEmpty()) Text(who, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        Text(what, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
    }
}

private fun toggle(core: com.pwnall.pwnger.Core, chat: Long, m: Letter, emoji: String) {
    val mine = m.reactions.any { it.mine && it.emoji == emoji }
    core.tell { it.react(chat, m.seq, if (mine) "" else emoji) }
}

/** Reactions under a message: one's own is highlighted, a tap puts the same one or removes one's own. */
@Composable
private fun Reactions(m: Letter, chat: Long, ours: Boolean, modifier: Modifier) = FlowRow(
    modifier.widthIn(max = 320.dp).offset(y = (-5).dp).padding(horizontal = 8.dp).animateContentSize(), Arrangement.spacedBy(4.dp), Arrangement.spacedBy(4.dp),
) {
    val core = core
    val colors = MaterialTheme.colorScheme
    for (r in m.reactions) key(r.emoji) {
        val grown = remember { Animatable(0.3f) }
        LaunchedEffect(r.mine, r.count) { grown.animateTo(1f, spring(0.35f, 500f), if (grown.value == 1f) 4f else 0f) }
        val spoken = "${stringResource(R.string.react)}: ${r.emoji} ${r.count}"
        val back by animateColorAsState(if (r.mine) colors.secondaryContainer else colors.surfaceContainerHigh, label = "mine")
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Surface(
                selected = r.mine, enabled = ours, onClick = { toggle(core, chat, m, r.emoji) },
                modifier = Modifier.graphicsLayer { scaleX = grown.value; scaleY = grown.value }, shape = CircleShape, color = back, border = BorderStroke(2.dp, colors.background),
            ) {
                Row(Modifier.padding(horizontal = 9.dp, vertical = 5.dp).clearAndSetSemantics { contentDescription = spoken }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    Text(r.emoji, style = MaterialTheme.typography.bodyMedium)
                    if (r.count > 1) Rolling(r.count, MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** A number that rolls over to the next one. */
@Composable
private fun Rolling(count: Int, style: TextStyle, color: Color = Color.Unspecified) = AnimatedContent(brief(count), transitionSpec = {
    (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
}, label = "count") { Text(it, color = color, style = style) }

/** Choosing a reaction above a message: the emoji pop out one after another. */
@Composable
private fun Palette(m: Letter, chat: Long, reacts: Boolean, pins: Boolean, reply: (() -> Unit)?, save: (Content) -> Unit, desk: Desk, erase: () -> Unit, report: (() -> Unit)?, close: () -> Unit) {
    val core = core
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val copied = stringResource(R.string.copied)
    val usual = remember { usualReactions() }
    var all by remember { mutableStateOf(false) }
    val lift = with(LocalDensity.current) { -60.dp.roundToPx() }
    if (core.hidden) return
    Popup(if (m.outgoing) Alignment.TopEnd else Alignment.TopStart, IntOffset(0, lift), close, PopupProperties(focusable = true)) {
        Surface(Modifier.padding(4.dp), RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
            // Under a post of a channel stand only the usual ones: with a free choice one could write to its readers.
            val few = m.views != null
            if (all && !few) Board(Modifier.widthIn(max = 344.dp).height(360.dp).padding(top = 4.dp), m.reactions.filter { it.mine }.map { it.emoji }.toSet()) { emoji ->
                toggle(core, chat, m, emoji)
                close()
            } else FlowRow(Modifier.widthIn(max = 344.dp).padding(4.dp).animateContentSize(spring(0.8f, 500f)), itemVerticalAlignment = Alignment.CenterVertically) {
                val short = m.reactions.find { it.mine }?.emoji.let { listOfNotNull(it) + usual }.distinct().take(if (all) usual.size else 5)
                if (reacts) short.forEachIndexed { i, emoji ->
                    key(emoji) {
                        Choice(emoji, i, m.reactions.any { it.mine && it.emoji == emoji }) {
                            toggle(core, chat, m, emoji)
                            close()
                        }
                    }
                }
                if (reacts && !all) Tap(R.drawable.ic_add_reaction, stringResource(R.string.more_reactions)) { all = true }
                if (reply != null) Tap(R.drawable.ic_reply, stringResource(R.string.reply)) { reply(); close() }
                if (m.content.savable && !m.once) Tap(R.drawable.ic_download, stringResource(R.string.to_phone)) { save(m.content); close() }
                val pinned = desk.pins.any { it.seq == m.seq }
                if (pins) Tap(if (pinned) R.drawable.ic_keep_off else R.drawable.ic_push_pin, stringResource(if (pinned) R.string.unpin_letter else R.string.pin_letter)) {
                    core.tell { it.pinLetter(chat, m.seq, !pinned) }
                    close()
                }
                val text = m.content as? Content.Text
                if (text != null && !m.outgoing && m.tale?.reaction != true) {
                    val back = m.turned == Turned.TRANSLATED
                    Tap(if (back) R.drawable.ic_undo else R.drawable.ic_translate, stringResource(if (back) R.string.show_original else R.string.translate)) {
                        core.scope.launch {
                            // What is missing is asked for on the page of this chat, if it is still there.
                            if (back) core.ask { it.showOriginal(chat, m.seq, true) } else core.ask { it.translate(chat, m.seq) }?.let { desk.lacks = it }
                        }
                        close()
                    }
                }
                val veil = text?.words?.marks?.any { it.hidden } == true && m.seq !in desk.bare
                if (veil) Tap(R.drawable.ic_visibility, stringResource(R.string.show_hidden)) { desk.bare += m.seq; close() }
                // What is covered is not given away by a copy either, nor by what the system shows of it.
                val words = text?.run { if (veil) veiled else words.text } ?: (m.content as? Content.Spot)?.point ?: (m.content as? Content.Checklist)?.list?.lines
                if (words != null) {
                    Tap(R.drawable.ic_content_copy, stringResource(R.string.copy)) {
                        // The dialog will close before the system accepts the text.
                        core.scope.launch {
                            clipboard.setClipEntry(ClipData.newPlainText("", words).toClipEntry())
                            core.say(copied)
                        }
                        close()
                    }
                }
                if (report != null) Tap(R.drawable.ic_warning, stringResource(R.string.report)) { report(); close() }
                Tap(R.drawable.ic_delete, stringResource(R.string.delete_here)) { erase(); close() }
            }
        }
    }
}

/** Deletes the letter and its file on this phone only. */
@Composable
private fun Erase(m: Letter, chat: Long, close: () -> Unit) {
    val core = core
    val talks by core.talks.collectAsStateWithLifecycle()
    val post = (talks?.find { it.id == chat } as? Talk.Feed)?.channel?.mine == true
    val about = if (post) R.string.delete_post else if (m.outgoing && m.fate != Fate.DELIVERED) R.string.delete_going else R.string.delete_here_about
    Sure(stringResource(R.string.delete_here), stringResource(about), stringResource(R.string.delete), close) {
        core.scope.launch { if (core.ask { it.removeLetter(chat, m.seq) } != null) core.forgetAll() }
    }
}

@Composable
fun Choice(emoji: String, place: Int, mine: Boolean, pick: () -> Unit) {
    val grown = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(place * 25L)
        grown.animateTo(1f, spring(0.45f, 420f))
    }
    val back = if (mine) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    Box(Modifier.size(48.dp).clip(CircleShape).background(back).selectable(mine, role = Role.Button, onClick = pick), Alignment.Center) {
        Text(emoji, Modifier.graphicsLayer { scaleX = grown.value; scaleY = grown.value }, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun Body(m: Letter, chat: Long, own: Boolean, may: Boolean, player: Player, cinema: Cinema, save: (Content) -> Unit, hold: () -> Unit) {
    if (m.once) return Sealed(m, chat, hold)
    when (val body = m.content) {
        is Content.Photo -> Photo(m, body, chat, hold)
        is Content.Voice -> if (body.ready) Voice(m, body, chat, player) else Moving(m, chat, 0)
        is Content.Circle -> Circle(m, body, chat, cinema, player, hold)
        is Content.Video -> Video(m, body, chat, hold)
        is Content.File -> Document(m, body, chat, save)
        is Content.Spot -> Pin(body, hold)
        is Content.Checklist -> Points(m, body.list, chat, may, hold)
        is Content.Sticker, is Content.OwnSticker -> Stuck(m, chat, own, hold)
        is Content.Pack -> PackLetter(m, body, chat, own, hold)
        is Content.Text, is Content.Place, is Content.Timer, is Content.Called, is Content.Pinned, Content.Joined, Content.Left -> {}
    }
}

/** The time goes to the end of the last line if there is room: a short reply stays short. Of a very long letter only the beginning is seen. */
@Composable
private fun Worded(m: Letter, body: Content.Text, desk: Desk, hold: () -> Unit) {
    // The finger is followed by an older run of this function: both have to see the same layout.
    val laid = remember { arrayOfNulls<TextLayoutResult>(1) }
    var leaving by remember { mutableStateOf<Address?>(null) }
    leaving?.let { Leaving(it, chat = desk.chat) { leaving = null } }
    val cut = body.short?.takeIf { m.seq !in desk.whole }
    val said = cut ?: body.words
    val hidden = remember(said) { said.marks.filter { it.hidden } }
    val covered = if (m.seq in desk.bare) emptyList() else hidden
    // An address that is cut in two would lead elsewhere, and a hidden one must not be told.
    val links = remember(said, covered) { body.links.filter { l -> l.end <= said.text.length && covered.none { it.start < l.end && l.start < it.end } } }
    val show = stringResource(R.string.show_hidden)
    val uncover = { desk.bare += m.seq }
    val text: @Composable () -> Unit = {
        val place = Modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 5.dp).links(links, { laid[0] }, hold, covered, show, uncover) { leaving = it }
        // By signs, not by units: one that is covered may take less room than it took itself.
        val veiled = { if (cut == null) body.veiled else body.veiled.run { substring(0, offsetByCodePoints(0, cut.text.codePointCount(0, cut.text.length))) } }
        val quiet = if (covered.isEmpty()) Modifier else Modifier.clearAndSetSemantics { this.text = AnnotatedString(veiled()) }
        Text(
            marked(said.text, desk.sought.string.trim(), said.marks, links), place.turns(m.turned).then(quiet).veiled(hidden, covered.isNotEmpty()) { laid[0] },
            onTextLayout = { laid[0] = it }, style = MaterialTheme.typography.bodyLarge,
        )
    }
    if (cut != null) return Column {
        text()
        Text(
            stringResource(R.string.in_full),
            Modifier.clip(RoundedCornerShape(12.dp)).clickable { desk.growing = m.seq; desk.whole += m.seq }.padding(horizontal = 10.dp, vertical = 12.dp),
            MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge,
        )
        Foot(m, Modifier.align(Alignment.End))
    }
    Layout({
        text()
        Foot(m, Modifier)
    }) { (words, time), room ->
        val loose = room.copy(minWidth = 0, minHeight = 0)
        val wide = words.measure(loose)
        val foot = time.measure(loose)
        val end = laid[0]?.run {
            val last = lineCount - 1
            val left = getParagraphDirection(getLineStart(last)) == ResolvedTextDirection.Rtl
            // Written against the direction of the program, a message ends where the others begin: there is no place for the time.
            if (left != (layoutDirection == LayoutDirection.Rtl)) null
            else 10.dp.roundToPx() + (if (left) size.width - getLineLeft(last) else getLineRight(last)).toInt()
        } ?: room.maxWidth
        val beside = end + foot.width <= room.maxWidth
        val width = if (beside) maxOf(wide.width, end + foot.width) else maxOf(wide.width, foot.width)
        val height = if (beside) wide.height else wide.height + foot.height - 4.dp.roundToPx()
        layout(width, height) {
            wide.placeRelative(0, 0)
            foot.placeRelative(width - foot.width, height - foot.height)
        }
    }
}

/** Other words have taken the place of these: they come out of a mist. */
@Composable
private fun Modifier.turns(now: Turned): Modifier {
    val before = remember { arrayOf(now) }
    val clear = remember(now) { Animatable(if (before[0] == now) 1f else 0f).also { before[0] = now } }
    LaunchedEffect(clear) { clear.animateTo(1f, spring(1f, 120f)) }
    return graphicsLayer { alpha = clear.value }
}

@Composable
fun Foot(m: Letter, modifier: Modifier) = Row(
    modifier.padding(start = 10.dp, end = 8.dp, top = 1.dp, bottom = 3.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    if (m.lasts > 0) Ring(m, color)
    if (m.turned == Turned.TRANSLATED) Glyph(R.drawable.ic_translate, Modifier.size(13.dp), stringResource(R.string.translated), color)
    m.views?.let { count ->
        val spoken = stringResource(R.string.views, count)
        Row(Modifier.clearAndSetSemantics { contentDescription = spoken }, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
            Glyph(R.drawable.ic_visibility, Modifier.size(13.dp), null, color)
            Rolling(count, MaterialTheme.typography.labelSmall, color)
        }
    }
    if (m.missed > 0) Text(stringResource(R.string.missed, m.missed), color = color, style = MaterialTheme.typography.labelSmall)
    val time = DateUtils.formatDateTime(LocalContext.current, m.timeMs, DateUtils.FORMAT_SHOW_TIME)
    Text(time, color = color, style = MaterialTheme.typography.labelSmall)
    if (m.outgoing) Ticks(m.fate)
}

/** How long a message has left: the ring melts along with the lifetime. */
@Composable
private fun Ring(m: Letter, color: Color) {
    val spoken = stringResource(R.string.lasts, LocalResources.current.span(m.lasts))
    val core = core
    val left by produceState(1f, m.dueMs, m.lasts) {
        val due = m.dueMs ?: return@produceState
        while (true) {
            // Without a viewer the phone is not woken for nothing.
            core.visible.first { it }
            value = ((due - System.currentTimeMillis()) / 1000f / m.lasts).coerceIn(0f, 1f)
            delay((m.lasts * 10L).coerceIn(1000, 60_000))
        }
    }
    val shown by animateFloatAsState(left, spring(1f, 60f), label = "left")
    Canvas(Modifier.size(12.dp).semantics { contentDescription = spoken }) {
        val pen = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color.copy(alpha = 0.3f), size.minDimension / 2 - pen.width / 2, style = pen)
        drawArc(color, -90f, -360 * shown, false, Offset(pen.width / 2, pen.width / 2), Size(size.width - pen.width, size.height - pen.width), style = pen)
    }
}

/** The fate of a message: clock, one tick, two. The ticks are drawn as if by a pen. */
@Composable
private fun Ticks(fate: Fate) {
    val word = stringResource(
        when (fate) {
            Fate.WAITING, Fate.RECEIVED -> R.string.waiting
            Fate.SENT -> R.string.sent
            Fate.DELIVERED -> R.string.delivered
            Fate.FAILED -> R.string.failed
            Fate.CANCELLED -> R.string.given_up
        },
    )
    val drawn = fate == Fate.SENT || fate == Fate.DELIVERED
    val first by animateFloatAsState(if (drawn) 1f else 0f, spring(1f, 300f), label = "sent")
    val second by animateFloatAsState(if (fate == Fate.DELIVERED) 1f else 0f, spring(1f, 220f), label = "delivered")
    val rest = MaterialTheme.colorScheme.onSurfaceVariant
    val color by animateColorAsState(if (fate == Fate.DELIVERED) MaterialTheme.colorScheme.primary else rest, label = "tick")
    Box(Modifier.size(18.dp, 12.dp).semantics { contentDescription = word }, Alignment.Center) {
        AnimatedVisibility(!drawn, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            if (fate == Fate.FAILED || fate == Fate.CANCELLED) Glyph(R.drawable.ic_error, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.error)
            else Glyph(R.drawable.ic_schedule, Modifier.size(12.dp), tint = rest)
        }
        Canvas(Modifier.fillMaxSize()) {
            val pen = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun tick(at: Float, part: Float) {
                if (part <= 0f) return
                val (w, h) = size.width / 18 to size.height / 12
                val whole = Path().apply {
                    moveTo((at + 1) * w, 6.5f * h)
                    lineTo((at + 4.5f) * w, 10 * h)
                    lineTo((at + 11) * w, 2.5f * h)
                }
                val measure = PathMeasure().apply { setPath(whole, false) }
                val piece = Path().also { measure.getSegment(0f, measure.length * part, it) }
                drawPath(piece, color, style = pen)
            }
            tick(0f, first)
            tick(5f, second)
        }
    }
}

/** A shape halfway between two others. */
class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress)
        path.transform(Matrix().apply { scale(size.width, size.height) })
        return Outline.Generic(path)
    }
}

/** A button with two faces: the shape flows, the icon changes with a turn. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MorphButton(on: Boolean, label: String, off: Int, then: Int, size: Int, click: () -> Unit) {
    val morph = remember { Morph(MaterialShapes.Circle.normalized(), MaterialShapes.Cookie7Sided.normalized()) }
    val part by animateFloatAsState(if (on) 1f else 0f, spring(0.45f, 260f), label = "morph")
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(if (on) colors.secondary else colors.primary, label = "back")
    val ink by animateColorAsState(if (on) colors.onSecondary else colors.onPrimary, label = "ink")
    Surface(click, Modifier.size(size.dp).semantics { contentDescription = label; role = Role.Button }, shape = MorphShape(morph, part.coerceIn(0f, 1f)), color = back, contentColor = ink) {
        AnimatedContent(on, transitionSpec = {
            (scaleIn(spring(0.5f, 400f), 0.2f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.2f) + fadeOut())
        }, contentAlignment = Alignment.Center, label = "icon") {
            Box(Modifier.fillMaxSize(), Alignment.Center) { Glyph(if (it) then else off, Modifier.size((size * 0.46f).dp)) }
        }
    }
}

private enum class Mode { Write, Record, Review, Answer, Silent }

@Composable
private fun Bottom(talk: Talk, at: Long?, player: Player, cinema: Cinema, desk: Desk, take: Take?, review: Review?) {
    val core = core
    val studio = core.studio
    val words = LocalResources.current
    val mode = when {
        talk is Talk.Crowd && talk.group.standing == Standing.INVITED -> Mode.Answer
        !talk.ready -> Mode.Silent
        take != null -> Mode.Record
        review != null -> Mode.Review
        else -> Mode.Write
    }
    // Removed from the group while recording: the microphone must not outlive its buttons.
    LaunchedEffect(talk.ready, review, take) {
        if (talk.ready) return@LaunchedEffect
        take?.stop()
        if (review == null) return@LaunchedEffect
        if (player.playing == review.blob) player.stop()
        if (cinema.now == blobUri(review.blob)) cinema.stop()
    }
    val text = desk.text
    // No writing before the draft is loaded: it would land on top of the typed text.
    var ready by remember { mutableStateOf(false) }
    var loaded by remember { mutableIntStateOf(-1) }
    LaunchedEffect(talk.id, core.given) {
        val turn = core.given
        var draft = core.draft(talk.id)
        // Not read: writing now would land on top of it.
        while (draft == null) {
            delay(1_000)
            core.visible.first { it }
            draft = core.draft(talk.id)
        }
        text.put(draft)
        ready = true
        loaded = turn
        snapshotFlow { text.words }.drop(1).collect { core.keepDraft(talk.id, it) }
    }
    // While this page slides away, another one is open already, maybe of the same chat, and that one answers for its own field.
    if (loaded == core.given && core.pages.lastOrNull() == Page.Chat(talk.id, at)) DisposableEffect(talk.id) {
        val mine = talk.id to { text.words }
        core.editor = mine
        onDispose { if (core.editor === mine) core.editor = null }
    }
    val start = recording(talk.id)
    val sending = remember { Work(core.scope) }
    fun send() {
        val now = text.words
        // The field is cleared only when the message is in the database.
        val to = desk.reply
        sending.run {
            val flight = core.send(talk.id, to, now) ?: return@run
            if (desk.reply == to) desk.reply = null
            text.sent(flight)
        }
    }
    val mark: @Composable () -> Unit = { if (talk !is Talk.Feed) OnceMark(desk.once, R.string.once_voice_about) { desk.once = it; studio.look(talk.id) } }
    val circle = core.settings.circle
    val press = when {
        take?.locked == true -> Press(R.drawable.ic_send, stringResource(R.string.send), { take.end(After.Send, desk::along) }, about = take)
        review?.broken == false && take == null -> Press(R.drawable.ic_send, stringResource(R.string.send), {
            player.stop()
            cinema.stop()
            studio.send(talk.id, desk.along(), review.cut, review.inset)
        }, about = review.blob)
        mode == Mode.Write && text.text.isNotBlank() -> Press(R.drawable.ic_send, stringResource(R.string.send), ::send)
        else -> Press(
            if (circle) R.drawable.ic_videocam else R.drawable.ic_mic, stringResource(if (circle) R.string.to_voice else R.string.to_circle),
            tap = {
                core.settings.circle = !circle
                core.say(words.getString(if (circle) R.string.hold_voice else R.string.hold_circle))
            },
            hold = {
                player.stop()
                cinema.stop()
                start()
            },
            release = { end -> studio.take?.end(end) { if (end == After.Send) desk.along() else null } },
            lock = { studio.take?.locked = true },
        )
    }
    // Where nobody can write now, there is nothing to choose for.
    LaunchedEffect(mode) { if (mode != Mode.Write) desk.shut() }
    fun stick(at: StickerPlace, instead: String?) = sending.run {
        val (to, now) = desk.reply to text.words
        // Something else has been typed since it was offered, or it is the second tap of a double one and the emoji has gone.
        if (instead != null && now.text != instead) return@run
        val flight = core.stick(talk.id, to, at, now.takeIf { instead != null }) ?: return@run
        if (desk.reply == to) desk.reply = null
        // It goes instead of the emoji that has brought it up.
        text.sent(flight)
    }
    Surface(color = MaterialTheme.colorScheme.background) { Column {
        // The keyboard takes its room first: on a phone on its side the rest has to do with what is left.
        Column(Modifier.weight(1f, false).padding(horizontal = 12.dp, vertical = 8.dp)) {
            val fits by produceState("" to emptyList<StickerFit>(), ready, core.sets) {
                // No emoji is longer: there is nothing to ask about.
                snapshotFlow { text.string.takeIf { ready && it.length <= 40 }.orEmpty() }.collectLatest { now -> value = now to (if (now.isBlank()) emptyList() else core.ask { it.matchingStickers(now) }.orEmpty()) }
            }
            // While the row goes away it keeps what it showed.
            var offered by remember { mutableStateOf(fits) }
            if (fits.second.isNotEmpty()) offered = fits
            // None of it must push the field off the screen: where there is little room, its end is seen and the rest can be scrolled to.
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState(), reverseScrolling = true)) {
                Column(Modifier.heightIn(max = 168.dp).verticalScroll(rememberScrollState())) {
                    for (making in studio.makings) if (making.chat == talk.id) key(making) { Preparing(making) }
                }
                if (talk.ready) Replying(talk, desk)
                Appear(mode == Mode.Write && fits.second.isNotEmpty()) { key(offered.second) { Matching(offered.second) { stick(it, offered.first) } } }
            }
            val slide = (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { it / 2 } + fadeOut())
            AnimatedContent(mode.takeIf { it == Mode.Answer || it == Mode.Silent }, transitionSpec = { slide }, label = "bottom") { closed ->
                when (closed) {
                    Mode.Answer -> Answer(talk)
                    Mode.Silent -> Silence(talk)
                    else -> Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnimatedContent(mode, Modifier.weight(1f), { slide }, label = "line") { now ->
                            when (now) {
                                Mode.Record -> take?.let { Recording(it, mark) { it.end(After.Keep) } }
                                Mode.Review -> review?.let { Reviewing(it, player, cinema, mark) { cinema.stop(); player.stop(); studio.drop(talk.id) } }
                                else -> Writer(talk.id, desk, ready)
                            }
                        }
                        // A damaged recording has to be thrown away first, and until then there is nothing to press.
                        if (review?.broken != true) Trigger(press, take) { desk.lift = it }
                    }
                }
            }
        }
        Tray(desk.panel, desk.typing, desk.recalled) { panel ->
            Pages(panel, { desk.panel = it }) {
                if (panel == Panel.Smiles) Board(Modifier.fillMaxSize(), hunt = { desk.typing = it }, end = { Tap(R.drawable.ic_backspace, stringResource(R.string.erase_sign)) { if (ready) text.rub() } }, choose = { if (ready) text.insert(it) })
                else Stickers(Modifier.fillMaxSize()) { stick(it, null) }
            }
        }
    } }
}

/** What is being answered: seen above the field until it is sent or given up. */
@Composable
private fun Replying(talk: Talk, desk: Desk) {
    val now = desk.reply
    // As it is in the chat now: it may be out of its time since it was chosen. While the bar goes away, it keeps the old message.
    val found = desk.letters.find { it.seq == now }
    var last by remember { mutableStateOf<Letter?>(null) }
    if (now != null) last = found
    Appear(now != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(R.drawable.ic_reply, Modifier.padding(horizontal = 8.dp), tint = MaterialTheme.colorScheme.primary)
            // Nobody has read the letters yet, or it is too far above to be among them.
            val m = last
            Box(Modifier.weight(1f)) { Quoted(if (m == null) "" else author(m.outgoing, m.from, talk), if (m == null) "…" else LocalResources.current.gist(m.content)) }
            Tap(R.drawable.ic_close, stringResource(R.string.no_reply)) { desk.reply = null }
        }
    }
}

@Composable
private fun Writer(chat: Long, desk: Desk, ready: Boolean) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(desk.reply) { if (desk.reply != null) focus.requestFocus() }
    // The draft lives in the encrypted database. It does not get into the screen state: the system stores that.
    val text = desk.text
    val keyboard = LocalSoftwareKeyboardController.current
    val touch = remember { MutableInteractionSource() }
    // Whoever touches the words wants to type.
    LaunchedEffect(Unit) { touch.interactions.collect { if (it is PressInteraction.Press && desk.panel != null) desk.shut(true) } }
    fun show(panel: Panel) {
        desk.panel = panel
        keyboard?.hide()
    }
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(verticalAlignment = Alignment.Bottom) {
            PanelSwitch(desk.panel != null, Modifier.padding(4.dp), { show(Panel.Stickers) }) {
                if (desk.panel == null) show(Panel.Smiles) else {
                    desk.shut(true)
                    focus.requestFocus()
                    keyboard?.show()
                }
            }
            val hint = stringResource(R.string.message)
            BasicTextField(
                text,
                Modifier.emphasis(text, LocalResources.current).weight(1f).heightIn(min = 56.dp).padding(end = if (text.text.isEmpty()) 0.dp else 16.dp, top = 17.dp, bottom = 16.dp).focusRequester(focus).semantics { contentDescription = hint },
                readOnly = !ready,
                textStyle = MaterialTheme.typography.bodyLarge.copy(MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                lineLimits = TextFieldLineLimits.MultiLine(1, 6),
                interactionSource = touch,
                decorator = { inner ->
                    if (text.text.isEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                    inner()
                },
            )
            // With text typed there is no icon: a miss on it would lead away from the message.
            Attach(chat, text.text.isEmpty(), desk::answer)
        }
    }
}

/** A group invitation: until consent the members do not know about us. */
@Composable
private fun Answer(talk: Talk) {
    val core = core
    var me by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { core.ask { it.myName() }?.let { if (me.isEmpty()) me = it } }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        // With large letters or half of a screen it does not fit.
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Text(LocalResources.current.standing(talk), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.accept_about), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.accept_codes), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            Field(me, stringResource(R.string.group_me)) { me = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Main(stringResource(R.string.join), enabled = me.isNotBlank()) { core.tell { it.joinGroup(talk.id, me) } }
                Quiet(stringResource(R.string.decline)) {
                    core.visit()
                    core.tell { it.declineGroup(talk.id) }
                }
            }
        }
    }
}

/** Why one cannot write here. */
@Composable
private fun Silence(talk: Talk) {
    val text = when {
        talk is Talk.Feed && talk.channel.broken -> stringResource(R.string.broken_about)
        talk is Talk.Feed -> stringResource(R.string.read_only)
        talk is Talk.Person && talk.contact.blocked -> stringResource(R.string.person_blocked)
        else -> LocalResources.current.standing(talk)
    }
    val core = core
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            if (talk is Talk.Person && talk.contact.blocked) Quiet(stringResource(R.string.unblock)) { core.tell { it.block(talk.id, false) } }
            if (talk is Talk.Crowd && talk.group.unsure) Quiet(stringResource(R.string.members_title)) { core.go(Page.About(talk.id)) }
        }
    }
}

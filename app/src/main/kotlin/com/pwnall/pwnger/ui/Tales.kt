package com.pwnall.pwnger.ui

import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.After
import com.pwnall.pwnger.Cinema
import com.pwnall.pwnger.Core
import com.pwnall.pwnger.Filmer
import com.pwnall.pwnger.OURS
import com.pwnall.pwnger.Player
import com.pwnall.pwnger.R
import com.pwnall.pwnger.TALES
import com.pwnall.pwnger.Talk
import com.pwnall.pwnger.blobUri
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import uniffi.msgr.Content
import uniffi.msgr.Loading
import uniffi.msgr.Own
import uniffi.msgr.Story
import uniffi.msgr.Words
import uniffi.msgr.usualReactions

/** How long a photo stays on the screen. */
private const val PHOTO_MS = 6_000L

/** The same story after the list has been read anew. */
private val Story.key get() = id.toHexString()

/** A ring around a face: a piece for every story, a bright one for each that has not been [seen]. */
@Composable
fun Halo(seen: List<Boolean>, label: String, open: () -> Unit, face: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(seen.size) {
        drawn.snapTo(0f)
        drawn.animateTo(1f, spring(0.9f, 50f))
    }
    val fresh = seen.count { !it }
    val spoken = if (fresh > 0) "$label, " + pluralStringResource(R.plurals.stories_new, fresh, fresh) else label
    Box(
        Modifier.size(52.dp).clip(CircleShape).clickable(onClick = open).semantics { contentDescription = spoken }.drawBehind {
            val pen = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
            val whole = 360f / seen.size
            // The round ends stick out of the arc by half of the pen.
            val gap = if (seen.size == 1) 0f else minOf(14f, whole / 2)
            seen.forEachIndexed { i, over ->
                drawArc(
                    if (over) colors.outlineVariant else colors.primary, -90 + i * whole + gap / 2, (whole - gap) * drawn.value, false,
                    Offset(pen.width / 2, pen.width / 2), Size(size.width - pen.width, size.height - pen.width), style = pen,
                )
            }
        }, Alignment.Center,
    ) { face() }
}

/** Our living stories, above the chats. */
@Composable
fun Ours(own: List<Own>, modifier: Modifier) {
    val core = core
    val touch = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth().clip(pressable(touch, 20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(touch, androidx.compose.material3.ripple()) { core.go(Page.Own) }.padding(14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp), Alignment.Center) { Glyph(R.drawable.ic_web_stories, tint = MaterialTheme.colorScheme.primary) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.own_stories), style = MaterialTheme.typography.titleMedium)
            Text(progress(own.last()), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Where a story of ours is, and once it is there, how many have seen it. */
@Composable
private fun progress(story: Own) = story.percent?.takeIf { it < 100 }?.let { stringResource(R.string.story_going, it) }
    ?: stringResource(R.string.story_seen, story.seen.size, story.people)

/** The stories of a contact one after another. Only the one on the screen is loaded, and only then does its author learn of it. */
@Composable
fun TalePage(page: Page.Tale) = Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
    val core = core
    val talks by core.talks.collectAsStateWithLifecycle()
    val all by remember { core.stories() }.collectAsStateWithLifecycle(null)
    // Hidden again, the chat is no longer in the list, and so are its stories.
    val talk = talks?.find { it.id == page.contact } as? Talk.Person ?: return@Box
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        val tales = all?.filter { it.contact == page.contact }
        if (tales == null) Waiting() else Tales(page, talk, tales)
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun BoxScope.Tales(page: Page.Tale, talk: Talk.Person, tales: List<Story>) {
    val core = core
    val over = stringResource(R.string.story_over)
    var now by rememberSaveable { mutableStateOf((tales.firstOrNull { !it.seen } ?: tales.firstOrNull())?.key) }
    val at = tales.indexOfFirst { it.key == now }
    LaunchedEffect(at < 0) {
        // Its day is over or its author has taken it back. The page may already be closing for another reason.
        if (at >= 0) return@LaunchedEffect
        if (core.pages.last() == page) core.say(over)
        core.leave(page)
    }
    val tale = tales.getOrNull(at) ?: return
    val focus = LocalFocusManager.current
    fun go(by: Int) {
        // On its way out already: nothing new is to be loaded or counted as seen.
        if (core.pages.last() != page) return
        // Another field begins there, and one in focus would bring back the keyboard that was closed.
        focus.clearFocus()
        val next = tales.getOrNull(at + by)
        if (next != null) now = next.key else if (by > 0) core.leave(page)
    }
    val cinema = rememberCinema() ?: return
    val visible by core.visible.collectAsStateWithLifecycle()
    // Something of the system may lie on top, and the app is still visible then.
    val here = visible && LocalWindowInfo.current.isWindowFocused && core.pages.last() == page
    // The words belong to the story they were typed under, and so does their way: whoever turns the page and comes back sends them once.
    val texts = remember { mutableMapOf<String, Pair<TextFieldState, Work>>() }
    val (text, sends) = texts.getOrPut(tale.key) { TextFieldState() to Work(core.scope) }
    // Not the focus: it stays in the field when the keyboard is closed.
    val typing by rememberUpdatedState(WindowInsets.isImeVisible)
    var held by remember { mutableStateOf(false) }
    // Drawn on the screen: a story that could not be shown has not been seen.
    var drawn by remember(tale.key) { mutableStateOf(false) }
    var ms by remember(tale.key) { mutableLongStateOf(0) }
    val still = held || typing || !here || text.text.isNotEmpty()
    // Whoever listens to a screen reader turns the pages alone.
    val alone by rememberUpdatedState(aloud())
    val content = tale.content
    val photo = content is Content.Photo
    // The list may change under a gesture or a timer that has begun.
    val turn by rememberUpdatedState { by: Int -> go(by) }
    // The disk may refuse, and then nothing comes by itself.
    var refused by remember(tale.key) { mutableStateOf(false) }
    val work = rememberWork()
    fun open() = work.run { refused = core.ask { it.openStory(page.contact, tale.id); true } == null }
    val state = if (refused && tale.state == Loading.No) Loading.Failed else tale.state
    LaunchedEffect(tale.key) { if (tale.state == Loading.No) refused = core.ask { it.openStory(page.contact, tale.id); true } == null }
    LaunchedEffect(tale.key, drawn && here) { if (drawn && here && !tale.seen) core.tell { it.watchStory(page.contact, tale.id) } }
    LaunchedEffect(tale.key, drawn, still, alone) {
        if (!photo || !drawn || still || alone) return@LaunchedEffect
        // By the clock, not by an animation: with animations turned off in the system it would be over at once.
        while (ms < PHOTO_MS) {
            // Away from the screen nothing is composed, so [still] does not know of it.
            core.visible.first { it }
            delay(50)
            ms += 50
        }
        turn(1)
    }
    // A film sees to it by itself. Loading ends by itself too, one way or the other.
    val runs = state == Loading.No || state is Loading.Comes || photo && drawn && !still && !alone
    val left = LocalLayoutDirection.current == LayoutDirection.Rtl
    val spoken = stringResource(R.string.stories_of, talk.name) + ", ${at + 1}/${tales.size}"
    val (following, former) = stringResource(R.string.next_story) to stringResource(R.string.previous_story)
    Box(
        (if (runs) Modifier.keepScreenOn() else Modifier).fillMaxSize().semantics {
            contentDescription = spoken
            onClick(following) { go(1); true }
            customActions = listOf(CustomAccessibilityAction(former) { go(-1); true })
        }.pointerInput(tales.size, at) {
            detectTapGestures(
                onPress = {
                    // The gesture itself may be cut short.
                    try {
                        tryAwaitRelease()
                    } finally {
                        held = false
                    }
                },
                onLongPress = { held = true },
            ) {
                val from = if (left) size.width - it.x else it.x
                if (typing) focus.clearFocus() else turn(if (from < size.width / 3) -1 else 1)
            }
        }, Alignment.Center,
    ) {
        when (state) {
            Loading.No -> Waiting()
            is Loading.Comes -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Waiting()
                Text(stringResource(R.string.percent, state.percent))
            }
            Loading.Failed -> Column(Modifier.padding(32.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                Text(stringResource(R.string.story_failed), textAlign = TextAlign.Center)
                Second(stringResource(R.string.try_again)) { open() }
            }
            Loading.Ready -> Scene(content, cinema) { drawn = true }
        }
    }
    val film = content.film.takeIf { tale.state == Loading.Ready }
    LaunchedEffect(film, still) {
        if (film == null) return@LaunchedEffect
        // Paused when the person has left, it goes on when they are back.
        if (still) cinema.pause() else core.visible.collect { if (it) cinema.play() }
    }
    LaunchedEffect(tale.key) {
        val before = cinema.ends
        snapshotFlow { cinema.ends }.first { it != before }
        if (!alone) turn(1)
    }
    Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.35f)).systemBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(4.dp)) {
            for (i in tales.indices) Box(Modifier.weight(1f).heightIn(min = 3.dp).drawBehind {
                val part = if (i < at) 1f else if (i > at) 0f else if (photo) ms.toFloat() / PHOTO_MS else cinema.ms.toFloat() / cinema.length.coerceAtLeast(1)
                val corner = CornerRadius(size.height / 2)
                drawRoundRect(Color.White.copy(alpha = 0.35f), cornerRadius = corner)
                val done = size.width * part.coerceIn(0f, 1f)
                drawRoundRect(Color.White, Offset(if (left) size.width - done else 0f, 0f), Size(done, size.height), corner)
            })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Face(talk, 40.dp)
            Column(Modifier.weight(1f)) {
                Text(talk.name, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                Text(clock(tale.timeMs), style = MaterialTheme.typography.bodySmall)
            }
            Tap(R.drawable.ic_close, stringResource(R.string.close)) { core.leave(page) }
        }
    }
    // A reaction pressed while one story gives way to the next must not go to the next.
    key(tale.key) { Replies(page.contact, tale, text, sends, Modifier.align(Alignment.BottomCenter)) }
}

/** The answers go to the chat with the author. */
@Composable
private fun Replies(contact: Long, tale: Story, text: TextFieldState, work: Work, modifier: Modifier) {
    val core = core
    val focus = LocalFocusManager.current
    val sent = stringResource(R.string.story_sent)
    // Another story may be here by the time it has gone.
    var here by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { here = false } }
    val usual = remember { usualReactions().take(6) }
    fun answer(words: Words, smile: Boolean) = work.run {
        core.ask { it.answerStory(contact, tale.id, words, smile) } ?: return@run
        // shortcut: what is typed in place of an answer on its way and begins with the same letters loses them, call `see` if it ever matters
        if (!smile) text.sent(Core.Flight(words).apply { gone = true })
        if (here) focus.clearFocus()
        core.say(sent)
    }
    Column(modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.35f)).systemBarsPadding().imePadding().padding(12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Row { usual.forEachIndexed { i, emoji -> Choice(emoji, i, false) { answer(Words(emoji), true) } } }
        Row(Modifier.widthIn(max = 640.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
            val hint = stringResource(R.string.story_reply)
            Surface(Modifier.weight(1f), RoundedCornerShape(28.dp), Color.White.copy(alpha = 0.16f), Color.White) {
                BasicTextField(
                    text, Modifier.emphasis(text, LocalResources.current).heightIn(min = 48.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 13.dp).semantics { contentDescription = hint },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(Color.White), cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences), lineLimits = TextFieldLineLimits.MultiLine(1, 4),
                    decorator = { inner ->
                        if (text.text.isEmpty()) Text(hint, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyLarge)
                        inner()
                    },
                )
            }
            if (text.text.isNotBlank()) Tap(R.drawable.ic_send, stringResource(R.string.send)) { answer(text.words, false) }
        }
    }
}

/** The file of a video or a circle. */
private val Content.film
    get() = when (this) {
        is Content.Video -> blob
        is Content.Circle -> blob
        else -> null
    }

/** A story on the whole screen: a photo, a video or a circle. [drawn] is called when it is really there. */
@Composable
private fun Scene(content: Content, cinema: Cinema, drawn: () -> Unit) {
    val core = core
    if (content is Content.Photo) {
        val photo = picture(content.blob)
        // Its day is over soon, and nothing else would take it out of memory.
        DisposableEffect(content.blob) { onDispose { core.forget(content.blob) } }
        val image = photo?.getOrNull()
        if (image != null) {
            Image(image, stringResource(R.string.photo), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            LaunchedEffect(image) { drawn() }
        } else if (photo == null) Waiting() else Text(stringResource(R.string.damaged), Modifier.padding(32.dp))
        return
    }
    val film = content.film ?: return
    val uri = remember(film) { blobUri(film) }
    LaunchedEffect(film) {
        cinema.open(uri)
        snapshotFlow { cinema.now == uri && cinema.playing }.first { it }
        drawn()
    }
    DisposableEffect(film) { onDispose { cinema.stop() } }
    val shape = if (content is Content.Video) Modifier.aspectRatio(content.width.coerceAtLeast(1).toFloat() / content.height.coerceAtLeast(1))
    else Modifier.padding(24.dp).widthIn(max = 480.dp).aspectRatio(1f).clip(CircleShape)
    Picture(cinema, shape)
    if (cinema.broken) Text(stringResource(R.string.cannot_play), Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 24.dp, vertical = 12.dp), textAlign = TextAlign.Center)
}

/** Our stories: how to publish one, who sees them, and who has seen each. */
@Composable
fun OwnPage() {
    val core = core
    val own by remember { core.own() }.collectAsStateWithLifecycle(emptyList())
    val readers by remember { core.watch(TALES) { it.readers() } }.collectAsStateWithLifecycle(null)
    val photo = photoPicker { read -> if (core.session.value != null) core.go(Page.Edit(OURS, null, read = read)) }
    val video = rememberErrand(ActivityResultContracts.PickVisualMedia()) { file ->
        if (file != null && core.session.value != null) core.go(Page.Prepare(OURS, null, file))
    }
    Sheet(stringResource(R.string.stories), stringResource(R.string.stories_about)) {
        Cards(stringResource(R.string.new_story)) {
            Line(stringResource(R.string.photo), icon = R.drawable.ic_image, onClick = photo)
            Line(stringResource(R.string.video), stringResource(R.string.story_video_about), R.drawable.ic_movie, {
                video.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            })
            Line(stringResource(R.string.circle), icon = R.drawable.ic_videocam, onClick = { core.go(Page.Shoot) })
        }
        Cards {
            val count = readers?.let { pluralStringResource(R.plurals.story_readers, it, it) }.orEmpty()
            Line(stringResource(R.string.audience), count, R.drawable.ic_visibility, { core.go(Page.Audience) })
        }
        for (making in core.studio.makings) if (making.chat == OURS && !making.face) androidx.compose.runtime.key(making) { Preparing(making) }
        if (own.isNotEmpty()) Text(stringResource(R.string.own_stories), Modifier.padding(start = 12.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        for (story in own.asReversed()) androidx.compose.runtime.key(story.seq) { Published(story) }
    }
}

/** One of our stories. A tap on the count tells who has seen it. */
@Composable
private fun Published(story: Own) {
    val core = core
    var asked by remember { mutableStateOf(false) }
    Cards {
        val open = stringResource(R.string.open_story)
        Line(progress(story), clock(story.timeMs), onClick = { core.go(Page.Viewers(story.seq)) }.takeIf { story.seen.isNotEmpty() }, face = {
            Box(Modifier.clickable(onClickLabel = open) { core.go(Page.Mine(story.seq)) }) { Thumb(story.content, Modifier.size(56.dp, 76.dp)) }
        }) { Tap(R.drawable.ic_delete, stringResource(R.string.delete_story)) { asked = true } }
    }
    if (asked) Sure(stringResource(R.string.delete_story_title), stringResource(R.string.delete_story_about), stringResource(R.string.delete), { asked = false }) {
        core.tell { it.dropStory(story.seq) }
    }
}

/** Everybody who has seen a story of ours. A tap opens the chat, and the way back from it leads to the list of chats. */
@Composable
fun ViewersPage(page: Page.Viewers) {
    val core = core
    val own by remember { core.own() }.collectAsStateWithLifecycle(null)
    val talks by core.talks.collectAsStateWithLifecycle()
    val text = secret()
    val words = text.string.trim()
    val story = own?.find { it.seq == page.seq }
    LaunchedEffect(own == null, story == null) { if (own != null && story == null) core.leave(page) }
    val all = remember(story, talks) {
        val known = talks.orEmpty().associateBy { it.id }
        // Hidden or deleted meanwhile: not named.
        story?.seen.orEmpty().mapNotNull { viewer -> known[viewer.contact]?.let { it to viewer.timeMs } }
    }
    val found = all.filter { (who, _) -> who.name.contains(words, ignoreCase = true) }
    Scaffold(topBar = { SeekBar(text, core::back, keyboard = false) }) { room ->
        LazyColumn(
            Modifier.fillMaxSize().sides().imePadding(), contentPadding = PaddingValues(12.dp, room.calculateTopPadding() + 8.dp, 12.dp, room.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (story != null) item { Text(progress(story), Modifier.padding(12.dp, 8.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall) }
            items(found, { (who, _) -> who.id }) { (who, at) ->
                Line(who.name, clock(at), onClick = { core.visit(who.id) }, face = { Face(who, 40.dp) })
            }
            if (story != null && found.isEmpty()) item { Note(stringResource(R.string.not_found), Modifier.padding(16.dp)) }
        }
    }
}

/** Our own story the way others see it. */
@Composable
fun MinePage(page: Page.Mine) = Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
    val core = core
    val own by remember { core.own() }.collectAsStateWithLifecycle(null)
    val cinema = rememberCinema() ?: return@Box
    val story = own?.find { it.seq == page.seq }
    LaunchedEffect(own == null, story == null) { if (own != null && story == null) core.leave(page) }
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        if (story != null) Scene(story.content, cinema) {}
        if (story?.content?.film != null) Controls(cinema, cinema.length, Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(16.dp))
        Tap(R.drawable.ic_arrow_back, stringResource(R.string.back), Modifier.align(Alignment.TopStart).systemBarsPadding().padding(4.dp), onClick = core::back)
    }
}

/** A circle for a story: shot and looked through like in a chat, but it goes only after a look. */
@Composable
fun ShootPage() {
    val core = core
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val studio = core.studio
    // The line below also plays voices; here there are none.
    val player = remember { Player(context, scope) }
    val cinema = rememberCinema() ?: return
    val (take, review) = taken(OURS)
    val start = recording(OURS)
    Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Tap(R.drawable.ic_arrow_back, stringResource(R.string.back), Modifier.padding(4.dp), onClick = core::back)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            AnimatedContent(take as? Filmer ?: review?.takeIf { !it.broken }, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "stage") {
                when (it) {
                    is Filmer -> Shooting(it)
                    is Review -> Screening(it, cinema)
                    else -> Text(stringResource(R.string.story_circle_about), Modifier.padding(32.dp), Color.White, textAlign = TextAlign.Center)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.Bottom) {
            if (take != null) Box(Modifier.weight(1f)) { Recording(take, {}) { take.end(After.Keep) } }
            else if (review != null) Box(Modifier.weight(1f)) {
                Reviewing(review, player, cinema, {}) {
                    cinema.stop()
                    studio.drop(OURS)
                }
            }
            if (take == null && review?.broken != true) Trigger(
                if (review == null) Press(R.drawable.ic_videocam, stringResource(R.string.shoot), { if (start()) studio.take?.locked = true })
                else Press(R.drawable.ic_send, stringResource(R.string.publish), {
                    cinema.stop()
                    studio.send(OURS, null, review.cut, review.inset)
                    core.leave(Page.Shoot)
                }, about = review.blob), null,
            ) {}
        }
    }
}

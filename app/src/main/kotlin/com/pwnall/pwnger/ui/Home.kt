package com.pwnall.pwnger.ui

import android.Manifest
import android.content.res.Resources
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.OURS
import com.pwnall.pwnger.R
import com.pwnall.pwnger.Talk
import com.pwnall.pwnger.allowed
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.takeWhile
import uniffi.msgr.Content
import uniffi.msgr.Finding
import uniffi.msgr.Letter
import uniffi.msgr.Link
import uniffi.msgr.Own
import uniffi.msgr.Standing
import uniffi.msgr.Story
import uniffi.msgr.Tale
import uniffi.msgr.shortestHidden

/** How the conversation is doing: one line under the name. */
fun Resources.standing(talk: Talk): String = when (talk) {
    is Talk.Person -> talk.contact.let { c ->
        listOfNotNull(
            getString(R.string.online).takeIf { _ -> c.online },
            when {
                c.blocked -> R.string.person_blocked
                c.expired -> R.string.expired
                !c.confirmed -> R.string.awaiting
                // Marked by the lock beside the name.
                c.verified -> null
                else -> R.string.unverified
            }?.let(::getString),
            c.via?.takeUnless { _ -> c.verified }?.let { getString(R.string.via_group, it) },
            c.sameAs?.let { getString(R.string.same_as, it) },
        ).joinToString(" · ")
    }
    is Talk.Crowd -> talk.group.let { g ->
        trouble(talk) ?: when (g.standing) {
            Standing.INVITED -> getString(R.string.invites, g.leader)
            Standing.AGREED -> getString(R.string.awaiting_leader)
            Standing.MEMBER -> getQuantityString(R.plurals.members, g.members.size, g.members.size)
            Standing.OUT -> getString(R.string.not_member)
        }
    }
    is Talk.Feed -> talk.channel.let { c ->
        getString(
            when {
                c.broken -> R.string.channel_broken
                c.mine -> R.string.channel_mine
                c.name.isEmpty() -> R.string.channel_seeking
                c.online -> R.string.channel_reading
                else -> R.string.channel_silent
            },
        )
    }
}

/** What is wrong with the member list. */
fun Resources.trouble(talk: Talk): String? {
    val g = (talk as? Talk.Crowd)?.group ?: return null
    val what = when {
        g.unsure -> R.string.group_unsure
        g.split -> R.string.group_split
        g.stale -> R.string.group_stale
        else -> return null
    }
    return getString(what)
}

/** Conversation title. Until a channel has been read we do not know its name. */
fun Resources.title(talk: Talk) = talk.name.ifEmpty { getString(R.string.channel) }

/** «5 minutes» in the language of the interface: Android itself knows the words and their forms. */
fun Resources.span(seconds: Int): String {
    val units = listOf(604_800 to MeasureUnit.WEEK, 86_400 to MeasureUnit.DAY, 3600 to MeasureUnit.HOUR, 60 to MeasureUnit.MINUTE, 1 to MeasureUnit.SECOND)
    val (size, unit) = units.first { seconds % it.first == 0 }
    return MeasureFormat.getInstance(Locale.forLanguageTag(getString(R.string.language_tag)), MeasureFormat.FormatWidth.WIDE).formatMeasures(Measure(seconds / size, unit))
}

/** What the message is about, in one line. */
fun Resources.gist(content: Content): String = when (content) {
    is Content.Text -> content.veiled
    is Content.Photo -> getString(R.string.photo)
    is Content.Voice -> getString(R.string.voice_of, length(content.ms))
    is Content.Video -> getString(R.string.video_of, length(content.ms))
    is Content.Circle -> getString(R.string.circle_of, length(content.ms))
    is Content.File -> content.name
    is Content.Spot, is Content.Place -> getString(R.string.spot)
    is Content.Checklist -> content.list.title.let { if (it.isEmpty()) getString(R.string.checklist) else getString(R.string.checklist_of, it) }
    is Content.Sticker -> "${content.emoji} ${getString(R.string.sticker)}"
    is Content.OwnSticker -> getString(R.string.sticker)
    is Content.Pack -> getString(R.string.pack_of, content.name)
    is Content.Pinned -> getString(if (content.on) R.string.letter_pinned else R.string.letter_unpinned)
    Content.Joined -> getString(R.string.joined)
    Content.Left -> getString(R.string.left)
    is Content.Called -> getString(R.string.called, content.name)
    is Content.Timer -> if (content.seconds == 0) getString(R.string.fading_off) else getString(R.string.fading_on, span(content.seconds))
}

/** What a letter about a story is. */
fun Resources.about(ours: Boolean, tale: Tale) = getString(
    if (tale.reaction) if (ours) R.string.story_reacted else R.string.story_reaction
    else if (ours) R.string.story_answered else R.string.story_answer,
)

fun Resources.summary(m: Letter): String {
    // Read here, it would not begin to disappear.
    val what = if (!m.outgoing && m.lasts > 0 && m.dueMs == null) getString(R.string.fading_letter) else gist(m.content)
    m.tale?.let { return "${about(m.outgoing, it)}: $what" }
    if (m.content == Content.Joined || m.content == Content.Left || m.content is Content.Timer || m.content is Content.Called) return what
    val who = if (m.outgoing) getString(R.string.you) else m.from
    return if (who == null) what else "$who: $what"
}

fun length(ms: Long): String = "%d:%02d".format(Locale.ROOT, ms / 60_000, ms / 1000 % 60)

@Composable
fun clock(ms: Long): String {
    val format = if (DateUtils.isToday(ms)) DateUtils.FORMAT_SHOW_TIME
    else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR
    return DateUtils.formatDateTime(LocalContext.current, ms, format)
}

@Composable
fun HomePage() {
    val core = core
    val talks by core.talks.collectAsStateWithLifecycle()
    val tales by remember { core.stories() }.collectAsStateWithLifecycle(emptyList())
    // Hidden again, they must leave the count at once: it is read anew only later.
    val own by key(core.concealed) { remember { core.own() }.collectAsStateWithLifecycle(emptyList()) }
    var open by remember { mutableStateOf(false) }
    BackHandler(open) { open = false }
    val context = LocalContext.current
    fun power() {
        if (!context.awake) context.stayAwake()
    }
    val ask = rememberErrand(ActivityResultContracts.RequestPermission()) { power() }
    LaunchedEffect(Unit) {
        // Once and at once: without the first permission messages would come silently, without the second not at all.
        if (core.settings.asked) return@LaunchedEffect
        core.settings.asked = true
        if (Build.VERSION.SDK_INT >= 33 && !context.allowed(Manifest.permission.POST_NOTIFICATIONS)) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else power()
    }
    Scaffold(floatingActionButton = { Create(open) { open = it } }) { room ->
        val shade by animateFloatAsState(if (open) 0.32f else 0f, label = "shade")
        val scrim = MaterialTheme.colorScheme.scrim
        Column(Modifier.fillMaxSize().drawWithContent { drawContent(); drawRect(scrim, alpha = shade) }.padding(top = room.calculateTopPadding()).sides()) {
            Header()
            AnimatedContent(talks?.isEmpty(), Modifier.weight(1f), label = "list") { empty ->
                when (empty) {
                    null -> Box(Modifier.fillMaxSize(), Alignment.Center) { Waiting() }
                    true -> Nobody(open)
                    false -> Talks(talks.orEmpty(), tales, own, room.calculateBottomPadding())
                }
            }
        }
        // A tap outside the menu closes it. A screen reader has a button for this.
        if (open) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { open = false } })
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Waiting() = LoadingIndicator(Modifier.size(56.dp))

/** While there is no connection, its state stands in for the title: it is what matters here first. */
@Composable
private fun Header() {
    val core = core
    val status by core.status.collectAsStateWithLifecycle()
    val (state, more) = status?.let { LocalResources.current.words(it) } ?: Pair("", "")
    val main = if (status?.link is Link.Ready) stringResource(R.string.chats) else state
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            AnimatedContent(main, transitionSpec = {
                (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
            }, label = "status") {
                Text(it, Modifier.semantics { heading() }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
            }
            AnimatedVisibility(more.isNotEmpty()) {
                Text(more, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        Tap(R.drawable.ic_search, stringResource(R.string.search)) { core.go(Page.Search) }
        val link = stringResource(R.string.link_and_settings)
        Beacon(
            status,
            Modifier.size(56.dp).clip(CircleShape).clickable(role = Role.Button) { core.go(Page.Link) }.semantics { contentDescription = link },
            Modifier.fliesThroughGate(),
        )
    }
    val blocked = status?.link is Link.Blocked && status?.carried == false
    // Letters may leave through the neighbours meanwhile.
    val offline = status?.link is Link.Offline && status?.offline == false
    // In a short window with large letters the chats need room too.
    val most = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } / 3
    Column(Modifier.heightIn(max = most).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalAlignment = Alignment.End) {
        Warning(if (blocked) stringResource(R.string.blocked) else if (offline) stringResource(R.string.offline) else null)
        AnimatedVisibility(blocked) { Quiet(stringResource(R.string.bridges_more)) { core.go(Page.Network) } }
    }
}

@Composable
private fun Nobody(menu: Boolean) {
    val core = core
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.nobody), textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.nobody_about), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        // The same actions are in the menu: they are not shown twice.
        AnimatedVisibility(!menu, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Main(stringResource(R.string.invite), Modifier.padding(top = 12.dp)) { core.go(Page.Invite) }
                Quiet(stringResource(R.string.open_link)) { core.go(Page.Open) }
            }
        }
    }
}

@Composable
private fun Talks(talks: List<Talk>, tales: List<Story>, own: List<Own>, below: androidx.compose.ui.unit.Dp) = LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = below + 96.dp),
    verticalArrangement = Arrangement.spacedBy(3.dp),
) {
    if (own.isNotEmpty()) item(OURS) { Ours(own, Modifier.animateItem(fadeOutSpec = null).widthIn(max = 720.dp)) }
    // Rows leave at once: one that has just been hidden must not fade away in front of anybody.
    items(talks, { it.id }) { talk -> Entry(talk, Modifier.animateItem(fadeOutSpec = null).widthIn(max = 720.dp), tales.filter { it.contact == talk.id }) }
}

@Composable
private fun Entry(talk: Talk, modifier: Modifier, tales: List<Story> = emptyList()) {
    val core = core
    val touch = remember { MutableInteractionSource() }
    val words = LocalResources.current
    val said = talk.last?.takeUnless { talk is Talk.Crowd && talk.group.standing == Standing.INVITED }
    val unread = pluralStringResource(R.plurals.unread, talk.unread, talk.unread)
    var held by remember { mutableStateOf(false) }
    if (held) Actions(talk) { held = false }
    Row(
        modifier.fillMaxWidth().clip(pressable(touch, 20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(touch, ripple(), onLongClickLabel = stringResource(R.string.actions), onLongClick = { held = true }) { core.go(Page.Chat(talk.id)) }
            .semantics(mergeDescendants = true) { if (talk.unread > 0) stateDescription = unread }
            .padding(14.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        val flight = Modifier.flies("face-${talk.id}")
        if (tales.isEmpty()) Face(talk, 52.dp, flight)
        else Halo(tales.map { it.seen }, stringResource(R.string.stories_of, talk.name), { core.go(Page.Tale(talk.id)) }) { Face(talk, 42.dp, flight) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Named(talk, MaterialTheme.typography.titleMedium)
            Text(
                said?.let(words::summary) ?: words.standing(talk),
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            talk.last?.let { Text(clock(it.timeMs), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                if (talk.hidden) Glyph(R.drawable.ic_visibility_off, Modifier.size(16.dp), stringResource(R.string.hidden_chat), quiet)
                if (talk.pinned) Glyph(R.drawable.ic_push_pin, Modifier.size(16.dp), stringResource(R.string.pinned), quiet)
                Badge(talk.unread)
            }
        }
    }
}

/** The name, and for a verified contact a closed lock too. */
@Composable
fun Named(talk: Talk, style: TextStyle) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(LocalResources.current.title(talk), Modifier.weight(1f, false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
    if ((talk as? Talk.Person)?.contact?.verified == true) {
        Glyph(R.drawable.ic_lock, Modifier.size(16.dp), stringResource(R.string.verified), MaterialTheme.colorScheme.primary)
    }
}

/** What to do with a chat without opening it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Actions(talk: Talk, close: () -> Unit) {
    val core = core
    var hiding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    if (hiding) return Hide(talk.id, close)
    if (deleting) return Delete(talk, close)
    if (core.hidden) return
    ModalBottomSheet(close) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Row(Modifier.padding(start = 12.dp, bottom = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Face(talk, 44.dp)
                Named(talk, MaterialTheme.typography.titleLarge)
            }
            Cards {
                Line(stringResource(if (talk.pinned) R.string.unpin else R.string.pin), icon = R.drawable.ic_push_pin, onClick = {
                    core.tell { it.pin(talk.id, !talk.pinned) }
                    close()
                })
                if (talk.hidden) Line(stringResource(R.string.unhide), icon = R.drawable.ic_visibility, onClick = {
                    core.tell { it.hide(talk.id, null) }
                    close()
                }) else Line(stringResource(R.string.hide), stringResource(R.string.hide_about), R.drawable.ic_visibility_off, { hiding = true })
                Line(stringResource(R.string.delete), icon = R.drawable.ic_delete, onClick = { deleting = true }, tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** The password of a hidden chat. Not the same as the app's: it is typed into an open search field. */
@Composable
private fun Hide(chat: Long, close: () -> Unit) {
    val core = core
    val words = LocalResources.current
    val password = secret()
    val again = secret()
    val work = rememberWork()
    var trouble by remember { mutableStateOf("") }
    fun hide() {
        val least = shortestHidden()
        // What has been compared is what hides the chat, whatever is typed meanwhile.
        val typed = password.string
        val secret = typed.trim()
        trouble = when {
            secret.codePointCount(0, secret.length) < least -> words.getString(R.string.hidden_short, least)
            typed != again.string -> words.getString(R.string.password_differs)
            else -> ""
        }
        if (trouble.isNotEmpty()) return
        work.run {
            core.ask { it.hide(chat, secret) } ?: return@run
            core.forgetAll()
            core.concealed++
            core.say(words.getString(R.string.hidden_now))
            close()
        }
    }
    Private()
    if (core.hidden) return
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { Main(stringResource(R.string.hide), enabled = password.text.isNotEmpty(), busy = work.busy, onClick = ::hide) },
        dismissButton = { Quiet(stringResource(R.string.cancel), onClick = close) },
        icon = { Glyph(R.drawable.ic_visibility_off) },
        title = { Text(stringResource(R.string.hide), textAlign = TextAlign.Center) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.hide_how))
                Secret(password, stringResource(R.string.hidden_password))
                Secret(again, stringResource(R.string.password_again), done = ::hide)
                Wrong(trouble)
            }
        },
    )
}

/** The search through all chats. The password of hidden chats is typed here too. */
@Composable
fun SearchPage() {
    Private()
    val core = core
    val talks by core.talks.collectAsStateWithLifecycle()
    val res = LocalResources.current
    val text = secret()
    val words = text.string.trim()
    var opened by remember { mutableStateOf(false) }
    val found by produceState<List<Finding>?>(null, words, opened) {
        // Typed before the person left, it reveals nothing after they are back.
        val then = core.veils
        delay(300)
        if (words.isEmpty()) return@produceState run { value = null }
        // Neither the answer nor its time shows whether there are hidden chats.
        // The page is not drawn off the screen, but its work goes on there: it must neither reveal anything nor read.
        val revealed = core.ask {
            // Counted before the look at the screen: whoever leaves after that hides them once more.
            val veils = it.veils()
            core.visible.value && core.veils == then && it.reveal(words, veils)
        }
        if (revealed == true) opened = true
        core.watch(null) { if (core.visible.value) it.search(words, null) else null }.takeWhile { core.visible.value }.collect {
            value = it
            // The whole database is read each time, and a file on its way is news many times a second.
            delay(1_000)
        }
    }
    val chats = if (words.isEmpty()) emptyList() else talks.orEmpty().filter { opened && it.hidden || res.title(it).contains(words, ignoreCase = true) }
    Scaffold(topBar = { SeekBar(text, core::back) }) { room ->
        LazyColumn(
            Modifier.fillMaxSize().sides().imePadding(), contentPadding = PaddingValues(12.dp, room.calculateTopPadding() + 8.dp, 12.dp, room.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            items(chats, { it.id }) { Entry(it, Modifier.animateItem(fadeOutSpec = null)) }
            items(found.orEmpty(), { "${it.chat} ${it.letter.seq}" }) { hit ->
                talks?.find { it.id == hit.chat }?.let { Hit(it, hit, words, Modifier.animateItem(fadeOutSpec = null)) }
            }
            if (chats.isEmpty() && found?.isEmpty() == true) item { Note(stringResource(R.string.not_found), Modifier.padding(16.dp)) }
        }
    }
}

/** A message found: whose, when, and the place with the words. */
@Composable
private fun Hit(talk: Talk, found: Finding, words: String, modifier: Modifier) {
    val core = core
    val m = found.letter
    val author = if (m.outgoing) stringResource(R.string.you) else m.from
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable { core.go(Page.Chat(talk.id, m.seq)) }.padding(14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Face(talk, 40.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Named(talk, MaterialTheme.typography.titleSmall)
            Text(
                marked(if (author == null) found.excerpt else "$author: ${found.excerpt}", words), color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(clock(m.timeMs), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
    }
}

/** Unread count: a new number bounces. */
@Composable
private fun Badge(count: Int) = AnimatedContent(count, transitionSpec = {
    (scaleIn(spring(0.4f, 500f), 0.3f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.3f) + fadeOut())
}, label = "unread") {
    if (it > 0) {
        Box(Modifier.background(MaterialTheme.colorScheme.secondary, CircleShape).widthIn(min = 22.dp).padding(horizontal = 7.dp, vertical = 3.dp), Alignment.Center) {
            Text(if (it > 99) "99+" else "$it", color = MaterialTheme.colorScheme.onSecondary, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Create(open: Boolean, change: (Boolean) -> Unit) {
    val core = core
    val label = stringResource(if (open) R.string.close else R.string.add)
    val colors = MaterialTheme.colorScheme
    FloatingActionButtonMenu(open, {
        ToggleFloatingActionButton(
            open, change, Modifier.semantics { contentDescription = label },
            containerColor = ToggleFloatingActionButtonDefaults.containerColor(colors.secondary, colors.secondary),
        ) {
            val icon = painterResource(if (checkedProgress > 0.5f) R.drawable.ic_close else R.drawable.ic_add)
            androidx.compose.material3.Icon(icon, null, Modifier.animateIcon({ checkedProgress }, ToggleFloatingActionButtonDefaults.iconColor(colors.onSecondary, colors.onSecondary)))
        }
    }) {
        val choices = listOf(
            Triple(R.string.invite, R.drawable.ic_person_add, Page.Invite),
            Triple(R.string.open_link, R.drawable.ic_qr_code_scanner, Page.Open),
            Triple(R.string.new_group, R.drawable.ic_group_add, Page.NewGroup),
            Triple(R.string.new_channel, R.drawable.ic_campaign, Page.NewChannel),
            Triple(R.string.new_story, R.drawable.ic_web_stories, Page.Own),
        )
        for ((text, icon, page) in choices) {
            FloatingActionButtonMenuItem(
                { change(false); core.go(page) }, { Text(stringResource(text)) }, { Glyph(icon) },
                containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer,
            )
        }
    }
}

package com.pwnall.pwnger.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.EVERY
import com.pwnall.pwnger.R
import com.pwnall.pwnger.Talk
import kotlinx.coroutines.launch
import uniffi.msgr.Contact
import uniffi.msgr.Group
import uniffi.msgr.Member
import uniffi.msgr.Session
import uniffi.msgr.Standing
import uniffi.msgr.Trouble
import uniffi.msgr.complaints
import uniffi.msgr.usualSpans

/** Conversation details: everything that can be done with it besides messaging. */
@Composable
fun AboutPage(id: Long) {
    val core = core
    val talks by core.talks.collectAsStateWithLifecycle()
    val talk = talks?.find { it.id == id } ?: return
    val words = LocalResources.current
    Sheet(stringResource(R.string.details)) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            val photo = (talk as? Talk.Person)?.contact?.photo
            val look = stringResource(R.string.open_photo)
            Face(talk, 112.dp, Modifier.flies("face-$id").then(if (photo == null) Modifier else Modifier.clickable(null, null, onClickLabel = look) { core.go(Page.Portrait(id, photo)) }))
            if (talk is Talk.Person) Rename(talk) else Text(words.title(talk), textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineLarge)
            val person = (talk as? Talk.Person)?.contact?.takeIf { it.confirmed }
            person?.calls?.let {
                Text(stringResource(R.string.calls_themselves, it), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
            }
            if (person == null) Text(words.standing(talk), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) else Checked(person, words.standing(talk))
            if (person?.about.orEmpty().isNotEmpty()) Text(person?.about.orEmpty(), textAlign = TextAlign.Center)
            photo?.let { Since(it) }
        }
        when (talk) {
            is Talk.Person -> Person(talk.contact)
            is Talk.Crowd -> Crowd(talk, talks.orEmpty().filterIsInstance<Talk.Person>().map { it.contact })
            is Talk.Feed -> Feed(talk)
        }
    }
}

/** Whether the code was compared, and by a tap the code itself. */
@Composable
private fun Checked(c: Contact, state: String) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.clip(MaterialTheme.shapes.large).clickable(onClickLabel = stringResource(R.string.safety_code)) { open = true }
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 4.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        AnimatedContent(c.verified, transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "code") {
            Glyph(if (it) R.drawable.ic_lock else R.drawable.ic_gpp_maybe, tint = MaterialTheme.colorScheme.primary)
        }
        // The lock alone says nothing to a screen reader.
        val words = listOfNotNull(state.ifEmpty { null }, stringResource(R.string.verified).takeIf { c.verified })
        Text(words.joinToString(" · "), Modifier.weight(1f, false), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open && !core.hidden) SafetyCode(c) { open = false }
}

/** The code in columns, that is how it is compared by eye and aloud. Four of them, or fewer when the system font is large. */
@Composable
private fun Digits(code: String) = BoxWithConstraints(
    Modifier.fillMaxWidth().padding(vertical = 4.dp).clearAndSetSemantics { text = AnnotatedString(code) },
) {
    val even = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 28.sp, fontFeatureSettings = "tnum")
    // Five digits are 3.3 letter sizes wide; with less room than this the groups run together.
    val columns = with(LocalDensity.current) { (maxWidth / (even.fontSize.toDp() * 3.8f)).toInt().coerceIn(1, 4) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in code.split(' ').chunked(columns)) Row { for (part in row) Text(part, Modifier.weight(1f), textAlign = TextAlign.Center, style = even) }
    }
}

@Composable
private fun Person(c: Contact) {
    Shelves(c.id)
    if (c.confirmed) Fading(c.id, !c.blocked, R.string.person_blocked)
    if (c.confirmed) Translated(c.id)
    if (c.confirmed || c.blocked) {
        val core = core
        var asked by remember { mutableStateOf(false) }
        Cards {
            Line(stringResource(if (c.blocked) R.string.unblock else R.string.block), icon = R.drawable.ic_block, onClick = { if (c.blocked) core.tell { it.block(c.id, false) } else asked = true })
        }
        if (asked) Block({ asked = false }) { it.block(c.id, true) }
    }
    Complaint()
    Drastic(R.string.delete_contact) { Delete(Talk.Person(c, null), it) }
}

@Composable
private fun Block(close: () -> Unit, block: (Session) -> Unit) {
    val core = core
    Sure(stringResource(R.string.block_title), stringResource(R.string.block_about), stringResource(R.string.block), close) { core.tell { block(it) } }
}

@Composable
private fun Complaint() {
    var asked by remember { mutableStateOf(false) }
    Cards { Line(stringResource(R.string.report), icon = R.drawable.ic_warning, onClick = { asked = true }) }
    if (asked) Complain { asked = false }
}

/** A complaint is a letter in the person's own mail app: this one sends nothing itself. */
@Composable
fun Complain(close: () -> Unit) {
    val core = core
    if (core.hidden) return
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val copied = stringResource(R.string.copied)
    val address = remember { complaints() }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = {
            Main(stringResource(R.string.report_write)) {
                close()
                try {
                    context.startActivity(Intent(Intent.ACTION_SENDTO, "mailto:$address?subject=Pwnger".toUri()))
                } catch (_: ActivityNotFoundException) {
                    core.say(address)
                }
            }
        },
        dismissButton = {
            Quiet(stringResource(R.string.copy)) {
                close()
                core.scope.launch {
                    clipboard.setClipEntry(ClipData.newPlainText("", address).toClipEntry())
                    core.say(copied)
                }
            }
        },
        title = { Text(stringResource(R.string.report)) },
        text = { Text(stringResource(R.string.report_about) + "\n\n" + address, Modifier.verticalScroll(rememberScrollState())) },
    )
}

/** The code that both sides compare, over the chat. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafetyCode(c: Contact, close: () -> Unit) {
    val core = core
    val code by produceState<String?>(null) { value = core.ask { it.safetyCode(c.id) } }
    val mark by produceState<String?>(null) { value = core.ask { it.safetyMark(c.id) } }
    var shown by remember { mutableStateOf(false) }
    // Said right here: a notice of the page would be under this sheet.
    var same by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf<String?>(null) }
    val differs = stringResource(R.string.code_differs)
    fun hush() {
        same = false
        wrong = null
    }
    // Only the last word counts, be it a code or the person's own: an earlier code may still be waiting for the database.
    var word by remember { mutableIntStateOf(0) }
    val scan = codeCamera { seen ->
        val now = ++word
        hush()
        core.scope.launch {
            // It may be a code of another kind.
            val (fits, trouble) = core.ask(core.lane) { s ->
                try {
                    s.compare(c.id, seen) to null
                } catch (e: Trouble) {
                    false to e.message
                }
            } ?: return@launch
            if (word != now) return@launch
            same = fits
            wrong = trouble ?: differs.takeUnless { same }
        }
    }
    ModalBottomSheet(close, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(if (c.verified) R.drawable.ic_lock else R.drawable.ic_gpp_maybe, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.safety_code), style = MaterialTheme.typography.titleLarge)
            }
            // Nothing to confirm until there is something to compare.
            Digits(code ?: return@Column)
            Text(stringResource(R.string.code_about), style = MaterialTheme.typography.bodyMedium)
            val loud = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
            Warning(wrong, loud)
            Appear(same && c.verified) { Note(stringResource(R.string.code_same), loud) }
            // Once the code matches there is nothing left to compare.
            Appear(!c.verified) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Second(stringResource(R.string.scan_code), icon = R.drawable.ic_qr_code_scanner, onClick = scan)
                        Quiet(stringResource(if (shown) R.string.hide_code else R.string.show_code)) { shown = !shown }
                    }
                    Appear(shown) { mark?.let { Code(it) } }
                }
            }
            Cards {
                Toggle(stringResource(R.string.code_matches), c.verified) { on ->
                    word++
                    hush()
                    core.tell(core.lane) { it.verify(c.id, on) }
                }
            }
        }
    }
}

/** The question before a chat is erased. The same one from the list and from the details. */
@Composable
fun Delete(talk: Talk, close: () -> Unit) {
    val core = core
    // It may name a group that is hidden again by now.
    val veils = remember { core.veils }
    if (core.veils != veils) return LaunchedEffect(Unit) { close() }
    // Without them the question would be half of the truth.
    val groups by produceState<List<String>?>(if (talk is Talk.Person) null else emptyList(), talk.id) { if (talk is Talk.Person) value = core.ask { it.sharedGroups(talk.id) } ?: return@produceState close() }
    val shared = groups ?: return
    val (title, about) = when (talk) {
        is Talk.Person -> R.string.delete_contact_title to R.string.delete_contact_about
        is Talk.Crowd -> R.string.delete_group_title to if (talk.group.leads) R.string.delete_group_leader else R.string.delete_group_about
        is Talk.Feed -> R.string.delete_channel_title to if (talk.channel.mine) R.string.delete_channel_owner else R.string.delete_channel_about
    }
    val more = if (shared.isEmpty()) "" else "\n\n" + stringResource(R.string.shared_groups) + ": " + shared.joinToString()
    Sure(stringResource(title), stringResource(about) + more, stringResource(R.string.delete), close) {
        core.visit()
        core.erase(listOf(talk.id)) {
            when (talk) {
                is Talk.Person -> it.removeContact(talk.id)
                is Talk.Crowd -> it.removeGroup(talk.id)
                is Talk.Feed -> it.removeChannel(talk.id)
            }
        }
    }
}

/** The lifetime of new messages in the conversation. */
@Composable
private fun Fading(id: Long, ours: Boolean, @StringRes why: Int = R.string.fading_led) {
    val core = core
    val now by remember { core.watch(id) { it.timer(id) } }.collectAsStateWithLifecycle(0)
    @Composable
    fun name(seconds: Int) = if (seconds == 0) stringResource(R.string.off) else LocalResources.current.span(seconds)
    Cards(stringResource(R.string.fading)) {
        // Another client could set a lifetime that is not in our list.
        val choices = remember(now) { (usualSpans() + now).distinct().sorted() }
        if (ours) Choose(stringResource(R.string.fading_after), choices.map { it to name(it) }, now, R.drawable.ic_timer) { seconds -> core.tell(core.lane) { it.setTimer(id, seconds) } }
        else Line(name(now), stringResource(why), R.drawable.ic_timer)
    }
    Note(stringResource(R.string.fading_about))
}

/** The name is changed where it is seen: by tapping it. */
@Composable
private fun Rename(talk: Talk.Person) {
    val core = core
    var asked by remember { mutableStateOf(false) }
    Row(
        Modifier.clip(MaterialTheme.shapes.large).clickable(onClickLabel = stringResource(R.string.rename)) { asked = true }.padding(horizontal = 12.dp, vertical = 4.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Text(talk.name, Modifier.weight(1f, false), textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineLarge)
        Glyph(R.drawable.ic_edit, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!asked) return
    // Made anew each time: what was given up must not be offered again.
    val before = remember { talk.name }
    // Not saved with the window: the system keeps that in the open.
    val name = remember { TextFieldState(before) }
    if (core.hidden) return
    AlertDialog(
        onDismissRequest = { asked = false },
        confirmButton = {
            Main(stringResource(R.string.save)) {
                val new = name.string
                // Everything was erased: the old name stays. Nothing was changed: a name of their own may have come meanwhile.
                if (new.isNotBlank() && new.trim() != before) core.tell { it.rename(talk.id, new) }
                asked = false
            }
        },
        dismissButton = { Quiet(stringResource(R.string.cancel)) { asked = false } },
        title = { Text(stringResource(R.string.rename)) },
        // A field with a string instead of a state measures itself endlessly in this window.
        text = {
            Unfilled()
            OutlinedTextField(
                name, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.contact_name)) },
                placeholder = { Text(talk.name) }, lineLimits = TextFieldLineLimits.SingleLine, shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
            )
        },
    )
}

/** A red row that asks before doing the thing. */
@Composable
fun Drastic(label: Int, enabled: Boolean = true, question: @Composable (() -> Unit) -> Unit) {
    var asked by remember { mutableStateOf(false) }
    Cards { Line(stringResource(label), icon = R.drawable.ic_delete, onClick = { asked = true }.takeIf { enabled }, tint = MaterialTheme.colorScheme.error) }
    if (asked) question { asked = false }
}

@Composable
private fun Crowd(talk: Talk.Crowd, contacts: List<Contact>) {
    val core = core
    val g = talk.group
    val leads = g.leads && g.standing == Standing.MEMBER
    Warning(LocalResources.current.trouble(talk))
    if (g.unsure) {
        Note(stringResource(R.string.group_unsure_about))
        Main(stringResource(R.string.group_confirm)) { core.tell { it.confirmGroup(g.id) } }
    }
    Cards(stringResource(R.string.members_title)) {
        for (m in g.members) key(m.peer.toList()) { MemberLine(g, m, leads) }
    }
    Shelves(g.id)
    if (leads) {
        if (g.invited.isNotEmpty()) Cards(stringResource(R.string.not_answered)) {
            for (m in g.invited) key(m.peer.toList()) { MemberLine(g, m, true) }
        }
        val inside = (g.members + g.invited).mapNotNull { it.contact }
        val free = contacts.filter { it.confirmed && it.id !in inside }
        Cards(stringResource(R.string.call)) {
            if (free.isEmpty()) Line(stringResource(R.string.call_nobody))
            // A list that shifts must not put somebody else under the finger.
            for (c in free) key(c.id) {
                Line(c.name, if (c.verified) "" else stringResource(R.string.unverified), face = { Face(Talk.Person(c, null), 44.dp) }) {
                    Tap(R.drawable.ic_person_add, stringResource(R.string.call_who, c.name)) { core.tell { it.callToGroup(g.id, c.id) } }
                }
            }
        }
    }
    if (g.standing == Standing.MEMBER) Fading(g.id, leads)
    Translated(g.id)
    if (g.standing != Standing.OUT) {
        val (label, title, about, yes) = if (g.leads) listOf(R.string.dissolve_group, R.string.dissolve_title, R.string.dissolve_about, R.string.dissolve)
        else listOf(R.string.leave_group, R.string.leave_title, R.string.leave_about, R.string.leave)
        Drastic(label) { close -> Sure(stringResource(title), stringResource(about), stringResource(yes), close) { core.tell { if (g.standing == Standing.INVITED) it.declineGroup(g.id) else it.leaveGroup(g.id) } } }
    }
    Complaint()
    Drastic(R.string.delete_group) { Delete(talk, it) }
}

/** The "remove?" question lives in the row: without a key per person it would jump to a neighbour when the list shifts. */
@Composable
private fun MemberLine(g: Group, m: Member, leads: Boolean) {
    val core = core
    var asked by remember { mutableStateOf(false) }
    var blocking by remember { mutableStateOf(false) }
    val state = when {
        m.me -> R.string.you
        m.blocked -> R.string.person_blocked
        m.contact == null -> R.string.not_met
        m.verified -> R.string.verified
        else -> R.string.unverified
    }
    val about = stringResource(state) + if (m.leader) " · " + stringResource(R.string.leader) else ""
    Line(m.name, about) {
        val contact = m.contact
        // Close together: with large letters little room is left for the name.
        Row {
            if (contact != null && !m.me) Tap(R.drawable.ic_send, stringResource(R.string.write_who, m.name)) {
                val (page, veils) = core.pages.last() to core.veils
                core.scope.launch {
                    core.ask { it.showContact(contact) } ?: return@launch
                    // Left meanwhile, and the contact may be hidden again.
                    if (core.veils == veils && core.pages.last() === page) core.visit(contact)
                }
            }
            if (!m.me) Tap(if (m.blocked) R.drawable.ic_undo else R.drawable.ic_block, stringResource(if (m.blocked) R.string.unblock else R.string.block)) {
                if (m.blocked) core.tell { it.blockMember(m.peer, false) } else blocking = true
            }
            if (leads && !m.me) Tap(R.drawable.ic_close, stringResource(R.string.remove_who, m.name)) { asked = true }
        }
    }
    if (asked) Sure(stringResource(R.string.remove_who, m.name), stringResource(R.string.remove_about), stringResource(R.string.remove), { asked = false }) {
        core.tell { it.removeMember(g.id, m.peer) }
    }
    if (blocking) Block({ blocking = false }) { it.blockMember(m.peer, true) }
}

/** Everybody of whom nothing is shown, and the way back. */
@Composable
fun BlockedPage() {
    val core = core
    val all by remember { core.watch(EVERY) { it.blocked() } }.collectAsStateWithLifecycle(null)
    Sheet(stringResource(R.string.blocked_people), stringResource(R.string.blocked_people_about)) {
        val now = all ?: return@Sheet
        // shortcut: every row holds its photo, about 1 MiB each; a lazy list when people block hundreds.
        Cards {
            for (who in now) key(who.peer.toList()) {
                Line(who.name, face = { Face(who, 40.dp) }) {
                    val unblock = stringResource(R.string.unblock)
                    Quiet(unblock, Modifier.semantics { contentDescription = "$unblock: ${who.name}" }) { core.tell { it.blockMember(who.peer, false) } }
                }
            }
        }
        Appear(now.isEmpty()) { Note(stringResource(R.string.blocked_people_none)) }
    }
}

@Composable
private fun Feed(talk: Talk.Feed) {
    val c = talk.channel
    if (c.broken) Warning(stringResource(R.string.broken_about))
    Note(stringResource(R.string.channel_link_about))
    Shared(c.link)
    if (c.mine) {
        val core = core
        Cards {
            Toggle(stringResource(R.string.channel_react), c.reactions, stringResource(R.string.channel_react_about), R.drawable.ic_add_reaction) { on ->
                core.tell { it.setChannelReactions(c.id, on) }
            }
        }
        Note(stringResource(R.string.channel_counts_about))
    } else Translated(c.id)
    Shelves(c.id)
    if (!c.mine) Complaint()
    Drastic(R.string.delete_channel) { Delete(talk, it) }
}

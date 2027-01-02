package com.pwnall.pwnger.ui

import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.CHATTED
import com.pwnall.pwnger.Core
import com.pwnall.pwnger.OURS
import com.pwnall.pwnger.R
import com.pwnall.pwnger.TALES
import com.pwnall.pwnger.Talk
import uniffi.msgr.Audience
import uniffi.msgr.Portrait
import uniffi.msgr.longestAbout
import uniffi.msgr.longestName

/** The day a photo was set. */
@Composable
fun Since(photo: Portrait, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Text(
    stringResource(R.string.photo_since, DateUtils.formatDateTime(LocalContext.current, photo.sinceMs, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR)),
    color = color, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
)

/** A photo of a person on the whole screen. */
@Composable
fun PortraitPage(page: Page.Portrait) = Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        val core = core
        val shown = picture(page.photo.blob, CHATTED)
        // It was replaced right under the finger.
        LaunchedEffect(shown) { if (shown?.isFailure == true) core.pages.remove(page) }
        shown?.getOrNull()?.let { Zoomed(it) }
        Tap(R.drawable.ic_arrow_back, stringResource(R.string.back), Modifier.align(Alignment.TopStart).systemBarsPadding().padding(4.dp), onClick = core::back)
        Box(Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(16.dp)) { Since(page.photo, Color.White) }
    }
}

/** What our contacts see of us. */
@Composable
fun ProfilePage() {
    val core = core
    val card by remember { core.watch(TALES) { it.card() } }.collectAsStateWithLifecycle(null)
    val pick = photoPicker { read -> if (core.session.value != null) core.go(Page.Edit(OURS, null, true, read)) }
    val work = rememberWork()
    // The photo is chosen on another page, and what is typed here must live through it.
    val typed = core.studio
    DisposableEffect(Unit) {
        onDispose {
            if (Page.Profile in core.pages) return@onDispose
            typed.name = null
            typed.about = null
        }
    }
    LaunchedEffect(card) {
        if (typed.about == null) typed.about = card?.about
        if (typed.name == null) typed.name = card?.name
    }
    Sheet(stringResource(R.string.profile), stringResource(R.string.profile_about)) {
        val now = card ?: return@Sheet
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            val photo = now.photo
            val image = photo?.let { picture(it.blob, CHATTED)?.getOrNull() }
            Box(Modifier.size(144.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
                val open = stringResource(R.string.open_photo)
                if (photo != null && image != null) {
                    Image(image, stringResource(R.string.photo), Modifier.fillMaxSize().clickable(onClickLabel = open) { core.go(Page.Portrait(OURS, photo)) }, contentScale = ContentScale.Crop)
                } else Glyph(R.drawable.ic_account_circle, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            photo?.let { Since(it) }
            for (making in core.studio.makings) if (making.face) key(making) { Preparing(making) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                Second(stringResource(R.string.choose_photo), icon = R.drawable.ic_photo_camera, onClick = pick)
                if (photo != null) Quiet(stringResource(R.string.remove_photo)) { core.studio.face(null) }
            }
        }
        val (called, text) = typed.name.orEmpty() to typed.about.orEmpty()
        Limited(called, stringResource(R.string.your_name), remember { longestName() }) { typed.name = it }
        Limited(text, stringResource(R.string.about_yourself), remember { longestAbout() }, wraps = true) { typed.about = it }
        Main(stringResource(R.string.save), Modifier.fillMaxWidth(), called != now.name || text != now.about, work.busy) {
            work.run {
                // As it has been cleaned, that is how others see it.
                val clean = core.ask {
                    it.setName(called)
                    it.setAbout(text)
                    it.card()
                } ?: return@run
                if (typed.name == called) typed.name = clean.name
                if (typed.about == text) typed.about = clean.about
            }
        }
    }
}

/** Those who can be chosen: the hidden ones are not in the list, and the core remembers them by itself. */
@Composable
private fun people(core: Core) = core.talks.collectAsStateWithLifecycle().value.orEmpty().filterIsInstance<Talk.Person>().filter { it.contact.confirmed }.sortedBy { it.name.lowercase() }

/** Who sees the stories published from now on. */
@Composable
fun AudiencePage() {
    val core = core
    val now by remember { core.watch(TALES) { it.audience() } }.collectAsStateWithLifecycle(null)
    val lists by remember { core.watch(TALES) { it.rosters() } }.collectAsStateWithLifecycle(emptyList())
    val readers by remember { core.watch(TALES) { it.readers() } }.collectAsStateWithLifecycle(null)
    // One after the other, and each on top of what is there: a second tap may come before the first has been read back.
    fun keep(change: (Audience) -> Audience) = core.tell(core.lane) { it.setAudience(change(it.audience())) }
    Sheet(stringResource(R.string.audience), stringResource(R.string.audience_about)) {
        val chosen = now ?: return@Sheet
        Cards {
            Choose(
                stringResource(R.string.show_to), listOf(true to stringResource(R.string.all_but), false to stringResource(R.string.only_these)), chosen.all, R.drawable.ic_visibility,
            ) { all -> keep { it.copy(all = all) } }
        }
        readers?.let { Note(pluralStringResource(R.plurals.story_readers, it, it)) }
        // The other way round, whatever stands on the screen: a second tap at once takes the first one back.
        fun List<Long>.turned(id: Long) = if (id in this) this - id else this + id
        Cards(stringResource(R.string.lists)) {
            val change = stringResource(R.string.change_list)
            // A list that shifts must not put somebody else under the finger.
            for (list in lists) key(list.id) { Toggle(
                list.name, list.id in chosen.lists, pluralStringResource(R.plurals.contact_count, list.people.size, list.people.size),
                more = { Tap(R.drawable.ic_edit, "$change: ${list.name}") { core.go(Page.Roster(list.id)) } },
            ) { keep { it.copy(lists = it.lists.turned(list.id)) } } }
            Line(stringResource(R.string.new_list), icon = R.drawable.ic_group_add, onClick = { core.go(Page.Roster(null)) })
        }
        val all = people(core)
        if (all.isNotEmpty()) Cards(stringResource(R.string.contacts)) {
            for (one in all) key(one.id) { Toggle(one.name, one.id in chosen.people) { keep { it.copy(people = it.people.turned(one.id)) } } }
        }
        Note(stringResource(R.string.lists_about))
    }
}

/** The name and the people of one list. */
@Composable
fun RosterPage(page: Page.Roster) {
    val core = core
    // Saved even if the person leaves at once: somebody may have been taken out of those who see the stories.
    val work = remember { Work(core.scope) }
    var name by remember { mutableStateOf("") }
    val chosen = remember { mutableStateListOf<Long>() }
    var ready by remember { mutableStateOf(page.id == null) }
    if (page.id != null) LaunchedEffect(Unit) {
        // After a change that is still being saved. Not read, it must not be saved empty.
        val all = core.ask(core.lane) { it.rosters() } ?: return@LaunchedEffect
        val old = all.find { it.id == page.id } ?: return@LaunchedEffect core.leave(page)
        name = old.name
        chosen += old.people
        ready = true
    }
    Sheet(stringResource(if (page.id == null) R.string.new_list else R.string.change_list)) {
        if (!ready) return@Sheet
        // What is changed while it is being saved would be lost.
        Field(name, stringResource(R.string.list_name), enabled = !work.busy) { name = it }
        val all = people(core)
        Cards(stringResource(R.string.contacts)) {
            for (one in all) key(one.id) { Toggle(one.name, one.id in chosen, enabled = !work.busy) { if (!chosen.remove(one.id)) chosen += one.id } }
            if (all.isEmpty()) Line(stringResource(R.string.nobody))
        }
        Main(stringResource(R.string.save), Modifier.fillMaxWidth(), name.isNotBlank(), work.busy) {
            val (called, inside) = name to chosen.toList()
            work.run {
                core.ask(core.lane) { it.putRoster(page.id, called, inside) } ?: return@run
                // Another one like this may have been opened meanwhile.
                if (core.pages.last() === page) core.back()
            }
        }
        page.id?.let { id ->
            Drastic(R.string.delete_list, !work.busy) { close ->
                Sure(stringResource(R.string.delete_list), stringResource(R.string.delete_list_about), stringResource(R.string.delete), close) {
                    core.leave(page)
                    core.tell(core.lane) { it.dropRoster(id) }
                }
            }
        }
    }
}

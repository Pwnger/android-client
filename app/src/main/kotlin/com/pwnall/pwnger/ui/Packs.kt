package com.pwnall.pwnger.ui

import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.pwnall.pwnger.PACK
import com.pwnall.pwnger.R
import com.pwnall.pwnger.Shared
import com.pwnall.pwnger.core
import com.pwnall.pwnger.failure
import com.pwnall.pwnger.pack
import com.pwnall.pwnger.writeFile
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.msgr.Address
import uniffi.msgr.Content
import uniffi.msgr.Letter
import uniffi.msgr.Source
import uniffi.msgr.StickerFit
import uniffi.msgr.StickerPack
import uniffi.msgr.StickerPlace
import uniffi.msgr.StickerSet
import uniffi.msgr.Trouble
import uniffi.msgr.stickerMaker

/** A line of the panel: the name of a set or one of its stickers. */
private sealed interface Shown {
    val set: StickerSet

    data class Head(override val set: StickerSet) : Shown
    data class One(override val set: StickerSet, val fit: StickerFit) : Shown
}

/** What a set is known by on the screen. It outlives the process. */
private val Source.mark
    get() = when (this) {
        is Source.Ours -> "o$set"
        is Source.Kept -> "k$id"
        Source.Mine -> "m"
    }

private val StickerSet.called @Composable get() = if (source == Source.Mine) stringResource(R.string.my_stickers) else name

/** All the stickers, set by set: ours and those the person has added. */
@Composable
fun Stickers(modifier: Modifier, send: (StickerPlace) -> Unit) {
    val core = core
    val sets by produceState(emptyList<StickerSet>(), core.sets) { core.ask { it.stickerSets() }?.let { value = it } }
    val lines = remember(sets) { sets.flatMap { set -> listOf(Shown.Head(set)) + set.stickers.map { Shown.One(set, it) } } }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var making by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<StickerPlace?>(null) }
    val now by remember(lines) { derivedStateOf { lines.getOrNull(grid.firstVisibleItemIndex)?.set } }
    val add = rememberErrand(ActivityResultContracts.OpenDocument()) { file -> if (file != null) core.go(Page.Pack(file = file)) }
    Column(modifier) {
        LazyVerticalGrid(GridCells.Adaptive(SMALL + 12.dp), Modifier.weight(1f).padding(horizontal = 8.dp), grid, horizontalArrangement = Arrangement.SpaceEvenly) {
            // A key has to outlive the process, and only a text is sure to.
            items(lines, { "${it.set.source.mark} ${(it as? Shown.One)?.fit?.place?.number}" }, { if (it is Shown.Head) GridItemSpan(maxLineSpan) else GridItemSpan(1) }, { it::class }) { line ->
                when (line) {
                    is Shown.Head -> Head(line.set)
                    is Shown.One -> Box(Modifier.fillMaxWidth(), Alignment.Center) {
                        val at = line.fit.place
                        Pick(at, line.fit.about.spoken, SMALL, 0, { send(at) }, { removing = at }.takeIf { at.source == Source.Mine }) { core.ask { it.stickerAt(at) } }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f)) {
                items(sets, { it.source.mark }) { set ->
                    val back by animateColorAsState(if (now === set) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, label = "set")
                    val at = set.stickers.first().place
                    val name = set.called
                    Box(
                        Modifier.clip(RoundedCornerShape(14.dp)).background(back)
                            .clickable(role = Role.Tab) { scope.launch { grid.scrollToItem(lines.indexOfFirst { it.set === set }) } }
                            .semantics { contentDescription = name }.padding(6.dp),
                    ) { Sticker(at, DpSize(36.dp, 36.dp), remember { Play(0) }) { core.ask { it.stickerAt(at) } } }
                }
            }
            Tap(R.drawable.ic_add, stringResource(R.string.add_pack)) { add.launch(arrayOf("*/*")) }
            Tap(R.drawable.ic_draw, stringResource(R.string.make_pack)) { making = true }
        }
    }
    removing?.let { at ->
        Sure(stringResource(R.string.sticker_remove_sure), stringResource(R.string.pack_remove_about), stringResource(R.string.remove), { removing = null }) {
            scope.launch {
                core.ask { it.removeSticker(at.number) }
                core.sets++
            }
        }
    }
    if (making) Leaving(remember { Address(0, 0, stickerMaker(), null, false) }) { making = false }
}

/** The name of a set. One that the person has added opens. */
@Composable
private fun Head(set: StickerSet) {
    val core = core
    val kept = set.source as? Source.Kept
    val open = if (kept == null) Modifier else Modifier.clip(RoundedCornerShape(12.dp)).clickable { core.go(Page.Pack(kept.id)) }
    Row(open.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp).semantics { heading() }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(set.called, Modifier.weight(1f), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        if (kept != null) Glyph(R.drawable.ic_settings, Modifier.size(18.dp), stringResource(R.string.pack_open), MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A set in a letter: how it is called, how many stickers there are and the first of them. */
@Composable
fun PackLetter(m: Letter, set: Content.Pack, chat: Long, hold: () -> Unit) {
    val core = core
    Column(Modifier.widthIn(min = 220.dp)) {
        val open = { if (set.ready) core.go(Page.Pack(chat = chat, seq = m.seq)) }
        Row(Modifier.combinedClickable(onLongClickLabel = stringResource(R.string.actions), onLongClick = hold, onClick = open).padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            // Somebody's picture may show anything: whatever the settings say, it waits until the set is opened.
            if (set.ready && m.outgoing) Sticker(set.blob, DpSize(56.dp, 56.dp), remember(m.seq) { Play(1) }) { core.ask { s -> s.setIn(chat, m.seq).use { it.open(0) } } }
            else Glyph(R.drawable.ic_mood, Modifier.background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(16.dp)).padding(16.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Column(Modifier.weight(1f, false)) {
                Text(set.name, style = MaterialTheme.typography.titleMedium)
                Text(pluralStringResource(R.plurals.sticker_count, set.count, set.count), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (!set.ready || m.percent != null) Moving(m, chat, 0)
        if (set.ready) Quiet(stringResource(R.string.pack_open), Modifier.padding(horizontal = 6.dp), open)
    }
}

/** A whole set, to be looked through, added, passed on or saved. */
@Composable
fun PackPage(page: Page.Pack) {
    val core = core
    val files = LocalContext.current.contentResolver
    val words = LocalResources.current
    // What is begun here goes on when the page is left.
    val scope = core.scope
    var wrong by remember { mutableStateOf<String?>(null) }
    page.chat?.let { WhileHere(page, it, page.seq) }
    val pack by produceState<StickerPack?>(null, page) {
        value = when {
            page.file == null -> core.ask { s -> page.kept?.let(s::keptSet) ?: page.chat?.let { s.setIn(it, page.seq) } }
            else -> try {
                // The name first: some clouds give nothing else while a file of theirs is open.
                val name = core.about(page.file).name
                core.studio.fetch(page.file) { it.pack(name) }
            } catch (e: Trouble) {
                null.also { wrong = e.message }
            } catch (_: IOException) {
                null.also { wrong = words.getString(R.string.file_failed) }
            }
        }
        // Said already, and there is nothing to show.
        if (value == null && wrong == null && core.pages.last() == page) core.back()
    }
    // The number under which it is kept here, or a negative one.
    val kept by produceState<Long?>(null, pack, core.sets) {
        val full = pack?.full() ?: return@produceState
        value = core.ask { it.stickerSets() }?.find { it.full == full }?.let { (it.source as? Source.Kept)?.id } ?: -1
    }
    var busy by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val here = rememberCoroutineScope()
    val save = rememberErrand(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) here.launch {
            // Made anew while the person was choosing a place, the page may still be reading the set.
            val now = snapshotFlow { pack }.filterNotNull().first()
            scope.launch(Dispatchers.IO) {
                val said = try {
                    writeFile(files, uri) { it.write(now.file().bytes) }
                    R.string.pack_saved
                } catch (e: IOException) {
                    failure(e)
                }
                core.say(words.getString(said))
            }
        }
    }
    val now = pack
    // A set is not shown in part: with one sticker damaged there is nothing to add or to give away.
    val whole by produceState(false, now) {
        if (now == null) return@produceState
        try {
            withContext(Dispatchers.Default) { now.check() }
            value = true
        } catch (e: Trouble) {
            wrong = e.message
        }
    }
    Sheet(now?.name() ?: stringResource(R.string.pack)) {
        wrong?.let { return@Sheet Wrong(it) }
        if (now == null || !whole) return@Sheet Waiting()
        val all = remember(now) { now.stickers() }
        Text(pluralStringResource(R.plurals.sticker_count, all.size, all.size), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Arrangement.spacedBy(4.dp)) {
            all.forEachIndexed { i, sticker ->
                Column(Modifier.padding(4.dp).widthIn(max = 104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Pick(i, sticker.spoken, 96.dp, 1, { it.again() }) {
                        withContext(Dispatchers.Default) { now.open(i) }
                    }
                    Text(sticker.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                    Text(sticker.emoji.joinToString(""), maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        AnimatedContent(kept, label = "kept") { id ->
            when {
                id == null -> {}
                id >= 0 -> Second(stringResource(R.string.pack_remove), icon = R.drawable.ic_delete) { leaving = true }
                else -> Main(stringResource(R.string.pack_add), busy = busy) {
                    busy = true
                    scope.launch {
                        if (core.ask { it.addSet(now) } != null) core.say(words.getString(R.string.pack_added))
                        core.sets++
                        busy = false
                    }
                }
            }
        }
        Second(stringResource(R.string.pack_send), icon = R.drawable.ic_send) { core.offer(Shared(null, emptyList(), null, now, page.chat?.let { it to page.seq })) }
        Second(stringResource(R.string.to_phone), icon = R.drawable.ic_download) { save.launch(now.full() + PACK) }
        Cards(stringResource(R.string.pack_full)) {
            SelectionContainer(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp)) { Text(now.full(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium) }
        }
        Note(stringResource(R.string.pack_full_about))
    }
    val id = kept
    if (leaving && id != null) Sure(stringResource(R.string.pack_remove_sure), stringResource(R.string.pack_remove_about), stringResource(R.string.pack_remove), { leaving = false }) {
        scope.launch {
            core.ask { it.removeSet(id) }
            core.sets++
            if (page.kept != null && core.pages.last() == page) core.back()
        }
    }
}

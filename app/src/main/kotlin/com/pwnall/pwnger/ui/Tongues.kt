package com.pwnall.pwnger.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.launch
import com.pwnall.pwnger.R
import com.pwnall.pwnger.TONGUES
import uniffi.msgr.Link
import uniffi.msgr.TongueHere
import uniffi.msgr.TongueOffer

/** The language letters are turned into on this phone, those they are turned from, and the files both need. */
@Composable
fun TonguesPage() {
    val core = core
    val state by remember { core.watch(TONGUES) { it.tongues() } }.collectAsStateWithLifecycle(null)
    val offers by produceState(emptyList<TongueOffer>()) { value = core.ask { it.tongueOffers() }.orEmpty() }
    val status by core.status.collectAsStateWithLifecycle()
    // True: the person's own language, false: one of somebody else.
    var picking by remember { mutableStateOf<Boolean?>(null) }
    var asked by remember { mutableStateOf<Pair<TongueOffer, Boolean>?>(null) }
    var removing by remember { mutableStateOf<TongueHere?>(null) }
    Sheet(stringResource(R.string.translation), stringResource(R.string.translation_about)) {
        val now = state ?: return@Sheet
        val (own, others) = now.all.partition { it.own }
        Warning(now.trouble)
        Cards(stringResource(R.string.tongue_own)) {
            own.forEach { Here(it, { picking = true }) { removing = it } }
            // None is chosen yet, or it is English, which needs no files.
            if (own.isEmpty()) {
                val name = offers.find { it.code == now.own }?.name
                Line(name ?: stringResource(R.string.tongue_choose), if (name == null) "" else stringResource(R.string.tongue_own_about), R.drawable.ic_language, { picking = true })
            }
        }
        Appear(now.own != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Cards(stringResource(R.string.tongue_others)) {
                    others.forEach { key(it.code) { Here(it, null) { removing = it } } }
                    Line(stringResource(R.string.tongue_add), icon = R.drawable.ic_add, onClick = { picking = false })
                }
                Note(stringResource(R.string.tongue_others_about))
            }
        }
        Appear(now.all.any { !it.ready && !it.direct } && status?.link !is Link.Ready) { Note(stringResource(R.string.tongue_waits)) }
    }
    picking?.let { mine ->
        val here = state?.all.orEmpty().filter { !it.own }.map { it.code }
        val fit = offers.filter { if (mine) it.own != null && it.code != state?.own else it.read != null && it.code != "en" && it.code != state?.own && it.code !in here }
        Pick(stringResource(if (mine) R.string.tongue_own else R.string.tongue_add), fit, mine, { picking = null }) { asked = it to mine }
    }
    asked?.let { (offer, mine) ->
        Take(offer.name, (if (mine) offer.own else offer.read) ?: 0, { asked = null }) { direct ->
            core.tell { if (mine) it.setTongue(offer.code, direct) else it.addTongue(offer.code, direct) }
        }
    }
    removing?.let { gone ->
        Sure(stringResource(R.string.tongue_remove, gone.name), stringResource(R.string.tongue_remove_about), stringResource(R.string.delete), { removing = null }) {
            core.tell { if (gone.own) it.setTongue(null, false) else it.removeTongue(gone.code) }
        }
    }
}

/** The files of a language: how much of them has come, and a button that deletes them. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Here(t: TongueHere, change: (() -> Unit)?, remove: () -> Unit) = Column {
    val all = size(t.size)
    Line(t.name, if (t.ready) all else stringResource(R.string.size_of, size(t.got), all), if (t.ready) R.drawable.ic_check else R.drawable.ic_download, change) {
        Tap(R.drawable.ic_delete, stringResource(R.string.tongue_remove, t.name), onClick = remove)
    }
    Appear(!t.ready) {
        val part by animateFloatAsState(t.got.toFloat() / t.size.coerceAtLeast(1), spring(1f, 60f), label = "came")
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            LinearWavyProgressIndicator({ part }, Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp, bottom = 12.dp).clearAndSetSemantics {})
        }
    }
}

/** A language of the list under both of its names. That of the phone stands first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Pick(title: String, offers: List<TongueOffer>, mine: Boolean, close: () -> Unit, pick: (TongueOffer) -> Unit) {
    if (core.hidden) return
    val language = LocalConfiguration.current.locales[0]
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    val all = remember(offers, language) {
        val order = Collator.getInstance(language)
        offers.map { it to Locale.forLanguageTag(it.code).getDisplayName(language).replaceFirstChar(Char::titlecase) }
            .sortedWith(compareBy<Pair<TongueOffer, String>> { it.first.code != language.language }.thenComparing({ it.second }, order))
    }
    val found = all.filter { (offer, name) -> listOf(offer.name, name).any { it.contains(search.trim(), ignoreCase = true) } }
    ModalBottomSheet(close, sheetState = state) {
        LazyColumn(Modifier.padding(horizontal = 16.dp)) {
            item { Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
            stickyHeader {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { Field(search, stringResource(R.string.tongue_find), Modifier.padding(vertical = 8.dp), capital = KeyboardCapitalization.Words) { search = it } }
            }
            items(found, { it.first.code }) { (offer, name) ->
                Row(
                    Modifier.animateItem().fillMaxWidth().clickable(role = Role.Button) {
                        scope.launch { state.hide() }.invokeOnCompletion { close(); pick(offer) }
                    }.padding(vertical = 12.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(offer.name, style = MaterialTheme.typography.bodyLarge)
                        if (!name.equals(offer.name, ignoreCase = true)) Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    val size = (if (mine) offer.own else offer.read) ?: 0
                    if (size > 0) Text(size(size), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** Nothing is downloaded before the person has been told how much it is, from where it comes, and has chosen the way: true is past Tor. */
@Composable
private fun Take(name: String, bytes: Long, close: () -> Unit, then: (Boolean) -> Unit) {
    if (core.hidden) return
    AlertDialog(
        onDismissRequest = close,
        confirmButton = {
            TextButton({ close(); then(false) }) { Text(stringResource(if (bytes > 0) R.string.tongue_tor else R.string.done)) }
            if (bytes > 0) TextButton({ close(); then(true) }) { Text(stringResource(R.string.tongue_direct)) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
        icon = { Glyph(R.drawable.ic_translate) },
        title = { Text(name, textAlign = TextAlign.Center) },
        text = { Text(if (bytes > 0) stringResource(R.string.tongue_take, size(bytes)) else stringResource(R.string.tongue_take_nothing), Modifier.verticalScroll(rememberScrollState())) },
    )
}

/** The language of the letters in this chat, if they are to be translated by themselves. */
@Composable
fun Translated(id: Long) {
    val core = core
    val all by remember { core.watch(TONGUES) { it.readable() } }.collectAsStateWithLifecycle(emptyList())
    val now by remember { core.watch(id) { it.chatTongue(id).orEmpty() } }.collectAsStateWithLifecycle("")
    Cards(stringResource(R.string.translation)) {
        if (all.isEmpty()) Line(stringResource(R.string.tongue_set_up), stringResource(R.string.tongue_set_up_about), R.drawable.ic_translate, { core.go(Page.Tongues) })
        else Choose(stringResource(R.string.translate_from), listOf("" to stringResource(R.string.off)) + all.map { it.code to it.name }, now, R.drawable.ic_translate) { code ->
            core.tell { it.setChatTongue(id, code.ifEmpty { null }) }
        }
    }
}

package com.pwnall.pwnger.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.R
import com.pwnall.pwnger.TONGUES
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.launch
import uniffi.msgr.Link
import uniffi.msgr.Session
import uniffi.msgr.TongueHere
import uniffi.msgr.TongueOffer
import uniffi.msgr.Tongues

/** The code under which the general package is asked for. */
private const val GENERAL = "en"

/** What both pages ask about: the language to translate into, and the way a download is to come. */
private class Asks {
    var picking by mutableStateOf(false)
    var wish by mutableStateOf<Wish?>(null)

    /** [code] is a language of others or [GENERAL]. What is on its way may be asked for another way. */
    fun take(code: String, name: String, now: Tongues, offers: List<TongueOffer>) {
        // Nothing can be downloaded before it is known for what.
        val own = offers.find { it.code == now.own }?.own
        if (own == null) {
            picking = true
            return
        }
        // What is here already does not come a second time.
        fun TongueHere.left() = (size - got).coerceAtLeast(0)
        val here = now.all.find { it.own }
        val general = here?.left() ?: own
        val along = code != GENERAL && here == null
        val read = if (code == GENERAL) 0 else now.all.find { !it.own && it.code == code }?.left() ?: offers.find { it.code == code }?.read ?: 0
        wish = Wish(name, read + if (along || code == GENERAL) general else 0, along) { session, direct -> session.takeTongue(code, direct) }
    }
}

/** A download: [along] when the general package comes with it. */
private class Wish(val name: String, val bytes: Long, val along: Boolean, val take: (Session, Boolean) -> Unit)

/** The name in the language of the phone. */
private fun called(code: String, language: Locale) = Locale.forLanguageTag(code).getDisplayName(language).replaceFirstChar(Char::titlecase)

@Composable
private fun called(code: String) = called(code, LocalConfiguration.current.locales[0])

/** The language letters are turned into on this phone, and what has been downloaded for it. */
@Composable
fun TonguesPage() {
    val core = core
    val state by remember { core.watch(TONGUES) { it.tongues() } }.collectAsStateWithLifecycle(null)
    val offers by produceState(emptyList<TongueOffer>()) { value = core.ask { it.tongueOffers() }.orEmpty() }
    val status by core.status.collectAsStateWithLifecycle()
    val asks = remember { Asks() }
    var removing by remember { mutableStateOf<TongueHere?>(null) }
    Sheet(stringResource(R.string.translation), stringResource(R.string.translation_about)) {
        // Without the list of what there is, every press would ask for one's own language.
        val now = state?.takeIf { offers.isNotEmpty() } ?: return@Sheet
        val into = now.own?.let { called(it) }
        Warning(now.trouble)
        Cards {
            Line(
                stringResource(R.string.translate_into), into ?: stringResource(R.string.tongue_choose), R.drawable.ic_language, { asks.picking = true },
            ) { Glyph(R.drawable.ic_keyboard_arrow_down) }
        }
        Appear(into == null) { Note(stringResource(R.string.tongue_no_way)) }
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.tongues_here), Modifier.weight(1f).semantics { heading() },
                    MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
                )
                Tap(R.drawable.ic_download, stringResource(R.string.tongues_get), Modifier.calls(now.all.isEmpty())) { core.go(Page.Languages()) }
            }
            if (now.all.isEmpty()) Note(stringResource(R.string.tongues_none), Modifier.padding(horizontal = 8.dp))
            Cards {
                for (had in now.all) key(had.code, had.own) {
                    val code = if (had.own) GENERAL else had.code
                    val name = if (had.own) stringResource(R.string.general_package) else had.name
                    val much = if (had.ready) size(had.size) else stringResource(R.string.size_of, size(had.got), size(had.size))
                    Line(name, if (had.own) stringResource(R.string.general_about, called(had.code), much) else much, if (had.own) R.drawable.ic_language else R.drawable.ic_translate) {
                        Appear(!had.ready) { Way(had, name) { asks.take(code, name, now, offers) } }
                        Tap(R.drawable.ic_delete, stringResource(R.string.tongue_remove, name)) { removing = had }
                    }
                }
            }
        }
        Note(stringResource(R.string.tongues_about))
        Appear(now.all.any { !it.ready && !it.direct } && status?.link !is Link.Ready) { Note(stringResource(R.string.tongue_waits)) }
    }
    Questions(asks, state, offers)
    removing?.let { gone ->
        val name = if (gone.own) stringResource(R.string.general_package) else gone.name
        val about = stringResource(if (gone.own) R.string.general_remove_about else R.string.tongue_remove_about)
        Sure(stringResource(R.string.tongue_remove, name), about, stringResource(R.string.delete), { removing = null }) {
            core.tell { it.removeTongue(if (gone.own) GENERAL else gone.code) }
        }
    }
}

/** All languages there are, each with its button. The [Page.Languages.sought] one stands first: somebody has written in it. */
@Composable
fun LanguagesPage(page: Page.Languages) {
    val core = core
    val state by remember { core.watch(TONGUES) { it.tongues() } }.collectAsStateWithLifecycle(null)
    val offers by produceState(emptyList<TongueOffer>()) { value = core.ask { it.tongueOffers() }.orEmpty() }
    val asks = remember { Asks() }
    var search by remember { mutableStateOf("") }
    val language = LocalConfiguration.current.locales[0]
    val all = remember(offers, state?.own, language) {
        val order = Collator.getInstance(language)
        // Nobody needs a translation from their own language, and English comes with the general package.
        offers.filter { (it.read ?: 0) > 0 && it.code != state?.own }.map { it to called(it.code, language) }
            .sortedWith(compareBy<Pair<TongueOffer, String>> { it.first.code != page.sought }.thenComparing({ it.second }, order))
    }
    Sheet(stringResource(R.string.tongues_get)) {
        // Without the list of what there is, every press would ask for one's own language.
        val now = state?.takeIf { offers.isNotEmpty() } ?: return@Sheet
        // At first the package, then the language it was all about.
        val next = page.sought?.let { if (now.all.any(TongueHere::own)) it else GENERAL }
        Warning(now.trouble)
        Field(search, stringResource(R.string.tongue_find), capital = KeyboardCapitalization.Words) { search = it }
        Cards {
            val general = stringResource(R.string.general_package)
            val into = now.own?.let { stringResource(R.string.general_explained, called(it)) } ?: stringResource(R.string.general_first)
            if (general.fits(search)) Offered(GENERAL, general, into, now.all.find(TongueHere::own), next) { asks.take(GENERAL, general, now, offers) }
            for ((offer, name) in all) if (offer.name.fits(search) || name.fits(search)) key(offer.code) {
                val title = if (name.equals(offer.name, ignoreCase = true)) name else "${offer.name} · $name"
                Offered(offer.code, title, size(offer.read ?: 0), now.all.find { !it.own && it.code == offer.code }, next) { asks.take(offer.code, title, now, offers) }
            }
        }
    }
    Questions(asks, state, offers)
}

private fun String.fits(search: String) = contains(search.trim(), ignoreCase = true)

@Composable
private fun Offered(code: String, name: String, about: String, had: TongueHere?, next: String?, ask: () -> Unit) =
    Box(if (code == next) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large) else Modifier) {
        Line(name, about) { Way(had, name, ask) }
    }

/** How far a language has come: a button that asks for it, a ring while it comes, and a sign that it is here. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Way(had: TongueHere?, name: String, ask: () -> Unit) = AnimatedContent(if (had == null) 0 else if (had.ready) 2 else 1, label = "way") { step ->
    Box(Modifier.size(48.dp), Alignment.Center) {
        when (step) {
            0 -> Tap(R.drawable.ic_download, stringResource(R.string.tongue_get, name), onClick = ask)
            1 -> {
                val part by animateFloatAsState(had?.run { got.toFloat() / size.coerceAtLeast(1) } ?: 0f, spring(1f, 60f), label = "came")
                CircularWavyProgressIndicator({ part }, Modifier.matchParentSize().padding(4.dp).clearAndSetSemantics {})
                // The way that was chosen may turn out to be closed.
                Tap(R.drawable.ic_public, "$name: ${stringResource(R.string.tongue_way)}", Modifier.semantics { stateDescription = "${(part * 100).toInt()} %" }, onClick = ask)
            }
            else -> Glyph(R.drawable.ic_check, spoken = stringResource(R.string.tongue_ready), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** A ring goes out from a button that is waited for. */
@Composable
private fun Modifier.calls(on: Boolean): Modifier {
    if (!on) return this
    val color = MaterialTheme.colorScheme.primary
    val beat by rememberInfiniteTransition(label = "calls").animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing)), label = "beat")
    return drawBehind { drawCircle(color, size.minDimension / 2 * (0.4f + 0.7f * beat), alpha = 0.45f * (1 - beat)) }
}

@Composable
private fun Questions(asks: Asks, state: Tongues?, offers: List<TongueOffer>) {
    val core = core
    if (asks.picking) Pick(offers.filter { it.own != null }, state?.own, { asks.picking = false }) { offer, name ->
        // Whoever had the general package wants the new one too, and is asked how it is to come.
        if (offer.code != state?.own && state?.all.orEmpty().any(TongueHere::own)) {
            asks.wish = Wish(name, offer.own ?: 0, false) { session, direct -> session.setTongue(offer.code, direct) }
        } else core.tell { it.setTongue(offer.code, null) }
    }
    asks.wish?.let { wish -> Take(wish, { asks.wish = null }) { direct -> core.tell { wish.take(it, direct) } } }
}

/** The language to translate into, under both of its names. Those the person most likely understands stand first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Pick(offers: List<TongueOffer>, own: String?, close: () -> Unit, pick: (TongueOffer, String) -> Unit) {
    val core = core
    if (core.hidden) return
    val near by produceState<List<String>?>(null) { value = core.ask { it.nearTongues() }.orEmpty() }
    val language = LocalConfiguration.current.locales[0]
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    val all = remember(offers, near, language) {
        val order = Collator.getInstance(language)
        val first = near.orEmpty()
        offers.map { it to called(it.code, language) }
            .sortedWith(compareBy<Pair<TongueOffer, String>> { (offer) -> first.indexOf(offer.code).let { if (it < 0) first.size else it } }.thenComparing({ it.second }, order))
    }
    // The list does not jump once it is known what to begin with.
    val found = if (near == null) emptyList() else all.filter { (offer, name) -> offer.name.fits(search) || name.fits(search) }
    ModalBottomSheet(close, sheetState = state) {
        LazyColumn(Modifier.padding(horizontal = 16.dp)) {
            item { Text(stringResource(R.string.translate_into), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
            stickyHeader {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { Field(search, stringResource(R.string.tongue_find), Modifier.padding(vertical = 8.dp), capital = KeyboardCapitalization.Words) { search = it } }
            }
            items(found, { it.first.code }) { (offer, name) ->
                Row(
                    Modifier.animateItem().fillMaxWidth().clickable(role = Role.Button) {
                        scope.launch { state.hide() }.invokeOnCompletion { close(); pick(offer, name) }
                    }.padding(vertical = 12.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(offer.name, style = MaterialTheme.typography.bodyLarge)
                        if (!name.equals(offer.name, ignoreCase = true)) Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (offer.code == own) Glyph(R.drawable.ic_check, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** Nothing is downloaded before the person has been told how much it is, from where it comes, and has chosen the way: true is past Tor. */
@Composable
private fun Take(wish: Wish, close: () -> Unit, then: (Boolean) -> Unit) {
    if (core.hidden) return
    AlertDialog(
        onDismissRequest = close,
        confirmButton = {
            TextButton({ close(); then(false) }) { Text(stringResource(R.string.tongue_tor)) }
            TextButton({ close(); then(true) }) { Text(stringResource(R.string.tongue_direct)) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
        icon = { Glyph(R.drawable.ic_translate) },
        title = { Text(wish.name, textAlign = TextAlign.Center) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                if (wish.along) Text(stringResource(R.string.general_along))
                Text(stringResource(R.string.tongue_take, size(wish.bytes)))
            }
        },
    )
}

/** Letters are in a language that is not here, or nothing is here at all: the person may go and get it. */
@Composable
fun Missing(code: String, close: () -> Unit) {
    val core = core
    if (core.hidden) return
    val name = called(code)
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton({ close(); core.go(Page.Languages(code)) }) { Text(stringResource(R.string.to_languages)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
        icon = { Glyph(R.drawable.ic_translate) },
        title = { Text(if (code == GENERAL) stringResource(R.string.general_ask) else stringResource(R.string.tongue_ask, name), textAlign = TextAlign.Center) },
        text = { Text(if (code == GENERAL) stringResource(R.string.general_needed) else stringResource(R.string.tongue_needed, name), Modifier.verticalScroll(rememberScrollState())) },
    )
}

/** Whether new letters of this chat are translated by themselves, and from which language. */
@Composable
fun Translated(id: Long) {
    val core = core
    // In a list, as nothing is an answer too: it is switched off.
    val state by remember { core.watch(id, TONGUES) { listOfNotNull(it.chatTongue(id)) } }.collectAsStateWithLifecycle(null)
    var lacks by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val now = state ?: return
    val heard = now.firstOrNull()
    val missing = heard?.missing
    Cards {
        Toggle(
            stringResource(R.string.translate_new), heard != null,
            when {
                missing == GENERAL -> stringResource(R.string.general_missing)
                missing != null -> stringResource(R.string.tongue_missing, called(missing))
                else -> heard?.language?.let { called(it) } ?: stringResource(R.string.tongue_found)
            },
            R.drawable.ic_translate,
            more = { if (missing != null) Tap(R.drawable.ic_download, stringResource(R.string.tongues_get)) { core.go(Page.Languages(missing)) } },
        ) { on ->
            scope.launch {
                lacks = core.ask { s ->
                    s.setChatTongue(id, on)
                    s.chatTongue(id)?.missing
                }
            }
        }
    }
    lacks?.let { Missing(it) { lacks = null } }
}

package com.pwnall.pwnger.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pwnall.pwnger.R
import java.text.BreakIterator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uniffi.msgr.Smile
import uniffi.msgr.Smiles
import uniffi.msgr.allSmiles
import uniffi.msgr.findSmiles
import uniffi.msgr.usualReactions

/** All the emoji in one language: two thousand of them come over from the core only once. */
private object Stock {
    private var language = ""
    private var all = emptyList<Smiles>()

    fun ready(now: String) = all.takeIf { language == now }.orEmpty()

    suspend fun load(now: String) = ready(now).ifEmpty {
        withContext(Dispatchers.Default) { allSmiles(now) }.also {
            all = it
            language = now
        }
    }
}

/** A line of the panel: a heading or an emoji. */
private sealed interface Cell {
    data class Head(val name: String) : Cell
    data class Sign(val smile: Smile, val group: Int) : Cell
}

/** Puts [emoji] in place of what is selected. */
fun TextFieldState.insert(emoji: String) = edit {
    val at = selection.min
    replace(at, selection.max, emoji)
    placeCursorBeforeCharAt(at + emoji.length)
}

/** Takes away what is selected or the whole sign before the cursor, however many letters it is made of. */
fun TextFieldState.rub() = edit {
    val end = selection.max
    val start = if (selection.collapsed) BreakIterator.getCharacterInstance().run { setText(this@edit.toString()); if (end == 0) 0 else preceding(end) } else selection.min
    delete(start, end)
}

/** The emoji by groups, those used most first, and a search in all our languages. [marked] ones have been chosen already. */
@Composable
fun Board(modifier: Modifier = Modifier, marked: Set<String> = emptySet(), hunt: (Boolean) -> Unit = {}, end: @Composable () -> Unit = {}, choose: (String) -> Unit) {
    val language = stringResource(R.string.language_tag)
    val usual = stringResource(R.string.often_used)
    val all by produceState(Stock.ready(language), language) { value = Stock.load(language) }
    val sought = remember { TextFieldState() }
    val words = sought.string
    val found by produceState<List<String>?>(null, words) {
        if (words.isNotBlank()) {
            delay(150)
            value = withContext(Dispatchers.Default) { findSmiles(words) }
        } else value = null
    }
    val known = remember(all) { all.flatMap { it.all }.associateBy { it.text } }
    val cells = remember(all, found) {
        fun signs(of: List<String>): List<Cell> = of.map { Cell.Sign(known[it] ?: Smile(it, it, emptyList()), 0) }
        found?.let(::signs) ?: buildList<Cell> {
            add(Cell.Head(usual))
            addAll(signs(usualReactions()))
            all.forEachIndexed { i, group ->
                add(Cell.Head(group.name))
                group.all.mapTo(this) { Cell.Sign(it, i + 1) }
            }
        }
    }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(found) { grid.scrollToItem(0) }
    // Other skins of the emoji that is held.
    var others by remember { mutableStateOf<Smile?>(null) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Seeker(sought, hunt, Modifier.weight(1f))
            end()
        }
        val skins = others
        AnimatedContent(skins, label = "skins") { now ->
            if (now != null) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                for (each in listOf(now.text) + now.others) Sign(each, if (each == now.text) now.name else "${now.name} $each", each in marked) {
                    others = null
                    choose(each)
                }
                Tap(R.drawable.ic_close, stringResource(R.string.close)) { others = null }
            }
        }
        if (found?.isEmpty() == true) Text(stringResource(R.string.not_found), Modifier.padding(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        LazyVerticalGrid(GridCells.Adaptive(44.dp), Modifier.weight(1f).padding(horizontal = 8.dp), grid) {
            items(cells, span = { if (it is Cell.Head) GridItemSpan(maxLineSpan) else GridItemSpan(1) }, contentType = { it::class }) { cell ->
                when (cell) {
                    is Cell.Head -> Text(
                        cell.name, Modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp).semantics { heading() }, MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    is Cell.Sign -> Sign(cell.smile.text, cell.smile.name, cell.smile.text in marked, { others = cell.smile }.takeIf { cell.smile.others.isNotEmpty() }) { choose(cell.smile.text) }
                }
            }
        }
        if (found == null) {
            val now by remember(cells) { derivedStateOf { cells.drop(grid.firstVisibleItemIndex).firstNotNullOfOrNull { it as? Cell.Sign }?.group ?: 0 } }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                all.forEachIndexed { i, group ->
                    val back by animateColorAsState(if (now == i + 1) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, label = "group")
                    Box(
                        Modifier.weight(1f).heightIn(min = 40.dp).padding(2.dp).clip(CircleShape).background(back)
                            .clickable(role = Role.Tab) { scope.launch { grid.scrollToItem(cells.indexOfFirst { it is Cell.Sign && it.group == i + 1 } - 1) } }
                            .clearAndSetSemantics { contentDescription = group.name },
                        Alignment.Center,
                    ) { Text(group.sign, fontSize = with(LocalDensity.current) { 18.dp.toSp() }) }
                }
            }
        }
    }
}

@Composable
private fun Sign(emoji: String, name: String, marked: Boolean, hold: (() -> Unit)? = null, pick: () -> Unit) = Box(
    Modifier.size(44.dp).clip(CircleShape).background(if (marked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
        .combinedClickable(role = Role.Button, onLongClick = hold, onClick = pick).clearAndSetSemantics {
            contentDescription = name.ifEmpty { emoji }
            // Said only of a chosen one: where nothing can be chosen there is no reason to say that it is not.
            if (marked) selected = true
        },
    // They are pictures: a large font of the system would push them out of their places.
    Alignment.Center,
) { Text(emoji, fontSize = with(LocalDensity.current) { 27.dp.toSp() }, textAlign = TextAlign.Center) }

@Composable
private fun Seeker(text: TextFieldState, hunt: (Boolean) -> Unit, modifier: Modifier) = Surface(modifier.padding(vertical = 6.dp), CircleShape, MaterialTheme.colorScheme.surfaceContainerHighest) {
    val hint = stringResource(R.string.search)
    Row(Modifier.heightIn(min = 44.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Glyph(R.drawable.ic_search, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        BasicTextField(
            text, Modifier.weight(1f).onFocusChanged { hunt(it.isFocused) }.semantics { contentDescription = hint },
            textStyle = MaterialTheme.typography.bodyLarge.copy(MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), lineLimits = TextFieldLineLimits.SingleLine,
            decorator = { inner ->
                if (text.text.isEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
                inner()
            },
        )
        if (text.text.isNotEmpty()) Glyph(R.drawable.ic_close, Modifier.size(24.dp).clip(CircleShape).clickable { text.clearText() }, stringResource(R.string.clear))
    }
}

enum class Panel { Smiles, Stickers }

/** With no keyboard seen yet nobody knows how tall it is. */
private val TALL = 300.dp

/** So much of the emoji stays over the keyboard while somebody types there. */
private val OVER = 220.dp

/**
 * The room at the lower edge: for the bars of the system, for the keyboard or for the panel, which is as tall as the keyboard
 * was. [typing] means the panel is open for a search and lies over the keyboard, [recalled] that it has made room for it.
 */
@Composable
fun Tray(panel: Panel?, typing: Boolean, recalled: Boolean, content: @Composable (Panel) -> Unit) {
    val dense = LocalDensity.current
    val (ime, bars) = WindowInsets.ime to WindowInsets.navigationBars
    val side = LocalConfiguration.current.orientation
    var seen by rememberSaveable(side) { mutableIntStateOf(0) }
    val most = LocalWindowInfo.current.containerSize.height * 3 / 5
    val tall = (if (seen > 0) seen else with(dense) { TALL.roundToPx() }).coerceAtMost(most)
    val open = remember { Animatable(if (panel != null) 1f else 0f) }
    // While it goes away it keeps what it showed.
    var last by remember { mutableStateOf(panel) }
    if (panel != null) last = panel
    LaunchedEffect(side) { snapshotFlow { ime.getBottom(dense) }.collect { if (it > seen) seen = it } }
    LaunchedEffect(panel != null) {
        val keyboard = ime.getBottom(dense) > bars.getBottom(dense)
        when {
            // The one takes the place of the other: the field must not jump.
            panel != null && keyboard -> open.snapTo(1f)
            panel != null -> open.animateTo(1f, spring(1f, 700f))
            else -> {
                val back = recalled && open.value > 0f && withTimeoutOrNull(KEYBOARD_MS) { snapshotFlow { ime.getBottom(dense) }.first { it >= tall } } != null
                if (back) open.snapTo(0f) else open.animateTo(0f, spring(1f, 700f))
                last = null
            }
        }
    }
    Box(Modifier.fillMaxWidth().clipToBounds().layout { inner, room ->
        val under = ime.getBottom(this)
        // On its side a phone has less room than that.
        val height = maxOf(bars.getBottom(this), under, (tall * open.value).toInt(), if (typing) under + OVER.roundToPx() else 0).coerceAtMost(room.maxHeight)
        val placed = inner.measure(room.copy(minHeight = 0, maxHeight = if (typing) height else maxOf(tall, height).coerceAtMost(room.maxHeight)))
        layout(room.maxWidth, height) { placed.place(0, 0) }
    }) {
        last?.let { now ->
            // In a search its content ends where the keyboard begins, and the keyboard may go while the cursor is still there.
            val above = if (typing) Dp.Infinity else with(dense) { maxOf(tall, 1).toDp() }
            Surface(Modifier.fillMaxWidth().heightIn(max = above), color = MaterialTheme.colorScheme.surfaceContainer) {
                AnimatedContent(now, Modifier.fillMaxSize().navigationBarsPadding().let { if (typing) it.imePadding() else it }, { fadeIn() togetherWith fadeOut() }, label = "panel") { content(it) }
            }
        }
    }
}

/** The keyboard needs some time to come. If it does not, a real one is connected, and the panel just closes. */
private const val KEYBOARD_MS = 400L

/** The sign by the field: a tap opens the emoji, holding opens the stickers, and a tap on the open panel brings the keyboard back. */
@Composable
fun PanelSwitch(open: Boolean, modifier: Modifier, hold: () -> Unit, tap: () -> Unit) {
    val label = stringResource(if (open) R.string.to_keyboard else R.string.smiles)
    Box(
        modifier.size(48.dp).clip(CircleShape).combinedClickable(role = Role.Button, onLongClickLabel = stringResource(R.string.stickers), onLongClick = hold, onClick = tap)
            .semantics { contentDescription = label },
        Alignment.Center,
    ) {
        AnimatedContent(open, transitionSpec = { (scaleIn(spring(0.5f, 500f), 0.4f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.4f) + fadeOut()) }, label = "switch") {
            Glyph(if (it) R.drawable.ic_keyboard else R.drawable.ic_mood, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The two pages of the panel and what switches between them. */
@Composable
fun Pages(now: Panel, turn: (Panel) -> Unit, content: @Composable () -> Unit) = Column(Modifier.fillMaxSize()) {
    Box(Modifier.weight(1f)) { content() }
    Row(Modifier.fillMaxWidth().padding(6.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        for ((page, label) in listOf(Panel.Smiles to R.string.smiles, Panel.Stickers to R.string.stickers)) {
            val back by animateColorAsState(if (now == page) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, label = "page")
            Text(
                stringResource(label), Modifier.clip(CircleShape).background(back).clickable(role = Role.Tab) { turn(page) }.padding(horizontal = 18.dp, vertical = 10.dp),
                if (now == page) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

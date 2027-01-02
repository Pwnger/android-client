package com.pwnall.pwnger.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.LISTED
import com.pwnall.pwnger.R
import com.pwnall.pwnger.TALES
import com.pwnall.pwnger.Talk
import com.pwnall.pwnger.core
import kotlinx.coroutines.delay
import uniffi.msgr.Content
import uniffi.msgr.Letter
import uniffi.msgr.Listed
import uniffi.msgr.Portrait
import uniffi.msgr.Ticked
import uniffi.msgr.longestPoint
import uniffi.msgr.mostPoints

/** So many faces stand by a point, and a plus if there are more people. */
private const val FACES = 2

/** Those who have ticked [point], the earliest first. */
fun Letter.ticked(point: Int) = ticks.filter { point in it.points }

/** What of a list goes to another program. */
val Listed.lines get() = (listOfNotNull(title.ifEmpty { null }) + points.map { "• $it" }).joinToString("\n")

@Composable
private fun Ticked.called() = if (mine) stringResource(R.string.you) else name.ifEmpty { stringResource(R.string.former_member) }

/** A photo of whoever has ticked, or the first letter of the name. */
@Composable
private fun Who(of: Ticked, side: Dp) {
    val core = core
    val talks by core.talks.collectAsStateWithLifecycle()
    val own by remember { core.watch(TALES) { it.card() } }.collectAsStateWithLifecycle(null)
    val photo: Portrait? = if (of.mine) own?.photo else (talks?.find { it.id == of.contact } as? Talk.Person)?.contact?.photo
    val image = photo?.let { picture(it.blob, LISTED)?.getOrNull() }
    Box(Modifier.size(side).clip(CircleShape).background(MaterialTheme.colorScheme.tertiaryContainer).clearAndSetSemantics {}, Alignment.Center) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(
            initial(if (of.mine) own?.name?.ifEmpty { null } ?: of.called() else of.called()), color = MaterialTheme.colorScheme.onTertiaryContainer,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = MaterialTheme.typography.labelLarge.fontSize * (side / 28.dp)),
        )
    }
}

/** A list in a letter: everybody in the chat ticks it. */
@Composable
fun Points(m: Letter, list: Listed, chat: Long, may: Boolean, hold: () -> Unit) = Column(Modifier.widthIn(min = 240.dp).padding(horizontal = 6.dp, vertical = 6.dp)) {
    val core = core
    val done = list.points.indices.count { m.ticked(it).isNotEmpty() }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(list.title.ifEmpty { stringResource(R.string.checklist) }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.count_of, done, list.points.size), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
    val part by animateFloatAsState(done.toFloat() / list.points.size.coerceAtLeast(1), spring(0.8f, 200f), label = "done")
    LinearProgressIndicator({ part }, Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp).clearAndSetSemantics {})
    var asked by remember { mutableStateOf<Int?>(null) }
    list.points.forEachIndexed { i, point ->
        val people = m.ticked(i)
        val mine = people.any { it.mine }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .combinedClickable(enabled = may, onLongClickLabel = stringResource(R.string.actions), onLongClick = hold) { core.tell { it.tick(chat, m.seq, i, !mine) } }
                    .semantics { role = Role.Checkbox; toggleableState = ToggleableState(mine) }
                    .heightIn(min = 44.dp).padding(horizontal = 4.dp, vertical = 6.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Check(people.isNotEmpty(), mine)
                val color by animateColorAsState(if (people.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, label = "point")
                Text(point, color = color, textDecoration = TextDecoration.LineThrough.takeIf { people.isNotEmpty() }, style = MaterialTheme.typography.bodyLarge)
            }
            if (people.isNotEmpty()) Faces(people) { asked = i }
        }
    }
    asked?.let { i -> if (m.ticked(i).isEmpty()) asked = null else People(list.points[i], m.ticked(i)) { asked = null } }
}

/** Ticked only by others it is pale: a tap adds our own. */
@Composable
private fun Check(on: Boolean, mine: Boolean) {
    val colors = MaterialTheme.colorScheme
    val fill by animateFloatAsState(if (on) 1f else 0f, spring(0.55f, 500f), label = "fill")
    val drawn by animateFloatAsState(if (on) 1f else 0f, spring(1f, 260f), label = "tick")
    val back by animateColorAsState(if (mine) colors.primary else colors.outline, label = "back")
    Canvas(Modifier.size(24.dp)) {
        val edge = 2.dp.toPx()
        drawCircle(if (on) back else colors.outline, size.minDimension / 2 - edge / 2, style = Stroke(edge))
        drawCircle(back, (size.minDimension / 2 * fill).coerceAtLeast(0f))
        if (drawn <= 0f) return@Canvas
        val (w, h) = size.width to size.height
        val whole = Path().apply {
            moveTo(w * 0.28f, h * 0.52f)
            lineTo(w * 0.44f, h * 0.67f)
            lineTo(w * 0.73f, h * 0.36f)
        }
        val measure = PathMeasure().apply { setPath(whole, false) }
        val piece = Path().also { measure.getSegment(0f, measure.length * drawn, it) }
        drawPath(piece, colors.surface, style = Stroke(edge * 1.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** One lies a little over another; a tap shows everybody. */
@Composable
private fun Faces(people: List<Ticked>, ask: () -> Unit) {
    val ring = if (people.any { it.mine }) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val names = people.map { it.called() }.joinToString()
    val spoken = stringResource(R.string.ticked_by, names)
    Row(
        Modifier.clip(CircleShape).clickable(onClickLabel = stringResource(R.string.who_ticked), role = Role.Button, onClick = ask).clearAndSetSemantics { contentDescription = spoken }
            .heightIn(min = 44.dp).padding(horizontal = 4.dp).animateContentSize(),
        Arrangement.spacedBy((-8).dp), Alignment.CenterVertically,
    ) {
        for (person in people.take(FACES)) key(person.contact, person.mine, person.name) {
            val grown = remember { Animatable(0.3f) }
            LaunchedEffect(Unit) { grown.animateTo(1f, spring(0.45f, 500f)) }
            Box(Modifier.graphicsLayer { scaleX = grown.value; scaleY = grown.value }.border(1.5.dp, ring, CircleShape).padding(1.5.dp)) { Who(person, 22.dp) }
        }
        if (people.size > FACES) Box(Modifier.size(25.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), Alignment.Center) {
            Text("+", color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Everybody who has ticked this point. */
@Composable
private fun People(point: String, people: List<Ticked>, close: () -> Unit) {
    if (core.hidden) return
    AlertDialog(
        close, { Quiet(stringResource(R.string.close), onClick = close) }, title = { Text(stringResource(R.string.who_ticked)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text(point)
                for (person in people) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Who(person, 36.dp)
                    Text(person.called(), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
    )
}

/** Writes a list. What is written waits for the next time if it is not sent. */
@Composable
fun ChecklistPage(page: Page.Checklist) {
    val core = core
    var title by remember { mutableStateOf("") }
    // Each line keeps its number: otherwise taking one away would move the words under the cursor.
    val lines = remember { mutableStateListOf<Pair<Int, String>>() }
    var next by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val most = remember { mostPoints() }
    LaunchedEffect(Unit) {
        val old = core.ask(core.lane) { s -> s.draft(page.chat).let { it.list ?: Listed("", emptyList()) } } ?: return@LaunchedEffect
        title = old.title
        old.points.forEach { lines += next++ to it }
        ready = true
    }
    fun written() = Listed(title.trim(), lines.map { it.second.trim() }.filter { it.isNotEmpty() })
    val now = written()
    // Read anew each time: the last letters may not have been drawn yet.
    fun kept() = written().takeIf { it.title.isNotEmpty() || it.points.isNotEmpty() }
    // As on the page of the network: behind the curtain the duress password may have opened another database.
    val own = remember { core.session.value }
    fun keep() = kept().let { list -> core.tell(core.lane) { s -> if (s === own) s.keepList(page.chat, list) } }
    LaunchedEffect(now, ready) {
        if (!ready || sent) return@LaunchedEffect
        core.listing = page.chat to ::kept
        delay(300)
        if (!sent) keep()
    }
    var left by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            left = true
            if (ready && !sent) keep()
            if (core.listing?.first == page.chat) core.listing = null
        }
    }
    // There is always an empty line at the end, until there is no more room.
    LaunchedEffect(ready, lines.lastOrNull()?.second?.isBlank(), lines.size) {
        if (ready && lines.lastOrNull()?.second?.isBlank() != true && lines.size < most) lines += next++ to ""
    }
    Sheet(stringResource(R.string.new_checklist)) {
        if (!ready) return@Sheet Box(Modifier.fillMaxWidth(), Alignment.Center) { Waiting() }
        val longest = remember { longestPoint() }
        Field(title, stringResource(R.string.list_title), action = ImeAction.Next, most = longest, enabled = !sent) { title = it }
        Column(Modifier.animateContentSize(), Arrangement.spacedBy(8.dp)) {
            for ((id, words) in lines.toList()) key(id) {
                val end: @Composable (() -> Unit)? = if (words.isEmpty()) null else ({ Tap(R.drawable.ic_close, stringResource(R.string.remove_point), enabled = !sent) { lines.removeAll { it.first == id } } })
                Field(words, stringResource(R.string.point), action = ImeAction.Next, most = longest, enabled = !sent, end = end) { new ->
                    val at = lines.indexOfFirst { it.first == id }
                    if (at >= 0) lines[at] = id to new
                }
            }
        }
        Text(
            stringResource(R.string.count_of, now.points.size, most), Modifier.fillMaxWidth(), MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium,
        )
        // It goes on when the page is left.
        val work = remember { Work(core.scope) }
        Main(stringResource(R.string.send), Modifier.fillMaxWidth(), now.points.isNotEmpty(), work.busy) {
            work.run {
                // The last letters may not have been drawn yet.
                val list = written()
                if (core.pages.last() != page || list.points.isEmpty()) return@run
                // From here on it is not kept again, whoever leaves the page meanwhile. If it cannot go, it is kept already.
                sent = true
                core.listing = null
                core.ask(core.lane) { it.keepList(page.chat, list); it.sendList(page.chat, page.to, list); true } ?: run {
                    sent = false
                    return@run
                }
                core.studio.answered(page.chat, page.to)
                // The same page may have been opened anew meanwhile.
                if (!left && core.pages.last() == page) core.back()
            }
        }
    }
}

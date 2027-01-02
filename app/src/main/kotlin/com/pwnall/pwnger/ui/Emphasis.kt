package com.pwnall.pwnger.ui

import android.content.ClipData
import android.content.Intent
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.input.ExpandPolicy
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.pwnall.pwnger.Core
import com.pwnall.pwnger.R
import com.pwnall.pwnger.core
import kotlinx.coroutines.launch
import uniffi.msgr.Address
import uniffi.msgr.Mark
import uniffi.msgr.Words

/** The emphasis there is. One text may have several at once. */
enum class Look(@param:StringRes val label: Int) {
    Bold(R.string.bold),
    Italic(R.string.italic),
    Underline(R.string.underline),
    Strike(R.string.strike),
    Hidden(R.string.hidden_look);

    val bit = 1 shl ordinal
}

private val Mark.bits get() = (if (bold) 1 else 0) or (if (italic) 2 else 0) or (if (underline) 4 else 0) or (if (strike) 8 else 0) or (if (hidden) 16 else 0)

private fun mark(start: Int, end: Int, bits: Int) = Mark(start, end, bits and 1 != 0, bits and 2 != 0, bits and 4 != 0, bits and 8 != 0, bits and 16 != 0)

val Mark.style
    get() = SpanStyle(
        fontWeight = if (bold) FontWeight.Bold else null,
        fontStyle = if (italic) FontStyle.Italic else null,
        // One span has only one decoration, and the next one on top would replace it.
        textDecoration = if (!underline && !strike) null
        else TextDecoration.combine(listOfNotNull(TextDecoration.Underline.takeIf { underline }, TextDecoration.LineThrough.takeIf { strike })),
    )

/** Whoever writes the hidden words has to read them: in the field they only stand on another ground. */
private val Ground = Color(0x60909090)

/** What is typed and how it looks. */
val TextFieldState.words
    get() = Words(string, textStyles.getSpanStyles(TextRange(0, text.length)).map { (style, start, end) ->
        val line = style.textDecoration ?: TextDecoration.None
        Mark(start, end, style.fontWeight == FontWeight.Bold, style.fontStyle == FontStyle.Italic, TextDecoration.Underline in line, TextDecoration.LineThrough in line, style.background == Ground)
    }.sortedBy { it.start })

/** The field itself moves the marks with the letters. New ones at the edge of a marked part do not belong to it. */
private fun TextFieldBuffer.paint(marks: List<Mark>) {
    getSpanStyles(TextRange(0, length)).forEach { removeStyle(it) }
    for (m in marks) addStyle(if (m.hidden) m.style.copy(background = Ground) else m.style, TextRange(m.start, m.end), ExpandPolicy.InsideOnly)
}

fun TextFieldState.put(words: Words) = edit {
    replace(0, length, words.text)
    paint(words.marks)
    placeCursorAtEnd()
}

/** What was typed after [sent]. */
fun Words.after(sent: Words): Words {
    val from = sent.text.length
    if (!text.startsWith(sent.text)) return this
    return Words(text.substring(from), marks.filter { it.end > from }.map { it.copy(start = maxOf(it.start - from, 0), end = it.end - from) })
}

/** The letter has gone. What was typed after it meanwhile stays. */
fun TextFieldState.sent(flight: Core.Flight) {
    val left = flight.rest(words).text.length
    if (left < string.length) edit { delete(0, length - left) }
}

/** Gives [look] to the selected letters or, if all of them have it already, takes it away. */
fun TextFieldState.switch(look: Look) {
    val chosen = selection.min until selection.max
    val bits = IntArray(text.length)
    for (m in words.marks) for (i in m.start until m.end) bits[i] = bits[i] or m.bits
    val has = chosen.all { bits[it] and look.bit != 0 }
    for (i in chosen) bits[i] = if (has) bits[i] and look.bit.inv() else bits[i] or look.bit
    val edges = bits.indices.filter { it == 0 || bits[it] != bits[it - 1] } + bits.size
    edit { paint(edges.zipWithNext { from, to -> mark(from, to, bits[from]) }.filter { it.bits != 0 }) }
}

/** The styles stand in the menu that the system shows over selected words. */
fun Modifier.emphasis(text: TextFieldState, words: Resources) = appendTextContextMenuComponents {
    if (!text.selection.collapsed) for (look in Look.entries) item(look, words.getString(look.label)) {
        text.switch(look)
        close()
    }
}

/**
 * A tap opens a link, or uncovers the words that are [covered]. A long press means the whole letter here too, which a link of
 * the system would not let through.
 */
fun Modifier.links(
    links: List<Address>, laid: () -> TextLayoutResult?, hold: () -> Unit, covered: List<Mark>, show: String, uncover: () -> Unit, open: (Address) -> Unit,
) = if (links.isEmpty() && covered.isEmpty()) this
else pointerInput(links, covered) {
    detectTapGestures(onLongPress = { hold() }) { at ->
        val seen = laid() ?: return@detectTapGestures
        // By the letter and not by the place: in a line with Arabic and Latin words other ones may stand between two parts of what
        // is hidden.
        val letter = seen.letter(at) ?: return@detectTapGestures
        val link = links.find { letter >= it.start && letter < it.end }
        if (link != null) open(link) else if (covered.any { letter >= it.start && letter < it.end }) uncover()
    }
}
    // With more than 32 actions in one place Compose throws.
    .semantics {
        val bare = if (covered.isEmpty()) emptyList() else listOf(CustomAccessibilityAction(show) { uncover(); true })
        customActions = bare + links.take(20).map { CustomAccessibilityAction(it.address) { open(it); true } }
    }

private fun TextLayoutResult.letter(at: Offset): Int? {
    // The place between two letters that is the nearest one: the finger is on one of them, or beside the text.
    val near = getOffsetForPosition(at)
    // An emoji and a letter with signs on it take several places, and only the first of them has a width.
    val before = (near - 1 downTo 0).find { getBoundingBox(it).width > 0 }
    return listOfNotNull(before, near).find { it in layoutInput.text.indices && getBoundingBox(it).contains(at) }
}

/**
 * The words of a link may say anything, so the person sees where it really leads. [said] comes when there is a notice to be
 * seen, [chat] is the one with the link: only letters have links of ours.
 */
@Composable
fun Leaving(link: Address, said: () -> Unit = {}, chat: Long? = null, close: () -> Unit) {
    val core = core
    if (link.own && chat != null) return LaunchedEffect(link) {
        core.go(Page.Follow(chat, link.address))
        close()
    }
    if (core.hidden) return
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val copied = stringResource(R.string.copied)
    AlertDialog(
        onDismissRequest = close,
        confirmButton = {
            Quiet(stringResource(R.string.open)) {
                close()
                if (!context.show(Intent(Intent.ACTION_VIEW, link.address.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))) said()
            }
        },
        dismissButton = {
            Row {
                Quiet(stringResource(R.string.copy)) {
                    close()
                    said()
                    core.scope.launch {
                        clipboard.setClipEntry(ClipData.newPlainText("", link.address).toClipEntry())
                        core.say(copied)
                    }
                }
                Quiet(stringResource(R.string.cancel), onClick = close)
            }
        },
        title = { Text(stringResource(R.string.open_site)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                // The address may be long, so it comes last.
                Text(stringResource(R.string.site_about))
                link.name?.let { Text(stringResource(R.string.site_name, it)) }
                Text(link.address, color = MaterialTheme.colorScheme.onSurface)
            }
        },
    )
}

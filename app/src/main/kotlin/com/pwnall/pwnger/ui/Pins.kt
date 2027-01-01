package com.pwnall.pwnger.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pwnall.pwnger.R
import com.pwnall.pwnger.core
import uniffi.msgr.Letter

/** How many of them the marks at the edge show at most. */
private const val MARKS = 4

/** Which of the [pins] to show after a change: what has just been pinned, then what was shown, then the last of them. */
internal fun shown(pins: List<Long>, before: List<Long>, now: Long?): Long? =
    pins.lastOrNull { before.isNotEmpty() && it !in before } ?: now?.takeIf { it in pins } ?: pins.lastOrNull()

/** The pinned letters stand over the chat. A tap leads to the one that is shown and shows the one before it. */
@Composable
fun Pins(chat: Long, pins: List<Letter>, may: Boolean, go: (Long) -> Unit) {
    val core = core
    var now by remember { mutableStateOf<Long?>(null) }
    var before by remember { mutableStateOf(emptyList<Long>()) }
    val all = pins.map { it.seq }
    LaunchedEffect(all) {
        now = shown(all, before, now)
        before = all
    }
    var asked by remember { mutableStateOf<Long?>(null) }
    asked?.let { seq ->
        Sure(stringResource(R.string.unpin_sure), stringResource(R.string.unpin_about), stringResource(R.string.unpin), { asked = null }) { core.tell { it.pinLetter(chat, seq, false) } }
    }
    // Already in this frame, or the bar would blink when the one it shows is taken off.
    val place = all.indexOf(shown(all, before, now))
    // While the bar goes away it keeps what it showed.
    var last by remember { mutableStateOf<Pair<Letter, Int>?>(null) }
    if (place >= 0) last = pins[place] to place
    Appear(place >= 0) {
        val (m, at) = last ?: return@Appear
        val title = if (all.size < 2) stringResource(R.string.pinned_letter) else stringResource(R.string.pinned_letter_of, at + 1, all.size)
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clickable(onClickLabel = stringResource(R.string.to_original)) {
                        go(m.seq)
                        if (place >= 0) now = all[(place + all.size - 1) % all.size]
                    }.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    val marks = all.size.coerceIn(1, MARKS)
                    Column(Modifier.height(36.dp), Arrangement.spacedBy(2.dp)) {
                        for (i in 0 until marks) {
                            val color by animateColorAsState(MaterialTheme.colorScheme.primary.copy(alpha = if (i == at * marks / all.size.coerceAtLeast(1)) 1f else 0.3f), label = "mark")
                            Box(Modifier.width(3.dp).weight(1f).background(color, CircleShape))
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        AnimatedContent(m.seq to LocalResources.current.gist(m.content), transitionSpec = {
                            (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
                        }, label = "pin") { (_, words) ->
                            Text(words, Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (may) Tap(R.drawable.ic_close, stringResource(R.string.unpin)) { asked = m.seq }
            }
        }
    }
}

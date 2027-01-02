package com.pwnall.pwnger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.launch
import com.pwnall.pwnger.R
import uniffi.msgr.eyes

/** The flag and the name: a flag emoji is two special letters of the country code. */
fun country(code: String, language: Locale): String {
    val flag = code.map { Character.toString(0x1F1E6 + (it - 'A')) }.joinToString("")
    return "$flag ${Locale.Builder().setRegion(code).build().getDisplayCountry(language)}"
}

/** A line with the chosen countries, under it a list with a search. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Countries(title: String, chosen: List<String>, change: ((List<String>) -> List<String>) -> Unit) {
    val language = LocalConfiguration.current.locales[0]
    var open by remember { mutableStateOf(false) }
    val names = chosen.map { country(it, language) }
    val short = if (names.size > SHOWN) names.take(SHOWN).joinToString() + " + ${names.size - SHOWN}" else names.joinToString()
    Line(title, short.ifEmpty { stringResource(R.string.no_countries) }, R.drawable.ic_public, { open = true })
    if (!open || core.hidden) return
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    ModalBottomSheet({ open = false }, sheetState = state) {
        Pick(title, chosen, language, change) { scope.launch { state.hide() }.invokeOnCompletion { open = false } }
    }
}

private const val SHOWN = 4

@Composable
private fun Pick(title: String, chosen: List<String>, language: Locale, change: ((List<String>) -> List<String>) -> Unit, close: () -> Unit) {
    var search by remember { mutableStateOf("") }
    // Those chosen before go first; the one chosen now does not jump away.
    val all = remember(language) {
        val order = Collator.getInstance(language)
        Locale.getISOCountries().map { it to country(it, language) }
            .sortedWith(compareBy<Pair<String, String>> { it.first !in chosen }.thenComparing({ it.second.substringAfter(' ') }, order))
    }
    val found = all.filter { (code, name) -> name.contains(search.trim(), ignoreCase = true) || code.equals(search.trim(), ignoreCase = true) }
    var asked by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            // In the list: with large letters in a low window they would leave no room for it.
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (count in listOf(5, 9, 14)) {
                            val on = chosen.containsAll(eyes(count))
                            FilterChip(on, { if (on) change { it - eyes(count).toSet() } else asked = count }, { Text(pluralStringResource(R.plurals.eyes, count, count)) })
                        }
                    }
                }
            }
            stickyHeader {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { Field(search, stringResource(R.string.find_country), Modifier.padding(vertical = 8.dp), capital = KeyboardCapitalization.Words) { search = it } }
            }
            items(found, { it.first }) { (code, name) ->
                val on = code in chosen
                Row(
                    Modifier.animateItem().fillMaxWidth().toggleable(on, role = Role.Checkbox) { on -> change { if (on) (it + code).distinct() else it - code } }.padding(vertical = 12.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                ) {
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Checkbox(on, null)
                }
            }
        }
        Main(stringResource(R.string.done), Modifier.fillMaxWidth().padding(bottom = 16.dp), onClick = close)
    }
    asked?.let { count ->
        val list = eyes(count).joinToString("\n") { country(it, language) }
        Sure(pluralStringResource(R.plurals.eyes, count, count), stringResource(R.string.eyes_about, list), stringResource(R.string.exclude), { asked = null }) {
            change { (it + eyes(count)).distinct() }
        }
    }
}

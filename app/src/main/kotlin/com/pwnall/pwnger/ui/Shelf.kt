package com.pwnall.pwnger.ui

import android.text.format.DateUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.Player
import com.pwnall.pwnger.R
import com.pwnall.pwnger.core
import kotlinx.coroutines.launch
import uniffi.msgr.Content
import uniffi.msgr.Letter

/** What has been sent in a chat, each kind on a page of its own. */
enum class Shelf(val title: Int, val icon: Int) {
    Photos(R.string.photos, R.drawable.ic_image),
    Videos(R.string.videos, R.drawable.ic_movie),
    Sounds(R.string.sounds, R.drawable.ic_mic),
    Files(R.string.kept_files, R.drawable.ic_draft);

    fun holds(what: Content) = when (this) {
        Photos -> what is Content.Photo
        Videos -> what is Content.Video || what is Content.Circle
        Sounds -> what is Content.Voice
        Files -> what is Content.File
    }
}

/** The way to them from the page of a chat, with how many there are. */
@Composable
fun Shelves(chat: Long) {
    val core = core
    val all by remember { core.watch(chat) { it.gallery(chat) } }.collectAsStateWithLifecycle(emptyList())
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge), Arrangement.spacedBy(3.dp)) {
        for (shelf in Shelf.entries) {
            val count = all.count { shelf.holds(it.content) }
            val title = stringResource(shelf.title)
            Surface({ core.go(Page.Media(chat, shelf)) }, Modifier.weight(1f).semantics { contentDescription = "$title: $count" }, count > 0, RoundedCornerShape(6.dp), MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.padding(vertical = 14.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                    val color = if (count > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    Glyph(shelf.icon, tint = color)
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                    Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun moment(ms: Long) = DateUtils.formatDateTime(LocalContext.current, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaPage(page: Page.Media) {
    val core = core
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = remember { Player(context, scope) }
    DisposableEffect(player) { onDispose { player.stop() } }
    val all by remember { core.watch(page.chat) { it.gallery(page.chat) } }.collectAsStateWithLifecycle(null)
    // The sound of a letter that is gone must not go on.
    LaunchedEffect(all) { if (player.playing != null && all?.none { (it.content as? Content.Voice)?.blob == player.playing } == true) player.stop() }
    val pages = rememberPagerState(page.first.ordinal) { Shelf.entries.size }
    // Not in the rows: one that has left the screen would not hear where to save.
    val save = saver()
    Scaffold(topBar = {
        Column {
            TopAppBar({ Text(stringResource(R.string.sent_here)) }, navigationIcon = { Tap(R.drawable.ic_arrow_back, stringResource(R.string.back), onClick = core::back) })
            PrimaryTabRow(pages.currentPage) {
                for (shelf in Shelf.entries) Tab(pages.currentPage == shelf.ordinal, { scope.launch { pages.animateScrollToPage(shelf.ordinal) } }, text = { Text(stringResource(shelf.title), maxLines = 1, overflow = TextOverflow.Ellipsis) })
            }
        }
    }) { room ->
        HorizontalPager(pages, Modifier.padding(room).fillMaxSize()) { at ->
            val shelf = Shelf.entries[at]
            val here = all?.filter { shelf.holds(it.content) } ?: return@HorizontalPager
            if (here.isEmpty()) return@HorizontalPager Box(Modifier.fillMaxSize(), Alignment.Center) { Text(stringResource(R.string.nothing_here), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
            if (shelf == Shelf.Photos || shelf == Shelf.Videos) LazyVerticalGrid(GridCells.Adaptive(112.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(here, { it.seq }) { Tile(it, page.chat, Modifier.animateItem()) }
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(here, { it.seq }) { Kept(it, page.chat, player, save, Modifier.animateItem()) }
            }
        }
    }
}

/** A photo or the first frame of a video. A tap opens it, and what has not come yet leads to its letter. */
@Composable
private fun Tile(m: Letter, chat: Long, modifier: Modifier) {
    val core = core
    val grown = remember { Animatable(0.8f) }
    LaunchedEffect(Unit) { grown.animateTo(1f, spring(0.7f, 400f)) }
    val what = m.content
    val length = when (what) {
        is Content.Video -> length(what.ms)
        is Content.Circle -> length(what.ms)
        else -> null
    }
    Box(
        modifier.aspectRatio(1f).graphicsLayer { scaleX = grown.value; scaleY = grown.value }.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClickLabel = moment(m.timeMs)) {
                when {
                    !what.savable -> {
                        core.visit()
                        core.go(Page.Chat(chat, m.seq))
                    }
                    what is Content.Photo -> core.go(Page.Photo(chat, m.seq, what.blob))
                    what is Content.Video -> core.go(Page.Watch(chat, m.seq, what.blob, what.width, what.height))
                    what is Content.Circle -> core.go(Page.Watch(chat, m.seq, what.blob, 1, 1))
                }
            },
        Alignment.Center,
    ) {
        if (what.savable) Thumb(what, Modifier.fillMaxSize()) else Glyph(R.drawable.ic_download, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        if (length != null) {
            Glyph(R.drawable.ic_play_arrow, Modifier.background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(8.dp).size(24.dp), tint = Color.White)
            Text(
                length, Modifier.align(Alignment.BottomStart).padding(6.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(horizontal = 7.dp, vertical = 1.dp),
                Color.White, style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

/** A voice with its bars, or a file. */
@Composable
private fun Kept(m: Letter, chat: Long, player: Player, save: (Content) -> Unit, modifier: Modifier) = Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainerLow) {
    Column(Modifier.padding(8.dp)) {
        when (val what = m.content) {
            is Content.Voice -> if (what.ready) Voice(m, what, chat, player) else Moving(m, chat, 0)
            is Content.File -> Document(m, what, chat, save)
            else -> {}
        }
        val who = if (m.outgoing) stringResource(R.string.you) else m.from
        Text(listOfNotNull(who, moment(m.timeMs)).joinToString(" · "), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
    }
}

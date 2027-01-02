package com.pwnall.pwnger.ui

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.Clip
import com.pwnall.pwnger.Core
import com.pwnall.pwnger.Making
import com.pwnall.pwnger.Offered
import com.pwnall.pwnger.PACK
import com.pwnall.pwnger.Picked
import com.pwnall.pwnger.Quality
import com.pwnall.pwnger.R
import com.pwnall.pwnger.Talk
import com.pwnall.pwnger.clip
import com.pwnall.pwnger.foreign
import com.pwnall.pwnger.glance
import com.pwnall.pwnger.openPhoto
import com.pwnall.pwnger.pack
import com.pwnall.pwnger.read
import com.pwnall.pwnger.theirs
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uniffi.msgr.Words
import uniffi.msgr.heaviestPack
import uniffi.msgr.largest

/**
 * The paperclip in the field: a photo, a video, any file, a list, a sticker of one's own or the place where we are. `answer` gives the quoted
 * letter and forgets it. Not [shown], it still finishes what was chosen with it.
 */
@Composable
fun Attach(chat: Long, shown: Boolean, answer: () -> Long?) {
    val core = core
    val context = LocalContext.current
    val studio = core.studio
    val quoted by rememberUpdatedState(answer)
    var open by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var picture by remember { mutableStateOf<Uri?>(null) }
    val turn by animateFloatAsState(if (open) 90f else 0f, spring(0.5f, 400f), label = "clip")
    // Logged out before another program has answered: with another database this number may be another person's.
    // The same if this chat was hidden or deleted by then.
    fun here() = core.session.value != null && core.talks.value.orEmpty().any { it.id == chat }
    val photo = photoPicker { read -> if (here()) core.go(Page.Edit(chat, core.studio.replies[chat], read = read)) }
    val video = rememberErrand(ActivityResultContracts.PickVisualMedia()) { file ->
        if (file != null && here()) core.go(Page.Prepare(chat, core.studio.replies[chat], file))
    }
    val file = rememberErrand(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null && here()) studio.picked[chat] = studio.picked[chat].orEmpty() + Picked(file, studio.replies[chat])
    }
    val sticker = rememberErrand(ActivityResultContracts.PickVisualMedia()) { file -> if (file != null && here()) picture = file }
    // Not inside the menu: it is gone before the person answers the system.
    val spot = locator { locating = true }
    Box {
        AnimatedVisibility(shown) { Tap(R.drawable.ic_attach_file, stringResource(R.string.attach), Modifier.padding(4.dp).graphicsLayer { rotationZ = turn }) { open = true } }
        DropdownMenu(open && !core.hidden, { open = false }, shape = MaterialTheme.shapes.large) {
            val choices = listOfNotNull(
                Triple(R.string.photo, R.drawable.ic_image, photo),
                Triple(R.string.video, R.drawable.ic_movie) { video.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                Triple(R.string.file, R.drawable.ic_draft) { file.launch(arrayOf("*/*")) },
                Triple(R.string.spot, R.drawable.ic_location_on, spot),
                // In a channel there is nobody to tick it.
                Triple(R.string.checklist, R.drawable.ic_checklist) { core.go(Page.Checklist(chat, core.studio.replies[chat])) }.takeIf { remember(open) { core.mayVanish(chat) } },
                Triple(R.string.own_sticker, R.drawable.ic_mood) { sticker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            )
            for ((label, icon, act) in choices) DropdownMenuItem({
                Column {
                    Text(stringResource(label))
                    // A photo or a video chosen this way keeps the place and the time it was taken at.
                    if (label == R.string.file) Text(stringResource(R.string.file_as_is), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }, { open = false; act() }, leadingIcon = { Glyph(icon) })
        }
    }
    picture?.let { file -> OwnSticker(file, { picture = null }) { studio.sticker(chat, quoted(), file) } }
    if (locating) Locating(chat, { at, once -> quoted().let { to -> core.tell { it.sendSpot(chat, to, at.latitude, at.longitude, ceil(at.accuracy).toInt(), once) } } }) { locating = false }
    studio.picked[chat]?.firstOrNull()?.let { next ->
        key(next) { Offer(chat, next.file, { studio.picked[chat] = studio.picked[chat].orEmpty() - next }) {
            studio.answered(chat, next.to)
            studio.file(chat, next.to, next.file, it)
        } }
    }
}

/** A file that is not too heavy goes at once; about a heavy one the person decides. */
@Composable
private fun Offer(chat: Long, file: Uri, close: () -> Unit, send: (Offered) -> Unit) {
    val core = core
    val context = LocalContext.current
    val big = stringResource(R.string.too_big)
    val heavy by produceState<Pair<Offered, Long>?>(null) {
        val about = core.about(file)
        val advised = core.ask { it.advised(chat) } ?: return@produceState close()
        // shortcut: a program that does not tell the size gets no question, only the limit; ask after copying if that happens often.
        val size = about.size ?: 0
        when {
            size > largest() -> core.say(big)
            // Refused anyway, perhaps because only the mailbox takes letters: not after it has been copied.
            about.size != null && core.ask { it.fits(chat, about.size) } == null -> {}
            size > advised -> return@produceState run { value = about to advised }
            else -> send(about)
        }
        close()
    }
    heavy?.takeIf { !core.hidden }?.let { (about, advised) ->
        Sure(stringResource(R.string.heavy), stringResource(R.string.heavy_about, size(about.size ?: 0), size(advised)), stringResource(R.string.send_anyway), close) { send(about) }
    }
}

/** What is being prepared for this chat, with a way to give it up. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Preparing(making: Making) {
    val part by animateFloatAsState(making.part, spring(1f, 200f), label = "part")
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        CircularWavyProgressIndicator({ part }, Modifier.padding(start = 8.dp).size(36.dp))
        Text(stringResource(making.what, (making.part * 100).toInt()), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (!making.last) Tap(R.drawable.ic_close, stringResource(R.string.cancel)) { if (!making.last) making.job?.cancel() }
    }
}

/** A program may not tell the type, but a photo must never go as a file, with everything that is written inside. `null`: it is silent. */
private suspend fun Core.typeOf(context: Context, file: Uri, hint: String?, about: suspend (Uri) -> Offered): String? {
    val files = context.contentResolver
    val said = soon { foreign { files.getType(file).orEmpty() } } ?: return null
    if (said.startsWith("image/") || said.startsWith("video/")) return said
    fun String?.ours() = takeIf { it != null && (it.startsWith("image/") || it.startsWith("video/")) }
    // The program itself may have named it to Android, or the file says it by its name: it may fail to be read just now. Only a
    // sound and a text are believed: they may be called .3gp and .ts too.
    suspend fun named() = MimeTypeMap.getSingleton().getMimeTypeFromExtension(about(file).name.substringAfterLast('.', "").lowercase())
    // A cloud may have to bring the file first.
    val seen = soon(wait = 15.seconds) { files.glance(file).outMimeType.orEmpty() } ?: return null
    (seen.ifEmpty { null } ?: hint.ours() ?: (if (said.startsWith("audio/") || said.startsWith("text/") || said == "application/xml") null else named().ours()))?.let { return it }
    val film = soon(wait = 15.seconds) { runCatching { clip { it.setDataSource(context, file.theirs()) } }.isSuccess } ?: return null
    return if (film) "video/" else said
}

/** Another program has given us something: the person chooses the chat and confirms. */
@Composable
fun SharePage() {
    val core = core
    val context = LocalContext.current
    val talks by core.talks.collectAsStateWithLifecycle()
    // What has been given away is still shown while the page closes, and what another program brings next replaces it.
    val held = remember { arrayOf(core.shared) }
    core.shared?.let { held[0] = it }
    val shared = held[0] ?: return
    shared.from?.let { (chat, seq) -> WhileHere(Page.Share, chat, seq) }
    var chosen by remember(shared) { mutableStateOf<Long?>(null) }
    // A hidden chat may have hidden again: then there is nobody to give it to.
    val ready = talks.orEmpty().filter { it.ready }
    val failed = stringResource(R.string.file_failed)
    val crowded = stringResource(R.string.photos_open)
    // Asked once: a silent program is waited for every time.
    val known = remember(shared) { mutableMapOf<Uri, Offered>() }
    // A file that will be on its way for long, and how much is not.
    var heavy by remember(shared) { mutableStateOf<Triple<Long, Long, Long>?>(null) }
    suspend fun hand(talk: Talk, sure: Boolean): Boolean {
        val session = core.session.value
        // Chosen anew, a file may be another one by now.
        if (!sure) known.clear()
        val about: suspend (Uri) -> Offered = { known[it] ?: core.about(it).also { said -> known[it] = said } }
        // Whoever turns away from it does not go on asking other programs.
        suspend fun <T : Any> asking(work: suspend () -> T): T? = merge(flow<T?> { emit(work()) }, snapshotFlow { core.shared }.filter { it !== shared }.map { null }).first()
        val clips = ConcurrentHashMap<Uri, Clip>()
        fun plain(type: String?) = !type.orEmpty().startsWith("image/") && !type.orEmpty().startsWith("video/")
        val sets = Mutex()
        var sound = true
        // All at once: one silent program is waited for no longer than several.
        val files = asking {
            coroutineScope {
                shared.files.map {
                    async {
                        it to try {
                            // One that does not open is known before any of the others has gone: a second try would repeat those.
                            core.typeOf(context, it, shared.type, about)?.takeIf { type ->
                                val name = if (shared.files.size > 1 && plain(type)) about(it).name else ""
                                val files = context.contentResolver
                                shared.files.size == 1 || if (name.endsWith(PACK, true)) {
                                    // Each of them is read whole, so one after another, and after the first bad one no more.
                                    sets.withLock {
                                        if (sound) sound = core.soon(wait = 15.seconds) { runCatching { files.read(it).use { file -> file.pack(name) } }.isSuccess } == true
                                        sound
                                    }
                                } else core.soon(wait = 15.seconds) {
                                    when {
                                        type.startsWith("image/") -> files.glance(it).outWidth > 0
                                        type.startsWith("video/") -> runCatching { clip { film -> film.setDataSource(context, it.theirs()) } }.onSuccess { clip -> clips[it] = clip }.isSuccess
                                        else -> files.read(it).use(InputStream::read) >= 0
                                    }
                                } == true
                            }
                        } catch (_: IOException) {
                            null
                        }
                    }
                }.awaitAll()
            }
        } ?: return false
        // Locked meanwhile: another database would have somebody else under this number.
        if (core.session.value !== session || core.shared !== shared) return false
        if (files.any { it.second == null }) return false.also { core.say(failed) }
        if (!sure) {
            val advised = core.ask { it.advised(talk.id) } ?: return false
            val offered = asking { files.filter { plain(it.second) }.map { about(it.first) } } ?: return false
            // A video is made anew, and nobody can say exactly how large it will be.
            val sizes = offered.mapNotNull { it.size } + listOfNotNull(shared.pack?.file()?.bytes?.size?.toLong()) + clips.values.map(Quality.Medium::size).filter { it > 0 }
            // Before the first of them has gone.
            val fits = core.ask { s -> runCatching { sizes.forEach { s.fits(talk.id, it) } } } ?: return false
            if (core.session.value !== session || core.shared !== shared) return false
            fits.onFailure { return false.also { _ -> core.trouble(it) } }
            if (offered.any { it.name.endsWith(PACK, true) && (it.size ?: 0) > heaviestPack() }) return false.also { core.say(failed) }
            val most = sizes.maxOrNull() ?: 0
            if (most > advised) return false.also { heavy = Triple(talk.id, most, advised) }
        }
        // Not read: nothing may be written over it.
        val old = if (shared.text == null) Words("") else core.draft(talk.id) ?: return false
        // Turned down meanwhile, or another program has brought something else and that is what the page shows now.
        if (core.shared !== shared || core.talks.value.orEmpty().none { it.id == talk.id && it.ready }) return false
        val single = files.singleOrNull()
        // Each one that waits to be finished holds its whole picture in memory.
        if (single?.second.orEmpty().startsWith("image/") && core.pages.count { it is Page.Edit } >= 4) return false.also { core.say(crowded) }
        shared.pack?.let { pack -> core.studio.pack(talk.id, null) { pack } }
        shared.text?.let { core.giveDraft(talk.id, if (old.text.isBlank()) Words(it) else old.copy(text = "${old.text}\n$it")) }
        core.shared = null
        core.visit(talk.id)
        if (single != null && single.second.orEmpty().startsWith("video/")) return true.also { core.go(Page.Prepare(talk.id, null, single.first)) }
        if (single != null && single.second.orEmpty().startsWith("image/")) return true.also { core.go(Page.Edit(talk.id, null) { openPhoto(context.contentResolver, single.first) }) }
        for ((file, type) in files) {
            val offered = if (plain(type)) about(file) else null
            if (core.session.value !== session) return true
            when {
                type.orEmpty().startsWith("image/") -> core.studio.photo(talk.id, file)
                // Made anew, a video loses what is written inside it, such as the place where it was shot. As it is, it would
                // tell that. Whoever wants it so sends it as a file.
                type.orEmpty().startsWith("video/") -> clips[file]?.let { core.studio.video(talk.id, null, file, it, Quality.Medium, false) }
                offered != null -> core.studio.file(talk.id, null, file, offered)
            }
        }
        return true
    }
    // The page closes at once, and the work goes on without it.
    fun give(talk: Talk, sure: Boolean = false) {
        // Only once, however quickly it is tapped.
        if (shared.given) return
        shared.given = true
        core.scope.launch { shared.given = hand(talk, sure) }
    }
    Sheet(stringResource(R.string.share_with), stringResource(R.string.share_about)) {
        if (ready.isEmpty()) return@Sheet Note(stringResource(R.string.share_nobody))
        // A cloud may think for seconds, and until it has answered nobody else can be chosen. An ordinary file is gone sooner.
        val busy by produceState(false, shared, shared.given) {
            value = false
            if (shared.given) {
                delay(300)
                value = core.shared === shared
            }
        }
        if (busy) return@Sheet Waiting()
        // A new letter moves a chat up, and the finger that is down already must not find another one under it.
        Cards {
            for (talk in ready) key(shared, talk.id) {
                Line(talk.name, onClick = { if (shared.given) Unit else if (shared.files.isEmpty() && shared.pack == null) give(talk) else chosen = talk.id }, face = { Face(talk, 44.dp) })
            }
        }
    }
    ready.find { it.id == chosen }?.let { talk ->
        val count = shared.files.size
        val what = shared.pack?.let { stringResource(R.string.pack_of, it.name()) } ?: pluralStringResource(R.plurals.files, count, count)
        Sure(stringResource(R.string.share_sure, talk.name), what, stringResource(R.string.send), { chosen = null }) { give(talk) }
    }
    heavy?.let { (chat, size, advised) ->
        val talk = ready.find { it.id == chat } ?: return@let
        Sure(stringResource(R.string.heavy), stringResource(R.string.heavy_about, size(size), size(advised)), stringResource(R.string.send_anyway), { heavy = null }) { give(talk, true) }
    }
}

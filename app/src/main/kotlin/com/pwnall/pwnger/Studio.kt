package com.pwnall.pwnger

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pwnall.pwnger.ui.Page
import com.pwnall.pwnger.ui.Review
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.msgr.Letter
import uniffi.msgr.Part
import uniffi.msgr.Readers
import uniffi.msgr.Session
import uniffi.msgr.Shape
import uniffi.msgr.StickerPack
import uniffi.msgr.Trouble
import uniffi.msgr.Unsent
import uniffi.msgr.mostStories
import uniffi.msgr.ours
import uniffi.msgr.storyRoom

/** Whatever is sent to this number becomes a story of ours, and a circle for it waits there like in a chat. */
val OURS = ours()

/** A video or a file that is being prepared for sending. `draft` — it is made of the recording that waits in the chat, [face] — it is our photo. */
class Making(val chat: Long, @param:StringRes val what: Int, val draft: Boolean, val face: Boolean) {
    var part by mutableFloatStateOf(0f)
    var job: Job? = null

    /** Those who were to see a story when it was decided to publish it. */
    lateinit var readers: Readers

    /** The letter is being written into the chat: it is too late to give it up. */
    var last by mutableStateOf(false)
        private set

    /** Without leaving the main thread between the last look at a cancellation and [last], or a cancelled letter would go. */
    suspend fun post(work: () -> Unit) {
        currentCoroutineContext().ensureActive()
        last = true
        // Two of them: a change of the thread alone would throw the answer away if the work is cancelled now.
        withContext(NonCancellable) { withContext(Dispatchers.IO) { work() } }
    }
}

/** There is room for [free] stories only. */
private class Crowded(val free: Int) : Exception()

/** Recordings and everything on its way to become a letter. Lives longer than the screens. */
class Studio(private val app: Application, private val core: Core) {
    /** There is one microphone, so there is one recording. */
    var take by mutableStateOf<Take?>(null)
        private set
    val makings = mutableStateListOf<Making>()

    /** What waits in the chats that have been opened. */
    val drafts = mutableStateMapOf<Long, Unsent>()

    /** What was given along with a recording that has not gone after all: the chat takes it back. */
    val returned = mutableStateMapOf<Long, Along>()

    /** The letter being answered in each chat: a look at another page must not lose it. Only its number: it may disappear meanwhile. */
    val replies = mutableStateMapOf<Long, Long>()

    /** What is typed on the page of our profile, until it is left: the system must not keep it with the state of the screen. */
    var name by mutableStateOf<String?>(null)
    var about by mutableStateOf<String?>(null)

    /** What answers [to] goes now. Before that the person may still give it up, and the letter stays chosen. */
    fun answered(chat: Long, to: Long?) {
        if (to != null && replies[chat] == to) replies.remove(chat)
    }

    /** The chats whose recording goes for one viewing. The database keeps it too, see [look]. */
    val once = mutableStateMapOf<Long, Boolean>()

    private val reviews = mutableMapOf<Long, Review>()

    /** Files chosen for a chat that nobody has asked about yet. The first one is asked about, whatever page covers it. */
    val picked = mutableStateMapOf<Long, List<Picked>>()

    /** The same one as long as the recording is the same: what was cut off stays so after a send that was given up. */
    fun review(chat: Long, waits: Unsent) = reviews[chat]?.takeIf { it.blob == waits.blob } ?: Review(waits).also { reviews[chat] = it }

    private fun giveBack(s: Session, chat: Long, along: Along?) {
        if (along == null || core.session.value !== s) return
        returned[chat] = along
        once[chat] = along.once
    }

    /** Phones have few video encoders: one video at a time. */
    private val press = Mutex()

    /** A photo does not wait for them, only for the photos before it: until it is written, it is nowhere else. */
    private val easel = Mutex()

    /** What comes from other programs waits only for its like: a cloud that is silent must not hold up a recording or a shot from the camera. */
    private val cart = Mutex()

    fun start(new: Take) {
        if (take != null) return
        take = new
        new.begun = { look(new.chat) }
        new.job = core.scope.launch {
            val fine = guarded(new.session) { new.run() } == true
            val then = guarded(new.session) { settle(new, fine) } ?: After.Keep
            // With the recording goes its mark, even one set at the last moment, or it would fall on the next one.
            if (then == After.Drop && core.session.value === new.session) once.remove(new.chat)
            if (then != After.Send) giveBack(new.session, new.chat, new.along?.let { Along(it.reply, it.once && then == After.Keep) })
            // In this order, or the empty field would flash between the recording and its review.
            look(new.session, new.chat)
            if (take === new) take = null
        }
    }

    /** These chats are no more. */
    fun forget(gone: Collection<Long>) = listOf(drafts, returned, replies, once, reviews, picked).forEach { it.keys -= gone.toSet() }

    /** The letter that is answered may have disappeared while the rest was being prepared, or its chat is hidden again: no reason to lose the rest. */
    private fun Session.still(chat: Long, to: Long?) = to?.takeIf {
        try {
            isHere(chat, it)
        } catch (_: Trouble) {
            false
        }
    }

    /** Reads what waits in the chat and writes down whether it goes for one viewing. */
    fun look(chat: Long) = core.scope.launch { core.session.value?.let { look(it, chat) } }

    /** One at a time: an older answer that comes later would bring a sent recording back to the screen. */
    private val reading = Mutex()

    private suspend fun look(s: Session, chat: Long) = reading.withLock {
        // By the app itself, so the chat may be hidden: with an old answer a new recording would replace the one that waits.
        val now = guarded(s) { withContext(Dispatchers.IO) { s.unsent(chat) } }
        if (core.session.value !== s) return@withLock
        if (now == null) {
            // Until it is known, a new recording would take the place of the one that may wait here.
            drafts -= chat
            return@withLock
        }
        drafts[chat] = now
        // The mark belongs to a recording: left by one that has gone with its chat, it would fall on the next one.
        if (!now.waiting) {
            if (take?.chat != chat) once -= chat
            return@withLock
        }
        // After a start only the database knows.
        val mark = once.getOrPut(chat) { now.once }
        if (mark != now.once) guarded(s) { withContext(Dispatchers.IO) { s.markOnce(chat, mark) } }
    }

    /** What has become of it in the end: a recording to be sent may have to stay. */
    private suspend fun settle(t: Take, fine: Boolean): After {
        val here = core.session.value === t.session
        val then = when {
            // Let go before the camera has woken up: it is not to blame.
            !fine && t.then != After.Send -> After.Drop.also { if (here) say(if (t is Filmer) R.string.no_camera else R.string.no_mic) }
            t.ms < SHORTEST_MS -> After.Drop.also { if (here && t.then != it) say(R.string.record_short) }
            // Not everything has been written: the person has to see it before it goes.
            t.broken && t.then == After.Send -> After.Keep.also { if (here) say(R.string.record_broken) }
            else -> t.then
        }
        if (t.full && here) say(R.string.record_cut)
        // A camera that never started has put nothing into the chat.
        if (then == After.Drop) {
            if (t !is Filmer || t.blob >= 0) drop(t.session, t.chat)
            return After.Drop
        }
        if (t is Filmer) {
            val mark = once[t.chat] ?: t.along?.once ?: t.once
            suspend fun keep(blob: Long, clip: Clip) = withContext(Dispatchers.IO) { t.session.attach(t.chat, blob, Shape.Circle(clip.ms), mark) }
            val clip = withContext(Dispatchers.IO) { clip { it.setDataSource(BlobMedia(t.session, t.blob)) } }
            // Before it is compressed: that may fail or be given up.
            keep(t.blob, clip)
            // With two cameras the person first decides where the second one goes.
            if (t.used) return After.Keep
            // Half of the frame is empty: there is nothing to choose, so it goes away at once. A story is compressed when it is published.
            if (clip.tall && core.session.value === t.session) {
                t.kept = true
                press.withLock { finish(app, t.session, t.blob, clip, null, Inset(), false) {} }?.let { keep(it.blob, it.clip) }
            }
        }
        if (then != After.Send || core.session.value !== t.session) return After.Keep
        send(t.chat, t.along, null)
        return After.Send
    }

    /** Sends the recording that waits in the chat: all of it or a part. */
    fun send(chat: Long, along: Along?, part: LongRange?, inset: Inset = Inset()) = make(chat, R.string.making, true, along) { s, making ->
        val (to, once) = along?.reply to (along?.once == true)
        val now = withContext(Dispatchers.IO) { s.unsent(chat) }
        val blob = now.blob ?: return@make
        when (now.shape) {
            // The draft of a voice message does not know its length.
            is Shape.Voice -> making.post { s.sendVoice(chat, s.still(chat, to), part?.first ?: 0, part?.last ?: Long.MAX_VALUE, once) }
            is Shape.Circle -> {
                val clip = withContext(Dispatchers.IO) { clip { it.setDataSource(BlobMedia(s, blob)) } }
                val made = finish(app, s, blob, clip, part, inset, chat == OURS) { making.part = it }
                val (file, shape) = (made?.blob ?: blob) to Shape.Circle(made?.clip?.ms ?: clip.ms)
                making.post { if (chat == OURS) s.publishFiles(listOf(Part(file, shape)), making.readers, blob) else s.sendFile(chat, s.still(chat, to), file, shape, once, blob) }
            }
            else -> {}
        }
    }

    fun drop(chat: Long) = core.scope.launch {
        val s = core.session.value ?: return@launch
        if (guarded(s) { drop(s, chat) } != null && core.session.value === s) once.remove(chat)
        look(s, chat)
    }

    /** What another program gives. */
    suspend fun <T> fetch(from: Uri, read: (InputStream) -> T): T = withContext(Dispatchers.IO) { open(from).wanted { read(it) } }

    /** The same for a picture, which the system reads by itself: whoever gives it up does not wait for the end. */
    private suspend fun <T> picture(read: () -> T): T = core.scope.async(Dispatchers.IO) { read() }.await()

    /** A cloud may be silent for ever: whoever gives it up does not wait for it. One that opens too late is closed. */
    private suspend fun open(from: Uri): InputStream {
        val coming = core.scope.async(Dispatchers.IO) { app.contentResolver.read(from) }
        return try {
            coming.await()
        } catch (e: CancellationException) {
            core.scope.launch(Dispatchers.IO) { quietly { coming.await().close() } }
            throw e
        }
    }

    private suspend fun drop(s: Session, chat: Long) = withContext(Dispatchers.IO) { s.attach(chat, null, null) }

    fun photo(chat: Long, from: Uri) = make(chat, R.string.making, turn = cart) { s, making ->
        val file = picture { photoOf(app.contentResolver, from) }
        making.post { s.sendPhoto(chat, null, file, false) }
    }

    /** [lost] — it has not gone after all, and a shot from the camera is nowhere else. */
    fun photo(chat: Long, to: Long?, sketch: Sketch, once: Boolean, lost: () -> Unit) = make(chat, R.string.making, lost = lost, turn = easel) { s, making ->
        val file = withContext(Dispatchers.Default) { jpeg(sketch.render()) }
        making.post { if (chat == OURS) s.publishPhoto(file, making.readers) else s.sendPhoto(chat, s.still(chat, to), file, once) }
    }

    /** Any picture becomes a sticker, also one that moves. */
    fun sticker(chat: Long, to: Long?, from: Uri) = make(chat, R.string.making, turn = cart) { s, making ->
        val whole = picture { stickerOf(app.contentResolver, from).let { ByteBuffer.allocateDirect(it.size).put(it).apply { flip() } } }
        making.post { s.sendOwnSticker(chat, s.still(chat, to), whole) }
    }

    /** Our photo for the contacts, or none. In turn: one that is slow to prepare must not undo what was decided after it. */
    fun face(sketch: Sketch?, lost: () -> Unit = {}) = make(OURS, R.string.making, lost = lost, turn = easel, face = true) { s, making ->
        val file = sketch?.let { withContext(Dispatchers.Default) { jpeg(it.render()) } }
        making.post { s.setPhoto(file) }
        // By now it may be another profile's turn.
        if (core.session.value !== s) return@make
        core.forgetAll()
        // The former one is looked at no longer.
        core.pages.removeAll { it is Page.Portrait && it.of == OURS }
    }

    /** A video as one story or as several, a minute each: all of them or none, or a second try would repeat the first ones. */
    fun story(from: Uri, clip: Clip) = make(OURS, R.string.making) { s, making ->
        val made = mutableListOf<Made>()
        // The core looks at it once more, but the person should not wait for minutes to hear that.
        withContext(Dispatchers.IO) { (mostStories() - s.ownStories().size).let { if (it < stories(clip.ms)) throw Crowded(it) } }
        val parts = slices(clip.ms)
        try {
            for ((i, part) in parts.withIndex()) {
                // What was too much for one part is too much for the next.
                val rate = made.lastOrNull()?.rate ?: storyRate(clip)
                made += remake(app, s, from, part.takeIf { parts.size > 1 }, shrink(clip, Quality.Medium), rate, storyRoom()) { making.part = (i + it) / parts.size }
            }
            making.post {
                s.publishFiles(made.map { Part(it.blob, Shape.Video(it.clip.width, it.clip.height, it.clip.ms)) }, making.readers)
                made.clear()
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { made.forEach { quietly { s.dropFile(it.blob) } } }
        }
    }

    fun video(chat: Long, to: Long?, from: Uri, clip: Clip, quality: Quality, once: Boolean) = make(chat, R.string.making) { s, making ->
        val made = remake(app, s, from, null, shrink(clip, quality), quality.rate(clip)) { making.part = it }
        making.post { s.sendFile(chat, s.still(chat, to), made.blob, Shape.Video(made.clip.width, made.clip.height, made.clip.ms), once) }
    }

    /** A set of stickers: checked whole before it goes. */
    fun pack(chat: Long, to: Long?, open: suspend () -> StickerPack) = make(chat, R.string.making, turn = cart) { s, making ->
        val pack = open()
        // On a slow phone this takes long, and whoever gives it up does not wait.
        core.scope.async(Dispatchers.Default) { pack.check() }.await()
        making.post { s.sendSet(chat, s.still(chat, to), pack) }
    }

    /** The file goes as it is, with everything that is written inside. Only a set of stickers is known by its name and goes as a set. */
    fun file(chat: Long, to: Long?, from: Uri, about: Offered) = if (about.name.endsWith(PACK, true)) pack(chat, to) { fetch(from) { it.pack(about.name) } } else make(chat, R.string.copying, turn = cart) { s, making ->
        // Cancelled at the very end, the answer of the work would be thrown away and the copy would stay.
        var copy: Long? = null
        try {
            withContext(Dispatchers.IO) {
                copy = s.take(open(from)) { at ->
                    // Copying does not stop by itself, and a cancelled file must not go.
                    ensureActive()
                    about.size?.let { making.part = (at.toFloat() / it).coerceAtMost(1f) }
                }
            }
            making.post { s.sendFile(chat, s.still(chat, to), checkNotNull(copy), Shape.File(about.name), false) }
        } catch (e: Throwable) {
            withContext(NonCancellable + Dispatchers.IO) { quietly { copy?.let(s::dropFile) } }
            throw e
        }
    }

    private fun make(chat: Long, @StringRes what: Int, draft: Boolean = false, along: Along? = null, lost: () -> Unit = {}, turn: Mutex = press, face: Boolean = false, work: suspend (Session, Making) -> Unit) {
        val s = core.session.value ?: return
        val new = Making(chat, what, draft, face)
        makings += new
        new.job = core.scope.launch {
            var gone = false
            try {
                // After what the person has changed about them just before.
                val fine = chat != OURS || face || guarded(s) { new.readers = withContext(core.lane) { s.whoSees() } } != null
                if (fine) turn.withLock { gone = guarded(s) { work(s, new) } != null }
                if (!gone && core.session.value === s) lost()
            } finally {
                if (!gone) giveBack(s, chat, along) else if (draft && core.session.value === s) once.remove(chat)
                // Cancelled work cannot wait for the database, and the chat would stay blocked.
                if (draft) withContext(NonCancellable) { look(s, chat) }
                makings -= new
            }
        }
    }

    private suspend fun <T> guarded(s: Session, work: suspend () -> T): T? = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Given up, it may fail just because of that.
        currentCoroutineContext().ensureActive()
        // The database is closed: nobody is left to hear about it.
        if (core.session.value === s) when (e) {
            is TooLong -> say(R.string.too_big)
            is Heavy -> say(R.string.story_heavy)
            is Crowded -> core.say(app.getString(R.string.story_many, e.free.coerceAtLeast(0)))
            is IOException -> say(failure(e))
            else -> core.trouble(e)
        }
        null
    }

    private fun say(@StringRes text: Int) = core.say(app.getString(text))

    /** The database is about to close: a recording stays in its chat, everything else is given up. */
    fun close(): List<Job> {
        val all = listOfNotNull(take?.job) + makings.mapNotNull { it.job }
        take?.let {
            it.once = once[it.chat] == true
            it.stop()
            if (it.kept) it.job?.cancel()
        }
        take = null
        makings.toList().forEach { it.job?.cancel() }
        makings.clear()
        drafts.clear()
        returned.clear()
        replies.clear()
        once.clear()
        reviews.clear()
        picked.clear()
        name = null
        about = null
        return all
    }
}

/** The ending of a set of stickers. */
const val PACK = ".pwngerStick"

/** A choice, not a file: the same one may be chosen twice. */
class Picked(val file: Uri, val to: Long?)

/** There is a recording that waits for a decision. */
val Unsent.waiting get() = blob != null && shape != null

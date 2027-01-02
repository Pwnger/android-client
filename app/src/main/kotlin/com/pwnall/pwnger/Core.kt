package com.pwnall.pwnger

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock.elapsedRealtime
import android.system.Os
import androidx.collection.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.emoji2.text.EmojiCompat
import androidx.emoji2.text.MetadataRepo
import com.pwnall.pwnger.ui.PROFILE_STEP
import com.pwnall.pwnger.ui.Page
import com.pwnall.pwnger.ui.about
import com.pwnall.pwnger.ui.after
import com.pwnall.pwnger.ui.outlives
import com.pwnall.pwnger.ui.target
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.concurrent.thread
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uniffi.msgr.Change
import uniffi.msgr.Contact
import uniffi.msgr.Group
import uniffi.msgr.InternalException
import uniffi.msgr.Invitation
import uniffi.msgr.Letter
import uniffi.msgr.Listed
import uniffi.msgr.Listener
import uniffi.msgr.Network
import uniffi.msgr.Own
import uniffi.msgr.Picture
import uniffi.msgr.Session
import uniffi.msgr.Status
import uniffi.msgr.Step
import uniffi.msgr.StickerPack
import uniffi.msgr.StickerPlace
import uniffi.msgr.Story
import uniffi.msgr.Trouble
import uniffi.msgr.Watched
import uniffi.msgr.Words
import uniffi.msgr.destroy as eraseDatabase
import uniffi.msgr.speak

class App : Application() {
    lateinit var core: Core

    override fun onCreate() {
        super.onCreate()
        // The core reads these when it is loaded: the place for Tor lock files and the folder with the bridge program.
        Os.setenv("TMPDIR", cacheDir.path, true)
        Os.setenv("PATH", applicationInfo.nativeLibraryDir, true)
        core = Core(this)
        // The library itself would ask the services of Google for a font. That is switched off in the manifest.
        EmojiCompat.init(object : EmojiCompat.Config({ done ->
            thread(name = "emoji") {
                try {
                    done.onLoaded(MetadataRepo.create(assets, "PwngerEmoji.ttf"))
                } catch (e: IOException) {
                    done.onFailed(e)
                }
            }
        }) {}.setReplaceAll(true))
    }

    /** Another language may have been chosen. */
    override fun onConfigurationChanged(now: Configuration) {
        super.onConfigurationChanged(now)
        core.spoken()
    }
}

val Context.core get() = (applicationContext as App).core

/** How large a picture is asked for, in points of its longer side: as it is, in a chat, or as a face in a list. */
const val ENTIRE = 0
const val CHATTED = 1024
const val LISTED = 256
private val sides = listOf(ENTIRE, CHATTED, LISTED)

/** A conversation in the common list. */
sealed interface Talk {
    val id: Long
    val name: String
    val unread: Int
    val last: Letter?

    /** The last letter of the other side to come, while something is unread. It may stand above [last]. */
    val news: Letter?
    val pinned: Boolean

    /** Hidden behind a password that has already been typed: otherwise it would not be in the list. */
    val hidden: Boolean

    /** Our own channel: whatever is in it, we have written. */
    val ours: Boolean get() = false

    data class Person(val contact: Contact, override val last: Letter?, override val news: Letter? = null) : Talk {
        override val id get() = contact.id
        override val name get() = contact.name
        override val unread get() = contact.unread
        override val pinned get() = contact.pinned
        override val hidden get() = contact.hidden
    }

    data class Crowd(val group: Group, override val last: Letter?, override val news: Letter? = null) : Talk {
        override val id get() = group.id
        override val name get() = group.name
        override val unread get() = group.unread
        override val pinned get() = group.pinned
        override val hidden get() = group.hidden
    }

    data class Feed(val channel: uniffi.msgr.Channel, override val last: Letter?, override val news: Letter? = null) : Talk {
        override val ours get() = channel.mine
        override val id get() = channel.id
        override val name get() = channel.name
        override val unread get() = channel.unread
        override val pinned get() = channel.pinned
        override val hidden get() = channel.hidden
    }
}

/** A one-time letter while it is open. */
class Viewing(val blob: Long) {
    private val work = mutableListOf<() -> Unit>()
    private var over = false

    /** The screen may be asleep when the letter closes, so whatever shows it is stopped from here. */
    fun onEnd(stop: () -> Unit) {
        if (over) stop() else work += stop
    }

    fun end() {
        over = true
        work.forEach { it() }
        work.clear()
    }
}

/** A text or files from another program, or a set of stickers from ours. [from] is the chat and the letter that set came in. */
class Shared(val text: String?, val files: List<Uri>, val type: String?, val pack: StickerPack? = null, val from: Pair<Long, Long>? = null) {
    /** Being given away already. The screen may be made anew meanwhile, and it must not go twice. */
    var given by mutableStateOf(false)
}

/**
 * Device settings. Stored unencrypted: there is nothing personal here. The two ways of the exchange nearby belong to a profile,
 * [of] is its ending: what they turn on is written in its database.
 */
class Settings(app: Context, private val of: String = "") {
    private val file = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /**
     * How many minutes away from the screen until the password or fingerprint is asked, 0 — at once, [NEVER] — never.
     * The connection does not break meanwhile: the database stays open.
     */
    var askAfter by Kept("askAfter", NEVER)
    var lockWithScreen by Kept("lockWithScreen", false)
    var notify by Kept("notify", true)

    /** What a notification holds: 0 — nothing about the message, 1 — who it is from, 2 — the text as well. */
    var detail by Kept("detail", 0)

    /** Photos are blurred until tapped. */
    var blur by Kept("blur", true)

    /** Neither screenshots nor screen recordings. */
    var noShots by Kept("noShots", true)

    /** The exchange nearby has two ways, and each of them turns it on: Bluetooth is one. */
    var bluetooth by Kept("bluetooth$of", false)

    /** The other: phones gather in groups over Wi-Fi, see [wander]. */
    var wander by Kept("wander$of", false)

    /** What this phone does in that network, see [Role]. */
    var role by Kept("role", 0)

    /** We are among the programs that other programs can share with. */
    var share by Kept("share", true)

    /** The record button makes circles, not voice messages. */
    var circle by Kept("circle", false)

    /** The permissions for notifications and work during sleep have been asked for already. */
    var asked by Kept("asked", false)

    /** The profile that was opened last. */
    var profile by Kept("profile", 1)

    /** The profile of these settings, [number], is erased, and nothing here tells that it was there. */
    fun forget(number: Int) = file.edit {
        remove("bluetooth$of")
        remove("wander$of")
        if (profile == number) remove("profile")
    }

    private inner class Kept<T : Any>(private val key: String, start: T) : ReadWriteProperty<Any, T> {
        @Suppress("UNCHECKED_CAST")
        private var now by mutableStateOf((file.all[key] as T?) ?: start)

        override fun getValue(thisRef: Any, property: KProperty<*>) = now

        override fun setValue(thisRef: Any, property: KProperty<*>, value: T) {
            now = value
            file.edit { if (value is Int) putInt(key, value) else putBoolean(key, value as Boolean) }
        }
    }

    companion object {
        const val NEVER = -1
    }
}

private const val MINUTE = 60_000L

/** Every chat may have changed. */
const val EVERY = 0L

/** The stories have changed, or who sees them. */
const val TALES = -1L

/** The languages of translation and how much of their files has come. */
const val TONGUES = -2L

private const val PROFILES = 9999

private fun suffix(profile: Int) = if (profile == 1) "" else "$profile"

private fun place(profile: Int) = "messages" + suffix(profile)

/** The open database and what the screens see of it. All heavy work runs off the UI thread. */
class Core(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /**
     * The accounts on this phone. Each has a database, a password and a fingerprint of its own, and nothing connects them but
     * the folder they lie in. One is open at a time, and the others receive nothing meanwhile.
     */
    val profiles get() = app.noBackupFilesDir.list().orEmpty().mapNotNull { file ->
        if (file == place(1)) 1 else file.removePrefix(place(1)).toIntOrNull()?.takeIf { it in 2..PROFILES && place(it) == file }
    }.sorted()

    /** Whose database is open or being entered. The one opened last may have been deleted. */
    var profile by mutableIntStateOf(profiles.let { all -> Settings(app).profile.takeIf { it in all } ?: all.firstOrNull() ?: 1 })
        private set

    /** One for each profile: a check of a password may end after its profile has been left and opened again. */
    private val fingers = mutableMapOf<Int, Finger>()

    private fun fingerOf(profile: Int) = fingers.getOrPut(profile) { Finger(app, "finger" + suffix(profile)) }

    /** The one that was left for this one, until this one is opened: its password may turn out to be forgotten. */
    var previous by mutableStateOf<Int?>(null)
        private set
    var finger by mutableStateOf(fingerOf(profile))
        private set
    var settings by mutableStateOf(Settings(app, suffix(profile)))
        private set
    val studio = Studio(app, this)
    private val db get() = File(app.noBackupFilesDir, place(profile))

    /** Where backups pass through. What a killed app has left there goes at the next start. */
    private val copies = File(app.cacheDir, "copies").also { it.deleteRecursively() }

    /** A place for one of them: two exports at once must not share it. */
    fun copyPlace(): File = File.createTempFile("copy", null, copies.also { it.mkdirs() })
    val exists get() = db.exists()

    /** There is an identity, and nobody is let in to it. Whoever is making a new one at the entrance is not kept out. */
    val shut get() = session.value == null && exists && me.step != PROFILE_STEP

    /** Which database it is: a restored one is another. */
    val stamp get() = db.lastModified()

    val session: StateFlow<Session?> field = MutableStateFlow(null)
    val status: StateFlow<Status?> field = MutableStateFlow(null)

    /** `null` means not read yet. */
    val talks: StateFlow<List<Talk>?> field = MutableStateFlow(null)

    /** Open screens, the last one is on top. */
    val pages = mutableStateListOf<Page>(Page.Home)

    /** A link opened in another app. */
    var arrived by mutableStateOf<String?>(null)

    /** A notification was tapped before the database was open: this chat is shown as soon as it is there. */
    private var called: Long? = null

    /**
     * Any program can send such a number: a hidden chat is not in the list. `null` — something else has come from
     * outside, and that is what the person wants now.
     */
    fun call(chat: Long?) {
        called = chat.takeIf { talks.value == null }
        if (chat != null && talks.value.orEmpty().any { it.id == chat }) visit(chat)
    }

    /** The invitation just made: another page may cover its own for a while. */
    var invited by mutableStateOf<Invitation?>(null)

    /** How many times that page has been opened anew. */
    var invites = 0
        private set

    /** What another program asks to send. */
    var shared by mutableStateOf<Shared?>(null)

    /** The words of a just created identity: they are shown once. */
    var fresh by mutableStateOf<String?>(null)

    /** The profiles that were closed before their words had been written down: these come again with the next password. */
    private val untold = mutableSetOf<Int>()

    /** How many times a database was opened or erased by the password of duress. */
    var logins = 0
        private set

    /** What our camera has taken. Not to be passed in the answer of the window: any other app could put its own there. */
    var scanned: String? = null
    var snapped: Bitmap? = null

    /** The one-time letter that is open now. */
    var viewing: Viewing? = null
        private set

    /** The app is on screen: messages are read, notifications are not needed. */
    val visible = MutableStateFlow(false)

    /** The app is on screen, even if under the privacy cover. */
    private var present = false

    /** What the network of phones over Wi-Fi is doing, while it is on. */
    val gathering = MutableStateFlow<Gathering?>(null)

    /** The messages are hidden until opened with a fingerprint or the password. */
    var hidden by mutableStateOf(false)
        private set

    /** Closed by the person: no point in calling them back with the fingerprint at once. */
    var byHand = false
        private set

    private val said = Channel<String>(Channel.CONFLATED)
    val notices = said.receiveAsFlow()

    /** How many times each chat has changed, [EVERY] for all of them at once. A count cannot be lost in a crowd of others. */
    private val changes = MutableStateFlow(emptyMap<Long, Int>())

    /** Something new about the connection. */
    private val turns = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var watch: Job? = null
    private var looking: Job? = null

    /** What every chat had last time: how many unread and which message of the other side was the last. */
    private var seen = emptyMap<Long, Pair<Int, Long>>()

    /** The last reading of the chats failed, or something was taken out of it: the next one reads all of them. */
    private var missed = false

    /** The photos in memory, 48 MB at most, by the file and how large they are. */
    private val pictures = object : LruCache<Pair<Long, Int>, ImageBitmap>(48 shl 20) {
        override fun sizeOf(key: Pair<Long, Int>, value: ImageBitmap) = value.width * value.height * 4
    }

    fun say(text: String) {
        said.trySend(text)
    }

    /** The error comes back as text: the sign-in screen shows it by the field. */
    suspend fun unlock(password: String) = enter {
        Session.unlock(db.path, password).also {
            val waits = untold.remove(profile)
            // Behind the fingerprint lies the password of a database that is gone.
            if (it.replaced()) finger.forget() else if (waits) fresh = runCatching { it.words(password) }.getOrNull()
        }
    }

    /** Shows the words of a new identity at once: they must be written down. */
    /** What was typed on the first pages. */
    var me = Me()
        private set

    /** Closes this account and stands before the door of another one. There is no choice at the door itself. */
    fun turn(to: Int) {
        val from = profile
        if (session.value == null || to == from) return
        // The one that is being deleted is waited for.
        if (ending > 0) return
        lock()
        move(to)
        previous = from
    }

    /** Back to the door of the one that was left. */
    fun turnBack() {
        if (!busy) previous?.let(::move)
    }

    private fun move(to: Int) {
        profile = to
        previous = null
        finger = fingerOf(to)
        settings = Settings(app, suffix(to))
        me = Me()
        // It was about a chat of the other one.
        called = null
    }

    /** Whoever wanted to start over has gone back to the messages that are there. */
    fun stay() {
        me = Me()
    }

    /** The [copy] is a file of ours, see [near]: it goes in any case. There were [before] departures when it was asked for. */
    suspend fun create(password: String, words: String?, copy: File? = null, before: Int = departures) = enter(before) {
        val new = try {
            // The copy does not say which way the exchange went: it is off until the person chooses one here.
            if (words == null || copy == null) Session.create(db.path, password, words) else Session.restore(db.path, password, words, copy.path)
        } finally {
            copy?.delete()
        }
        // A saved password belongs to the previous database.
        finger.forget()
        // It was about a chat of that one.
        called = null
        untold -= profile
        try {
            if (words == null) fresh = new.words(password)
        } catch (e: Exception) {
            // Held, it would keep the database from being opened again.
            new.lock()
            new.close()
            throw e
        }
        // The identity is there by now, and the profile can be filled in later too.
        if (words == null) try {
            me.tell(new)
        } catch (e: Trouble) {
            say(e.message.orEmpty())
        }
        new
    }

    /** The account is being deleted, beginning with the password. Until the end nobody enters, and no other profile comes up. */
    private var ending by mutableIntStateOf(0)

    /** The entrance is busy with something that must not be disturbed. */
    val busy get() = entering || ending > 0

    /** All the [work] of deleting the account. Whoever switches the screen off now believes that it is gone: the service stays. */
    suspend fun end(work: suspend () -> Unit) = checking {
        // The page may have been left and opened again: two of them may run.
        ending++
        try {
            work()
        } finally {
            ending--
        }
    }

    /**
     * Nothing of the account stays on this phone: neither the database with its keys nor those set aside. Whoever is at the
     * entrance sees that something is going on there.
     */
    suspend fun destroy() = scope.async {
        if (entering) return@async
        entering = true
        finger.forget()
        lock()
        // It was about a chat that is no more.
        called = null
        val done = withContext(Dispatchers.IO) { runCatching { eraseDatabase(db.path) } }
        entering = false
        me = Me()
        done.onFailure(::trouble).onSuccess {
            settings.forget(profile)
            move(previous?.takeIf { it in profiles } ?: profiles.firstOrNull() ?: 1)
        }
    }.await()

    /** Brings a chosen file beside the database. It may be given up: a cloud that is silent must not hold the entrance. */
    suspend fun near(from: Uri): File {
        val near = copyPlace()
        try {
            studio.fetch(from) { near.outputStream().use(it::copyTo) }
            return near
        } catch (e: Throwable) {
            near.delete()
            throw e
        }
    }

    /** The database is being opened. Kept here: a new sign-in screen must not start it a second time. */
    var entering by mutableStateOf(false)
        internal set

    /** The sign-in screen may disappear in the middle of the work, and an open database with keys must not be lost. */
    private suspend fun enter(before: Int = departures, work: () -> Session): Result<Unit> {
        // A fingerprint and a typed password may arrive together: only the first one opens.
        if (entering || session.value != null) return Result.success(Unit)
        entering = true
        return scope.async {
            speak(app.getString(R.string.language_tag))
            val opened = withContext(Dispatchers.IO) { runCatching(work) }
            entering = false
            opened.onFailure {
                val said = if (it is IOException) R.string.file_failed else R.string.internal
                return@async Result.failure(it as? Trouble ?: Exception(app.getString(said), it))
            }
            // Nothing typed for a new identity outlives the way in, whichever it was. The page of the password is still fading
            // away: it must not turn into the first one.
            me = Me().also { it.step = me.step }
            // Before the chat list: otherwise it would flash, and the notification question would cover the words.
            if (fresh != null) go(Page.Words)
            // The screen was left while the database was being opened: for how long, nobody has counted.
            if (departures != before && settings.askAfter != Settings.NEVER) {
                hidden = true
                visible.value = false
            }
            Result.success(opened.getOrThrow().let(::start))
        }.await()
    }

    /** The language of the app, if one was chosen for it, and those of the phone: letters are translated into the first of them. */
    fun spoken() {
        speak(app.getString(R.string.language_tag))
        session.value?.speaks(app.resources.configuration.locales.toLanguageTags().split(','))
    }

    private fun start(new: Session) {
        // The chats to read again, or [EVERY]. A file on its way is news of one chat many times a minute.
        val stale = Channel<Long>(Channel.UNLIMITED)
        val turned = Channel<Unit>(Channel.CONFLATED)
        seen = emptyMap()
        val since = changes.value
        session.value = new
        logins++
        // That was about the entrance that has just opened.
        byHand = false
        spoken()
        settings.profile = profile
        previous = null
        new.listen(object : Listener {
            override fun changed(what: Change) {
                // How many letters wait changes with every letter and with a hidden chat too.
                if (what !is Change.Stories && what !is Change.Languages) turned.trySend(Unit)
                turns.tryEmit(Unit)
                val which = when (what) {
                    is Change.Status -> return
                    is Change.Messages -> what.chat
                    is Change.Stories -> TALES
                    is Change.Languages -> TONGUES
                    else -> EVERY
                }
                changes.update { it + (which to (it[which] ?: 0) + 1) }
                if (which >= EVERY) stale.trySend(which)
            }
        })
        turned.trySend(Unit)
        stale.trySend(EVERY)
        watch = scope.launch {
            // Not on the main thread: while the database is being compacted, even a short question waits for seconds.
            launch {
                for (turn in turned) {
                    val before = concealed
                    val now = ask { it.status() } ?: continue
                    // It may still count the letters of a chat that has been hidden meanwhile.
                    if (concealed != before) {
                        turned.trySend(Unit)
                        continue
                    }
                    // The app keeps the switches and the database what they turn on: with a new one they start anew.
                    if (status.value == null) {
                        if (!now.offline) {
                            settings.bluetooth = false
                            settings.wander = false
                        } else if (!settings.bluetooth && !settings.wander) ask { db -> db.setOffline(false) } // killed halfway through switching off
                    }
                    status.value = now
                    // A file on its way is news many times a second.
                    delay(250)
                }
            }
            missed = false
            for (first in stale) {
                val before = veils to concealed
                val turned = generateSequence(first) { stale.tryReceive().getOrNull() }.toSet()
                val known = talks.value.orEmpty().associateBy { it.id }.takeIf { EVERY !in turned && !missed }
                val all = ask { s -> read(s, known.orEmpty() - turned) }
                // The screen was left while we were reading: what was read may hold what is hidden by now.
                missed = all == null
                val gone = if (all == null) emptyList() else talks.value.orEmpty().map { it.id } - all.map { it.id }.toSet()
                // The name of whoever has gone may stand in the chats that were not read again.
                if (veils to concealed != before || known != null && gone.isNotEmpty()) stale.trySend(EVERY) else if (all != null) {
                    val first = talks.value == null
                    // A photo that its owner has taken back stays neither in memory nor on the screen.
                    val away = faces(talks.value.orEmpty()) - faces(all)
                    if (away.isNotEmpty()) forgetAll()
                    talks.value = all
                    studio.forget(gone)
                    // A hidden chat is still there and so is its draft, and the last attempt to write it may have failed.
                    if (gone.any { it in pending }) flush()
                    // An invitation may be taken back while the person looks at it.
                    if (pages.last().about in gone) endViewing()
                    pages.removeAll { it.about in gone || it.target in gone || it is Page.Portrait && it.photo in away }
                    // Before the notifications: they are not shown for the page that is open.
                    called?.let(::call)
                    announce(all) { first && changes.value[it] == since[it] }
                }
                // A batch of messages means one list update, not a hundred.
                delay(100)
            }
        }
        looking = scope.launch {
            // A channel nobody looks at is asked less often.
            val open = snapshotFlow { (pages.last() as? Page.Chat)?.id.takeIf { !hidden } }
            combine(open, visible) { chat, here -> chat.takeIf { here } }.distinctUntilChanged().collect { chat -> ask { it.look(chat) } }
        }
        try {
            LinkService.start(app)
        } catch (_: IllegalStateException) {
            // Minimized while the database was opening. Without the service Android would cut the connection anyway.
            return lock()
        }
        // Not before the service: if that was the password of duress, the phone must not stop us until the old database is overwritten.
        if (asleep) return lock()
        // Under the cover nothing is visible either, but the person is here.
        if (!present) leave()
    }

    /** The person wants to be logged out together with the screen, and it is off. */
    val asleep get() = settings.lockWithScreen && !app.getSystemService(PowerManager::class.java).isInteractive

    /** When the screen was left, and when we opened another app's window ourselves to take a photo or a file there. */
    private var left = 0L
    private var errand = -MINUTE

    /** Going for a photo or a file and coming back within a minute is not leaving: else every photo would ask for the fingerprint. */
    fun errand() {
        errand = elapsedRealtime()
    }

    /** Back from it, or it was our own camera that was chosen: leaving from here is leaving. */
    fun home() {
        errand = -MINUTE
    }

    /** The app has left the screen. The connection stays: only the messages are hidden. */
    fun leave() {
        present = false
        visible.value = false
        departures++
        if (session.value == null) return
        // Before anything else: whoever comes back must not find it.
        pages.removeAll { it is Page.Once }
        endViewing()
        flush()
        // In the background Android gives silence instead of a voice, and no camera at all.
        studio.take?.stop()
        left = elapsedRealtime()
        // The list of programs or of photos may have lain over us before we left: that time counts too.
        val picking = left - errand < MINUTE
        if (picking) left = errand
        // One errand excuses one absence.
        errand = -MINUTE
        if (picking) {
            // A long one is no errand any more, and letters are told of all that time.
            val then = left
            scope.launch {
                delay(then + MINUTE - elapsedRealtime())
                if (!present && left == then) veil()
            }
            return
        }
        veil()
        // Never lifts a curtain that is already down.
        if (settings.askAfter == 0) hidden = true
    }

    /** The app is on screen again. */
    fun enterScreen() {
        if (present) return
        present = true
        if (session.value != null) {
            // The language may have changed: core errors speak the same one.
            speak(app.getString(R.string.language_tag))
            val away = elapsedRealtime() - left
            if (away >= MINUTE) veil()
            if (settings.askAfter != Settings.NEVER && away >= maxOf(settings.askAfter, 1) * MINUTE) hidden = true
        }
        byHand = false
        if (!hidden) uncover()
    }

    /** How many times the screen was left, whatever for. */
    var departures = 0
        private set

    /** How many times it was hidden. */
    var veils by mutableIntStateOf(0)
        private set

    /** How many times there was something to hide, or a chat was hidden: what was counted before is wrong now. */
    var concealed by mutableIntStateOf(0)

    /** How many times the duress password was set or removed. */
    var forced by mutableIntStateOf(0)

    /** Hidden chats are hidden again, and the password typed for them is erased. */
    private fun veil() {
        veils++
        // Shown just now, they may not be in our list yet.
        val shown = session.value?.conceal() == true
        val secret = talks.value.orEmpty().filter { it.hidden }.map { it.id }
        studio.replies -= secret.toSet()
        // Any page may say something of them: groups their names, lists who is in them, a story who has seen it.
        if (shown || secret.isNotEmpty()) {
            concealed++
            missed = true
            if (shown) status.value = status.value?.copy(waiting = 0)
            fun Letter.unnamed() = copy(from = null)
            // All of it is read again, but that takes time.
            talks.value = talks.value?.filterNot { it.hidden }?.map {
                when (it) {
                    is Talk.Crowd -> it.copy(it.group.copy(leader = "", members = emptyList(), invited = emptyList()), it.last?.unnamed(), it.news?.unnamed())
                    is Talk.Person -> it.copy(it.contact.copy(via = null, sameAs = null))
                    is Talk.Feed -> it
                }
            }
            // A circle being shot is in the database.
            pages.removeAll { it != Page.Home && !it.outlives(secret) }
            // Unlike what other programs give, a set out of a hidden letter tells of it.
            if (shared?.from?.first in secret) {
                shared = null
                pages.remove(Page.Share)
            }
            endViewing()
            forgetAll()
        }
        // With the words typed there. A photo being edited in the chat above it stays.
        pages.removeAll { it == Page.Search }
    }

    /** The person sees the conversations. */
    fun uncover() {
        // The answer came after the person had left: they will be asked again.
        if (!present) return
        hidden = false
        visible.value = true
        tell { it.hasten() }
        app.hushLetters()
    }

    /** Opens the messages with the password. Returns what is wrong. */
    suspend fun uncover(password: String): String? = scope.async {
        // Not in the scope of the curtain: if it was the password of duress, somebody has to notice.
        val s = session.value ?: return@async null
        val (own, before) = finger to departures
        val wrong = checking { withContext(Dispatchers.IO) { runCatching { s.checkPassword(password) } } }.exceptionOrNull()
        // Locked meanwhile: the entrance must not offer a fingerprint that gives the password of what is gone.
        if (session.value !== s) return@async null.also {
            if (wrong is Trouble.Erased) {
                own.forget()
                logins++
            }
        }
        if (wrong is Trouble.Erased) again(password, before) else if (wrong != null) return@async wrong.message.takeIf { departures == before }
        // Left meanwhile, even for a moment: whoever is there now is asked anew.
        else if (departures == before) uncover()
        null
    }.await()

    /** How many passwords are being looked at. One of them may be that of duress, and then the old database has to be overwritten. */
    val checks = MutableStateFlow(0)

    private suspend fun <T> checking(work: suspend () -> T): T {
        checks.update { it + 1 }
        try {
            return work()
        } finally {
            checks.update { it - 1 }
        }
    }

    /** Another database is being opened in place of the one that is gone: the service has nothing to stop for. */
    val renewing = MutableStateFlow(false)

    /**
     * That was the password of duress and the old database is gone. The new one opens at once, as after any login. What has gone
     * wrong is said here: the page that asked goes with the old one, and so does the curtain, unless the screen has been left since
     * there were [before] departures.
     */
    private suspend fun again(password: String, before: Int) {
        finger.forget()
        logins++
        val covered = hidden
        renewing.value = true
        try {
            lock()
            // As with the ordinary password, the cover stays until it opens: the page of the entrance would tell the difference.
            if (covered) {
                hidden = true
                visible.value = false
            }
            unlock(password).exceptionOrNull()?.message?.let(::say)
            if (session.value != null && !renewing.value) lock()
            else if (session.value != null) {
                // As with the ordinary password: whoever has left meanwhile is asked anew.
                if (departures == before) { if (covered) uncover() } else if (!present) leave()
            } else if (covered) {
                hidden = false
                visible.value = present
            }
        } finally {
            renewing.value = false
        }
    }

    /** Unfinished text that is not in the database yet. */
    private val pending = mutableMapOf<Long, Words>()
    private var saving: Job? = null

    /** The chat and the list that is being written for it, as long as its page is open: [lock] writes the last letters. */
    var listing: Pair<Long, () -> Listed?>? = null

    /** Network settings that their open page has not written yet: a lock takes the page away without another chance. */
    var unsaved: (() -> Network?)? = null

    /** The field of the open chat, read by the lock: its last letter may not have been noticed yet. */
    var editor: Pair<Long, () -> Words>? = null

    /** A letter that is just being sent: [gone] says that it is in the database. */
    class Flight(private val text: Words) {
        @Volatile
        var gone = false

        @Volatile
        private var replaced = false

        /** Something else has been typed in its place: that may begin with the same letters later. */
        fun see(now: Words) {
            if (!now.text.startsWith(text.text)) replaced = true
        }

        /** What is left of a draft by now. */
        fun rest(all: Words) = if (gone && !replaced) all.after(text) else all
    }

    private val flying = mutableMapOf<Long, Flight>()

    /** Without a text of its own there is nothing to take out of a draft, and it must not stand in the place of a letter that has one. */
    private suspend fun fly(chat: Long, flight: Flight?, send: (Session) -> Unit): Boolean {
        if (flight != null) flying[chat] = flight
        try {
            return ask(lane) {
                send(it)
                flight?.gone = true
                true
            } != null
        } finally {
            // Also when it is given up: whoever opens the chat waits as long as it is here.
            if (flight != null) flying.remove(chat, flight)
        }
    }

    /** In line behind a letter that is just being sent: its text must not come back as a draft. */
    suspend fun draft(chat: Long): Words? {
        while (chat in flying) ask(lane) { true }
        return pending[chat] ?: ask(lane) { it.draft(chat).words }?.let { pending[chat] ?: it }
    }

    /** How many times a draft was changed from outside the chat. */
    var given by mutableIntStateOf(0)
        private set

    /** Something shared from another program: the chat may still be sliding out of the screen with the former text. */
    fun giveDraft(chat: Long, text: Words) {
        keepDraft(chat, text)
        // What is in the field until the page reads this one is older.
        if (editor?.first == chat) editor = null
        given++
    }

    /**
     * Sends what has been typed, and with it goes its draft: the one in the database may be older, and it would stay.
     * `null` — it has not gone, and the draft is still there.
     */
    suspend fun send(chat: Long, to: Long?, text: Words): Flight? {
        val (now, flight) = session.value to Flight(text)
        pending.remove(chat)
        val gone = fly(chat, flight) { s ->
            store(s, chat, text)
            s.sendText(chat, to, text)
        }
        if (now != null && session.value === now) {
            // The storage may be full: then the text is nowhere but in the field.
            if (gone) settle(chat, flight) else pending.putIfAbsent(chat, text)
        }
        return flight.takeIf { gone }
    }

    /** [sent] has gone. The page of the chat may be closed by now, and then nobody else takes it out of what was typed meanwhile. */
    private fun settle(chat: Long, sent: Flight) {
        val left = pending[chat]?.let(sent::rest) ?: return
        if (left != pending[chat]) keepDraft(chat, left)
    }

    /** Sends a sticker [instead] of the emoji that has brought it up, or beside what has been typed. The emoji goes from the draft with it. */
    suspend fun stick(chat: Long, to: Long?, at: StickerPlace, instead: Words?): Flight? {
        val (now, flight) = session.value to Flight(instead ?: Words(""))
        // Locked while it waits, the lock would write the emoji after the sticker has gone.
        val held = instead != null && pending.remove(chat, instead)
        val gone = fly(chat, flight.takeIf { instead != null }) { s ->
            // The sticker may not go, and by then the lock may have come.
            if (held) store(s, chat, instead)
            s.sendSticker(chat, to, at)
            // Whatever was typed after the emoji is written after this.
            if (instead != null) store(s, chat, Words(""))
        }
        if (instead != null && now != null && session.value === now) {
            if (gone) settle(chat, flight) else if (held) pending.putIfAbsent(chat, instead)
        }
        return flight.takeIf { gone }
    }

    /** What another program says about its file. One that is silent is not waited for: copying goes on without that, and it can be cancelled. */
    suspend fun about(file: Uri): Offered {
        val said = soon { app.contentResolver.about(file) } ?: return Offered(file.named(), null)
        return if (said.size != null) said else Offered(said.name, soon(measuring) { app.contentResolver.room(file) })
    }

    /** Threads of their own: a silent program must not take away those that all others work on. It keeps them after we have stopped waiting. */
    private val asking = Dispatchers.IO.limitedParallelism(32)

    /** Apart from the names: a cloud may load the whole file before it tells the size. */
    private val measuring = Dispatchers.IO.limitedParallelism(4)

    suspend fun <T> soon(where: CoroutineDispatcher = asking, wait: Duration = 5.seconds, ask: () -> T): T? {
        val asked = scope.async(where) { ask() }
        return withTimeoutOrNull(wait) { asked.await() }
    }

    /** Deletes [chats] and what was not finished in them: with somebody from a common group the same chat may begin again. */
    fun erase(chats: List<Long>, then: () -> Unit = {}, work: (Session) -> Unit) = scope.launch {
        // After what is being sent: if that does not go, its words come back to the draft.
        if (ask(lane, work) == null) return@launch
        pending.keys.removeAll(chats.toSet())
        forgetAll()
        then()
    }

    /** Not written on every letter, yet leaving the screen and locking do not lose the last letters. */
    fun keepDraft(chat: Long, text: Words) {
        // Nothing typed into a closed database may reach the next one.
        if (session.value == null) return
        flying[chat]?.see(text)
        pending[chat] = text
        saving?.cancel()
        saving = scope.launch {
            delay(300)
            flush()
        }
    }

    private fun flush() {
        val s = session.value ?: return
        for ((chat, text) in pending.toMap()) {
            val flight = flying[chat]
            scope.launch {
                // Not written: keep it, the next attempt or the lock will write it. Nor is it dropped before it is known whether the
                // letter has gone: see [send].
                val written = withContext(lane) { store(s, chat, flight?.rest(text) ?: text) }
                if (written && chat !in flying && pending[chat] === text) pending.remove(chat)
            }
        }
    }

    /** Writes one at a time: otherwise an old draft could land on top of a new one. */
    val lane = Dispatchers.IO.limitedParallelism(1)

    private fun store(s: Session, chat: Long, text: Words) = runCatching { s.keepDraft(chat, text) }.isSuccess

    /** Nothing has changed in the letters of the chats [same]. */
    private fun read(s: Session, same: Map<Long, Talk>): List<Talk> {
        fun last(chat: Long) = same[chat].let { if (it != null) it.last else s.messages(chat, 1).lastOrNull() }
        fun news(chat: Long, unread: Int) = same[chat]?.takeIf { it.unread == unread }.let { if (it != null) it.news else if (unread > 0) s.newest(chat) else null }
        // What there is to tell of goes first: a letter that comes in between must not be taken for one already on the screen.
        val people = s.contacts().map { Talk.Person(it, news = news(it.id, it.unread), last = last(it.id)) }
        val crowds = s.groups().map { Talk.Crowd(it, news = news(it.id, it.unread), last = last(it.id)) }
        val feeds = s.channels().map { Talk.Feed(it, news = news(it.id, it.unread), last = last(it.id)) }
        // A conversation without messages was just created: it belongs at the top.
        return (people + crowds + feeds).sortedWith(compareByDescending<Talk> { it.pinned }.thenByDescending { it.last?.timeMs ?: Long.MAX_VALUE })
    }

    /** What [concealed] was when the notifications of groups were last told anew. */
    private var retold = 0

    /** Tells about new messages where they cannot be seen now, but not of what was [told] of before the login. */
    private fun announce(all: List<Talk>, told: (Long) -> Boolean) {
        val old = seen
        seen = all.associate { it.id to (it.unread to maxOf(old[it.id]?.second ?: 0, it.news?.seq ?: 0)) }
        if (all.none { it.unread > 0 && !it.hidden }) return app.hushLetters()
        // Deleted or hidden: the notification would lead nowhere and give the name away.
        val gone = old.keys - seen.keys
        for (chat in gone) app.hushLetters(chat)
        // And a letter in a group may have been told of under the name given to whoever is hidden now, even if they have not
        // been in our list at all.
        if (gone.isNotEmpty() || retold != concealed) for (talk in all) if (talk is Talk.Crowd && talk.unread > 0) app.retellLetters(talk)
        retold = concealed
        for (talk in all) {
            val (before, last) = old[talk.id] ?: (0 to Long.MAX_VALUE)
            if (talk.unread == 0) {
                if (before > 0) app.hushLetters(talk.id)
                continue
            }
            val newest = talk.news?.seq
            // The number alone is not enough: while one message was read, another came, and it is the same. They are not
            // read together either: by both, one message would be told of twice. An invitation has only the number.
            val more = if (newest == null || last == 0L || talk.id !in old) talk.unread > before else newest > last
            val page = pages.last()
            val shown = visible.value && (page == Page.Home || (page as? Page.Chat)?.id == talk.id)
            // Nothing about a hidden chat, even while it is open.
            if (more && !told(talk.id) && !shown && !talk.hidden && settings.notify) app.tellLetters(talk)
        }
    }

    /** With the stories: a letter about one shows it for as long as it is there. */
    fun letters(chat: Long, limit: Int): Flow<List<Letter>> = watch(chat, TALES) { it.messages(chat, limit) }

    /** The stories of the contacts, the oldest first. Those of a hidden chat are among them only while it is in the list. */
    fun stories(): Flow<List<Story>> = watch(TALES) { it.stories() }

    /** Our own stories that are still alive, the oldest first. */
    fun own(): Flow<List<Own>> = watch(TALES) { it.ownStories() }

    /** Reads again whenever something changes in the chat, or in any of them if none is named, and in the stories if [tales]. */
    fun <T : Any> watch(chat: Long?, also: Long? = null, work: (Session) -> T?): Flow<T> =
        changes.map { if (chat == null) it else listOf(it[chat], it[EVERY], it[also ?: chat]) }
            .distinctUntilChanged()
            .conflate()
            .mapNotNull {
                ask { s ->
                    try {
                        work(s)
                    } catch (e: Trouble) {
                        // Deleted or hidden while its page was still there: nobody has done anything wrong.
                        if (chat != null && chat > EVERY && talks.value.orEmpty().none { it.id == chat }) null else throw e
                    }
                }
            }

    /** Whether the letter is still there. Deleted, out of its time or in a hidden chat, it is gone for whoever looks. */
    fun here(chat: Long, seq: Long): Flow<Boolean> = watch(chat) {
        try {
            it.isHere(chat, seq)
        } catch (_: Trouble) {
            false
        }
    }

    /** The connection journal, newest first. */
    fun journal(): Flow<List<Step>> =
        turns.onSubscription { emit(Unit) }.conflate().mapNotNull { ask { it.journal() }?.asReversed() }

    /** Work with the database. Shows the error itself; the answer is then `null`. */
    suspend fun <T : Any> ask(on: CoroutineDispatcher = Dispatchers.IO, work: (Session) -> T?): T? {
        val s = session.value ?: return null
        val done = withContext(on) { runCatching { work(s) } }
        // The database was closed meanwhile: neither the answer nor the error concerns the next one.
        if (session.value !== s) return null
        return done.getOrElse {
            trouble(it)
            null
        }
    }

    /**
     * The same with a [password] just typed. If it is that of duress, the app goes on with it as after a login. An error that
     * concerns nobody once the person has left the [page] is told only there.
     */
    suspend fun <T : Any> ask(password: String, page: Page? = null, work: (Session, String) -> T?): T? {
        val s = session.value ?: return null
        val asked = departures
        // Not in the scope of the page that has asked: it goes with the old database or has gone already.
        val done = scope.async {
            val (own, before) = finger to departures
            val done = checking { withContext(Dispatchers.IO) { runCatching { work(s, password) } } }
            // In the same breath: the entrance waits for the end of the check to offer the fingerprint, and that is of what is gone.
            if (done.exceptionOrNull() is Trouble.Erased) if (session.value === s) again(password, before) else {
                own.forget()
                logins++
            }
            done
        }.await()
        if (session.value !== s) return null
        return done.getOrElse {
            if (page == null || departures == asked && pages.last() == page) trouble(it)
            null
        }
    }

    /** Says what has gone wrong with the database that is open now. */
    fun trouble(e: Throwable) {
        when (e) {
            is Trouble.Erased -> {
                finger.forget()
                lock()
            }
            is Trouble -> say(e.message.orEmpty())
            is InternalException -> say(app.getString(R.string.internal))
            else -> throw e
        }
    }

    /** The same when no answer is needed. */
    fun tell(on: CoroutineDispatcher = Dispatchers.IO, work: (Session) -> Unit) = scope.launch { ask(on, work) }

    /** The same with words for the person at the end. Nobody hears them if another account has come meanwhile. */
    fun answer(work: (Session) -> String) = scope.launch { ask { work(it) }?.let(::say) }

    /** Anyone can send anything under the name of a video, so every failure here means only that it cannot be shown. */
    private suspend fun <T : Any> film(work: (Session) -> T?): T? = ask {
        try {
            work(it)
        } catch (_: RuntimeException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    /** The first frame of a video. */
    suspend fun frame(blob: Long): ImageBitmap? = pictures[blob to CHATTED] ?: kept(blob to CHATTED) {
        film { s ->
            MediaMetadataRetriever().use {
                it.setDataSource(BlobMedia(s, blob))
                it.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 640, 640)?.asImageBitmap()
            }
        }
    }

    /** How many times something has been taken out of the store of pictures: what was being read then may be gone by now. */
    var emptied = 0
        private set

    private suspend fun kept(place: Pair<Long, Int>, read: suspend () -> ImageBitmap?): ImageBitmap? {
        val before = emptied
        return read()?.also { if (before == emptied) pictures.put(place, it) }
    }

    suspend fun clip(blob: Long): Clip? = film { s -> clip { it.setDataSource(BlobMedia(s, blob)) } }

    suspend fun clip(video: Uri): Clip? = film { clip { it.setDataSource(app, video.theirs()) } }

    /** Its longer [side] is about that, or it is [ENTIRE]: three whole photos would fill the store, and a list may show hundreds of faces. */
    suspend fun picture(blob: Long, side: Int): ImageBitmap? =
        ready(blob, side) ?: kept(blob to side) { ask { bitmap(if (side == ENTIRE) it.photo(blob) else it.smallPhoto(blob, side)).asImageBitmap() } }

    /** What is at hand without waiting, and not smaller than that. */
    fun ready(blob: Long, side: Int): ImageBitmap? = sides.takeWhile { it != side }.plus(side).firstNotNullOfOrNull { pictures[blob to it] }

    /** How many times a set of stickers was added or removed. */
    var sets by mutableIntStateOf(0)

    /** The first look at a sticker that has been checked, if nothing has been taken out [since] its opening began. */
    fun keep(since: Int, blob: Long, still: ImageBitmap) {
        if (since == emptied) pictures.put(blob to CHATTED, still)
    }

    private fun faces(all: List<Talk>) = all.mapNotNull { (it as? Talk.Person)?.contact?.photo }.toSet()

    /** The letter has disappeared: its photo does not stay in memory. */
    fun forget(blob: Long) {
        emptied++
        for (side in sides) pictures.remove(blob to side)
    }

    /** Something is hidden or deleted. Which pictures were its own nobody has noted: those still needed are read again. */
    fun forgetAll() {
        emptied++
        pictures.evictAll()
    }

    private fun bitmap(p: Picture): Bitmap {
        val points = IntArray(p.width * p.height)
        ByteBuffer.wrap(p.rgba).asIntBuffer().get(points)
        // The core gives RGBA, Android expects ARGB.
        for (i in points.indices) points[i] = points[i].rotateRight(8)
        return createBitmap(p.width, p.height).also {
            it.setPixels(points, 0, p.width, 0, 0, p.width, p.height)
            points.fill(0)
            p.rgba.fill(0)
        }
    }

    /** Opens a one-time letter: from here on nothing but this process can read it. `null` — it is gone. */
    suspend fun view(page: Page.Once): Viewing? = scope.async {
        // Not in the scope of the page: closed at this very moment, it would leave the file open.
        val watched = object : Watched {
            // A copy of the list: this is asked on another thread, and the main one may be shortening it.
            override fun isShown() = visible.value && pages.toList().last() === page
        }
        // Whoever leaves before its turn comes keeps it unopened, and there is nothing to tell them.
        val blob = ask {
            try {
                it.openOnce(page.chat, page.seq, watched)
            } catch (e: Trouble) {
                if (watched.isShown()) throw e else null
            }
        } ?: return@async null
        // While it was being opened, the person has left.
        if (!watched.isShown()) return@async null.also { tell { it.dropFile(blob) } }
        Viewing(blob).also { viewing = it }
    }.await()

    /** Closed, left or locked: the letter that was open is gone for good. */
    private fun endViewing() {
        val old = viewing ?: return
        viewing = null
        old.end()
        tell { it.dropFile(old.blob) }
    }

    /** The photo of a one-time letter: it goes past the store of pictures. */
    suspend fun picture(open: Viewing): Bitmap? = ask { bitmap(it.photo(open.blob)) }?.also { photo ->
        open.onEnd { photo.eraseColor(0) }
    }

    fun go(page: Page) {
        // A link or a file from another program comes over it: a one-time letter does not wait underneath.
        if (page !is Page.Once && pages.last() is Page.Once) back()
        // A double tap does not open a screen twice.
        if (pages.last() == page) return
        // No page may be there twice. And there is one thing to share at a time: the way back must not lead to an empty page.
        pages.remove(page)
        if (page == Page.Invite) {
            invited = null
            invites++
        }
        pages.add(page)
    }

    /** Not from a tap: a one-time letter open now would be destroyed, so this waits under it. */
    fun giveBack(page: Page) = if (pages.last() is Page.Once) pages.add(pages.lastIndex, page) else go(page)

    /** From another program; null if we cannot take it, and then what was offered before does not go in its place. */
    fun offer(what: Shared?) {
        shared = what
        if (what != null) return
        pages.removeAll { it is Page.Share }
        say(app.getString(R.string.share_failed))
    }

    fun back() {
        if (pages.size > 1) when (pages.removeAt(pages.lastIndex)) {
            is Page.Once -> endViewing()
            // Turned down: it must not come up again when the screen is made anew.
            is Page.Share -> shared = null
            Page.Farewell -> stays++
            else -> {}
        }
    }

    /** How many times somebody went back from the page that deletes the account: it may also go by itself. */
    var stays = 0
        private set

    /**
     * Back to the list, and with [chat] this chat above it. A photo being edited or a video is nowhere else yet: it stays
     * underneath, and the way back leads to it.
     */
    fun visit(chat: Long? = null) {
        cut(pages.indexOfLast { it.target != null }.coerceAtLeast(0) + 1)
        if (chat == null) return
        if (pages.last().target != chat) {
            // It may stand under a photo for it, further down: the same page cannot be there twice.
            pages.removeAll { (it as? Page.Chat)?.id == chat }
            pages.add(Page.Chat(chat))
        }
        // It has gone from under the photo together with the hidden ones.
        else if (pages.none { (it as? Page.Chat)?.id == chat }) pages.add(pages.lastIndex, Page.Chat(chat))
    }

    /** Leaves the first [count] pages. */
    private fun cut(count: Int) {
        // Left behind, as with the way back: it must not come up again when the screen is made anew.
        if (pages.any { it is Page.Share }) shared = null
        pages.removeRange(count, pages.size)
        // Under a photo being edited it would stay empty.
        pages.removeAll { it is Page.Share }
        endViewing()
    }

    fun lockByHand() {
        byHand = true
        lock()
    }

    /** Wipes the keys, the database and everything shown from memory. */
    fun lock() {
        // "Log out" or the screen going off, while another database is being opened: `again` closes it as soon as it is open.
        val old = session.value ?: return renewing.update { false }
        // What still waits to be told is about these chats. The next ones may be those of the duress password.
        say("")
        endViewing()
        editor?.let { (chat, read) -> pending[chat] = read().also { flying[chat]?.see(it) } }
        editor = null
        val drafts = pending.toMap()
        val sent = flying.toMap()
        flying.clear()
        val list = listing?.let { (chat, read) -> chat to read() }
        listing = null
        val net = unsaved?.invoke()
        unsaved = null
        val once = studio.once.toMap()
        val closing = studio.close()
        pending.clear()
        saving?.cancel()
        // Under the sign-in screen the privacy cover is not needed.
        if (hidden) {
            hidden = false
            visible.value = present
        }
        session.value = null
        watch?.cancel()
        looking?.cancel()
        talks.value = null
        status.value = null
        gathering.value = null
        cut(1)
        forgetAll()
        app.hushLetters()
        // What the app put on the clipboard is an invitation or a piece of a conversation. Whose content is there now cannot
        // be learned from the background, so someone else's may be lost too: better than leaving ours.
        if (copied != null) app.getSystemService(ClipboardManager::class.java).clearPrimaryClip()
        copied = null
        if (fresh != null) untold += profile
        fresh = null
        invited = null
        scanned = null
        snapped = null
        shared = null
        scope.launch(lane) {
            // The last second of a recording has to reach the chat, but the keys do not wait for ever.
            withTimeoutOrNull(5_000) { closing.joinAll() }
            // What was being sent when the lock came is written down as a draft only if it has not gone.
            for ((chat, text) in drafts) store(old, chat, sent[chat]?.rest(text) ?: text)
            list?.let { (chat, points) -> quietly { old.keepList(chat, points) } }
            // Set a moment ago, the mark may not have been written yet. Without a recording it is of no effect.
            for ((chat, mark) in once) quietly { old.markOnce(chat, mark) }
            net?.let { quietly { old.setNetwork(it) } }
            old.lock()
            old.close()
        }
    }

    /** What we have put on the clipboard. */
    var copied: CharSequence? = null
}

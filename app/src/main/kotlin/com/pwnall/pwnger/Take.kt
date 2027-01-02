package com.pwnall.pwnger

import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import uniffi.msgr.Letter
import uniffi.msgr.Session

/** Shorter than this is an accidental touch. */
const val SHORTEST_MS = 500L

/** What to do with a recording once it has stopped. */
enum class After { Keep, Send, Drop }

/** What goes along with a recording: the letter it answers and the mark for one viewing. */
class Along(val reply: Long?, val once: Boolean)

/** A recording in progress. It lies in the chat as a draft from its first second, so nothing can lose it. */
abstract class Take(val session: Session, val chat: Long) {
    var ms by mutableLongStateOf(0L)
        protected set

    /** The microphone or the camera is still working. */
    var on by mutableStateOf(true)
        private set

    /** Stopped by itself: this is the longest message there is. */
    var full by mutableStateOf(false)
        protected set

    /** The end of it may be missing. */
    var broken = false
        protected set

    /** The finger has slid up: the recording goes on without it. */
    var locked by mutableStateOf(false)

    /** Whatever stops the recording by itself — a call, another program, the lock — leaves it in the chat. */
    var then = After.Keep
        private set

    var along: Along? = null
        private set

    /** It goes for one viewing: kept here when the database closes before the recording has been written to the end. */
    var once = false

    /** The first of it lies in the chat: what was chosen for it by then has to be written there too. */
    var begun: () -> Unit = {}

    /** Lives longer than the screen: what is recorded has to be written to the end. */
    var job: Job? = null

    /** All of it lies in the chat already, and what is still done with it may be given up. */
    var kept = false

    /** Records until stopped and closes the file. `false` — nothing could be recorded. */
    abstract suspend fun run(): Boolean

    fun stop() {
        on = false
    }

    /** [along] is asked for only if this is what ends the recording: otherwise the mark and the quote stay in the chat. */
    fun end(what: After, along: () -> Along? = { null }) {
        if (!on) return
        then = what
        this.along = along()
        stop()
    }
}

/**
 * A call has taken the microphone: Android goes on giving us silence. Set before the recording starts, it also hears of
 * a call that is already there. Whoever sets it takes it off: each one keeps a thread of the system.
 */
fun AudioRecord.onSilenced(work: () -> Unit) = object : AudioManager.AudioRecordingCallback() {
    override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
        if (configs.any { it.isClientSilenced }) work()
    }
}.also { registerAudioRecordingCallback(Runnable::run, it) }

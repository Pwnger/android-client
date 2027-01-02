package com.pwnall.pwnger

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.MediaRecorder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.core.content.ContextCompat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.msgr.Session
import uniffi.msgr.Trouble

/** The core's sound: 16 kHz, mono, 16 bit. */
private const val RATE = 16_000
private const val SECOND = 2 * RATE
private const val STEP = SECOND / 20

/** Loudness of a piece from 0 to 1. The square root makes quiet speech visible too. */
fun loudness(sound: ByteArray, from: Int = 0, to: Int = sound.size): Float {
    val samples = ByteBuffer.wrap(sound, from, (to - from) / 2 * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    var top = 0
    while (samples.hasRemaining()) top = maxOf(top, abs(samples.get().toInt()))
    return kotlin.math.sqrt(top / 32768f)
}

/** Bars for the voice picture. */
fun waves(sound: ByteArray, count: Int = 36): List<Float> {
    val step = (sound.size / count / 2 * 2).coerceAtLeast(2)
    return List(count) { i ->
        val from = (i * step).coerceAtMost(sound.size)
        loudness(sound, from, (from + step).coerceAtMost(sound.size))
    }
}

/** A part of the sound of the core. */
fun ByteArray.part(ms: LongRange): ByteArray {
    fun at(ms: Long) = (ms * SECOND / 1000 / 2 * 2).coerceIn(0, size.toLong()).toInt()
    return copyOfRange(at(ms.first), at(ms.last))
}

/** The sound of the core as a file any player can open. */
fun wav(sound: ByteArray): ByteArray = ByteBuffer.allocate(44 + sound.size).order(ByteOrder.LITTLE_ENDIAN).apply {
    put("RIFF".toByteArray()).putInt(36 + sound.size).put("WAVEfmt ".toByteArray()).putInt(16)
    putShort(1).putShort(1).putInt(RATE).putInt(SECOND).putShort(2).putShort(16)
    put("data".toByteArray()).putInt(sound.size).put(sound)
}.array()

/** Records a voice message. Every second of it is already in the database. */
class Recorder(session: Session, chat: Long) : Take(session, chat) {
    val levels = mutableStateListOf<Float>()

    @SuppressLint("MissingPermission") // The record button asks for it.
    override suspend fun run(): Boolean = withContext(Dispatchers.IO) {
        // The database may think for a second or two: the microphone has to wait for it.
        val size = maxOf(4 * SECOND, AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT))
        val source = MediaRecorder.AudioSource.VOICE_RECOGNITION
        val mic = AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
        var watch: AudioManager.AudioRecordingCallback? = null
        try {
            if (mic.state != AudioRecord.STATE_INITIALIZED) return@withContext false
            watch = mic.onSilenced(::stop)
            session.dictate(chat).use { out ->
                mic.startRecording()
                val piece = ByteArray(STEP)
                val part = ByteBuffer.allocateDirect(STEP)
                var first = true
                while (on) {
                    val got = mic.read(piece, 0, piece.size)
                    if (got <= 0) break
                    if (!out.add(part.apply { clear() }.put(piece, 0, got).apply { flip() })) {
                        full = true
                        stop()
                    }
                    if (first) begun()
                    first = false
                    val level = loudness(piece, 0, got)
                    withContext(Dispatchers.Main) {
                        levels.add(level)
                        if (levels.size > 64) levels.removeAt(0)
                        ms += got * 1000L / SECOND
                    }
                }
                out.finish()
            }
            ms > 0
        } catch (_: Trouble) {
            // Nothing more can be written, but the seconds already written stay in the chat.
            broken = true
            ms > 0
        } finally {
            stop()
            watch?.let(mic::unregisterAudioRecordingCallback)
            mic.release()
        }
    }
}

private val spoken = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

private fun focus(lost: () -> Unit) = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(spoken)
    .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) lost() }.build()

private fun AudioManager.gives(focus: AudioFocusRequest) = requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

/** Whether we may sound now: during a call we may not. */
fun Context.audible(): Boolean {
    val audio = getSystemService(AudioManager::class.java)
    val focus = focus {}
    return audio.gives(focus).also { audio.abandonAudioFocusRequest(focus) }
}

/** Voice player: one message sounds at a time. */
class Player(private val context: Context, private val scope: CoroutineScope) {
    var playing by mutableStateOf<Long?>(null)
        private set
    var progress by mutableFloatStateOf(0f)
        private set

    /** The letter that was asked to sound last, here or as a circle. */
    var letter by mutableStateOf<Long?>(null)

    /** The last sound was heard to its end, not broken off. */
    var ended by mutableStateOf(false)
        private set
    private var job: Job? = null

    /** How many sounds were asked for: one that is over must not stop the next. */
    private var turn = 0

    /** Silences what else could sound here. */
    var hush = {}

    fun stop() {
        job?.cancel()
        playing = null
    }

    /** Fetches the sound itself: `stop` then also interrupts the reading from the database. */
    fun play(blob: Long, load: suspend () -> ByteArray?) {
        stop()
        hush()
        val (before, now) = job to ++turn
        val halt = { if (turn == now) stop() }
        playing = blob
        ended = false
        progress = 0f
        job = scope.launch {
            // Until it has given the sound back, the system would take ours away in its name.
            before?.join()
            // The screen is not drawn in the background, so nobody else would stop it when the app is locked there.
            val locked = launch {
                context.core.session.first { it == null }
                halt()
            }
            val whole = load()?.let { sound(it, halt) } == true
            locked.cancel()
            if (turn == now) {
                ended = whole
                playing = null
            }
        }
    }

    /** `false` — it could not sound to its end. */
    private suspend fun sound(sound: ByteArray, halt: () -> Unit): Boolean {
        val format = AudioFormat.Builder()
            .setSampleRate(RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val audio = context.getSystemService(AudioManager::class.java)
        // A call or another player: Android 10 and 11 would let us talk over it.
        val focus = focus(halt)
        if (!audio.gives(focus)) return false
        // The headphones have gone: the rest is not for everyone around.
        val aloud = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = halt()
        }
        var made: AudioTrack? = null
        try {
            val track = AudioTrack.Builder().setAudioAttributes(spoken).setAudioFormat(format).setBufferSizeInBytes(SECOND).build().also { made = it }
            ContextCompat.registerReceiver(context, aloud, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
            track.play()
            coroutineScope {
                var written = false
                val drawing = launch { follow(track, sound.size / 2) { written } }
                val left = withContext(Dispatchers.IO) {
                    var from = 0
                    while (from < sound.size) {
                        ensureActive()
                        val taken = track.write(sound, from, minOf(STEP, sound.size - from))
                        // The sound service has let it go: whoever listens has not heard the rest.
                        check(taken > 0)
                        from += taken
                    }
                    sound.size / 2 - track.playbackHeadPosition
                }
                // From here the track plays to its end by itself and no longer tells its position.
                written = true
                track.stop()
                // The reserve is for the way to wireless headphones. Not by frames: an app in the background gets none.
                delay(left * 1000L / RATE + 300)
                drawing.cancel()
            }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            // The phone has no free sound track, or its sound service has just restarted.
            context.core.say(context.getString(R.string.cannot_play))
            return false
        } finally {
            quietly { context.unregisterReceiver(aloud) }
            made?.release()
            audio.abandonAudioFocusRequest(focus)
        }
    }

    /**
     * Moves the bar on every frame. The track tells about itself in jerks, so the bar goes by the clock
     * and is only drawn towards the real position.
     */
    private suspend fun follow(track: AudioTrack, size: Int, written: () -> Boolean) {
        val stamp = AudioTimestamp()
        var at = 0f
        var last = withFrameNanos { it }
        while (at < size) {
            val now = withFrameNanos { it }
            at += (now - last) * RATE / 1e9f
            last = now
            if (!written()) {
                val heard = if (track.getTimestamp(stamp) && stamp.framePosition > 0) {
                    stamp.framePosition + (System.nanoTime() - stamp.nanoTime) * RATE / 1e9f
                } else track.playbackHeadPosition.toFloat()
                at += (heard - at) * 0.1f
            }
            progress = (at / size).coerceIn(0f, 1f)
        }
    }
}

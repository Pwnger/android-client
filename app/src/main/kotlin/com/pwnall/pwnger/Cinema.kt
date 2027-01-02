@file:androidx.annotation.OptIn(UnstableApi::class)

package com.pwnall.pwnger

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.view.TextureView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoFrameProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.PlaybackVideoGraphWrapper
import androidx.media3.exoplayer.video.VideoFrameReleaseControl
import androidx.media3.exoplayer.video.VideoRendererEventListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.launch
import uniffi.msgr.Session

/** Plays one video at a time straight from the encrypted database. */
class Cinema(context: Context, session: Session, private val scope: CoroutineScope) {
    /** What is on the screen now. */
    var now by mutableStateOf<Uri?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var ms by mutableLongStateOf(0)
        private set
    var length by mutableLongStateOf(0)
        private set
    var broken by mutableStateOf(false)
        private set

    /** How many times something has been played to its end. */
    var ends by mutableIntStateOf(0)
        private set

    /** The part to play; the rest is as if it were not there. */
    private var part = 0L..Long.MAX_VALUE
    private var follow: Job? = null
    private var drawn = false
    private var closed = false

    // Most chats are opened to read, not to watch.
    private val made = lazy { build(context, session) }
    private val player by made

    private fun build(context: Context, session: Session) = ExoPlayer.Builder(context, Screens(context))
        .setMediaSourceFactory(DefaultMediaSourceFactory(Sources(session, DefaultDataSource.Factory(context))))
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .build().apply { addListener(Follower()) }

    private inner class Follower : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) length = player.duration.coerceAtLeast(0)
            if (state == Player.STATE_ENDED) {
                rewind()
                ends++
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            playing = isPlaying
            follow?.cancel()
            if (isPlaying) follow = scope.launch {
                while (true) {
                    awaitFrame()
                    ms = player.currentPosition
                    if (ms >= part.last) rewind()
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            broken = true
        }
    }

    private fun rewind() {
        player.pause()
        seek(part.first)
    }

    /** `effects` have to be known before the first frame. */
    fun open(what: Uri, effects: List<Effect> = emptyList(), play: Boolean = true) {
        // Too late: a player made now would never be released.
        if (closed) return
        now = what
        broken = false
        part = 0L..Long.MAX_VALUE
        ms = 0
        length = 0
        // Without effects the video goes to the screen by the shortest way.
        if (effects.isNotEmpty() || drawn) player.setVideoEffects(effects)
        drawn = effects.isNotEmpty()
        player.setMediaItem(MediaItem.fromUri(what))
        player.prepare()
        player.playWhenReady = play
    }

    fun toggle() {
        if (!closed) if (player.isPlaying) player.pause() else player.play()
    }

    fun play() {
        if (now != null && !closed) player.play()
    }

    fun pause() {
        if (made.isInitialized() && !closed) player.pause()
    }

    fun seek(to: Long) {
        if (closed) return
        player.seekTo(to)
        ms = to
    }

    /** Plays only this part from now on and shows the edge that has just been moved. */
    fun cut(to: LongRange) {
        if (closed) return
        val edge = if (to.first != part.first) to.first else to.last
        part = to
        player.pause()
        seek(edge)
    }

    /** Playing from the end of the part starts it again. */
    fun replay() {
        if (closed) return
        if (ms >= part.last || ms < part.first) seek(part.first)
        player.play()
    }

    /** Something in the effects has changed. While the video plays, the next frame shows it by itself. */
    fun redraw() {
        if (!closed && !player.isPlaying) player.setVideoEffects(VideoFrameProcessor.REDRAW)
    }

    fun show(view: TextureView) {
        if (!closed) player.setVideoTextureView(view)
    }

    fun hide(view: TextureView) {
        if (!closed) player.clearVideoTextureView(view)
    }

    fun stop() {
        if (now == null) return
        player.stop()
        player.clearMediaItems()
        now = null
    }

    /** A one-time video is closed before its page. */
    fun close() {
        if (closed) return
        closed = true
        follow?.cancel()
        now = null
        if (made.isInitialized()) player.release()
    }
}

/** The usual player forgets every frame it has shown, and [Cinema.redraw] breaks it for good. */
private class Screens(context: Context) : DefaultRenderersFactory(context) {
    override fun buildVideoRenderers(context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector, enableDecoderFallback: Boolean, eventHandler: Handler, eventListener: VideoRendererEventListener, allowedVideoJoiningTimeMs: Long, out: ArrayList<Renderer>) {
        val usual = MediaCodecVideoRenderer.Builder(context)
            .setCodecAdapterFactory(codecAdapterFactory)
            .setMediaCodecSelector(mediaCodecSelector)
            .setAllowedJoiningTimeMs(allowedVideoJoiningTimeMs)
            .setEnableDecoderFallback(enableDecoderFallback)
            .setEventHandler(eventHandler)
            .setEventListener(eventListener)
            .setMaxDroppedFramesToNotify(MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY)
        out += object : MediaCodecVideoRenderer(usual) {
            // shortcut: media3 keeps this builder to itself, and nothing public keeps shown frames; look again at every update of media3.
            @SuppressLint("RestrictedApi")
            override fun createPlaybackVideoGraphWrapper(context: Context, videoFrameReleaseControl: VideoFrameReleaseControl) =
                PlaybackVideoGraphWrapper.Builder(context, videoFrameReleaseControl).setEnablePlaylistMode(true).setClock(clock).setEnableReplayableCache(true).build()
        }
    }
}

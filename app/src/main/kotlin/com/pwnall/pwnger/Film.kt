@file:androidx.annotation.OptIn(UnstableApi::class)

package com.pwnall.pwnger

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Display
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ConcurrentCamera.SingleCameraConfig
import androidx.camera.core.InitializationException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Mp4Muxer
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uniffi.msgr.Session
import uniffi.msgr.Shape

/** The side of a circle in points. */
const val ROUND = 480

/** Below the two pictures there is a strip: white while the second camera is on, black while it is off. */
const val BAND = 16

/** A frame with both cameras: the main one above, the second one below it, the strip at the bottom. */
const val TALL = 2 * ROUND + BAND

const val LONGEST_FILM = 60_000L
private const val FRAMES = 30

/** The camera may take so long to show its first picture. */
private val BLIND = 10.seconds
private const val RATE = 44_100

/**
 * Compressed picture and sound on their way to the file. Whenever the writer needs more room, it leaves the file whole.
 * shortcut: if the program is killed, the seconds since then are lost (4 at first, up to 12 near the end of a minute); a fragmented file would keep them.
 */
class Reel(session: Session, blob: Long, private val tracks: Int) {
    private class Sample(val track: Int, val data: ByteBuffer, val info: BufferInfo)

    private val muxer = Mp4Muxer.Builder(BlobOutput(session, blob)).setAttemptStreamableOutputEnabled(false).build()
    private var known = 0

    /** The writer has to know every track before the first sample. */
    private val waiting = mutableListOf<Sample>()

    fun track(format: MediaFormat): Int {
        val track = muxer.addTrack(MediaFormatUtil.createFormatFromMediaFormat(format))
        if (++known == tracks) {
            waiting.forEach { muxer.writeSampleData(it.track, it.data, it.info) }
            waiting.clear()
        }
        return track
    }

    fun add(track: Int, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        val sample = BufferInfo(info.presentationTimeUs, info.size, if (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0) C.BUFFER_FLAG_KEY_FRAME else 0)
        if (known == tracks) return muxer.writeSampleData(track, data, sample)
        waiting += Sample(track, ByteBuffer.allocateDirect(info.size).put(data).apply { flip() }, sample)
    }

    fun close() = muxer.close()
}

/** One encoder: hands what it has made over to the reel. */
private class Press(val codec: MediaCodec, private val reel: Reel, handler: Handler, private val broken: () -> Unit, private val feed: ((Int) -> Unit)? = null) : MediaCodec.Callback() {
    val done = CompletableDeferred<Unit>()
    private var track = -1

    init {
        codec.setCallback(this, handler)
    }

    override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) = safely { if (track < 0) track = reel.track(format) }
    override fun onInputBufferAvailable(codec: MediaCodec, index: Int) = safely { feed?.invoke(index) }
    override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) = safely {
        val data = codec.getOutputBuffer(index)
        if (data != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) reel.add(track, data, info)
        codec.releaseOutputBuffer(index, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done.complete(Unit)
    }

    override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) = fail()

    /** The database may have been closed, the codec may have been taken by another program. */
    private inline fun safely(work: () -> Unit) = try {
        work()
    } catch (_: Exception) {
        fail()
    }

    private fun fail() {
        done.complete(Unit)
        broken()
    }
}

/** One of the two cameras: its frames come here as a texture. */
private class Eye(val front: Boolean, size: Size, sensor: Int, seen: (Eye) -> Unit, handler: Handler) {
    val texture = GlUtil.createExternalTexture()
    val frames = SurfaceTexture(texture)
    private val turn = FloatArray(16)

    /** The middle square of the picture as it stands upright. */
    private val square = size.run {
        val short = minOf(width, height).toFloat()
        if (sensor % 180 == 0) short / width to short / height else short / height to short / width
    }

    init {
        frames.setDefaultBufferSize(size.width, size.height)
        frames.setOnFrameAvailableListener({ seen(this) }, handler)
    }

    fun next() = frames.updateTexImage()

    /** From a point of the square on the screen to a point of the texture. */
    fun way(quarters: Int, flip: Boolean): FloatArray {
        frames.getTransformMatrix(turn)
        val way = FloatArray(16)
        Matrix.setIdentityM(way, 0)
        Matrix.translateM(way, 0, 0.5f, 0.5f, 0f)
        Matrix.scaleM(way, 0, square.first, square.second, 1f)
        // The camera knows how the phone is made but not how it is held.
        Matrix.rotateM(way, 0, -90f * quarters, 0f, 0f, 1f)
        if (flip) Matrix.scaleM(way, 0, -1f, 1f, 1f)
        Matrix.translateM(way, 0, -0.5f, -0.5f, 0f)
        return FloatArray(16).also { Matrix.multiplyMM(it, 0, turn, 0, way, 0) }
    }

    fun close() {
        frames.release()
        GlUtil.deleteTexture(texture)
    }
}

private const val VERTEX = """
attribute vec4 aAt;
uniform mat4 uWay;
varying vec2 vAt;
void main() {
  gl_Position = aAt;
  vAt = (uWay * vec4(aAt.xy * 0.5 + 0.5, 0.0, 1.0)).xy;
}"""

private const val FRAGMENT = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
uniform samplerExternalOES uEye;
varying vec2 vAt;
void main() { gl_FragColor = texture2D(uEye, vAt); }"""

/** Everything that draws. Lives in its own thread. */
private class Easel {
    private val display: EGLDisplay = GlUtil.getDefaultEglDisplay()
    private val context: EGLContext = GlUtil.createEglContext(display)
    private val rest: EGLSurface = GlUtil.createFocusedPlaceholderEglSurface(context, display)
    private val program = GlProgram(VERTEX, FRAGMENT).apply { setBufferAttribute("aAt", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE) }

    fun canvas(surface: Surface): EGLSurface = GlUtil.createEglSurface(display, surface, C.COLOR_TRANSFER_SDR, false).also {
        try {
            GlUtil.focusEglSurface(display, context, it, 1, 1)
        } catch (e: GlUtil.GlException) {
            GlUtil.destroyEglSurface(display, it)
            throw e
        }
        // A slow screen must not hold back the recording.
        EGL14.eglSwapInterval(display, 0)
    }

    fun drop(canvas: EGLSurface) = try {
        GlUtil.focusEglSurface(display, context, rest, 1, 1)
    } finally {
        GlUtil.destroyEglSurface(display, canvas)
    }

    fun paint(canvas: EGLSurface, width: Int, height: Int, ns: Long? = null, work: () -> Unit) {
        GlUtil.focusEglSurface(display, context, canvas, width, height)
        GlUtil.clearFocusedBuffers()
        work()
        ns?.let { EGLExt.eglPresentationTimeANDROID(display, canvas, it) }
        EGL14.eglSwapBuffers(display, canvas)
        GlUtil.checkGlError()
    }

    fun draw(eye: Eye, way: FloatArray, bottom: Int, side: Int) {
        GLES20.glViewport(0, bottom, side, side)
        program.use()
        program.setFloatsUniform("uWay", way)
        program.setSamplerTexIdUniform("uEye", eye.texture, 0)
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    fun strip(on: Boolean) {
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
        GLES20.glScissor(0, 0, ROUND, BAND)
        val shade = if (on) 1f else 0f
        GLES20.glClearColor(shade, shade, shade, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
    }

    fun close() {
        program.delete()
        GlUtil.destroyEglSurface(display, rest)
        GlUtil.destroyEglContext(display, context)
    }
}

/** Records a circle. Frames go from the cameras straight to the encoder and from there to the database. */
class Filmer(private val context: Context, session: Session, chat: Long, private val owner: LifecycleOwner) : Take(session, chat) {
    /** Which camera is the main one. */
    var front by mutableStateOf(true)
        private set

    /** Both cameras at once. */
    var both by mutableStateOf(false)
        private set

    /** There is another camera to change to. */
    var flips by mutableStateOf(false)
        private set

    /** This phone can do that. */
    var paired by mutableStateOf(false)
        private set

    /** The second camera is somewhere in the recording. */
    @Volatile var used = false
        private set

    /** Where it is recorded. */
    var blob = -1L
        private set

    private val painter = HandlerThread("film").apply { start() }
    private val brush = Handler(painter.looper)
    private val screen: Display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

    // Only the painting thread touches these.
    private var easel: Easel? = null
    private val eyes = mutableMapOf<Boolean, Eye>()
    private class Canvas(val surface: Surface, val side: Int, var gl: EGLSurface? = null)
    private val shown = mutableMapOf<Boolean, Canvas>()
    private var film: EGLSurface? = null

    @Volatile private var main = true
    @Volatile private var second = false

    /** When the first frame was taken: the beginning of time for the picture and the sound. */
    @Volatile private var began = 0L

    fun flip() {
        front = !front
        main = front
    }

    fun pair() {
        both = !both
        second = both
    }

    /** Where to show a camera: the main one or the second one. `null` — nowhere any more. */
    fun show(main: Boolean, surface: Surface?, side: Int = 0) {
        val gone = CountDownLatch(1)
        val posted = brush.post {
            guard {
                shown.remove(main)?.gl?.let { easel?.drop(it) }
                if (surface != null) shown[main] = Canvas(surface, side)
            }
            gone.countDown()
        }
        // The system destroys the surface right after this call.
        if (surface == null && posted) gone.await(200, TimeUnit.MILLISECONDS)
    }

    /** A failure in the painting thread ends the recording, not the program. */
    private inline fun guard(work: () -> Unit) = try {
        work()
    } catch (_: Exception) {
        stop()
    }

    private fun saw(eye: Eye) = guard {
        val now = System.nanoTime()
        // A frame that was on its way when the camera was closed.
        if (eyes[eye.front] !== eye) return@guard
        eye.next()
        val easel = easel ?: return@guard
        val first = eye.front == main
        val turned = screen.rotation
        shown[first]?.takeIf { first || second }?.let { to ->
            val gl = to.gl ?: easel.canvas(to.surface).also { to.gl = it }
            easel.paint(gl, to.side, to.side) { easel.draw(eye, eye.way(turned, false), 0, to.side) }
        }
        val film = film ?: return@guard
        if (!first || !on) return@guard
        if (began == 0L) began = now
        val tall = paired
        easel.paint(film, ROUND, if (tall) TALL else ROUND, now - began) {
            // On the screen the front camera is a mirror; the other person must see us as we are.
            easel.draw(eye, eye.way(turned, eye.front), if (tall) ROUND + BAND else 0, ROUND)
            val other = eyes[!eye.front]?.takeIf { second }
            if (other != null) {
                used = true
                easel.draw(other, other.way(turned, other.front), BAND, ROUND)
            }
            if (tall) easel.strip(other != null)
        }
    }

    private fun give(request: SurfaceRequest, front: Boolean, sensor: Int) {
        val posted = brush.post {
            guard {
                if (easel == null) return@guard request.willNotProvideSurface().let {}
                eyes.remove(front)?.close()
                val eye = Eye(front, request.resolution, sensor, ::saw, brush)
                eyes[front] = eye
                val surface = Surface(eye.frames)
                request.provideSurface(surface, { if (!brush.post(it)) it.run() }) {
                    surface.release()
                    // Called from another thread, it comes after the end: the brush closes them all by itself.
                    if (brush.looper.isCurrentThread && eyes[front] === eye) {
                        eyes.remove(front)
                        eye.close()
                    }
                }
            }
        }
        if (!posted) request.willNotProvideSurface()
    }

    private suspend fun look(cameras: ProcessCameraProvider) = snapshotFlow { if (both) null else front }.collectLatest { only ->
        val size = ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
        try {
            val uses = listOf(true, false).filter { only == null || it == only }.associateWith { front ->
                val sensor = cameras.getCameraInfo(side(front)).sensorRotationDegrees
                Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(size).build()).build()
                    .apply { setSurfaceProvider { give(it, front, sensor) } }
            }
            if (only != null) cameras.bindToLifecycle(owner, side(only), uses.getValue(only))
            else cameras.bindToLifecycle(uses.map { (front, use) -> SingleCameraConfig(side(front), UseCaseGroup.Builder().addUseCase(use).build(), owner) })
            awaitCancellation()
        } catch (_: IllegalArgumentException) {
            apart(only)
        } catch (_: UnsupportedOperationException) {
            apart(only)
        } finally {
            // Two cameras cannot be let go one by one. Nobody else uses a camera meanwhile.
            cameras.unbindAll()
        }
    }

    /** There is no such camera, or the two do not work together. */
    private fun apart(only: Boolean?) = if (only == null) pair() else stop()

    private fun side(front: Boolean) = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA

    @SuppressLint("MissingPermission") // The record button asks for it.
    override suspend fun run(): Boolean {
        val writer = HandlerThread("reel").apply { start() }
        val ear = HandlerThread("ear").apply { start() }
        val ink = Handler(writer.looper)
        val presses = mutableListOf<Press>()
        var mic: AudioRecord? = null
        var watch: AudioManager.AudioRecordingCallback? = null
        var reel: Reel? = null
        var input: Surface? = null
        try {
            val cameras = ProcessCameraProvider.awaitInstance(context)
            val sides = listOf(true, false).filter { cameras.hasCamera(side(it)) }
            if (sides.isEmpty()) return false
            if (true !in sides) flip()
            flips = sides.size > 1
            val two = cameras.availableConcurrentCameraInfos.any { pair -> pair.map { it.lensFacing }.containsAll(listOf(CameraSelector.LENS_FACING_FRONT, CameraSelector.LENS_FACING_BACK)) }
            withContext(Dispatchers.IO) {
                val new = session.newFile()
                session.attach(chat, new, Shape.Circle(0))
                blob = new
            }
            begun()
            val to = Reel(session, blob, 2).also { reel = it }
            fun encoder(two: Boolean): MediaCodec {
                val new = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                val press = Press(new, to, ink, ::fail)
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, ROUND, if (two) TALL else ROUND).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    // Two pictures are compressed once more when they are put together.
                    setInteger(MediaFormat.KEY_BIT_RATE, if (two) 4_000_000 else CIRCLE_RATE)
                    setInteger(MediaFormat.KEY_FRAME_RATE, FRAMES)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }
                try {
                    new.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                } catch (e: RuntimeException) {
                    new.release()
                    throw e
                }
                presses += press
                return new
            }
            val picture = try {
                // The button for both appears only now: until then nobody knows whether the phone can put two pictures together.
                encoder(two).also { paired = two }
            } catch (e: RuntimeException) {
                if (!two) throw e
                encoder(false)
            }
            val canvas = picture.createInputSurface().also { input = it }
            val listening = AudioRecord(MediaRecorder.AudioSource.CAMCORDER, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, RATE).also { mic = it }
            val sound = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            presses += Press(sound, to, ink, ::fail, feed(sound, listening, Handler(ear.looper)))
            sound.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            brush.post {
                guard {
                    // First the easel: if the canvas fails, it still has to be put away.
                    val new = Easel().also { easel = it }
                    film = new.canvas(canvas)
                }
            }
            watch = listening.onSilenced(::stop)
            listening.startRecording()
            picture.start()
            sound.start()
            coroutineScope {
                val looking = launch { look(cameras) }
                val asked = TimeSource.Monotonic.markNow()
                while (on) {
                    delay(33)
                    if (began != 0L) ms = (System.nanoTime() - began) / 1_000_000
                    // The camera is there and shows nothing: without a picture nothing else would end it.
                    else if (asked.elapsedNow() > BLIND) stop()
                    if (ms >= LONGEST_FILM) {
                        full = true
                        stop()
                    }
                }
                looking.cancel()
            }
            // After the frame that is being drawn now.
            if (began != 0L) brush.post { quietly { picture.signalEndOfInputStream() } }
            // The sound ends by itself: its thread sees that we have stopped.
            if (began != 0L) withTimeoutOrNull(3_000) { presses.forEach { it.done.await() } } ?: run { broken = true }
        } catch (_: InitializationException) {
        } catch (_: IllegalArgumentException) {
            // The encoder does not know such a size.
        } catch (_: IllegalStateException) {
            // The camera, the microphone or the encoder is taken.
        } catch (_: IOException) {
        } finally {
            stop()
            watch?.let { mic?.unregisterAudioRecordingCallback(it) }
            close(presses, mic, listOf(ear, writer), reel, input)
        }
        return blob >= 0 && ms > 0
    }

    /** The encoder or the database has given up. */
    private fun fail() {
        broken = true
        stop()
    }

    /** Fills the buffers of the encoder with sound. Reading waits for the microphone, so it has a thread of its own. */
    private fun feed(sound: MediaCodec, mic: AudioRecord, ear: Handler): (Int) -> Unit {
        var heard = 0L
        var late = 0L
        var ended = false
        return { index ->
            // Several buffers may wait in the queue: only the first one after the stop is the last one.
            ear.post {
                if (!ended) try {
                    val buffer = sound.getInputBuffer(index)!!
                    val part = minOf(buffer.capacity(), 2 * RATE / 20)
                    var got = 0
                    do {
                        buffer.clear()
                        got = mic.read(buffer, part)
                        // Before the first frame there is nothing to put the sound to.
                    } while (began == 0L && on && got > 0)
                    if (heard == 0L) late = ((System.nanoTime() - began) / 1000 - got * 500_000L / RATE).coerceAtLeast(0)
                    val end = !on || got <= 0
                    ended = end
                    // The microphone is gone: a picture without sound is not what was meant.
                    if (got <= 0) stop()
                    sound.queueInputBuffer(index, 0, got.coerceAtLeast(0), late + heard * 1_000_000 / RATE, if (end) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    heard += got.coerceAtLeast(0) / 2
                } catch (_: IllegalStateException) {
                    stop()
                }
            }
        }
    }

    private suspend fun close(presses: List<Press>, mic: AudioRecord?, threads: List<HandlerThread>, reel: Reel?, input: Surface?) = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
        // The threads first, however slow the database is: they still hold buffers of the codecs and write into the file.
        quietly { mic?.stop() }
        threads.forEach {
            it.quitSafely()
            it.join()
        }
        mic?.release()
        presses.forEach { quietly { it.codec.stop() }; it.codec.release() }
        try {
            reel?.close()
        } catch (_: Exception) {
            broken = true
        }
        brush.post {
            shown.values.forEach { canvas -> canvas.gl?.let { quietly { easel?.drop(it) } } }
            shown.clear()
            film?.let { quietly { easel?.drop(it) } }
            eyes.values.forEach { it.close() }
            eyes.clear()
            quietly { easel?.close() }
            easel = null
            input?.release()
        }
        painter.quitSafely()
    }
}

/** What a circle weighs: about eight megabytes a minute together with the sound. */
const val CIRCLE_RATE = 1_000_000

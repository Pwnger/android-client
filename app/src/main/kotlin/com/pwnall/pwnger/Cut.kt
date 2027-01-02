@file:androidx.annotation.OptIn(UnstableApi::class)

package com.pwnall.pwnger

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES20
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.Clock
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.Mp4OrientationData
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.muxer.Mp4Muxer
import androidx.media3.muxer.Muxer
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uniffi.msgr.Session
import uniffi.msgr.storyRoom

/**
 * The round window with the second camera: its middle and radius as parts of the frame, y goes down.
 * The preview and the finished video are drawn by the same program, so the person sends what they saw.
 */
class Inset : GlEffect {
    var at by mutableStateOf(Offset(0.73f, 0.73f))
        private set
    var half by mutableFloatStateOf(0.16f)
        private set

    /** The window never leaves the circle: what is outside is not seen. */
    fun move(by: Offset, zoom: Float = 1f) {
        half = (half * zoom).coerceIn(0.08f, 0.4f)
        val middle = Offset(0.5f, 0.5f)
        val way = at + by - middle
        val most = 0.5f - half
        at = middle + if (way.getDistance() > most) way * (most / way.getDistance()) else way
    }

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Pair(this)
}

private const val WHOLE = """
attribute vec4 aAt;
varying vec2 vAt;
void main() {
  gl_Position = aAt;
  vAt = aAt.xy * 0.5 + 0.5;
}"""

/** Heights are parts of the double frame: see [TALL]. */
private const val BOTH = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform sampler2D uBoth;
uniform vec3 uBox;
uniform vec3 uCut;
varying vec2 vAt;
void main() {
  float far = distance(vAt, uBox.xy);
  float on = step(0.5, texture2D(uBoth, vec2(0.5, uCut.x * 0.5)).g);
  vec4 main = texture2D(uBoth, vec2(vAt.x, uCut.y + clamp(vAt.y, 0.003, 0.997) * uCut.z));
  vec2 at = clamp((vAt - uBox.xy) / (2.0 * uBox.z) + 0.5, 0.003, 0.997);
  vec4 small = texture2D(uBoth, vec2(at.x, uCut.x + at.y * uCut.z));
  small = mix(small, vec4(1.0), smoothstep(uBox.z - 0.012, uBox.z - 0.008, far));
  gl_FragColor = mix(main, small, on * (1.0 - smoothstep(uBox.z - 0.004, uBox.z, far)));
}"""

private class Pair(private val inset: Inset) : BaseGlShaderProgram(false, 1) {
    private val program = GlProgram(WHOLE, BOTH).apply { setBufferAttribute("aAt", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE) }

    override fun configure(inputWidth: Int, inputHeight: Int) = Size(inputWidth, inputWidth)

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) = try {
        program.use()
        program.setSamplerTexIdUniform("uBoth", inputTexId, 0)
        program.setFloatsUniform("uBox", floatArrayOf(inset.at.x, 1 - inset.at.y, inset.half))
        program.setFloatsUniform("uCut", floatArrayOf(BAND / TALL.toFloat(), (ROUND + BAND) / TALL.toFloat(), ROUND / TALL.toFloat()))
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e, presentationTimeUs)
    }

    override fun release() {
        super.release()
        program.delete()
    }
}

/** What is known about a video before it is opened. */
class Clip(val width: Int, val height: Int, val ms: Long, val rate: Int) {
    /** Both cameras are in one frame. */
    val tall get() = height == TALL && width == ROUND
}

/** Reads the sizes of a video, already turned the way it is shown. */
fun clip(open: (MediaMetadataRetriever) -> Unit): Clip = MediaMetadataRetriever().use { about ->
    try {
        open(about)
    } catch (e: RuntimeException) {
        throw IOException(e)
    }
    fun number(key: Int) = about.extractMetadata(key)?.toLongOrNull() ?: 0
    val (width, height) = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt() to number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
    if (width <= 0 || height <= 0) throw IOException("no picture")
    val ms = number(MediaMetadataRetriever.METADATA_KEY_DURATION)
    val rate = number(MediaMetadataRetriever.METADATA_KEY_BITRATE).toInt()
    if (number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 == 0L) Clip(width, height, ms, rate) else Clip(height, width, ms, rate)
}

private const val SOUND_RATE = 64_000

/** How strongly to compress a chosen video. */
enum class Quality(val short: Int, private val most: Int) {
    Low(360, 600_000), Medium(480, 1_200_000), Good(720, 2_500_000), Best(1080, 5_000_000);

    /** A video that is already smaller must not grow. */
    fun rate(clip: Clip) = if (clip.rate > 0) minOf(most, clip.rate) else most

    /** About as many bytes come out. */
    fun size(clip: Clip) = (rate(clip) + SOUND_RATE) / 8L * clip.ms / 1000
}

/** A story lies in a small mailbox and is watched over Tor: about 5 MB a minute. */
const val STORY_RATE = 600_000

/** The longest one; the core forgives a second more. */
private const val STORY_MS = 60_000L

/** What is longer than one story goes as several. A damaged video may say that it lasts for ages: this is asked before [slices]. */
fun stories(ms: Long): Int {
    // Less than half a second is not worth a story of its own.
    return ((ms - SHORTEST_MS - 1) / STORY_MS + 1).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
}

fun slices(ms: Long): List<LongRange> {
    val count = stories(ms)
    return List(count) { it * STORY_MS..if (it == count - 1) ms else (it + 1) * STORY_MS }
}

fun storyRate(clip: Clip) = minOf(STORY_RATE, Quality.Medium.rate(clip))

/** About as many bytes come out. */
fun storySize(clip: Clip) = (storyRate(clip) + SOUND_RATE) / 8L * clip.ms / 1000

/** Writes into the database and leaves out where and when the video was made. */
private class Clean(private val inner: Muxer) : Muxer by inner {
    override fun addTrack(format: androidx.media3.common.Format): Int = inner.addTrack(format).also {
        if (MimeTypes.isVideo(format.sampleMimeType)) inner.addMetadataEntry(Mp4OrientationData(format.rotationDegrees))
    }

    override fun addMetadataEntry(metadataEntry: Metadata.Entry) {}
}

private class Into(private val session: Session, private val blob: Long) : Muxer.Factory {
    override fun create(path: String): Muxer = Clean(Mp4Muxer.Builder(BlobOutput(session, blob)).setAttemptStreamableOutputEnabled(false).build())
    override fun getSupportedSampleMimeTypes(trackType: Int): ImmutableList<String> = when (trackType) {
        // Every phone can show these two.
        C.TRACK_TYPE_VIDEO -> ImmutableList.of(MimeTypes.VIDEO_H264)
        C.TRACK_TYPE_AUDIO -> ImmutableList.of(MimeTypes.AUDIO_AAC)
        else -> ImmutableList.of()
    }

    override fun supportsWritingNegativeTimestampsInEditList() = true
}

/** A new video in the database, compressed to `rate` bits a second. */
class Made(val blob: Long, val clip: Clip, val rate: Int)

/** A story does not hold so much. */
internal class Heavy(val size: Long) : IOException()

/** With less nothing would be seen in a video. */
private const val LEAST_RATE = 100_000

/** The rate for one more try when the video came out with [size] bytes and may have [most]. */
internal fun lighter(rate: Int, size: Long, most: Long) = (rate * 0.8 * most / size).toInt().coerceAtLeast(LEAST_RATE)

/**
 * Encoders take the rate for advice, some of them give twice as much. What has more than [most] bytes is made anew.
 * An encoder that does not listen at all gets no more than three tries: each may take minutes.
 */
internal suspend fun <T> fitting(rate: Int, most: Long, work: suspend (Int) -> T): T {
    var now = rate
    while (true) try {
        return work(now)
    } catch (e: Heavy) {
        if (now <= LEAST_RATE) throw e
        now = if (now == rate) lighter(now, e.size, most) else LEAST_RATE
    }
}

/** Makes a new video out of `from`: a part of it, with effects, compressed to `rate` bits a second and to `most` bytes. */
suspend fun remake(context: Context, session: Session, from: Uri, part: LongRange?, effects: List<Effect>, rate: Int, most: Long = Long.MAX_VALUE, progress: (Float) -> Unit): Made =
    fitting(rate, most) { now -> anyDecoder { decoders -> remake(context, session, from, part, effects, now, most, decoders, progress) } }

/**
 * The chip that decodes video gives up on some of them; the decoder of the system itself is slower, but does not.
 * What the library calls such a failure differs, so only trouble with files is known not to need a second try.
 */
suspend fun <T> anyDecoder(work: suspend (MediaCodecSelector) -> T): T = try {
    work(MediaCodecSelector.DEFAULT)
} catch (e: IOException) {
    val code = (e.cause as? ExportException)?.errorCode ?: throw e
    if (code in ExportException.ERROR_CODE_IO_UNSPECIFIED..<ExportException.ERROR_CODE_DECODER_INIT_FAILED || code >= ExportException.ERROR_CODE_MUXING_FAILED) throw e
    work(MediaCodecSelector.PREFER_SOFTWARE)
}

private suspend fun remake(context: Context, session: Session, from: Uri, part: LongRange?, effects: List<Effect>, rate: Int, most: Long, decoders: MediaCodecSelector, progress: (Float) -> Unit): Made {
    // Cancelled at the very end, the answer of the work would be thrown away and the file would stay.
    var new: Long? = null
    try {
        val blob = withContext(Dispatchers.IO) { session.newFile().also { new = it } }
        withContext(Dispatchers.Main) { evenly { mode -> export(context, session, from, blob, part, effects, rate, mode, decoders, progress) } }
        return withContext(Dispatchers.IO) {
            val file = BlobMedia(session, blob)
            if (file.size > most) throw Heavy(file.size)
            Made(blob, clip { it.setDataSource(file) }, rate)
        }
    } catch (e: Throwable) {
        withContext(NonCancellable + Dispatchers.IO) { quietly { new?.let(session::dropFile) } }
        throw if (e is ExportException) IOException(e) else e
    }
}

/**
 * Since Android 12 the system raises a variable rate to what it takes for a picture without flaws: to 1.2 Mbit/s for 480p,
 * twice as much as a story may have. A constant one it leaves alone, but not every encoder has it for every size.
 */
suspend fun <T> evenly(work: suspend (Int) -> T): T = try {
    work(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
} catch (e: ExportException) {
    if (e.errorCode != ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED) throw e
    work(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
}

private suspend fun export(context: Context, session: Session, from: Uri, blob: Long, part: LongRange?, effects: List<Effect>, rate: Int, mode: Int, decoders: MediaCodecSelector, progress: (Float) -> Unit) {
    val done = CompletableDeferred<Unit>()
    val sources = DefaultMediaSourceFactory(Sources(session, DefaultDataSource.Factory(context)))
    val encoders = DefaultEncoderFactory.Builder(context)
        .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(rate).setBitrateMode(mode).build())
        .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(SOUND_RATE).build())
        .build()
    val transformer = Transformer.Builder(context)
        .setMuxerFactory(Into(session, blob))
        .setEncoderFactory(encoders)
        .setAssetLoaderFactory(DefaultAssetLoaderFactory(context, DefaultDecoderFactory.Builder(context).setMediaCodecSelector(decoders).build(), Clock.DEFAULT, sources, DataSourceBitmapLoader.Builder(context).build()))
        .setVideoMimeType(MimeTypes.VIDEO_H264)
        .setAudioMimeType(MimeTypes.AUDIO_AAC)
        // By default ten seconds without a frame are the end: a weak phone that is busy with something else takes longer.
        .setMaxDelayBetweenMuxerSamplesMs(60_000)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, result: ExportResult) {
                done.complete(Unit)
            }

            override fun onError(composition: Composition, result: ExportResult, e: ExportException) {
                done.completeExceptionally(e)
            }
        })
        .build()
    val item = MediaItem.Builder().setUri(from)
    if (part != null) item.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(part.first).setEndPositionMs(part.last).build())
    val edited = EditedMediaItem.Builder(item.build()).setEffects(Effects(emptyList(), effects)).build()
    val whole = Composition.Builder(EditedMediaItemSequence.withAudioAndVideoFrom(listOf(edited)))
        .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build()
    try {
        // The path is only a word here: the writer above knows where to write.
        transformer.start(whole, context.cacheDir.path)
        val holder = ProgressHolder()
        while (!done.isCompleted) {
            if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress(holder.progress / 100f)
            delay(100)
        }
        done.await()
    } finally {
        if (!done.isCompleted) transformer.cancel()
    }
}

/** Shrinks a chosen video, but never stretches it. */
fun shrink(clip: Clip, quality: Quality): List<Effect> =
    if (minOf(clip.width, clip.height) > quality.short) listOf(Presentation.createForShortSide(quality.short)) else emptyList()

/**
 * What goes to the other side instead of a recorded circle: a part of it, or both cameras in one picture.
 * `null` — it can go as it is.
 */
suspend fun finish(context: Context, session: Session, blob: Long, clip: Clip, part: LongRange?, inset: Inset, story: Boolean, progress: (Float) -> Unit): Made? =
    if (clip.tall || part != null || story) remake(context, session, blobUri(blob), part, if (clip.tall) listOf(inset) else emptyList(), if (story) STORY_RATE else CIRCLE_RATE, if (story) storyRoom() else Long.MAX_VALUE, progress)
    else null

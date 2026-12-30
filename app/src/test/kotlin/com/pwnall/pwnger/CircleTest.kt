package com.pwnall.pwnger

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.compose.ui.geometry.Offset
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.transformer.ExportException
import com.pwnall.pwnger.ui.Page
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowCameraCharacteristics
import org.robolectric.shadows.ShadowCameraManager
import org.robolectric.shadows.ShadowMediaCodec
import org.robolectric.shadows.ShadowNativeSurface
import org.robolectric.shadows.StreamConfigurationMapBuilder
import org.robolectric.util.ReflectionHelpers.ClassParameter
import uniffi.msgr.Content

/** Knows the variables of our program, so that a forgotten one is noticed the way a phone notices it. */
@Implements(GLES20::class)
class Glass {
    @Suppress("unused", "UNUSED_PARAMETER")
    companion object {
        private val inputs = listOf("aAt" to GLES20.GL_FLOAT_VEC4)
        private val uniforms = listOf("uWay" to GLES20.GL_FLOAT_MAT4, "uEye" to GLES11Ext.GL_SAMPLER_EXTERNAL_OES)

        /** How many times something was drawn. */
        @Volatile var drawn = 0

        @JvmStatic
        @Implementation
        fun glCreateShader(type: Int) = 1

        @JvmStatic
        @Implementation
        fun glCreateProgram() = 1

        @JvmStatic
        @Implementation
        fun glGetShaderiv(shader: Int, what: Int, out: IntArray, at: Int) {
            out[at] = GLES20.GL_TRUE
        }

        @JvmStatic
        @Implementation
        fun glGenTextures(n: Int, out: IntArray, at: Int) = out.fill(7, at, at + n)

        @JvmStatic
        @Implementation
        fun glGetProgramiv(program: Int, what: Int, out: IntArray, at: Int) {
            out[at] = when (what) {
                GLES20.GL_ACTIVE_ATTRIBUTES -> inputs.size
                GLES20.GL_ACTIVE_UNIFORMS -> uniforms.size
                GLES20.GL_ACTIVE_ATTRIBUTE_MAX_LENGTH, GLES20.GL_ACTIVE_UNIFORM_MAX_LENGTH -> 16
                else -> GLES20.GL_TRUE
            }
        }

        private fun tell(what: Pair<String, Int>, length: IntArray, a: Int, type: IntArray, b: Int, name: ByteArray, c: Int) {
            what.first.toByteArray().copyInto(name, c)
            length[a] = what.first.length
            type[b] = what.second
        }

        @JvmStatic
        @Implementation
        fun glGetActiveAttrib(program: Int, i: Int, most: Int, length: IntArray, a: Int, size: IntArray, s: Int, type: IntArray, b: Int, name: ByteArray, c: Int) =
            tell(inputs[i], length, a, type, b, name, c)

        @JvmStatic
        @Implementation
        fun glGetActiveUniform(program: Int, i: Int, most: Int, length: IntArray, a: Int, size: IntArray, s: Int, type: IntArray, b: Int, name: ByteArray, c: Int) =
            tell(uniforms[i], length, a, type, b, name, c)

        @JvmStatic
        @Implementation
        fun glDrawArrays(mode: Int, first: Int, count: Int) {
            drawn++
        }
    }
}

/** The picture goes into the encoder through a surface. */
@Implements(MediaCodec::class)
class Coder : ShadowMediaCodec() {
    @RealObject lateinit var real: MediaCodec

    @Implementation
    fun createInputSurface() = Surface(SurfaceTexture(0))

    @Implementation
    fun signalEndOfInputStream() = real.queueInputBuffer(0, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
}

/** Lets the test say that a frame has come. */
@Implements(SurfaceTexture::class)
class Frames {
    private var told: (() -> Unit)? = null

    @Implementation
    fun setOnFrameAvailableListener(listener: SurfaceTexture.OnFrameAvailableListener?, handler: Handler?) {
        told = listener?.let { { handler!!.post { it.onFrameAvailable(null) } } }
        if (told != null) all += this
    }

    companion object {
        val all = java.util.concurrent.CopyOnWriteArrayList<Frames>()
        fun next() = all.forEach { it.told?.invoke() }
    }
}

/** A phone whose two cameras work together. */
@Implements(CameraManager::class)
class Cameras : ShadowCameraManager() {
    @Implementation
    fun getConcurrentCameraIds() = setOf(setOf("0", "1"))
}

/** Without a graphics chip nothing can be drawn on a texture, and the camera would refuse such a surface. */
@Implements(Surface::class)
class Canvas : ShadowNativeSurface() {
    @RealObject lateinit var real: Surface
    private var made = false

    @Implementation
    @Suppress("FunctionName")
    fun __constructor__(from: SurfaceTexture) {
        Shadow.invokeConstructor(Surface::class.java, real, ClassParameter.from(SurfaceTexture::class.java, from))
        made = true
    }

    @Implementation
    fun isValid(): Boolean = made || Shadow.directlyOn(real, Surface::class.java, "isValid")
}

/** Two cameras that work together. */
fun Stage.cameras() {
    Frames.all.clear()
    shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_CONCURRENT, true)
    val places = shadowOf(app.getSystemService(CameraManager::class.java))
    for ((id, side) in listOf("0" to CameraMetadata.LENS_FACING_BACK, "1" to CameraMetadata.LENS_FACING_FRONT)) {
        val about = ShadowCameraCharacteristics.newCameraCharacteristics()
        val sizes = StreamConfigurationMapBuilder.newBuilder()
        // 0x21 is how the camera itself calls JPEG.
        for (size in listOf(Size(1920, 1080), Size(1280, 720), Size(640, 480))) {
            sizes.addOutputSize(size)
            for (format in listOf(0x21, ImageFormat.YUV_420_888, ImageFormat.PRIVATE)) sizes.addOutputSize(format, size)
        }
        Shadow.extract<ShadowCameraCharacteristics>(about).run {
            set(CameraCharacteristics.LENS_FACING, side)
            set(CameraCharacteristics.SENSOR_ORIENTATION, if (side == CameraMetadata.LENS_FACING_BACK) 90 else 270)
            set(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL, CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL)
            set(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE, Rect(0, 0, 1920, 1080))
            set(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES, intArrayOf(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE))
            set(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES, arrayOf(Range(30, 30)))
            set(CameraCharacteristics.FLASH_INFO_AVAILABLE, side == CameraMetadata.LENS_FACING_BACK)
            set(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP, sizes.build())
        }
        places.addCamera(id, about)
    }
}

/** Video circles with a camera, an encoder and a graphics chip that are not real. */
@Config(shadows = [Glass::class, Coder::class, Frames::class, Canvas::class, Cameras::class])
class CircleTest : Stage() {
    @Before
    fun lens() = cameras()

    /** How long the box of an MP4 file at this place is. */
    private fun size(file: ByteArray, at: Int) = ByteBuffer.wrap(file, at, 16).run { int.takeIf { it != 1 } ?: getLong(at + 8).toInt() }

    @Test
    fun `video circle records while the finger is on the button`() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        enter()
        val (friend, me) = meet("Борис")
        film("MediaDataSource", ROUND, ROUND, 3_000)
        Mic()
        tap(MIC)
        see("записать кружок")
        press("Перейти к голосовым")
        val take = until("filming") { core.studio.take as? Filmer }
        until("camera") { Frames.all.isNotEmpty().takeIf { it } }
        until("one second filmed") { Frames.next(); take.ms.takeIf { it > 1_000 } }
        assertTrue(take.front && take.flips)
        shot("circle")
        release()
        val got = friend.hears(me) { (it.content as? Content.Circle)?.ready == true }.content as Content.Circle
        assertEquals(3_000L, got.ms)
        // The file is whole, and none of the room the writer had reserved is sent.
        val file = friend.readFile(got.blob, 0, Int.MAX_VALUE)
        val boxes = generateSequence(0) { at -> (at + size(file, at)).takeIf { it < file.size } }.map { String(file, it + 4, 4) }.toList()
        assertEquals(listOf("ftyp", "mdat", "moov"), boxes)
        until("filming closed") { (core.studio.take == null).takeIf { it } }

        // Locked, changed the camera, watched and changed our mind.
        Frames.all.clear()
        press("Перейти к голосовым")
        slide(Offset(0f, -400f))
        release()
        val second = until("filming") { core.studio.take as? Filmer }
        see("Остановить")
        val drawn = Glass.drawn
        second.show(true, Surface(SurfaceTexture(0)), 300)
        until("frames coming") { Frames.next(); second.ms.takeIf { it > 600 } }
        assertTrue(Glass.drawn > drawn)
        tap("Другая камера")
        assertFalse(second.front)
        until("second camera") { Frames.all.size.takeIf { it > 1 } }
        second.show(true, null)
        tap("Остановить")
        see("Обрезать начало и конец")
        shot("circle-kept")
        tap("Отменить запись")
        see("Сообщение")
        assertEquals(1, core.session.value!!.messages(core.talks.value!!.single().id, 50).size)
    }

    @Test
    fun `two cameras at once and back to one`() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        enter()
        meet("Борис")
        film("MediaDataSource", ROUND, TALL, 3_000)
        Mic()
        tap(MIC)
        press("Перейти к голосовым")
        slide(Offset(0f, -400f))
        release()
        val take = until("filming") { core.studio.take as? Filmer }
        until("camera") { Frames.all.isNotEmpty().takeIf { it } }
        tap("Обе камеры сразу")
        until("second camera") { Frames.all.size.takeIf { it >= 3 } }
        assertTrue(take.both)
        until("frames coming") { Frames.next(); take.ms.takeIf { it > 600 } }
        tap("Одна камера")
        until("one again") { Frames.all.size.takeIf { it >= 4 } }
        until("frames keep coming") { Frames.next(); take.ms.takeIf { it > 1_200 } }
        assertTrue(take.on && !take.both && take.used)
        tap("Остановить")
        // The recording has survived all of this and waits for the place of the second window.
        see("Второе окно можно двигать")
    }

    @Test
    fun `video circle for a story is watched first`() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        enter()
        film("MediaDataSource", ROUND, ROUND, 3_000)
        Mic()
        core.go(Page.Shoot)
        see("Перед публикацией вы его увидите")
        tap("Снять")
        val take = until("filming") { core.studio.take as? Filmer }
        until("camera") { Frames.all.isNotEmpty().takeIf { it } }
        until("one second filmed") { Frames.next(); take.ms.takeIf { it > 1_000 } }
        // Left in the middle: it waits like the draft of a chat.
        back()
        until("filming closed") { (core.studio.take == null).takeIf { it } }
        assertTrue(core.session.value!!.unsent(OURS).waiting)
        core.go(Page.Shoot)
        see("Обрезать начало и конец")
        see("Опубликовать")
        shot("story-circle")
        tap("Отменить запись")
        until("thrown away") { (!core.session.value!!.unsent(OURS).waiting).takeIf { it } }
        see("Снять")
    }

    @Test
    fun `flash for a photo`() {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        for (one in listOf(PackageManager.FEATURE_CAMERA, PackageManager.FEATURE_CAMERA_FRONT)) shadowOf(app.packageManager).setSystemFeature(one, true)
        enter()
        val camera = Robolectric.buildActivity(ShotActivity::class.java).setup()
        for (now in listOf("Вспышка выключена", "Вспышка: авто", "Вспышка включена", "Вспышка выключена")) tap(now)
        see("Вспышка: авто")
        // The front camera has no lamp, so there is nothing to choose.
        tap("Другая камера")
        gone("Вспышка: авто")
        // It lies above the entrance and must not stay there with what it sees.
        assertFalse(camera.get().isFinishing)
        core.lock()
        until("the camera is closed") { camera.get().isFinishing.takeIf { it } }
        camera.pause().stop().destroy()
    }

    @Test
    fun `shot is not lost if you leave before the answer`() {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA, true)
        enter()
        val camera = Robolectric.buildActivity(ShotActivity::class.java).setup()
        val photo = sunset(60, 80)
        camera.get().seen.value = photo
        // Home, and then back by the icon of the app: the system closes this window without asking.
        camera.pause().stop()
        assertTrue(camera.get().isFinishing)
        // The editor of the chat takes it from here.
        assertSame(photo, core.snapped)
        camera.destroy()
        core.lock()
        assertNull(core.snapped)
    }

    @Test
    fun `video that breaks the chip is handled by the system itself`() {
        val tried = mutableListOf<MediaCodecSelector>()
        fun refuse(code: Int): Nothing = throw IOException(ExportException.createForAssetLoader(RuntimeException(), code))
        val made = runBlocking {
            anyDecoder { tried += it; if (tried.size == 1) refuse(ExportException.ERROR_CODE_DECODING_FAILED); "made" }
        }
        assertEquals("made", made)
        assertEquals(listOf(MediaCodecSelector.DEFAULT, MediaCodecSelector.PREFER_SOFTWARE), tried)
        // Another decoder does not help here, and a second hour of work would be wasted.
        tried.clear()
        for (code in listOf(ExportException.ERROR_CODE_IO_FILE_NOT_FOUND, ExportException.ERROR_CODE_MUXING_FAILED)) {
            assertThrows(IOException::class.java) { runBlocking { anyDecoder<Unit> { tried += it; refuse(code) } } }
        }
        assertEquals(2, tried.size)
    }

    @Test
    fun `an encoder without a constant rate is asked for a variable one`() {
        val tried = mutableListOf<Int>()
        fun refuse(code: Int): Nothing = throw ExportException.createForAssetLoader(RuntimeException(), code)
        val made = runBlocking { evenly { tried += it; if (tried.size == 1) refuse(ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED); "made" } }
        assertEquals("made", made)
        assertEquals(listOf(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR), tried)
        assertThrows(ExportException::class.java) { runBlocking { evenly<Unit> { tried += it; refuse(ExportException.ERROR_CODE_DECODING_FAILED) } } }
        assertEquals(3, tried.size)
    }
}

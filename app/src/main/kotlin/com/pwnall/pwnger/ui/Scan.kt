package com.pwnall.pwnger.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.util.Size
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.InitializationException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.UseCase
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.core.takePicture
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pwnall.pwnger.Lens
import com.pwnall.pwnger.R
import com.pwnall.pwnger.ScanActivity
import com.pwnall.pwnger.ShotActivity
import com.pwnall.pwnger.allowed
import com.pwnall.pwnger.findQr
import com.pwnall.pwnger.openPhoto
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The system's "camera or gallery" choice, and without `gallery` the camera at once. It is our own: another one would save the picture as an open file. */
@Composable
private fun chooser(camera: Class<out Lens>, gallery: Boolean = true, picked: (Uri?) -> Unit): () -> Unit {
    val core = core
    val context = LocalContext.current
    val pick = rememberErrand(ActivityResultContracts.StartActivityForResult()) { answer ->
        if (answer.resultCode == Activity.RESULT_OK) picked(answer.data?.data)
    }
    return {
        core.scanned = null
        core.snapped = null
        val ours = Intent(context, camera)
        val pictures = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        val ask = if (gallery) Intent.createChooser(pictures, null) else ours
        if (gallery && context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            ask.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(ours))
        }
        pick.launch(ask)
    }
}

/** Gives the code that was found and whether our camera has seen it just now. Another [typed] is what the person has put there by hand meanwhile. */
@Composable
fun codePicker(typed: Any?, found: (String, Boolean) -> Unit): () -> Unit {
    val core = core
    val context = LocalContext.current
    val words = LocalResources.current
    val scope = rememberCoroutineScope()
    // A picture from a slow cloud must not take the place of what was chosen after it.
    var reading by remember { mutableStateOf<Job?>(null) }
    var seen by remember { mutableStateOf(typed) }
    // Not when the page appears: the answer of the gallery may have come before that.
    LaunchedEffect(typed) {
        if (typed != seen) reading?.cancel()
        seen = typed
    }
    return chooser(ScanActivity::class.java) { file ->
        reading?.cancel()
        core.scanned?.let {
            core.scanned = null
            return@chooser found(it, true)
        }
        reading = scope.launch {
            val code = withContext(Dispatchers.IO) {
                try {
                    file?.let { findQr(context.contentResolver, it) }
                } catch (_: IOException) {
                    null
                }
            }
            if (code == null) core.say(words.getString(R.string.no_code_there)) else found(code, false)
        }
    }
}

/** A code from the other person's screen. By camera only: whoever passed a picture on could have replaced it. */
@Composable
fun codeCamera(found: (String) -> Unit): () -> Unit {
    val core = core
    return chooser(ScanActivity::class.java, gallery = false) {
        core.scanned?.let(found)
        core.scanned = null
    }
}

/** Gives a way to read the chosen photo: the reading itself no longer goes on the interface thread. */
@Composable
fun photoPicker(picked: (() -> Bitmap) -> Unit): () -> Unit {
    val core = core
    val context = LocalContext.current
    return chooser(ShotActivity::class.java) { file ->
        val shot = core.snapped
        core.snapped = null
        if (shot != null) picked { shot } else if (file != null) picked { openPhoto(context.contentResolver, file) }
    }
}

/** The camera screen. The frames are not saved and never leave the memory. */
@Composable
private fun LensPage(close: () -> Unit, busy: () -> Boolean = { false }, content: @Composable BoxScope.() -> Unit) {
    val core = core
    val context = LocalContext.current
    val denied = stringResource(R.string.no_camera)
    var allowed by remember { mutableStateOf(context.allowed(Manifest.permission.CAMERA)) }
    val ask = rememberErrand(ActivityResultContracts.RequestPermission()) {
        allowed = it
        if (!it) {
            core.say(denied)
            close()
        }
    }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    // This window lies above the curtain and above the entrance, with the photo that was just taken.
    LaunchedEffect(Unit) {
        snapshotFlow { core.hidden && !busy() }.combine(core.session) { hidden, _ -> hidden || core.shut }.first { it }
        close()
    }
    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            if (allowed) content()
            Tap(R.drawable.ic_arrow_back, stringResource(R.string.back), Modifier.align(Alignment.TopStart).systemBarsPadding().padding(4.dp), onClick = close)
        }
    }
}

@Composable
fun ScanPage(close: () -> Unit, found: (String) -> Unit) = LensPage(close) {
    val worker = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(worker) { onDispose { worker.shutdown() } }
    val scope = rememberCoroutineScope()
    val frames = remember {
        var done = false
        val fine = ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
        ImageAnalysis.Builder().setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(fine).build()).build().apply {
            // One for all of them: ten frames a second would each leave a megabyte behind.
            var grey = ByteArray(0)
            setAnalyzer(worker) { frame ->
                val text = frame.use {
                    val plane = it.planes[0]
                    val size = plane.rowStride * it.height
                    if (grey.size != size) grey = ByteArray(size)
                    // The last row may come without the stride padding.
                    plane.buffer.get(grey, 0, minOf(size, plane.buffer.remaining()))
                    findQr(grey, plane.rowStride, it.width, it.height)
                }
                if (text != null) scope.launch {
                    if (!done) found(text)
                    done = true
                }
            }
        }
    }
    Camera(CameraSelector.DEFAULT_BACK_CAMERA, frames, close)
    Aim()
    Text(
        stringResource(R.string.camera_about),
        Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(24.dp)
            .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.large).padding(horizontal = 20.dp, vertical = 12.dp), textAlign = TextAlign.Center,
    )
}

/** A picture for a chat. No file is left on the phone: it goes straight into the encrypted database. */
@Composable
fun ShotPage(seen: MutableState<Bitmap?>, close: () -> Unit, work: Work = rememberWork(), done: (Bitmap) -> Unit) = LensPage(close, { work.busy }) {
    val core = core
    val context = LocalContext.current
    val failed = stringResource(R.string.no_camera)
    val capture = remember {
        val size = ResolutionStrategy(Size(2048, 1536), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
        ImageCapture.Builder().setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(size).build()).build()
    }
    var back by remember { mutableStateOf(true) }
    var lamp by remember { mutableStateOf(false) }
    var flash by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    val life = LocalLifecycleOwner.current.lifecycle
    var shot by seen
    var trouble by remember { mutableStateOf(false) }
    val now = shot
    // The viewfinder and the photo are both 4:3 unless told otherwise. Shown whole, what is seen is what is taken.
    if (now == null) Camera(if (back) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA, capture, close, ContentScale.Fit) { lamp = it.cameraInfo.hasFlashUnit() }
    else Image(remember(now) { now.asImageBitmap() }, stringResource(R.string.photo), Modifier.fillMaxSize())
    if (now == null && lamp) AnimatedContent(flash, Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(4.dp), label = "flash") {
        val (icon, label, next) = when (it) {
            ImageCapture.FLASH_MODE_OFF -> Triple(R.drawable.ic_flash_off, R.string.flash_off, ImageCapture.FLASH_MODE_AUTO)
            ImageCapture.FLASH_MODE_AUTO -> Triple(R.drawable.ic_flash_auto, R.string.flash_auto, ImageCapture.FLASH_MODE_ON)
            else -> Triple(R.drawable.ic_flash_on, R.string.flash_on, ImageCapture.FLASH_MODE_OFF)
        }
        Tap(icon, stringResource(label), enabled = !work.busy) {
            capture.flashMode = next
            flash = next
        }
    }
    if (trouble) Text(
        failed, Modifier.align(Alignment.TopCenter).systemBarsPadding().padding(top = 64.dp).semantics { liveRegion = LiveRegionMode.Assertive }
            .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.large).padding(horizontal = 20.dp, vertical = 12.dp),
    )
    val view = LocalView.current
    fun shoot() = work.run {
        // The window is not made anew when the phone is turned, so the camera would go on with the old side up.
        view.display?.let { capture.targetRotation = it.rotation }
        trouble = false
        val photo = try {
            capture.takePicture().use { frame ->
                withContext(Dispatchers.Default) {
                    val turn = Matrix().apply { postRotate(frame.imageInfo.rotationDegrees.toFloat()) }
                    frame.toBitmap().let { Bitmap.createBitmap(it, 0, 0, it.width, it.height, turn, true) }
                }
            }
        } catch (_: ImageCaptureException) {
            null.also { trouble = true }
        }
        // The person has left while it was being turned: this window will not be asked about it any more.
        if (photo != null && !life.currentState.isAtLeast(Lifecycle.State.STARTED)) done(photo) else shot = photo
    }
    val edge = Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(24.dp)
    if (now != null) FlowRow(edge, Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) {
        Second(stringResource(R.string.reshoot), enabled = !work.busy) { shot = null }
        Main(stringResource(R.string.use_photo)) { done(now) }
    } else Row(edge, Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
        // The space on the left keeps the big button in the middle.
        Spacer(Modifier.size(48.dp))
        MorphButton(work.busy, stringResource(R.string.shoot), R.drawable.ic_photo_camera, R.drawable.ic_photo_camera, 80, ::shoot)
        val both = remember { listOf(PackageManager.FEATURE_CAMERA, PackageManager.FEATURE_CAMERA_FRONT).all(context.packageManager::hasSystemFeature) }
        if (both) Tap(R.drawable.ic_cameraswitch, stringResource(R.string.flip_camera), enabled = !work.busy) { back = !back; lamp = false } else Spacer(Modifier.size(48.dp))
    }
}

/** The frame breathes until a code is found. */
@Composable
private fun Aim() {
    val breath by rememberInfiniteTransition(label = "aim")
        .animateFloat(0.94f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse), label = "breath")
    val color = MaterialTheme.colorScheme.primaryContainer
    Canvas(Modifier.widthIn(max = 280.dp).fillMaxWidth(0.7f).aspectRatio(1f)) {
        val side = size.width * breath
        val from = (size.width - side) / 2
        val pen = androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(side * 0.42f, side * 0.5f), side * 0.21f), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawRoundRect(color, Offset(from, from), androidx.compose.ui.geometry.Size(side, side), CornerRadius(36.dp.toPx()), pen)
    }
}

/** The viewfinder and what it was opened for. Without a camera there is nothing to look at: [close]. */
@Composable
private fun Camera(side: CameraSelector, use: UseCase, close: () -> Unit, scale: ContentScale = ContentScale.Crop, bound: (androidx.camera.core.Camera) -> Unit = {}) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val core = core
    val absent = stringResource(R.string.no_camera)
    var surface by remember { mutableStateOf<SurfaceRequest?>(null) }
    LaunchedEffect(owner, side) {
        val eyes = try {
            ProcessCameraProvider.awaitInstance(context)
        } catch (_: InitializationException) {
            core.say(absent)
            return@LaunchedEffect close()
        }
        val preview = Preview.Builder().build().apply { setSurfaceProvider { surface = it } }
        try {
            // Some tablets have only the front one.
            val there = if (eyes.hasCamera(side)) side else CameraSelector.DEFAULT_FRONT_CAMERA
            bound(eyes.bindToLifecycle(owner, there, preview, use))
            awaitCancellation()
        } catch (_: IllegalArgumentException) {
            core.say(absent)
            close()
        } finally {
            eyes.unbind(preview, use)
        }
    }
    surface?.let { CameraXViewfinder(it, Modifier.fillMaxSize(), contentScale = scale) }
}

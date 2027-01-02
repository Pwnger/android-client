package com.pwnall.pwnger

import android.Manifest
import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.core.os.BundleCompat
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.pwnall.pwnger.ui.PASSWORD_STEP
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.time.Duration
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowActivity
import org.robolectric.shadows.ShadowAudioRecord
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers
import uniffi.msgr.Content
import uniffi.msgr.Letter
import uniffi.msgr.Session
import uniffi.msgr.Words

const val PASSWORD = "пароль подлиннее"

/** A file of ours as other programs give theirs: by an address, never by a path. */
fun served(file: File): Uri = Uri.parse("content://open.files" + file.path)

private class Shelf : ContentProvider() {
    override fun onCreate() = true

    /** The way the system deletes a document. */
    override fun call(method: String, about: String?, extras: Bundle?): Bundle? {
        val uri = extras?.let { BundleCompat.getParcelable(it, "uri", Uri::class.java) } ?: return null
        if (method == "android:deleteDocument") File(uri.path!!).delete()
        return Bundle.EMPTY
    }
    override fun getType(uri: Uri) = null
    override fun query(uri: Uri, columns: Array<String>?, b: String?, c: Array<String>?, d: String?) = null
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.parseMode(mode))
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, a: String?, b: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, a: String?, b: Array<String>?) = 0
}

/** A real screen over a real core. The network is a directory on disk, the contacts live next door. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "ru-w411dp-h891dp-xxhdpi")
abstract class Stage {
    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    val app: App get() = ApplicationProvider.getApplicationContext()
    val core get() = app.core
    private val friends = mutableListOf<Session>()

    init {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI_DIRECT, true)
        ShadowContentResolver.registerProviderInternal("open.files", Shelf().apply { attachInfo(app, ProviderInfo().apply { authority = "open.files" }) })
        File(System.getenv("MSGR_LAB")!!).mkdirs()
        // Otherwise "today" in Robolectric is the year 1970.
        ShadowSystemClock.advanceBy(Duration.ofMillis(System.currentTimeMillis()))
    }

    @After
    fun finish() {
        core.lock()
        friends.forEach { it.lock() }
    }

    fun friend(): Session {
        val db = File(app.cacheDir, "friend${friends.size}")
        return Session.create(db.path, PASSWORD, null).also(friends::add)
    }

    fun <T : Any> until(what: String, ready: () -> T?): T {
        var got: T? = null
        try {
            screen.waitUntil(30_000) {
                // Robolectric's clock stands still until moved: without this no `delay` would ever end.
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
                // Compose does this by a message to the main thread. One that was lost between two tests is waited for until the end.
                Snapshot.sendApplyNotifications()
                ready()?.also { got = it } != null
            }
        } catch (e: Throwable) {
            val texts = runCatching { screen.onAllNodes(isRoot()).fetchSemanticsNodes().flatMap(::words) }.getOrNull()
            throw AssertionError("gave up waiting for: $what (${e.toString().lineSequence().first()}); on screen: $texts; chats: ${core.talks.value}", e)
        }
        return got!!
    }

    private fun words(node: SemanticsNode): List<String> =
        node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } + node.children.flatMap(::words)

    fun see(text: String): SemanticsNodeInteraction {
        val it = says(text)
        until(text) { screen.onAllNodes(it).fetchSemanticsNodes().takeIf { all -> all.isNotEmpty() } }
        return screen.onAllNodes(it)[0]
    }

    fun gone(text: String) = until("$text disappears") {
        screen.onAllNodes(says(text)).fetchSemanticsNodes().isEmpty().takeIf { it }
    }

    private fun says(text: String) = hasText(text, substring = true) or hasContentDescription(text, substring = true)

    /** Not everything visible lies inside a scroll. */
    private fun near(node: SemanticsNodeInteraction) {
        try {
            node.performScrollTo()
        } catch (_: AssertionError) {
            // Already on screen.
        }
    }

    /** What still slides into its place, a touch misses, and a list that still scrolls is only stopped by it. */
    private fun still(node: SemanticsNodeInteraction) {
        var was = node.fetchSemanticsNode().boundsInRoot
        // Once is not enough: on a slow machine it may not have started moving yet.
        var calm = 0
        repeat(100) {
            screen.mainClock.advanceTimeBy(50)
            val now = node.fetchSemanticsNode().boundsInRoot
            calm = if (now == was) calm + 1 else 0
            if (calm == 4) return
            was = now
        }
    }

    /** Taps a button or a row with this label or description. */
    fun tap(text: String) {
        val action = SemanticsMatcher("действие «$text»") { it.config.getOrNull(SemanticsActions.OnClick)?.label == text }
        val it = (hasText(text) or hasContentDescription(text) or action) and !hasSetTextAction()
        until("button $text") { screen.onAllNodes(it).fetchSemanticsNodes().takeIf { all -> all.isNotEmpty() } }
        fun click() {
            val node = screen.onAllNodes(it)[screen.onAllNodes(it).fetchSemanticsNodes().size - 1]
            near(node)
            still(node)
            node.performClick()
        }
        try {
            click()
        } catch (_: AssertionError) {
            // Drawn anew between finding it and pressing it: nothing has been pressed yet.
            click()
        }
        screen.waitForIdle()
    }

    /** A long press on a message; `at` — part of its height: a button may lie in the middle. */
    fun hold(text: String, at: Float = 0.5f) {
        val it = (hasText(text, substring = true) or hasContentDescription(text, substring = true)) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
        until("letter $text") { screen.onAllNodes(it).fetchSemanticsNodes().takeIf { all -> all.isNotEmpty() } }
        // A new message is still sliding into its place.
        screen.mainClock.advanceTimeBy(700)
        screen.onAllNodes(it)[0].performTouchInput { longClick(Offset(centerX, height * at)) }
        screen.waitForIdle()
    }

    /** Opens the plus by the field and takes something from its menu. */
    fun choose(what: String) {
        tap("Прикрепить")
        tap(what)
    }

    /** Lays a finger on a button and leaves it there. */
    fun press(label: String) {
        see(label)
        screen.onAllNodes(hasContentDescription(label))[0].performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(400)
        screen.waitForIdle()
    }

    /** Slides the finger that lies on the screen. */
    fun slide(by: Offset) = finger { moveBy(by) }

    fun release() = finger { up() }

    private fun finger(what: TouchInjectionScope.() -> Unit) {
        screen.onAllNodes(isRoot())[0].performTouchInput(what)
        screen.waitForIdle()
    }

    /** Leaves the program and comes back. */
    fun away() {
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    /** Sends a voice message the way the recorder does. */
    fun Session.speak(chat: Long, seconds: Double, once: Boolean = false, sound: ByteArray = tone(seconds)) {
        dictate(chat).use { out ->
            sound.asList().chunked(3200).forEach { out.add(ByteBuffer.allocateDirect(it.size).put(it.toByteArray()).apply { flip() }) }
            out.finish()
        }
        sendVoice(chat, null, 0, Long.MAX_VALUE, once)
    }

    /** Pulls a message aside. */
    fun pull(text: String, by: Float) {
        see(text)
        screen.onAllNodes(hasText(text, substring = true))[0].performTouchInput { swipe(center, center + Offset(by, 0f), 300) }
        screen.waitForIdle()
    }

    fun type(label: String, text: String) {
        val it = hasSetTextAction() and (hasText(label) or hasContentDescription(label))
        until("field $label") { screen.onAllNodes(it).fetchSemanticsNodes().takeIf { all -> all.isNotEmpty() } }
        near(screen.onNode(it))
        screen.onNode(it).performTextReplacement(text)
        screen.waitForIdle()
    }

    /** A screenshot for the eyes: written only with -Pshots. */
    fun shot(name: String) {
        screen.mainClock.advanceTimeBy(2_000)
        screen.waitForIdle()
        screen.onAllNodes(isRoot())[screen.onAllNodes(isRoot()).fetchSemanticsNodes().size - 1].captureRoboImage("shots/$name.png")
    }

    /** An inscription in the language of the test. */
    fun label(id: Int): String = app.getString(id)

    /** Goes through sign-in and lets go once in the conversation list. */
    fun enter(password: String = PASSWORD, notes: Boolean = true) {
        // The pages before it have a test of their own.
        core.me.step = PASSWORD_STEP
        if (notes) {
            shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
            shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        }
        type(label(R.string.password), password)
        type(label(R.string.password_again), password)
        tap(label(R.string.create))
        tap(label(R.string.words_written))
        see(label(R.string.nobody))
    }

    /** Meets a new contact and opens the conversation with them. */
    fun meet(name: String): Pair<Session, Long> {
        val friend = friend()
        val link = friend.invite("Анна").link
        core.arrived = link
        type(label(R.string.contact_name), name)
        tap(label(R.string.accept))
        val id = until("introduction") { friend.contacts().firstOrNull { it.confirmed }?.id }
        until("peer confirmed") { core.talks.value?.find { it.name == name }?.takeIf { (it as Talk.Person).contact.confirmed } }
        return friend to id
    }

    fun Session.hears(chat: Long, what: (Letter) -> Boolean): Letter =
        until("peer has the letter") { messages(chat, 50).find { !it.outgoing && what(it) } }

    fun Session.hears(chat: Long, text: String) = hears(chat) { (it.content as? Content.Text)?.text == text }

    /** Answers for another app that the screen opened: a file picker, a photo. */
    fun answer(uri: Uri?) = answer(uri?.let { Intent().setData(it) })

    /** Returns what was asked. */
    fun answer(data: Intent?): Intent {
        val shadow = shadowOf(screen.activity)
        val asked = until("question to another app") { shadow.nextStartedActivityForResult }
        val result = if (data == null) Activity.RESULT_CANCELED else Activity.RESULT_OK
        screen.runOnUiThread { shadow.receiveResult(asked.intent, result, data) }
        screen.waitForIdle()
        return asked.intent
    }

    /** The person's answer to a system permission question. */
    fun allow(permission: String, yes: Boolean) {
        val shadow = shadowOf(screen.activity)
        val asked = until("question $permission") { shadow.lastRequestedPermission?.takeIf { permission in it.requestedPermissions } }
        // It also stands in the queue of questions to other programs, see [answer].
        while (shadow.peekNextStartedActivityForResult()?.intent?.action == "android.content.pm.action.REQUEST_PERMISSIONS") shadow.nextStartedActivityForResult
        // While this question counts as open, the system refuses the next one by itself.
        ReflectionHelpers.setField(Activity::class.java, screen.activity, "mHasCurrentPermissionsRequest", false)
        screen.runOnUiThread { screen.activity.decide(asked, yes) }
        screen.waitForIdle()
    }

    /** The settings are behind the connection icon. */
    fun settings() {
        core.visit()
        tap("Связь и настройки")
        tap("Настройки")
    }

    /** The answer of our camera: it leaves the picture inside the app. */
    fun camera(what: () -> Unit): Intent {
        val shadow = shadowOf(screen.activity)
        val asked = until("camera question") { shadow.nextStartedActivityForResult }
        screen.runOnUiThread {
            what()
            shadow.receiveResult(asked.intent, Activity.RESULT_OK, Intent())
        }
        screen.waitForIdle()
        return asked.intent
    }

    fun back() {
        screen.runOnUiThread { screen.activity.onBackPressedDispatcher.onBackPressed() }
        screen.waitForIdle()
    }
}

/** A tone instead of the microphone. */
class Mic(private val pause: Long = 5) : ShadowAudioRecord.AudioRecordSource {
    private val voice = tone(60.0)

    /** How many bytes have been heard. */
    @Volatile var at = 0

    init {
        ShadowAudioRecord.setSourceProvider { this }
    }

    override fun readInByteArray(data: ByteArray, offset: Int, size: Int, blocking: Boolean): Int {
        voice.copyInto(data, offset, at % 900_000, at % 900_000 + size)
        at += size
        Thread.sleep(pause)
        return size
    }

    /** This is how a circle listens. Its length is measured by the clock, so the sound keeps to it as well. */
    override fun readInDirectBuffer(data: ByteBuffer, size: Int, blocking: Boolean): Int {
        val part = minOf(size, data.remaining())
        data.put(voice, at % 900_000, part)
        at += part
        Thread.sleep(part * 1000L / (2 * 44_100))
        return part
    }
}

/** Most letters of the tests have neither emphasis nor links. */
val Content.Text.text get() = words.text

fun Session.sendText(chat: Long, to: Long?, text: String) = sendText(chat, to, Words(text))

fun png(photo: Bitmap): ByteArray = ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

/** A sunset over the sea: a photo for the conversation. */
fun sunset(width: Int, height: Int): Bitmap {
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val (w, h) = width.toFloat() to height.toFloat()
    val sky = intArrayOf(0xFF3B2A5E.toInt(), 0xFFB4476A.toInt(), 0xFFF08A4B.toInt(), 0xFFFFD08A.toInt())
    paint.shader = LinearGradient(0f, 0f, 0f, h * 0.62f, sky, null, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, w, h * 0.62f, paint)
    paint.shader = null
    paint.color = 0xFFFFF1C9.toInt()
    canvas.drawCircle(w * 0.64f, h * 0.53f, h * 0.085f, paint)
    paint.shader = LinearGradient(0f, h * 0.62f, 0f, h, 0xFFC4613F.toInt(), 0xFF1D1B3A.toInt(), Shader.TileMode.CLAMP)
    canvas.drawRect(0f, h * 0.62f, w, h, paint)
    paint.shader = null
    for (i in 0..13) {
        paint.color = Color.argb(150 - i * 9, 255, 225, 170)
        val half = w * (0.05f + i * 0.006f)
        val y = h * (0.64f + i * 0.024f)
        canvas.drawRoundRect(w * 0.64f - half, y, w * 0.64f + half, y + h * 0.007f, 9f, 9f, paint)
    }
    paint.color = 0xFF241B33.toInt()
    val hill = Path().apply { moveTo(0f, h * 0.62f); cubicTo(w * 0.12f, h * 0.4f, w * 0.22f, h * 0.47f, w * 0.44f, h * 0.62f); close() }
    canvas.drawPath(hill, paint)
    return out
}

/** What the system does with the person's answer to a question about permissions. */
fun ComponentActivity.decide(asked: ShadowActivity.PermissionsRequest, yes: Boolean) {
    val answers = IntArray(asked.requestedPermissions.size) { if (yes) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED }
    val data = Intent().putExtra(RequestMultiplePermissions.EXTRA_PERMISSIONS, asked.requestedPermissions).putExtra(RequestMultiplePermissions.EXTRA_PERMISSION_GRANT_RESULTS, answers)
    activityResultRegistry.dispatchResult(asked.requestCode, Activity.RESULT_OK, data)
}

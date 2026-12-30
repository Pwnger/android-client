package com.pwnall.pwnger

import android.content.ContentResolver
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.core.content.IntentCompat
import com.pwnall.pwnger.ui.Root
import com.pwnall.pwnger.ui.ScanPage
import com.pwnall.pwnger.ui.ShotPage
import com.pwnall.pwnger.ui.Style
import com.pwnall.pwnger.ui.shield
import com.pwnall.pwnger.ui.unfilled

/** The window of the app. The messages are hidden when the last of them leaves the screen. */
abstract class Window : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        dress()
        window.decorView.unfilled()
        // An empty card instead of the conversations in the recent apps list.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        shield()
    }

    override fun onResume() {
        super.onResume()
        shield()
        // The system may have ended the service while the app was asleep, and without it the connection breaks off.
        if (core.session.value != null) try {
            LinkService.start(this)
        } catch (_: IllegalStateException) {
            // The screen went off again while the window was coming back.
            core.lock()
        }
    }

    override fun onPause() {
        shield(leaving = true)
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        shown++
        core.enterScreen()
    }

    override fun onStop() {
        // The old window goes away after the new one has already appeared.
        if (--shown == 0) core.leave()
        super.onStop()
    }

    @Deprecated("Every request to another program goes through it: here they are all caught at once.")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        // Our own camera is not another app: leaving from there is leaving.
        if (requestCode >= 0 && intent.component?.packageName != packageName) core.errand()
        @Suppress("DEPRECATION")
        super.startActivityForResult(intent, requestCode, options)
    }

    // The errand is over, though the question may have lain over our window without stopping it. Before the answer is
    // handled: it may open the next question, and that is an errand of its own.
    @Deprecated("Same as above.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        core.home()
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    @Deprecated("Same as above.")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        core.home()
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    }

    private companion object {
        /** How many windows of the app are on the screen: two for a moment when the icon changes or a code is scanned. */
        var shown = 0
    }
}

class MainActivity : Window() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // From the list of recent apps the system brings the old intent again: what it carried has been answered.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) take(intent)
        setContent {
            // The privacy cover is a separate window and appears later than the first frame. Drawing checks `hidden` in the
            // frame itself, so the conversations do not flash and a screen reader does not find them.
            val spoken = if (core.hidden) Modifier.clearAndSetSemantics {} else Modifier
            Style { Box(spoken.drawWithContent { if (!core.hidden) drawContent() }) { Root() } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    /** Another program may put things of its own kinds in, and before Android 13 one of them stops the reading of all. */
    private fun take(intent: Intent) = try {
        look(intent)
    } catch (_: RuntimeException) {
    }

    /** A link from another app is only put into the field: the person decides. */
    private fun look(intent: Intent) {
        intent.dataString?.takeIf(::ours)?.let { core.arrived = it }
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) core.offer(runCatching { offered(intent) }.getOrNull())
        // A notification with a name was tapped. The icon of the app brings nothing and takes nothing back.
        if (intent.action != Intent.ACTION_MAIN) core.call(intent.getLongExtra(CHAT, 0).takeIf { it > 0 })
    }

    /** Another program shares something. Nothing goes anywhere until the person has chosen the chat. */
    private fun offered(intent: Intent): Shared? {
        val files = if (intent.action == Intent.ACTION_SEND) listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        else IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        // A path instead of an address could point at our own files.
        val theirs = files.filterNotNull().filter { it.scheme == ContentResolver.SCHEME_CONTENT }
        // Several things come with a list of texts, some programs send a single one all the same.
        val texts = intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT)?.filterNotNull() ?: listOfNotNull(intent.getCharSequenceExtra(Intent.EXTRA_TEXT))
        val text = texts.joinToString("\n").takeIf { it.isNotBlank() }
        return if (text != null || theirs.isNotEmpty()) Shared(text, theirs, intent.type) else null
    }

    companion object {
        const val CHAT = "chat"
    }
}

/** Our camera in the system's "camera or gallery" choice. A separate window: the system can open nothing else. */
abstract class Lens : Window() {
    override fun onResume() {
        super.onResume()
        core.home()
    }

    /** The picture is already in [Core]. */
    protected fun done() {
        setResult(RESULT_OK, Intent())
        finish()
    }
}

class ScanActivity : Lens() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Style {
                ScanPage(::finish) {
                    core.scanned = it
                    done()
                }
            }
        }
    }
}

class ShotActivity : Lens() {
    internal val seen = mutableStateOf<Bitmap?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Style {
                ShotPage(seen, ::finish, done = ::give)
            }
        }
    }

    /** Not answered yet, the photo is nowhere else, and the icon of the app would close this window: the editor takes it. */
    override fun onStop() {
        if (!isFinishing) seen.value?.let(::give)
        super.onStop()
    }

    private fun give(photo: Bitmap) {
        // Locked while shooting: nobody is left to receive it.
        if (!core.shut) core.snapped = photo
        done()
    }
}

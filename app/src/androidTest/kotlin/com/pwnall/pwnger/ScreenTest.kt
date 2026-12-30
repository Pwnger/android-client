package com.pwnall.pwnger

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.TextureView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import uniffi.msgr.Session

/** What needs codecs and a GPU. Runs on a phone or in an emulator: ./gradlew connectedDebugAndroidTest. */
class ScreenTest {
    private val phone = InstrumentationRegistry.getInstrumentation()
    private val app = phone.targetContext

    private fun <T> ui(work: () -> T): T {
        var got: Result<T>? = null
        phone.runOnMainSync { got = runCatching(work) }
        return got!!.getOrThrow()
    }

    private fun until(what: String, ready: () -> Boolean) {
        // An emulator without hardware help needs a minute for what a phone does at once.
        repeat(3000) {
            if (ui(ready)) return
            Thread.sleep(100)
        }
        throw AssertionError("did not happen: $what")
    }

    /** The screen is an empty one: ours never rests, and the runner waits for rest. Red is the main camera, blue is the second one. */
    @Test
    fun theSmallPictureMovesAndTheVideoGoesOn() {
        val video = File(app.cacheDir, "both.mp4")
        phone.context.assets.open("both.mp4").use { from -> video.outputStream().use(from::copyTo) }
        val db = File(app.cacheDir, "screen").apply { delete() }
        val session = Session.create(db.path, "long enough password", null)
        val activity = phone.startActivitySync(Intent(app, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val scope = MainScope()
        val view = ui { TextureView(activity).also { activity.setContentView(it, FrameLayout.LayoutParams(480, 480)) } }
        val cinema = ui { Cinema(app, session, scope).apply { show(view) } }
        val inset = Inset()
        fun blue(at: Offset): Boolean = view.bitmap?.run { getPixel((at.x * width).toInt(), (at.y * height).toInt()) }.let { it != null && Color.blue(it) > 150 && Color.red(it) < 100 }
        val (low, high) = inset.at to Offset(1 - inset.at.x, 1 - inset.at.y)
        fun moved(from: Offset, to: Offset) = until("the small picture at $to, broken: ${ui { cinema.broken }}") { blue(to) && !blue(from) }
        try {
            ui { cinema.open(Uri.fromFile(video), listOf(inset), false) }
            moved(high, low)
            // A finger sends many small steps.
            repeat(20) { ui { inset.move((high - low) / 20f); cinema.redraw() } }
            moved(low, high)
            assertEquals(0, ui { cinema.ms })
            ui { cinema.replay() }
            until("playing after the move") { cinema.playing && cinema.ms > 500 }
            ui { inset.move(low - high); cinema.redraw() }
            moved(high, low)
            until("the end") { !cinema.playing && cinema.ms == 0L }
            assertFalse(ui { cinema.broken })
        } finally {
            ui { cinema.close(); scope.cancel(); activity.finish() }
            session.lock()
        }
    }
}

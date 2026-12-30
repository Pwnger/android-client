package com.pwnall.pwnger

import android.Manifest
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.time.Duration
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** Frames of real transitions for the README: taken only with -Pshots. */
class FilmTest : Stage() {
    @Before
    fun only() = assumeTrue(System.getProperty("roborazzi.test.record") == "true")

    private var frame = 0

    private fun roll(name: String, frames: Int, act: () -> Unit = {}) {
        screen.mainClock.autoAdvance = false
        act()
        repeat(frames) {
            screen.mainClock.advanceTimeBy(33)
            shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(33))
            screen.onAllNodes(isRoot())[0].captureRoboImage("shots/film/$name/%04d.png".format(frame++))
        }
        screen.mainClock.autoAdvance = true
    }

    private fun push(label: String) {
        val it = hasText(label) or hasContentDescription(label)
        screen.onAllNodes(it)[screen.onAllNodes(it).fetchSemanticsNodes().size - 1].performClick()
    }

    @Test
    fun film() {
        enter()
        val (friend, me) = meet("Борис")
        type("Сообщение", "Доехали?")
        tap("Отправить")
        friend.hears(me, "Доехали?")
        friend.sendText(me, null, "Почти! Смотри, какой закат")
        see("Почти!")
        back()
        core.lock()
        type("Пароль", PASSWORD)

        // Sign-in: the layers of the mark spin, calm down and fly into the title.
        roll("tour", 12)
        roll("tour", 10) { push("Открыть") }
        while (core.session.value == null) roll("tour", 1)
        roll("tour", 45)
        // List and conversation: the contact's face flies into the title.
        roll("tour", 34) { push("Борис") }
        roll("tour", 40) { friend.sendText(me, null, "Мы у моря, ждём тебя") ; Thread.sleep(700) }
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        Mic(40)
        roll("tour", 60) { screen.onAllNodes(hasContentDescription(MIC))[0].performTouchInput { down(center) } }
        roll("tour", 50) { screen.onAllNodes(isRoot())[0].performTouchInput { up() } }
        roll("tour", 24) { screen.activity.onBackPressedDispatcher.onBackPressed() }
        roll("tour", 34) { push("Новая беседа") }
        roll("tour", 24) { push("Пригласить") }
        type("Как назвать контакт", "Вера")
        roll("tour", 60) { push("Создать ссылку"); Thread.sleep(400) }
        File("shots/film/tour").listFiles()?.size?.let { println("frames: $it") }
    }
}

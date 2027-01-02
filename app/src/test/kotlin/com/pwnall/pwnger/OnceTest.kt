package com.pwnall.pwnger

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.view.WindowManager
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import com.pwnall.pwnger.ui.Page
import java.io.File
import java.time.Duration
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.plus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.shadows.ShadowSystemClock
import uniffi.msgr.Content
import uniffi.msgr.Trouble
import uniffi.msgr.Watched

/** Attachments for one viewing and the photo editor. */
class OnceTest : Stage() {
    private val only get() = core.talks.value!!.single()

    private fun letters() = core.session.value!!.messages(only.id, 50).filter { it.once }

    /** A tap may miss a letter that is still pushing the others up, on a slow computer above all. */
    private fun open(): Viewing {
        for (turn in 1..3) {
            tap("Откроется один раз")
            try {
                screen.waitUntil(5_000) { core.pages.any { it is Page.Once } }
                break
            } catch (_: ComposeTimeoutException) {
                // Once more.
            }
        }
        return until("opened") { core.viewing }
    }

    /** The letter is over: neither its page nor its file is left. */
    private fun over(blob: Long, seq: Long) {
        assertNull(core.viewing)
        assertTrue(core.pages.none { it is Page.Once })
        until("file is gone") { runCatching { core.session.value!!.fileSize(blob) }.exceptionOrNull() }
        assertThrows(Trouble::class.java) { core.session.value!!.openOnce(only.id, seq, Open) }
        assertTrue(letters().first { it.seq == seq }.spent)
    }

    @Test
    fun `view once photo disappears`() {
        enter()
        val (friend, me) = meet("Борис")
        friend.sendPhoto(me, null, png(sunset(900, 600)), true)
        see("Откроется один раз")
        shot("once")
        val seq = until("letter") { letters().singleOrNull() }.seq
        // Neither saved nor seen in advance.
        hold("Откроется один раз")
        see("Удалить у меня")
        assertTrue(screen.onAllNodes(hasText("Сохранить на телефон")).fetchSemanticsNodes().isEmpty())
        // The menu lives in a window of its own, so this leaves the chat.
        back()
        tap("Борис")
        val first = open()
        until("photo on screen") { screen.onAllNodes(hasContentDescription("Фото")).fetchSemanticsNodes().singleOrNull() }
        assertTrue(screen.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        shot("once-photo")
        // Minimised.
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        over(first.blob, seq)
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        see("Уже удалено")
        shot("once-over")

        // Pressed "back".
        friend.sendPhoto(me, null, png(sunset(600, 900)), true)
        val second = open()
        back()
        gone("Закроете или свернёте")
        over(second.blob, letters().last().seq)
        // The screen learns of it a moment after the database, and a tap would go to this one instead of the next.
        gone("Откроется один раз")

        // Locked while it was open.
        friend.sendPhoto(me, null, png(sunset(300, 300)), true)
        open()
        core.lock()
        assertNull(core.viewing)
        type("Пароль", PASSWORD)
        tap("Открыть")
        tap("Борис")
        until("all viewed") { letters().takeIf { it.size == 3 && it.all { m -> m.spent } } }
    }

    @Test
    fun `view once place`() {
        enter()
        val (friend, me) = meet("Борис")
        friend.sendSpot(me, null, -33.8567844, 151.2152967, 12, true)
        see("Откроется один раз")
        val seq = until("letter") { letters().singleOrNull { (it.content as? Content.Place)?.ready == true } }.seq
        assertTrue(screen.onAllNodes(hasText("151", substring = true)).fetchSemanticsNodes().isEmpty())
        tap("Откроется один раз")
        see("-33.856784, 151.215297")
        see("Точность: ±12 м")
        shot("once-spot")
        val blob = core.viewing!!.blob
        tap("Закрыть")
        see("Уже удалено")
        over(blob, seq)

        // Its time is up while it is being looked at: the page goes with it.
        friend.sendSpot(me, null, 1.0, 2.0, 12, true)
        tap("Откроется один раз")
        until("place opened") { core.viewing }
        core.tell { it.removeLetter(only.id, letters().last().seq) }
        until("closed by itself") { (core.pages.last() as? Page.Chat)?.takeIf { core.viewing == null } }
    }

    @Test
    fun `play once voice sounds by itself and disappears`() {
        enter()
        val (friend, me) = meet("Борис")
        friend.speak(me, 1.0, true)
        // There is a call: nothing would be heard, so it is not opened at all.
        val audio = org.robolectric.Shadows.shadowOf(app.getSystemService(AudioManager::class.java))
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        tap("Откроется один раз")
        see("Телефон сейчас не даёт звук")
        // The word about it lies over the letter for a moment.
        gone("Телефон сейчас не даёт звук")
        assertFalse(letters().single().spent)
        // Broken off is not heard to the end: the page of such a letter waits for another try.
        val player = Player(app, core.scope + BroadcastFrameClock())
        fun heard(): Boolean {
            screen.runOnUiThread { player.play(1) { tone(0.2) } }
            until("silence") { (player.playing == null).takeIf { it } }
            return player.ended
        }
        assertFalse(heard())
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        assertTrue(heard())
        tap("Откроется один раз")
        // There is no loudspeaker here: a second of sound is over at once.
        see("Уже удалено")
        gone("Дослушаете или закроете")
        val heardOnce = letters().single()
        over((heardOnce.content as Content.Voice).blob, heardOnce.seq)

        // Our own: the mark is set before sending, and what was sent cannot be opened.
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val mic = Mic()
        press(MIC)
        slide(Offset(0f, -400f))
        release()
        until("recording is on") { mic.at.takeIf { it > 60_000 } }
        tap("Один просмотр")
        see("прослушает один раз")
        // The mark belongs to the recording: it waits in the chat together with it.
        core.visit(only.id)
        core.visit()
        tap("Борис")
        assertTrue(core.studio.once[only.id] == true)
        // And it outlives everything but the recording.
        until("mark in the database") { core.session.value!!.draft(only.id).once.takeIf { it } }
        core.lock()
        type("Пароль", PASSWORD)
        tap("Открыть")
        tap("Борис")
        fun place() = screen.onAllNodes(hasContentDescription("Один просмотр")).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        val first = until("the waiting recording", ::place)
        until("mark is back") { core.studio.once[only.id]?.takeIf { it } }
        // The last word counts even if the app is locked before it is written down.
        core.studio.once[only.id] = false
        core.lock()
        type("Пароль", PASSWORD)
        tap("Открыть")
        tap("Борис")
        assertFalse(until("mark removed") { core.studio.once[only.id] })
        tap("Один просмотр")
        // What is read later does not push it from under the finger.
        assertEquals(first, place())
        until("marked again") { core.studio.once[only.id]?.takeIf { it } }
        tap("Отправить")
        val heard = friend.hears(me) { it.once && (it.content as? Content.Voice)?.ready == true }
        assertFalse(heard.spent)
        assertTrue(friend.voice(friend.openOnce(me, heard.seq, Open)).isNotEmpty())
        until("our copy deleted") { letters().find { it.outgoing && it.spent } }
        // The next recording is an ordinary one.
        press(MIC)
        val before = mic.at
        until("recording is on") { mic.at.takeIf { it > before + 60_000 } }
        release()
        friend.hears(me) { !it.once && (it.content as? Content.Voice)?.ready == true }
    }

    @Test
    fun `video that did not open still disappears`() {
        enter()
        val (friend, me) = meet("Борис")
        val blob = friend.newFile()
        friend.writeFile(blob, 0, java.nio.ByteBuffer.allocateDirect(1000))
        friend.sendFile(me, null, blob, uniffi.msgr.Shape.Video(320, 240, 1000), true)
        tap("Откроется один раз")
        see("Этот телефон не может это воспроизвести")
        gone("Закроете или свернёте")
        val letter = letters().single()
        over((letter.content as Content.Video).blob, letter.seq)
    }

    @Test
    fun `a big one says what it is before it is loaded`() {
        enter()
        val (friend, me) = meet("Борис")
        val blob = friend.newFile()
        val piece = java.nio.ByteBuffer.allocateDirect(1 shl 20)
        repeat(17) { friend.writeFile(blob, it.toLong() shl 20, piece.duplicate()) }
        friend.sendFile(me, null, blob, uniffi.msgr.Shape.Video(320, 240, 1000), true)
        see("Один просмотр · 18 МБ")
        see("Видео")
        see("Загрузить")
        assertTrue(letters().single().held)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `photo editor`() {
        enter()
        val (friend, me) = meet("Борис")
        val picture = File(app.cacheDir, "sunset.png").apply { writeBytes(png(sunset(1200, 800))) }
        choose("Фото")
        answer(served(picture))
        see("Повернуть")
        shot("edit")
        // An untouched one closes without questions.
        back()
        see("Сообщение")

        choose("Фото")
        answer(served(picture))
        tap("Повернуть")
        val sketch = until("drawing") { (core.pages.last() as? Page.Edit)?.sketch }
        assertEquals(800f to 1200f, sketch.size.run { width to height })
        tap("Обрезать")
        val frame = screen.onNode(hasContentDescription("Рамка обрезки"))
        frame.performTouchInput { swipe(topLeft + Offset(2f, 2f), center, 300) }
        until("corner moved") { sketch.crop.takeIf { it.left > 0.3f && it.top > 0.3f && it.right == 1f && it.bottom == 1f } }
        shot("edit-crop")
        // The whole frame is moved by its middle.
        frame.performTouchInput { swipe(Offset(width * 0.72f, height * 0.75f), Offset(width * 0.52f, height * 0.75f), 300) }
        until("frame moved") { sketch.crop.takeIf { it.right < 0.95f && it.bottom == 1f } }
        for (label in listOf("Срезать слева", "Срезать справа", "Срезать сверху", "Срезать снизу", "Вернуть всё фото")) frame.performCustomAccessibilityActionWithLabel(label)
        assertEquals(Rect(0f, 0f, 1f, 1f), sketch.crop)
        frame.performCustomAccessibilityActionWithLabel("Срезать сверху")

        tap("Рисовать")
        fun strip(label: String) = screen.onNode(hasContentDescription(label))
        strip("Цвет линии").performTouchInput { swipe(centerLeft, Offset(width * 2 / 3f, centerY), 200) }
        strip("Светлее или темнее").performSemanticsAction(SemanticsActions.SetProgress) { set -> set(0.5f).let {} }
        strip("Толщина линии").performSemanticsAction(SemanticsActions.SetProgress) { set -> set(1f).let {} }
        screen.waitForIdle()
        val board = screen.onNode(hasContentDescription("Фото"))
        board.performTouchInput { swipe(Offset(width * 0.2f, height * 0.5f), Offset(width * 0.8f, height * 0.5f), 300) }
        board.performTouchInput { down(center.copy(y = height * 0.2f)); up() }
        until("two lines") { sketch.lines.takeIf { it.size == 2 } }
        tap("Убрать последнюю линию")
        assertEquals(1, sketch.lines.size)
        shot("edit-draw")
        back()
        see("Закрыть без отправки?")
        tap("Отмена")
        tap("Один просмотр")
        see("Фото или видео из галереи в ней останется")
        // Tapped twice: the page lies above the chat for a moment more, but the photo has gone already.
        screen.onNode(hasText("Отправить")).performTouchInput {
            repeat(2) {
                down(center)
                up()
                advanceEventTime(80)
            }
        }
        val got = friend.hears(me) { it.once && (it.content as? Content.Photo)?.ready == true }
        until("all gone") { core.studio.makings.isEmpty().takeIf { it } }
        assertEquals(1, core.session.value!!.messages(only.id, 50).size)
        assertEquals(Page.Chat(only.id), core.pages.last())
        val photo = friend.photo(friend.openOnce(me, got.seq, Open))
        // Turned, 5 % cut from the top, a blue line in the middle.
        assertEquals(800 to 1140, photo.width to photo.height)
        val at = (photo.width * (photo.height / 2) + photo.width / 2) * 4
        val (r, g, b) = photo.rgba.slice(at until at + 3).map { it.toInt() and 0xFF }
        assertTrue("colour $r $g $b", b > 200 && r < 90 && g < 90)

        // The letter it answers has disappeared meanwhile: the photo goes all the same.
        core.studio.photo(only.id, 999, sketch, false) {}
        friend.hears(me) { !it.once && it.quote == null && (it.content as? Content.Photo)?.ready == true }
        // And so it does if its chat has been hidden again.
        val seq = letters().first().seq
        core.session.value!!.run {
            hide(only.id, "тайное слово")
            conceal()
        }
        core.studio.photo(1, seq, sketch, false) {}
        until("third photo") { friend.messages(me, 50).filter { (it.content as? Content.Photo)?.ready == true }.takeIf { it.size == 3 } }
        core.session.value!!.run {
            reveal("тайное слово", veils())
            hide(1, null)
        }
        until("chat visible again") { core.talks.value?.singleOrNull() }
        // Leaving the screen takes away the search, not the work in the chat found by it.
        core.visit()
        val work = listOf(Page.Chat(only.id), Page.Edit(only.id, null) { error("") }.also { it.sketch = sketch })
        (listOf(Page.Search) + work).forEach(core::go)
        // The first absence is excused: a photo is being picked in another app. The list of them has lain over us for a while.
        core.errand()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(20))
        core.leave()
        core.enterScreen()
        assertEquals(listOf(Page.Home, Page.Search) + work, core.pages.toList())
        core.leave()
        assertEquals(listOf(Page.Home) + work, core.pages.toList())
        core.enterScreen()
        // A tap on a notification opens its chat above the photo. What another program shares is dropped with it, page and all.
        core.pages.add(1, Page.Share)
        val third = core.session.value!!.createGroup("Поход", "Анна")
        until("group in the list") { core.talks.value?.find { it.id == third } }
        InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(screen.activity, Intent().putExtra(MainActivity.CHAT, third))
        assertEquals(listOf(Page.Home) + work + Page.Chat(third), core.pages.toList())
        // Two photos are waiting, and the first chat is called again: it stands there once.
        core.go(Page.Edit(third, null) { error("") }.also { it.sketch = sketch })
        core.visit((work.first() as Page.Chat).id)
        assertEquals(1, core.pages.count { it == work.first() })
        assertEquals(work.first(), core.pages.last())
        core.pages.removeRange(1, core.pages.size)
        work.forEach(core::go)
        // So does whatever comes from another program, and the chat of the photo itself is right under it.
        core.visit((work.first() as Page.Chat).id)
        assertEquals(listOf(Page.Home) + work, core.pages.toList())
        core.pages.remove(work.first())
        core.visit((work.first() as Page.Chat).id)
        assertEquals(listOf(Page.Home) + work, core.pages.toList())
        // Nobody else is in the group: the shot is nowhere else, and the editor gets it back.
        core.back()
        val shot = Page.Edit(third, null) { error("") }.also { it.sketch = sketch }
        core.studio.photo(third, null, sketch, false) { core.go(shot) }
        until("shot back in the editor") { core.pages.lastOrNull { it === shot } }
        // A hidden chat under it goes when the person leaves, the shot for another one does not.
        val secret = (work.first() as Page.Chat).id
        core.session.value!!.run {
            hide(secret, "тайное слово")
            conceal()
            reveal("тайное слово", veils())
        }
        until("hidden chat visible") { core.talks.value?.find { it.id == secret && it.hidden } }
        core.back()
        listOf(Page.Chat(secret), Page.Profile, shot).forEach(core::go)
        core.leave()
        assertEquals(listOf(Page.Home, Page.Profile, shot), core.pages.toList())
        core.enterScreen()
    }

    @Test
    fun `frame does not break however you drag it`() {
        val sketch = Sketch(Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888))
        val dice = Random(1)
        repeat(20_000) {
            val by = Offset(dice.nextFloat() - 0.5f, dice.nextFloat() - 0.5f)
            if (dice.nextInt(3) == 0) sketch.shift(by) else sketch.pull(dice.nextBoolean(), dice.nextBoolean(), by)
            val c = sketch.crop
            assertTrue("$c", c.left > -1e-4 && c.top > -1e-4 && c.right < 1.0001 && c.bottom < 1.0001 && c.width > 0.0999 && c.height > 0.0999)
        }
    }

    @Test
    fun `view once does not wait under another screen`() {
        enter()
        val (friend, me) = meet("Борис")
        friend.sendPhoto(me, null, png(sunset(90, 60)), true)
        val seq = until("letter") { letters().singleOrNull() }.seq
        tap("Откроется один раз")
        val open = until("opened") { core.viewing }
        screen.runOnUiThread { core.go(Page.Settings) }
        over(open.blob, seq)
    }

    @Test
    fun `drawing rotates with the photo`() {
        val photo = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until 40) for (y in 0 until 20) setPixel(x, y, if (x < 20) Color.RED else Color.BLUE)
        }
        val sketch = Sketch(photo)
        assertFalse(sketch.touched)
        sketch.turn()
        // Clockwise: the left side became the top.
        val up = sketch.render()
        assertEquals(20 to 40, up.width to up.height)
        assertEquals(Color.RED to Color.BLUE, up.getPixel(10, 5) to up.getPixel(10, 35))
        sketch.pull(left = true, top = false, by = Offset(0f, -0.6f))
        assertEquals(0.4f, sketch.crop.bottom, 0.01f)
        val cut = sketch.render()
        assertEquals(20 to 16, cut.width to cut.height)
        assertEquals(Color.RED, cut.getPixel(10, 12))
        // The frame does not go beyond the edge, and it cannot be shut completely.
        sketch.shift(Offset(5f, -5f))
        assertEquals(listOf(0f, 0f, 100f, 40f), sketch.crop.run { listOf(left, top, right, bottom) }.map { (it * 100).roundToInt().toFloat() })
        sketch.pull(left = true, top = true, by = Offset(5f, 5f))
        assertEquals(90 to 30, sketch.crop.run { (left * 100).roundToInt() to (top * 100).roundToInt() })
        sketch.lines += Line(androidx.compose.ui.graphics.Color.Green, 0.1f, Offset(0.25f, 0.5f))
        repeat(4) { sketch.turn() }
        assertEquals(0.25f, sketch.lines.single().points.single().x, 0.001f)
        assertEquals(androidx.compose.ui.graphics.Color.White, shade(0.3f, 0f))
        assertEquals(androidx.compose.ui.graphics.Color.Black, shade(0.3f, 1f))
    }
}

/** Nobody closes the page of a friend. */
private object Open : Watched {
    override fun isShown() = true
}

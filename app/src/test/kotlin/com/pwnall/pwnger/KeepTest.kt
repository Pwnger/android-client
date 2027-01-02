package com.pwnall.pwnger

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import java.io.ByteArrayOutputStream
import java.io.File
import com.pwnall.pwnger.ui.Page
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import uniffi.msgr.Content

/** Attachments on the phone, verification at a meeting and the backup. */
class KeepTest : Stage() {
    private val only get() = core.talks.value!!.single()

    @Test
    fun `photo is blurred and attachments are saved`() {
        enter()
        val (friend, me) = meet("Борис")
        val picture = ByteArrayOutputStream().also { sunset(900, 600).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        friend.sendPhoto(me, null, picture, false)
        see("Фото размыто")
        shot("blurred")
        val out = File(app.cacheDir, "saved")
        hold("Фото размыто")
        tap("Сохранить на телефон")
        val asked = answer(served(out))
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, asked.action)
        assertTrue(asked.getStringExtra(Intent.EXTRA_TITLE)!!.endsWith(".jpg"))
        see("Этот файл уже не зашифрован")
        gone("Этот файл уже не зашифрован")
        assertEquals(0xFF.toByte() to 0xD8.toByte(), out.readBytes().let { it[0] to it[1] })
        // The second tap opens it in full, and it can be saved there too.
        tap("Фото размыто, нажмите, чтобы открыть")
        tap("Фото")
        until("photo full screen") { core.pages.last() as? Page.Photo }
        out.delete()
        tap("Сохранить на телефон")
        answer(Uri.parse("content://nobody/none"))
        see("Файл не прочитался или не записался")
        gone("Файл не прочитался")
        assertFalse(out.exists())
        // It disappears while being looked at, and the page goes with it.
        val open = core.pages.last() as Page.Photo
        core.session.value!!.removeLetter(open.chat, open.seq)
        until("page closed") { core.pages.last() as? Page.Chat }

        friend.speak(me, 2.0)
        hold("0:02")
        tap("Сохранить на телефон")
        answer(served(out))
        see("Этот файл уже не зашифрован")
        gone("Этот файл уже не зашифрован")
        assertEquals("RIFF", String(out.readBytes(), 0, 4))

        // Our camera: the picture passes neither through a file nor through other hands. And it can be a reply.
        pull("0:02", 400f)
        see("Не отвечать")
        choose("Фото")
        val chooser = camera { core.snapped = sunset(600, 800) }
        assertEquals(ShotActivity::class.java.name, chooser.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS, Intent::class.java)!!.single().let { (it as Intent).component!!.className })
        see("Повернуть")
        tap("Отправить")
        val seen = friend.hears(me) { (it.content as? Content.Photo)?.ready == true }
        assertTrue(seen.quote!!.content is Content.Voice)
        assertNull(core.snapped)
        gone("Не отвечать")
        // Without the blur a photo is seen at once.
        core.settings.blur = false
        friend.sendPhoto(me, null, picture, false)
        until("photo arrived") { core.session.value!!.messages(only.id, 50).filter { !it.outgoing && (it.content as? Content.Photo)?.ready == true }.takeIf { it.size == 1 } }
        // Began to write: the plus is gone, there is nothing to hit by mistake.
        see("Прикрепить")
        type("Сообщение", "а")
        until("plus gone") { screen.onAllNodes(androidx.compose.ui.test.hasContentDescription("Прикрепить")).fetchSemanticsNodes().isEmpty().takeIf { it } }
    }

    @Test
    fun `verification in person`() {
        enter()
        // We show, the other person takes it with the camera right from the screen.
        core.go(Page.Invite)
        type("Как назвать контакт", "Вера")
        tap("Создать ссылку")
        see("пусть собеседник наведёт камеру")
        val vera = friend()
        val s = core.session.value!!
        tap("Скопировать")
        val link = app.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        vera.join(s.liveCode(s.contacts().single().id, link), "Анна", true)
        until("we know Vera") { s.contacts().single().takeIf { it.verified } }
        assertTrue(vera.contacts().single().verified)
        back()
        tap("Вера")
        tap("Подробности")
        see("Контакт проверен")
        shot("verified")

        // We take it.
        val boris = friend()
        val theirs = boris.invite("Анна")
        core.go(Page.Open)
        tap("Камера или галерея")
        camera { core.scanned = boris.liveCode(theirs.contact, theirs.link) }
        type("Как назвать контакт", "Борис")
        tap("Принять")
        until("Boris knows us") { boris.contacts().single().takeIf { it.verified } }
        until("we know Boris") { s.contacts().first { it.name == "Борис" }.takeIf { it.verified } }

        // The same link, but sent: by itself it proves nothing.
        val gleb = friend()
        val sent = gleb.invite("Анна")
        core.visit()
        core.arrived = gleb.liveCode(sent.contact, sent.link)
        type("Как назвать контакт", "Глеб")
        tap("Принять")
        val anna = until("Gleb knows us") { gleb.contacts().single().takeIf { it.confirmed } }
        assertFalse(anna.verified)
        // The security code by camera: a foreign one does not match, the right one does.
        tap("Подробности")
        tap("Код безопасности")
        tap("Показать мой код")
        shot("code")
        tap("Считать код")
        val direct = camera { core.scanned = boris.safetyMark(boris.contacts().single().id) }
        assertEquals(ScanActivity::class.java.name, direct.component!!.className)
        see("Код НЕ совпал")
        assertFalse(s.contacts().first { it.name == "Глеб" }.verified)
        // A code of another kind is not a sign of somebody in the middle.
        tap("Считать код")
        camera { core.scanned = boris.invite("кто-то").link }
        see("Не удалось распознать")
        gone("Код НЕ совпал")
        // The person's own word is the last one: what the camera said before is over.
        tap("Код совпал")
        gone("Не удалось распознать")
        until("verified by ear") { s.contacts().first { it.name == "Глеб" }.takeIf { it.verified } }
        // The switch has to show it before it is pressed back.
        gone("Считать код")
        tap("Код совпал")
        tap("Считать код")
        camera { core.scanned = gleb.safetyMark(anna.id) }
        see("Код совпал")
        gone("Код НЕ совпал")
        until("verified") { s.contacts().first { it.name == "Глеб" }.takeIf { it.verified } }
    }

    @Test
    fun `backup copy`() {
        enter()
        val (friend, me) = meet("Борис")
        friend.sendText(me, null, "письмо до копии")
        see("письмо до копии")
        val group = core.session.value!!.run { createGroup("Поход", "Анна").also { callToGroup(it, contacts().single().id) } }
        until("invitation") { friend.groups().singleOrNull() }.let { friend.joinGroup(it.id, "Борис") }
        until("joined") { core.session.value!!.groups().single().takeIf { it.members.size == 2 } }
        val words = core.session.value!!.words(PASSWORD)
        settings()
        tap("Резервная копия")
        shot("backup")
        val copy = File(app.cacheDir, "copy.bin")
        // There are phones without a program that chooses a place for a file.
        shadowOf(app).checkActivities(true)
        tap("Сохранить копию")
        see("нечем открыть")
        gone("нечем открыть")
        shadowOf(app).checkActivities(false)
        tap("Сохранить копию")
        answer(Uri.parse("content://nobody/none"))
        see("Файл не прочитался или не записался")
        gone("Файл не прочитался или не записался")
        tap("Сохранить копию")
        answer(served(copy))
        see("Копия сохранена")
        assertEquals("nothing is left on the way", 0, File(app.cacheDir, "copies").list()!!.size)
        assertFalse("письмо до копии" in String(copy.readBytes()))

        fun over(file: Uri) {
            tap("Забыли пароль?")
            tap("Оставить старую базу")
            type("24 слова через пробел", words)
            tap("Есть файл резервной копии")
            answer(file)
            see("Файл выбран")
            type("Пароль", "пароль на новом")
            type("Пароль ещё раз", "пароль на новом")
        }
        settings()
        tap("Выйти")
        // Somebody's hand in the file: the copy does not open as a whole instead of "almost".
        val bad = File(app.cacheDir, "bad.bin").apply { writeBytes(copy.readBytes().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }) }
        // A cloud that is silent for ever does not hold the entrance: whoever gives it up is at the door again.
        // Even one that does not let itself be broken off.
        for (stubborn in listOf(false, true)) {
            val cloud = Uri.parse("content://cloud/$stubborn")
            val shut = CountDownLatch(1)
            shadowOf(app.contentResolver).registerInputStream(cloud, object : InputStream() {
                override fun read(): Int = shut.await().let { throw IOException() }
                override fun close() = if (stubborn) Unit else shut.countDown()
            })
            over(cloud)
            tap("Восстановить")
            assertFalse(core.entering)
            back()
            see("С возвращением")
            if (stubborn) {
                type("Пароль", "не тот пароль")
                tap("Открыть")
                see("Неверный пароль")
                shut.countDown()
            }
            assertTrue(shut.await(10, TimeUnit.SECONDS))
            until("nothing is left of it") { File(app.cacheDir, "copies").list()!!.isEmpty().takeIf { it } }
            // Its error came after it had been given up.
            screen.onNodeWithText(label(R.string.file_failed)).assertDoesNotExist()
        }
        over(served(bad))
        shot("restore")
        // The key of the keyboard and the button at once: the second one must not tell of a success.
        val go = screen.onNode(hasText("Восстановить") and hasClickAction()).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        screen.runOnUiThread { for (press in 1..2) assertTrue(go()) }
        until("refusal") { (core.session.value == null && !core.entering).takeIf { it } }
        see("копи")
        screen.onNodeWithText("Переписка вернулась").assertDoesNotExist()
        // The words are enough without a file, so a wrong one can be taken back.
        tap("Убрать")
        gone("Файл выбран")
        tap("Есть файл резервной копии")
        // The person goes away while it is being fetched: for how long, nobody has counted.
        val (slow, come) = Uri.parse("content://cloud/slow") to CountDownLatch(1)
        shadowOf(app.contentResolver).registerInputStream(slow, object : InputStream() {
            private val inside by lazy { come.await().let { copy.inputStream() } }
            override fun read() = inside.read()
            override fun read(to: ByteArray, at: Int, most: Int) = inside.read(to, at, most)
        })
        answer(slow)
        see("Файл выбран")
        core.settings.askAfter = 0
        tap("Восстановить")
        core.leave()
        core.enterScreen()
        come.countDown()
        until("asked again") { core.hidden.takeIf { it } }
        core.settings.askAfter = Settings.NEVER
        screen.runOnUiThread { core.uncover() }
        see("Переписка вернулась")
        tap("Борис")
        see("письмо до копии")
        // The connection to the contact comes up by itself.
        type("Сообщение", "письмо после")
        tap("Отправить")
        friend.hears(me, "письмо после")
        friend.sendText(me, null, "и ответ")
        see("и ответ")
        // Whoever was removed after the backup is in the list again: until it is confirmed, nothing goes to the group.
        back()
        tap("Поход")
        see("подтвердите список")
        shot("group-unsure")
        tap("Участники")
        tap("Список верный")
        gone("подтвердите список")
        assertFalse(core.session.value!!.groups().single { it.id == group }.unsure)
        back()
        type("Сообщение", "Снова вместе")
    }
}

package com.pwnall.pwnger

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.net.wifi.WifiManager
import android.view.View
import androidx.activity.ComponentDialog
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import com.google.zxing.qrcode.encoder.ByteMatrix
import com.pwnall.pwnger.ui.PASSWORD_STEP
import com.pwnall.pwnger.ui.Page
import java.io.File
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import uniffi.msgr.Content
import uniffi.msgr.Fate
import uniffi.msgr.Standing
import uniffi.msgr.allSmiles

/** A tone instead of a voice: 16 kHz, mono, 16 bit. */
fun tone(seconds: Double, loud: (Int) -> Double = { 0.4 + 0.6 * sin(it / 3000.0) }): ByteArray {
    val out = java.nio.ByteBuffer.allocate((seconds * 16_000).toInt() * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    var i = 0
    while (out.hasRemaining()) out.putShort((sin(i++ * 0.2) * 9000 * loud(i)).toInt().toShort())
    return out.array()
}

/** An address from the documentation range: there is no such bridge. */
private const val BRIDGE = "obfs4 192.0.2.55:38114 316E643333645F6D79216558614D3931657A5F5F cert=YXJlIGZyZXF1ZW50bHkgZnVsbCBvZiBsaXR0bGUgbWVzc2FnZXMgeW91IGNhbiBmaW5kLg iat-mode=0"

/** The recording button while voice is chosen. */
const val MIC = "Перейти к видеокружкам"

class AppTest : Stage() {
    @Test
    fun `login, lock and forgotten password`() {
        core.me.step = PASSWORD_STEP
        shot("start")
        type("Пароль", "коротко")
        tap("Создать")
        see("Нужно не меньше 8 символов")
        type("Пароль", PASSWORD)
        tap("Создать")
        see("Пароли не совпадают")
        tap("Показать пароль")
        type("Пароль ещё раз", PASSWORD)
        // Other apps read the screen through accessibility: they get dots until the person asks to see the password.
        fun heard(field: String) = screen.onNode(hasSetTextAction() and hasText(field)).fetchSemanticsNode().config.run {
            setOf(this[SemanticsProperties.EditableText].text, this[SemanticsProperties.InputText].text)
        }
        assertEquals(setOf("•".repeat(PASSWORD.length)), heard("Пароль"))
        assertEquals(setOf(PASSWORD), heard("Пароль ещё раз"))
        tap("Создать")
        see("Слова записаны")
        shot("words")
        val words = core.fresh!!
        assertEquals(24, words.split(' ').size)
        // The screen went off before they were written down: they come again.
        core.lock()
        see("С возвращением")
        type("Пароль", PASSWORD)
        tap("Открыть")
        see("Слова записаны")
        assertEquals(words, core.fresh)
        tap("Слова записаны")
        see("Пока никого")
        shot("empty")
        assertNull(core.fresh)

        core.lock()
        see("С возвращением")
        assertNull(core.session.value)
        type("Пароль", "не тот пароль")
        tap("Открыть")
        see("ароль")
        shot("wrong")
        type("Пароль", PASSWORD)
        tap("Открыть")
        see("Пока никого")
        assertNull("once is enough", core.fresh)

        settings()
        tap("Сменить пароль")
        type("Старый пароль", PASSWORD)
        type("Новый пароль", "новый пароль 2")
        type("Новый пароль ещё раз", "другой")
        tap("Сменить")
        see("Пароли не совпадают")
        type("Новый пароль ещё раз", "новый пароль 2")
        tap("Сменить")
        see("Пароль изменён")
        // For its few seconds the hint covers the line.
        gone("Пароль изменён")
        // Left and opened again before the answer: what is typed there now stays.
        tap("Сменить пароль")
        type("Старый пароль", "новый пароль 2")
        type("Новый пароль", "новый пароль 2")
        type("Новый пароль ещё раз", "новый пароль 2")
        tap("Сменить")
        until("being changed") { core.checks.value.takeIf { it == 1 } }
        back()
        tap("Сменить пароль")
        see("Пароль изменён")
        gone("Пароль изменён")
        see("Старый пароль")
        // Out of sight when the answer comes: the page does not wait with the passwords in it.
        type("Старый пароль", "новый пароль 2")
        type("Новый пароль", "новый пароль 2")
        type("Новый пароль ещё раз", "новый пароль 2")
        tap("Сменить")
        until("being changed") { core.checks.value.takeIf { it == 1 } }
        core.leave()
        until("changed") { core.checks.value.takeIf { it == 0 } }
        // Longer than a notice lasts.
        screen.mainClock.advanceTimeBy(10_000)
        core.enterScreen()
        gone("Старый пароль")
        see("Пароль изменён")
        gone("Пароль изменён")
        tap("Сменить пароль")
        // What is typed after the press would go with the page, so it is not taken.
        type("Старый пароль", "новый пароль 2")
        type("Новый пароль", "новый пароль 2")
        type("Новый пароль ещё раз", "новый пароль 2")
        tap("Сменить")
        until("being changed") { core.checks.value.takeIf { it == 1 } }
        type("Новый пароль ещё раз", "поправка")
        val typed = screen.onAllNodes(hasSetTextAction() and hasText("Новый пароль ещё раз")).fetchSemanticsNodes()
        typed.forEach { assertEquals("новый пароль 2".length, it.config[SemanticsProperties.EditableText].length) }
        // Whoever logs out before the answer still hears which password is right now.
        core.lock()
        see("С возвращением")
        see("Пароль изменён")
        type("Пароль", "новый пароль 2")
        tap("Открыть")
        see("Пока никого")
        settings()
        // The same if the answer has come under the curtain.
        val asked = core.settings.askAfter
        core.settings.askAfter = 0
        tap("Сменить пароль")
        type("Старый пароль", "новый пароль 2")
        type("Новый пароль", "новый пароль 2")
        type("Новый пароль ещё раз", "новый пароль 2")
        tap("Сменить")
        until("being changed") { core.checks.value.takeIf { it == 1 } }
        core.leave()
        until("changed") { core.checks.value.takeIf { it == 0 } }
        core.enterScreen()
        screen.waitForIdle()
        assertTrue(core.hidden)
        core.lock()
        see("Пароль изменён")
        core.settings.askAfter = asked
        type("Пароль", "новый пароль 2")
        tap("Открыть")
        see("Пока никого")
        settings()
        // A mistake on a page that has been left is nobody's business any more.
        tap("24 слова")
        type("Пароль", "не тот пароль")
        tap("Показать")
        until("being looked at") { core.checks.value.takeIf { it == 1 } }
        back()
        until("looked at") { core.checks.value.takeIf { it == 0 } }
        screen.waitForIdle()
        assertTrue(screen.onAllNodes(hasText("Неверный пароль")).fetchSemanticsNodes().isEmpty())
        tap("24 слова")
        type("Пароль", "новый пароль 2")
        tap("Показать")
        see(words.substringBefore(' '))
        // Whoever comes back is asked for the password again.
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        gone(words.substringBefore(' '))
        screen.onNode(hasText("Показать")).assertIsNotEnabled()
        back()

        tap("Выйти")
        tap("Забыли пароль?")
        tap("Оставить старую базу")
        type("24 слова через пробел", "это не слова")
        type("Пароль", PASSWORD)
        type("Пароль ещё раз", PASSWORD)
        tap("Восстановить")
        until("refusal in words") { core.session.value == null }
        type("24 слова через пробел", words)
        tap("Восстановить")
        see("Пока никого")
        // The previous database is set aside, not erased.
        assertTrue(File(app.noBackupFilesDir, "messages.old1").exists())
    }

    @Test
    fun `chat with a person`() {
        enter()
        val (friend, me) = meet("Борис")
        see("Здесь пока тихо")
        type("Сообщение", "Привет, Борис!")
        tap("Отправить")
        friend.hears(me, "Привет, Борис!")
        see("доставлено")
        friend.sendText(me, null, "Привет! Как дорога?")
        friend.sendText(me, null, "Мы уже на месте, ждём тебя у входа")
        // Both of them: the second one moves the first from under the finger.
        see("Как дорога?")
        see("ждём тебя у входа")

        // Reactions: long press, choice, the other side, removal.
        hold("Как дорога?")
        see("😢")
        shot("reactions")
        tap("Другие реакции")
        tap(allSmiles("ru").flatMap { it.all }.first { it.text == "🎉" }.name)
        fun reactions(s: uniffi.msgr.Session, chat: Long, text: String) = s.messages(chat, 50).first { (it.content as? Content.Text)?.text == text }.reactions
        until("reaction at the peer") { reactions(friend, me, "Привет! Как дорога?").singleOrNull()?.takeIf { it.emoji == "🎉" && !it.mine } }
        friend.react(me, friend.messages(me, 50).first { (it.content as? Content.Text)?.text == "Привет, Борис!" }.seq, "🔥")
        see("🔥")
        tap("Реакция: 🎉 1")
        until("reaction removed") { reactions(friend, me, "Привет! Как дорога?").isEmpty().takeIf { it } }
        hold("Мы уже на месте")
        tap("Скопировать")
        until("text in the clipboard") { app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.takeIf { "ждём тебя" in it } }
        gone("Скопировано")

        // Disappearing messages.
        tap("Подробности")
        tap("Удалять после прочтения")
        shot("fading-menu")
        tap("1 день")
        until("timer at the peer") { friend.timer(me).takeIf { it == 86_400 } }
        shot("fading-choice")
        back()
        see("Вы: Исчезающие сообщения: 1 день")
        friend.sendText(me, null, "А это завтра исчезнет")
        see("А это завтра исчезнет")
        see("Исчезнет: 1 день")
        until("timer started") { core.session.value!!.messages(core.talks.value!!.single().id, 1).single().dueMs }
        shot("fading")
        friend.setTimer(me, 0)
        see("Борис: Исчезающие сообщения выключены")

        // Voice.
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val mic = Mic()
        press(MIC)
        until("recording is on") { mic.at.takeIf { it > 100_000 } }
        shot("record")
        release()
        val heard = friend.hears(me) { (it.content as? Content.Voice)?.ready == true }.content as Content.Voice
        assertTrue(friend.voice(heard.blob).isNotEmpty())
        tap("Воспроизвести")

        // The finger took the recording up: from here it goes on by itself. Minimised, it waits for a decision and is not sent.
        press(MIC)
        slide(Offset(0f, -400f))
        release()
        see("Остановить")
        val before = mic.at
        until("recording is on") { mic.at.takeIf { it > before + 50_000 } }
        shot("record-locked")
        away()
        // The recording that is still being closed has the same button.
        gone("Остановить")
        see("Отменить запись")
        shot("record-review")
        assertEquals(1, core.session.value!!.messages(core.talks.value!!.single().id, 50).count { it.content is Content.Voice })
        tap("Отменить запись")
        see("Сообщение")

        // Photo: a big one is first scaled down by the system.
        val picture = File(app.cacheDir, "sunset.png")
        val big = sunset(3000, 2000)
        picture.outputStream().use { big.compress(Bitmap.CompressFormat.PNG, 100, it) }
        choose("Фото")
        answer(served(picture))
        see("Повернуть")
        tap("Отправить")
        val seen = friend.hears(me) { (it.content as? Content.Photo)?.ready == true }.content as Content.Photo
        assertTrue(friend.photo(seen.blob).width <= 2048)
        // Red stayed red: the core and Android use different colour orders.
        val shown = until("we have the photo") { (core.talks.value!!.single().last!!.content as? Content.Photo)?.let { runBlocking { core.picture(it.blob, ENTIRE) } } }
        val point = shown.asAndroidBitmap().getPixel(shown.width / 2, shown.height / 2)
        assertTrue("colour ${Integer.toHexString(point)}", Color.red(point) > Color.blue(point) + 60)
        see("Фото")
        friend.sendText(me, null, "Красота")
        see("Красота")
        shot("chat")
        // The first tap removes the blur, the second opens it in full.
        tap("Фото размыто, нажмите, чтобы открыть")
        tap("Фото")
        until("photo full screen") { (core.pages.last() as? Page.Photo) }
        shot("photo")
        back()

        // Unfinished text survives leaving the screen.
        type("Сообщение", "недописанное")
        until("draft in the database") { core.session.value!!.draft(core.talks.value!!.single().id).takeIf { it.words.text == "недописанное" } }
        tap("Назад")
        see("Красота")
        shot("home")
        tap("Борис")
        see("недописанное")

        tap("Подробности")
        tap("Код безопасности")
        until("code") { friend.safetyCode(me) }.let { see(it) }
        shot("code-sheet")
        screen.onNode(isToggleable() and hasText("Код совпал")).performScrollTo().performClick()
        // The shield next to the name has become a lock, and the lock opens the same window.
        see("Контакт проверен")
        fun dismiss() {
            screen.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
            gone("Код безопасности")
        }
        dismiss()
        tap("Код безопасности")
        see("Код безопасности")
        dismiss()
        shot("person")
        tap("Переименовать")
        assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, ShadowDialog.getLatestDialog().window!!.decorView.importantForAutofill)
        type("Как назвать контакт", " ")
        tap("Сохранить")
        gone("Как назвать контакт")
        assertTrue(core.talks.value!!.any { it.name == "Борис" })
        tap("Переименовать")
        type("Как назвать контакт", "Борис с работы")
        tap("Сохранить")
        until("name") { core.talks.value!!.find { it.name == "Борис с работы" } }
        // Nothing from a blocked person is shown, until we want it again.
        tap("Заблокировать")
        shot("block")
        see("Ничего от этого человека")
        tap("Заблокировать")
        see("Вы заблокировали этого человека")
        friend.sendText(me, null, "Ты где?")
        until("it is taken from them") { friend.messages(me, 1).single().takeIf { it.fate == Fate.DELIVERED } }
        back()
        shot("blocked")
        gone("Ты где?")
        tap("Разблокировать")
        see("Сообщение")
        tap("Подробности")
        tap("Заблокировать")
        see("Ничего от этого человека")
        tap("Заблокировать")
        see("Вы заблокировали этого человека")
        settings()
        shot("blocked-settings")
        tap("Заблокированные")
        see("Борис с работы")
        shot("blocked-people")
        tap("Разблокировать: Борис с работы")
        see("Вы никого не заблокировали")
        core.visit(core.talks.value!!.single().id)
        tap("Подробности")
        see("Заблокировать")
        tap("Пожаловаться")
        see("abuse-pwnger@pwn-all.com")
        shot("report")
        tap("Написать письмо")
        assertEquals("mailto:abuse-pwnger@pwn-all.com?subject=Pwnger", shadowOf(app).nextStartedActivity.dataString)
        tap("Удалить контакт")
        shot("sure")
        tap("Удалить")
        see("Пока никого")
    }

    @Test
    fun `invitation and links`() {
        enter()
        tap("Новая беседа")
        shot("menu")
        tap("Пригласить")
        type("Как назвать контакт", "Вера")
        tap("Создать ссылку")
        see("Поделиться")
        shot("invite")
        tap("Скопировать")
        see("Скопировано")
        val link = app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        assertTrue(ours(link))
        tap("Поделиться")
        assertEquals(Intent.ACTION_CHOOSER, shadowOf(screen.activity).nextStartedActivity.action)
        // Another page over it does not lose the invitation.
        screen.runOnUiThread { core.go(Page.Open) }
        see("Вставить")
        back()
        see("Скопировать")
        val friend = friend()
        friend.join(link, "Анна", false)
        back()
        see("Код не сверен")
        // The clipboard is cleared together with locking.
        core.lock()
        assertNull(app.getSystemService(ClipboardManager::class.java).primaryClip)
        type("Пароль", PASSWORD)
        tap("Открыть")
        see("Вера")

        tap("Новая беседа")
        tap("Открыть ссылку или код")
        tap("Вставить")
        see("В буфере нет ничего подходящего")
        // While it lies over the page, a touch may miss the button.
        gone("В буфере нет ничего подходящего")
        val other = friend().invite("Анна").link
        app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", " $other "))
        tap("Вставить")
        see(other.take(40))
        // The same code from a picture.
        val picture = File(app.cacheDir, "code.png")
        picture.outputStream().use { drawn(qr(other)!!).compress(Bitmap.CompressFormat.PNG, 100, it) }
        type("Ссылка", "")
        tap("Камера или галерея")
        val asked = answer(Intent().setData(served(picture)))
        see(other.take(40))
        shot("open")
        // The same system choice holds our camera, and there is no other way to it.
        assertEquals(Intent.ACTION_CHOOSER, asked.action)
        val cameras = asked.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS, Intent::class.java)!!
        assertEquals(ScanActivity::class.java.name, cameras.single().component!!.className)
        type("Ссылка", "")
        tap("Камера или галерея")
        camera { core.scanned = other }
        see(other.take(40))
        // Another app in the same choice cannot slip in its own code this way.
        tap("Камера или галерея")
        answer(Intent().putExtra("code", other))
        see("На картинке нет подходящего кода")
        gone("На картинке нет подходящего кода")
        type("Ссылка", "msgr:2:это не ссылка")
        type("Как назвать контакт", "Некто")
        tap("Принять")
        until("stayed in place") { core.pages.last() as? Page.Open }
    }

    @Test
    fun `group and channel`() {
        enter()
        val (boris, me) = meet("Борис")
        back()
        tap("Новая беседа")
        tap("Новая группа")
        type("Название", "Поход")
        type("Ваше имя в группе", "Анна")
        shot("group-new")
        tap("Создать")
        tap("Позвать: Борис")
        val group = until("invitation") { boris.groups().find { it.standing == Standing.INVITED } }
        see("Ещё не в группе")
        boris.joinGroup(group.id, "Борис")
        until("joined") { boris.groups().find { it.standing == Standing.MEMBER } }
        see("2 участника")
        shot("group")
        back()
        type("Сообщение", "Выходим в семь")
        tap("Отправить")
        boris.hears(group.id, "Выходим в семь")
        boris.sendText(group.id, null, "Возьму палатку")
        see("Возьму палатку")
        shot("group-chat")
        tap("Подробности")
        tap("Написать лично: Борис")
        until("private chat") { (core.pages.last() as? Page.Chat)?.takeIf { it.id == core.talks.value!!.first { t -> t.name == "Борис" }.id } }
        back()
        tap("Поход")
        tap("Подробности")
        tap("Заблокировать")
        see("Ничего от этого человека")
        tap("Заблокировать")
        until("blocked in the group") { (core.talks.value!!.first { it.name == "Поход" } as Talk.Crowd).group.members.find { it.blocked } }
        tap("Разблокировать")
        gone("Вы заблокировали этого человека")
        tap("Убрать из группы: Борис")
        tap("Убрать")
        until("removed") { boris.groups().find { it.standing == Standing.OUT } }
        tap("Распустить группу")
        tap("Распустить")
        until("disbanded") { (core.talks.value!!.first { it.name == "Поход" } as Talk.Crowd).takeIf { it.group.standing == Standing.OUT } }
        tap("Удалить группу")
        tap("Удалить")
        gone("Поход")

        // Now we are the ones invited.
        val theirs = boris.createGroup("Дача", "Борис")
        boris.callToGroup(theirs, me)
        tap("Дача")
        see("Борис зовёт в группу")
        shot("group-answer")
        type("Ваше имя в группе", "Аня")
        tap("Вступить")
        until("we are inside") { boris.groups().first { it.id == theirs }.members.takeIf { it.size == 2 } }
        see("Сообщение")
        back()
        val next = boris.createGroup("Работа", "Борис")
        boris.callToGroup(next, me)
        tap("Работа")
        tap("Отказаться")
        gone("Работа")
        // Taken back while we look at it: there is nothing left to answer.
        val short = boris.createGroup("Спор", "Борис")
        boris.callToGroup(short, me)
        tap("Спор")
        see("Борис зовёт в группу")
        boris.leaveGroup(short)
        until("page closed") { (core.pages.last() == Page.Home).takeIf { it } }

        // Channels: our own and another's.
        tap("Новая беседа")
        tap("Новый канал")
        type("Название", "Новости двора")
        tap("Создать")
        see("Поделиться")
        shot("channel")
        val link = core.session.value!!.channels().single().link
        back()
        type("Сообщение", "Завтра субботник")
        tap("Отправить")
        val feed = boris.follow(link)
        boris.hears(feed, "Завтра субботник")
        // How many have seen it is counted, and nobody is named. Reactions wait for the owner's word.
        see("Просмотры: 0")
        val post = boris.messages(feed, 1).single().seq
        boris.markRead(feed, post, post, listOf(post))
        see("Просмотры: 1")
        tap("Подробности")
        tap("Разрешить читателям реакции")
        until("the readers may") { core.session.value!!.channels().single().reactions.takeIf { it } }
        shot("channel-owner")
        back()
        hold("Завтра субботник")
        tap("Другие реакции")
        see("🌹")
        shot("channel-reactions")
        tap("👍")
        until("the reader may react") { boris.messages(feed, 1).single().open.takeIf { it } }
        boris.react(feed, post, "👍")
        see("Реакция: 👍 2")
        hold("Завтра субботник")
        tap("Закрепить сообщение")
        see("Закреплённое сообщение")
        until("the reader has the pin") { boris.pinned(feed).takeIf { it.size == 1 } }
        shot("channel-counts")
        back()
        val far = boris.createChannel("Погода")
        boris.sendText(far, null, "Ночью мороз")
        core.arrived = boris.channels().first { it.id == far }.link
        tap("Принять")
        see("Ночью мороз")
        see("Писать здесь может только владелец канала")
        shot("channel-read")
        // The owner hears that somebody has seen it, and not who.
        until("counted") { boris.messages(far, 1).single().takeIf { it.views == 1 } }
        // A message can be copied, but not marked with a reaction before the owner lets.
        hold("Ночью мороз")
        see("Скопировать")
        assertTrue(screen.onAllNodes(hasText("👍")).fetchSemanticsNodes().isEmpty())
        tap("Скопировать")
        see("Скопировано")
        gone("Скопировано")
        tap("Подробности")
        tap("Удалить канал")
        tap("Удалить")
        gone("Погода")
        shot("home-full")
    }

    @Test
    @Config(qualifiers = "ru-w411dp-h891dp-night-xxhdpi")
    fun `connection, neighbours and settings in the dark theme`() {
        shot("start-night")
        enter()
        tap("Связь и настройки")
        tap("Переподключиться")
        see("Начинаем заново по вашей просьбе")
        see("На связи")
        shot("link-night")
        tap("Мосты, ящик и страны")
        see("Мосты Tor")
        shot("network-night")
        tap("Для входа")
        tap("5 глаз")
        see("🇳🇿 Новая Зеландия")
        shot("eyes-night")
        tap("Исключить")
        type("Найти страну", "герм")
        tap("🇩🇪 Германия")
        type("Найти страну", "us")
        tap("🇺🇸 Соединенные Штаты")
        shot("countries-night")
        tap("Готово")
        gone("Найти страну")
        type("Мосты Tor", BRIDGE)
        tap("Сохранить")
        see("Эта сборка не умеет такие мосты: obfs4")
        assertEquals(listOf("AU", "CA", "DE", "GB", "NZ"), core.session.value!!.network().avoidEntry)
        type("Мосты Tor", "что")
        tap("Сохранить")
        see("Не удалось распознать")
        gone("Не удалось распознать")
        // The mailbox and the bridges have the same icon: whatever is found goes to its place by itself.
        tap("Камера или галерея")
        camera { core.scanned = BRIDGE.replace("192.0.2.55", "192.0.2.7") }
        see("192.0.2.7")
        // Leaving the page without the button keeps the changes too.
        type("Мосты Tor", BRIDGE.replace("192.0.2.55", "192.0.2.7"))
        // The code of the Tor Project is a list in brackets, and it comes beside what is there.
        tap("Камера или галерея")
        camera { core.scanned = "['${BRIDGE.replace("192.0.2.55", "192.0.2.8")}', '${BRIDGE.replace("192.0.2.55", "192.0.2.9")}']" }
        see("192.0.2.9")
        back()
        until("bridges saved") { core.session.value!!.network().bridges.lines().takeIf { it.size == 3 && "192.0.2.7" in it[0] && "192.0.2.9" in it[2] } }
        // And so does a lock while it is open.
        tap("Мосты, ящик и страны")
        see("192.0.2.9")
        type("Мосты Tor", BRIDGE.replace("192.0.2.55", "192.0.2.10"))
        core.lock()
        type("Пароль", PASSWORD)
        tap("Открыть")
        until("the last bridge saved") { core.session.value?.network()?.bridges?.takeIf { "192.0.2.10" in it } }
        tap("Связь и настройки")
        tap("Без интернета")
        gone("Эта сборка не умеет такие мосты: obfs4")
        shot("nearby-night")
        shadowOf(app).grantPermissions(*nearbyPermissions.toTypedArray())
        // Neighbours are found over both radios: whichever is off is offered, one after the other.
        shadowOf(app.getSystemService(BluetoothManager::class.java).adapter).setEnabled(false)
        shadowOf(app.getSystemService(WifiManager::class.java)).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        tap("Обмен с устройствами рядом")
        assertEquals(BluetoothAdapter.ACTION_REQUEST_ENABLE, answer(null as Intent?).action)
        assertEquals(android.provider.Settings.Panel.ACTION_WIFI, answer(null as Intent?).action)
        until("mode on") { core.status.value?.takeIf { it.offline } }
        // Without Bluetooth: its own permission, and Wi-Fi again if it is off.
        tap("Сеть из телефонов по Wi-Fi")
        allow(wanderPermissions[0], false)
        see("Без разрешений телефон не увидит соседей")
        assertFalse(core.settings.wander)
        tap("Сеть из телефонов по Wi-Fi")
        shadowOf(app).grantPermissions(*wanderPermissions.toTypedArray())
        allow(wanderPermissions[0], true)
        assertEquals(android.provider.Settings.Panel.ACTION_WIFI, answer(null as Intent?).action)
        assertTrue(core.settings.wander)
        tap("Раздаёт и подключается по очереди")
        tap("Всегда раздаёт")
        assertEquals(Role.SHARE.ordinal, core.settings.role)
        see("письма идут через него между двумя сетями сразу")
        core.gathering.value = Gathering(R.string.wander_sharing, 2)
        see("Подключено телефонов: 2")
        core.gathering.value = Gathering(R.string.wander_looking, refusal = 2)
        see("Телефон отказал, код 2")
        shot("wander-night")
        // Each way works without the other, and the last one to go takes the exchange along.
        assertTrue(core.settings.bluetooth)
        tap("Обмен с устройствами рядом")
        assertFalse(core.settings.bluetooth)
        assertTrue(core.status.value!!.offline)
        tap("Сеть из телефонов по Wi-Fi")
        until("mode off") { core.status.value?.takeIf { !it.offline } }
        tap("Сеть из телефонов по Wi-Fi")
        assertEquals(android.provider.Settings.Panel.ACTION_WIFI, answer(null as Intent?).action)
        until("mode on") { core.status.value?.takeIf { it.offline } }
        assertFalse(core.settings.bluetooth)
        tap("Обмен с устройствами рядом")
        assertEquals(BluetoothAdapter.ACTION_REQUEST_ENABLE, answer(null as Intent?).action)
        assertEquals(android.provider.Settings.Panel.ACTION_WIFI, answer(null as Intent?).action)
        assertTrue(core.settings.bluetooth)
        tap("Сеть из телефонов по Wi-Fi")
        assertFalse(core.settings.wander)
        assertTrue(core.status.value!!.offline)
        tap("Делиться интернетом с людьми рядом")
        until("sharing") { core.status.value?.takeIf { it.share } }
        val file = File(app.cacheDir, "letters.bin")
        tap("Сохранить пачку")
        answer(served(file))
        see("Пачка сохранена")
        gone("Пачка сохранена")
        assertTrue(file.length() > 0)
        tap("Открыть пачку")
        answer(served(file))
        see("Писем вам")
        gone("Писем вам")
        tap("Открыть пачку")
        answer(served(File(app.cacheDir, "нет такого")))
        see("Файл не прочитался")
        settings()
        shot("settings-night")
        tap("Спрашивать пароль или отпечаток")
        shot("select-night")
        tap("15 мин")
        assertEquals(15, core.settings.askAfter)
        tap("Выходить при блокировке экрана")
        assertTrue(core.settings.lockWithScreen)
        // Killed after both ways had been switched off, but before the database heard of it.
        core.settings.bluetooth = false
        core.lock()
        type("Пароль", PASSWORD)
        tap("Открыть")
        until("sharing off") { core.status.value?.takeIf { !it.offline } }
        assertFalse(core.settings.bluetooth)
        settings()
        tap("Уведомлять о новых сообщениях")
        assertFalse(core.settings.notify)
        // Turned off in the phone itself: the switch leads there.
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        shadowOf(app.getSystemService(android.os.PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, false)
        screen.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        tap("Уведомлять о новых сообщениях")
        assertEquals(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(screen.activity).nextStartedActivity.action)
        tap("Язык")
        assertNotNull(shadowOf(screen.activity).nextStartedActivity)
        tap("Работать во сне телефона")
        assertNotNull(shadowOf(screen.activity).nextStartedActivity)
        assertEquals(15, Settings(app).askAfter)
        core.visit()
        val (friend, me) = meet("Борис")
        friend.sendText(me, null, "Доброй ночи")
        see("Доброй ночи")
        type("Сообщение", "И тебе спокойной!")
        tap("Отправить")
        see("доставлено")
        shot("chat-night")
        back()
        shot("home-night")
    }

    private fun drawn(code: ByteMatrix): Bitmap {
        val cell = 6
        val side = (code.width + 8) * cell
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        out.eraseColor(-1)
        for (y in 0 until side) for (x in 0 until side) {
            val (cx, cy) = x / cell - 4 to y / cell - 4
            if (cx in 0 until code.width && cy in 0 until code.width && code.get(cx, cy).toInt() == 1) out.setPixel(x, y, 0xFF000000.toInt())
        }
        return out
    }
}

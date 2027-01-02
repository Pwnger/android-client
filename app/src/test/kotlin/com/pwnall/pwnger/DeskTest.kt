package com.pwnall.pwnger

import android.content.Intent
import android.os.Looper
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.insert
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.Lifecycle
import com.pwnall.pwnger.ui.Look
import com.pwnall.pwnger.ui.Page
import com.pwnall.pwnger.ui.sent
import com.pwnall.pwnger.ui.switch
import com.pwnall.pwnger.ui.words
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import uniffi.msgr.Content
import uniffi.msgr.Mark
import uniffi.msgr.Words

/** Replies, search, pinned and hidden chats. */
class DeskTest : Stage() {
    private val only get() = core.talks.value!!.single()

    private fun bold(start: Int, end: Int, strike: Boolean = false, underline: Boolean = false) = Mark(start, end, true, false, underline, strike, false)

    @Test
    fun `selected words change their look`() {
        val field = TextFieldState("Завтра в семь", TextRange(0, 6))
        field.switch(Look.Bold)
        assertEquals(listOf(bold(0, 6)), field.words.marks)
        // Letters typed inside belong to the word, those at its edges do not, and what is deleted takes its look along.
        field.edit { insert(6, "!"); insert(3, "и"); insert(0, "Да, ") }
        assertEquals(Words("Да, Завитра! в семь", listOf(bold(4, 11))), field.words)
        field.edit { delete(7, 8); selection = TextRange(6, 10) }
        field.switch(Look.Strike)
        field.switch(Look.Underline)
        assertEquals(listOf(bold(4, 6), bold(6, 10, strike = true, underline = true)), field.words.marks)
        // Part of the selection has it: all get it. All have it: it goes.
        field.edit { selection = TextRange(0, 10) }
        field.switch(Look.Strike)
        field.switch(Look.Strike)
        field.switch(Look.Underline)
        field.switch(Look.Underline)
        assertEquals(listOf(bold(4, 10)), field.words.marks)
        // What has been typed while the letter was being sent stays, with its look.
        val sent = Core.Flight(field.words).apply { gone = true }
        field.edit { append(" и ещё"); selection = TextRange(length - 3, length) }
        field.switch(Look.Bold)
        field.sent(sent)
        assertEquals(Words(" и ещё", listOf(bold(3, 6))), field.words)
        field.edit { replace(0, length, "") }
        assertEquals(Words(""), field.words)
    }

    @Test
    fun `emphasis and links`() {
        enter()
        val (friend, me) = meet("Борис")
        // The look alone is worth keeping, and the draft comes back with it.
        val words = Words("Только не в семь", listOf(bold(7, 9), bold(12, 16, underline = true)))
        type("Сообщение", words.text)
        back()
        until("draft") { core.session.value!!.draft(only.id).words.takeIf { it.text == words.text } }
        core.keepDraft(only.id, words)
        until("draft with its look") { core.session.value!!.draft(only.id).words.takeIf { it == words } }
        tap("Борис")
        see(words.text)
        shot("emphasis")
        tap("Отправить")
        assertEquals(words, (friend.hears(me, words.text).content as Content.Text).words)
        see(words.text)

        // A link only asks, and what it asks about is the address, not what is written.
        friend.sendText(me, null, "https://пример.рф")
        see("https://пример.рф")
        hold("https://пример.рф")
        tap("Скопировать")
        gone("Скопировать")
        val letter = screen.onNode(hasText("https://пример.рф"), useUnmergedTree = true)
        letter.performTouchInput { click(center) }
        see("https://xn--e1afmkfd.xn--p1ai/")
        see("Название сайта: пример.рф")
        shot("link")
        tap("Отмена")
        gone("Название сайта")
        assertNull(shadowOf(screen.activity).nextStartedActivity)
        letter.performTouchInput { click(center) }
        tap("Открыть")
        val opened = until("the browser") { shadowOf(screen.activity).nextStartedActivity }
        assertEquals("https://xn--e1afmkfd.xn--p1ai/" to Intent.ACTION_VIEW, opened.dataString to opened.action)
        // Compose takes no more than 32 actions for a letter, and a program that reads the screen asks for them.
        friend.sendText(me, null, (1..40).joinToString(" ") { "https://$it.a.org" })
        see("https://1.a.org")
        val actions = screen.onNode(hasText("https://1.a.org", substring = true)).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals((1..20).map { "https://$it.a.org/" }, actions.map { it.label })
        // Our own link needs no browser.
        friend.sendText(me, null, friend.invite("Вера").link)
        until("the invitation") { only.last?.content.let { it as? Content.Text }?.links?.singleOrNull()?.takeIf { it.own } }
        screen.onNode(hasText("msgr:2:", substring = true), useUnmergedTree = true).performTouchInput { click(center) }
        until("page of the link") { core.pages.last() as? Page.Follow }
    }

    @Test
    fun `replies and search`() {
        enter()
        val (friend, me) = meet("Борис")
        friend.sendText(me, null, "Где ключи от дачи?")
        // Touched slightly: this is no reply yet.
        pull("Где ключи", 60f)
        assertTrue(screen.onAllNodes(hasText("Отправить")).fetchSemanticsNodes().isEmpty())
        pull("Где ключи", 400f)
        see("Не отвечать")
        shot("replying")
        tap("Не отвечать")
        pull("Где ключи", -400f)
        type("Сообщение", "Под ковриком")
        tap("Отправить")
        val heard = friend.hears(me, "Под ковриком")
        assertEquals("what has gone is no draft any more", "", core.session.value!!.draft(only.id).words.text)
        assertEquals("Где ключи от дачи?", (heard.quote!!.content as Content.Text).text)
        assertTrue(heard.quote!!.outgoing)
        // A reply to an old message: a tap on the quote scrolls to it.
        val first = friend.messages(me, 50).first { (it.content as? Content.Text)?.text == "Где ключи от дачи?" }.seq
        back()
        repeat(150) { friend.sendText(me, null, "Письмо $it") }
        friend.sendText(me, first, "Ключи нашлись")
        until("all letters") { only.takeIf { it.unread == 151 } }
        tap("Борис")
        see("Ключи нашлись")
        shot("replies")
        assertTrue(screen.onAllNodes(hasText("Под ковриком")).fetchSemanticsNodes().isEmpty())
        tap("К исходному сообщению")
        see("Под ковриком")

        // The search inside a chat.
        tap("Поиск")
        type("Поиск", "КЛЮЧИ")
        see("1/2")
        shot("search-chat")
        tap("Раньше")
        see("2/2")
        see("Где ключи от дачи?")
        tap("Позже")
        see("1/2")
        type("Поиск", "такого нет")
        see("Ничего не нашлось")
        // Found as soon as it comes.
        friend.sendText(me, null, "Такого нет больше нигде")
        see("1/1")
        tap("Закрыть")
        see("В сети")
        // A look at another page loses neither the letter being answered nor the place in the chat.
        core.session.value!!.sendText(only.id, null, "Последнее слово за нами")
        see("Последнее слово за нами")
        pull("Последнее слово", 400f)
        see("Не отвечать")
        tap("Поиск")
        type("Поиск", "Письмо 40")
        see("1/1")
        until("old letter") { screen.onAllNodes(hasText("Письмо 40") and !hasSetTextAction()).fetchSemanticsNodes().firstOrNull() }
        tap("Закрыть")
        core.go(Page.About(only.id))
        see("Удалить контакт")
        // Left twice, the page still slides out whole and not as an empty sheet.
        repeat(2) { away(); screen.waitForIdle() }
        screen.mainClock.autoAdvance = false
        core.back()
        screen.mainClock.advanceTimeBy(64)
        assertTrue(screen.onAllNodes(hasText("Удалить контакт")).fetchSemanticsNodes().isNotEmpty())
        screen.mainClock.autoAdvance = true
        see("Не отвечать")
        see("Письмо 40")
        tap("Не отвечать")

        // The search through all: a found message opens its place in the chat.
        back()
        tap("Поиск")
        type("Поиск", "ковриком")
        see("Вы: Под ковриком")
        shot("search")
        tap("Вы: Под ковриком")
        assertTrue((core.pages.last() as Page.Chat).at != null)
        see("Под ковриком")
        // Once is enough: back from another page, the chat stays where it was left.
        core.session.value!!.sendText(only.id, null, "И ещё одно")
        see("И ещё одно")
        core.go(Page.About(only.id))
        see("Удалить контакт")
        back()
        see("И ещё одно")
        back()
        type("Поиск", "бор")
        tap("Борис")
        until("chat by name") { (core.pages.last() as? Page.Chat)?.takeIf { it.at == null } }
    }

    @Test
    fun `pinned and hidden chats`() {
        enter()
        val (friend, me) = meet("Борис")
        back()
        meet("Вера")
        back()
        fun names() = core.talks.value!!.map { it.name }
        assertEquals(listOf("Борис", "Вера"), names())
        hold("Вера")
        shot("chat-menu")
        tap("Закрепить")
        until("pinned") { names().takeIf { it.first() == "Вера" } }
        shot("pinned")

        hold("Борис")
        tap("Скрыть чат")
        type("Пароль чата", "12345")
        tap("Скрыть чат")
        see("Слишком коротко. Нужно символов: 6")
        type("Пароль чата", "сиреневый")
        type("Пароль ещё раз", "другой")
        tap("Скрыть чат")
        see("Пароли не совпадают")
        type("Пароль ещё раз", "сиреневый")
        shot("hide")
        tap("Скрыть чат")
        until("hidden") { names().takeIf { it == listOf("Вера") } }
        // Messages come, but not a word about them.
        val notes = shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        friend.sendText(me, null, "тайное письмо")
        until("letter arrived") { friend.messages(me, 1).single().takeIf { it.fate == uniffi.msgr.Fate.DELIVERED } }
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertFalse(notes.allNotifications.any { it.extras.getString("android.title") == "Новое сообщение" })
        tap("Поиск")
        type("Поиск", "тайное")
        see("Ничего не нашлось")

        type("Поиск", "сиреневый")
        see("Скрытый чат")
        shot("revealed")
        type("Поиск", "тайное")
        tap("тайное письмо")
        val secret = until("chat open") { core.pages.last() as? Page.Chat }.id
        val seq = core.session.value!!.messages(secret, 1).single().seq
        // A link and a set out of its letters go with it.
        screen.runOnUiThread {
            core.go(Page.Follow(secret, "msgr:тайное"))
            core.shared = Shared("набор", emptyList(), null, from = secret to seq)
            core.go(Page.Share)
        }
        // Left the screen: hidden again, from an open page too.
        away()
        assertEquals(listOf("Вера"), names())
        assertEquals(Page.Home, core.pages.last())
        assertNull(core.shared)
        until("core forgot the password") { core.session.value!!.contacts().takeIf { it.size == 1 } }

        // Show always.
        tap("Поиск")
        type("Поиск", "сиреневый")
        hold("Борис")
        tap("Больше не скрывать")
        back()
        away()
        until("visible") { names().takeIf { "Борис" in it } }

        // The password is forgotten: such chats can only be deleted.
        hold("Вера")
        tap("Скрыть чат")
        type("Пароль чата", "забытый пароль")
        type("Пароль ещё раз", "забытый пароль")
        tap("Скрыть чат")
        until("hidden") { names().takeIf { it == listOf("Борис") } }
        // Typed after the press, and the chat is closed before the letter has gone: only the new words are kept.
        val boris = core.session.value!!.contacts().first { it.name == "Борис" }.id
        var rest: Words? = null
        core.scope.launch {
            val sending = async(start = CoroutineStart.UNDISPATCHED) { core.send(boris, null, Words("ушло")) }
            core.keepDraft(boris, Words("ушло, а это нет", listOf(Mark(2, 9, true, false, false, false, false))))
            // Opened again before that, the chat shows no more either.
            val early = async(start = CoroutineStart.UNDISPATCHED) { core.draft(boris) }
            sending.await()
            rest = core.draft(boris).takeIf { it == early.await() }
        }
        until("the rest") { rest?.takeIf { it == Words(", а это нет", listOf(Mark(0, 5, true, false, false, false, false))) } }
        // Nor if the database is locked before the letter has gone.
        screen.runOnUiThread {
            core.scope.launch(start = CoroutineStart.UNDISPATCHED) { core.send(boris, null, Words("и это")) }
            core.keepDraft(boris, Words("и это, но не то"))
            core.lock()
        }
        type("Пароль", PASSWORD)
        tap("Открыть")
        until("open") { core.session.value }
        rest = null
        core.scope.launch { rest = core.draft(boris) }
        until("the rest after the lock") { rest?.takeIf { it == Words(", но не то") } }
        // The same in the database, if the program is left before that and never comes back.
        rest = null
        screen.runOnUiThread {
            core.scope.launch(start = CoroutineStart.UNDISPATCHED) {
                core.send(boris, null, Words(", но не то"))
                rest = core.ask(core.lane) { it.draft(boris).words }
            }
            core.keepDraft(boris, Words(", но не то, а это"))
            core.leave()
            core.enterScreen()
        }
        until("the rest in the database") { rest?.takeIf { it == Words(", а это") } }
        // Another text in its place may begin with the same letters, and it stays whole.
        rest = null
        core.scope.launch {
            val sending = async(start = CoroutineStart.UNDISPATCHED) { core.send(boris, null, Words("Но")) }
            for (typed in listOf("Н", "Но", "Ноябрь")) core.keepDraft(boris, Words(typed))
            rest = sending.await()?.rest(Words("Ноябрь")).takeIf { it == core.draft(boris) }
        }
        until("the other text") { rest?.takeIf { it == Words("Ноябрь") } }
        core.keepDraft(boris, Words(""))
        // Neither sent nor written, as when the storage is full, the text is kept until the chat itself is deleted.
        var sent: Boolean? = null
        var left: String? = null
        core.scope.launch { sent = core.send(99, null, Words("недописанное")) != null; left = core.draft(99)?.text }
        until("not sent and not lost") { left?.takeIf { sent == false && it == "недописанное" } }
        // It may be deleted while the text is still on its way: nothing comes back then.
        val gate = CountDownLatch(1)
        sent = null
        core.scope.launch(core.lane) { gate.await() }
        core.scope.launch(start = CoroutineStart.UNDISPATCHED) { sent = core.send(99, null, Words("недописанное")) != null }
        val erased = core.erase(listOf(99)) {}
        repeat(10) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }
        gate.countDown()
        until("erased") { Unit.takeIf { erased.isCompleted && sent == false } }
        settings()
        tap("Удалить скрытые чаты")
        shot("drop-hidden")
        tap("Удалить")
        see("Скрытые чаты удалены")
        core.scope.launch { left = core.draft(99)?.text }
        until("draft gone with the chat") { Unit.takeIf { left.isNullOrEmpty() } }
        core.visit()
        assertEquals(false, core.session.value!!.run { reveal("забытый пароль", veils()) })
        hold("Борис")
        tap("Удалить")
        see("Удалить контакт")
        tap("Удалить")
        see("Пока никого")
    }
}

package com.pwnall.pwnger

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uniffi.msgr.Turned

/** Letters in another language: what is downloaded for them, and what then stands in the chat. */
class TongueTest : Stage() {
    private val lab = File(System.getenv("MSGR_LAB")!!)

    @Test
    fun `letters come in the language of the person`() {
        enter()
        val (friend, me) = meet("Petr")
        val chat = core.talks.value!!.single().id
        val session = core.session.value!!
        friend.sendText(me, null, "Ahoj, jak se máš?")
        // Nothing has been downloaded, and nothing is without a question: by hand one only gets to the page.
        hold("Ahoj")
        tap("Перевести")
        see("Ваш язык")
        assertEquals(null to 0, session.tongues().run { own to all.size })

        tap("Выберите")
        shot("tongues-pick")
        type("Найти язык", "рус")
        tap("Русский")
        see("создателей Firefox")
        shot("tongues-take")
        tap("Отмена")
        gone("создателей Firefox")
        assertNull(session.tongues().own)
        // The connection breaks halfway: what has come stays, and one sees how much.
        val broken = File(lab, "broken").apply { writeText("") }
        tap("Выберите")
        type("Найти язык", "рус")
        tap("Русский")
        tap("Через Tor")
        until("a part") { session.tongues().all.singleOrNull()?.takeIf { it.got in 1..<it.size } }
        shot("tongues-half")
        broken.delete()
        tap("Добавить язык")
        type("Найти язык", "čeština")
        tap("Чешский")
        tap("Напрямую")
        until("both languages") { session.tongues().all.takeIf { all -> all.size == 2 && all.all { it.ready && it.direct != it.own } } }
        see("Čeština")
        shot("tongues")

        // One letter by hand, and back.
        back()
        hold("Ahoj")
        tap("Перевести")
        see("Привет, как дела?")
        see("Переведено")
        hold("Привет, как дела?")
        tap("Показать оригинал")
        see("Ahoj, jak se máš?")
        assertEquals(Turned.ORIGINAL, session.messages(chat, 1).single().turned)

        // From now on by themselves.
        tap("Petr")
        tap("Переводить сообщения с языка")
        tap("Čeština")
        until("the language of the chat") { session.chatTongue(chat) }
        shot("tongues-chat")
        back()
        friend.sendText(me, null, "Uvidíme se večer")
        see("Увидимся вечером")
        shot("tongues-letters")

        // Deleted together with what the chats knew of it.
        settings()
        tap("Перевод")
        tap("Удалить: Čeština")
        tap("Удалить")
        until("deleted") { session.tongues().all.takeIf { it.size == 1 } }
        assertNull(session.chatTongue(chat))
        tap("Удалить: Русский")
        tap("Удалить")
        see("Выберите")
    }
}

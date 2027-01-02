package com.pwnall.pwnger

import java.io.File
import org.junit.Assert.assertEquals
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
        // Nothing has been downloaded, and nothing is without a question. By hand one gets to the page of downloads, where the
        // general package waits.
        hold("Ahoj")
        tap("Перевести")
        see("Скачать общий пакет?")
        tap("К языкам")
        see("Отличает языки друг от друга и переводит на ваш: Русский")
        shot("tongues-all")
        type("Найти язык", "чеш")
        gone("Общий пакет")
        tap("Скачать: Čeština · Чешский")
        see("Общий пакет придёт вместе с ним")
        shot("tongues-take")
        tap("Отмена")
        gone("создателей Firefox")
        assertEquals("ru" to 0, session.tongues().run { own to all.size })
        back()
        // Switched on, a chat asks for the same.
        tap("Petr")
        tap("Переводить новые сообщения")
        tap("Отмена")
        see("Общий пакет не скачан")
        tap("Переводить новые сообщения")
        gone("Общий пакет не скачан")
        back()

        settings()
        tap("Перевод")
        see("Переводить на")
        see("Пока пусто")
        shot("tongues-none")
        // The connection breaks halfway: what has come stays, and one sees how much.
        val broken = File(lab, "broken").apply { writeText("") }
        tap("Скачать языки")
        tap("Скачать: Čeština · Чешский")
        tap("Через Tor")
        until("a part of both") { session.tongues().all.takeIf { all -> all.size == 2 && all.all { it.got in 1..<it.size && !it.direct } } }
        back()
        // The page that is leaving lies on top until the end, and "Čeština" stands on it too.
        gone("Найти язык")
        see("Čeština")
        shot("tongues-half")
        // Under way it may still be asked for another way.
        tap("Čeština: Через Tor или напрямую")
        tap("Напрямую")
        until("the other way") { session.tongues().all.singleOrNull { it.direct }?.takeUnless { it.own } }
        broken.delete()
        until("both") { session.tongues().all.takeIf { all -> all.all { it.ready } } }
        see("Русский, и отличает языки")
        shot("tongues")

        // One letter by hand, and back.
        repeat(3) { back() }
        tap("Petr")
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
        tap("Переводить новые сообщения")
        see("Чешский")
        shot("tongues-chat")
        back()
        friend.sendText(me, null, "Uvidíme se večer")
        see("Увидимся вечером")
        shot("tongues-letters")
        // A letter in one more language: the way to it is offered.
        friend.sendText(me, null, "Morgen habe ich frei. Fahren wir in die Berge?")
        hold("Morgen habe ich frei")
        tap("Перевести")
        see("Скачать язык: Немецкий?")
        shot("tongues-missing")
        tap("К языкам")
        tap("Скачать: Deutsch · Немецкий")
        tap("Напрямую")
        until("one more") { session.tongues().all.takeIf { all -> all.size == 3 && all.all { it.ready } } }
        back()
        see("Завтра у меня выходной")

        // Another language to translate into, and the package of it in place of the former one.
        settings()
        tap("Перевод")
        tap("Переводить на")
        shot("tongues-pick")
        type("Найти язык", "англ")
        tap("English")
        tap("Напрямую")
        until("the other package") { session.tongues().run { all.takeIf { own == "en" && all.any { it.own && it.ready } } } }
        tap("Удалить: Čeština")
        tap("Удалить")
        until("deleted") { session.tongues().all.takeIf { it.size == 2 } }
        tap("Удалить: Общий пакет")
        see("Без общего пакета")
        tap("Удалить")
        until("deleted too") { session.tongues().all.takeIf { it.size == 1 } }
    }
}

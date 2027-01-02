package com.pwnall.pwnger

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTouchInput
import com.pwnall.pwnger.ui.Page
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.msgr.Audience
import uniffi.msgr.Content
import uniffi.msgr.Loading
import uniffi.msgr.Session
import uniffi.msgr.Words
import uniffi.msgr.usualReactions

/** Stories, who sees them, and what others see of us. */
class TaleTest : Stage() {
    private val db get() = core.session.value!!

    private fun Session.publish(width: Int = 600, height: Int = 900) = publishPhoto(png(sunset(width, height)), whoSees())

    private fun absent(text: String) = assertTrue(screen.onAllNodes(hasText(text, substring = true) or hasContentDescription(text, substring = true)).fetchSemanticsNodes().isEmpty())

    @Test
    fun `contact story shows as a ring and loads only when opened`() {
        enter()
        val (friend, me) = meet("Борис")
        core.visit()
        friend.publish()
        friend.publish(900, 600)
        see("Истории: Борис, 2 новые")
        assertTrue(db.stories().all { it.state == Loading.No })
        assertTrue(friend.ownStories().all { it.seen.isEmpty() })
        shot("stories-ring")
        tap("Истории: Борис, 2 новые")
        until("opened") { screen.onAllNodes(hasContentDescription("Фото")).fetchSemanticsNodes().singleOrNull() }
        // The next one is not loaded in advance.
        assertEquals(1, db.stories().count { it.state != Loading.No })
        type("Ответить на историю", "Где это?")
        shot("story")
        tap("Отправить")
        val answer = friend.hears(me, "Где это?")
        assertTrue(answer.tale!!.scene is Content.Photo && !answer.tale!!.reaction)
        until("author knows who watched") { friend.ownStories().first().seen.singleOrNull() }
        tap(usualReactions().first())
        assertTrue(friend.hears(me, usualReactions().first()).tale!!.reaction)

        // A tap on the right turns the page, one on the left turns it back.
        val picture = hasContentDescription("Истории: Борис,", substring = true)
        fun side(part: Float) {
            screen.onAllNodes(picture)[0].performTouchInput { down(percentOffset(part, 0.4f)); up() }
            screen.waitForIdle()
        }
        if (screen.onAllNodes(hasContentDescription("Истории: Борис, 2/2")).fetchSemanticsNodes().isEmpty()) side(0.9f)
        see("Истории: Борис, 2/2")
        side(0.1f)
        see("Истории: Борис, 1/2")
        // What is being written stays with its story.
        type("Ответить на историю", "О первой")
        side(0.9f)
        see("Истории: Борис, 2/2")
        absent("О первой")
        side(0.1f)
        see("О первой")
        // Taken back by the author, it does not stay on the screen.
        friend.ownStories().forEach { friend.dropStory(it.seq) }
        until("closed") { (core.pages.last() == Page.Home).takeIf { it } }
        see("Этой истории больше нет")
        until("no ring") { core.talks.value?.let { db.stories().isEmpty() }?.takeIf { it } }
        until("no ring") { screen.onAllNodes(hasContentDescription("Истории: Борис", substring = true)).fetchSemanticsNodes().isEmpty().takeIf { it } }

        // The chat remembers what the letters were about, but the picture has gone with the story.
        tap("Борис")
        see("Ваш ответ на историю")
        see("Ваша реакция на историю")
        shot("story-letters")
        until("no picture") { db.messages(core.talks.value!!.single().id, 10).all { it.tale!!.scene == null }.takeIf { it } }
    }

    @Test
    fun `own story shows who watched it and can be taken back`() {
        enter()
        val (friend, _) = meet("Борис")
        core.visit()
        tap("Новая беседа")
        tap("Новая история")
        see("Увидит 1 контакт")
        shot("own-empty")
        tap("Фото")
        camera { core.snapped = sunset(700, 1000) }
        // It lives for a day as it is.
        see("Опубликовать")
        absent("Один просмотр")
        tap("Опубликовать")
        val story = until("arrived") { friend.stories().singleOrNull() }
        friend.openStory(story.contact, story.id)
        until("loaded") { friend.stories().singleOrNull()?.takeIf { it.state == Loading.Ready } }
        see("Посмотрели 0 из 1")
        friend.watchStory(story.contact, story.id)
        shot("own")
        tap("Посмотрели 1 из 1")
        until("who watched") { core.pages.last() as? Page.Viewers }
        see("Борис")
        shot("viewers")
        type("Поиск", "вера")
        see("Ничего не нашлось")
        type("Поиск", "бор")
        // The chat opens, and the way back from it leads to the list of chats, not to the stories.
        tap("Борис")
        until("chat") { (core.pages.toList() == listOf(Page.Home, Page.Chat(core.talks.value!!.single().id))).takeIf { it } }
        back()
        until("main screen") { (core.pages.toList() == listOf<Page>(Page.Home)).takeIf { it } }
        core.go(Page.Own)
        see("Посмотрели 1 из 1")
        // A smile from the other side stands in the chat with our own copy of the picture.
        friend.answerStory(story.contact, story.id, Words(usualReactions().first()), true)
        back()
        see("Ваши истории")
        see("Реакция на вашу историю: ${usualReactions().first()}")
        shot("stories-home")
        tap("Борис")
        see("Реакция на вашу историю")
        shot("story-reaction")
        core.visit()
        tap("Ваши истории")
        tap("Открыть историю")
        until("full screen") { (core.pages.last() as? Page.Mine) }
        until("photo") { screen.onAllNodes(hasContentDescription("Фото")).fetchSemanticsNodes().singleOrNull() }
        back()
        tap("Удалить историю")
        see("Те, кто её уже видел")
        tap("Удалить")
        until("the other has lost it too") { friend.stories().isEmpty().takeIf { it } }
        gone("Посмотрели")
    }

    @Test
    fun `stories of a hidden chat are silent until the password is given`() {
        enter()
        val (friend, _) = meet("Борис")
        core.visit()
        friend.publish()
        see("Истории: Борис")
        db.publish()
        val seen = until("arrived") { friend.stories().singleOrNull() }
        friend.openStory(seen.contact, seen.id)
        until("loaded") { friend.stories().singleOrNull()?.takeIf { it.state == Loading.Ready } }
        friend.watchStory(seen.contact, seen.id)
        until("watched") { db.ownStories().single().seen.singleOrNull() }
        core.go(Page.Tale(core.talks.value!!.single().id))
        see("Истории: Борис")
        val id = core.talks.value!!.single().id
        db.hide(id, "тайное слово")
        until("closed by itself") { (core.pages.last() == Page.Home).takeIf { it } }
        until("not visible") { (core.talks.value!!.isEmpty() && db.stories().isEmpty()).takeIf { it } }
        absent("Борис")
        val quiet = db.ownStories().single()
        assertTrue(quiet.seen.isEmpty() && quiet.people == 0)

        // The password is named: everything is in its place, until the app leaves the screen.
        tap("Поиск")
        type("Поиск", "тайное слово")
        see("Скрытый чат")
        back()
        see("Истории: Борис")
        assertEquals(1, db.ownStories().single().seen.size)
        core.go(Page.Own)
        tap("Посмотрели 1 из 1")
        see("Борис")
        away()
        until("page closed") { (core.pages.toList() == listOf<Page>(Page.Home)).takeIf { it } }
        assertTrue(core.talks.value!!.isEmpty())
    }

    @Test
    fun `who to show to and lists`() {
        enter()
        val (boris, _) = meet("Борис")
        core.visit()
        val (vera, _) = meet("Вера")
        settings()
        tap("Кто видит ваши истории")
        see("Увидят 2 контакта")
        tap("Новый список")
        type("Название списка", "Семья")
        tap("Вера")
        shot("list")
        tap("Сохранить")
        see("1 контакт")
        tap("Показывать")
        tap("Только отмеченные")
        see("Увидят 0 контактов")
        tap("Семья")
        see("Увидит 1 контакт")
        shot("audience")
        val list = db.rosters().single()
        assertEquals(Audience(false, emptyList(), listOf(list.id)), db.audience())
        db.publish()
        until("Vera sees") { vera.stories().singleOrNull() }
        assertTrue(boris.stories().isEmpty())
        // The list is changed, and then it goes.
        tap("Изменить список: Семья")
        see("Удалить список")
        tap("Борис")
        tap("Сохранить")
        see("Увидят 2 контакта")
        core.go(Page.Roster(list.id))
        tap("Удалить список")
        tap("Удалить")
        until("no list") { db.rosters().isEmpty().takeIf { it } }
        see("Увидят 0 контактов")
        // A page of a list that is gone closes by itself.
        core.go(Page.Roster(list.id))
        until("closed") { Unit.takeIf { core.pages.last() !is Page.Roster } }

        // The question names common groups, and they may be hidden again after a while away.
        core.visit()
        // It comes above the chats and would move them away from under the finger.
        see("Посмотрели 0 из 1")
        hold("Вера")
        tap("Удалить")
        see("Удалить контакт?")
        away()
        gone("Удалить контакт?")
        see("Вера")
    }

    @Test
    fun `photo and a line about yourself`() {
        enter()
        val (friend, _) = meet("Борис")
        friend.setAbout("Море и\nгоры")
        friend.setPhoto(png(sunset(900, 600)))
        until("photo arrived") { (core.talks.value!!.single() as Talk.Person).contact.photo }
        // They are named here already: a new name of theirs is only told.
        friend.setName("Боб")
        see("Борис: теперь называет себя «Боб»")
        tap("Подробности")
        see("Называет себя «Боб»")
        shot("contact-calls")
        db.rename(core.talks.value!!.single().id, "Боб")
        gone("Называет себя")
        see("Море и горы")
        see("Фото поставлено")
        shot("contact-photo")
        tap("Открыть фото")
        until("full screen") { screen.onAllNodes(hasContentDescription("Фото")).fetchSemanticsNodes().singleOrNull() }
        back()

        settings()
        tap("Ваш профиль")
        see("Осталось знаков: 64")
        type("Ваше имя", "Аня")
        type("О себе", "Читаю по ночам")
        tap("Сохранить")
        until("line at the contact") { friend.contacts().single().takeIf { it.about == "Читаю по ночам" && it.calls == "Аня" } }
        see("Осталось знаков: 50")
        // What is typed lives through the system taking the screen away, but not through a logout.
        type("О себе", "Ещё не решил")
        screen.activityRule.scenario.recreate()
        see("Ещё не решил")
        assertEquals("Ещё не решил", core.studio.about)
        // Longer than it may be: what does not fit is not typed.
        type("О себе", "д".repeat(65))
        see("Осталось знаков: 0")
        tap("Выбрать фото")
        camera { core.snapped = sunset(700, 1000) }
        tap("Поставить фото")
        see("Фото поставлено")
        until("the photo itself") { screen.onAllNodes(hasContentDescription("Фото")).fetchSemanticsNodes().singleOrNull() }
        shot("profile")
        until("photo at the contact") { friend.contacts().single().photo }
        tap("Убрать фото")
        until("photo removed") { (friend.contacts().single().photo == null).takeIf { it } }
        gone("Фото поставлено")
        core.lock()
        assertNull(core.studio.about)
    }

    @Test
    fun `long video is split into minutes`() {
        assertEquals(listOf(0L..700L), slices(700))
        assertEquals(listOf(0L..60_400L), slices(60_400))
        assertEquals(listOf(0L..60_000L, 60_000L..61_000L), slices(61_000))
        assertEquals(listOf(0L..60_000L, 60_000L..120_000L, 120_000L..150_000L), slices(150_000))
        assertFalse(slices(0).isEmpty())
        // A damaged file may say anything about its length.
        assertEquals(Int.MAX_VALUE, stories(Long.MAX_VALUE))
        assertEquals("twice as much came out", 240_000, lighter(600_000, 2_000, 1_000))
        assertEquals("the least one is tried too", 100_000, lighter(120_000, 1_001, 1_000))
        val rates = mutableListOf<Int>()
        val fits = runBlocking { fitting(600_000, 1_000) { rates += it; if (rates.size == 1) throw Heavy(2_000); it } }
        assertEquals(listOf(600_000, 240_000), rates)
        assertEquals(240_000, fits)
        rates.clear()
        assertThrows(Heavy::class.java) { runBlocking { fitting(600_000, 1_000) { rates += it; throw Heavy(1_500) } } }
        assertEquals("three tries and no more", listOf(600_000, 320_000, 100_000), rates)
        assertTrue("a small video does not grow", storySize(Clip(320, 240, 60_000, 100_000)) < storySize(Clip(320, 240, 60_000, 0)))
    }
}

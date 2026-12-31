package com.pwnall.pwnger

import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import com.pwnall.pwnger.ui.Page
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.msgr.Content
import uniffi.msgr.Listed
import uniffi.msgr.Session
import uniffi.msgr.Source
import uniffi.msgr.StickerAbout
import uniffi.msgr.StickerPlace
import uniffi.msgr.allSmiles
import uniffi.msgr.openPack

/** A set by the letter of §9.9 of the specification, written without the core. */
private fun pack(name: String, vararg stickers: Triple<String, List<String>, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    fun text(t: String) = t.toByteArray().let { out.write(it.size); out.write(it) }
    out.write("pwngerStick\u0001".toByteArray())
    out.write(stickers.size)
    text(name)
    for ((word, emoji, picture) in stickers) {
        out.write(picture.size shr 16)
        text(word)
        out.write(emoji.size)
        emoji.forEach(::text)
    }
    return stickers.fold(out.toByteArray().copyOf(8192)) { all, it -> all + it.third }
}

private val StickerAbout.spoken get() = "$name ${emoji.joinToString("")}"

class SmileTest : Stage() {
    private val session: Session get() = core.session.value!!
    private val chat get() = core.talks.value!!.single().id

    private fun saved(name: String, bytes: ByteArray): Uri = served(File(app.cacheDir, name).apply { writeBytes(bytes) })

    /** The strict file of a sticker, made of any picture. */
    private fun strict(friend: Session, me: Long, side: Int): ByteArray {
        val raw = png(sunset(side, side))
        friend.sendOwnSticker(me, null, ByteBuffer.allocateDirect(raw.size).put(raw).apply { flip() })
        val sent = friend.messages(me, 1).single().content as Content.OwnSticker
        return ByteArrayOutputStream().also { friend.give(sent.blob, it) }.toByteArray()
    }

    @Test
    fun `emoji and stickers`() {
        enter()
        val (friend, me) = meet("Борис")
        val love = allSmiles("ru").flatMap { it.all }.first { it.text == "😍" }.name
        tap("Смайлики")
        see("Часто используемые")
        type("Поиск", "влюбл")
        gone("Часто используемые")
        shot("smiles")
        tap(love)
        until("emoji in the field") { screen.onAllNodes(hasText("😍")).fetchSemanticsNodes().isNotEmpty().takeIf { it } }
        // The only emoji in the field brings up what goes with it, and the sticker goes instead.
        val fit = session.matchingStickers("😍").first()
        tap(fit.about.spoken)
        val got = friend.hears(me) { it.content is Content.Sticker }.content as Content.Sticker
        assertEquals(fit.place.source to fit.place.number, Source.Ours(got.set) to got.number.toLong())
        until("empty field") { screen.onAllNodes(hasText("😍")).fetchSemanticsNodes().isEmpty().takeIf { it } }

        tap("Клавиатура")
        hold("Смайлики")
        see("Little devil")
        shot("stickers")
        tap(session.stickerSets()[0].stickers[1].about.spoken)
        friend.hears(me) { (it.content as? Content.Sticker)?.run { set == 0 && number == 1 } == true }

        choose("Стикер из картинки")
        answer(saved("sun.png", png(sunset(300, 200))))
        see("Стикер из картинки")
        tap("Отправить")
        friend.hears(me) { (it.content as? Content.OwnSticker)?.ready == true }
        choose("Стикер из картинки")
        answer(saved("no.png", "не картинка".toByteArray()))
        see("Фото повреждено")
        tap("Отмена")
    }

    @Test
    fun `a sticker from a letter becomes one's own`() {
        enter()
        val (friend, me) = meet("Борис")
        core.settings.blur = true
        // One of the program is only looked at, but its menu opens as that of any letter.
        friend.sendSticker(me, null, StickerPlace(Source.Ours(0), 0))
        hold("Стикер: ")
        see("Удалить у меня")
        tap("❤️")
        val raw = png(sunset(160, 120))
        friend.sendOwnSticker(me, null, ByteBuffer.allocateDirect(raw.size).put(raw).apply { flip() })
        until("the picture") { session.messages(chat, 1).single().takeIf { (it.content as? Content.OwnSticker)?.ready == true } }
        // The first tap only uncovers it.
        tap("Открыть")
        shot("sticker-uncovered")
        gone("Добавить стикер к своим?")
        tap("Добавить к моим стикерам")
        see("Добавить стикер к своим?")
        shot("sticker-keep")
        tap("Добавить")
        see("Стикер среди ваших")
        val mine = session.stickerSets().first()
        assertEquals(Source.Mine to 1, mine.source to mine.stickers.size)
        // It is asked about only once.
        gone("Стикер среди ваших")
        tap("Добавить к моим стикерам")
        gone("Добавить стикер к своим?")

        // What one sends oneself is never under the fog.
        session.sendSticker(chat, null, mine.stickers.first().place)
        friend.hears(me) { (it.content as? Content.OwnSticker)?.ready == true }
        until("both on the screen") { screen.onAllNodes(hasContentDescription("Стикер")).fetchSemanticsNodes().takeIf { it.size == 2 } }
        assertTrue(screen.onAllNodes(hasClickLabel("Открыть")).fetchSemanticsNodes().isEmpty())
        // Nothing is asked about it either.
        assertEquals(1, screen.onAllNodes(hasClickLabel("Добавить к моим стикерам")).fetchSemanticsNodes().size)

        hold("Смайлики")
        see("Мои стикеры")
        shot("my-stickers")
        screen.onNode(hasLongClickLabel("Убрать")).performTouchInput { longClick() }
        see("Убрать стикер?")
        tap("Убрать")
        until("removed") { (session.stickerSets().size == 6).takeIf { it } }
        gone("Мои стикеры")
    }

    private fun hasClickLabel(text: String) = SemanticsMatcher("a tap does «$text»") { it.config.getOrNull(SemanticsActions.OnClick)?.label == text }

    private fun hasLongClickLabel(text: String) = SemanticsMatcher("holding does «$text»") { it.config.getOrNull(SemanticsActions.OnLongClick)?.label == text }

    @Test
    fun `sets of stickers go from hand to hand`() {
        enter()
        val (friend, me) = meet("Борис")
        val raw = pack("My sunsets", Triple("Bright", listOf("🌅", "😍"), strict(friend, me, 200)), Triple("So small", listOf("😴"), strict(friend, me, 70)))
        val theirs = openPack(null, raw)
        friend.sendSet(me, null, theirs)
        see("My sunsets")
        see("2 стикера")
        tap("Открыть набор")
        see(theirs.full())
        see("So small")
        shot("pack")
        tap("Добавить к моим стикерам")
        see("Убрать набор")
        val kept = until("added") { session.stickerSets().getOrNull(6) }
        assertEquals(theirs.full(), kept.full)

        tap("Отправить в чат")
        see("Кому отправить")
        tap("Борис")
        see("Набор стикеров: My sunsets")
        tap("Отправить")
        friend.hears(me) { (it.content as? Content.Pack)?.run { ready && count == 2 } == true }

        hold("Смайлики")
        tap("My sunsets")
        tap("So small 😴")
        friend.hears(me) { (it.content as? Content.OwnSticker)?.run { ready && width == 70 } == true }
        shot("pack-panel")

        // Only a question: nothing is opened from here without an answer.
        tap("Создать набор в браузере")
        see("https://pwnger.github.io/stickers/")
        tap("Отмена")

        // Digits that are cut off say nothing. Other ones tell of a file that has been damaged or replaced.
        tap("Добавить набор из файла")
        answer(saved(theirs.full().dropLast(1) + PACK, raw))
        see(theirs.full())
        back()
        tap("Добавить набор из файла")
        answer(saved("My_sunsets__" + "0".repeat(30) + PACK, raw))
        see("Это не набор стикеров")
        back()
        // Chosen as a file it goes as a set.
        val before = friend.messages(me, 50).count { it.content is Content.Pack }
        choose("Файл")
        answer(saved(theirs.full() + PACK, raw))
        until("one more set") { (friend.messages(me, 50).count { (it.content as? Content.Pack)?.ready == true } > before).takeIf { it } }

        screen.runOnUiThread { core.go(Page.Pack((kept.source as Source.Kept).id)) }
        val out = File(app.cacheDir, "saved")
        tap("Сохранить на телефон")
        answer(served(out))
        see("Набор сохранён")
        assertArrayEquals(raw, out.readBytes())
        gone("Набор сохранён")
        tap("Убрать набор")
        see("Отправленные раньше стикеры останутся")
        tap("Убрать набор")
        until("removed") { (session.stickerSets().size == 6).takeIf { it } }
        until("page closed") { (core.pages.last() is Page.Chat).takeIf { it } }
    }

    @Test
    fun `hidden words, pins, lists and what was sent`() {
        enter()
        val (friend, me) = meet("Борис")
        friend.sendText(me, null, "Ключ лежит под **старым ковриком** у двери")
        see("Ключ лежит под")
        assertTrue(screen.onAllNodes(hasText("ковриком", substring = true)).fetchSemanticsNodes().isEmpty())
        shot("hidden")
        hold("Ключ лежит под")
        tap("Показать скрытый текст")
        see("ковриком")

        hold("Ключ лежит под")
        tap("Закрепить сообщение")
        see("Закреплённое сообщение")
        see("сообщение закреплено")
        until("pinned at the peer") { friend.pinned(me).singleOrNull() }
        friend.sendList(me, null, Listed("Поход", listOf("Палатка", "Спальник", "Фонарь")))
        see("0 из 3")
        val list = friend.messages(me, 1).single().seq
        friend.pinLetter(me, list, true)
        see("Закреплённое сообщение 2 из 2")

        tap("Палатка")
        until("tick at the peer") { friend.messages(me, 50).first { it.seq == list }.ticks.singleOrNull { !it.mine } }
        friend.tick(me, list, 0, true)
        friend.tick(me, list, 2, true)
        see("2 из 3")
        see("Отметили: Вы, Борис")
        shot("list")
        tap("Отметили: Вы, Борис")
        see("Кто отметил")
        tap("Закрыть")
        tap("Палатка")
        until("tick taken off") { friend.messages(me, 50).first { it.seq == list }.ticks.none { !it.mine }.takeIf { it } }

        tap("Открепить")
        see("Открепить сообщение?")
        tap("Открепить")
        until("one pin") { friend.pinned(me).singleOrNull() }

        choose("Список")
        type("Название, если нужно", "Покупки")
        type("Пункт", "Хлеб")
        see("1 из 32")
        shot("new-list")
        tap("Отправить")
        val sent = friend.hears(me) { it.content is Content.Checklist }.content as Content.Checklist
        assertEquals("Покупки" to listOf("Хлеб"), sent.list.title to sent.list.points)

        friend.sendPhoto(me, null, jpeg(sunset(400, 300)), false)
        friend.speak(me, 1.0)
        until("photo") { session.gallery(chat).find { (it.content as? Content.Photo)?.ready == true } }
        until("voice") { session.gallery(chat).find { (it.content as? Content.Voice)?.ready == true } }
        screen.runOnUiThread { core.go(Page.About(chat)) }
        see("Аудио: 1")
        shot("shelves")
        tap("Фото: 1")
        see("Что здесь отправляли")
        shot("gallery")
        tap("Файлы")
        see("Здесь пока ничего нет")
        back()
    }
}

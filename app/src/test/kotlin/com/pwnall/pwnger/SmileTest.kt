package com.pwnall.pwnger

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.pwnall.pwnger.ui.Page
import com.pwnall.pwnger.ui.unseen
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.launch
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import uniffi.msgr.Content
import uniffi.msgr.Listed
import uniffi.msgr.Session
import uniffi.msgr.Source
import uniffi.msgr.StickerAbout
import uniffi.msgr.StickerPlace
import uniffi.msgr.Words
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

/** A red square in a format that only the system reads. */
private fun bmp(side: Int): ByteArray = ByteBuffer.allocate(54 + side * side * 4).order(ByteOrder.LITTLE_ENDIAN).apply {
    put("BM".toByteArray()).putInt(capacity()).putInt(0).putInt(54)
    putInt(40).putInt(side).putInt(side).putShort(1).putShort(32).putInt(0).putInt(side * side * 4).putInt(0).putInt(0).putInt(0).putInt(0)
    repeat(side * side) { putInt(0xFFFF0000.toInt()) }
}.array()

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
        // The panel reaches the lower edge or the keyboard, also when the words are rubbed out and the cursor is still there.
        fun under(keyboard: Int) {
            screen.runOnUiThread {
                val ime = WindowInsetsCompat.Type.ime()
                val now = WindowInsetsCompat.Builder().setInsets(ime, Insets.of(0, 0, 0, keyboard)).setVisible(ime, keyboard > 0).build()
                ViewCompat.dispatchApplyWindowInsets(screen.activity.window.decorView, now)
            }
            until("the panel ends $keyboard above the edge") {
                val (all, tab) = screen.onRoot().fetchSemanticsNode() to screen.onNode(hasText("Стикеры")).fetchSemanticsNode()
                (all.size.height - keyboard - tab.boundsInRoot.bottom).takeIf { it in 0f..8 * all.layoutInfo.density.density }
            }
        }
        under(0)
        under(900)
        type("Поиск", "")
        see("Часто используемые")
        under(900)
        under(0)
        type("Поиск", "влюбл")
        gone("Часто используемые")
        tap(love)
        until("emoji in the field") { screen.onAllNodes(hasText("😍")).fetchSemanticsNodes().isNotEmpty().takeIf { it } }
        // The only emoji in the field brings up what goes with it, and the sticker goes instead.
        val fit = session.matchingStickers("😍").first()
        tap(fit.about.spoken)
        val got = friend.hears(me) { it.content is Content.Sticker }.content as Content.Sticker
        assertEquals(fit.place.source to fit.place.number, Source.Ours(got.set) to got.number.toLong())
        until("empty field") { screen.onAllNodes(hasText("😍")).fetchSemanticsNodes().isEmpty().takeIf { it } }
        // The chat is closed while the sticker waits its turn: the emoji does not stay as a draft.
        tap(love)
        until("draft") { session.draft(chat).words.text.takeIf { it == "😍" } }
        val free = CountDownLatch(1)
        core.scope.launch(core.lane) { free.await() }
        tap(fit.about.spoken)
        tap("Клавиатура")
        screen.runOnUiThread { core.back() }
        gone("Смайлики")
        free.countDown()
        until("the second one") { (friend.messages(me, 9).count { it.content is Content.Sticker } == 2).takeIf { it } }
        until("no draft") { session.draft(chat).words.text.isEmpty().takeIf { it } }
        // And so does not the lock, nor does what was written there before the emoji come back.
        session.keepDraft(chat, Words("раньше"))
        tap("Борис")
        until("the older draft") { screen.onAllNodes(hasText("раньше")).fetchSemanticsNodes().firstOrNull() }
        val open = CountDownLatch(1)
        core.scope.launch(core.lane) { open.await() }
        type("Сообщение", "😍")
        tap(fit.about.spoken)
        screen.runOnUiThread { core.lock() }
        open.countDown()
        type("Пароль", PASSWORD)
        tap("Открыть")
        until("open again") { core.talks.value?.singleOrNull() }
        until("the third one") { (friend.messages(me, 9).count { it.content is Content.Sticker } == 3).takeIf { it } }
        assertEquals("", session.draft(chat).words.text)
        // Until the draft has been read, the panel writes nothing over it either.
        session.keepDraft(chat, Words("черновик"))
        val read = CountDownLatch(1)
        core.scope.launch(core.lane) { read.await() }
        tap("Борис")
        tap("Смайлики")
        type("Поиск", "влюбл")
        tap(love)
        read.countDown()
        until("the draft alone") { screen.onAllNodes(hasText("черновик")).fetchSemanticsNodes().firstOrNull() }
        // What was offered for an emoji does not take away the words typed after it.
        type("Сообщение", "😍")
        see(fit.about.spoken)
        screen.mainClock.autoAdvance = false
        screen.onNode(hasSetTextAction() and hasContentDescription("Сообщение")).performTextReplacement("😍 и слова")
        screen.onNode(hasContentDescription(fit.about.spoken)).performSemanticsAction(SemanticsActions.OnClick)
        screen.mainClock.autoAdvance = true
        see("😍 и слова")
        tap("Клавиатура")
        tap("Отправить")
        friend.hears(me, "😍 и слова")
        assertEquals(3, friend.messages(me, 9).count { it.content is Content.Sticker })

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
        // The system reads it, and the core does not.
        choose("Стикер из картинки")
        answer(saved("sun.bmp", bmp(80)))
        tap("Отправить")
        friend.hears(me) { (it.content as? Content.OwnSticker)?.run { ready && width == height } == true }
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
        // Every part is in its place, and only the pixels are not: nothing of it is offered.
        val torn = (8192 + 90 until raw.size).firstNotNullOf { at ->
            raw.clone().also { it.fill(-1, at, at + 9) }.takeIf { runCatching { openPack(null, it).open(0) == null }.getOrDefault(false) }
        }
        tap("Добавить набор из файла")
        answer(saved("torn$PACK", torn))
        see("файл повреждён")
        gone("Отправить в чат")
        back()
        fun sets() = core.session.value!!.messages(core.talks.value!!.single().id, 50).count { it.content is Content.Pack }
        val had = sets()
        choose("Файл")
        answer(saved(openPack(null, torn).full() + PACK, torn))
        see("файл повреждён")
        assertEquals("nor does it go as a file", had, sets())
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
        // The system has made the window anew while the place was being chosen.
        out.delete()
        tap("Сохранить на телефон")
        val asked = until("the place") { shadowOf(screen.activity).nextStartedActivityForResult }.requestCode
        screen.activityRule.scenario.recreate()
        screen.runOnUiThread { screen.activity.activityResultRegistry.dispatchResult(asked, Activity.RESULT_OK, Intent().setData(served(out))) }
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
        // A program that reads the screen can uncover it too.
        val actions = screen.onNode(hasText("Ключ лежит под", substring = true), useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Показать скрытый текст"), actions.map { it.label })
        hold("Ключ лежит под")
        tap("Показать скрытый текст")
        see("ковриком")
        // The right half of an emoji belongs to it too.
        friend.sendText(me, null, "**😀😀😀😀**")
        val sand = hasText("▒", substring = true)
        until("hidden emoji") { screen.onAllNodes(sand, useUnmergedTree = true).fetchSemanticsNodes().takeIf { it.isNotEmpty() } }
        screen.mainClock.advanceTimeBy(700)
        screen.onNode(sand, useUnmergedTree = true).performTouchInput { click(Offset(width * 0.95f, centerY)) }
        see("😀😀😀😀")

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
        // Logged out in the middle of a word, it is there after the login.
        // Locked before the letters have been drawn.
        val line = screen.onNode(hasSetTextAction() and hasText("Хлеб")).fetchSemanticsNode().config[SemanticsActions.SetText]
        screen.runOnUiThread {
            assertTrue(line.action!!(AnnotatedString("Хлеб и соль")))
            core.lock()
        }
        type("Пароль", PASSWORD)
        tap("Открыть")
        tap("Борис")
        choose("Список")
        see("Хлеб и соль")
        // While it goes, nothing can be changed: it would be lost. What is typed right before it goes too, drawn or not.
        val free = CountDownLatch(1)
        core.scope.launch(core.lane) { free.await() }
        val change = screen.onNode(hasSetTextAction() and hasText("Хлеб и соль")).fetchSemanticsNode().config[SemanticsActions.SetText]
        val send = screen.onNode(hasText("Отправить") and hasClickAction()).fetchSemanticsNode().config[SemanticsActions.OnClick]
        screen.runOnUiThread {
            assertTrue(change.action!!(AnnotatedString("Соль")) && send.action!!())
        }
        screen.waitForIdle()
        screen.onNode(hasText("Покупки")).assertIsNotEnabled()
        free.countDown()
        val sent = friend.hears(me) { it.content is Content.Checklist }.content as Content.Checklist
        assertEquals("Покупки" to listOf("Соль"), sent.list.title to sent.list.points)

        friend.sendPhoto(me, null, jpeg(sunset(400, 300)), false)
        friend.speak(me, 1.0)
        until("photo") { session.gallery(chat).find { (it.content as? Content.Photo)?.ready == true } }
        until("voice") { session.gallery(chat).find { (it.content as? Content.Voice)?.ready == true } }
        screen.runOnUiThread { core.go(Page.About(chat)) }
        see("Аудио: 1")
        shot("shelves")
        // A disappearing one that was not seen in the chat is not shown here: its time would not start.
        friend.setTimer(me, 3_600)
        friend.sendPhoto(me, null, jpeg(sunset(400, 300)), false)
        val come = { session.messages(chat, 1000).count { (it.content as? Content.Photo)?.ready == true } }
        until("the second photo") { come().takeIf { it == 2 } }
        assertEquals(1, session.gallery(chat).count { it.content is Content.Photo })
        screen.runOnUiThread { core.visit(chat) }
        until("its time has started") { session.messages(chat, 1000).none { it.unseen }.takeIf { it } }
        screen.runOnUiThread { core.go(Page.About(chat)) }
        see("Фото: 2")
        friend.sendPhoto(me, null, jpeg(sunset(400, 300)), false)
        until("the third photo") { come().takeIf { it == 3 } }
        tap("Фото: 2")
        see("Что здесь отправляли")
        shot("gallery")
        tap("Файлы")
        see("Здесь пока ничего нет")
        back()
        // Of a long letter a screen reader hears what is seen, and nothing of what is covered.
        friend.sendText(me, null, "Начало **😀тайна** " + "слово ".repeat(900) + "конец")
        screen.runOnUiThread { core.visit(chat) }
        val heard = see("Начало ▒▒▒▒▒▒ слово").fetchSemanticsNode().config[SemanticsProperties.Text].first().text
        assertTrue(heard, heard.endsWith("слово") && "конец" !in heard)
    }
}

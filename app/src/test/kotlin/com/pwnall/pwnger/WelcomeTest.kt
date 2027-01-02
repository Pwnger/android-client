package com.pwnall.pwnger

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.pwnall.pwnger.ui.PASSWORD_STEP
import com.pwnall.pwnger.ui.Page
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class WelcomeTest : Stage() {
    @Test
    fun `first launch from the logo to a chat`() {
        core.me.step = 0
        see("Разговор без посредников")
        see("Шаг 1 из 4")
        see("Beta")
        shot("welcome-1")
        tap("Продолжить")
        see("вам есть 16 лет")
        see("Шаг 2 из 4")
        see("В приложении нет ни рекламы")
        shot("welcome-2")
        // The drawbacks are in sight before anything is accepted.
        for (minus in listOf("Медленнее обычного", "Батарея садится быстрее", "Больше трафика", "Нас пока мало")) see(minus)
        tap("Батарея садится быстрее")
        see("телефон сам держит связь")
        shot("welcome-2-hungry")
        tap("Нас пока мало")
        see("каждого зовут ссылкой")
        gone("В приложении нет ни рекламы")
        shot("welcome-2-few")
        tap("Политика приватности")
        see("Приложение не собирает для нас сведений о вас")
        shot("welcome-policy")
        screen.onNode(hasText("PRIVACY.ru.md", substring = true)).performScrollTo().performFirstLinkClick { it.item.toString().contains("PRIVACY.ru.md") }
        see("Браузер откроет её напрямую")
        tap("Открыть")
        assertEquals("https://github.com/Pwnger/core/blob/main/PRIVACY.ru.md", shadowOf(app).nextStartedActivity.dataString)
        tap("Закрыть")
        tap("Условия использования")
        see("GNU AGPL")
        tap("Закрыть")
        tap("Принимаю и продолжить")

        see("Шаг 3 из 4")
        see("Осталось знаков: 16")
        shot("welcome-3-empty")
        type("Ваше имя", "Анна\nКонстантиновна")
        see("Анна Константино")
        see("Осталось знаков: 0")
        // In the middle of a full line nothing is typed, and the cursor does not go on without it.
        val line = screen.onNodeWithText("Анна Константино")
        line.performTextInputSelection(TextRange(4))
        line.performTextInput("Мария")
        see("Анна Константино")
        assertEquals(TextRange(4), line.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        type("О себе", "Море, горы и длинные письма. Пишите в любое время, отвечу к вечеру")
        assertEquals(64, core.me.about.length)
        core.me.picture(Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2266AA.toInt()) })
        see("Убрать фото")
        shot("welcome-3")
        // Nothing is on the disk before there is a password.
        assertFalse(core.exists)
        tap("Создать профиль")
        see("Придумайте пароль")
        tap("Назад")
        see("Анна Константино")
        tap("Создать профиль")
        shot("welcome-4")
        type("Пароль", PASSWORD)
        type("Пароль ещё раз", PASSWORD)
        tap("Создать")
        see("Слова записаны")
        see("Шаг 4 из 4")
        shot("welcome-5")
        // Nobody has written them down yet, and no password is asked for.
        screen.activityRule.scenario.recreate()
        tap("Слова записаны")
        see("Пока никого")
        val card = core.session.value!!.card()
        assertEquals("Анна Константино" to 64, card.name to card.about.length)
        assertTrue(card.photo != null)
        assertEquals("", core.me.name)
        assertNull(core.me.photo)
    }

    /** Whoever has the words does not go through the pages of a new identity, and can turn back. */
    @Test
    fun `no need to introduce with words`() {
        core.me.step = 0
        tap("У меня есть 24 слова")
        see("Восстановление")
        see("Политика приватности")
        shot("welcome-restore")
        tap("Создать новую личность")
        see("Разговор без посредников")
        assertEquals(0, core.me.step)
        // Whoever wanted to start over and has remembered the password goes back to it.
        enter()
        core.lock()
        tap("Забыли пароль?")
        tap("Оставить старую базу")
        type("24 слова через пробел", "слова")
        back()
        see("С возвращением")
        type("Пароль", PASSWORD)
        tap("Открыть")
        see("Пока никого")
    }

    @Test
    fun `account is deleted without a trace`() {
        fun left() = app.noBackupFilesDir.list().orEmpty().filter { it.startsWith("messages") }
        enter()
        meet("Борис")
        back()
        val s = core.session.value!!
        s.hide(s.contacts().single().id, "сиреневый")
        assertTrue(s.reveal("сиреневый", s.veils()))
        settings()
        tap("Удалить аккаунт")
        shot("farewell")
        type("Пароль", "не тот пароль")
        tap("Удалить безвозвратно")
        see("Неверный пароль")
        assertTrue(left().isNotEmpty())
        // For its few seconds the hint covers the button.
        gone("Неверный пароль")
        type("Пароль", PASSWORD)
        // The key of the keyboard does not do that.
        screen.onNode(hasSetTextAction()).performImeAction()
        screen.waitForIdle()
        assertFalse(core.entering || core.session.value == null)
        // Back in the middle is a change of mind, also for whoever opens the page again at once.
        val button = screen.onNode(hasText("Удалить безвозвратно")).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        screen.runOnUiThread {
            assertTrue(button())
            core.back()
            core.go(Page.Farewell)
        }
        until("the check is over") { Unit.takeIf { core.checks.value == 0 } }
        screen.waitForIdle()
        assertTrue(left().isNotEmpty())
        // Two of them may run, and the first one is over sooner. Until the last is, nobody goes to another profile.
        val (one, two) = List(2) { CompletableDeferred<Unit>() }
        screen.runOnUiThread { for (end in listOf(one, two)) core.scope.launch { core.end { end.await() } } }
        one.complete(Unit)
        screen.waitForIdle()
        screen.runOnUiThread {
            core.turn(2)
            assertTrue(core.busy && core.profile == 1 && core.session.value != null)
        }
        two.complete(Unit)
        until("nothing is being deleted") { Unit.takeIf { !core.busy } }
        type("Пароль", PASSWORD)
        // The screen goes off at once and logs out: the page goes too, and what it was told to do is done all the same.
        val again = screen.onNode(hasText("Удалить безвозвратно")).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        screen.runOnUiThread {
            assertTrue(again())
            core.leave()
            core.lock()
            core.enterScreen()
            assertTrue("somebody could enter what is going", core.busy && !core.entering)
        }
        // The service stays as long as a password is being looked at, and with it the app.
        var bare = false
        until("the account is gone") {
            bare = bare || core.entering && core.checks.value == 0
            Unit.takeIf { left().isEmpty() }
        }
        assertFalse("nothing keeps the app until the end", bare)
        see("Разговор без посредников")
        assertNull(core.session.value)
        // The way of the exchange nearby and the number of the profile go too.
        val told = app.getSharedPreferences("settings", 0).all.keys
        assertTrue("$told", told.none { it in listOf("bluetooth", "wander", "profile") })

        // The password is forgotten, and what lies behind it is not needed.
        enter()
        core.lock()
        tap("Забыли пароль?")
        shot("forgotten")
        tap("Удалить безвозвратно")
        see("Удалить всё безвозвратно?")
        tap("Отмена")
        assertTrue(left().isNotEmpty())
        tap("Забыли пароль?")
        tap("Удалить безвозвратно")
        see("Удалить всё безвозвратно?")
        tap("Удалить безвозвратно")
        see("Разговор без посредников")
        assertEquals(emptyList<String>(), left())
        enter()
        see("Пока никого")
    }

    /** On its side a phone has no room for the buttons under the text: they go along with it. */
    @Test
    @Config(qualifiers = "ru-w640dp-h320dp-land-xhdpi")
    fun `in landscape every button can be scrolled to`() {
        core.me.step = 0
        tap("Продолжить")
        see("Шаг 2 из 4")
        shot("welcome-side")
        tap("Нас пока мало")
        see("каждого зовут ссылкой")
        tap("Принимаю и продолжить")
        type("Ваше имя", "Анна")
        shot("welcome-side-3")
        tap("Создать профиль")
        type("Пароль", PASSWORD)
        type("Пароль ещё раз", PASSWORD)
        // Nothing typed here is carried over to where the words are asked for.
        repeat(3) { back() }
        tap("У меня есть 24 слова")
        see("24 слова через пробел")
        gone("•".repeat(PASSWORD.length))
    }

    /** Our camera answers before there is an identity, and somebody who was locked out gets nothing from it. */
    @Test
    fun `photo for the profile before the password`() {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA, true)
        core.me.step = 2
        tap("Выбрать фото")
        camera {
            val camera = Robolectric.buildActivity(ShotActivity::class.java).setup()
            camera.get().seen.value = sunset(900, 600)
            camera.pause().stop().destroy()
        }
        see("Убрать фото")
        assertEquals(512, core.me.photo!!.width)
        enter()
        core.lock()
        // The password is forgotten: there is an identity, and another one is being made instead.
        tap("Забыли пароль?")
        tap("Оставить старую базу")
        tap("Создать новую личность")
        core.me.step = 2
        tap("Выбрать фото")
        camera {
            val camera = Robolectric.buildActivity(ShotActivity::class.java).setup()
            camera.get().seen.value = sunset(900, 600)
            camera.pause()
            assertFalse(camera.get().isFinishing)
            camera.stop().destroy()
        }
        see("Убрать фото")
        core.me.step = 0
        val late = Robolectric.buildActivity(ShotActivity::class.java).setup()
        late.get().seen.value = sunset(60, 80)
        late.pause().stop().destroy()
        assertNull(core.snapped)
    }

    /** Somebody comes by a link of a friend: the words of the new identity are seen before it. */
    @Test
    fun `link waits while the words are written down`() {
        core.arrived = "msgr:somebody"
        core.me.step = PASSWORD_STEP
        type("Пароль", PASSWORD)
        type("Пароль ещё раз", PASSWORD)
        tap("Создать")
        see("Слова записаны")
        screen.mainClock.advanceTimeBy(2_000)
        assertEquals("msgr:somebody", core.arrived)
        tap("Слова записаны")
        see("msgr:somebody")
    }
}

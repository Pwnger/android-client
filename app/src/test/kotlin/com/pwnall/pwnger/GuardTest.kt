package com.pwnall.pwnger

import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricPrompt
import android.app.NotificationManager
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import java.io.File
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowBiometricPrompt
import org.robolectric.shadows.ShadowSystemClock

/** Sign-in by fingerprint, another app's icon and the memory check. */
class GuardTest : Stage() {
    @Before
    fun vault() = Vault.install()

    private fun finger(yes: Boolean = true) {
        until("fingerprint question") { ShadowBiometricPrompt.getCurrentPrompt() }
        screen.runOnUiThread {
            if (yes) ShadowBiometricPrompt.authenticateCurrentSessionSuccessfully()
            else ShadowBiometricPrompt.authenticateCurrentSessionWithError(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, "нет")
        }
        screen.waitForIdle()
    }

    private fun away(time: Duration = Duration.ZERO) {
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ShadowSystemClock.advanceBy(time)
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    private fun enable(password: String = PASSWORD) {
        tap("Открывать отпечатком")
        see("Пароль нужен один раз")
        type("Пароль", password)
        tap("Сохранить")
    }

    @Test
    fun `every profile has a password and a finger of its own`() {
        val second = "пароль второго"
        fun files() = app.noBackupFilesDir.list().orEmpty().filter { it.startsWith("messages2") || it == "finger2" }
        enter()
        meet("Борис")
        settings()
        enable()
        finger()
        until("fingerprint on") { core.finger.on.takeIf { it } }
        val own = core.finger
        tap("Сменить профиль")
        see("Новый профиль")
        shot("profiles")
        tap("Новый профиль")
        see("Разговор без посредников")
        assertFalse(core.finger.on)
        // Thought better of it: the first one asks for its finger at once.
        back()
        finger()
        see("Борис")
        assertEquals(1, core.profile)
        assertSame("whoever forgets it later forgets this one", own, core.finger)
        // The exchange nearby is on only here, and stays so while another profile is open.
        core.settings.bluetooth = true
        core.session.value!!.setOffline(true)

        settings()
        tap("Сменить профиль")
        tap("Новый профиль")
        see("Разговор без посредников")
        enter(second)
        assertEquals(2, core.settings.profile)
        assertFalse(core.settings.bluetooth)
        settings()
        enable(second)
        finger()
        until("fingerprint on") { core.finger.on.takeIf { it } }
        assertTrue(Vault.keys.keys.containsAll(listOf("finger", "finger2")))
        tap("Сменить профиль")
        tap("Profile1")
        finger(false)
        see("Profile1")
        shot("profile-door")
        type("Пароль", second)
        tap("Открыть")
        see("Неверный пароль")
        tap("Вернуться в Profile2")
        finger()
        see("Пока никого")

        // Behind a locked door there is no choice, and what is deleted there takes nothing of the other one with it.
        core.lockByHand()
        see("Profile2")
        gone("Вернуться в")
        gone("Сменить профиль")
        tap("Забыли пароль?")
        tap("Удалить безвозвратно")
        see("Удалить всё безвозвратно?")
        tap("Удалить безвозвратно")
        until("the other profile") { (core.profile == 1).takeIf { it } }
        assertEquals(emptyList<String>(), files())
        assertFalse("finger2" in Vault.keys)
        see("С возвращением")
        type("Пароль", PASSWORD)
        tap("Открыть")
        see("Борис")
        until("the exchange nearby is on") { core.status.value?.offline?.takeIf { it } }
        assertTrue(core.settings.bluetooth)
    }

    @Test
    fun `fingerprint login`() {
        enter()
        settings()
        Vault.empty = true
        enable()
        see("Добавьте отпечаток в настройках телефона")
        gone("Добавьте отпечаток в настройках телефона")
        assertFalse(core.finger.on)
        Vault.empty = false
        enable("не тот пароль")
        see("ароль")
        assertNull(ShadowBiometricPrompt.getCurrentPrompt())
        type("Пароль", PASSWORD)
        shot("finger-on")
        tap("Сохранить")
        finger(false)
        see("Отпечаток не подтверждён")
        gone("Отпечаток не подтверждён")
        assertFalse(core.finger.on)
        enable()
        finger()
        until("fingerprint on") { core.finger.on.takeIf { it } }

        // The write broke off halfway: the password remains, not a crash.
        val file = File(app.noBackupFilesDir, "finger")
        val whole = file.readBytes()
        val key = Vault.keys.getValue("finger")
        file.writeBytes(whole.copyOf(5))
        tap("Выйти")
        tap("Открыть отпечатком")
        see("Отпечатки на телефоне изменились")
        assertFalse(core.finger.on)
        gone("Отпечатки на телефоне изменились")
        Vault.keys["finger"] = key
        type("Пароль", PASSWORD)
        tap("Открыть")
        see("Пока никого")
        settings()
        enable()
        finger()
        until("fingerprint on again") { core.finger.on.takeIf { it } }

        // Closed by hand: the fingerprint is not asked until requested.
        tap("Выйти")
        see("С возвращением")
        assertNull(ShadowBiometricPrompt.getCurrentPrompt())
        shot("finger-enter")
        tap("Открыть отпечатком")
        finger(false)
        assertNull(core.session.value)
        tap("Открыть отпечатком")
        finger()
        see("Пока никого")
        assertFalse(core.byHand)

        // Closed without us: it is asked at once on return.
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        core.lock()
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        finger()
        see("Пока никого")

        // A password is still being looked at, and it may be that of duress: not before that is over, and then by itself.
        core.checks.value = 1
        core.lock()
        away()
        see("С возвращением")
        assertNull(ShadowBiometricPrompt.getCurrentPrompt())
        screen.onNodeWithText("Открыть отпечатком").assertDoesNotExist()
        core.checks.value = 0
        finger()
        see("Пока никого")
        // Nor while the entrance itself opens the database, and a wrong password does not use the question up.
        core.entering = true
        core.lock()
        away()
        see("С возвращением")
        assertNull(ShadowBiometricPrompt.getCurrentPrompt())
        // The observers of Compose hear of a write outside a snapshot only some time later here.
        Snapshot.withMutableSnapshot { core.entering = false }
        finger()
        see("Пока никого")

        // A new password goes under the fingerprint at once.
        settings()
        tap("Сменить пароль")
        type("Старый пароль", PASSWORD)
        type("Новый пароль", "новый пароль 2")
        type("Новый пароль ещё раз", "новый пароль 2")
        tap("Сменить")
        finger()
        see("Пароль изменён")
        tap("Выйти")
        tap("Открыть отпечатком")
        finger()
        see("Пока никого")

        // Another finger was added to the phone: the key is gone.
        Vault.keys.clear()
        core.lock()
        away()
        see("Отпечатки на телефоне изменились")
        assertFalse(core.finger.on)
        type("Пароль", "новый пароль 2")
        tap("Открыть")
        see("Пока никого")
    }

    @Test
    fun `the question at entry hides the chats but letters arrive`() {
        enter()
        val (friend, me) = meet("Борис")
        settings()
        assertEquals(Settings.NEVER, core.settings.askAfter)
        enable()
        finger()
        // A fingerprint is turned on for the sake of the question at the entrance: it appears by itself.
        until("asking at once") { core.settings.askAfter.takeIf { it == 0 } }
        shot("protection")
        core.visit()
        val session = core.session.value
        away()
        see("Ввести пароль")
        shot("curtain")
        finger(false)
        val notes = shadowOf(app.getSystemService(NotificationManager::class.java))
        friend.sendText(me, null, "Ты где?")
        until("letter behind the curtain") { core.talks.value!!.single().takeIf { it.unread == 1 } }
        until("notification") { notes.allNotifications.find { it.extras.getString("android.title") == "Новое сообщение" } }
        assertFalse(core.visible.value)
        screen.onNodeWithText("Борис").assertDoesNotExist()
        tap("Открыть отпечатком")
        finger()
        gone("Ввести пароль")
        assertTrue(core.visible.value)
        // The same for what covers the chats.
        core.checks.value = 1
        away()
        see("Ввести пароль")
        assertNull(ShadowBiometricPrompt.getCurrentPrompt())
        core.checks.value = 0
        finger()
        gone("Ввести пароль")

        // A password that was being typed does not wait for whoever lifts the curtain.
        settings()
        tap("Удалить аккаунт")
        type("Пароль", PASSWORD)
        away()
        finger()
        gone("Ввести пароль")
        assertTrue(screen.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].isEmpty())
        core.visit()

        // The password opens the same, and the connection does not break.
        away()
        finger(false)
        tap("Ввести пароль")
        type("Пароль", "не тот пароль")
        tap("Открыть")
        see("Неверный пароль")
        assertTrue(core.hidden)
        type("Пароль", PASSWORD)
        shot("curtain-password")
        tap("Открыть")
        until("opened") { core.visible.value.takeIf { it } }
        assertSame(session, core.session.value)
        see("Борис")

        // With a delay: back earlier, nothing is asked.
        core.settings.askAfter = 5
        away()
        assertFalse(core.hidden)
        away(Duration.ofMinutes(6))
        assertTrue(core.hidden)
        // Leaving once more must not lift the curtain.
        away()
        assertTrue(core.hidden)
        finger()
        until("opened") { core.visible.value.takeIf { it } }

        // Going to pick a photo is not leaving if one is back within a minute.
        core.settings.askAfter = 0
        tap("Борис")
        choose("Фото")
        away(Duration.ofSeconds(30))
        assertFalse(core.hidden)
        // The question was turned down without leaving our window: whoever leaves now, leaves.
        choose("Фото")
        answer(null as Intent?)
        away(Duration.ofSeconds(1))
        assertTrue(core.hidden)
        finger()
        until("opened") { core.visible.value.takeIf { it } }
        choose("Фото")
        away(Duration.ofMinutes(2))
        assertTrue(core.hidden)
        finger()
        until("opened") { core.visible.value.takeIf { it } }
        // A question about a permission lies over our window: it takes nobody away.
        choose("Геопозиция")
        until("question") { shadowOf(screen.activity).lastRequestedPermission }
        away(Duration.ofSeconds(1))
        assertTrue(core.hidden)
        assertSame(session, core.session.value)
    }

    @Test
    fun `foreign name and icon`() {
        enter()
        settings()
        tap("Имя и значок в меню")
        shot("looks")
        fun doors() = app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(app.packageName), 0)
            .map { it.activityInfo.name.substringAfterLast('.') }
        assertEquals(listOf("Own"), doors())
        for (look in listOf(Look.Notes, Look.Weather, Look.Calculator)) {
            if (look == Look.Notes) tap(app.getString(look.title)) else screen.runOnUiThread { screen.activity.wear(look) }
            assertEquals(look, app.look)
            assertEquals(listOf(look.name), doors())
            // Android will close the previous window: the app opens a new one itself, and a second tap does not disturb it.
            assertEquals(look.door(app), shadowOf(app).nextStartedActivity.component)
            tap(app.getString(R.string.look_calculator))
            assertNull(shadowOf(app).nextStartedActivity)
        }
        val (friend, me) = meet("Борис")
        val notes = shadowOf(app.getSystemService(NotificationManager::class.java))
        screen.activityRule.scenario.recreate()
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        friend.sendText(me, null, "Ты где?")
        until("notification without a word about letters") { notes.allNotifications.find { it.extras.getString("android.title") == "Есть новое" } }
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        screen.runOnUiThread { screen.activity.wear(Look.Own) }
        assertEquals(listOf("Own"), doors())
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, app.packageManager.getComponentEnabledSetting(Look.Own.door(app)))
    }

    @Test
    fun `duress password`() {
        enter()
        meet("Борис")
        back()
        settings()
        enable()
        finger()
        until("fingerprint on") { core.finger.on.takeIf { it } }
        fun set(real: String, new: String, again: String = new) {
            type("Настоящий пароль", real)
            type("Пароль под принуждением", new)
            type("Пароль под принуждением ещё раз", again)
            tap("Сохранить")
        }
        tap("Пароль под принуждением")
        shot("duress")
        set(PASSWORD, "другой пароль", "не тот")
        see("Пароли не совпадают")
        // For its few seconds the hint covers the button.
        gone("Пароли не совпадают")
        set(PASSWORD, PASSWORD)
        see("должны различаться")
        gone("должны различаться")
        set(PASSWORD, "другой пароль")
        see("Пароль под принуждением задан")
        assertFalse(core.finger.on)
        see("Включён: вместо входа стирает этот профиль")
        // The fingerprint can be turned back on, but with a warning.
        tap("Открывать отпечатком")
        see("Приложить палец заставить проще")
        type("Пароль", PASSWORD)
        tap("Сохранить")
        finger()
        until("fingerprint on") { core.finger.on.takeIf { it } }

        tap("Выйти")
        type("Пароль", "другой пароль")
        tap("Открыть")
        // The words of the new identity are not shown: it looks like an ordinary login.
        see("Пока никого")
        assertFalse(core.finger.on)
        assertFalse(core.session.value!!.hasDuress())

        // The same password instead of the real one with the messages open: the database is closed and erased.
        meet("Вера")
        back()
        settings()
        tap("Пароль под принуждением")
        set("другой пароль", "третий пароль")
        see("Пароль под принуждением задан")
        tap("24 слова")
        type("Пароль", "третий пароль")
        tap("Показать")
        // At once, as with the others: a question about the password would tell that something has happened.
        see("Пока никого")
        core.session.value!!.checkPassword("третий пароль")

        settings()
        tap("Пароль под принуждением")
        set("третий пароль", "четвёртый пароль")
        see("Пароль под принуждением задан")
        gone("Пароль под принуждением задан")
        tap("Пароль под принуждением")
        tap("Убрать пароль под принуждением")
        see("Сначала введите настоящий пароль")
        gone("Сначала введите настоящий пароль")
        type("Настоящий пароль", "третий пароль")
        tap("Убрать пароль под принуждением")
        until("password removed") { core.session.value!!.hasDuress().takeIf { !it } }

        // The same at the question on coming back: an empty list of chats opens at once.
        settings()
        tap("Пароль под принуждением")
        set("третий пароль", "пятый пароль")
        see("Пароль под принуждением задан")
        core.visit()
        meet("Глеб")
        core.settings.askAfter = 0
        away()
        // Left and back again while the password is being looked at: it is asked for anew.
        type("Пароль", "третий пароль")
        tap("Открыть")
        until("being looked at") { core.checks.value.takeIf { it == 1 } }
        away()
        until("looked at") { core.checks.value.takeIf { it == 0 } }
        assertTrue(core.hidden)
        fun untouched() {
            val typed = screen.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            assertTrue(typed.isNotEmpty() && typed.all { it.config[SemanticsProperties.EditableText].isEmpty() })
            assertTrue(screen.onAllNodes(hasText("Неверный пароль")).fetchSemanticsNodes().isEmpty())
        }
        untouched()
        // And a mistake of whoever has left is not told to the next one.
        type("Пароль", "не тот пароль")
        tap("Открыть")
        until("being looked at") { core.checks.value.takeIf { it == 1 } }
        away()
        until("looked at") { core.checks.value.takeIf { it == 0 } }
        screen.waitForIdle()
        untouched()
        type("Пароль", "третий пароль")
        tap("Открыть")
        until("inside") { core.hidden.takeIf { !it } }
        // What is said of the chats that go now, and has not been shown yet, is not for the next ones: also a changed password.
        settings()
        tap("Сменить пароль")
        type("Старый пароль", "третий пароль")
        type("Новый пароль", "третий пароль")
        type("Новый пароль ещё раз", "третий пароль")
        tap("Сменить")
        until("being changed") { core.checks.value.takeIf { it == 1 } }
        away()
        until("changed") { core.checks.value.takeIf { it == 0 } }
        assertTrue(core.hidden)
        core.say("О прежней базе")
        // The page of the entrance in between would tell it from the ordinary password.
        val old = core.session.value
        val service = Robolectric.buildService(LinkService::class.java, Intent(app, LinkService::class.java)).create().startCommand(0, 1)
        var bare = false
        val eye = core.scope.launch(Dispatchers.Main) { core.session.collect { if (it == null && !core.hidden) bare = true } }
        type("Пароль", "пятый пароль")
        // Frame by frame: that page must not even fade away over the chats.
        screen.mainClock.autoAdvance = false
        tap("Открыть")
        until("the chats") {
            screen.mainClock.advanceTimeByFrame()
            core.session.value?.takeIf { !core.hidden && it !== old }
        }
        repeat(5) {
            screen.mainClock.advanceTimeByFrame()
            assertTrue(screen.onAllNodes(hasText("С возвращением")).fetchSemanticsNodes().isEmpty())
        }
        screen.mainClock.autoAdvance = true
        see("Пока никого")
        eye.cancel()
        assertFalse(bare)
        screen.mainClock.advanceTimeBy(1_000)
        for (past in listOf("О прежней базе", "Пароль изменён")) assertTrue(screen.onAllNodes(hasText(past)).fetchSemanticsNodes().isEmpty())
        // The notification of the service has not blinked either.
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        core.lock()
        until("the service stops") { shadowOf(service.get()).isStoppedBySelf.takeIf { it } }
        service.destroy()
        // At the entrance nobody finds it either.
        type("Пароль", "не тот пароль")
        tap("Открыть")
        until("being looked at") { core.entering.takeIf { it } }
        away()
        until("looked at") { core.entering.takeIf { !it } }
        screen.waitForIdle()
        untouched()
        type("Пароль", "пятый пароль")
        tap("Открыть")
        see("Пока никого")

        // "Log out" in the notification counts even while the new database opens.
        settings()
        tap("Пароль под принуждением")
        set("пятый пароль", "шестой пароль")
        see("Пароль под принуждением задан")
        core.visit()
        val last = core.session.value
        away()
        type("Пароль", "шестой пароль")
        tap("Открыть")
        until("being opened") { core.renewing.value.takeIf { it && core.session.value == null } }
        core.lock()
        until("it is over") { screen.onAllNodes(hasText("С возвращением")).fetchSemanticsNodes().isNotEmpty().takeIf { it && !core.hidden } }
        assertNull(core.session.value)
        type("Пароль", "шестой пароль")
        tap("Открыть")
        see("Пока никого")
        assertTrue(core.session.value !== last)
        assertFalse(core.hidden)
        assertTrue(core.talks.value!!.isEmpty())

        // Logged out while the password is still being looked at: the entrance does not offer the fingerprint of what is gone.
        settings()
        tap("Пароль под принуждением")
        set("шестой пароль", "седьмой пароль")
        see("Пароль под принуждением задан")
        gone("Пароль под принуждением задан")
        tap("Открывать отпечатком")
        type("Пароль", "шестой пароль")
        tap("Сохранить")
        finger()
        until("fingerprint on") { core.finger.on.takeIf { it } }
        core.scope.launch { core.uncover("седьмой пароль") }
        until("being looked at") { core.checks.value.takeIf { it == 1 } }
        core.lock()
        until("the entrance") { screen.onAllNodes(hasText("С возвращением")).fetchSemanticsNodes().isNotEmpty().takeIf { it } }
        // Meanwhile neither the button is there nor the question of the system.
        val offered = screen.onAllNodes(hasText("Открыть отпечатком")).fetchSemanticsNodes().isNotEmpty()
        assertFalse(offered && core.checks.value > 0)
        until("looked at") { core.checks.value.takeIf { it == 0 } }
        until("fingerprint off") { core.finger.on.takeIf { !it } }
        see("С возвращением")

        // On a page too whoever logs out meanwhile stays out.
        type("Пароль", "седьмой пароль")
        tap("Открыть")
        see("Пока никого")
        settings()
        tap("Пароль под принуждением")
        set("седьмой пароль", "восьмой пароль")
        see("Пароль под принуждением задан")
        val login = core.scope.launch { core.ask("восьмой пароль") { s, now -> s.checkPassword(now) } }
        until("being opened") { core.renewing.value.takeIf { it && core.session.value == null } }
        core.lock()
        until("it is over") { login.isCompleted.takeIf { it } }
        assertNull(core.session.value)
        see("С возвращением")

        // Logged out before it is set: the entrance does not tell whoever stands there that there is one.
        type("Пароль", "восьмой пароль")
        tap("Открыть")
        see("Пока никого")
        settings()
        tap("Пароль под принуждением")
        set("восьмой пароль", "девятый пароль")
        until("being set") { core.checks.value.takeIf { it == 1 } }
        core.lock()
        until("set") { core.checks.value.takeIf { it == 0 } }
        see("С возвращением")
        screen.mainClock.advanceTimeBy(1_000)
        assertTrue(screen.onAllNodes(hasText("Пароль под принуждением задан")).fetchSemanticsNodes().isEmpty())

        // Left and back again while this one is being looked at: it is asked for anew, as with the ordinary one.
        type("Пароль", "восьмой пароль")
        tap("Открыть")
        see("Пока никого")
        core.settings.askAfter = 0
        away()
        val former = core.session.value
        type("Пароль", "девятый пароль")
        tap("Открыть")
        until("being looked at") { core.checks.value.takeIf { it == 1 } }
        away()
        until("the new one") { core.session.value?.takeIf { it !== former && !core.renewing.value } }
        assertTrue(core.hidden)
        type("Пароль", "девятый пароль")
        tap("Открыть")
        until("open") { core.hidden.takeIf { !it } }
        see("Пока никого")

        // The same at the entrance.
        core.lock()
        type("Пароль", "девятый пароль")
        tap("Открыть")
        until("being opened") { core.entering.takeIf { it } }
        away()
        until("the database") { core.session.value }
        assertTrue(core.hidden)
    }
}

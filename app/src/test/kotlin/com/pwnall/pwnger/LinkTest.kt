package com.pwnall.pwnger

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Duration
import com.pwnall.pwnger.ui.Mood
import com.pwnall.pwnger.ui.Page
import com.pwnall.pwnger.ui.mood
import com.pwnall.pwnger.ui.words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowPowerManager
import uniffi.msgr.Content
import uniffi.msgr.Link
import uniffi.msgr.Status

/** Everything that lives without a screen: the service, notifications, locking by time. */
class LinkTest : Stage() {
    private val notes get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private fun titles() = notes.allNotifications.map { it.extras.getString(Notification.EXTRA_TITLE) }

    private fun come(intent: Intent) = screen.runOnUiThread {
        InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(screen.activity, intent)
    }

    private fun leave() = screen.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
    private fun here() = screen.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)

    @Test
    fun `service keeps the connection and closes the database`() {
        enter()
        assertEquals(LinkService::class.java.name, shadowOf(app).nextStartedService.component!!.className)
        val service = Robolectric.buildService(LinkService::class.java, Intent(app, LinkService::class.java)).create().startCommand(0, 1)
        // While there is a connection, the main screen says nothing about it.
        see("Чаты")
        assertEquals("the notification says nothing about the connection", listOf("Фоновая служба"), titles())
        assertNull(service.get().onBind(null))
        // No network at all: there is nobody to answer and nothing to connect to.
        val networks = app.getSystemService(ConnectivityManager::class.java)
        val watch = shadowOf(networks).networkCallbacks.single()
        val main = shadowOf(android.os.Looper.getMainLooper())
        // The real one says so at once.
        watch.onAvailable(networks.activeNetwork!!)
        main.idle()
        val awake = ShadowPowerManager.getLatestWakeLock()
        assertTrue("the processor may fall asleep", awake.isHeld)
        watch.onLost(networks.activeNetwork!!)
        main.idleFor(java.time.Duration.ofSeconds(10))
        assertTrue("the core had no time to stop Tor", awake.isHeld)
        main.idleFor(java.time.Duration.ofSeconds(30))
        assertFalse("the battery drains without a network", awake.isHeld)
        watch.onAvailable(networks.activeNetwork!!)
        main.idle()
        assertTrue("the network is back and we sleep", awake.isHeld)

        // A message is announced only when the screen is not visible, and without a name.
        val (friend, me) = meet("Борис")
        friend.sendText(me, null, "видно и так")
        see("видно и так")
        assertFalse("Новое сообщение" in titles())
        back()
        leave()
        friend.sendText(me, null, "секрет")
        until("notification") { titles().takeIf { "Новое сообщение" in it } }
        assertFalse(notes.allNotifications.any { "секрет" in it.extras.toString() || "Борис" in it.extras.toString() })
        here()
        until("notification removed") { titles().takeIf { "Новое сообщение" !in it } }
        // One's own message from the background is not news, although an unread one still lies there.
        leave()
        core.session.value!!.sendText(core.talks.value!!.single().id, null, "отвечаю")
        until("replied") { core.talks.value!!.single().last?.takeIf { it.outgoing } }
        assertFalse("Новое сообщение" in titles())
        here()

        // What is half-written is not lost even when the database was closed without us.
        tap("Борис")
        type("Сообщение", "не дописал")
        leave()
        core.lock()
        here()
        type("Пароль", PASSWORD)
        tap("Открыть")
        tap("Борис")
        see("не дописал")
        back()

        // The screen went off: the database closes only if asked to.
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNotNull(core.session.value)
        core.settings.lockWithScreen = true
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        until("closed") { (core.session.value == null).takeIf { it } }
        until("service stopped") { shadowOf(service.get()).isStoppedBySelf.takeIf { it } }
        service.destroy()
        assertFalse("the battery drains for nothing", awake.isHeld)

        // Went off while the database was opening: it closes at once, and the sign-in screen says so.
        val power = shadowOf(app.getSystemService(android.os.PowerManager::class.java))
        power.turnScreenOn(false)
        type("Пароль", PASSWORD)
        tap("Открыть")
        see("Приложение свернули. Введите пароль")
        assertNull(core.session.value)
        gone("•".repeat(PASSWORD.length))
        power.turnScreenOn(true)

        // After a reboot there are no keys: we remind to open, unless no notifications are wanted.
        core.settings.notify = false
        val before = titles().size
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(before, titles().size)
        core.settings.notify = true
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(titles().any { it == "Откройте приложение, чтобы снова получать сообщения" })
        val back = Robolectric.buildService(LinkService::class.java).create()
        back.get().onStartCommand(null, 0, 1)
        assertTrue(shadowOf(back.get()).isStoppedBySelf)
        back.destroy()

        // The "Log out" button in the notification.
        type("Пароль", PASSWORD)
        tap("Открыть")
        see("Борис")
        val lock = Robolectric.buildService(LinkService::class.java).create()
        lock.get().onStartCommand(Intent("com.pwnall.pwnger.LOCK"), 0, 1)
        assertNull(core.session.value)
        lock.destroy()
    }

    @Test
    fun `three kinds of notifications`() {
        enter()
        val (boris, me) = meet("Борис")
        back()
        meet("Вера")
        val chat = core.talks.value!!.first { it.name == "Борис" }.id
        fun note(text: String) = until("notification '$text'") {
            notes.allNotifications.map { it.extras.getString(Notification.EXTRA_TITLE) to it.extras.getString(Notification.EXTRA_TEXT) }.find { (title, more) -> "$title/$more" == text }
        }
        // A chat with somebody else is open: this message has to be announced.
        core.settings.detail = 1
        boris.sendText(me, null, "первое")
        note("Борис/Новое сообщение")
        assertFalse(notes.allNotifications.any { "первое" in it.extras.toString() })
        // No name on a locked screen.
        assertEquals("Новое сообщение", notes.allNotifications.first { it.extras.getString(Notification.EXTRA_TITLE) == "Борис" }.publicVersion.extras.getString(Notification.EXTRA_TITLE))
        core.settings.detail = 2
        boris.sendText(me, null, "второе")
        note("Борис/второе")
        // A disappearing message does not get into a notification.
        boris.setTimer(me, 86_400)
        until("time came") { core.talks.value!!.first { it.id == chat }.last?.content as? uniffi.msgr.Content.Timer }
        boris.sendText(me, null, "третье")
        note("Борис/Новое сообщение")
        // The notification was tapped: this chat opened, and nothing more is said about it.
        come(Intent().putExtra(MainActivity.CHAT, chat))
        assertEquals(chat, (core.pages.last() as Page.Chat).id)
        until("notifications removed") { titles().takeIf { "Борис" !in it } }
        boris.sendText(me, null, "четвёртое")
        see("четвёртое")
        assertFalse("Борис" in titles())
        come(Intent().putExtra(MainActivity.CHAT, 12345L))
        assertEquals(chat, (core.pages.last() as Page.Chat).id)
        // Tapped while the database is closed: the chat opens after the login.
        core.lock()
        come(Intent().putExtra(MainActivity.CHAT, chat))
        // Back from a password manager through the icon.
        come(Intent(Intent.ACTION_MAIN))
        type("Пароль", PASSWORD)
        tap("Открыть")
        until("chat from the notification") { core.pages.last() as? Page.Chat }
        assertEquals(chat, (core.pages.last() as Page.Chat).id)
        // The name given to somebody who is hidden now leaves the notification of a group, and that stays.
        back()
        val trip = boris.createGroup("Поход", "Боб")
        boris.callToGroup(trip, me)
        val ours = until("invitation") { core.talks.value?.find { it.name == "Поход" } }.id
        core.session.value!!.joinGroup(ours, "Я")
        until("in the group") { (core.talks.value?.find { it.id == ours } as? Talk.Crowd)?.takeIf { it.group.standing == uniffi.msgr.Standing.MEMBER } }
        core.go(Page.Settings)
        boris.sendText(trip, null, "завтра")
        note("Поход/Борис: завтра")
        core.session.value!!.run { hide(chat, "тайное слово").also { conceal() } }
        note("Поход/Боб: завтра")
        core.session.value!!.run { reveal("тайное слово", veils()); hide(chat, null) }
        until("chat visible again") { core.talks.value?.find { it.id == chat } }
        // Under a borrowed icon there is no name, whatever was chosen.
        back()
        meet("Глеб")
        screen.runOnUiThread { screen.activity.wear(Look.Notes) }
        boris.sendText(me, null, "пятое")
        until("notification without a name") { titles().takeIf { "Есть новое" in it } }
        assertFalse("Борис" in titles())
        screen.runOnUiThread { screen.activity.wear(Look.Own) }
    }

    @Test
    fun `connection state in words and a sign`() {
        fun status(link: Link, carried: Boolean = false, mailbox: Boolean? = null, offline: Boolean = false, waiting: Int = 0) =
            Status(link = link, mailbox = mailbox, carried = carried, offline = offline, share = false, nearby = 2, waiting = waiting)
        val res = screen.activity.resources
        assertEquals(Mood.Resting, mood(null))
        assertEquals(Mood.Resting, mood(status(Link.Off)))
        assertEquals(Mood.Seeking, mood(status(Link.Starting(40))))
        assertEquals(Mood.Blocked, mood(status(Link.Blocked)))
        assertEquals(Mood.Resting, mood(status(Link.Offline)))
        assertEquals("Нет интернета, ждём", res.words(status(Link.Offline)).first)
        assertEquals(Mood.Linked, mood(status(Link.Off, carried = true)))
        assertTrue("40" in res.words(status(Link.Starting(40))).first)
        val (_, more) = res.words(status(Link.Ready, mailbox = false, offline = true, waiting = 3))
        assertEquals(3, more.split(" · ").size)
    }

    @Test
    fun `link from another app and the camera`() {
        enter(notes = false)
        // Notifications are asked about at once and only once.
        allow(Manifest.permission.POST_NOTIFICATIONS, false)
        // Next about work during sleep, and once as well.
        val power = until("question about working in sleep") { shadowOf(screen.activity).nextStartedActivity }
        assertEquals(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, power.action)
        assertTrue(core.settings.asked)
        val link = friend().invite("Анна").link
        come(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org/")))
        assertNull(core.arrived)
        come(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        see(link.take(40))
        // Without the camera permission the window closes, and we say why.
        val scan = Robolectric.buildActivity(ScanActivity::class.java).setup()
        val asked = until("camera question") { shadowOf(scan.get()).lastRequestedPermission }
        assertTrue(Manifest.permission.CAMERA in asked.requestedPermissions)
        scan.get().decide(asked, false)
        see("Камера недоступна")
        assertTrue(scan.get().isFinishing)
        scan.pause().stop().destroy()
    }

    @Test
    fun `link from the clipboard fills in by itself`() {
        enter()
        val board = app.getSystemService(android.content.ClipboardManager::class.java)
        fun copied(text: String) = board.setPrimaryClip(android.content.ClipData.newPlainText("", text))
        val link = friend().invite("Анна").link
        copied(" $link ")
        core.go(Page.Open)
        see(link.take(40))
        back()
        // We do not offer our own link and do not touch other text.
        for (own in listOf(true, false)) {
            copied(if (own) link else "пароль от почты")
            core.copied = if (own) link else null
            core.go(Page.Open)
            see("Вставить")
            screen.onAllNodes(androidx.compose.ui.test.hasText("msgr:", substring = true)).assertCountEquals(0)
            back()
        }
    }

    /** A long press on a field opens the system's "Paste" bar. */
    @Test
    fun `link is pasted with a long press`() {
        enter()
        core.go(Page.Open)
        see("Ссылка")
        app.getSystemService(android.content.ClipboardManager::class.java)
            .setPrimaryClip(android.content.ClipData.newPlainText("", "msgr:2:проба"))
        screen.onNode(androidx.compose.ui.test.hasSetTextAction() and androidx.compose.ui.test.hasText("Ссылка"))
            .performTouchInput { longClick() }
        repeat(20) {
            screen.mainClock.advanceTimeBy(100)
            shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        }
        screen.waitForIdle()
    }

    /** A bunch of letters is still being scrolled to when the finger comes: from here on nothing pulls the person down. */
    @Test
    fun `a finger is stronger than new letters`() {
        enter()
        val (friend, me) = meet("Борис")
        repeat(30) { friend.sendText(me, null, "Письмо $it") }
        see("Письмо 29")
        // The list keeps rows that are not on the screen.
        fun shown(text: String) = screen.onAllNodes(androidx.compose.ui.test.hasText(text, substring = true)).fetchSemanticsNodes().any { it.layoutInfo.isPlaced }
        fun frame() {
            screen.mainClock.advanceTimeByFrame()
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        screen.mainClock.autoAdvance = false
        repeat(25) { friend.sendText(me, null, "Пачка $it") }
        until("scroll halfway") { frame(); true.takeIf { shown("Пачка") && !shown("Письмо 24") } }
        screen.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, 100f)) }
            advanceEventTime(500) // no fling
            up()
        }
        friend.sendText(me, null, "Вдогонку")
        until("arrived") { frame(); core.talks.value?.firstOrNull { (it.last?.content as? Content.Text)?.text == "Вдогонку" } }
        repeat(120) { frame() }
        assertFalse(shown("Пачка 24") || shown("Вдогонку"))

        // What comes under a finger waits for it: the list goes down only if it was let go near the end.
        fun last(text: String) = until(text) { frame(); core.talks.value?.firstOrNull { (it.last?.content as? Content.Text)?.text == text } }
        val list = screen.onNode(androidx.compose.ui.test.hasScrollToIndexAction())
        list.performTouchInput { down(center); repeat(3) { moveBy(Offset(0f, 30f)) } }
        core.session.value!!.sendText(core.talks.value!!.single().id, null, "Своё")
        last("Своё")
        repeat(120) { frame() }
        assertFalse(shown("Своё"))
        list.performTouchInput { advanceEventTime(500); up() }
        until("to own letter") { frame(); true.takeIf { shown("Своё") } }
        repeat(60) { frame() }
        list.performTouchInput { down(center); repeat(3) { moveBy(Offset(0f, 30f)) } }
        repeat(8) { friend.sendText(me, null, "Под пальцем $it") }
        last("Под пальцем 7")
        repeat(120) { frame() }
        assertFalse(shown("Под пальцем 7"))
        list.performTouchInput { advanceEventTime(500); up() }
        until("to new letters") { frame(); true.takeIf { shown("Под пальцем 7") } }
    }

    @Test
    fun `long chat and photo zoom`() {
        enter()
        val (friend, me) = meet("Борис")
        repeat(40) { friend.sendText(me, null, "Письмо $it") }
        see("Письмо 39")
        screen.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performTouchInput { repeat(6) { down(center); moveBy(Offset(0f, 900f)); up() } }
        see("К последним сообщениям")
        shot("scrolled")
        // Letters that have come while another page was open do not move the ones being read.
        fun inSight() = (10..39).filter { screen.onAllNodes(androidx.compose.ui.test.hasText("Письмо $it", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        val stood = inSight()
        assertFalse("$stood", 39 in stood)
        val chat = core.talks.value!!.single().id
        screen.runOnUiThread { core.go(Page.About(chat)) }
        until("chat closed") { stood.takeIf { inSight().isEmpty() } }
        repeat(30) { friend.sendText(me, null, "Без вас $it") }
        until("arrived") { core.talks.value?.firstOrNull { (it.last?.content as? Content.Text)?.text == "Без вас 29" } }
        back()
        until("same chat at the same place") { inSight().intersect(stood.toSet()).firstOrNull() }
        tap("К последним сообщениям")
        see("Без вас 29")
        // Nor does the line of a long letter: it takes several screens.
        friend.sendText(me, null, (1..200).joinToString("\n") { "Строка $it" })
        val long = androidx.compose.ui.test.hasText("Строка 200", substring = true)
        see("Строка 9")
        assertTrue(screen.onAllNodes(long).fetchSemanticsNodes().isEmpty())
        shot("cut")
        tap("Нажмите, чтобы увидеть полностью")
        see("Строка 200")
        screen.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToIndex(0)
        screen.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performTouchInput { repeat(2) { down(center); moveBy(Offset(0f, 900f)); advanceEventTime(500); up() } }
        screen.waitForIdle()
        fun line() = screen.onAllNodes(long).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y
        val at = line()!!
        screen.runOnUiThread { core.go(Page.About(chat)) }
        until("chat closed") { "да".takeIf { line() == null } }
        friend.sendText(me, null, "После длинного")
        until("arrived") { core.talks.value?.firstOrNull { (it.last?.content as? Content.Text)?.text == "После длинного" } }
        back()
        until("same line at the same place") { line()?.takeIf { kotlin.math.abs(it - at) < 2 } }
        screen.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToIndex(0)
        see("После длинного")
        // A bunch comes while the list is still on its way to the letter before it.
        fun came(text: String) { until(text) { core.talks.value?.firstOrNull { (it.last?.content as? Content.Text)?.text == text } } }
        screen.mainClock.autoAdvance = false
        friend.sendText(me, null, "Перед пачкой")
        came("Перед пачкой")
        screen.mainClock.advanceTimeBy(48)
        repeat(20) { friend.sendText(me, null, "Пачка $it") }
        came("Пачка 19")
        screen.mainClock.advanceTimeBy(48)
        screen.mainClock.autoAdvance = true
        see("Пачка 19")
        val photo = java.io.ByteArrayOutputStream().also { sunset(900, 600).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        friend.sendPhoto(me, null, photo.toByteArray(), false)
        tap("Фото размыто, нажмите, чтобы открыть")
        tap("Фото")
        until("photo full screen") { core.pages.last() as? Page.Photo }
        screen.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput {
            pinch(center - Offset(40f, 0f), center - Offset(300f, 0f), center + Offset(40f, 0f), center + Offset(300f, 0f))
        }
        shot("zoomed")
        back()
        // The contact dropped off the network: the message waits with us.
        friend.lock()
        type("Сообщение", "Ты где?")
        tap("Отправить")
        see("ждёт отправки")
        shot("waiting")
    }
}

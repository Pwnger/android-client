package com.pwnall.pwnger

import android.Manifest
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.location.Location
import android.location.LocationManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.BadParcelableException
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.OpenableColumns
import android.provider.Settings
import android.system.ErrnoException
import android.system.OsConstants
import android.view.View
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.net.toUri
import com.pwnall.pwnger.ui.Page
import com.pwnall.pwnger.ui.point
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.time.Duration
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.util.DataSource
import uniffi.msgr.Content
import uniffi.msgr.Fate
import uniffi.msgr.Letter
import uniffi.msgr.Shape
import uniffi.msgr.Words

/** A video of this size and length, whatever really lies there. All videos of the database look alike to the shadow. */
fun film(where: String, width: Int, height: Int, ms: Long) {
    val at = DataSource.toDataSource(where)
    for ((key, value) in listOf(
        MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH to width, MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT to height,
        MediaMetadataRetriever.METADATA_KEY_DURATION to ms, MediaMetadataRetriever.METADATA_KEY_BITRATE to 8_000_000,
    )) ShadowMediaMetadataRetriever.addMetadata(at, key, value.toString())
}

private class Other : ContentProvider() {
    val files = mutableMapOf<String, Triple<ByteArray?, Long?, String>>()
    private fun file(uri: Uri) = files.getValue(uri.lastPathSegment!!)
    override fun onCreate() = true
    override fun getType(uri: Uri) = file(uri).third

    /** What it says once instead of what it was asked. */
    var card: MatrixCursor? = null

    /** Its author did not think of such a question. */
    var strict = false

    /** It does not answer until it is let go. */
    var silent: CountDownLatch? = null
    override fun query(uri: Uri, columns: Array<String>?, b: String?, c: Array<String>?, d: String?) =
        if (silent?.await() != null) null else if (strict) throw IllegalArgumentException() else card?.also { card = null } ?: MatrixCursor(columns).apply { addRow(arrayOf<Any?>(uri.lastPathSegment, file(uri).second)) }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val copy = File.createTempFile("other", null, context!!.cacheDir).apply { writeBytes(file(uri).first ?: throw FileNotFoundException()) }
        return ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, a: String?, b: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, a: String?, b: Array<String>?) = 0
}

/** Places, files, videos and what comes from other programs. */
class SendTest : Stage() {
    private val only get() = core.talks.value!!.single()

    private fun letters() = core.session.value!!.messages(only.id, 50)

    /** Another program with files. A file of size `null` is there no more. */
    private val other by lazy {
        Other().apply {
            attachInfo(app, ProviderInfo().apply { authority = "other.program" })
            ShadowContentResolver.registerProviderInternal("other.program", this)
        }
    }

    /** Another program gives us something. */
    private fun share(intent: Intent) {
        screen.activityRule.scenario.onActivity { androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, intent) }
        screen.waitForIdle()
    }

    private fun content(name: String, bytes: ByteArray?, size: Long? = bytes?.size?.toLong(), type: String = "application/octet-stream"): Uri {
        other.files[name] = Triple(bytes, size, type)
        return "content://other.program/$name".toUri()
    }

    private fun fix(places: LocationManager, metres: Float, lat: Double = 48.858370) {
        // Answers come once a second at most.
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        val now = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = lat
            longitude = 2.294481
            accuracy = metres
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
        shadowOf(places).simulateLocation(now)
        screen.waitForIdle()
    }

    @Test
    fun `location without a map`() {
        enter()
        val (friend, me) = meet("Борис")
        val places = app.getSystemService(LocationManager::class.java)
        choose("Геопозиция")
        allow(Manifest.permission.ACCESS_FINE_LOCATION, false)
        see("Нет доступа к местоположению")
        gone("Нет доступа к местоположению")

        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(places).setLocationEnabled(false)
        choose("Геопозиция")
        see("Местоположение выключено")
        tap("Включить")
        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, shadowOf(screen.activity).nextStartedActivity.action)
        tap("Закрыть")

        shadowOf(places).setLocationEnabled(true)
        shadowOf(places).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        choose("Геопозиция")
        see("Определяем, где вы")
        // While there is no position, there is nothing to send.
        tap("Отправить")
        assertTrue(letters().isEmpty())
        fix(places, 34.2f)
        see("Точность: ±35 м")
        fix(places, 8f, 48.858371)
        see("Точность: ±8 м")
        // Worse than before is not needed.
        fix(places, 90f, 1.0)
        see("Точность: ±8 м")
        shot("spot-sending")
        // The coordinates themselves are not shown before sending.
        assertTrue(screen.onAllNodes(hasText("48.85", substring = true)).fetchSemanticsNodes().isEmpty())
        tap("Отправить")
        val got = friend.hears(me) { it.content is Content.Spot }.content as Content.Spot
        assertEquals("48.858371,2.294481" to 8, got.point to got.accuracy)
        // Without a wish of the person it is an ordinary letter on both sides.
        see("48.858371, 2.294481")
        assertFalse(letters().single().once || friend.messages(me, 1).single().once)
        until("phone no longer listens") { shadowOf(places).getLegacyLocationRequests(LocationManager.GPS_PROVIDER).isEmpty().takeIf { it } }

        // For one viewing, because the person has said so.
        choose("Геопозиция")
        fix(places, 5f)
        see("Точность: ±5 м")
        tap("Один просмотр")
        shot("spot-once")
        tap("Отправить")
        assertTrue(friend.hears(me) { it.content is Content.Place }.once)
        gone("Точность: ±5 м")
        until("own view once") { letters().last().takeIf { it.once && it.content is Content.Place } }

        // There are no maps on the phone: the person picks the site.
        friend.sendSpot(me, null, -33.8567844, 151.2152967, 12, false)
        see("-33.856784, 151.215297")
        shot("spot")
        tap("-33.856784, 151.215297")
        see("узнает это место")
        shot("spot-sites")
        for ((site, part) in listOf("OpenStreetMap" to "mlat=-33.856784&mlon=151.215297", "Google Maps" to "query=-33.856784%2C151.215297", "Yandex Maps" to "pt=151.215297,-33.856784")) {
            tap(site)
            val asked = shadowOf(screen.activity).nextStartedActivity.dataString!!
            assertTrue(asked, asked.contains(part))
            tap("-33.856784, 151.215297")
        }
        tap("Закрыть")

        // An app with maps appeared: the system window does the picking.
        val maps = ComponentName("some.maps", "some.maps.Map")
        shadowOf(app.packageManager).run {
            addActivityIfNotPresent(maps)
            addIntentFilterForActivity(maps, IntentFilter(Intent.ACTION_VIEW).apply { addDataScheme("geo") })
        }
        tap("-33.856784, 151.215297")
        val chooser = shadowOf(screen.activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertEquals("geo:-33.856784,151.215297?q=-33.856784,151.215297", chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!.dataString)
        back()
        see("Геопозиция")
    }

    @Test
    fun `file is described not fully or in the wrong order`() {
        val file = content("kept.bin", ByteArray(5))
        fun about(vararg said: Pair<String, Any?>): Offered {
            other.card = MatrixCursor(said.map { it.first }.toTypedArray()).apply { addRow(said.map { it.second }) }
            return runBlocking { core.about(file) }
        }
        about(OpenableColumns.SIZE to 7L, OpenableColumns.DISPLAY_NAME to "a.txt").run { assertEquals("a.txt" to 7L, name to size) }
        // The size it keeps to itself is seen from the file.
        about(OpenableColumns.DISPLAY_NAME to "b.txt").run { assertEquals("b.txt" to 5L, name to size) }
        about().run { assertEquals("kept.bin" to 5L, name to size) }
        other.strict = true
        about().run { assertEquals("kept.bin" to 5L, name to size) }
    }

    @Test
    fun `file as is, a big one with a question`() {
        enter()
        val (friend, me) = meet("Борис")
        val bytes = ByteArray(300_000) { (it * 31).toByte() }
        choose("Файл")
        answer(content("отчёт.pdf", bytes))
        val got = friend.hears(me) { (it.content as? Content.File)?.ready == true }.content as Content.File
        assertEquals("отчёт.pdf", got.name)
        assertArrayEquals(bytes, friend.file(got.blob))

        choose("Файл")
        answer(content("кино.mkv", bytes, 200L shl 20))
        see("Большой файл")
        shot("heavy")
        tap("Отмена")
        choose("Файл")
        answer(content("диск.iso", bytes, 5L shl 30))
        see("Файл больше 256 МБ")
        gone("Файл больше 256 МБ")
        choose("Файл")
        answer(content("кино.mkv", bytes, 200L shl 20))
        tap("Всё равно отправить")
        friend.hears(me) { (it.content as? Content.File)?.run { ready && name == "кино.mkv" } == true }
        // Two of them, chosen before another page has covered the chat: each is asked about on its own.
        val chat = core.talks.value!!.single().id
        screen.runOnUiThread {
            core.go(Page.About(chat))
            core.studio.picked[chat] = listOf("раз.mkv", "два.mkv").map { Picked(content(it, bytes, 200L shl 20), null) }
        }
        back()
        for (name in listOf("раз.mkv", "два.mkv")) {
            tap("Всё равно отправить")
            friend.hears(me) { (it.content as? Content.File)?.run { ready && this.name == name } == true }
        }
        assertTrue(core.studio.picked[chat].isNullOrEmpty())
        choose("Файл")
        answer(content("нет.txt", null))
        see("Файл не прочитался или не записался")

        // A received file cannot be opened, only saved.
        val blob = friend.newFile()
        friend.writeFile(blob, 0, java.nio.ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { flip() })
        friend.sendFile(me, null, blob, Shape.File("план.txt"), false)
        see("план.txt")
        shot("files")
        val out = File(app.cacheDir, "saved")
        tap("Сохранить на телефон")
        answer(served(out))
        see("Этот файл уже не зашифрован")
        assertArrayEquals(bytes, out.readBytes())
        gone("Этот файл уже не зашифрован")
        hold("план.txt", 0.2f)
        tap("Удалить у меня")
        see("У собеседника они останутся")
        tap("Удалить")
        gone("план.txt")
        assertTrue(letters().none { (it.content as? Content.File)?.name == "план.txt" })
    }

    @Test
    fun `a cloud that is silent does not hold up what comes after it`() {
        enter()
        val (friend, me) = meet("Борис")
        val closed = CountDownLatch(1)
        val silent = content("облако.bin", ByteArray(9))
        shadowOf(app.contentResolver).registerInputStream(silent, object : InputStream() {
            override fun read(): Int {
                closed.await()
                throw IOException()
            }

            override fun close() = closed.countDown()
        })
        choose("Файл")
        answer(silent)
        until("the copying") { core.studio.makings.singleOrNull() }
        tap("Отмена")
        choose("Файл")
        answer(content("рядом.bin", ByteArray(9)))
        friend.hears(me) { (it.content as? Content.File)?.run { ready && name == "рядом.bin" } == true }
        // Another one does not even open.
        val open = CountDownLatch(1)
        val shut = content("туча.bin", ByteArray(9))
        shadowOf(app.contentResolver).registerInputStreamSupplier(shut) {
            open.await()
            ByteArrayInputStream(ByteArray(9))
        }
        choose("Файл")
        answer(shut)
        until("the opening") { core.studio.makings.singleOrNull() }
        tap("Отмена")
        choose("Файл")
        answer(content("ещё рядом.bin", ByteArray(9)))
        friend.hears(me) { (it.content as? Content.File)?.run { ready && name == "ещё рядом.bin" } == true }
        open.countDown()
        // A third one does not even say its name: it goes without that.
        val word = CountDownLatch(1)
        other.silent = word
        choose("Файл")
        answer(content("немая.bin", ByteArray(9)))
        friend.hears(me) { (it.content as? Content.File)?.run { ready && name == "немая.bin" } == true }
        // So does one that another program has shared.
        share(Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, content("чужая.bin", ByteArray(9))))
        see("Кому отправить")
        tap("Борис")
        tap("Отправить")
        friend.hears(me) { (it.content as? Content.File)?.run { ready && name == "чужая.bin" } == true }
        other.silent = null
        word.countDown()
        // Whoever has given it up need not hear that it has failed.
        assertTrue(screen.onAllNodes(hasText("Файл не прочитался или не записался")).fetchSemanticsNodes().isEmpty())
        // A fourth one does not let us see whether it is a photo: then it does not go at all, and the person is told.
        val look = CountDownLatch(1)
        val mist = content("туман.bin", ByteArray(9))
        shadowOf(app.contentResolver).registerInputStreamSupplier(mist) {
            look.await()
            ByteArrayInputStream(ByteArray(9))
        }
        share(Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, mist))
        see("Кому отправить")
        tap("Борис")
        tap("Отправить")
        see("Файл не прочитался или не записался")
        assertEquals(Page.Share, core.pages.last())
        look.countDown()
        assertTrue(letters().none { (it.content as? Content.File)?.name == "туман.bin" })
    }

    @Test
    fun `no piece of a file is left where it was being saved`() {
        val out = File(app.cacheDir, "piece")
        val full = IOException(ErrnoException("write", OsConstants.ENOSPC))
        val told = runCatching { writeFile(app.contentResolver, served(out)) { it.write(ByteArray(9)); throw full } }
        assertEquals(full, told.exceptionOrNull())
        assertFalse(out.exists())
        assertEquals(R.string.disk_full, failure(full))
        assertEquals(R.string.file_failed, failure(IOException()))
        writeFile(app.contentResolver, served(out)) { it.write(ByteArray(9)) }
        assertEquals(9, out.length())
    }

    @Test
    fun `upload is cancelled, download is stopped`() {
        enter()
        val (friend, _) = meet("Борис")
        friend.lock()
        val big = ByteArray(3 shl 20) { it.toByte() }
        choose("Файл")
        answer(content("видео.bin", big))
        see("Отправка вложения")
        shot("uploading")
        tap("Отменить отправку")
        until("no letter") { (letters().isEmpty() && core.session.value!!.status().waiting == 0).takeIf { it } }
    }

    @Test
    fun `video with a choice of quality`() {
        enter()
        meet("Борис")
        val from = Uri.parse("content://other.program/film.mp4")
        choose("Видео")
        answer(from)
        see("Этот телефон не может это воспроизвести")
        gone("Этот телефон не может это воспроизвести")
        film(from.toString(), 1920, 1080, 60_000)
        choose("Видео")
        answer(from)
        see("Отправить видео")
        see("480p")
        shot("prepare")
        screen.onNode(hasContentDescription("Качество")).performSemanticsAction(SemanticsActions.SetProgress) { set -> set(3f).let {} }
        see("1080p")
        see("Один просмотр")
        tap("Отправить")
        // There is no real video in it: nothing goes to the contact.
        see("Файл не прочитался или не записался")
        assertTrue(letters().isEmpty())
        assertTrue(core.studio.makings.isEmpty())
    }

    @Test
    fun `the last letter before the lock and the name for another link`() {
        enter()
        val (friend, _) = meet("Борис")
        type("Сообщение", "недописанно")
        val field = screen.onNode(hasSetTextAction() and hasText("недописанно")).fetchSemanticsNode().config[SemanticsActions.SetText]
        screen.runOnUiThread {
            // Nobody has drawn it yet.
            assertTrue(field.action!!(AnnotatedString("недописанное")))
            core.lock()
        }
        type("Пароль", PASSWORD)
        tap("Открыть")
        tap("Борис")
        see("недописанное")
        // What comes from another program meanwhile is newer than the field.
        screen.runOnUiThread {
            core.giveDraft(only.id, Words("из другой программы"))
            core.lock()
        }
        type("Пароль", PASSWORD)
        tap("Открыть")
        tap("Борис")
        see("из другой программы")
        back()

        val (first, second) = listOf("Вера", "Глеб").map { friend.invite(it).link }
        core.arrived = first
        type(label(R.string.contact_name), "Вера")
        core.arrived = second
        until("another link") { screen.onAllNodes(hasText(second)).fetchSemanticsNodes().firstOrNull() }
        assertTrue("the name was for another person", screen.onAllNodes(hasText("Вера")).fetchSemanticsNodes().isEmpty())

        // One chat slides away under another that has its draft at hand: only the open one answers for its field.
        val boris = only.id
        meet("Вера")
        val vera = core.session.value!!.contacts().first { it.name == "Вера" }.id
        fun open(chat: Long) {
            while (core.pages.size > 1) core.pages.removeAt(core.pages.lastIndex)
            core.pages.add(Page.Chat(chat))
        }
        screen.runOnUiThread { open(boris) }
        until("the field of the first") { core.editor?.takeIf { it.first == boris } }
        screen.runOnUiThread {
            core.giveDraft(vera, Words("и сюда"))
            open(vera)
        }
        see("и сюда")
        screen.waitForIdle()
        assertEquals(vera, core.editor?.first)
    }

    @Test
    fun `video circle with two cameras waits for a decision`() {
        enter()
        val (friend, me) = meet("Борис")
        film("MediaDataSource", ROUND, TALL, 5_000)
        val s = core.session.value!!
        s.attach(only.id, s.newFile(), Shape.Circle(5_000))
        core.studio.look(only.id)
        see("Второе окно можно двигать")
        shot("circle-review")
        see("0:05")
        tap("Воспроизвести")
        // A draft survives locking.
        core.lock()
        type("Пароль", PASSWORD)
        tap("Открыть")
        tap("Борис")
        see("Второе окно можно двигать")
        tap("Отправить")
        see("Файл не прочитался или не записался")
        // It did not work out: the recording is still there, and so is the letter it answers.
        see("Второе окно можно двигать")
        friend.sendText(me, null, "Покажи")
        val asked = until("question") { letters().find { it.content is Content.Text } }
        core.studio.send(only.id, Along(asked.seq, true), null)
        see("Не отвечать")
        assertTrue(core.studio.returned.isEmpty())
        tap("Отменить запись")
        gone("Второе окно можно двигать")
        assertNull(core.session.value!!.draft(only.id).blob)

        // A circle and a video of the contact.
        film("MediaDataSource", ROUND, ROUND, 5_000)
        for (shape in listOf(Shape.Circle(5_000), Shape.Video(640, 360, 5_000))) {
            val blob = friend.newFile()
            friend.writeFile(blob, 0, java.nio.ByteBuffer.allocateDirect(1000))
            friend.sendFile(me, null, blob, shape, false)
        }
        until("both arrived") { letters().filter { (it.content as? Content.Circle)?.ready == true || (it.content as? Content.Video)?.ready == true }.takeIf { it.size == 2 } }
        shot("films")
        // Whoever watches a video that has just been deleted is taken back to the chat.
        val video = letters().single { it.content is Content.Video }
        core.go(Page.Watch(only.id, video.seq, (video.content as Content.Video).blob, 640, 360))
        core.session.value!!.removeLetter(only.id, video.seq)
        until("viewer closed") { (core.pages.last() is Page.Chat).takeIf { it } }
        // No chat has such a number, so it cannot be read: what was known of it counts no more.
        core.studio.drafts[-1] = core.studio.drafts.getValue(only.id)
        core.studio.look(-1)
        until("what waits is not known") { (-1L !in core.studio.drafts).takeIf { it } }
    }

    @Test
    fun `another app shares`() {
        enter()
        val (friend, me) = meet("Борис")
        back()
        // A path instead of an address could point to a file of our own. What came before it does not go in its place.
        share(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "прежнее"))
        see("Кому отправить")
        share(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Uri.fromFile(File(app.noBackupFilesDir, "messages"))))
        gone("Кому отправить")
        see("Не удалось прочитать то, чем поделились")
        assertNull(core.shared)
        // Before Android 13 a single thing of an unknown kind spoils the reading of everything.
        share(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "прежнее"))
        share(object : Intent(ACTION_SEND) {
            override fun getCharSequenceExtra(name: String?) = throw BadParcelableException("чужое")
        })
        gone("Кому отправить")
        assertNull(core.shared)
        assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, screen.activity.window.decorView.importantForAutofill)
        share(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "передумали"))
        see("Кому отправить")
        // The page is still open when something else comes: that is what goes.
        share(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "адрес кафе"))
        see("Кому отправить")
        shot("share")
        tap("Борис")
        see("адрес кафе")
        assertTrue(letters().isEmpty())
        tap("Отправить")
        friend.hears(me, "адрес кафе")
        share(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "лучше не надо"))
        see("Кому отправить")
        core.back()
        assertNull("turned down, it does not come up again", core.shared)
        // Into the chat that is on the screen: the field shows it at once.
        assertTrue(core.pages.last() is Page.Chat)
        screen.runOnIdle { core.giveDraft(only.id, Words("прямо сюда")) }
        see("прямо сюда")
        screen.runOnIdle { core.giveDraft(only.id, Words("")) }
        gone("прямо сюда")

        val photo = ByteArrayOutputStream().also { sunset(300, 200).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        share(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, content("закат.png", photo, type = "image/png")))
        see("Кому отправить")
        core.pages.last().let { assertEquals(Page.Share, it) }
        tap("Борис")
        see("Отправить: Борис?")
        tap("Отправить")
        see("Повернуть")
        tap("Отправить")
        friend.hears(me) { (it.content as? Content.Photo)?.ready == true }
        // The second one cannot be opened, is no photo or has nothing in it: the first does not go alone either, or a new try would
        // send it twice.
        for ((bad, type) in listOf(null to "image/png", ByteArray(0) to "image/png", ByteArray(0) to "text/plain", ByteArray(100) to "video/mp4", ByteArray(100) to "application/octet-stream")) {
            val name = if (type == "application/octet-stream") "Кот.pwngerStick" else "нет"
            share(Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(content("закат.png", photo, type = "image/png"), content(name, bad, type = type))))
            see("Кому отправить")
            tap("Борис")
            tap("Отправить")
            see("Файл не прочитался или не записался")
            assertEquals(Page.Share, core.pages.last())
            assertEquals(1, letters().count { it.content is Content.Photo })
            gone("Файл не прочитался или не записался")
        }
        share(Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(content("закат.png", photo, type = "image/png"), content("ещё.png", photo, type = "application/octet-stream"))))
        see("Кому отправить")
        tap("Борис")
        see("2 файла")
        // The chat has hidden meanwhile: its name must not stay on the screen, and nothing goes there.
        val secret = only.id
        core.tell { it.hide(secret, "тайное слово"); it.conceal() }
        gone("2 файла")
        assertEquals(Page.Share, core.pages.last())
        core.tell { it.reveal("тайное слово", it.veils()); it.hide(secret, null) }
        see("2 файла")
        tap("Отправить")
        fun Letter.photo() = (content as? Content.Photo)?.ready == true
        until("two more photos") { friend.messages(me, 50).count { !it.outgoing && it.photo() }.takeIf { it == 3 } }
        assertFalse(letters().any { it.fate == Fate.FAILED })

        // Several videos are made anew too: as files they would give away where they were shot.
        val films = List(2) { "content://other.program/film$it.mp4" }
        for (film in films) film(film, 640, 360, 5_000)
        share(Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(films.mapIndexed { i, _ -> content("film$i.mp4", ByteArray(100), type = "video/mp4") })))
        see("Кому отправить")
        tap("Борис")
        tap("Отправить")
        see("Файл не прочитался или не записался")
        assertTrue(letters().none { it.content is Content.File })
        // The provider does not know what it is, but the program has said it.
        share(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, content("film0.mp4", ByteArray(100), type = "application/octet-stream")))
        see("Кому отправить")
        tap("Борис")
        tap("Отправить")
        until("video is prepared, not sent as a file") { core.pages.last() as? Page.Prepare }
        // Nobody has said it: the file itself does.
        share(Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, content("film1.mp4", ByteArray(100))))
        see("Кому отправить")
        tap("Борис")
        tap("Отправить")
        until("the other video is prepared too") { (core.pages.last() as? Page.Prepare)?.takeIf { it.file.lastPathSegment == "film1.mp4" } }
        // It cannot be looked into just now, but the name says what it is.
        for (vague in listOf("application/octet-stream", "*/*")) {
            share(Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, content("поход.MOV", ByteArray(100), type = vague)))
            see("Кому отправить")
            tap("Борис")
            tap("Отправить")
            see("Этот телефон не может это воспроизвести")
            gone("Этот телефон не может это воспроизвести")
            assertTrue(letters().none { it.content is Content.File })
        }
        // A sound under such a name is no video, and the program says so.
        share(Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, content("запись.3gp", ByteArray(100), type = "audio/3gpp")))
        see("Кому отправить")
        tap("Борис")
        tap("Отправить")
        until("the sound goes as a file") { letters().firstOrNull { it.content is Content.File } }
        // So is a text, though Android takes this ending for a film.
        share(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, content("main.ts", ByteArray(100), type = "text/plain")))
        see("Кому отправить")
        tap("Борис")
        tap("Отправить")
        until("the text goes as a file") { letters().firstOrNull { (it.content as? Content.File)?.name == "main.ts" } }
        // A big one is asked about here as well.
        share(Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, content("архив.zip", ByteArray(100), 100L shl 20)))
        see("Кому отправить")
        tap("Борис")
        tap("Отправить")
        see("Большой файл")
        tap("Отмена")
        gone("Большой файл")
        assertTrue(letters().none { (it.content as? Content.File)?.name == "архив.zip" })
        tap("Борис")
        tap("Отправить")
        tap("Всё равно отправить")
        until("the big file goes") { letters().firstOrNull { (it.content as? Content.File)?.name == "архив.zip" } }

        // The chat under it goes away: what was shared still waits for another one, and the page of another chat stays.
        core.visit(only.id)
        core.go(Page.Photo(only.id, 1, 1))
        core.go(Page.About(99))
        share(Intent(Intent.ACTION_SEND_MULTIPLE).putCharSequenceArrayListExtra(Intent.EXTRA_TEXT, arrayListOf("кафе", null, "парк")))
        core.tell { it.removeContact(only.id) }
        until("no chat") { core.talks.value?.takeIf { it.isEmpty() } }
        assertEquals(listOf(Page.Home, Page.About(99), Page.Share), core.pages.toList())
        assertEquals("кафе\nпарк", core.shared?.text)
        // A page that is somewhere below comes up: twice in the list, it would end the program.
        core.go(Page.Open)
        core.go(Page.Share)
        core.go(Page.Open)
        assertEquals(listOf(Page.Home, Page.About(99), Page.Share, Page.Open), core.pages.toList())
        see("Открыть ссылку или код")
    }
}

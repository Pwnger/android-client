package com.pwnall.pwnger

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanRecord
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkInfo
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pManager
import android.os.ParcelFileDescriptor
import android.system.Os
import com.sun.jna.Library
import com.sun.jna.Native
import java.io.Closeable
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBluetoothAdapter
import org.robolectric.shadows.ShadowBluetoothDevice
import org.robolectric.shadows.ShadowBluetoothGattServer
import org.robolectric.shadows.ShadowBluetoothServerSocket
import org.robolectric.shadows.ShadowBluetoothSocket
import org.robolectric.shadows.ShadowNetworkInfo
import org.robolectric.shadows.ShadowWifiP2pManager
import org.robolectric.shadows.WifiP2pGroupBuilder
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import uniffi.msgr.Content
import uniffi.msgr.Link
import uniffi.msgr.Session

interface C : Library {
    fun setenv(name: String, value: String, replace: Int): Int
    fun socketpair(domain: Int, type: Int, protocol: Int, both: IntArray): Int
    fun shutdown(fd: Int, how: Int): Int
    fun close(fd: Int): Int
}

private val c = Native.load("c", C::class.java)
private val FileDescriptor.number: Int get() = ReflectionHelpers.getField(this, "fd")

/** The core needs a real socket, and Robolectric has none. */
@Implements(ParcelFileDescriptor::class)
class RealPair {
    @RealObject lateinit var real: ParcelFileDescriptor
    private var fd = FileDescriptor()

    @Implementation
    fun getFileDescriptor() = fd

    @Implementation
    fun getFd() = fd.number

    @Implementation
    fun close() {
        if (fd.valid()) c.close(fd.number)
        fd = FileDescriptor()
    }

    companion object {
        @JvmStatic
        @Implementation
        fun createSocketPair(): Array<ParcelFileDescriptor> {
            val both = IntArray(2)
            check(c.socketpair(1, 1, 0, both) == 0)
            return Array(2) {
                val fd = FileDescriptor().also { fd -> ReflectionHelpers.setField(fd, "fd", both[it]) }
                ParcelFileDescriptor(null as ParcelFileDescriptor?).also { made -> Shadow.extract<RealPair>(made).fd = fd }
            }
        }
    }
}

@Implements(Os::class)
class RealOs {
    companion object {
        @JvmStatic
        @Implementation
        fun shutdown(fd: FileDescriptor, how: Int) {
            c.shutdown(fd.number, how)
        }
    }
}

/** Remembers what our radio opened. */
@Implements(BluetoothAdapter::class)
class Adapter : ShadowBluetoothAdapter() {
    @Implementation
    public override fun listenUsingInsecureL2capChannel(): BluetoothServerSocket =
        super.listenUsingInsecureL2capChannel().also { door = it }

    companion object {
        @Volatile var door: BluetoothServerSocket? = null
    }
}

/** Hands over what we tell a neighbour: Robolectric has no such call. */
@Implements(BluetoothGattServer::class)
class Gatt : ShadowBluetoothGattServer() {
    @Implementation
    public override fun addService(service: BluetoothGattService): Boolean {
        pipe = service.characteristics.single()
        desk = this
        return super.addService(service)
    }

    @Implementation
    fun notifyCharacteristicChanged(device: BluetoothDevice, characteristic: BluetoothGattCharacteristic, confirm: Boolean, value: ByteArray): Int {
        said.add(value)
        gattServerCallback.onNotificationSent(device, BluetoothGatt.GATT_SUCCESS)
        return BluetoothStatusCodes.SUCCESS
    }

    companion object {
        @Volatile var desk: Gatt? = null
        @Volatile lateinit var pipe: BluetoothGattCharacteristic
        val said = java.util.concurrent.LinkedBlockingQueue<ByteArray>()
    }
}

@Implements(BluetoothDevice::class)
class Device : ShadowBluetoothDevice() {
    @Implementation
    public override fun createInsecureL2capChannel(psm: Int): BluetoothSocket =
        super.createInsecureL2capChannel(psm).also { calls.add(psm to it) }

    companion object {
        val calls = java.util.concurrent.LinkedBlockingQueue<Pair<Int, BluetoothSocket>>()
    }
}

/** Counts what was given up: Robolectric has no such calls. */
@Implements(WifiP2pManager::class)
class Direct : ShadowWifiP2pManager() {
    @Implementation
    fun cancelConnect(channel: WifiP2pManager.Channel, listener: WifiP2pManager.ActionListener?) {
        stopped++
    }

    @Implementation
    fun stopPeerDiscovery(channel: WifiP2pManager.Channel, listener: WifiP2pManager.ActionListener?) = Unit

    companion object {
        @Volatile var stopped = 0
    }
}

/** Like the real one: closing wakes the reader. */
@Implements(BluetoothSocket::class)
class Socket : ShadowBluetoothSocket() {
    @Implementation
    public override fun close() {
        super.close()
        // Only closing the writing end wakes the one waiting.
        inputStreamFeeder.close()
        outputStream.close()
    }
}

@Implements(BluetoothServerSocket::class)
class Door : ShadowBluetoothServerSocket() {
    @Volatile private var shut = false

    @Implementation
    public override fun accept(timeout: Int): BluetoothSocket {
        while (!shut) {
            try {
                super.accept(50)?.let { return it }
            } catch (_: IOException) {
                // No one yet.
            }
        }
        throw IOException("closed")
    }

    @Implementation
    public override fun close() {
        shut = true
    }
}

@Config(shadows = [RealPair::class, RealOs::class, Adapter::class, Device::class, Socket::class, Door::class, Direct::class, Gatt::class])
class RadioTest : Stage() {
    private lateinit var anna: Session
    private lateinit var boris: Session
    private var his = 0L
    private var hers = 0L

    /** A network of our own: the cable is pulled out here, and other tests run beside us. */
    private val lab by lazy { File(app.cacheDir, "lab").apply { mkdirs() } }

    @Before
    fun ownLab() {
        c.setenv("MSGR_LAB", lab.path, 1)
    }

    @After
    fun commonLab() {
        c.setenv("MSGR_LAB", System.getenv("MSGR_LAB")!!, 1)
    }

    /** Two know each other already, the internet is gone, a message waits at Boris's. */
    private fun apart() {
        anna = friend()
        boris = friend()
        his = boris.join(anna.invite("Борис").link, "Анна", false)
        hers = until("introduction") { anna.contacts().firstOrNull { it.confirmed }?.id }
        until("answer") { boris.contacts().firstOrNull { it.confirmed } }
        // Only Anna goes offline: two on one computer would also be brought together by the Wi-Fi search.
        anna.setOffline(true)
        File(lab, "cut").createNewFile()
        until("connection lost") { listOf(anna, boris).all { it.status().link is Link.Offline }.takeIf { it } }
        boris.sendText(his, null, "Без интернета")
    }

    private fun Session.has(chat: Long) = messages(chat, 10).any { (it.content as? Content.Text)?.text == "Без интернета" }

    private suspend fun far(session: Session, socket: BluetoothSocket, first: Boolean) = Shadow.extract<ShadowBluetoothSocket>(socket).let {
        carry(session, it.outputStreamSink, it.inputStreamFeeder, socket, first)
    }

    @Test
    fun `neighbour announcement reads as in the desktop client`() {
        val data = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 0, 0x81.toByte())
        assertEquals(0x0102030405060708uL to 0x81, parseBeacon(data))
        assertArrayEquals(data, beacon(0x0102030405060708uL, 0x81))
        assertEquals(ULong.MAX_VALUE to 0xFF, parseBeacon(beacon(ULong.MAX_VALUE, 0xFF)))
        for (psm in listOf(0, 0x25, 0x7F, 0x100, 0xFFFF)) assertNull(parseBeacon(beacon(1uL, psm)))
        assertNull(parseBeacon(null))
        assertNull(parseBeacon(ByteArray(9)))
        assertNull(parseBeacon(ByteArray(11)))
    }

    @Test
    fun `letters go over a foreign channel and a break does not hang`() = runBlocking {
        apart()
        val pipes = List(2) { PipedInputStream(1 shl 16).let { to -> to to PipedOutputStream(to) } }
        val done = withTimeout(60_000) {
            val one = async { carry(anna, pipes[0].first, pipes[1].second, { pipes[0].first.close(); pipes[1].second.close() }, true) }
            val two = async { carry(boris, pipes[1].first, pipes[0].second, { pipes[1].first.close(); pipes[0].second.close() }, false) }
            one.await() to two.await()
        }
        assertNotNull(done.first)
        assertNotNull(done.second)
        assertTrue(anna.has(hers))

        // They do not hear us and stay on the line: nobody waits as long as for a silent one.
        val (still, open) = PipedInputStream(1 shl 16).let { it to PipedOutputStream(it) }
        val deaf = object : java.io.OutputStream() {
            override fun write(one: Int) = throw IOException()
        }
        val unheard = async { withTimeout(15_000) { carry(anna, still, deaf, Closeable(open::close), true) } }
        // The neighbour is silent and we were cancelled: waiting out the core's minutes is not allowed.
        val (from, to) = PipedInputStream(1 shl 16).let { it to PipedOutputStream(it) }
        val stuck = launch(Dispatchers.IO) { carry(anna, from, java.io.ByteArrayOutputStream(), Closeable(to::close), true) }
        delay(500)
        withTimeout(5_000) { stuck.cancelAndJoin() }
        // The neighbour left in the middle of the exchange.
        val (gone, end) = PipedInputStream(1 shl 16).let { it to PipedOutputStream(it) }
        end.close()
        assertNull(withTimeout(5_000) { carry(anna, gone, java.io.ByteArrayOutputStream(), Closeable {}, true) })
        assertNull(unheard.await())
    }

    @Test
    fun `lost piece ends the exchange and a flood does not fill the memory`() {
        fun read(vararg pieces: ByteArray) = Wire { true }.also { pieces.forEach(it::hear) }.from.readBytes().toList()
        assertEquals(listOf<Byte>(5, 6, 7), read(byteArrayOf(0, 5, 6), byteArrayOf(1), byteArrayOf(2, 7), byteArrayOf(-1), byteArrayOf(3, 9)))
        assertEquals(listOf<Byte>(5), read(byteArrayOf(0, 5), byteArrayOf(2, 7), byteArrayOf(1, 8)))
        assertEquals(emptyList<Byte>(), read(ByteArray(0), byteArrayOf(0, 5)))
        val flood = Array(5_000) { byteArrayOf((it % 255).toByte(), 1) }
        assertEquals(2048, read(*flood).size)

        val said = mutableListOf<ByteArray>()
        val one = Wire { said.add(it) }
        one.to.write(ByteArray(19))
        assertArrayEquals(ByteArray(20), said.single())
        // Nobody says that there is room for the next one: whoever waits for it is let go by the end.
        val waits = kotlin.concurrent.thread { quietly { one.last() } }
        Thread.sleep(200)
        assertTrue(waits.isAlive)
        one.close()
        waits.join(5_000)
        assertFalse(waits.isAlive)
        assertEquals(1, said.size)
    }

    @Test
    fun `radio accepts a neighbour and goes to it by itself`() = runBlocking {
        apart()
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setEnabled(true)
        shadowOf(app).grantPermissions(*nearbyPermissions.toTypedArray())
        val radio = launch(Dispatchers.IO) { Radio(app, anna, MutableStateFlow(false)).run() }
        try {
            val scanner = shadowOf(adapter.bluetoothLeScanner)
            until("search is on") { scanner.activeScans.takeIf { it.isNotEmpty() } }
            val boriss = adapter.getRemoteDevice("02:00:00:00:00:07")

            // Boris connected himself.
            val guest = Shadow.extract<ShadowBluetoothServerSocket>(Adapter.door!!).deviceConnected(boriss)
            withTimeout(60_000) { assertNotNull(far(boris, guest, true)) }
            until("Anna has the letter") { anna.has(hers).takeIf { it } }
            // The network here is a real one: the database of another test may be heard over it too.
            until("neighbour counted") { (anna.status().nearby > 0).takeIf { it } }

            // Windows opens no channel: it writes into a characteristic. Here it is written anew: `number[1] | bytes`, 255 is the end.
            boris.sendText(his, null, "По кусочкам")
            val desk = Gatt.desk!!.gattServerCallback
            val asks = Gatt.pipe.descriptors.single()
            desk.onMtuChanged(boriss, 100)
            desk.onDescriptorWriteRequest(boriss, 1, asks, false, true, 0, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            val told = object : java.io.InputStream() {
                private var number = 0
                override fun read() = error("by pieces only")
                override fun read(into: ByteArray, off: Int, len: Int): Int {
                    val piece = Gatt.said.poll(30, java.util.concurrent.TimeUnit.SECONDS)!!
                    if (piece[0] == 255.toByte()) return -1
                    assertEquals(number.toByte(), piece[0])
                    number = (number + 1) % 255
                    assertTrue(piece.size in 2..97)
                    return (piece.size - 1).also { piece.copyInto(into, off, 1) }
                }
            }
            val write = object : java.io.OutputStream() {
                private var number = 0
                override fun write(one: Int) = error("by pieces only")
                override fun write(all: ByteArray, off: Int, len: Int) = all.copyOfRange(off, off + len).asList().chunked(96).forEach {
                    desk.onCharacteristicWriteRequest(boriss, 0, Gatt.pipe, false, false, 0, byteArrayOf(number.toByte()) + it)
                    number = (number + 1) % 255
                }
            }
            val last = { desk.onCharacteristicWriteRequest(boriss, 0, Gatt.pipe, false, false, 0, byteArrayOf(-1)) }
            withTimeout(60_000) { assertNotNull(carry(boris, told, write, Closeable {}, true, last)) }
            until("Anna has the second letter") { anna.messages(hers, 10).find { (it.content as? Content.Text)?.text == "По кусочкам" } }
            desk.onConnectionStateChange(boriss, 0, BluetoothProfile.STATE_DISCONNECTED)

            // Now we start: the neighbour's name is greater than ours.
            anna.sendText(hers, null, "И у меня без интернета")
            val hear = scanner.scanCallbacks.single()
            // The radio skips a foreign or damaged advertisement.
            hear.onScanResult(1, heard(boriss, ByteArray(3)))
            // His beacons keep coming, as they do from a real phone.
            val (psm, socket) = until("call to the neighbour") {
                hear.onScanResult(1, heard(boriss, beacon(boris.nearbyName(), 0x85)))
                Device.calls.poll()
            }
            assertEquals(0x85, psm)
            withTimeout(60_000) { assertNotNull(far(boris, socket, false)) }
            assertEquals(ScanSettings.SCAN_MODE_BALANCED, scanner.activeScans.single().scanSettings()!!.scanMode)
            until("Boris has the letter") { boris.messages(his, 10).find { (it.content as? Content.Text)?.text == "И у меня без интернета" } }

            // Under another name there is another channel: by the old one we would be recognised.
            val door = Adapter.door
            anna.moveOn()
            until("another channel") { (Adapter.door !== door).takeIf { it } }
            val anew = until("search is on again") { scanner.scanCallbacks.singleOrNull()?.takeIf { it !== hear } }

            // The scan broke: the radio starts over instead of staying silent.
            anew.onScanFailed(2)
            until("search stopped") { (anew !in scanner.scanCallbacks).takeIf { it } }
        } finally {
            withTimeout(10_000) { radio.cancelAndJoin() }
        }
        anna.setOffline(false)
        assertEquals(0, anna.status().nearby)
    }

    @Test
    @Suppress("DEPRECATION") // The system tells about Wi-Fi Direct only this way.
    fun `group is formed, joined and left, and a foreign one is not touched`() = runBlocking {
        val shadow = Shadow.extract<ShadowWifiP2pManager>(app.getSystemService(WifiP2pManager::class.java))
        anna = friend()
        val told = java.util.concurrent.CopyOnWriteArrayList<Gathering>()
        val air = WifiDirect(app, anna) { told += it }
        val channel = ReflectionHelpers.getField<WifiP2pManager.Channel>(air, "channel")
        // What the phone says after its work: a group has formed, or it has not.
        fun now(name: String?) = shadow.setGroupInfo(channel, name?.let { WifiP2pGroupBuilder.newBuilder().setNetworkName(it).build() })
        fun tell(state: NetworkInfo.DetailedState) {
            val info = ShadowNetworkInfo.newInstance(state, ConnectivityManager.TYPE_WIFI, 0, true, state == NetworkInfo.DetailedState.CONNECTED)
            app.sendBroadcast(Intent(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION).putExtra(WifiP2pManager.EXTRA_NETWORK_INFO, info))
        }
        suspend fun <T> wait(what: suspend () -> T, meanwhile: () -> Unit): T {
            val answer = async(Dispatchers.IO) { what() }
            var said = false
            until("phone answer") {
                val listens = shadowOf(app).registeredReceivers.any { it.intentFilter.hasAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION) }
                if (listens && !said) meanwhile().also { said = true }
                answer.isCompleted.takeIf { it }
            }
            return answer.await()
        }
        Direct.stopped = 0
        // News about something that has ended before changes nothing, only a failure ends the waiting.
        assertEquals(false, wait({ air.join(2412) }) { tell(NetworkInfo.DetailedState.DISCONNECTED); tell(NetworkInfo.DetailedState.FAILED) })
        assertEquals("ours is given up", 1, Direct.stopped)
        assertEquals(Gathering(R.string.wander_looking), told.last())
        assertFalse(wait({ air.inside() }) {})
        val name = anna.nearbyName()
        assertEquals(true, wait({ air.open(2412) }) { now("DIRECT-ms-messages"); tell(NetworkInfo.DetailedState.CONNECTED) })
        assertTrue(wait({ air.inside() }) {})
        assertEquals(name, anna.nearbyName())
        assertEquals(Gathering(R.string.wander_joined), told.last())
        wait({ air.leave() }) { now(null); tell(NetworkInfo.DetailedState.DISCONNECTED) }
        assertFalse(wait({ air.inside() }) {})
        assertTrue("the next ones see somebody new", anna.nearbyName() != name)
        // A printer: neither joined nor broken.
        now("DIRECT-xy-printer")
        assertEquals(false, wait({ air.join(ANYWHERE) }) {})
        assertEquals(Gathering(R.string.wander_foreign), told.last())
        assertFalse(wait({ air.inside() }) {})
        wait({ air.leave() }) { error("a foreign group was touched") }
        // The system refuses at once: there is nothing to give up.
        now(null)
        shadow.setNextActionFailure(WifiP2pManager.BUSY)
        assertEquals(false, wait({ air.open(2437) }) {})
        assertEquals(1, Direct.stopped)
        // The person has to know at once why nothing comes of it, and no longer than it is so.
        assertEquals(Gathering(R.string.wander_opening, refusal = WifiP2pManager.BUSY), told.last())
        assertEquals(false, wait({ air.join(2412) }) { tell(NetworkInfo.DetailedState.FAILED) })
        assertEquals(Gathering(R.string.wander_looking), told.last())
        assertEquals(false, wait({ air.open(2437) }) { tell(NetworkInfo.DetailedState.FAILED) })
        assertEquals("accepted, but no group", Gathering(R.string.wander_opening, refusal = NOTHING), told.last())
        shadowOf(app.getSystemService(WifiManager::class.java)).setWifiState(WifiManager.WIFI_STATE_DISABLED)
        assertTrue(runCatching { air.open(2412) }.exceptionOrNull() is IOException)
    }

    private fun heard(device: BluetoothDevice, data: ByteArray): ScanResult {
        val id = UUID.fromString("8d0c41f7-53b2-4e6a-9b1e-f02c77a6d354")
        val raw = ByteBuffer.allocate(18 + data.size).order(ByteOrder.LITTLE_ENDIAN)
            .put((17 + data.size).toByte()).put(0x21).putLong(id.leastSignificantBits).putLong(id.mostSignificantBits).put(data).array()
        val record: ScanRecord = ReflectionHelpers.callStaticMethod(ScanRecord::class.java, "parseFromBytes", ClassParameter.from(ByteArray::class.java, raw))
        return ScanResult(device, 0, 1, 0, 255, 127, -60, 0, record, 1)
    }
}

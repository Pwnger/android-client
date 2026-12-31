package com.pwnall.pwnger

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel

private val PIPE = UUID.fromString("8d0c41f8-53b2-4e6a-9b1e-f02c77a6d354")

/** By it a neighbour asks to be told. The number is the same for all characteristics. */
private val TELL = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

/** The numbers of pieces go from 0 to 254 and round again. */
private const val END = 255

/** More than the pieces of one round. A neighbour who does not wait for us loses the exchange, not our memory. */
private const val PIECES = 2048

/** An attribute is never longer. */
private const val LONGEST = 512

/** Before the neighbours have agreed on another one. */
private const val MTU = 23

/**
 * The exchange with those who have no L2CAP: Windows. It writes into a characteristic, and notifications answer it. A piece is
 * `number[1] | bytes`, the same as in the core's `crates/bluetooth/src/pieces.rs`: a lost one ends the exchange.
 */
class Wire(val hangUp: () -> Unit = {}, private val send: (ByteArray) -> Boolean) : Closeable {
    @Volatile var mtu = MTU

    /** The neighbour has hung up. */
    val gone = CompletableDeferred<Unit>()
    private val come = LinkedBlockingQueue<ByteArray>()
    private val room = Semaphore(1)
    @Volatile private var over = false
    private var theirs = 0
    private var ours = 0

    /** From the system: must not wait. */
    fun hear(piece: ByteArray) {
        if (over || theirs < 0) return
        if (piece.firstOrNull()?.toUByte()?.toInt() != theirs || come.size >= PIECES) {
            // What came before the end is still read, and nothing after it.
            theirs = -1
            come.add(ByteArray(0))
            return
        }
        theirs = (theirs + 1) % END
        // A bare number carries nothing.
        if (piece.size > 1) come.add(piece)
    }

    /** The system has room for the next one. */
    fun sent() = room.release()

    val from = object : InputStream() {
        private var piece = ByteArray(1)
        private var at = 1

        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toUByte().toInt() }

        override fun read(into: ByteArray, off: Int, len: Int): Int {
            if (at == piece.size) {
                piece = come.take()
                at = 1
            }
            if (piece.isEmpty()) {
                // The end stays the end.
                at = 0
                come.add(piece)
                return -1
            }
            val part = minOf(len, piece.size - at)
            piece.copyInto(into, off, at, at + part)
            at += part
            return part
        }
    }

    val to = object : OutputStream() {
        override fun write(one: Int) = write(byteArrayOf(one.toByte()))

        override fun write(all: ByteArray, off: Int, len: Int) {
            var at = off
            while (at < off + len) {
                // Three bytes of the connection's measure are not for us, and one is the number.
                val part = minOf((mtu - 3).coerceIn(2, LONGEST) - 1, off + len - at)
                say(byteArrayOf(ours.toByte()) + all.copyOfRange(at, at + part))
                ours = (ours + 1) % END
                at += part
            }
        }
    }

    /** Everything has been said. */
    fun last() = say(byteArrayOf(END.toByte()))

    private fun say(piece: ByteArray) {
        room.acquire()
        if (over || !send(piece)) throw IOException()
    }

    override fun close() {
        over = true
        come.add(ByteArray(0))
        room.release()
    }
}

/** The service with the characteristic, open to anybody near. Whoever asks to be told comes to [guests]. */
@SuppressLint("MissingPermission") // `Radio.run` checks it; if revoked on the fly, it catches that too.
class Desk(context: Context, service: UUID, private val guests: Channel<Wire>) : BluetoothGattServerCallback(), Closeable {
    private val here = ConcurrentHashMap<String, Wire>()
    private val mtus = ConcurrentHashMap<String, Int>()
    private val pipe = BluetoothGattCharacteristic(
        PIPE, BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or BluetoothGattCharacteristic.PROPERTY_NOTIFY, BluetoothGattCharacteristic.PERMISSION_WRITE,
    )

    // The system may call back before it has given us the server.
    @Volatile private var server: BluetoothGattServer? = null

    init {
        pipe.addDescriptor(BluetoothGattDescriptor(TELL, BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE))
        server = context.getSystemService(BluetoothManager::class.java)?.openGattServer(context, this)
        server?.addService(BluetoothGattService(service, BluetoothGattService.SERVICE_TYPE_PRIMARY).also { it.addCharacteristic(pipe) })
    }

    override fun onConnectionStateChange(device: BluetoothDevice, status: Int, now: Int) {
        if (now != BluetoothProfile.STATE_DISCONNECTED) return
        mtus -= device.address
        leave(device)
    }

    private fun leave(device: BluetoothDevice) {
        here.remove(device.address)?.let {
            it.close()
            it.gone.complete(Unit)
        }
    }

    override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
        mtus[device.address] = mtu
        here[device.address]?.mtu = mtu
    }

    override fun onDescriptorReadRequest(device: BluetoothDevice, id: Int, offset: Int, descriptor: BluetoothGattDescriptor) {
        val now = if (here.containsKey(device.address)) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
        server?.sendResponse(device, id, BluetoothGatt.GATT_SUCCESS, 0, now)
    }

    override fun onDescriptorWriteRequest(
        device: BluetoothDevice, id: Int, descriptor: BluetoothGattDescriptor, prepared: Boolean, answer: Boolean, offset: Int, value: ByteArray,
    ) {
        leave(device)
        val on = value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        val guest = Wire({ hangUp(device) }) { tell(device, it) }
        mtus[device.address]?.let { guest.mtu = it }
        if (on) here[device.address] = guest
        // Taken only if somebody is free to answer now.
        val taken = !on || guests.trySend(guest).isSuccess
        if (!taken) here -= device.address
        if (answer) server?.sendResponse(device, id, if (taken) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE, 0, null)
    }

    override fun onCharacteristicWriteRequest(
        device: BluetoothDevice, id: Int, characteristic: BluetoothGattCharacteristic, prepared: Boolean, answer: Boolean, offset: Int, value: ByteArray,
    ) {
        here[device.address]?.hear(value)
        if (answer) server?.sendResponse(device, id, BluetoothGatt.GATT_SUCCESS, 0, null)
    }

    override fun onNotificationSent(device: BluetoothDevice, status: Int) {
        here[device.address]?.sent()
    }

    /** A connection that the neighbour has made is not ours to end until we have asked for it too. */
    private fun hangUp(device: BluetoothDevice) {
        server?.connect(device, false)
        server?.cancelConnection(device)
    }

    private fun tell(device: BluetoothDevice, piece: ByteArray): Boolean {
        val server = server ?: return false
        if (Build.VERSION.SDK_INT >= 33) return server.notifyCharacteristicChanged(device, pipe, false, piece) == BluetoothStatusCodes.SUCCESS
        // One characteristic holds the words for everybody here.
        return synchronized(pipe) {
            @Suppress("DEPRECATION") // Before Android 13 there is no other way.
            pipe.setValue(piece) && server.notifyCharacteristicChanged(device, pipe, false)
        }
    }

    override fun close() {
        here.values.forEach {
            it.close()
            quietly { it.hangUp() }
        }
        server?.close()
    }
}

package com.pwnall.pwnger

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ParcelUuid
import android.system.Os
import android.system.OsConstants
import java.io.Closeable
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.lang.System.nanoTime
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uniffi.msgr.Exchanged
import uniffi.msgr.Session

/** The same service id as in the desktop clients. */
private val SERVICE = ParcelUuid.fromString("8d0c41f7-53b2-4e6a-9b1e-f02c77a6d354")

/** So many people are answered at once: a crowd must not take all the memory. */
private const val GUESTS = 3
private val CONNECT = 20.seconds

/** How long we wait for a neighbour that stopped reading: it must not occupy the radio forever. */
private val LAST = 10.seconds

/** Before the radio is tried again. */
private val PAUSE = 10.seconds
private val MOST = 5.minutes

/** Session name and L2CAP channel from a neighbour's advertisement. Programs are given no channels but these. */
fun parseBeacon(data: ByteArray?): Pair<ULong, Int>? {
    if (data?.size != 10) return null
    val b = ByteBuffer.wrap(data)
    return (b.long.toULong() to b.short.toUShort().toInt()).takeIf { it.second in 0x80..0xff }
}

fun beacon(own: ULong, psm: Int): ByteArray =
    ByteBuffer.allocate(10).putLong(own.toLong()).putShort(psm.toShort()).array()

/** What Bluetooth does not work without. */
val radioPermissions: List<String>
    get() = buildList {
        if (Build.VERSION.SDK_INT >= 31) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            // shortcut: on Android 10 and 11 the scan runs while the app is on screen: the background needs
            // permanent location access, which we do not want to ask for.
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

/** What the person is asked for to exchange with neighbours. Each way needs only its own: [LinkService] looks after Wi-Fi. */
val nearbyPermissions: List<String>
    get() = if (Build.VERSION.SDK_INT >= 37) radioPermissions + Manifest.permission.ACCESS_LOCAL_NETWORK else radioPermissions

/** Bluetooth stacks of different phones throw anything, even when being turned off. */
inline fun quietly(work: () -> Unit) {
    try {
        work()
    } catch (_: Exception) {
        // Nothing left to close.
    }
}

/** Exchange with nearby devices over Bluetooth LE. The order is the same as in the core's `crates/bluetooth`. */
@SuppressLint("MissingPermission") // `run` checks it; if revoked on the fly, it catches that too.
class Radio(private val context: Context, private val session: Session, private val works: MutableStateFlow<Boolean>) {
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter

    /** Runs until cancelled. If the radio is turned off or forbidden, it waits. */
    suspend fun run() {
        var pause = PAUSE
        while (true) {
            val began = TimeSource.Monotonic.markNow()
            try {
                val radio = adapter?.takeIf { it.isEnabled && radioPermissions.all(context::allowed) }
                if (radio != null) {
                    // It ends by itself only to begin anew under another name.
                    try {
                        serve(radio)
                    } finally {
                        // Only now all its parts have ended: any of them could have said once more that it works.
                        works.value = false
                    }
                    continue
                }
                pause = PAUSE
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Start over. Broken again and again: less and less often, or the phone would never sleep.
                pause = if (began.elapsedNow() > MOST) PAUSE else (pause * 2).coerceAtMost(MOST)
            }
            delay(PAUSE)
            // Somebody who is looking at the app does not wait that long.
            withTimeoutOrNull(pause - PAUSE) { context.core.visible.first { it } }
        }
    }

    private suspend fun serve(radio: BluetoothAdapter) = coroutineScope {
        val server = radio.listenUsingInsecureL2capChannel()
        val seen = Channel<ScanResult>(16, BufferOverflow.DROP_OLDEST)
        val guests = Channel<BluetoothSocket> { quietly { it.close() } }
        val others = Channel<Wire> { it.close() }
        // Without it the rest still find us.
        val desk = runCatching { Desk(context, SERVICE.uuid, others) }.getOrNull()
        val scan = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) {
                seen.trySend(result)
            }

            override fun onScanFailed(code: Int) {
                seen.close(IOException("scan $code"))
            }
        }
        val refused = AtomicBoolean()
        // Whether others can find us, and whether we look for them. With neither there is no reason to stay awake.
        val calls = MutableStateFlow(false)
        val listens = MutableStateFlow(false)
        val shout = object : AdvertiseCallback() {
            override fun onStartSuccess(effect: AdvertiseSettings) {
                calls.value = true
            }

            override fun onStartFailure(code: Int) {
                calls.value = false
                // The others are about this phone and will not pass.
                if (code == ADVERTISE_FAILED_TOO_MANY_ADVERTISERS || code == ADVERTISE_FAILED_INTERNAL_ERROR) refused.set(true)
            }
        }
        val hear = ScanFilter.Builder().setServiceData(SERVICE, ByteArray(0), ByteArray(0)).build()
        // By default a phone calls once a second and quietly: neighbours would find us only after a long while.
        val open = AdvertiseSettings.Builder().setConnectable(true)
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED).setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH).build()
        val busy = AtomicInteger()
        val own = MutableStateFlow<ULong?>(null)
        try {
            launch(Dispatchers.IO) {
                try {
                    while (true) guests.send(server.accept())
                } catch (e: IOException) {
                    guests.close(e)
                }
            }
            // Each of the two stops its own: from outside it could be stopped just before it starts again.
            launch {
                try {
                    while (true) {
                        val name = session.nearbyName()
                        if (own.value != null && name != own.value) {
                            // Under a new name the old channel would give us away. An exchange is not broken off for that,
                            // but no other begins, see [meetAll].
                            if (busy.get() == 0) {
                                seen.close()
                                break
                            }
                            quietly { radio.bluetoothLeAdvertiser?.stopAdvertising(shout) }
                        } else if (refused.getAndSet(false) || own.value == null) {
                            own.value = name
                            val about = AdvertiseData.Builder().addServiceData(SERVICE, beacon(name, server.psm)).build()
                            quietly { radio.bluetoothLeAdvertiser?.stopAdvertising(shout) }
                            radio.bluetoothLeAdvertiser?.startAdvertising(open, about, shout)
                        }
                        delay(10.seconds)
                    }
                } finally {
                    quietly { radio.bluetoothLeAdvertiser?.stopAdvertising(shout) }
                }
            }
            launch {
                var now: Int? = null
                try {
                    context.core.visible.collectLatest { shown ->
                        // Listening costs the most. A minute more, though: the person may be back at once, and Android
                        // allows five starts in half a minute.
                        if (!shown && now != null) delay(60.seconds)
                        // Before Android 12 nothing is found off the screen: that would need the location all the time.
                        val mode = if (shown) ScanSettings.SCAN_MODE_BALANCED else ScanSettings.SCAN_MODE_LOW_POWER.takeIf { Build.VERSION.SDK_INT >= 31 }
                        if (mode == now) return@collectLatest
                        if (now != null) radio.bluetoothLeScanner?.stopScan(scan)
                        now = mode
                        if (mode != null) radio.bluetoothLeScanner?.startScan(listOf(hear), ScanSettings.Builder().setScanMode(mode).build(), scan)
                        listens.value = mode != null
                    }
                } finally {
                    quietly { radio.bluetoothLeScanner?.stopScan(scan) }
                }
            }
            launch { combine(calls, listens) { a, b -> a || b }.collect { works.value = it } }
            meetAll(seen, guests, others, busy) { own.value.let { it != null && it != session.nearbyName() } }
            coroutineContext.cancelChildren()
        } finally {
            quietly { server.close() }
            quietly { desk?.close() }
            others.cancel()
        }
    }

    /** Whom to come to and when is decided by the core, the same way for Wi-Fi. */
    private suspend fun meetAll(seen: Channel<ScanResult>, guests: Channel<BluetoothSocket>, others: Channel<Wire>, busy: AtomicInteger, stale: () -> Boolean) = coroutineScope {
        suspend fun <C : Closeable> meet(channel: C, talk: suspend (C) -> Unit) {
            busy.incrementAndGet()
            try {
                quietly { channel.use { talk(it) } }
            } finally {
                busy.decrementAndGet()
            }
        }
        // Whoever has come is answered at once, even while we are calling: they may be the very one we call. The rest
        // wait with the system, not here.
        // They have come to the name we had: under the new one they would not know when to come again.
        repeat(GUESTS) {
            launch {
                while (true) select {
                    guests.onReceive { guest -> quietly { guest.use { if (!stale()) meet(it) { exchange(it, false) } } } }
                    others.onReceive { guest ->
                        if (stale()) quietly { guest.use { it.hangUp() } } else meet(guest) {
                            carry(session, it.from, it.to, it, false, it::last)
                            // They hang up themselves when they have heard the last word.
                            withTimeoutOrNull(LAST) { it.gone.await() } ?: it.hangUp()
                        }
                    }
                }
            }
        }
        for (found in seen) {
            val (peer, psm) = parseBeacon(found.scanRecord?.getServiceData(SERVICE)) ?: continue
            // One connection at a time: on cheap phones a second one tears the first.
            if (busy.get() > 0 || stale() || !session.hears(peer)) continue
            // One broken neighbour, or a beacon with an impossible channel, must not silence the radio for the rest.
            quietly { meet(found.device.createInsecureL2capChannel(psm)) { if (connect(it)) exchange(it, true) } }
        }
        coroutineContext.cancelChildren()
    }

    private suspend fun connect(socket: BluetoothSocket) = coroutineScope {
        var done = false
        // `connect` ignores cancellation, only closing interrupts it.
        val limit = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                delay(CONNECT)
            } finally {
                if (!done) quietly { socket.close() }
            }
        }
        withContext(Dispatchers.IO) { done = runCatching { socket.connect() }.isSuccess }
        limit.cancel()
        done
    }

    private suspend fun exchange(socket: BluetoothSocket, first: Boolean): Exchanged? =
        carry(session, socket.inputStream, socket.outputStream, socket, first)
}

/** Carries the core's exchange over a foreign channel: the core needs an ordinary socket, Bluetooth gives only streams. */
suspend fun carry(
    session: Session,
    from: InputStream,
    to: OutputStream,
    channel: Closeable,
    first: Boolean,
    last: () -> Unit = {},
): Exchanged? = withContext(Dispatchers.IO) {
    val (ours, core) = ParcelFileDescriptor.createSocketPair()
    val pipe = ours.fileDescriptor
    // Closing the descriptor does not wake a read that is already waiting, while `shutdown` wakes both sides.
    fun end() {
        quietly { Os.shutdown(pipe, OsConstants.SHUT_RDWR) }
        quietly { channel.close() }
    }
    val deaf = CompletableDeferred<Unit>()
    val guard = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            // What they have said before they stopped hearing us is still taken.
            deaf.await()
            delay(LAST)
        } finally {
            end()
        }
    }
    val inward = launch {
        quietly { from.copyTo(FileOutputStream(pipe)) }
        quietly { Os.shutdown(pipe, OsConstants.SHUT_WR) }
    }
    val moved = AtomicLong()
    val outward = launch {
        try {
            val rest = FileInputStream(pipe)
            val part = ByteArray(8 * 1024)
            while (true) {
                val got = rest.read(part)
                if (got < 0) break
                to.write(part, 0, got)
                moved.set(nanoTime())
            }
            last()
        } catch (_: Exception) {
            deaf.complete(Unit)
        }
    }
    try {
        // The core takes its own copy: ours is closed in any case, even if the database is already closed.
        val done = core.use { runCatching { session.exchange(it.fd, first) }.getOrNull() }
        // The core has closed its end: send the rest and only then cut the connection.
        moved.set(nanoTime())
        while (outward.isActive && nanoTime() - moved.get() < LAST.inWholeNanoseconds) withTimeoutOrNull(1.seconds) { outward.join() }
        done
    } finally {
        guard.cancel()
        withContext(NonCancellable) { joinAll(guard, inward, outward) }
        ours.close()
    }
}

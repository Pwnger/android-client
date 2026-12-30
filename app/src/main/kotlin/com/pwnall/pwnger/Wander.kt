package com.pwnall.pwnger

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.WifiP2pManager.ActionListener
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uniffi.msgr.Session

/** Groups gather on these channels only, 1, 6 and 11: one channel is searched in seconds, all of them for a quarter of a minute. */
val PLACES = listOf(2412, 2437, 2462)

/** The last resort: a phone tied to an access point cannot choose the channel for its group. */
const val ANYWHERE = 0

/** What [wander] needs of a phone. */
interface Air {
    /** Enters the group heard best at this [place]. */
    suspend fun join(place: Int): Boolean

    /** Gathers a group of our own. */
    suspend fun open(place: Int): Boolean

    /** Whether we are still in a group of ours. */
    suspend fun inside(): Boolean

    suspend fun leave()

    /** How many conversations there have been so far. */
    fun talks(): ULong
}

private val TICK = 5.seconds
private val REST = 30.seconds
private val STAY = 60.seconds..120.seconds

/** Conversations go on all the time: a group where nobody has talked to us for so long is dead, or it only looks like ours. */
private val SILENCE = 40.seconds

/** An owner spends the most battery: after that long somebody else takes the turn. */
private val TURN = 10.minutes..20.minutes

/** So long an owner waits for somebody to talk to. Not less than another phone needs to look through all the places. */
private val ALONE = 45.seconds..90.seconds

/** With nobody new around, visits and lonely waits grow up to so many times: moving about costs battery. */
private const val CALM = 4

/** What the person wants of this phone in the network of phones. The order is that of the setting. */
enum class Role {
    /** Now a guest, now an owner: nobody has to agree on anything. */
    BOTH,

    /**
     * Holds one group until it is switched off. The phone stays in the network of an access point meanwhile, so letters
     * go through it at once between that network and its guests.
     */
    SHARE,

    /** Never an owner: that costs the most battery. */
    JOIN,
}

/**
 * A network of phones with neither Bluetooth nor an access point. They gather in groups and wander between them, and
 * the letters wander along. No chain is ever built: in a moving crowd it would be gone in a minute, and it would show
 * who stood behind whom.
 */
suspend fun wander(air: Air, role: Role = Role.BOTH, random: Random = Random, clock: TimeSource = TimeSource.Monotonic) {
    fun ClosedRange<Duration>.any() = start + (endInclusive - start) * random.nextDouble()

    /** Stays while the group is there and somebody talks to us. `true` — there was somebody to talk to. */
    suspend fun stay(most: Duration, silence: Duration): Boolean {
        val before = air.talks()
        var heard = before
        // By the clock: the system may take its time to answer.
        val came = clock.markNow()
        var spoke = came
        while (came.elapsedNow() < most && spoke.elapsedNow() < silence && air.inside()) {
            delay(TICK)
            val now = air.talks()
            if (now != heard) spoke = clock.markNow()
            heard = now
        }
        return heard != before
    }

    var last: Int? = null
    var visits = 1
    var waits = 1
    try {
        while (role == Role.SHARE) {
            if (air.open(PLACES.random(random)) || air.open(ANYWHERE)) {
                while (air.inside()) delay(TICK)
            } else {
                delay(REST)
            }
            air.leave()
        }
        while (true) {
            // Where we have just been comes last: the letters are to be carried further. The groups that had to gather
            // elsewhere are heard only in a search everywhere, so now and then it goes first.
            val elsewhere = if (random.nextInt(4) == 0) 0 else PLACES.size
            val places = PLACES.shuffled(random).toMutableList().apply { add(elsewhere, ANYWHERE) }
            val place = places.sortedBy { it == last }.firstOrNull { air.join(it) }
            if (place != null) {
                visits = if (place == last) (visits * 2).coerceAtMost(CALM) else 1
                last = place
                if (stay(STAY.any() * visits, SILENCE)) waits = 1 else visits = 1
            } else if (role == Role.JOIN) {
                // Every search takes the radio away from the network we are in.
                delay(REST * waits)
                waits = (waits * 2).coerceAtMost(CALM)
            } else if (random.nextBoolean()) {
                // Two who have come together would both gather a group, and neither would find the other.
                continue
            } else if (air.open(PLACES.random(random)) || air.open(ANYWHERE)) {
                last = null
                // Guests who never talk do not count: they would hold the group and its places for nothing.
                waits = if (stay(TURN.any(), ALONE.any() * waits)) 1 else (waits * 2).coerceAtMost(CALM)
            } else {
                // Wi-Fi is off, or another program holds it.
                delay(REST)
            }
            air.leave()
        }
    } finally {
        withContext(NonCancellable) { air.leave() }
    }
}

/**
 * The same for everybody: a name of its own would let a group be followed. The password is no secret either, letters are
 * protected by the exchange itself. By these two a computer or an iPhone can be let in by hand. The phone's own name in
 * Wi-Fi Direct is heard by everybody around too, and no program can change it: the person is told about it.
 */
private const val NAME = "DIRECT-ms-messages"
private const val PASSWORD = "messages nearby"
private val FORMS = 30.seconds

/** One channel is searched in a second or two, and those who are there are entered in a few more. */
private val ENTERS = 15.seconds

/** A phone under load answers late, and giving up breaks a group that has just formed: it was so on a slow emulator. */
private val ANSWERS = 20.seconds

/** What to ask the person for before [wander]. */
val wanderPermissions: List<String>
    get() = buildList {
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
        else addAll(listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
        if (Build.VERSION.SDK_INT >= 37) add(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }

/**
 * What the network of phones is doing now, for the person: [what] is a string that may take the number of [guests].
 * [refusal] is the code of the last refusal of the system, until a group comes about.
 */
data class Gathering(@StringRes val what: Int, val guests: Int = 0, val refusal: Int? = null)

/** The system has accepted the request, but there was no group in the end. */
const val NOTHING = -1

/** Wi-Fi Direct. By a name and a password known beforehand a group is entered without a question on either phone. */
@SuppressLint("MissingPermission") // Whoever starts it checks; if it is taken away later, the system refuses.
class WifiDirect(private val context: Context, private val session: Session, private val tell: (Gathering) -> Unit) : Air, AutoCloseable {
    /** What was told last, without the refusal. */
    @Volatile
    private var stage: Gathering? = null

    @Volatile
    private var refusal: Int? = null
        set(value) {
            if (field == value) return
            field = value
            stage?.let(::say)
        }
    private val wifi = context.getSystemService(WifiP2pManager::class.java) ?: throw IOException()

    @Volatile
    private var gone = false

    /** The network interface of the group: the phone may be talking over ordinary Wi-Fi at the same time. */
    @Volatile
    private var line: String? = null
    private val channel = wifi.initialize(context, context.mainLooper) { gone = true } ?: throw IOException()

    override suspend fun join(place: Int) =
        form(R.string.wander_looking, place, if (place == ANYWHERE) FORMS else ENTERS) { config, answer -> wifi.connect(channel, config, answer) }

    override suspend fun open(place: Int): Boolean {
        val fine = form(R.string.wander_opening, place, FORMS) { config, answer -> wifi.createGroup(channel, config, answer) }
        // With a group of somebody else nothing was asked for.
        if (!fine && refusal == null && stage?.what != R.string.wander_foreign) refusal = NOTHING
        return fine
    }

    /** Not at the same time as [close]: whoever has closed us may be sure that nothing more is told. */
    @Synchronized
    private fun say(now: Gathering) {
        // The system may answer after we have closed.
        if (gone) return
        stage = now
        tell(now.copy(refusal = refusal.takeIf { now.what != R.string.wander_foreign }))
    }

    override suspend fun inside() = ours() != null

    override fun talks() = line?.let(session::talks) ?: 0uL

    override suspend fun leave() {
        // A refusal may only mean that the group has ended by itself.
        if (inside() && !change(FORMS, { wifi.removeGroup(channel, it) }, {}) { group() == null } && inside()) return
        // The next ones around must not know us by the name we had here, nor these by the next one: only when we are out.
        val met = known
        known = false
        // Logged out meanwhile, the session is closed, and with it goes its name.
        if (met) quietly { session.moveOn() }
    }

    @Synchronized
    override fun close() {
        gone = true
        channel.close()
    }

    private companion object {
        /**
         * Somebody has met us in a group under the present name. The next one of us has to know of it: the group may end
         * after the person has changed the role.
         */
        @Volatile
        var known = false
    }

    private suspend fun form(@StringRes what: Int, place: Int, most: Duration, begin: (WifiP2pConfig, ActionListener) -> Unit): Boolean {
        // Switched off meanwhile: whoever runs us waits until it is on again.
        if (!context.wifiOn) throw IOException()
        // Our former one, which the system has not let go of yet.
        if (known || group()?.networkName == NAME) leave()
        // Somebody else's group, a printer or a screen: ours would break it.
        group()?.let {
            if (it.networkName != NAME) say(Gathering(R.string.wander_foreign))
            return false
        }
        say(Gathering(what))
        val config = WifiP2pConfig.Builder().setNetworkName(NAME).setPassphrase(PASSWORD).setGroupOperatingFrequency(place).build()
        return change(most, { begin(config, it) }, {
            // After a failure the system itself goes on looking for devices for two minutes, and that costs battery.
            wifi.cancelConnect(channel, null)
            wifi.stopPeerDiscovery(channel, null)
        }, ::inside)
    }

    private suspend fun ours() = group()?.takeIf { it.networkName == NAME }?.also {
        refusal = null
        known = true
        line = it.`interface`
        say(if (it.isGroupOwner) Gathering(R.string.wander_sharing, it.clientList.size) else Gathering(R.string.wander_joined))
    }

    /** No answer is not the same as no group. */
    private suspend fun group(): WifiP2pGroup? {
        if (gone) throw IOException()
        val answer = withTimeoutOrNull(ANSWERS) {
            suspendCancellableCoroutine { told -> wifi.requestGroupInfo(channel) { if (told.isActive) told.resume(listOf(it)) } }
        }
        return (answer ?: throw IOException()).first()
    }

    /**
     * Asks for something and waits until it is [done]. What was not refused at once and still has not come is given up
     * by [stop], and only that: another program may be connecting to a printer right now.
     */
    private suspend fun change(most: Duration, ask: (ActionListener) -> Unit, stop: () -> Unit, done: suspend () -> Boolean): Boolean {
        // `true` — it has failed.
        val news = Channel<Boolean>(Channel.UNLIMITED)
        val refused = AtomicBoolean()
        val accepted = AtomicBoolean()
        val dropped = AtomicBoolean()
        val watch = object : BroadcastReceiver() {
            @Suppress("DEPRECATION") // Wi-Fi Direct has no other word for it on all versions.
            override fun onReceive(context: Context, intent: Intent) {
                val now = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                // Before our request is accepted, a failure is that of the one given up before it.
                news.trySend(accepted.get() && now?.detailedState == NetworkInfo.DetailedState.FAILED)
            }
        }
        val about = IntentFilter(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        ContextCompat.registerReceiver(context, watch, about, ContextCompat.RECEIVER_NOT_EXPORTED)
        var fine = false
        try {
            ask(object : ActionListener {
                override fun onSuccess() {
                    accepted.set(true)
                    refusal = null
                    if (dropped.get()) stop()
                }

                override fun onFailure(reason: Int) {
                    refusal = reason
                    refused.set(true)
                    news.trySend(true)
                }
            })
            val over = withTimeoutOrNull(most) {
                do {
                    val failed = withTimeoutOrNull(TICK) { news.receive() } == true
                    // The news may be old or never come: what there is now is asked anew each time.
                    fine = done() && !refused.get()
                } while (!fine && !failed)
            } == null
            // It may have come since the last look.
            if (over) fine = done() && !refused.get()
            return fine
        } finally {
            context.unregisterReceiver(watch)
            // Not accepted yet, it is given up when it is: until then what goes on is not ours.
            dropped.set(!fine)
            if (!fine && accepted.get()) stop()
        }
    }
}

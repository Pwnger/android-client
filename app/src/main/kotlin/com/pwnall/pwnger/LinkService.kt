package com.pwnall.pwnger

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.pwnall.pwnger.ui.summary
import com.pwnall.pwnger.ui.title
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.msgr.Session
import uniffi.msgr.Standing
import uniffi.msgr.isErasing

private const val LINK = "link"
private const val LETTERS = "letters"
private const val LOCK = "com.pwnall.pwnger.LOCK"
private const val LINK_ID = 1
private const val LETTERS_ID = 2
private val STOPS = 30.seconds
private val LONGEST = 16.minutes

private val Context.notes get() = getSystemService(NotificationManager::class.java)

fun Context.allowed(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

val Context.wifiOn get() = getSystemService(WifiManager::class.java)?.isWifiEnabled == true

private fun Context.note(channel: String, text: String, chat: Long = 0): NotificationCompat.Builder {
    val quiet = NotificationManager.IMPORTANCE_LOW
    val loud = NotificationManager.IMPORTANCE_HIGH
    notes.createNotificationChannel(NotificationChannel(LINK, getString(R.string.link_channel), quiet))
    notes.createNotificationChannel(NotificationChannel(LETTERS, getString(R.string.letters_channel), loud))
    // Through the current icon: otherwise the splash screen would show the real one.
    val open = Intent().setComponent(look.door(this)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(MainActivity.CHAT, chat)
    return NotificationCompat.Builder(this, channel)
        .setSmallIcon(look.icon)
        .setContentTitle(text)
        .setContentIntent(PendingIntent.getActivity(this, chat.toInt(), open, PendingIntent.FLAG_IMMUTABLE))
        .setAutoCancel(true)
}

/** The person will not see messages: notifications were not allowed or are turned off in the phone settings. */
val Context.silent get() = !notes.areNotificationsEnabled() || notes.getNotificationChannel(LETTERS)?.importance == NotificationManager.IMPORTANCE_NONE

@SuppressLint("MissingPermission") // `silent` checks it.
private fun Context.tell(text: String) {
    if (!silent) notes.notify(LETTERS_ID, note(LETTERS, text).build())
}

/** The name and the text only if the person chose so. On a locked screen Android itself hides them if asked to. */
@SuppressLint("MissingPermission") // `silent` checks it.
fun Context.tellLetters(talk: Talk, again: Boolean = false) {
    val own = look == Look.Own
    val plain = getString(if (own) R.string.new_letter else R.string.disguised_letter)
    val detail = core.settings.detail
    // Under a borrowed icon the name would give us away.
    if (detail == 0 || !own) return tell(plain)
    if (silent) return
    // A disappearing message has no business in the list of notifications.
    val news = if (talk is Talk.Crowd && talk.group.standing == Standing.INVITED) getString(R.string.invitation)
    else talk.news?.takeIf { it.lasts == 0 }?.let(resources::summary)
    val text = news?.takeIf { detail == 2 } ?: plain
    val note = note(LETTERS, resources.title(talk), talk.id).setContentText(text)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(note(LETTERS, plain).build())
        .setOnlyAlertOnce(again)
    notes.notify("${talk.id}", LETTERS_ID, note.build())
}

/** Puts right a notification that is there, without a sound. */
fun Context.retellLetters(talk: Talk) {
    if (notes.activeNotifications.any { it.id == LETTERS_ID && it.tag == "${talk.id}" }) tellLetters(talk, true)
}

/** Removes the notifications of a chat, and without one, of all. */
fun Context.hushLetters(chat: Long? = null) {
    for (note in notes.activeNotifications) if (note.id == LETTERS_ID && (chat == null || note.tag == "$chat")) notes.cancel(note.tag, note.id)
}

/** After a reboot only the password opens the database: until then no messages arrive. Whoever wants no word of them gets none of that. */
private fun Context.remind() {
    if (core.settings.notify && core.exists && core.session.value == null) tell(getString(if (look == Look.Own) R.string.unlock_reminder else R.string.disguised_letter))
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) context.remind()
    }
}

/** Keeps the connection while the database is open: without a visible service Android stops the app in the background. */
class LinkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (core.settings.lockWithScreen) core.lock()
        }
    }

    /**
     * A sleeping processor answers nobody, and the core takes every long sleep for a lost network and builds the way
     * through Tor again. Without a network there is nobody to answer: the phone may sleep, its return wakes us.
     */
    private val awake by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "msgr:link") }

    /** Without this permission nobody in our own Wi-Fi can reach us, and there is no reason to stay awake for them. */
    private val lan = MutableStateFlow(false)

    /** Bluetooth listens for neighbours now: they come without a network too. */
    private val radio = MutableStateFlow(false)

    /** Phones gather in groups over Wi-Fi: a sleeping one would leave its group without an owner. */
    private val wanders = MutableStateFlow(false)

    private var begun = false

    override fun onBind(intent: Intent?) = null

    @SuppressLint("WakelockTimeout") // For as long as the database is open: the notification says so and has a button to end it.
    override fun onCreate() {
        super.onCreate()
        val off = IntentFilter(Intent.ACTION_SCREEN_OFF)
        ContextCompat.registerReceiver(this, screen, off, ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            core.session.collectLatest { session ->
                // Until the first command is here, a stop would crash the app: Android still waits for the notification.
                // Ending the former session takes seconds, and a new one may be open already.
                if (session == null) return@collectLatest end()
                // Its own scope: all of them end together with this session.
                coroutineScope {
                    launch {
                        val hosts = combine(hotspot(), core.status.onEach { look() }, lan) { on, now, may -> on && now?.offline == true && may }
                        combine(online(), radio, wanders, hosts) { all -> all.any { it } }.distinctUntilChanged().collectLatest { needed ->
                            // The core needs a moment to notice the loss and to stop Tor.
                            if (!needed) delay(STOPS)
                            if (needed != awake.isHeld) if (needed) awake.acquire() else awake.release()
                        }
                    }
                    core.status.map { it?.offline == true }.distinctUntilChanged().collectLatest { on ->
                        if (on) withContext(Dispatchers.Default) {
                            launch { lan.collectLatest { if (it) beacons() } }
                            launch { groups(session) }
                            snapshotFlow { core.settings.bluetooth }.collectLatest { if (it) Radio(this@LinkService, session, radio).run() }
                        }
                    }
                }
            }
        }
    }

    /** Nothing is open any more. */
    private suspend fun end() {
        // Under the cover a notification that goes and comes back would tell the password of duress from the ordinary one.
        core.renewing.first { !it }
        core.checks.first { it == 0 }
        // Until the former database has been overwritten its password opens what is left of it: the phone must not stop us.
        while (isErasing()) delay(300)
        if (begun && core.session.value == null) stopSelf()
    }

    /** Nobody tells us when the person gives this permission or takes it back. */
    private fun look() {
        lan.value = Build.VERSION.SDK_INT < 37 || allowed(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        begun = true
        look()
        // The system was asked to show the service at once, even if the database has already been closed.
        if (intent != null && intent.action != LOCK) {
            val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST
            try {
                ServiceCompat.startForeground(this, LINK_ID, state(), type)
            } catch (_: IllegalStateException) {
                // The system changed its mind. Without a visible service the connection will be cut anyway.
                core.lock()
            }
        }
        // The screen may have gone off before we began to listen for that.
        if (intent?.action == LOCK) core.lockByHand() else if (core.asleep) core.lock()
        // The app was unloaded and brought back without us: the keys are already gone.
        if (core.session.value == null) {
            if (intent == null) remind()
            scope.launch { end() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        unregisterReceiver(screen)
        scope.cancel()
        core.gathering.value = null
        if (awake.isHeld) awake.release()
        super.onDestroy()
    }

    /** Whether the phone has any network, even one without internet. */
    private fun online() = callbackFlow {
        val networks = getSystemService(ConnectivityManager::class.java)
        val watch = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(false)
            }
        }
        send(false)
        // Tells at once about the network that is already there.
        networks.registerDefaultNetworkCallback(watch)
        awaitClose { networks.unregisterNetworkCallback(watch) }
    }

    /** Whether the phone shares its Wi-Fi the ordinary way: its guests are neighbours too, and there may be no other network. */
    private fun hotspot() = callbackFlow {
        // The name and the number are not in the public list, though Android has sent them since its first versions.
        fun on(about: Intent?) = about?.getIntExtra("wifi_state", 0) == 13
        val watch = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(on(intent))
            }
        }
        val now = ContextCompat.registerReceiver(this@LinkService, watch, IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED"), ContextCompat.RECEIVER_NOT_EXPORTED)
        trySend(on(now))
        awaitClose { unregisterReceiver(watch) }
    }

    private suspend fun groups(session: Session) = snapshotFlow { Role.entries[core.settings.role].takeIf { core.settings.wander } }.collectLatest { role ->
        // A service that has ended, or the one of the last login, may still be leaving its group: nothing to say about ours.
        fun say(now: Gathering?) {
            if (scope.isActive && core.session.value === session) core.gathering.value = now
        }
        var pause = STOPS
        try {
            while (role != null) {
                // The person may give it back at any moment, and nobody tells us.
                val lacking = if (!wanderPermissions.all(::allowed)) R.string.wander_denied else if (!wifiOn) R.string.wander_no_wifi else null
                if (lacking != null) {
                    say(Gathering(lacking))
                    delay(5.seconds)
                    continue
                }
                var rest = STOPS
                // The system thinks for seconds, and a phone that sleeps meanwhile never hears the first answer.
                wanders.value = true
                try {
                    WifiDirect(this, session) {
                        say(it)
                        pause = STOPS
                        // The system refuses again and again, or there is a group of somebody else: nothing to stay awake for.
                        wanders.value = it.what != R.string.wander_foreign && it.refusal == null
                    }.use { wander(it, role) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The Wi-Fi of the phone has restarted, or there is no Wi-Fi Direct.
                    say(Gathering(R.string.wander_stopped))
                    // One that answers nothing at all must not keep the phone awake by being asked.
                    rest = pause
                    pause = minOf(pause * 2, LONGEST)
                } finally {
                    wanders.value = false
                }
                delay(if (wifiOn) rest else 1.seconds)
            }
        } finally {
            say(null)
        }
    }

    private fun state(): Notification {
        val lock = PendingIntent.getService(this, 0, Intent(this, LinkService::class.java).setAction(LOCK), PendingIntent.FLAG_IMMUTABLE)
        return note(LINK, getString(R.string.service))
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(R.drawable.ic_logout, getString(R.string.lock), lock)
            .build()
    }

    /** Without this lock the phone's Wi-Fi drops the beacons of neighbours. */
    private suspend fun beacons() {
        val beacons = getSystemService(WifiManager::class.java)?.createMulticastLock("msgr")
        beacons?.acquire()
        try {
            awaitCancellation()
        } finally {
            beacons?.release()
        }
    }

    companion object {
        fun start(app: Context) =
            ContextCompat.startForegroundService(app, Intent(app, LinkService::class.java))
    }
}

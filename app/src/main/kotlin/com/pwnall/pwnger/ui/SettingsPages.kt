package com.pwnall.pwnger.ui

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.Gathering
import com.pwnall.pwnger.Look
import com.pwnall.pwnger.NOTHING
import com.pwnall.pwnger.R
import com.pwnall.pwnger.Settings as AppSettings
import com.pwnall.pwnger.allowed
import com.pwnall.pwnger.failure
import com.pwnall.pwnger.hushLetters
import com.pwnall.pwnger.look
import com.pwnall.pwnger.nearbyPermissions
import com.pwnall.pwnger.offerSharing
import com.pwnall.pwnger.pour
import com.pwnall.pwnger.quietly
import com.pwnall.pwnger.read
import com.pwnall.pwnger.silent
import com.pwnall.pwnger.wanderPermissions
import com.pwnall.pwnger.wear
import com.pwnall.pwnger.wifiOn
import com.pwnall.pwnger.writeFile
import java.io.IOException
import java.text.DateFormat
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import uniffi.msgr.Link
import uniffi.msgr.Network
import uniffi.msgr.Trouble
import uniffi.msgr.bridges

/** Connection: how it is now, what happened and how to start over. */
@Composable
fun LinkPage() {
    val core = core
    val words = LocalResources.current
    val status by core.status.collectAsStateWithLifecycle()
    val journal by remember { core.journal() }.collectAsStateWithLifecycle(emptyList())
    val (main, more) = status?.let { words.words(it) } ?: Pair("", "")
    Sheet(stringResource(R.string.network)) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Beacon(status, Modifier.size(168.dp))
            Text(main, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall)
            if (more.isNotEmpty()) Text(more, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        // Without a network there is nothing to begin again.
        if (status?.link !is Link.Offline) Main(stringResource(R.string.reconnect), Modifier.fillMaxWidth()) { core.tell { it.reconnect() } }
        Cards {
            Line(stringResource(R.string.settings), stringResource(R.string.settings_about), R.drawable.ic_settings, { core.go(Page.Settings) })
            Line(stringResource(R.string.network_settings), stringResource(R.string.network_settings_about), R.drawable.ic_public, { core.go(Page.Network) })
            Line(stringResource(R.string.nearby), icon = R.drawable.ic_wifi_tethering, onClick = { core.go(Page.Nearby) })
        }
        if (journal.isEmpty()) return@Sheet
        Cards(stringResource(R.string.journal)) {
            Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                val time = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
                SelectionContainer {
                    // Not lazy: only what exists can be selected and copied, and there are 200 steps at most.
                    Column(Modifier.height(240.dp).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(10.dp)) {
                        for ((i, step) in journal.withIndex()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(time.format(step.timeMs), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                            Text(step.text, fontWeight = if (i == 0) FontWeight.SemiBold else null, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        Note(stringResource(R.string.journal_about))
    }
}

@Composable
fun NetworkPage() {
    val core = core
    val words = LocalResources.current
    var net by remember { mutableStateOf<Network?>(null) }
    var kept by remember { mutableStateOf<Network?>(null) }
    // The duress password opens another one behind the curtain, and the page may be taken down only after that.
    val own = remember { core.session.value }
    LaunchedEffect(Unit) {
        // All in one line, whichever page asks: the last choice stays, also if the database is closed meanwhile.
        net = core.ask(core.lane) { if (it === own) it.network() else null }
        kept = net
    }
    fun save() {
        val new = net ?: return
        val old = kept
        kept = new
        core.scope.launch {
            val lacking = core.ask(core.lane) { if (it === own) it.setNetwork(new) else null }
            if (lacking == null) {
                if (kept === new) kept = old
                return@launch
            }
            core.say(if (lacking.isEmpty()) words.getString(R.string.saved) else words.getString(R.string.no_transport, lacking.joinToString()))
        }
    }
    // The button is below the edge of the screen, so leaving the page keeps the changes too.
    DisposableEffect(Unit) {
        val left = { net.takeIf { it != kept && core.session.value === own } }
        core.unsaved = left
        onDispose {
            if (net != kept) save()
            if (core.unsaved === left) core.unsaved = null
        }
    }
    val now = net
    // Made anew while the camera was open, the page may not have read the settings yet.
    var found by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var typed by remember { mutableIntStateOf(0) }
    val pick = codePicker({ typed }) { read, _ -> found = read to typed }
    LaunchedEffect(found, net == null) {
        val old = net ?: return@LaunchedEffect
        val (code, before) = found.also { found = null } ?: return@LaunchedEffect
        when {
            // What has been put there by hand since then is newer.
            typed != before -> {}
            code.startsWith("msgrbox:") -> net = old.copy(mailbox = code)
            bridges(code).isNotEmpty() -> {
                // Line by line: a list in brackets is read only when nothing stands beside it. What is not read yet waits to be corrected.
                val before = bridges(old.bridges).ifEmpty { listOf(old.bridges.trim()).filter { it.isNotEmpty() } }
                net = old.copy(bridges = (before + bridges(code)).joinToString("\n"))
            }
            else -> core.say(words.getString(R.string.no_code_there))
        }
    }
    // Of what there is now: two changes may come before the page is drawn again.
    fun set(change: (Network) -> Network) {
        net = net?.let(change)
    }
    val byCode = @Composable { Tap(R.drawable.ic_image, stringResource(R.string.camera_or_gallery), onClick = pick) }
    Sheet(stringResource(R.string.network_settings)) {
        if (now == null) return@Sheet
        Cards(stringResource(R.string.mailbox)) {
            Note(stringResource(R.string.mailbox_about), Modifier.padding(12.dp))
            Field(now.mailbox, stringResource(R.string.mailbox_link), capital = KeyboardCapitalization.None, end = byCode) {
                set { now -> now.copy(mailbox = it) }
                typed++
            }
            Toggle(stringResource(R.string.only_mailbox), !now.direct, stringResource(R.string.only_mailbox_about)) { set { now -> now.copy(direct = !it) } }
        }
        Cards(stringResource(R.string.bridges)) {
            Note(stringResource(R.string.bridges_about), Modifier.padding(12.dp))
            Field(now.bridges, stringResource(R.string.bridges), lines = 3, capital = KeyboardCapitalization.None, end = byCode) {
                set { now -> now.copy(bridges = it) }
                typed++
            }
            Toggle(stringResource(R.string.only_bridges), now.onlyBridges, stringResource(R.string.only_bridges_about)) { set { now -> now.copy(onlyBridges = it) } }
        }
        Cards(stringResource(R.string.cover_title)) {
            Toggle(stringResource(R.string.cover), now.cover, stringResource(R.string.cover_about)) { set { now -> now.copy(cover = it) } }
        }
        Cards(stringResource(R.string.countries)) {
            Note(stringResource(R.string.countries_about), Modifier.padding(12.dp))
            Countries(stringResource(R.string.avoid_entry), now.avoidEntry) { set { now -> now.copy(avoidEntry = it(now.avoidEntry)) } }
        }
        Main(stringResource(R.string.save), Modifier.fillMaxWidth(), onClick = ::save)
    }
}

/** What the network of phones is doing. The code of a refusal tells more than any words: phones differ in this most of all. */
private fun Resources.gathering(now: Gathering) = getString(now.what, now.guests) + now.refusal?.let {
    "\n" + if (it == NOTHING) getString(R.string.wander_nothing) else getString(R.string.wander_refusal, it)
}.orEmpty()

@Composable
fun NearbyPage() {
    val core = core
    val context = LocalContext.current
    val words = LocalResources.current
    val status by core.status.collectAsStateWithLifecycle()
    val refused = stringResource(R.string.nearby_refused)
    val panel = rememberErrand(ActivityResultContracts.StartActivityForResult(), over = true) {}
    val wifi = {
        val works = context.wifiOn
        if (!works) quietly { panel.launch(Intent(Settings.Panel.ACTION_WIFI)) }
    }
    val bluetooth = rememberErrand(ActivityResultContracts.StartActivityForResult(), over = true) { wifi() }
    val on = status?.offline == true
    fun turn(change: AppSettings.() -> Unit) {
        val own = core.settings
        val before = own.bluetooth to own.wander
        val session = core.session.value
        own.change()
        val chosen = own.bluetooth to own.wander
        core.scope.launch {
            core.ask {
                // Two quick taps are written side by side: whoever is last writes what the switches say by then.
                do {
                    val want = own.bluetooth || own.wander
                    it.setOffline(want)
                } while (want != (own.bluetooth || own.wander))
                true
            } ?: run {
                // Not written, the exchange goes on as before, and the switches must not say otherwise. Locked meanwhile, it may have
                // been written all the same, and a later choice is not for this one to undo.
                if (core.session.value !== session || own.bluetooth to own.wander != chosen) return@run
                own.bluetooth = before.first
                own.wander = before.second
            }
        }
    }
    val begin = {
        turn { this.bluetooth = true }
        val off = context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == false
        // One question after the other: neighbours are found over both. Without the permission it throws.
        if (off) quietly { bluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) } else wifi()
    }
    val gather = {
        turn { wander = true }
        // An older Android finds nobody over Wi-Fi while the location is off, even though we never ask where we are.
        val blind = Build.VERSION.SDK_INT < 33 && !context.getSystemService(LocationManager::class.java).isLocationEnabled
        if (!blind || !context.show(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))) wifi()
    }
    val askWifi = rememberErrand(ActivityResultContracts.RequestMultiplePermissions()) {
        if (wanderPermissions.all(context::allowed)) gather() else core.say(refused)
    }
    val ask = rememberErrand(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        // A refusal does not get in the way: what was allowed remains, plus exchange by files.
        if (answers.values.any { !it }) core.say(refused)
        begin()
    }
    val save = rememberErrand(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) core.answer {
            val bundle = it.exportLetters()
            try {
                writeFile(context.contentResolver, uri) { to -> to.write(bundle) }
                words.getString(R.string.bundle_saved)
            } catch (e: IOException) {
                words.getString(failure(e))
            }
        }
    }
    val open = rememberErrand(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) core.answer {
            try {
                // Through a file: a full bundle is too much for the memory the app is given.
                val near = core.copyPlace()
                val got = try {
                    near.outputStream().use { to -> context.contentResolver.read(uri).pour(to) }
                    it.importLetters(near.path)
                } finally {
                    near.delete()
                }
                words.getString(R.string.bundle_opened, got.own, got.carried)
            } catch (_: IOException) {
                words.getString(R.string.file_failed)
            }
        }
    }
    Sheet(stringResource(R.string.nearby), stringResource(R.string.nearby_about)) {
        Cards {
            // Before the first answer of the database the app itself still sets these two.
            val known = status != null
            Toggle(stringResource(R.string.nearby_exchange), on && core.settings.bluetooth, stringResource(R.string.nearby_exchange_about), R.drawable.ic_bluetooth, known) { want ->
                val lacking = nearbyPermissions.filterNot(context::allowed)
                if (want) if (lacking.isEmpty()) begin() else ask.launch(lacking.toTypedArray())
                else turn { this.bluetooth = false }
            }
            if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) {
                Toggle(stringResource(R.string.wander), on && core.settings.wander, stringResource(R.string.wander_about), R.drawable.ic_wifi_tethering, known) { want ->
                    if (want) if (wanderPermissions.all(context::allowed)) gather() else askWifi.launch(wanderPermissions.toTypedArray())
                    else turn { wander = false }
                }
                Appear(on && core.settings.wander) {
                    val roles = listOf(R.string.role_both, R.string.role_share, R.string.role_join)
                    val now by core.gathering.collectAsStateWithLifecycle()
                    Column {
                        now?.let { Line(stringResource(R.string.wander_now), words.gathering(it)) }
                        Choose(stringResource(R.string.role), roles.mapIndexed { role, label -> role to stringResource(label) }, core.settings.role, R.drawable.ic_wifi_tethering) { core.settings.role = it }
                    }
                }
            }
            Toggle(stringResource(R.string.share_net), status?.share == true, stringResource(R.string.share_net_about), R.drawable.ic_public) { want ->
                core.tell { it.setShare(want) }
            }
        }
        Appear(on && core.settings.wander) { Note(stringResource(R.string.role_about)) }
        Cards(stringResource(R.string.by_file)) {
            Line(stringResource(R.string.save_bundle), icon = R.drawable.ic_upload, onClick = { save.launch("letters.bin") })
            Line(stringResource(R.string.open_bundle), icon = R.drawable.ic_download, onClick = { open.launch(arrayOf("*/*")) })
        }
        Note(stringResource(R.string.by_file_about))
    }
}

@Composable
fun SettingsPage() {
    val core = core
    val context = LocalContext.current
    val words = LocalResources.current
    // Those that are on display now may hide before the answer.
    var dropping by remember { mutableStateOf<List<Long>?>(null) }
    val settings = core.settings
    val screen = LocalActivity.current
    val app = "package:${context.packageName}".toUri()
    var awake by remember { mutableStateOf(true) }
    var silent by remember { mutableStateOf(false) }
    val duress by produceState(false, core.forced) { value = core.ask { it.hasDuress() } == true }
    LifecycleResumeEffect(Unit) {
        silent = context.silent
        awake = context.awake
        onPauseOrDispose {}
    }
    Sheet(stringResource(R.string.settings)) {
        Cards(stringResource(R.string.reception)) {
            if (!awake) Line(stringResource(R.string.battery), stringResource(R.string.battery_about), R.drawable.ic_battery_full, context::stayAwake)
            val notes = settings.notify && !silent
            Toggle(stringResource(R.string.notify), notes, icon = R.drawable.ic_notifications) { on ->
                settings.notify = on
                context.hushLetters()
                if (on && silent) context.show(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
            Appear(notes) {
                val kinds = listOf(0 to R.string.notify_bare, 1 to R.string.notify_name, 2 to R.string.notify_text)
                Choose(stringResource(R.string.notify_what), kinds.map { (kind, label) -> kind to stringResource(label) }, settings.detail, R.drawable.ic_visibility) {
                    settings.detail = it
                    // The old ones may say more than is wanted now.
                    context.hushLetters()
                }
            }
            if (Build.VERSION.SDK_INT >= 33) Line(stringResource(R.string.language), stringResource(R.string.language_about), R.drawable.ic_language, {
                context.show(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, app))
            })
            Line(stringResource(R.string.translation), stringResource(R.string.translation_line), R.drawable.ic_translate, { core.go(Page.Tongues) })
        }
        Appear(settings.notify && settings.detail > 0) { Note(stringResource(R.string.notify_about)) }
        Cards(stringResource(R.string.locking)) {
            val spans = listOf(
                AppSettings.NEVER to R.string.never, 0 to R.string.at_once, 1 to R.string.minute, 5 to R.string.minutes5, 15 to R.string.minutes15, 60 to R.string.hour,
            )
            Choose(stringResource(R.string.ask_after), spans.map { (minutes, label) -> minutes to stringResource(label) }, settings.askAfter, R.drawable.ic_lock) { settings.askAfter = it }
            ByFinger(duress)
        }
        Note(stringResource(R.string.locking_about))
        Cards(stringResource(R.string.leaving)) {
            Toggle(stringResource(R.string.lock_with_screen), settings.lockWithScreen, icon = R.drawable.ic_timer) { settings.lockWithScreen = it }
            Line(stringResource(R.string.lock), icon = R.drawable.ic_logout, onClick = core::lockByHand)
        }
        Note(stringResource(R.string.leaving_about))
        Cards(stringResource(R.string.protection)) {
            Toggle(stringResource(R.string.no_shots), settings.noShots, stringResource(R.string.no_shots_about), R.drawable.ic_no_photography) {
                settings.noShots = it
                screen?.shield()
            }
            Toggle(stringResource(R.string.blur), settings.blur, stringResource(R.string.blur_about), R.drawable.ic_visibility_off) { settings.blur = it }
            val own = context.look == Look.Own
            Toggle(stringResource(R.string.share_target), settings.share && own, stringResource(if (own) R.string.share_target_about else R.string.share_target_disguised), R.drawable.ic_share, own) {
                settings.share = it
                context.offerSharing(it)
            }
            Line(stringResource(R.string.look), stringResource(context.look.title), R.drawable.ic_theater_comedy, { core.go(Page.Looks) })
            Line(stringResource(R.string.duress), stringResource(if (duress) R.string.duress_on else R.string.duress_off), R.drawable.ic_gpp_maybe, { core.go(Page.Duress) })
            Line(stringResource(R.string.blocked_people), stringResource(R.string.blocked_people_about), R.drawable.ic_block, { core.go(Page.Blocked) })
            Line(stringResource(R.string.drop_hidden), stringResource(R.string.drop_hidden_about), R.drawable.ic_delete, { core.tell { dropping = it.veiled() } })
        }
        dropping?.let { chats -> Sure(stringResource(R.string.drop_hidden), stringResource(R.string.drop_hidden_sure), stringResource(R.string.delete), { dropping = null }) {
            core.erase(chats, { core.say(words.getString(R.string.drop_hidden_done)) }) { it.dropHidden(chats) }
        } }
        Cards(stringResource(R.string.seen_by_others)) {
            Line(stringResource(R.string.profile), stringResource(R.string.profile_line), R.drawable.ic_account_circle, { core.go(Page.Profile) })
            Line(stringResource(R.string.audience), stringResource(R.string.audience_line), R.drawable.ic_web_stories, { core.go(Page.Audience) })
        }
        Cards(stringResource(R.string.identity)) {
            val all = remember { core.profiles }
            // The numbers of those deleted are given again.
            val new = generateSequence(1) { it + 1 }.first { it !in all }
            Choose(stringResource(R.string.profile_switch), all.map { it to named(it) } + (new to stringResource(R.string.profile_new)), core.profile, R.drawable.ic_switch_account, core::turn)
            Line(stringResource(R.string.backup), stringResource(R.string.backup_line), R.drawable.ic_upload, { core.go(Page.Backup) })
            Line(stringResource(R.string.words_title), icon = R.drawable.ic_key, onClick = { core.go(Page.Words) })
            Line(stringResource(R.string.change_password), icon = R.drawable.ic_password, onClick = { core.go(Page.Password) })
            Line(stringResource(R.string.farewell), icon = R.drawable.ic_delete, onClick = { core.go(Page.Farewell) }, tint = MaterialTheme.colorScheme.error)
        }
        Note(stringResource(R.string.profile_alone))
        var paper by remember { mutableStateOf<Paper?>(null) }
        Papers { paper = it }
        paper?.let { if (!core.hidden) Reading(it) { paper = null } }
    }
}

/** Sign-in by fingerprint: to save the password, it has to be entered and confirmed. */
@Composable
private fun ByFinger(duress: Boolean) {
    val core = core
    val screen = LocalActivity.current ?: return
    val words = LocalResources.current
    val finger = core.finger
    var asked by remember { mutableStateOf(false) }
    Toggle(stringResource(R.string.finger), finger.on, stringResource(R.string.finger_about), R.drawable.ic_fingerprint) { on ->
        if (on) asked = true else finger.forget()
    }
    if (!asked) return
    val password = secret(own = true)
    val work = rememberWork()
    var wrong by remember { mutableStateOf("") }
    // Whoever comes back is not told of a mistake that was made before.
    LifecycleStartEffect(Unit) {
        onStopOrDispose { wrong = "" }
    }
    fun keep() = work.run {
        // Taken once: the field may be edited while it is being checked.
        val (typed, before) = password.string to core.departures
        val mistake = core.ask(typed) { s, now ->
            try {
                s.checkPassword(now)
                ""
            } catch (e: Trouble) {
                if (e is Trouble.Erased) throw e
                e.message.orEmpty()
            }
        } ?: return@run
        // Whoever is here now may be somebody else, and the finger would be theirs.
        val here = { core.departures == before && core.visible.value && !core.hidden }
        if (!here()) return@run
        wrong = mistake
        if (mistake.isNotEmpty()) return@run
        val settings = core.settings
        try {
            finger.keep(screen, typed, here)?.let { if (here()) core.say(words.getString(it)) }
        } finally {
            // A fingerprint is turned on for the sake of the question at the entrance. Also if the page goes while it is written.
            if (finger.on && settings.askAfter == AppSettings.NEVER) settings.askAfter = 0
        }
        if (finger.on || here()) asked = false
    }
    Private()
    if (core.hidden) return
    AlertDialog(
        onDismissRequest = { asked = false },
        confirmButton = { Main(stringResource(R.string.save), enabled = password.text.isNotEmpty(), busy = work.busy, onClick = ::keep) },
        dismissButton = { Quiet(stringResource(R.string.cancel)) { asked = false } },
        icon = { Glyph(R.drawable.ic_fingerprint) },
        title = { Text(stringResource(R.string.finger), textAlign = TextAlign.Center) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.finger_password))
                Warning(if (duress) stringResource(R.string.finger_duress) else null)
                Secret(password, stringResource(R.string.password), done = ::keep)
                Wrong(wrong)
            }
        },
    )
}

/** A copy of all messages as a file. */
@Composable
fun BackupPage() {
    val core = core
    val context = LocalContext.current
    val words = LocalResources.current
    val work = remember { Work(core.scope) }
    val save = rememberErrand(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) work.run {
            core.ask {
                // First in full beside it: half a copy must not stay in someone's storage looking like a whole one.
                try {
                    val near = core.copyPlace()
                    try {
                        it.exportBackup(near.path)
                        writeFile(context.contentResolver, uri) { to -> near.inputStream().use { from -> from.copyTo(to) } }
                    } finally {
                        near.delete()
                    }
                    words.getString(R.string.backup_saved)
                } catch (e: IOException) {
                    words.getString(failure(e))
                }
            }?.let(core::say)
        }
    }
    Sheet(stringResource(R.string.backup), stringResource(R.string.backup_about)) {
        Main(stringResource(R.string.save_backup), Modifier.fillMaxWidth(), busy = work.busy) { save.launch("backup-${LocalDate.now()}.bin") }
        Note(stringResource(R.string.backup_restore))
        Note(stringResource(R.string.backup_limits))
    }
}

/** Which app to pose as in the phone's launcher. */
@Composable
fun LooksPage() {
    val core = core
    val context = LocalContext.current
    val screen = LocalActivity.current ?: return
    var now by remember { mutableStateOf(context.look) }
    Sheet(stringResource(R.string.look), stringResource(R.string.look_about)) {
        Cards {
            for (look in Look.entries) Box(Modifier.selectable(now == look, role = Role.RadioButton) {
                // The window is already leaving: a second tap would turn off the icon of the one opening instead.
                if (screen.isFinishing || look == now) return@selectable
                now = look
                screen.wear(look)
            }) {
                Line(stringResource(look.title), icon = look.icon) { RadioButton(now == look, null) }
            }
        }
        Note(stringResource(R.string.look_limits))
    }
}

/** The 24 words: right after creating an identity, or by password. */
@Composable
fun WordsPage() {
    Private()
    val core = core
    val work = rememberWork()
    val password = secret(own = true)
    var words by remember { mutableStateOf(core.fresh) }
    val screen = LocalActivity.current
    // The same page comes back at once when the system makes the window anew, for another language for instance.
    DisposableEffect(Unit) { onDispose { if (screen?.isChangingConfigurations != true) core.fresh = null } }
    val first = remember { words != null }
    fun show() {
        val before = core.departures
        work.run {
            val all = core.ask(password.string, Page.Words) { s, now -> s.words(now) }
            if (core.departures == before) words = all
        }
    }
    // Asked for by password, they are not there for whoever comes back. The new ones nobody has seen yet.
    if (!first) LifecycleStartEffect(Unit) {
        onStopOrDispose { words = null }
    }
    Sheet(stringResource(R.string.words_title), stringResource(R.string.words_about), if (first) { { Steps(4f) } } else null) {
        when (val all = words) {
            null -> {
                Secret(password, stringResource(R.string.password), done = ::show)
                Main(stringResource(R.string.show), enabled = password.text.isNotEmpty(), busy = work.busy, onClick = ::show)
            }
            else -> {
                Words(all.split(' '))
                Main(stringResource(R.string.words_written), Modifier.fillMaxWidth(), onClick = core::back)
            }
        }
    }
}

/** The words are laid out one by one: the eye keeps up with the order. */
@Composable
private fun Words(all: List<String>) {
    var laid by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { laid = true }
    val (letter, digit) = with(LocalDensity.current) { MaterialTheme.typography.run { titleMedium.fontSize.toDp() to labelLarge.fontSize.toDp() } }
    BoxWithConstraints {
        // The longest word with its number takes eight letter sizes; with less room words would break in the middle.
        val columns = if (maxWidth < letter * 17) 1 else 2
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // In columns: that is how they are written down.
            for ((column, part) in all.chunked((all.size + columns - 1) / columns).withIndex()) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    part.forEachIndexed { i, word ->
                        val number = column * part.size + i + 1
                        AnimatedVisibility(laid, enter = fadeIn(tween(200, number * 35)) + scaleIn(tween(260, number * 35), 0.7f)) {
                            // A gap after every four: this way one does not lose the place while copying.
                            val gap = if (i % 4 == 3 && i < part.lastIndex) 8.dp else 0.dp
                            Surface(Modifier.padding(bottom = gap), MaterialTheme.shapes.medium, MaterialTheme.colorScheme.surfaceContainerLow) {
                                Row(Modifier.semantics(mergeDescendants = true) {}.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 9.dp, bottom = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                    Text("$number", Modifier.width(digit * 1.6f), MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, softWrap = false, style = MaterialTheme.typography.labelLarge)
                                    Text(word, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PasswordPage() {
    Private()
    val core = core
    val words = LocalResources.current
    val old = secret(own = true)
    val new = secret()
    val again = secret()
    val screen = LocalActivity.current
    var busy by remember { mutableStateOf(false) }
    // Opened anew meanwhile, the page is another one, with something else typed in it.
    val visit = rememberCoroutineScope()
    fun change() {
        // The keyboard can ask for it twice.
        if (busy) return
        problem(new.string, again.string)?.let { return core.say(words.getString(it)) }
        val (known, fresh) = old.string to new.string
        busy = true
        // The page may be left before the answer comes, and the person still has to know which password is right now.
        core.scope.launch {
            // It takes a while, and another profile with a finger of its own may be open by then.
            val (finger, whose) = core.finger to core.profile
            val (login, before) = core.logins to core.departures
            val was = finger.on
            var changed = false
            core.ask(known) { s, now ->
                s.changePassword(now, fresh)
                changed = true
                // The old password lies under the finger.
                finger.forget()
            }
            // Logged out meanwhile, they hear of it at the entrance, but not in another profile.
            if (!changed || core.profile != whose) return@launch run { busy = false }
            fun here() = visit.isActive && core.pages.last() == Page.Password && core.departures == before && core.visible.value && !core.hidden
            // In one notice: the next one would take the place of the first.
            val trouble = if (!was) null else if (screen != null && here()) finger.keep(screen, fresh, ::here) else R.string.finger_off
            busy = false
            // Out of sight too: what was typed would wait there for whoever comes back.
            if (visit.isActive && core.pages.last() == Page.Password) core.back()
            // Out of sight nobody would see it, and a logout takes away what waits to be told.
            core.visible.first { it }
            // All of it takes a while, and the duress password opens, or is just opening, something else in this profile.
            if (core.profile == whose && !core.renewing.value && core.logins == login) core.say(listOfNotNull(R.string.password_changed, trouble).joinToString("\n") { words.getString(it) })
        }
    }
    Sheet(stringResource(R.string.change_password)) {
        Secret(old, stringResource(R.string.old_password), busy = busy)
        Secret(new, stringResource(R.string.new_password), busy = busy)
        Secret(again, stringResource(R.string.new_password_again), busy = busy, done = ::change)
        Main(stringResource(R.string.change), Modifier.fillMaxWidth(), busy = busy, onClick = ::change)
    }
}

/** The password that erases everything instead of logging in. */
@Composable
fun DuressPage() {
    Private()
    val core = core
    val words = LocalResources.current
    // The page may be left before the answer comes, and the person still has to know it.
    val work = remember { Work(core.scope) }
    val real = secret(own = true)
    val new = secret()
    val again = secret()
    val on by produceState(false, core.forced) { value = core.ask { it.hasDuress() } == true }
    // Opened anew meanwhile, the page is another one, with something else typed in it.
    val visit = rememberCoroutineScope()
    fun set(password: String?) = work.run {
        val (finger, mine) = core.finger to core.session.value
        var changed = false
        core.ask(real.string) { s, now ->
            s.setDuress(now, password)
            changed = true
            // A finger would open the real messages, and forcing someone to touch is easier than to tell the password.
            if (password != null) finger.forget()
        }
        // Whoever asks for this password must not learn at the entrance that there is one.
        if (!changed || core.session.value !== mine) return@run
        core.forced++
        core.say(words.getString(if (password == null) R.string.duress_removed else R.string.duress_set))
        if (visit.isActive && core.pages.last() == Page.Duress) core.back()
    }
    fun save() {
        val trouble = problem(new.string, again.string)
        if (trouble == null) set(new.string) else core.say(words.getString(trouble))
    }
    Sheet(stringResource(R.string.duress), stringResource(R.string.duress_about)) {
        Warning(stringResource(R.string.duress_warning))
        if (core.finger.on) Note(stringResource(R.string.duress_finger))
        Secret(real, stringResource(R.string.real_password), busy = work.busy)
        Secret(new, stringResource(R.string.duress), busy = work.busy)
        Secret(again, stringResource(R.string.duress_again), busy = work.busy, done = ::save)
        Main(stringResource(R.string.save), Modifier.fillMaxWidth(), real.text.isNotEmpty() && new.text.isNotEmpty(), work.busy, ::save)
        if (on) Quiet(stringResource(R.string.duress_remove)) { if (real.text.isEmpty()) core.say(words.getString(R.string.real_password_needed)) else set(null) }
    }
}

/** The end of the account on this phone. */
@Composable
fun FarewellPage() {
    Private()
    val core = core
    val work = remember { Work(core.scope) }
    val real = secret(own = true)
    fun erase() = work.run {
        core.end {
            val (before, whose) = core.stays to core.profile
            var right = false
            core.ask(real.string, Page.Farewell) { s, now ->
                s.checkPassword(now)
                right = true
            }
            // Back in the middle is a change of mind. Leaving the program, the logout that comes with the screen going off or a
            // window that the system makes anew is not.
            if (right && core.stays == before && core.profile == whose) core.destroy()
        }
    }
    Sheet(stringResource(R.string.farewell), stringResource(R.string.farewell_about)) {
        Warning(stringResource(R.string.farewell_warning))
        // Not by the keyboard: this is done by its own button only.
        Secret(real, stringResource(R.string.password))
        Main(stringResource(R.string.delete_for_good), Modifier.fillMaxWidth(), real.text.isNotEmpty(), work.busy, ::erase)
    }
}

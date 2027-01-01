package com.pwnall.pwnger.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.location.LocationListenerCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleStartEffect
import com.pwnall.pwnger.R
import com.pwnall.pwnger.allowed
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.delay
import uniffi.msgr.Content

private val RIGHTS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

/** An answer older than this is not about where we are now. */
private const val STALE_NS = 20_000_000_000

/** The way every map understands: latitude, longitude. */
val Content.Spot.point: String get() = String.format(Locale.ROOT, "%.6f,%.6f", lat, lon)

/** Sites with maps for a phone that has no program for them. */
private fun sites(at: Content.Spot): List<Pair<String, String>> {
    val (lat, lon) = at.point.split(',')
    return listOf(
        "OpenStreetMap" to "https://www.openstreetmap.org/?mlat=$lat&mlon=$lon#map=17/$lat/$lon",
        "Google Maps" to "https://www.google.com/maps/search/?api=1&query=$lat%2C$lon",
        "Yandex Maps" to "https://yandex.com/maps/?pt=$lon,$lat&z=17&l=map",
    )
}

/** Opens the place in a program the person chooses. `false` — there is none. */
private fun Context.openMap(at: Content.Spot): Boolean {
    val map = Intent(Intent.ACTION_VIEW, "geo:${at.point}?q=${at.point}".toUri())
    if (packageManager.queryIntentActivities(map, 0).isEmpty()) return false
    show(Intent.createChooser(map, null))
    return true
}

/** Asks for the right to know the place, if there is none yet, and goes on. An approximate place will do too. */
@Composable
fun locator(then: () -> Unit): () -> Unit {
    val core = core
    val context = LocalContext.current
    val words = LocalResources.current
    val ask = rememberErrand(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        if (answers.values.any { it }) then() else core.say(words.getString(R.string.no_spot))
    }
    return { if (RIGHTS.any(context::allowed)) then() else ask.launch(RIGHTS) }
}

/** What is known is replaced by something more exact or much newer. */
private fun Location.beats(old: Location?) = hasAccuracy() && SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos < STALE_NS &&
    (old == null || accuracy <= old.accuracy || elapsedRealtimeNanos - old.elapsedRealtimeNanos > STALE_NS / 2)

/** Where we are. Only the accuracy is shown: any map would have to tell somebody the place before we decide to. */
@Composable
fun Locating(chat: Long, send: (Location, Boolean) -> Unit, close: () -> Unit) {
    val core = core
    val context = LocalContext.current
    val places = remember { context.getSystemService(LocationManager::class.java) }
    var best by remember { mutableStateOf<Location?>(null) }
    var on by remember { mutableStateOf(true) }
    var once by remember { mutableStateOf(false) }
    LifecycleStartEffect(places, core.hidden) {
        // Behind the lock nobody looks.
        if (core.hidden) return@LifecycleStartEffect onStopOrDispose {}
        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) {
                if (location.beats(best)) best = location
            }

            // Location can be switched on and off from the shade, without leaving this window.
            override fun onProviderEnabled(provider: String) = look()
            override fun onProviderDisabled(provider: String) = look()
            private fun look() {
                on = places.isLocationEnabled
                if (!on) best = null
            }
        }
        on = places.isLocationEnabled
        try {
            for (source in places.getProviders(false) - LocationManager.PASSIVE_PROVIDER) places.requestLocationUpdates(source, 1000, 0f, listener, Looper.getMainLooper())
        } catch (_: SecurityException) {
            // The right was taken away while we were in the settings.
            close()
        }
        onStopOrDispose { places.removeUpdates(listener) }
    }
    val now = best
    // No news for a while: we may be somewhere else already.
    LaunchedEffect(now) {
        if (now == null) return@LaunchedEffect
        delay((STALE_NS + now.elapsedRealtimeNanos - SystemClock.elapsedRealtimeNanos()) / 1_000_000)
        best = null
    }
    if (core.hidden) return
    AlertDialog(
        onDismissRequest = close,
        confirmButton = {
            if (on || now != null) Main(stringResource(R.string.send), enabled = now != null) {
                // The countdown below stands still while the phone sleeps.
                if (now?.beats(null) == true) {
                    send(now, once)
                    close()
                } else best = null
            }
            else Main(stringResource(R.string.turn_on)) { if (!context.show(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))) close() }
        },
        dismissButton = { Quiet(stringResource(R.string.close), onClick = close) },
        icon = { Beacon(on) },
        title = { Text(stringResource(R.string.spot)) },
        text = {
            val text = when {
                now != null -> stringResource(R.string.accuracy, ceil(now.accuracy).toInt())
                on -> stringResource(R.string.locating)
                else -> stringResource(R.string.spot_off)
            }
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
                AnimatedContent(text, label = "accuracy") { Text(it, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge) }
                // Not `Cards`: its changing size and the size of this window would chase each other forever.
                if (core.mayVanish(chat)) Box(Modifier.clip(MaterialTheme.shapes.extraLarge)) {
                    Toggle(stringResource(R.string.once), once, icon = R.drawable.ic_counter_1) { once = it }
                }
            }
        },
    )
}

/** The pin with rings running from it while the phone is listening. */
@Composable
private fun Beacon(on: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val ring by rememberInfiniteTransition(label = "beacon").animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "ring")
    Glyph(R.drawable.ic_location_on, Modifier.padding(16.dp).size(32.dp).drawBehind {
        if (on) for (i in 0..1) ((ring + i / 2f) % 1f).let { drawCircle(color, size.minDimension * (0.5f + it * 0.5f), alpha = 1 - it, style = Stroke(2.dp.toPx())) }
    }, tint = color)
}

/** A place in the chat. A tap gives it to a map that the person chooses. */
@Composable
fun Pin(at: Content.Spot, hold: () -> Unit) {
    val context = LocalContext.current
    var choosing by remember { mutableStateOf(false) }
    val touch = Modifier.clip(RoundedCornerShape(18.dp)).combinedClickable(
        onClickLabel = stringResource(R.string.open_map), onLongClickLabel = stringResource(R.string.actions), onLongClick = hold,
    ) { choosing = !context.openMap(at) }
    Row(touch.padding(6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Glyph(R.drawable.ic_location_on, Modifier.background(MaterialTheme.colorScheme.primary, CircleShape).padding(10.dp), tint = MaterialTheme.colorScheme.onPrimary)
        Column(Modifier.padding(end = 8.dp)) {
            Text(at.point.replace(",", ", "), style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Ltr))
            Text(stringResource(R.string.accuracy, at.accuracy), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (choosing && !core.hidden) AlertDialog(
        onDismissRequest = { choosing = false },
        confirmButton = { Quiet(stringResource(R.string.close)) { choosing = false } },
        title = { Text(stringResource(R.string.open_map)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.no_maps))
                for ((name, address) in sites(at)) Second(name, Modifier.fillMaxWidth()) {
                    choosing = false
                    context.show(Intent(Intent.ACTION_VIEW, address.toUri()))
                }
            }
        },
    )
}

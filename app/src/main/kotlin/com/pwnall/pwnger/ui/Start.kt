package com.pwnall.pwnger.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pwnall.pwnger.R
import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

private const val SHORTEST = 8

/** What is wrong with a new password. */
fun problem(password: String, again: String) = when {
    password.codePointCount(0, password.length) < SHORTEST -> R.string.password_short
    password != again -> R.string.password_differs
    else -> null
}

private enum class Way(val title: Int, val about: Int, val go: Int, val other: Int) {
    Unlock(R.string.enter_password, R.string.unlock_about, R.string.unlock, R.string.forgot),
    Create(R.string.password_new, R.string.password_about, R.string.create, R.string.have_words),
    Restore(R.string.restoring, R.string.restore_about, R.string.restore, R.string.create_identity),
}

/** Sign-in to a profile: a password, a new identity, or an old one by the 24 words. */
@Composable
fun StartPage(profile: Int) {
    Private()
    val core = core
    val scope = rememberCoroutineScope()
    // Android may stop the app while the backup is being chosen elsewhere.
    var way by rememberSaveable { mutableStateOf(if (core.exists) Way.Unlock else Way.Create) }
    var was by rememberSaveable { mutableLongStateOf(core.stamp) }
    // Stopped after this page was saved, the app may have had time to create or restore the identity: another one would
    // replace it.
    var copying by remember { mutableStateOf<Job?>(null) }
    val busy = core.busy || copying != null
    val password = secret()
    // It may be shut again while this page is still fading away, and then it must not offer to make another one.
    val inside = core.session.collectAsStateWithLifecycle().value != null
    LaunchedEffect(busy, inside) {
        if (busy || inside) return@LaunchedEffect
        if (core.exists && core.stamp != was) way = Way.Unlock
        // The account has just been deleted.
        if (!core.exists && way == Way.Unlock) {
            way = Way.Create
            // Typed for it while it was going.
            password.clearText()
        }
    }
    val again = secret()
    var words by remember { mutableStateOf("") }
    var trouble by remember { mutableStateOf("") }
    var asked by remember { mutableStateOf(false) }
    var erasing by remember { mutableStateOf(false) }
    var paper by remember { mutableStateOf<Paper?>(null) }
    var copy by rememberSaveable { mutableStateOf<Uri?>(null) }
    val pick = rememberErrand(ActivityResultContracts.OpenDocument()) { if (it != null) copy = it }
    val locked = stringResource(R.string.locked_again)
    val welcome = stringResource(R.string.restored)
    val unread = stringResource(R.string.file_failed)
    val shake = remember { Animatable(0f) }
    val several = remember { core.profiles.any { it != profile } }
    val problems = mapOf(
        R.string.password_short to stringResource(R.string.password_short),
        R.string.password_differs to stringResource(R.string.password_differs),
    )

    /** What was typed for one way is not carried over into another, nor kept once it has done its work. */
    fun wipe() {
        // A cloud may not even let itself be broken off: the door is free at once.
        copying?.cancel()
        copying = null
        password.clearText()
        again.clearText()
        words = ""
        copy = null
        trouble = ""
    }

    fun opened() {
        // The finger was second: the typed password is still opening.
        if (core.entering) return
        wipe()
        if (core.session.value != null) return
        trouble = locked
        way = Way.Unlock
    }

    /** Before the door is shut behind the person: a cloud may be silent for ever, and whoever gives it up is free to go. */
    suspend fun restore(before: Int): Result<Unit> {
        val own = currentCoroutineContext().job
        val near = try {
            copying = own
            copy?.let { core.near(it) }
        } catch (e: IOException) {
            // Given up, it may end with any error.
            own.ensureActive()
            return Result.failure(Exception(unread, e))
        } finally {
            if (copying === own) copying = null
        }
        // Opened by a fingerprint meanwhile.
        if (core.entering || core.session.value != null) {
            near?.delete()
            return Result.success(Unit)
        }
        return core.create(password.string, words, near, before).onSuccess { if (near != null) core.say(welcome) }
    }

    fun submit() {
        if (core.busy || copying != null) return
        trouble = if (way == Way.Unlock) "" else problem(password.string, again.string)?.let(problems::getValue).orEmpty()
        // Written to since this page came up, by the last work after a logout: that was no new database.
        was = core.stamp
        // At once: the keyboard and the button may both ask for it, and only the first one is to be heard.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (trouble.isEmpty()) {
                val before = core.departures
                val done = when (way) {
                    Way.Unlock -> core.unlock(password.string)
                    Way.Create -> core.create(password.string, null)
                    Way.Restore -> restore(before)
                }
                // Left meanwhile: a mistake is not told to whoever is there now.
                if (way == Way.Unlock && done.isFailure && core.departures != before) return@launch
                trouble = done.exceptionOrNull()?.message.orEmpty()
                if (done.isSuccess) opened()
            }
            // A wrong password is visible without reading: the field shakes its head.
            if (trouble.isNotEmpty()) shake.animateTo(0f, spring(0.2f, Spring.StiffnessMedium), initialVelocity = 900f)
        }
    }

    // Whoever comes here next must not find it typed. What is typed for an identity that is being made or restored stays.
    LifecycleStartEffect(Unit) {
        onStopOrDispose {
            if (way == Way.Unlock) {
                password.clearText()
                trouble = ""
            }
        }
    }

    // Whoever is restoring another identity must not land in this one.
    val finger = fingerOffered(busy) && !held()
    val byFinger = byFinger(core::say, { core.profile == profile && way == Way.Unlock && core.session.value == null }) { bytes ->
        val password = String(bytes)
        scope.launch { core.unlock(password).onSuccess { opened() }.onFailure { e -> trouble = e.message.orEmpty() } }
    }

    val form = @Composable { Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Emblem(if (busy) Mood.Seeking else Mood.Resting, Modifier.size(168.dp).fliesThroughGate())
        AnimatedContent(way, transitionSpec = {
            (slideInVertically { it / 3 } + fadeIn()) togetherWith (slideOutVertically { -it / 3 } + fadeOut()) using SizeTransform(false)
        }, label = "way") {
            Column(Modifier.widthIn(max = 420.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Text(stringResource(it.title), Modifier.semantics { heading() }, textAlign = TextAlign.Center, style = MaterialTheme.typography.displaySmall)
                // Whose password it is.
                if (several) Text(named(profile), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(it.about), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Column(Modifier.widthIn(max = 420.dp).offset { IntOffset(shake.value.dp.roundToPx(), 0) }, Arrangement.spacedBy(12.dp)) {
            Appear(way == Way.Restore) {
                // The "password" type, so that the keyboard does not remember the words.
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Field(words, stringResource(R.string.words_field), lines = 3, capital = KeyboardCapitalization.None, type = KeyboardType.Password, enabled = !busy) { words = it }
                    val chosen = copy != null
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Second(stringResource(if (chosen) R.string.copy_chosen else R.string.choose_copy), Modifier.weight(1f), if (chosen) R.drawable.ic_check else R.drawable.ic_download, !busy) {
                            pick.launch(arrayOf("*/*"))
                        }
                        if (chosen) Tap(R.drawable.ic_close, stringResource(R.string.remove), enabled = !busy) { copy = null }
                    }
                }
            }
            val last = way == Way.Unlock
            // Shown for one way, it is not shown for another. What is being made has its password already: another one typed
            // now would be lost.
            key(way) { Secret(password, stringResource(R.string.password), busy = busy && !last, done = ::submit.takeIf { last }) }
            Appear(!last) {
                Secret(again, stringResource(R.string.password_again), busy = busy, done = ::submit)
            }
            Appear(trouble.isNotEmpty()) {
                Note(trouble, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, MaterialTheme.colorScheme.error)
            }
            Main(stringResource(way.go), Modifier.fillMaxWidth().padding(top = 8.dp), busy = busy, onClick = ::submit)
            Appear(last && finger) { Second(stringResource(R.string.finger_go), Modifier.fillMaxWidth(), R.drawable.ic_fingerprint, !busy, byFinger) }
            Appear(way == Way.Restore) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Note(stringResource(R.string.agree_restoring))
                    Papers { paper = it }
                }
            }
            // From the last page of the first start the way back is above.
            if (way != Way.Create) Quiet(stringResource(way.other), Modifier.align(Alignment.CenterHorizontally)) {
                if (core.busy) return@Quiet
                if (last) asked = true else {
                    wipe()
                    core.me.step = 0
                    way = Way.Create
                }
            }
            core.previous?.let {
                if (last) Quiet(stringResource(R.string.profile_back, named(it)), Modifier.align(Alignment.CenterHorizontally), core::turnBack)
            }
        }
    } }
    val first = way == Way.Create
    fun leave() {
        trouble = ""
        if (first && core.me.step > 0) {
            // All the way back: nobody would look for a password there.
            if (--core.me.step == 0) wipe()
        } else if (core.previous != null && (way == Way.Unlock || first && !core.exists)) core.turnBack() else {
            wipe()
            if (core.exists) core.stay() else core.me.step = 0
            // Whoever wanted to start over may still remember the password.
            way = if (core.exists) Way.Unlock else Way.Create
        }
    }
    val back = ::leave.takeIf { !core.busy && if (first) core.me.step > 0 || core.exists || core.previous != null else way == Way.Restore || core.previous != null }
    BackHandler(back != null, ::leave)
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        // The last quarter is the password and then the words.
        if (first) Steps(if (core.me.step < PASSWORD_STEP) core.me.step + 1f else 3.5f, back)
        val ahead = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
        AnimatedContent(if (first) core.me.step else PASSWORD_STEP, Modifier.weight(1f), transitionSpec = {
            val side = if (targetState > initialState) ahead else -ahead
            (slideInHorizontally(spring(0.8f, 260f)) { side * it / 2 } + fadeIn()) togetherWith (slideOutHorizontally(spring(1f, 260f)) { -side * it / 3 } + fadeOut())
        }, label = "step") { step ->
            if (step < PASSWORD_STEP) Welcome(core.me, step) {
                wipe()
                way = Way.Restore
            } else form()
        }
    }
    paper?.let { Reading(it) { paper = null } }
    if (asked) {
        val worse = stringResource(R.string.delete_for_good) to { erasing = true }
        Sure(stringResource(R.string.start_over_title), stringResource(R.string.start_over_about), stringResource(R.string.keep_old), { asked = false }, worse) {
            wipe()
            // The logout may have been still writing when this page appeared.
            was = core.stamp
            way = Way.Restore
        }
    }
    if (erasing) {
        Sure(stringResource(R.string.delete_all_title), stringResource(R.string.delete_all_about), stringResource(R.string.delete_for_good), { erasing = false }) {
            wipe()
            scope.launch {
                core.destroy()
                // It may have been too quick for the page to notice. What was typed for the former one meanwhile goes too.
                if (!core.exists) {
                    wipe()
                    way = Way.Create
                }
            }
        }
    }
}

/** A password is being looked at. It may turn out to be the one of duress, and the fingerprint opens what is gone then. */
@Composable
private fun held() = core.checks.collectAsStateWithLifecycle().value > 0

/**
 * Gives the password after a fingerprint: by itself when the screen appears and then on tap, while it is needed here
 * ([needed]). Not while a password is being looked at, but by itself as soon as that is over.
 */
@Composable
private fun byFinger(say: (String) -> Unit, needed: () -> Boolean, then: (ByteArray) -> Unit): () -> Unit {
    val core = core
    val screen = LocalActivity.current
    val scope = rememberCoroutineScope()
    val work = remember { Work(scope) }
    val lost = stringResource(R.string.finger_lost)
    val wanted by rememberUpdatedState(needed)
    // Asked of the core itself: the screen hears of a password that is being tried only with its next frame.
    fun may() = wanted() && core.checks.value == 0 && !core.entering
    fun ask() = work.run {
        // The button is still there for a moment after another way has been chosen, and so is the window of the system.
        if (!may()) return@run
        val password = core.finger.password(screen ?: return@run, ::may)
        if (password != null) {
            if (may()) then(password)
            password.fill(0)
        } else if (may() && !core.finger.on) say(lost)
    }
    // Once per showing: if the fingerprint dialog pauses the app, a refusal must not call it again.
    var due by remember { mutableStateOf(true) }
    LifecycleStartEffect(Unit) {
        due = true
        onStopOrDispose {}
    }
    LifecycleResumeEffect(Unit) {
        val waits = scope.launch {
            combine(core.checks, snapshotFlow { core.entering }) { checks, entering -> checks == 0 && !entering }.first { it }
            if (due && may() && core.finger.on && !core.byHand) ask()
            due = false
        }
        onPauseOrDispose { waits.cancel() }
    }
    return ::ask
}

/** Covers the messages until opened with a fingerprint or the password. The database under it is open, and messages come. */
@Composable
fun Curtain() {
    Private()
    val core = core
    val screen = LocalActivity.current
    val password = secret()
    val work = rememberWork()
    var typing by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf("") }
    val open = byFinger({ trouble = it }, { core.hidden && core.session.value != null }) { core.uncover() }
    val finger = fingerOffered(work.busy)
    fun enter() = work.run { trouble = core.uncover(password.string).orEmpty() }
    // Whoever comes here next must not find it typed.
    LifecycleStartEffect(Unit) {
        onStopOrDispose {
            password.clearText()
            trouble = ""
        }
    }
    Dialog({ screen?.moveTaskToBack(true) }, DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
                Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Emblem(Mood.Resting, Modifier.size(168.dp))
                Column(Modifier.widthIn(max = 420.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                    if (finger) Main(stringResource(R.string.finger_go), Modifier.fillMaxWidth(), !work.busy, onClick = open)
                    if (finger && !typing) Quiet(stringResource(R.string.by_password)) { typing = true } else {
                        Secret(password, stringResource(R.string.password), done = ::enter)
                        Appear(trouble.isNotEmpty()) { Note(trouble, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, MaterialTheme.colorScheme.error) }
                        Main(stringResource(R.string.unlock), Modifier.fillMaxWidth(), password.text.isNotEmpty(), work.busy, ::enter)
                    }
                }
            }
        }
    }
}

/** Under duress the finger is forgotten while the messages open, and the page must not show that before it is gone. */
@Composable
private fun fingerOffered(busy: Boolean): Boolean {
    val core = core
    var offered by remember { mutableStateOf(core.finger.on) }
    val shut = core.session.collectAsStateWithLifecycle().value == null
    LaunchedEffect(core.finger.on, busy, shut) {
        if (!busy && (core.session.value == null || core.hidden)) offered = core.finger.on
    }
    return offered
}

@Composable
fun Appear(shown: Boolean, content: @Composable () -> Unit) =
    AnimatedVisibility(shown, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) { content() }

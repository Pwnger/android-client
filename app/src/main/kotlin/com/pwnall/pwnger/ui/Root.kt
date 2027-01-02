package com.pwnall.pwnger.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.inputmethod.EditorInfo
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.AndroidClipboard
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import com.pwnall.pwnger.Sketch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import uniffi.msgr.Content

/** Screens on top of the conversation list. */
sealed interface Page {
    data object Home : Page
    /** `at` is the message to open at. */
    data class Chat(val id: Long, val at: Long? = null) : Page
    /** A list that is being written: `to` is the letter it answers. */
    data class Checklist(val chat: Long, val to: Long?) : Page
    /** What has been sent in a chat, open at one of the kinds. */
    data class Media(val chat: Long, val first: Shelf) : Page
    /** A set of stickers: one that is [kept], one in a letter or one in a file. */
    data class Pack(val kept: Long? = null, val chat: Long? = null, val seq: Long = 0, val file: Uri? = null) : Page
    /** Details about a contact, group or channel. */
    data class About(val id: Long) : Page
    data class Photo(val chat: Long, val seq: Long, val blob: Long) : Page
    /** An attachment for one viewing: leaving this page destroys it. */
    data class Once(val chat: Long, val seq: Long, val content: Content) : Page
    data class Watch(val chat: Long, val seq: Long, val blob: Long, val width: Int, val height: Int) : Page
    /** A chosen video: `to` is the letter it answers. */
    data class Prepare(val chat: Long, val to: Long?, val file: Uri) : Page
    /** A chosen photo that can still be changed. With `face` it becomes our photo for the contacts. */
    class Edit(val chat: Long, val to: Long?, val face: Boolean = false, val read: () -> Bitmap) : Page {
        var sketch by mutableStateOf<Sketch?>(null)

        /** For one viewing. Here, not on the screen: a screen made anew must not turn it into an ordinary photo. */
        var once by mutableStateOf(false)
    }
    /** The stories of a contact. */
    data class Tale(val contact: Long) : Page
    /** Our own stories, and one of them on the whole screen. */
    data object Own : Page
    data class Mine(val seq: Long) : Page
    /** Who has seen a story of ours. */
    data class Viewers(val seq: Long) : Page
    /** A circle for a story. */
    data object Shoot : Page
    data object Audience : Page
    /** Everybody of whom nothing is shown. */
    data object Blocked : Page
    /** A list of contacts, or a new one. */
    data class Roster(val id: Long?) : Page
    /** The photo of a contact or our own. */
    data class Portrait(val of: Long, val photo: uniffi.msgr.Portrait) : Page
    data object Profile : Page
    data object Share : Page
    data object Invite : Page
    data object Open : Page
    /** The same for a link of ours out of a letter in this chat. */
    data class Follow(val chat: Long, val link: String) : Page {
        // This name goes into the state of the screen, and the system stores that: the link must not be there.
        override fun toString() = "Follow($chat)"
    }
    data object NewGroup : Page
    data object NewChannel : Page
    data object Link : Page
    data object Network : Page
    data object Nearby : Page
    data object Settings : Page
    data object Search : Page
    data object Backup : Page
    data object Looks : Page
    data object Tongues : Page
    /** Languages to download. Somebody has written in the [sought] one. */
    data class Languages(val sought: String? = null) : Page
    data object Words : Page
    data object Password : Page
    data object Duress : Page
    data object Farewell : Page
}

/** The chat this page is about: it goes away together with it. */
val Page.about
    get() = when (this) {
        is Page.Chat -> id
        is Page.About -> id
        is Page.Checklist -> chat
        is Page.Media -> chat
        is Page.Pack -> chat
        is Page.Follow -> chat
        is Page.Photo -> chat
        is Page.Once -> chat
        is Page.Watch -> chat
        is Page.Tale -> contact
        is Page.Portrait -> of
        else -> null
    }

/** The chat for which something has been chosen that is nowhere else yet. */
val Page.target
    get() = when (this) {
        is Page.Edit -> chat
        is Page.Prepare -> chat
        else -> null
    }

/** Outlives the chats that are [gone]: a new invitation, words about oneself, what has been chosen for any chat or another one. */
fun Page.outlives(gone: Collection<Long>) = target?.let { it !in gone } ?: (this in setOf(Page.Invite, Page.Profile, Page.Share, Page.Open))

@OptIn(ExperimentalSharedTransitionApi::class)
private val LocalShared = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** The transition between sign-in and the app: the mark flies from one to the other. */
private val LocalGate = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/** The same thing on two screens flies over instead of vanishing and appearing. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.flies(key: Any, scope: AnimatedVisibilityScope?): Modifier {
    val shared = LocalShared.current
    if (shared == null || scope == null) return this
    val path = androidx.compose.animation.BoundsTransform { _, _ -> spring(0.8f, 320f) }
    return with(shared) { this@flies.sharedElement(rememberSharedContentState(key), scope, boundsTransform = path) }
}

@Composable
fun Modifier.flies(key: Any) = flies(key, LocalNavAnimatedContentScope.current)

@Composable
fun Modifier.fliesThroughGate() = flies("emblem", LocalGate.current)

/** Keyboards learn new words and offer them later in any program: not those typed here. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Unlearned(content: @Composable () -> Unit) = InterceptPlatformTextInput({ request, next ->
    next.startInputMethod { info ->
        request.createInputConnection(info).also { info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
    }
}, content)

@Composable
fun Root() {
    val core = core
    val session by core.session.collectAsStateWithLifecycle()
    val bar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        core.notices.collectLatest { text ->
            // Under the curtain and out of sight nobody would see it.
            core.visible.first { it }
            if (text.isNotEmpty()) bar.showSnackbar(text)
        }
    }
    // A link or a file that has brought somebody here waits until the words of a new identity are written down.
    val inside = session != null && core.fresh == null
    LaunchedEffect(core.arrived, inside) {
        if (inside && core.arrived != null) core.go(Page.Open)
    }
    LaunchedEffect(core.shared, inside) {
        if (inside && core.shared != null) core.go(Page.Share)
    }
    @SuppressLint("VisibleForTests")
    val real = LocalClipboard.current as AndroidClipboard
    CompositionLocalProvider(LocalClipboard provides remember(real) { Guarded(real, core) }) {
        Unlearned {
            // Under the cover the page of the entrance must not appear: it would still be fading away when the cover is lifted.
            Gate(core.profile.takeIf { session == null && !core.hidden })
            if (core.hidden) Curtain()
        }
    }
    Box(Modifier.fillMaxSize().navigationBarsPadding().imePadding().padding(bottom = 88.dp), Alignment.BottomCenter) {
        SnackbarHost(bar) { Snackbar(it, shape = MaterialTheme.shapes.large) }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Gate(shut: Int?) {
    Surface(Modifier.fillMaxSize()) {
        SharedTransitionLayout {
            AnimatedContent(shut, transitionSpec = {
                // Nothing of the messages fades away over the entrance: the screen may be off until somebody else turns it on.
                fadeIn(spring(1f, 200f)) togetherWith if (targetState == null) fadeOut(spring(1f, 400f)) else ExitTransition.None
            }, label = "gate") { profile ->
                CompositionLocalProvider(LocalShared provides this@SharedTransitionLayout, LocalGate provides this) {
                    if (profile == null) Pages() else StartPage(profile)
                }
            }
        }
    }
}

@Composable
private fun Pages() {
    val core = core
    val session = core.session.collectAsStateWithLifecycle().value ?: return
    val slide = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val size = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val side = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    fun ahead() = (slideInHorizontally(slide) { side * it / 5 } + fadeIn(fade)) togetherWith (scaleOut(size, 0.94f) + fadeOut(fade))
    fun back(): ContentTransform = (scaleIn(size, 0.94f) + fadeIn(fade)) togetherWith (slideOutHorizontally(slide) { side * it / 5 } + fadeOut(fade))
    // What the system has kept of the pages of an earlier login says nothing about this one: the same numbers may mean others.
    key(session) { NavDisplay(
        backStack = core.pages,
        onBack = core::back,
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
        transitionSpec = { ahead() },
        popTransitionSpec = { back() },
        // The screen shrinks under the finger: you see where you will return.
        predictivePopTransitionSpec = { fadeIn(fade) togetherWith (scaleOut(size, 0.86f) + fadeOut(fade)) },
        entryProvider = { page -> NavEntry(page) { Firm(it) } },
    ) }
}

/**
 * A page on its way out lies above the next one for a moment, and a second tap on «send» would send once more. One that left
 * because the hidden chats were hidden again is not drawn at all: the way back into the app would show it to anybody.
 */
@Composable
private fun Firm(page: Page) {
    val core = core
    val here = page in core.pages
    val now = core.veils
    var veils by remember { mutableIntStateOf(now) }
    if (here) SideEffect { veils = now }
    Box(Modifier.pointerInput(page) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (core.pages.last() != page) event.changes.forEach { it.consume() }
            }
        }
    }, propagateMinConstraints = true) { if (here || now == veils) Show(page) }
}

@Composable
private fun Show(page: Page) = when (page) {
    Page.Home -> HomePage()
    is Page.Chat -> ChatPage(page.id, page.at)
    is Page.About -> AboutPage(page.id)
    is Page.Checklist -> ChecklistPage(page)
    is Page.Media -> MediaPage(page)
    is Page.Pack -> PackPage(page)
    is Page.Photo -> PhotoPage(page)
    is Page.Once -> OncePage(page)
    is Page.Watch -> WatchPage(page)
    is Page.Prepare -> PreparePage(page)
    is Page.Edit -> EditPage(page)
    is Page.Tale -> TalePage(page)
    Page.Own -> OwnPage()
    is Page.Mine -> MinePage(page)
    is Page.Viewers -> ViewersPage(page)
    Page.Shoot -> ShootPage()
    Page.Audience -> AudiencePage()
    Page.Blocked -> BlockedPage()
    is Page.Roster -> RosterPage(page)
    is Page.Portrait -> PortraitPage(page)
    Page.Profile -> ProfilePage()
    Page.Share -> SharePage()
    Page.Invite -> InvitePage()
    Page.Open, is Page.Follow -> OpenPage(page)
    Page.NewGroup -> NewGroupPage()
    Page.NewChannel -> NewChannelPage()
    Page.Link -> LinkPage()
    Page.Network -> NetworkPage()
    Page.Nearby -> NearbyPage()
    Page.Settings -> SettingsPage()
    Page.Search -> SearchPage()
    Page.Backup -> BackupPage()
    Page.Looks -> LooksPage()
    Page.Tongues -> TonguesPage()
    is Page.Languages -> LanguagesPage(page)
    Page.Words -> WordsPage()
    Page.Password -> PasswordPage()
    Page.Duress -> DuressPage()
    Page.Farewell -> FarewellPage()
}

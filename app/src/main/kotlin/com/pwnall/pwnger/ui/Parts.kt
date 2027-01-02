package com.pwnall.pwnger.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.AndroidClipboard
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleStartEffect
import com.pwnall.pwnger.Core
import com.pwnall.pwnger.LISTED
import com.pwnall.pwnger.R
import com.pwnall.pwnger.Talk
import com.pwnall.pwnger.core
import com.pwnall.pwnger.failure
import com.pwnall.pwnger.give
import com.pwnall.pwnger.wav
import com.pwnall.pwnger.writeFile
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import uniffi.msgr.Address
import uniffi.msgr.Blocked
import uniffi.msgr.Content
import uniffi.msgr.Mark
import uniffi.msgr.Portrait

val core: Core @Composable get() = LocalContext.current.core

@Composable
fun Glyph(@DrawableRes icon: Int, modifier: Modifier = Modifier, spoken: String? = null, tint: Color = Color.Unspecified) =
    if (tint == Color.Unspecified) Icon(painterResource(icon), spoken, modifier)
    else Icon(painterResource(icon), spoken, modifier, tint)

/** Icon button: changes shape under the finger. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Tap(@DrawableRes icon: Int, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    IconButton(onClick, IconButtonDefaults.shapes(), modifier, enabled) { Glyph(icon, spoken = label) }

/** The main button of a screen. While work is in progress, a live waiting mark replaces the label. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Main(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) =
    Button(
        onClick = { if (!busy) onClick() },
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.heightIn(min = 56.dp),
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 32.dp, vertical = 12.dp),
    ) {
        AnimatedContent(busy, transitionSpec = {
            (fadeIn() + scaleIn(initialScale = 0.6f)).togetherWithOut()
        }, label = "busy") {
            if (it) LoadingIndicator(Modifier.size(32.dp), color = MaterialTheme.colorScheme.onPrimary)
            else Text(label)
        }
    }

private fun androidx.compose.animation.EnterTransition.togetherWithOut() =
    androidx.compose.animation.ContentTransform(this, fadeOut() + scaleOut(targetScale = 0.6f))

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Second(label: String, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, enabled: Boolean = true, onClick: () -> Unit) =
    FilledTonalButton(onClick, ButtonDefaults.shapes(), modifier.heightIn(min = 48.dp), enabled) {
        icon?.let { Glyph(it, Modifier.padding(end = 8.dp).size(20.dp)) }
        Text(label)
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Quiet(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    TextButton(onClick, ButtonDefaults.shapes(), modifier.heightIn(min = 48.dp)) { Text(label) }

/** Colours and shapes of contacts: a person is recognized by the patch before the name is read. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val faces
    get() = listOf(
        MaterialShapes.Cookie6Sided, MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf,
        MaterialShapes.Cookie4Sided, MaterialShapes.Sunny, MaterialShapes.Pentagon, MaterialShapes.Cookie7Sided,
    )

private val tones = listOf(
    Color(0xFFBFEBDD) to Color(0xFF05302B),
    Color(0xFFFFD3BD) to Color(0xFF3B1200),
    Color(0xFFFFE08A) to Color(0xFF261B00),
    Color(0xFFCFE0FF) to Color(0xFF0B1F47),
    Color(0xFFF7CFE0) to Color(0xFF3D0A22),
    Color(0xFFD9EBA8) to Color(0xFF1D2900),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Face(talk: Talk, size: Dp, modifier: Modifier = Modifier) {
    val online = (talk as? Talk.Person)?.contact?.online == true
    // The contact appeared: their mark turns around once.
    val turn = remember { Animatable(if (online) 360f else 0f) }
    LaunchedEffect(online) { turn.animateTo(if (online) 360f else 0f, spring(0.6f, 40f)) }
    Box(modifier.size(size).clearAndSetSemantics {}, Alignment.Center) {
        Patch(talk.id, (talk as? Talk.Person)?.contact?.photo, { turn.value }) { ink ->
            when (talk) {
                is Talk.Person -> Initial(talk.name, ink, size)
                is Talk.Crowd -> Glyph(R.drawable.ic_group, Modifier.size(size * 0.46f), tint = ink)
                is Talk.Feed -> Glyph(R.drawable.ic_campaign, Modifier.size(size * 0.46f), tint = ink)
            }
        }
        val dot = MaterialTheme.colorScheme.surface
        this@Box.run {
            androidx.compose.animation.AnimatedVisibility(
                online, Modifier.align(Alignment.BottomEnd), scaleIn(spring(0.45f, 300f)), scaleOut(),
            ) { Box(Modifier.size(size / 3.6f).background(dot, CircleShape).padding(size / 26).background(Color(0xFF22B07D), CircleShape)) }
        }
    }
}

/** Somebody who may be in no chat with us. */
@Composable
fun Face(who: Blocked, size: Dp) = Box(Modifier.size(size).clearAndSetSemantics {}, Alignment.Center) {
    Patch(who.peer.first().toLong() and 0xff, who.photo, { 0f }) { ink -> Initial(who.name, ink, size) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Patch(id: Long, photo: Portrait?, turn: () -> Float, sign: @Composable (Color) -> Unit) {
    val (back, ink) = tones[(id % tones.size).toInt()]
    val shape = faces[(id % faces.size).toInt()].toShape()
    val seen = photo?.let { picture(it.blob, LISTED)?.getOrNull() }
    Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = turn() }.clip(shape).background(back))
    // Until it is read, the letter stands in for it.
    if (seen != null) Image(seen, null, Modifier.fillMaxSize().clip(shape), contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
    else sign(ink)
}

@Composable
private fun Initial(name: String, ink: Color, size: Dp) {
    val style = MaterialTheme.typography.titleLarge
    Text(initial(name), color = ink, style = style.copy(fontSize = style.fontSize * (size / 52.dp)))
}

/** The whole first letter of a name, even if it is an emoji. */
fun initial(name: String): String {
    val text = name.trim()
    if (text.isEmpty()) return "?"
    val cut = java.text.BreakIterator.getCharacterInstance().apply { setText(text) }
    return text.substring(0, cut.next()).uppercase()
}

/** A screen with a large title that shrinks on scroll. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Sheet(title: String, about: String? = null, above: @Composable (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val core = core
    val dense = LocalDensity.current
    // The bar has room for one line: a second one or a large system font would lie on the text below.
    var tall by remember(title, dense, LocalWindowInfo.current.containerSize.width) { mutableStateOf(0.dp) }
    Scaffold(
        Modifier.nestedScroll(bar.nestedScrollConnection),
        topBar = {
            Column {
                above?.let { Box(Modifier.statusBarsPadding()) { it() } }
                LargeFlexibleTopAppBar(
                    windowInsets = if (above == null) TopAppBarDefaults.windowInsets else WindowInsets(0),
                    title = {
                        Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, onTextLayout = {
                            tall = maxOf(tall, with(dense) { it.size.height.toDp() })
                        })
                    },
                    expandedHeight = maxOf(
                        TopAppBarDefaults.LargeFlexibleAppBarWithoutSubtitleExpandedHeight,
                        TopAppBarDefaults.LargeAppBarCollapsedHeight + tall + 12.dp,
                    ),
                    navigationIcon = { Tap(R.drawable.ic_arrow_back, stringResource(R.string.back), onClick = core::back) },
                    scrollBehavior = bar,
                )
            }
        },
    ) { room ->
        Column(
            Modifier.fillMaxSize().padding(room).imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).widthIn(max = 640.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            about?.let { Note(it) }
            content()
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

/** Whether a screen reader leads through the page: nothing turns by itself then. It may be switched on at any moment. */
@Composable
fun aloud(): Boolean {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    return produceState(manager.isTouchExplorationEnabled) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { value = it }
        manager.addTouchExplorationStateChangeListener(listener)
        awaitDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }.value
}

/** On its side the phone has the buttons of the system or the camera hole to the left and right. Pages of [Sheet] keep clear of them already. */
@Composable
fun Modifier.sides() = windowInsetsPadding(ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal))

@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, modifier.fillMaxWidth().padding(horizontal = 4.dp), color, style = MaterialTheme.typography.bodyMedium)

/** What is wrong with what was typed. In a dialog itself: a notice of the page would be under it. */
@Composable
fun Wrong(text: String) {
    // It does not fade: a dialog would be laid out anew with every frame of it.
    if (text.isNotEmpty()) Note(text, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, MaterialTheme.colorScheme.error)
}

/** A warning that cannot be passed by. */
@Composable
fun Warning(text: String?, modifier: Modifier = Modifier) = AnimatedVisibility(
    text != null, modifier, fadeIn() + expandVertically(), fadeOut() + shrinkVertically(),
) {
    // While the bar is leaving, it keeps the old words.
    var last by remember { mutableStateOf(text.orEmpty()) }
    if (text != null) last = text
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.tertiaryContainer) {
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Glyph(R.drawable.ic_warning)
            Text(last, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Rows as one card: outer corners are round, inner ones barely. */
@Composable
fun Cards(title: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.animateContentSize()) {
    title?.let {
        Text(
            it,
            Modifier.padding(start = 12.dp, bottom = 8.dp).semantics { heading() },
            MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleSmall,
        )
    }
    Column(Modifier.clip(MaterialTheme.shapes.extraLarge), Arrangement.spacedBy(3.dp), content = content)
}

/** Corners of a row that rounds more under the finger. */
@Composable
fun pressable(touch: MutableInteractionSource, rest: Dp = 6.dp): Shape {
    val pressed by touch.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 28.dp else rest, spring(0.6f, 500f), label = "corner")
    return RoundedCornerShape(corner)
}

@Composable
fun Line(
    title: String,
    about: String = "",
    @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
    face: @Composable (() -> Unit)? = null,
    end: @Composable RowScope.() -> Unit = {},
) {
    val touch = remember { MutableInteractionSource() }
    val press = if (onClick == null) Modifier else Modifier.clickable(touch, androidx.compose.material3.ripple(), onClick = onClick)
    Row(
        Modifier.fillMaxWidth().clip(pressable(touch)).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .then(press).heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        face?.invoke()
        icon?.let { Glyph(it, tint = tint) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (about.isNotEmpty()) {
                Text(about, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        end()
    }
}

/** A switch: the whole row is pressed, a screen reader reads it as a whole. */
@Composable
fun Toggle(
    title: String, on: Boolean, about: String = "", @DrawableRes icon: Int? = null, enabled: Boolean = true, more: @Composable () -> Unit = {}, change: (Boolean) -> Unit,
) = Box(Modifier.toggleable(on, enabled, Role.Switch, onValueChange = change)) {
    Line(title, about, icon) {
        more()
        Switch(on, null, thumbContent = {
            AnimatedContent(on, label = "thumb") { Glyph(if (it) R.drawable.ic_check else R.drawable.ic_close, Modifier.size(16.dp)) }
        })
    }
}

/** One choice out of several: the line shows the chosen one, a tap opens the rest. */
@Composable
fun <T> Choose(title: String, choices: List<Pair<T, String>>, now: T, @DrawableRes icon: Int? = null, change: (T) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, spring(0.6f, 400f), label = "arrow")
    Box(Modifier.semantics(mergeDescendants = true) { role = Role.DropdownList }) {
        Line(title, choices.find { it.first == now }?.second.orEmpty(), icon, { open = true }) {
            Glyph(R.drawable.ic_keyboard_arrow_down, Modifier.graphicsLayer { rotationZ = turn })
        }
    }
    Box(Modifier.align(Alignment.BottomEnd)) {
        DropdownMenu(open && !core.hidden, { open = false }, shape = MaterialTheme.shapes.large) {
            for ((value, label) in choices) {
                DropdownMenuItem(
                    { Text(label) }, { open = false; change(value) }, Modifier.semantics { selected = value == now },
                    trailingIcon = { if (value == now) Glyph(R.drawable.ic_check, Modifier.size(20.dp)) },
                )
            }
        }
    }
}

fun named(profile: Int) = "Profile$profile"

/** Of more than [most] characters nothing is taken but what does not fit of the words just typed or pasted. */
@Composable
fun Field(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    lines: Int = 1,
    action: ImeAction = ImeAction.Default,
    capital: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    type: KeyboardType = KeyboardType.Text,
    wraps: Boolean = false,
    below: String? = null,
    most: Int = Int.MAX_VALUE,
    enabled: Boolean = true,
    end: @Composable (() -> Unit)? = null,
    change: (String) -> Unit,
) {
    Unfilled()
    // The place of the cursor is ours too: by itself it would go on over the words that were not taken.
    var now by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    // Changed by somebody else: the cursor goes to the end, unless one character has only taken the place of another.
    val shown = if (now.text == value) now else TextFieldValue(value, if (now.text.length == value.length) now.selection else TextRange(value.length))
    SideEffect { now = shown }
    OutlinedTextField(
        shown,
        { typed ->
            val before = now.text
            now = typed.within(most, now)
            if (now.text != before) change(now.text)
        },
        modifier.fillMaxWidth(),
        enabled,
        label = { Text(label) },
        trailingIcon = end,
        supportingText = below?.let { { Text(it) } },
        singleLine = lines == 1 && !wraps,
        minLines = lines,
        maxLines = if (wraps) 4 else maxOf(lines, 1) * 2,
        shape = MaterialTheme.shapes.large,
        keyboardOptions = KeyboardOptions(capital, autoCorrectEnabled = capital == KeyboardCapitalization.Sentences, keyboardType = type, imeAction = action),
    )
}

/** What does not fit into [most] characters is taken from the end of the new words, not from the [old] ones after them. */
internal fun TextFieldValue.within(most: Int, old: TextFieldValue): TextFieldValue {
    val (now, was) = text.codePoints().toArray() to old.text.codePoints().toArray()
    val extra = now.size - most
    if (extra <= 0) return this
    // What was selected has been replaced, though it may end like the new words.
    // Behind the cursor nothing is new either: a service for the blind may replace the whole text at once.
    val after = minOf(most, old.text.codePointCount(old.selection.max, old.text.length), text.codePointCount(selection.max, text.length))
    var tail = 0
    while (tail < after && now[now.lastIndex - tail] == was[was.lastIndex - tail]) tail++
    val from = now.size - tail
    val head = String(now, 0, from - extra)
    return TextFieldValue(head + String(now, from, tail), TextRange(head.length))
}

/**
 * Password field: the keyboard does not remember it, and the system does not save it with the screen. While [busy] it takes
 * nothing: what is typed after the press would be lost with the page. It is not switched off, or the keyboard would go.
 */
@Composable
fun Secret(text: TextFieldState, label: String, modifier: Modifier = Modifier, busy: Boolean = false, done: (() -> Unit)? = null) {
    var shown by remember { mutableStateOf(false) }
    val still by rememberUpdatedState(busy)
    Unfilled()
    // Compose hides the password only on the screen and hands it to every accessibility service as it is.
    val dots = Modifier.semantics {
        val seen = AnnotatedString(if (shown) text.string else "•".repeat(text.text.length))
        editableText = seen
        inputText = seen
    }
    OutlinedSecureTextField(
        text, modifier.then(dots).fillMaxWidth(),
        label = { Text(label) },
        inputTransformation = remember { InputTransformation { if (still) revertAllChanges() } },
        shape = MaterialTheme.shapes.large,
        textObfuscationMode = if (shown) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = if (done == null) ImeAction.Next else ImeAction.Done,
        ),
        onKeyboardAction = done?.let { KeyboardActionHandler { _ -> it() } },
        trailingIcon = {
            val spoken = stringResource(if (shown) R.string.hide_password else R.string.show_password)
            Tap(if (shown) R.drawable.ic_visibility_off else R.drawable.ic_visibility, spoken) { shown = !shown }
        },
    )
}

/**
 * A password that is not saved: `rememberTextFieldState` would hand it to the system. Nor is it kept for whoever lifts the
 * curtain. The [own] one of the account does not wait for whoever comes back either, whatever the lock is set to.
 */
@Composable
fun secret(own: Boolean = false): TextFieldState {
    val text = remember { TextFieldState() }
    if (own) LifecycleStartEffect(Unit) { onStopOrDispose { text.clearText() } }
    val covered = core.hidden
    LaunchedEffect(covered) { if (covered) text.clearText() }
    return text
}

val TextFieldState.string get() = text.toString()

/** A slider whose value lives outside of it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Dial(value: Float, change: (Float) -> Unit, modifier: Modifier = Modifier, range: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0) {
    val state = remember(range, steps) { SliderState(value, steps, range) }
    state.value = value
    Slider(state, change, modifier)
}

/** A question before what cannot be undone. */
@Composable
fun Sure(title: String, text: String, yes: String, close: () -> Unit, worse: Pair<String, () -> Unit>? = null, then: () -> Unit) {
    // A window of its own would come over the curtain.
    if (core.hidden) return
    val red = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
    AlertDialog(
        onDismissRequest = close,
        confirmButton = {
            // Red is what cannot be undone.
            if (worse == null) TextButton({ close(); then() }, colors = red) { Text(yes) } else TextButton({ close(); then() }) { Text(yes) }
        },
        dismissButton = {
            TextButton(close) { Text(stringResource(R.string.cancel)) }
            if (worse != null) TextButton({ close(); worse.second() }, colors = red) { Text(worse.first) }
        },
        icon = { Glyph(R.drawable.ic_warning) },
        title = { Text(title, textAlign = TextAlign.Center) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
    )
}

/** A screen with a secret: no screenshots, no thumbnail in the recent apps list. */
@Composable
fun Private() {
    val screen = LocalActivity.current ?: return
    DisposableEffect(screen) {
        secrets++
        screen.shield()
        onDispose {
            secrets--
            screen.shield()
        }
    }
}

/** While one screen with a secret replaces another there are two: the leaving one must not remove the new one's protection. */
private var secrets = 0

/** Neither screenshots nor recordings while the settings or the page forbid them. */
fun Activity.shield(leaving: Boolean = false) {
    val flag = WindowManager.LayoutParams.FLAG_SECURE
    // Before Android 13 only this hides the picture in the list of recent programs.
    val on = secrets > 0 || core.settings.noShots || leaving && Build.VERSION.SDK_INT < 33
    if (on) window.addFlags(flag) else window.clearFlags(flag)
}

/** For the window this is in: a dialog is a window of its own. */
@Composable
fun Unfilled() {
    val view = LocalView.current
    SideEffect { view.rootView.unfilled() }
}

/** What is typed here and what stands on the screen is not for the autofill service. */
fun View.unfilled() {
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
}

/** An action that a second tap in a row does not repeat. */
class Work(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set

    fun run(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                work()
            } finally {
                busy = false
            }
        }
    }
}

/**
 * A question to another program or to the system, see [com.pwnall.pwnger.Core.errand]. Every one of them goes through this.
 * It is over before the answer is handled: that may open the next question, and it is an errand of its own.
 */
@Composable
fun <I, O> rememberErrand(
    contract: ActivityResultContract<I, O>,
    // Such a question lies over our window and does not hide it: whoever leaves from under it, leaves.
    over: Boolean = contract is ActivityResultContracts.RequestPermission || contract is ActivityResultContracts.RequestMultiplePermissions,
    then: (O) -> Unit,
): Errand<I> {
    val core = core
    val context = LocalContext.current
    val none by rememberUpdatedState(stringResource(R.string.no_screen))
    val launcher = rememberLauncherForActivityResult(contract) {
        core.home()
        then(it)
    }
    return remember(launcher) {
        Errand { input ->
            // Our own camera is not another app: leaving from there is leaving.
            if (!over && (input as? Intent)?.component?.packageName != context.packageName) core.errand()
            try {
                launcher.launch(input)
            } catch (e: RuntimeException) {
                // Nobody has gone anywhere: the next absence is a real one.
                core.home()
                // A phone without a program that chooses files, for one.
                if (e !is ActivityNotFoundException) throw e
                core.say(none)
            }
        }
    }
}

fun interface Errand<I> {
    fun launch(input: I)
}

@Composable
fun rememberWork(): Work {
    val scope = rememberCoroutineScope()
    return remember { Work(scope) }
}

/** The app holds the connection itself: without this permission the phone's sleep breaks it. */
val Context.awake get() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

@SuppressLint("BatteryLife")
fun Context.stayAwake() = show(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri()))

/** The firmware may lack a system settings screen. */
fun Context.show(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    core.say(getString(if (intent.action == Intent.ACTION_VIEW) R.string.no_browser else R.string.no_screen))
    false
}

/**
 * The system does not show what was copied in its pop-up preview, and locking erases it.
 * It has to be `AndroidClipboard`: input fields reject any other wrapper and crash the app on a long press.
 */
// Compose offers no public name for this interface, and text fields accept nothing else.
@SuppressLint("VisibleForTests")
class Guarded(private val real: AndroidClipboard, private val core: Core) : AndroidClipboard by real {
    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        clipEntry?.clipData?.description?.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        real.setClipEntry(clipEntry)
        core.copied = clipEntry?.clipData?.getItemAt(0)?.text
    }
}

/** A search field instead of the title. The [keyboard] comes at once where one opens it to search. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeekBar(text: TextFieldState, close: () -> Unit, keyboard: Boolean = true, actions: @Composable RowScope.() -> Unit = {}) {
    val hint = stringResource(R.string.search)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (keyboard) focus.requestFocus() }
    TopAppBar(
        navigationIcon = { Tap(R.drawable.ic_arrow_back, stringResource(R.string.close), onClick = close) },
        title = {
            BasicTextField(
                text,
                Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = hint },
                textStyle = MaterialTheme.typography.titleMedium.copy(MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                lineLimits = TextFieldLineLimits.SingleLine,
                decorator = { inner ->
                    if (text.text.isEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
                    inner()
                },
            )
        },
        actions = {
            if (text.text.isNotEmpty()) Tap(R.drawable.ic_close, stringResource(R.string.clear)) { text.clearText() }
            actions()
        },
    )
}

/** What was found is highlighted in the text, and emphasis and links are seen. */
@Composable
fun marked(text: String, words: String, marks: List<Mark> = emptyList(), links: List<Address> = emptyList()): AnnotatedString {
    val link = SpanStyle(MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
    val style = SpanStyle(MaterialTheme.colorScheme.onTertiaryContainer, background = MaterialTheme.colorScheme.tertiaryContainer)
    return remember(text, words, style, marks, links, link) {
        buildAnnotatedString {
            append(text)
            // The emphasis goes on top: a link that is struck through stays so.
            for (l in links) addStyle(link, l.start, l.end)
            for (m in marks) addStyle(m.style, m.start, m.end)
            var at = if (words.isBlank()) -1 else text.indexOf(words, ignoreCase = true)
            while (at >= 0) {
                addStyle(style, at, at + words.length)
                at = text.indexOf(words, at + words.length, ignoreCase = true)
            }
        }
    }
}

/** Puts an attachment where the person points. It is no longer encrypted there, and that is what it says. */
@Composable
fun saver(): (Content) -> Unit {
    val core = core
    val context = LocalContext.current
    val words = LocalResources.current
    // While the person picks a place, the system may recreate the screen.
    var blob by rememberSaveable { mutableLongStateOf(0) }
    var sound by rememberSaveable { mutableStateOf(false) }
    val place = rememberErrand(Place) { uri ->
        // Taken now: another attachment may be chosen while this one is being written.
        val (from, voice) = blob to sound
        if (uri != null) core.answer {
            words.getString(
                try {
                    writeFile(context.contentResolver, uri) { to -> if (voice) to.write(wav(it.voice(from))) else it.give(from, to) }
                    R.string.saved_open
                } catch (e: IOException) {
                    failure(e)
                },
            )
        }
    }
    return { what ->
        val name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        sound = what is Content.Voice
        val (file, type) = when (what) {
            is Content.Photo -> "$name.jpg".also { blob = what.blob } to "image/jpeg"
            is Content.Voice -> "$name.wav".also { blob = what.blob } to "audio/x-wav"
            is Content.Video -> "$name.mp4".also { blob = what.blob } to "video/mp4"
            is Content.Circle -> "$name.mp4".also { blob = what.blob } to "video/mp4"
            // A type of its own would let the system put another ending to the name.
            is Content.File -> what.name.also { blob = what.blob } to "application/octet-stream"
            else -> null to ""
        }
        if (file != null) place.launch(file to type)
    }
}

/** Where to save: a name and a type. */
private object Place : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>) =
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(input.second).putExtra(Intent.EXTRA_TITLE, input.first)

    override fun parseResult(resultCode: Int, intent: Intent?) = intent?.data?.takeIf { resultCode == Activity.RESULT_OK }
}

/** The attachment is here: it can be opened and saved. */
val Content.savable
    get() = when (this) {
        is Content.Photo -> ready
        is Content.Voice -> ready
        is Content.Video -> ready
        is Content.Circle -> ready
        is Content.File -> ready
        is Content.Place -> ready
        else -> false
    }

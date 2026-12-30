package com.pwnall.pwnger.ui

import android.content.Intent
import android.graphics.Bitmap
import android.view.accessibility.AccessibilityManager
import androidx.annotation.RawRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.net.toUri
import androidx.graphics.shapes.Morph
import com.pwnall.pwnger.Me
import com.pwnall.pwnger.R
import com.pwnall.pwnger.foreign
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.msgr.longestAbout
import uniffi.msgr.longestName

/** The pages before the password; it is the next one. */
const val PASSWORD_STEP = 3
const val PROFILE_STEP = 2
private const val STEPS = 4

/** How far the first start has come. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Steps(done: Float, back: (() -> Unit)? = null) = Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (back == null) 20.dp else 4.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
    val said = stringResource(R.string.step_of, kotlin.math.ceil(done).toInt(), STEPS)
    val way by animateFloatAsState(done / STEPS, MaterialTheme.motionScheme.slowSpatialSpec(), label = "steps")
    if (back != null) Tap(R.drawable.ic_arrow_back, stringResource(R.string.back), onClick = back)
    // The wave stands still: nothing here is going on by itself.
    LinearWavyProgressIndicator({ way.coerceIn(0f, 1f) }, Modifier.weight(1f).clearAndSetSemantics { contentDescription = said }, waveSpeed = 0.dp)
}

/** Things come up one after another, and none of them waits for the one before it to settle. */
@Composable
private fun Modifier.arrives(order: Int): Modifier {
    val here = remember { Animatable(0f) }
    LaunchedEffect(Unit) { here.animateTo(1f, tween(520, order * 90, CubicBezierEasing(0.2f, 1.25f, 0.35f, 1f))) }
    return graphicsLayer {
        alpha = here.value.coerceIn(0f, 1f)
        translationY = (1 - here.value) * 32.dp.toPx()
    }
}

/** One page: what it says in the middle or above it, and the buttons always in sight, unless there is no room for both. */
@Composable
private fun Leaf(buttons: @Composable ColumnScope.() -> Unit, room: Arrangement.Vertical, modifier: Modifier = Modifier, film: ScrollState? = null, content: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // On its side, or with big letters: then the buttons go along with the rest. Only the modifiers differ, so a field keeps
    // the keyboard that has made the page low.
    val low = maxHeight < 400.dp * LocalDensity.current.fontScale
    val whole = rememberScrollState()
    // The keyboard makes a page low too: it stays where it was.
    val scroll = film ?: whole
    // What had been scrolled inside before the phone was turned would hold the film away from its place.
    LaunchedEffect(low) { if (low) film?.scrollTo(0) }
    Column(if (low) Modifier.fillMaxSize().verticalScroll(whole) else Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column((if (low) modifier else modifier.weight(1f)).widthIn(max = 480.dp).fillMaxWidth().then(if (low) Modifier else Modifier.verticalScroll(scroll)).padding(horizontal = 24.dp, vertical = 8.dp), room, Alignment.CenterHorizontally, content)
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally, buttons)
    }
}

@Composable
private fun Headline(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineLarge)

/** The pages of the first start before the password. */
@Composable
fun Welcome(me: Me, step: Int, restore: () -> Unit) = when (step) {
    0 -> Hello({ me.step = 1 }, restore)
    1 -> Truth { me.step = PROFILE_STEP }
    else -> Introduce(me) { me.step = PASSWORD_STEP }
}

@Composable
private fun Hello(next: () -> Unit, restore: () -> Unit) = Leaf({
    Main(stringResource(R.string.go_on), Modifier.fillMaxWidth().arrives(5), onClick = next)
    Quiet(stringResource(R.string.have_words), Modifier.arrives(6), restore)
}, Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
    val turn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { turn.animateTo(1f, spring(0.55f, 45f)) }
    Box {
        Emblem(Mood.Resting, Modifier.size(208.dp).fliesThroughGate().graphicsLayer {
            rotationZ = (1 - turn.value) * -160
            turn.value.let { scaleX = it; scaleY = it }
        })
        Surface(Modifier.align(Alignment.TopEnd).padding(top = 12.dp).arrives(4), CircleShape, MaterialTheme.colorScheme.primary) {
            Text(stringResource(R.string.beta), Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
    Spacer(Modifier.size(4.dp))
    Text(stringResource(R.string.app_name), Modifier.arrives(2), MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.slogan), Modifier.arrives(3).semantics { heading() }, textAlign = TextAlign.Center, style = MaterialTheme.typography.displaySmall)
    Text(stringResource(R.string.create_about), Modifier.arrives(4), MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
}

/** What a person gets here, and what they will miss. */
private enum class Fact(val title: Int, val about: Int, val scene: Scene, val good: Boolean = true) {
    Ads(R.string.no_ads, R.string.no_ads_about, noAds),
    Eyes(R.string.no_eyes, R.string.no_eyes_about, noEyes),
    Forms(R.string.no_forms, R.string.no_forms_about, noForms),
    Centre(R.string.no_centre, R.string.no_centre_about, noCentre),
    Strong(R.string.strong, R.string.strong_about, strong),
    Slow(R.string.slow, R.string.slow_about, slow, false),
    Hungry(R.string.battery_cost, R.string.battery_cost_about, hungry, false),
    Heavy(R.string.data_cost, R.string.data_cost_about, heavy, false),
    Few(R.string.few, R.string.few_about, few, false),
}

@Composable
private fun Truth(next: () -> Unit) {
    var at by remember { mutableIntStateOf(0) }
    // Whoever has touched the page looks at it at their own pace.
    var alone by remember { mutableStateOf(true) }
    var paper by remember { mutableStateOf<Paper?>(null) }
    val context = LocalContext.current
    val aloud = remember { context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled }
    val film = remember { Animatable(0f) }
    val scroll = rememberScrollState()
    var top by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(at) {
        film.snapTo(0f)
        film.animateTo(1f, tween(2_600, easing = LinearEasing))
        val still = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f
        if (still || aloud) return@LaunchedEffect
        delay(1_400.milliseconds)
        if (alone && at < Fact.entries.lastIndex) at++
    }
    Leaf({
        Text(stringResource(R.string.agree), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
        Papers {
            alone = false
            paper = it
        }
        Main(stringResource(R.string.accept_and_go), Modifier.fillMaxWidth(), onClick = next)
    }, Arrangement.spacedBy(12.dp), Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(false, PointerEventPass.Initial)
            alone = false
        }
    }, scroll) {
        Headline(stringResource(R.string.expect), Modifier.arrives(0))
        // On a small phone the list matters more than the film.
        val tall = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        // The list goes under the film, or its end would be told without it. A touch does not go through to what is there.
        Box(
            Modifier.zIndex(1f).onPlaced { top = it.positionInParent().y }.graphicsLayer { translationY = (scroll.value - top - 8.dp.toPx()).coerceAtLeast(0f) }
                .pointerInput(Unit) {}.fillMaxWidth().background(MaterialTheme.colorScheme.surface),
            Alignment.Center,
        ) { Screen(at, { film.value }, Modifier.size((tall * 0.17f).coerceIn(96.dp, 188.dp)).arrives(1)) }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            for (fact in Fact.entries) {
                Told(fact, fact.ordinal == at, aloud, Modifier.arrives(2 + fact.ordinal)) { at = fact.ordinal }
            }
        }
    }
    paper?.let { Reading(it) { paper = null } }
}

@Composable
private fun Told(fact: Fact, now: Boolean, open: Boolean, modifier: Modifier, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val place = remember { BringIntoViewRequester() }
    var tall by remember { mutableIntStateOf(0) }
    // Again as it unfolds: its end must not stay behind the edge.
    LaunchedEffect(now, tall) { if (now) place.bringIntoView() }
    val back by animateColorAsState(if (!now) colors.surfaceContainerLow else if (fact.good) colors.primaryContainer else colors.tertiaryContainer, label = "fact")
    Surface(choose, modifier.bringIntoViewRequester(place).onSizeChanged { tall = it.height }.fillMaxWidth().semantics { selected = now }, shape = MaterialTheme.shapes.medium, color = back) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp)) {
            Glyph(if (fact.good) R.drawable.ic_check else R.drawable.ic_warning, Modifier.size(20.dp), tint = if (fact.good) colors.primary else colors.tertiary)
            Column {
                Text(stringResource(fact.title), style = MaterialTheme.typography.titleSmall)
                AnimatedVisibility(now || open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Text(stringResource(fact.about), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val screens = listOf(
    MaterialShapes.Cookie9Sided, MaterialShapes.Cookie6Sided, MaterialShapes.Cookie12Sided, MaterialShapes.Clover4Leaf,
    MaterialShapes.Cookie7Sided, MaterialShapes.Cookie4Sided, MaterialShapes.Cookie9Sided, MaterialShapes.Cookie6Sided, MaterialShapes.Sunny,
).map { it.normalized() }

/** Where the films are shown: with every new one the screen itself takes another shape. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Screen(at: Int, film: () -> Float, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    var before by remember { mutableIntStateOf(at) }
    val turned = remember { Animatable(1f) }
    val shape = remember(before, at) { Morph(screens[before], screens[at]) }
    LaunchedEffect(at) {
        turned.snapTo(0f)
        turned.animateTo(1f, spring(0.6f, 120f))
        before = at
    }
    val fact = Fact.entries[at]
    val back by animateColorAsState(if (fact.good) colors.primaryContainer else colors.tertiaryContainer, label = "screen")
    val path = remember { Path() }
    Canvas(modifier) {
        shape.toPath(turned.value.coerceIn(0f, 1f), path)
        scale(size.width, size.height, Offset.Zero) { drawPath(path, back) }
        inset(size.minDimension * 0.21f) { play(fact.scene, film(), colors) }
    }
}

/** A name, a photo and a line about oneself. Each of them may be left out. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Introduce(me: Me, next: () -> Unit) {
    val core = core
    val damaged = stringResource(R.string.damaged)
    // It may take long from a cloud: going on meanwhile would lose the photo without a word, and choosing another could end
    // with the first of them.
    val work = rememberWork()
    val pick = photoPicker { read ->
        work.run {
            val photo: Bitmap? = withContext(Dispatchers.IO) {
                try {
                    foreign(read)
                } catch (_: IOException) {
                    null
                }
            }
            if (photo == null) core.say(damaged) else withContext(Dispatchers.Default) { me.picture(photo) }
        }
    }
    Leaf({ Main(stringResource(R.string.make_profile), Modifier.fillMaxWidth(), busy = work.busy, onClick = next) }, Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Headline(stringResource(R.string.about_you), Modifier.arrives(0))
        Box(Modifier.arrives(1)) {
            val label = stringResource(R.string.choose_photo)
            AnimatedContent(me.photo, Modifier.clickable(null, null, !work.busy, label, onClick = pick), transitionSpec = {
                (scaleIn(spring(0.5f, 260f), 0.6f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.8f) + fadeOut())
            }, label = "photo") { photo ->
                val round = if (photo == null) MaterialShapes.Cookie9Sided.toShape() else CircleShape
                Box(Modifier.size(144.dp).clip(round).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
                    if (photo != null) Image(remember(photo) { photo.asImageBitmap() }, stringResource(R.string.photo), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Glyph(R.drawable.ic_photo_camera, Modifier.size(48.dp), label, MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            this@Leaf.AnimatedVisibility(me.photo != null, Modifier.align(Alignment.TopEnd).offset(12.dp, (-4).dp), enter = scaleIn(), exit = scaleOut()) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Tap(R.drawable.ic_close, stringResource(R.string.remove_photo), enabled = !work.busy) { me.picture(null) }
                }
            }
        }
        Limited(me.name, stringResource(R.string.your_name), remember { longestName() }, Modifier.arrives(2)) { me.name = it }
        Limited(me.about, stringResource(R.string.about_yourself), remember { longestAbout() }, Modifier.arrives(3), true) { me.about = it }
        Note(stringResource(R.string.me_about), Modifier.arrives(4))
    }
}

/** A line of so many characters at most, and how many of them are left. */
@Composable
fun Limited(value: String, label: String, most: Int, modifier: Modifier = Modifier, wraps: Boolean = false, change: (String) -> Unit) {
    val left = most - value.codePointCount(0, value.length)
    // The keyboard leaves little room: the count must stay in sight too, not only the place where one writes.
    val place = remember { BringIntoViewRequester() }
    var here by remember { mutableStateOf(false) }
    // It comes up after the tap, and the page grows lower with it.
    val keys = WindowInsets.ime.getBottom(LocalDensity.current)
    var before by remember { mutableIntStateOf(0) }
    LaunchedEffect(here, value) { if (here) place.bringIntoView() }
    LaunchedEffect(keys) {
        val rises = keys > before
        before = keys
        // On its way down it leaves the page where the person has moved it.
        if (here && rises) place.bringIntoView()
    }
    Field(value, label, modifier.bringIntoViewRequester(place).onFocusChanged { here = it.hasFocus }, wraps = wraps, below = stringResource(R.string.characters_left, left), most = most) {
        // The core cleans it once more; here it only has to be seen where the end is.
        change(it.replace('\n', ' '))
    }
}

/** What a person agrees to. The texts lie in the program: to read them, no page on the net is asked for. */
enum class Paper(val title: Int, @RawRes val text: Int) {
    Privacy(R.string.privacy_policy, R.raw.privacy),
    Terms(R.string.terms, R.raw.terms),
}

@Composable
fun Papers(open: (Paper) -> Unit) = FlowRow(Modifier.fillMaxWidth(), Arrangement.Center) {
    for (paper in Paper.entries) Box(Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { open(paper) }.heightIn(min = 48.dp).padding(horizontal = 8.dp), Alignment.Center) {
        Text(stringResource(paper.title), color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
fun Reading(paper: Paper, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val words = LocalResources.current
    val context = LocalContext.current
    val lines = remember(paper) { words.openRawResource(paper.text).bufferedReader().use { it.readLines() }.filter(String::isNotBlank) }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.systemBarsPadding()) {
            Tap(R.drawable.ic_close, stringResource(R.string.close), Modifier.padding(4.dp), onClick = close)
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).widthIn(max = 640.dp), Arrangement.spacedBy(10.dp)) {
                for (line in lines) {
                    val level = line.takeWhile { it == '#' }.length
                    val style = MaterialTheme.typography.run { if (level == 1) headlineMedium else if (level == 2) titleMedium else bodyLarge }
                    Text(line.drop(level).trim().linked {
                        // What is said lies under this window.
                        if (!context.show(Intent(Intent.ACTION_VIEW, it.toUri()))) close()
                    }, if (level > 0) Modifier.padding(top = 8.dp).semantics { heading() } else Modifier, style = style)
                }
            }
        }
    }
}

/** Addresses in our own texts open in a browser, letters of other people never get here. */
private fun String.linked(open: (String) -> Unit) = buildAnnotatedString {
    var from = 0
    for (found in Regex("""https://[\w./-]*\w""").findAll(this@linked)) {
        append(substring(from, found.range.first))
        withLink(LinkAnnotation.Clickable(found.value, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))) { open(found.value) }) { append(found.value) }
        from = found.range.last + 1
    }
    append(substring(from))
}

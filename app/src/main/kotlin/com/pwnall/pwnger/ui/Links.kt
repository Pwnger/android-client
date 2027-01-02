package com.pwnall.pwnger.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.Size
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.pwnall.pwnger.R
import com.pwnall.pwnger.qr
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import uniffi.msgr.isChannel

/** The code assembles in a wave from the middle. Black on white in any theme: otherwise cameras cannot read it. */
@Composable
fun Code(text: String, modifier: Modifier = Modifier) {
    val cells = remember(text) { qr(text) } ?: return
    // One wave only: a code that changes on the go must stay readable for a camera all the time.
    val wave = remember { Animatable(0f) }
    LaunchedEffect(Unit) { wave.animateTo(1f, tween(900)) }
    val spoken = stringResource(R.string.qr_code)
    Canvas(
        modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(1f).background(Color.White, RoundedCornerShape(28.dp))
            .semantics { contentDescription = spoken },
    ) {
        // The standard requires a quiet zone of four cells around.
        val count = cells.width
        val step = size.width / (count + 8)
        val middle = count / 2f
        for (y in 0 until count) for (x in 0 until count) {
            if (cells.get(x, y).toInt() != 1) continue
            val far = hypot(x - middle, y - middle) / count
            val part = ((wave.value * 1.7f - far) * 2).coerceIn(0f, 1f)
            // A slight overlap: gaps between cells hinder the camera.
            val side = step * 1.02f * part
            val at = Offset((x + 4.5f) * step - side / 2, (y + 4.5f) * step - side / 2)
            drawRoundRect(Color.Black, at, androidx.compose.ui.geometry.Size(side, side), CornerRadius(step * 0.22f * part))
        }
    }
}

/** The link, its code and the ways to pass it on. `shown` is the code if it holds more than the link itself. */
@Composable
fun Shared(link: String, shown: String = link) {
    val context = LocalContext.current
    val core = core
    val copied = stringResource(R.string.copied)
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Code(shown)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Second(stringResource(R.string.copy), icon = R.drawable.ic_content_copy) {
            scope.launch {
                clipboard.setClipEntry(ClipData.newPlainText("", link).toClipEntry())
                core.say(copied)
            }
        }
        Second(stringResource(R.string.share), icon = R.drawable.ic_share) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
            context.startActivity(Intent.createChooser(send, null))
        }
    }
}

@Composable
fun InvitePage() {
    Private()
    val core = core
    val work = remember { Work(core.scope) }
    var name by remember { mutableStateOf("") }
    Sheet(stringResource(R.string.invitation), stringResource(R.string.invite_about)) {
        when (val ready = core.invited) {
            null -> {
                Field(name, stringResource(R.string.contact_name)) { name = it }
                Note(stringResource(R.string.name_later))
                Main(stringResource(R.string.create_link), busy = work.busy) {
                    work.run {
                        val visit = core.invites
                        val made = core.ask { it.invite(name) }
                        // The person may have gone back and be inviting somebody else by now.
                        if (visit == core.invites) core.invited = made
                    }
                }
            }
            else -> {
                val code by produceState(ready.link, ready) {
                    core.visible.collectLatest { here ->
                        while (here) {
                            value = core.ask { it.liveCode(ready.contact, ready.link) } ?: ready.link
                            delay(LIVE - System.currentTimeMillis() % LIVE + 50)
                        }
                    }
                }
                Shared(ready.link, code)
                Note(stringResource(R.string.live_about))
            }
        }
    }
}

/** The mark in the code on the screen changes with this step. */
private const val LIVE = 30_000L

/** What the "Open a link" screen accepts: a mailbox and bridges do not belong here. */
private fun invites(text: String) = text.startsWith("msgr:") || isChannel(text)

private fun Context.clip(): String? {
    val board = getSystemService(ClipboardManager::class.java)
    // That it is not text we learn without the content itself: Android warns the person when it is read.
    if (board.primaryClipDescription?.hasMimeType("text/*") != true) return null
    return board.primaryClip?.getItemAt(0)?.let { it.text ?: it.uri }?.toString()?.trim()
}

/** An invitation or a channel link: from the clipboard, the camera or a picture. */
@Composable
fun OpenPage(page: Page) {
    val core = core
    val context = LocalContext.current
    val words = LocalResources.current
    val work = rememberWork()
    var link by remember { mutableStateOf((page as? Page.Follow)?.link.orEmpty()) }
    var name by remember { mutableStateOf("") }
    // A code our camera took right from a screen: it verifies both at once.
    var seen by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableIntStateOf(0) }
    fun put(text: String) {
        link = text
        typed++
    }
    val pick = codePicker({ typed }) { code, live ->
        link = code
        seen = code.takeIf { live }
    }
    if (page == Page.Open) LaunchedEffect(core.arrived) {
        core.arrived?.let {
            // The name was for another person. Typed before any link, it is for this one.
            if (link.isNotEmpty() && it != link) name = ""
            put(it)
        }
        core.arrived = null
    }
    // Android gives the clipboard only to the window in use. We do not offer people their own invitation.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) {
        if (focused && link.isEmpty()) context.clip()?.takeIf { invites(it) && it != core.copied }?.let { link = it }
    }
    Sheet(stringResource(R.string.open_link), stringResource(R.string.open_about)) {
        // No need to read a correct link: it folds into one line.
        val known = com.pwnall.pwnger.ours(link)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Second(stringResource(R.string.camera_or_gallery), icon = R.drawable.ic_qr_code_scanner, onClick = pick)
            Second(stringResource(R.string.paste), icon = R.drawable.ic_content_paste) {
                val text = context.clip()
                if (text != null && com.pwnall.pwnger.ours(text)) put(text) else core.say(words.getString(R.string.nothing_to_paste))
            }
        }
        // The field cannot become single-line on the fly: make a new one.
        key(known) { Field(link, stringResource(R.string.link), lines = if (known) 1 else 3, capital = KeyboardCapitalization.None, change = ::put) }
        val channel = isChannel(link)
        Appear(!channel) { Field(name, stringResource(R.string.contact_name)) { name = it } }
        Appear(known && !channel && name.isBlank()) { Note(stringResource(R.string.name_later)) }
        Main(stringResource(R.string.accept), enabled = link.isNotBlank(), busy = work.busy) {
            // As it is now: another link may come meanwhile.
            val (sent, veils) = link to core.veils
            val (called, live) = name to (link == seen)
            work.run {
                core.ask { s ->
                    val id = if (channel) s.follow(sent) else s.join(sent, called, live)
                    // An old link may lead to a chat that is hidden now: there is nothing to show, and that is not told.
                    listOf(id).filter { s.contacts().any { c -> c.id == id } || s.channels().any { c -> c.id == id } }
                    // Nor if it was hidden again meanwhile. Another link or a tap on a notification may have come first.
                }?.let { if (link == sent && core.pages.last() == page) core.visit(it.firstOrNull().takeIf { core.veils == veils }) }
            }
        }
    }
}

@Composable
fun NewGroupPage() {
    val core = core
    val work = rememberWork()
    var name by remember { mutableStateOf("") }
    var me by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { core.ask { it.myName() }?.let { if (me.isEmpty()) me = it } }
    Sheet(stringResource(R.string.new_group), stringResource(R.string.group_about)) {
        Field(name, stringResource(R.string.title)) { name = it }
        Field(me, stringResource(R.string.group_me)) { me = it }
        Main(stringResource(R.string.create), enabled = name.isNotBlank() && me.isNotBlank(), busy = work.busy) {
            work.run { show(core, Page.NewGroup, core.ask { it.createGroup(name, me) }) }
        }
    }
}

@Composable
fun NewChannelPage() {
    val core = core
    val work = rememberWork()
    var name by remember { mutableStateOf("") }
    val direct by produceState(true) { value = core.ask(core.lane) { it.network().direct } ?: true }
    Sheet(stringResource(R.string.new_channel), stringResource(R.string.channel_about)) {
        Warning(if (direct) null else stringResource(R.string.channel_service))
        Field(name, stringResource(R.string.title)) { name = it }
        Main(stringResource(R.string.create), enabled = name.isNotBlank(), busy = work.busy) {
            work.run { show(core, Page.NewChannel, core.ask { it.createChannel(name) }) }
        }
    }
}

/**
 * What was just created is opened with its details at once: people are invited there and the link is taken there. Not if the
 * person has left the page [from] which it was created.
 */
private fun show(core: com.pwnall.pwnger.Core, from: Page, id: Long?) {
    if (id == null || core.pages.last() != from) return
    core.visit(id)
    core.go(Page.About(id))
}

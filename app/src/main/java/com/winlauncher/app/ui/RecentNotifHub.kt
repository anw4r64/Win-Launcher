package com.winlauncher.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.winlauncher.app.core.AppItem
import com.winlauncher.app.core.AppRepository
import com.winlauncher.app.core.tr
import com.winlauncher.app.data.Background
import com.winlauncher.app.data.LauncherState
import com.winlauncher.app.service.NotifItem
import com.winlauncher.app.service.NotificationHub
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun hubAgo(ms: Long, now: Long): String {
    val min = ((now - ms) / 60_000L).coerceAtLeast(0L)
    return when {
        min < 1 -> tr("now")
        min < 60 -> tr("{0} min", min)
        min < 24 * 60 -> "${min / 60} h"
        min < 48 * 60 -> tr("yesterday")
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ms))
    }
}

/**
 * Dedicated page reached by swiping RIGHT from Start (Home):
 * combines a Windows 11-style Recent Apps grid and a full interactive Notifications hub with inline reply.
 */
@Composable
fun RecentNotifHubPage(
    state: LauncherState,
    repo: AppRepository,
    apps: List<AppItem>,
    active: Boolean,
    actions: LauncherActions,
    onBackToStart: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val hidden = state.hidden
    val recentApps = remember(state.recents, byKey, hidden) {
        state.recents.mapNotNull { byKey[it] }.filter { it.key !in hidden }.take(6)
    }
    val allItems by NotificationHub.items.collectAsState()
    val notifs = remember(allItems, context.packageName) {
        allItems.filter { it.packageName != context.packageName && !it.media }.take(40)
    }
    val hasAccess = remember(active, state.resumeSignal) { NotificationHub.isGranted(context) }
    var replyKey by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000L)
        }
    }
    LaunchedEffect(notifs, replyKey) {
        if (replyKey != null && notifs.none { it.key == replyKey }) replyKey = null
    }

    val pageBg = if (state.background == Background.Wallpaper || state.background == Background.Photo) p.bg else p.bg
    val panelShape = RoundedCornerShape(16.dp)
    val cardShape = RoundedCornerShape(11.dp)
    val panelBg = if (p.dark) Color(0xFF151A23) else Color(0xFFF3F5F8)
    val cardBg = if (p.dark) Color(0xFF1E2532) else Color.White
    val borderColor = if (p.dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)

    Box(Modifier.fillMaxSize().background(pageBg)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.topBar))
            // Header
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = (state.topSpace / 2).dp + 6.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BasicText(
                    tr("Activity"),
                    style = textStyle(28, FontWeight.Light, p.fg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (p.dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onBackToStart)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicText(tr("Start"), style = textStyle(12, FontWeight.SemiBold, p.fg))
                    Spacer(Modifier.width(4.dp))
                    Glyph(Glyphs.right, p.accent, 14.dp)
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Windows 11-style Recent Apps card
                item(key = "hub-recents") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(panelShape)
                            .background(panelBg)
                            .border(1.dp, borderColor, panelShape)
                            .padding(12.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp, start = 2.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            BasicText(tr("recent").replaceFirstChar { it.uppercase() }, style = textStyle(14, FontWeight.SemiBold, p.fg))
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (p.dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                BasicText("${recentApps.size}", style = textStyle(11, FontWeight.SemiBold, p.muted))
                            }
                        }
                        if (recentApps.isEmpty()) {
                            BasicText(tr("Nothing here yet."), style = textStyle(13, color = p.muted), modifier = Modifier.padding(vertical = 6.dp))
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                recentApps.chunked(2).forEach { pair ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        pair.forEach { app ->
                                            val icon by produceState<ImageBitmap?>(null, app.key, state.iconPack, state.customs[app.key]?.icon) {
                                                value = repo.icon(app, false, 160, state.iconPack, state.customs[app.key]?.icon)
                                            }
                                            Row(
                                                Modifier
                                                    .weight(1f)
                                                    .clip(cardShape)
                                                    .background(cardBg)
                                                    .border(1.dp, borderColor, cardShape)
                                                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                                        actions.openApp(app)
                                                    }
                                                    .padding(horizontal = 9.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    Modifier
                                                        .size(34.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(if (p.dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    icon?.let { SquareIcon(it, state.customs[app.key]?.fillsTile == true, 26.dp, true) }
                                                }
                                                Spacer(Modifier.width(9.dp))
                                                Column(Modifier.weight(1f)) {
                                                    BasicText(
                                                        state.customs[app.key]?.label ?: app.label,
                                                        style = textStyle(13, FontWeight.SemiBold, p.fg),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    BasicText(tr("recent"), style = textStyle(10, color = p.muted), maxLines = 1)
                                                }
                                            }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                // Notifications section header
                item(key = "hub-notif-header") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(tr("Notifications"), style = textStyle(15, FontWeight.SemiBold, p.fg))
                            if (notifs.isNotEmpty()) {
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(p.accent.copy(alpha = 0.2f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    BasicText("${notifs.size}", style = textStyle(11, FontWeight.SemiBold, p.accentText))
                                }
                            }
                        }
                        if (notifs.any { it.clearable }) {
                            BasicText(
                                tr("Clear all"),
                                style = textStyle(13, FontWeight.SemiBold, p.accentText),
                                modifier = Modifier
                                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                        replyKey = null
                                        NotificationHub.dismissAll()
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (!hasAccess) {
                    item(key = "hub-no-access") {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(cardShape)
                                .background(panelBg)
                                .border(1.dp, borderColor, cardShape)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BasicText(
                                tr("Win Launcher needs notification access to show your notifications here. Nothing leaves your phone."),
                                style = textStyle(13, color = p.muted)
                            )
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(p.accent)
                                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                        actions.openNotificationAccess()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                BasicText(tr("allow"), style = textStyle(13, FontWeight.SemiBold, MiniOsColors.inkOn(p.accent)))
                            }
                        }
                    }
                } else if (notifs.isEmpty()) {
                    item(key = "hub-empty-notifs") {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(cardShape)
                                .background(panelBg)
                                .border(1.dp, borderColor, cardShape)
                                .padding(16.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            BasicText(tr("No new notifications"), style = textStyle(13, color = p.muted))
                        }
                    }
                } else {
                    items(notifs, key = { it.key }) { item ->
                        HubNotifCard(
                            item = item,
                            now = now,
                            panelBg = panelBg,
                            borderColor = borderColor,
                            replying = replyKey == item.key,
                            onStartReply = { replyKey = item.key },
                            onCloseReply = { replyKey = null },
                            onOpen = { actions.openNotification(item) },
                            onDismiss = {
                                if (replyKey == item.key) replyKey = null
                                NotificationHub.dismiss(item.key)
                            }
                        )
                    }
                }

                item(key = "hub-bottom-pad") {
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                }
            }
        }
    }
}

@Composable
private fun HubNotifCard(
    item: NotifItem,
    now: Long,
    panelBg: Color,
    borderColor: Color,
    replying: Boolean,
    onStartReply: () -> Unit,
    onCloseReply: () -> Unit,
    onOpen: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val cardShape = RoundedCornerShape(12.dp)
    val appInfo = remember(item.packageName) {
        runCatching {
            val pm = context.packageManager
            val label = pm.getApplicationLabel(pm.getApplicationInfo(item.packageName, 0)).toString()
            val icon = pm.getApplicationIcon(item.packageName).toBitmap(64, 64).asImageBitmap()
            label to icon
        }.getOrNull()
    }
    var replyText by remember(item.key) { mutableStateOf("") }
    var sendFailed by remember(item.key) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(replying) {
        if (replying) {
            delay(80L)
            runCatching { focus.requestFocus() }
            keyboard?.show()
        }
    }

    fun send() {
        val clean = replyText.trim()
        if (clean.isEmpty()) return
        if (NotificationHub.reply(context, item.key, clean)) {
            replyText = ""
            sendFailed = false
            focusManager.clearFocus()
            keyboard?.hide()
            onCloseReply()
        } else {
            sendFailed = true
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(cardShape)
            .background(panelBg)
            .border(1.dp, borderColor, cardShape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (item.canReply && !replying) onStartReply() else if (!item.canReply) onOpen()
            }
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(p.accent))
        Column(Modifier.weight(1f).padding(start = 11.dp, end = 8.dp, top = 9.dp, bottom = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                appInfo?.let { (_, appIcon) ->
                    Image(appIcon, null, Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)))
                    Spacer(Modifier.width(6.dp))
                }
                BasicText(
                    listOfNotNull(appInfo?.first, hubAgo(item.postedAt, now)).joinToString(" · "),
                    style = textStyle(11, color = p.muted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (item.canReply) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .semantics { contentDescription = tr("Open") }
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen),
                        contentAlignment = Alignment.Center
                    ) { Glyph(Glyphs.open, p.muted, 13.dp) }
                }
                if (item.clearable) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .semantics { contentDescription = tr("Dismiss") }
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) { Glyph(Glyphs.close, p.muted, 12.dp) }
                }
            }
            if (item.title.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                BasicText(item.title, style = textStyle(14, FontWeight.SemiBold, p.fg), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (item.text.isNotBlank()) {
                BasicText(
                    item.text,
                    style = textStyle(13, color = p.fg.copy(alpha = 0.85f)),
                    maxLines = if (replying) 5 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.canReply && !replying) {
                Spacer(Modifier.height(4.dp))
                BasicText(
                    tr("reply"),
                    style = textStyle(12, FontWeight.SemiBold, p.accentText),
                    modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onStartReply)
                )
            }
            if (item.canReply && replying) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = replyText,
                        onValueChange = { replyText = it; sendFailed = false },
                        textStyle = textStyle(14, color = Color(0xFF111111)),
                        cursorBrush = SolidColor(p.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { send() }),
                        maxLines = 4,
                        modifier = Modifier.weight(1f).focusRequester(focus),
                        decorationBox = { inner ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White.copy(alpha = 0.94f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                if (replyText.isEmpty()) BasicText(tr("type a reply"), style = textStyle(14, color = Color(0xFF666666)))
                                inner()
                            }
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .size(36.dp)
                            .border(2.dp, p.accent, CircleShape)
                            .semantics { contentDescription = tr("Send") }
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { send() },
                        contentAlignment = Alignment.Center
                    ) { Glyph(Glyphs.send, p.accentText, 15.dp) }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier
                            .size(30.dp)
                            .semantics { contentDescription = tr("Close") }
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                onCloseReply()
                            },
                        contentAlignment = Alignment.Center
                    ) { Glyph(Glyphs.close, p.muted, 13.dp) }
                }
                if (sendFailed) {
                    Spacer(Modifier.height(4.dp))
                    BasicText(tr("Could not send"), style = textStyle(11, color = p.accentText))
                }
            }
        }
    }
}

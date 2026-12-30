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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.winlauncher.app.data.LauncherState
import com.winlauncher.app.service.LatestNote
import com.winlauncher.app.service.NotifItem
import com.winlauncher.app.service.NotificationHub
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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
 * Swipe-right Activity Hub:
 * - Hero (upper ~55–60%): iPhone-style swipeable App Switcher card carousel with live previews.
 * - Bottom: Single compact horizontal swipeable "follow up" notification row with inline reply.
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
    val density = LocalDensity.current
    val imeOpen = WindowInsets.ime.getBottom(density) > 0
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val hidden = state.hidden
    val recentApps = remember(state.recents, byKey, hidden) {
        state.recents.mapNotNull { byKey[it] }.filter { it.key !in hidden }.take(10)
    }
    val allItems by NotificationHub.items.collectAsState()
    val counts by NotificationHub.counts.collectAsState()
    val latest by NotificationHub.latest.collectAsState()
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

    val panelBg = if (p.dark) Color(0xFF151A23) else Color(0xFFF3F5F8)
    val borderColor = if (p.dark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.07f)

    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.topBar))

            // Header
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = (state.topSpace / 2).dp + 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(tr("Activity"), style = textStyle(26, FontWeight.Light, p.fg))
                    if (recentApps.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (p.dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            BasicText("${recentApps.size}", style = textStyle(11, FontWeight.SemiBold, p.muted))
                        }
                    }
                }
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

            // === HERO: iPhone-style swipeable half-screen Recent Apps deck ===
            if (!imeOpen && replyKey == null) {
                if (recentApps.isEmpty()) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 20.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(panelBg)
                            .border(1.dp, borderColor, RoundedCornerShape(24.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(tr("Nothing here yet."), style = textStyle(15, color = p.muted))
                    }
                } else {
                    val recentsPager = rememberPagerState(pageCount = { recentApps.size })
                    Column(
                        Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        HorizontalPager(
                            state = recentsPager,
                            contentPadding = PaddingValues(horizontal = 42.dp),
                            pageSpacing = 12.dp,
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) { page ->
                            val app = recentApps[page]
                            val pageOffset = ((recentsPager.currentPage - page) + recentsPager.currentPageOffsetFraction).let { abs(it).coerceIn(0f, 1f) }
                            val scale = 1f - 0.09f * pageOffset
                            val alpha = 1f - 0.30f * pageOffset
                            val unread = counts[app.packageName] ?: 0
                            val appNote = latest[app.packageName]

                            IphoneAppCard(
                                app = app,
                                label = state.customs[app.key]?.label ?: app.label,
                                unread = unread,
                                note = appNote,
                                now = now,
                                repo = repo,
                                state = state,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(vertical = 8.dp)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        this.alpha = alpha
                                    },
                                onOpen = { actions.openApp(app) },
                                onReply = if (appNote?.canReply == true && appNote.key.isNotEmpty()) {
                                    { replyKey = appNote.key }
                                } else null
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        // Compact iPhone-style page dots + position
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val dots = minOf(recentApps.size, 8)
                            val activeDot = recentsPager.currentPage.coerceIn(0, dots - 1)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                repeat(dots) { idx ->
                                    Box(
                                        Modifier
                                            .size(width = if (idx == activeDot) 16.dp else 5.dp, height = 5.dp)
                                            .clip(CircleShape)
                                            .background(if (idx == activeDot) p.accent else p.muted.copy(alpha = 0.35f))
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            BasicText("${recentsPager.currentPage + 1} / ${recentApps.size}", style = textStyle(11, FontWeight.SemiBold, p.muted))
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            // === BOTTOM: Single compact row "Follow up" swipeable notification bar ===
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp, start = 2.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(tr("Notifications"), style = textStyle(12, FontWeight.SemiBold, p.muted))
                        if (notifs.isNotEmpty()) {
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(p.accent.copy(alpha = 0.2f))
                                    .padding(horizontal = 7.dp, vertical = 1.dp)
                            ) {
                                BasicText("${notifs.size}", style = textStyle(10, FontWeight.SemiBold, p.accentText))
                            }
                        }
                    }
                    if (notifs.any { it.clearable } && replyKey == null) {
                        BasicText(
                            tr("Clear all"),
                            style = textStyle(11, FontWeight.SemiBold, p.accentText),
                            modifier = Modifier
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    replyKey = null
                                    NotificationHub.dismissAll()
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }

                if (!hasAccess) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(panelBg)
                            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        BasicText(tr("Notification access"), style = textStyle(12, color = p.muted), modifier = Modifier.weight(1f))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(p.accent)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    actions.openNotificationAccess()
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            BasicText(tr("allow"), style = textStyle(11, FontWeight.SemiBold, MiniOsColors.inkOn(p.accent)))
                        }
                    }
                } else if (notifs.isEmpty()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(panelBg)
                            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        BasicText(tr("No new notifications"), style = textStyle(12, color = p.muted))
                    }
                } else if (replyKey != null) {
                    val activeItem = notifs.firstOrNull { it.key == replyKey }
                    if (activeItem != null) {
                        CompactFollowUpBar(
                            item = activeItem,
                            now = now,
                            panelBg = panelBg,
                            borderColor = borderColor,
                            replying = true,
                            indexLabel = null,
                            onStartReply = {},
                            onCloseReply = { replyKey = null },
                            onOpen = { actions.openNotification(activeItem) },
                            onDismiss = {
                                replyKey = null
                                NotificationHub.dismiss(activeItem.key)
                            }
                        )
                    }
                } else {
                    val notifPager = rememberPagerState(pageCount = { notifs.size })
                    HorizontalPager(
                        state = notifPager,
                        pageSpacing = 8.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) { page ->
                        val item = notifs[page]
                        CompactFollowUpBar(
                            item = item,
                            now = now,
                            panelBg = panelBg,
                            borderColor = borderColor,
                            replying = false,
                            indexLabel = if (notifs.size > 1) "${page + 1}/${notifs.size}" else null,
                            onStartReply = { replyKey = item.key },
                            onCloseReply = { replyKey = null },
                            onOpen = { actions.openNotification(item) },
                            onDismiss = { NotificationHub.dismiss(item.key) }
                        )
                    }
                }
            }

            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

/** Tall iPhone-style rounded app switcher card with live notification preview & sleek depth. */
@Composable
private fun IphoneAppCard(
    app: AppItem,
    label: String,
    unread: Int,
    note: LatestNote?,
    now: Long,
    repo: AppRepository,
    state: LauncherState,
    modifier: Modifier,
    onOpen: () -> Unit,
    onReply: (() -> Unit)?
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(24.dp)
    val icon by produceState<ImageBitmap?>(null, app.key, state.iconPack, state.customs[app.key]?.icon) {
        value = repo.icon(app, false, 240, state.iconPack, state.customs[app.key]?.icon)
    }
    val topBg = if (p.dark) Color(0xFF1F2734) else Color(0xFFFFFFFF)
    val bottomBg = if (p.dark) Color(0xFF12161E) else Color(0xFFEAEFF5)
    val borderColor = if (p.dark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.08f)

    Column(
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topBg, bottomBg)))
            .border(1.dp, borderColor, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Card header: icon + name + unread badge
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (p.dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)),
                contentAlignment = Alignment.Center
            ) {
                icon?.let { SquareIcon(it, state.customs[app.key]?.fillsTile == true, 28.dp, true) }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                BasicText(label, style = textStyle(16, FontWeight.SemiBold, p.fg), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(
                    if (note != null) hubAgo(note.postedAt, now) else tr("recent"),
                    style = textStyle(11, color = p.muted),
                    maxLines = 1
                )
            }
            if (unread > 0) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(p.accent)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    BasicText(if (unread > 99) "99+" else "$unread", style = textStyle(11, FontWeight.SemiBold, MiniOsColors.inkOn(p.accent)))
                }
            }
        }

        // Card body: live message preview OR clean centered app showcase
        if (note != null && (note.title.isNotBlank() || note.text.isNotBlank())) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (p.dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f))
                    .border(1.dp, if (p.dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.05f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (note.title.isNotBlank()) {
                    BasicText(note.title, style = textStyle(15, FontWeight.SemiBold, p.fg), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (note.text.isNotBlank()) {
                    BasicText(note.text, style = textStyle(13, color = p.fg.copy(alpha = 0.85f)), maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(92.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(p.accent.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    icon?.let { SquareIcon(it, state.customs[app.key]?.fillsTile == true, 64.dp, true, radius = 16) }
                }
            }
        }

        // Bottom actions pill row
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (p.dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicText(tr("Open"), style = textStyle(13, FontWeight.SemiBold, p.fg))
            }
            if (onReply != null) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.accent)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onReply)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(tr("reply").replaceFirstChar { it.uppercase() }, style = textStyle(13, FontWeight.SemiBold, MiniOsColors.inkOn(p.accent)))
                }
            }
        }
    }
}

/** Ultra-compact 1-row follow-up notification bar with inline reply. */
@Composable
private fun CompactFollowUpBar(
    item: NotifItem,
    now: Long,
    panelBg: Color,
    borderColor: Color,
    replying: Boolean,
    indexLabel: String?,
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
            val icon = pm.getApplicationIcon(item.packageName).toBitmap(48, 48).asImageBitmap()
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
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                appInfo?.let { (_, appIcon) ->
                    Image(appIcon, null, Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)))
                    Spacer(Modifier.width(9.dp))
                }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            item.title.ifBlank { appInfo?.first.orEmpty() },
                            style = textStyle(13, FontWeight.SemiBold, p.fg),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(6.dp))
                        BasicText(hubAgo(item.postedAt, now), style = textStyle(10, color = p.muted), maxLines = 1)
                    }
                    if (item.text.isNotBlank()) {
                        BasicText(
                            item.text,
                            style = textStyle(12, color = p.muted),
                            maxLines = if (replying) 4 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!replying) {
                    if (item.canReply) {
                        Spacer(Modifier.width(6.dp))
                        BasicText(
                            tr("reply"),
                            style = textStyle(11, FontWeight.SemiBold, p.accentText),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(p.accent.copy(alpha = 0.14f))
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onStartReply)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (indexLabel != null) {
                        Spacer(Modifier.width(6.dp))
                        BasicText(indexLabel, style = textStyle(10, FontWeight.SemiBold, p.muted))
                    }
                    if (item.clearable) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .semantics { contentDescription = tr("Dismiss") }
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) { Glyph(Glyphs.close, p.muted, 11.dp) }
                    }
                }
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
                        maxLines = 3,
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
                            .size(34.dp)
                            .border(2.dp, p.accent, CircleShape)
                            .semantics { contentDescription = tr("Send") }
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { send() },
                        contentAlignment = Alignment.Center
                    ) { Glyph(Glyphs.send, p.accentText, 14.dp) }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier
                            .size(28.dp)
                            .semantics { contentDescription = tr("Close") }
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                onCloseReply()
                            },
                        contentAlignment = Alignment.Center
                    ) { Glyph(Glyphs.close, p.muted, 12.dp) }
                }
                if (sendFailed) {
                    Spacer(Modifier.height(4.dp))
                    BasicText(tr("Could not send"), style = textStyle(11, color = p.accentText))
                }
            }
        }
    }
}

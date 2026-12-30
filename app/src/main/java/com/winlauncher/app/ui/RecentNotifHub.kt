package com.winlauncher.app.ui

import android.app.ActivityManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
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
import com.winlauncher.app.core.AppShortcut
import com.winlauncher.app.core.LiveInfo
import com.winlauncher.app.core.StorageBreakdown
import com.winlauncher.app.core.tr
import com.winlauncher.app.data.LauncherState
import com.winlauncher.app.service.NotifItem
import com.winlauncher.app.service.NotificationHub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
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

private fun fmtClock(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

private fun fmtUsage(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return when {
        h > 0 && m > 0 -> "${h}j ${m}m"
        h > 0 -> "${h}j"
        totalMin >= 1 -> "${totalMin} mnt"
        else -> "<1 mnt"
    }
}

private val AVATAR_COLORS = listOf(
    Color(0xFF0EA5E9), Color(0xFF10B981), Color(0xFFF59E0B),
    Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFF06B6D4),
    Color(0xFFEF4444), Color(0xFF6366F1)
)

private fun avatarColorFor(name: String): Color =
    AVATAR_COLORS[(name.hashCode() and 0x7FFFFFFF) % AVATAR_COLORS.size]

private fun dominantIconColor(img: ImageBitmap, fallback: Color): Color = runCatching {
    val src = img.asAndroidBitmap()
    val small = Bitmap.createScaledBitmap(src, 16, 16, true)
    var rSum = 0.0
    var gSum = 0.0
    var bSum = 0.0
    var wSum = 0.0
    val hsv = FloatArray(3)
    for (y in 0 until small.height) {
        for (x in 0 until small.width) {
            val c = small.getPixel(x, y)
            if (android.graphics.Color.alpha(c) < 160) continue
            android.graphics.Color.colorToHSV(c, hsv)
            val weight = hsv[1].toDouble() * hsv[1] * (1.0 - abs(hsv[2] - 0.55)).coerceAtLeast(0.15)
            if (weight < 0.04) continue
            rSum += android.graphics.Color.red(c) * weight
            gSum += android.graphics.Color.green(c) * weight
            bSum += android.graphics.Color.blue(c) * weight
            wSum += weight
        }
    }
    if (wSum < 0.5) fallback else {
        val out = Color((rSum / wSum).toInt().coerceIn(0, 255), (gSum / wSum).toInt().coerceIn(0, 255), (bSum / wSum).toInt().coerceIn(0, 255))
        if (out.luminance() < 0.05f) fallback else out
    }
}.getOrDefault(fallback)

private data class AppSession(val startMs: Long, val durationMs: Long)
private data class AppUsageInfo(val todayMs: Long, val lastUsedMs: Long, val sessions: List<AppSession>)

/** Reads real today's total usage AND actual foreground open/close session history via UsageEvents. */
private fun readTodayUsageAndHistory(context: Context): Map<String, AppUsageInfo> {
    if (!StorageBreakdown.hasAccess(context)) return emptyMap()
    return runCatching {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        val totals = HashMap<String, Pair<Long, Long>>()
        usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, now)?.forEach { u ->
            val prev = totals[u.packageName]
            val fg = (prev?.first ?: 0L) + u.totalTimeInForeground
            val last = maxOf(prev?.second ?: 0L, u.lastTimeUsed)
            if (fg > 0L || last > 0L) totals[u.packageName] = fg to last
        }

        // Parse real open/close session timestamps today
        val activeStart = HashMap<String, Long>()
        val sessionsByPkg = HashMap<String, MutableList<AppSession>>()
        val ev = UsageEvents.Event()
        val events = usm.queryEvents(start, now)
        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            val pkg = ev.packageName ?: continue
            @Suppress("DEPRECATION")
            val isResume = ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED || ev.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            @Suppress("DEPRECATION")
            val isPause = ev.eventType == UsageEvents.Event.ACTIVITY_PAUSED || ev.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
            if (isResume) {
                if (pkg !in activeStart) activeStart[pkg] = ev.timeStamp
            } else if (isPause) {
                val st = activeStart.remove(pkg)
                if (st != null) {
                    val dur = (ev.timeStamp - st).coerceAtLeast(1000L)
                    sessionsByPkg.getOrPut(pkg) { mutableListOf() }.add(AppSession(st, dur))
                }
            }
        }
        activeStart.forEach { (pkg, st) ->
            sessionsByPkg.getOrPut(pkg) { mutableListOf() }.add(AppSession(st, (now - st).coerceAtLeast(0L)))
        }

        val allPkgs = totals.keys + sessionsByPkg.keys
        val out = HashMap<String, AppUsageInfo>()
        allPkgs.forEach { pkg ->
            val (fg, last) = totals[pkg] ?: (0L to 0L)
            val ses = sessionsByPkg[pkg].orEmpty().sortedByDescending { it.startMs }.take(6)
            out[pkg] = AppUsageInfo(fg, maxOf(last, ses.firstOrNull()?.startMs ?: 0L), ses)
        }
        out
    }.getOrDefault(emptyMap())
}

private data class HubTelemetry(val ramUsedPct: Int, val ramFreeText: String)

private fun readHubTelemetry(context: Context): HubTelemetry? = runCatching {
    val am = context.getSystemService(ActivityManager::class.java) ?: return null
    val info = ActivityManager.MemoryInfo()
    am.getMemoryInfo(info)
    if (info.totalMem <= 0L) return null
    val usedPct = (((info.totalMem - info.availMem).toFloat() / info.totalMem) * 100f).toInt().coerceIn(0, 100)
    val freeGb = info.availMem / 1_000_000_000.0
    val freeTxt = if (freeGb >= 1.0) String.format(Locale.getDefault(), "%.1f GB", freeGb)
    else "${(info.availMem / 1_000_000L).coerceAtLeast(0L)} MB"
    HubTelemetry(usedPct, freeTxt)
}.getOrNull()

/**
 * HiOS-Inspired Recent History & Activity Hub (swipe RIGHT from Start):
 * - Floating [Icon] App Name header above each tall card (authentic HiOS layout)
 * - Filled with 100% REAL history per app:
 *     1) Multi-chat notification feed (every active WhatsApp/Telegram/Shopee message, clickable/replyable!)
 *     2) Real app shortcuts (LauncherApps.getShortcuts, clickable!)
 *     3) Real session open/close history today (UsageEvents timeline + duration!)
 * - Ambient icon-color aura + quick-jump mini-icon dock + compact 1-row follow-up notif bar
 */
@Composable
fun RecentNotifHubPage(
    state: LauncherState,
    repo: AppRepository,
    live: LiveInfo,
    apps: List<AppItem>,
    active: Boolean,
    actions: LauncherActions,
    onBackToStart: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val imeOpen = WindowInsets.ime.getBottom(density) > 0
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val hidden = state.hidden
    val recentApps = remember(state.recents, byKey, hidden) {
        state.recents.mapNotNull { byKey[it] }.filter { it.key !in hidden }.take(10)
    }
    val allItems by NotificationHub.items.collectAsState()
    val counts by NotificationHub.counts.collectAsState()
    val notifs = remember(allItems, context.packageName) {
        allItems.filter { it.packageName != context.packageName && !it.media }.take(80)
    }
    val hasNotifAccess = remember(active, state.resumeSignal) { NotificationHub.isGranted(context) }
    val hasUsageAccess = remember(active, state.resumeSignal) { StorageBreakdown.hasAccess(context) }
    var replyKey by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val colorCache = remember { mutableStateMapOf<String, Color>() }
    var usageMap by remember { mutableStateOf<Map<String, AppUsageInfo>>(emptyMap()) }
    var telemetry by remember { mutableStateOf(readHubTelemetry(context)) }

    LaunchedEffect(active, state.resumeSignal) {
        if (!active) return@LaunchedEffect
        usageMap = withContext(Dispatchers.IO) { readTodayUsageAndHistory(context) }
        while (true) {
            now = System.currentTimeMillis()
            telemetry = withContext(Dispatchers.IO) { readHubTelemetry(context) }
            delay(10_000L)
        }
    }
    LaunchedEffect(notifs, replyKey) {
        if (replyKey != null && notifs.none { it.key == replyKey }) replyKey = null
    }

    val recentsPager = rememberPagerState(pageCount = { recentApps.size.coerceAtLeast(1) })
    val focusedApp = recentApps.getOrNull(recentsPager.currentPage)
    val rawAura = focusedApp?.let { colorCache[it.key] } ?: p.accent
    val auraColor by animateColorAsState(rawAura, animationSpec = tween(420), label = "hubAura")

    val panelBg = if (p.dark) Color(0xDD141922) else Color(0xF0F3F5F8)
    val borderColor = if (p.dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)

    Box(Modifier.fillMaxSize().background(p.bg)) {
        if (p.dark) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to auraColor.copy(alpha = 0.28f),
                            0.45f to auraColor.copy(alpha = 0.09f),
                            0.85f to Color.Transparent
                        )
                    )
            )
        }

        Column(Modifier.fillMaxSize().imePadding()) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.topBar))

            // Top bar
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = (state.topSpace / 2).dp + 2.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(tr("Activity"), style = textStyle(22, FontWeight.Light, p.fg))
                    Spacer(Modifier.width(8.dp))
                    val ramTxt = telemetry?.ramFreeText ?: "--"
                    val batTxt = live.battery?.let { "${it.level}%" } ?: "--"
                    BasicText("$batTxt · RAM $ramTxt", style = textStyle(11, FontWeight.Normal, p.muted))
                }
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (p.dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f))
                        .border(1.dp, borderColor, RoundedCornerShape(50))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onBackToStart)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicText(tr("Start"), style = textStyle(12, FontWeight.SemiBold, p.fg))
                    Spacer(Modifier.width(4.dp))
                    Glyph(Glyphs.right, auraColor, 13.dp)
                }
            }

            if (!imeOpen && replyKey == null) {
                if (recentApps.isEmpty()) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 20.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(panelBg)
                            .border(1.dp, borderColor, RoundedCornerShape(22.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(tr("Nothing here yet."), style = textStyle(15, color = p.muted))
                    }
                } else {
                    // === HiOS-Style Recents Deck: Floating [Icon] Title ABOVE each rich history card ===
                    HorizontalPager(
                        state = recentsPager,
                        contentPadding = PaddingValues(horizontal = 34.dp),
                        pageSpacing = 12.dp,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) { page ->
                        val app = recentApps[page]
                        val signedOffset = (recentsPager.currentPage - page) + recentsPager.currentPageOffsetFraction
                        val dist = abs(signedOffset).coerceIn(0f, 1f)
                        val scale = 1f - 0.08f * dist
                        val alpha = 1f - 0.25f * dist
                        val rotY = (signedOffset * -6f).coerceIn(-8f, 8f)
                        val unread = counts[app.packageName] ?: 0
                        val appNotifs = remember(notifs, app.packageName) {
                            notifs.filter { it.packageName == app.packageName }.take(8)
                        }
                        val usage = usageMap[app.packageName]

                        val icon by produceState<ImageBitmap?>(null, app.key, state.iconPack, state.customs[app.key]?.icon) {
                            value = repo.icon(app, false, 180, state.iconPack, state.customs[app.key]?.icon)
                        }
                        val shortcuts by produceState<List<AppShortcut>>(emptyList(), app.key) {
                            value = repo.shortcuts(app).take(5)
                        }
                        LaunchedEffect(icon) {
                            if (icon != null && app.key !in colorCache) {
                                val bmp = icon!!
                                colorCache[app.key] = withContext(Dispatchers.Default) { dominantIconColor(bmp, p.accent) }
                            }
                        }
                        val cardAccent = colorCache[app.key] ?: p.accent

                        HiOsHistoryCard(
                            app = app,
                            label = state.customs[app.key]?.label ?: app.label,
                            icon = icon,
                            fillsTile = state.customs[app.key]?.fillsTile == true,
                            cardAccent = cardAccent,
                            unread = unread,
                            appNotifs = appNotifs,
                            shortcuts = shortcuts,
                            usage = usage,
                            hasNotifAccess = hasNotifAccess,
                            hasUsageAccess = hasUsageAccess,
                            now = now,
                            repo = repo,
                            dark = p.dark,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 6.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    this.alpha = alpha
                                    rotationY = rotY
                                    cameraDistance = 14f * density.density
                                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                                },
                            onOpenApp = { actions.openApp(app) },
                            onOpenNotif = { actions.openNotification(it) },
                            onReplyNotif = { replyKey = it.key },
                            onOpenShortcut = { sc -> repo.startShortcut(app, sc.id) },
                            onGrantNotif = { actions.openNotificationAccess() },
                            onGrantUsage = {
                                StorageBreakdown.accessIntents(context).firstOrNull {
                                    runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
                                }
                            },
                            onInfo = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        )
                    }

                    // Quick-jump dock
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        recentApps.forEachIndexed { idx, app ->
                            val selected = idx == recentsPager.currentPage
                            val icon by produceState<ImageBitmap?>(null, app.key, state.iconPack, state.customs[app.key]?.icon) {
                                value = repo.icon(app, false, 120, state.iconPack, state.customs[app.key]?.icon)
                            }
                            val cAccent = colorCache[app.key] ?: p.accent
                            val sz by animateDpAsState(if (selected) 44.dp else 36.dp, spring(stiffness = 480f), label = "dockSz")
                            Box(
                                Modifier
                                    .size(sz)
                                    .clip(RoundedCornerShape(if (selected) 13.dp else 10.dp))
                                    .background(if (selected) cAccent.copy(alpha = 0.28f) else (if (p.dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) cAccent else borderColor,
                                        shape = RoundedCornerShape(if (selected) 13.dp else 10.dp)
                                    )
                                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                        scope.launch { recentsPager.animateScrollToPage(idx) }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                icon?.let { SquareIcon(it, state.customs[app.key]?.fillsTile == true, if (selected) 28.dp else 22.dp, true) }
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            // === Bottom compact single-row Follow-Up Notification Bar ===
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp)) {
                if (!hasNotifAccess) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(panelBg)
                            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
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
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        BasicText(tr("No new notifications"), style = textStyle(12, color = p.muted))
                    }
                } else if (replyKey != null) {
                    val activeItem = notifs.firstOrNull { it.key == replyKey }
                    if (activeItem != null) {
                        CompactFollowUpBar(
                            item = activeItem,
                            now = now,
                            accent = auraColor,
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
                    HorizontalPager(state = notifPager, pageSpacing = 8.dp, modifier = Modifier.fillMaxWidth()) { page ->
                        val item = notifs[page]
                        CompactFollowUpBar(
                            item = item,
                            now = now,
                            accent = auraColor,
                            panelBg = panelBg,
                            borderColor = borderColor,
                            replying = false,
                            indexLabel = "${page + 1}/${notifs.size}",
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

/**
 * HiOS-style Recents card:
 * Floating [Icon] App Name header OUTSIDE top of card, and a crisp full inner app-history window
 * populated with REAL chat/notification rows, real app shortcuts, and real UsageEvents session history!
 */
@Composable
private fun HiOsHistoryCard(
    app: AppItem,
    label: String,
    icon: ImageBitmap?,
    fillsTile: Boolean,
    cardAccent: Color,
    unread: Int,
    appNotifs: List<NotifItem>,
    shortcuts: List<AppShortcut>,
    usage: AppUsageInfo?,
    hasNotifAccess: Boolean,
    hasUsageAccess: Boolean,
    now: Long,
    repo: AppRepository,
    dark: Boolean,
    modifier: Modifier,
    onOpenApp: () -> Unit,
    onOpenNotif: (NotifItem) -> Unit,
    onReplyNotif: (NotifItem) -> Unit,
    onOpenShortcut: (AppShortcut) -> Unit,
    onGrantNotif: () -> Unit,
    onGrantUsage: () -> Unit,
    onInfo: () -> Unit
) {
    val windowShape = RoundedCornerShape(22.dp)
    val winBg = if (dark) Color(0xFF161B24) else Color.White
    val rowBg = if (dark) Color(0xFF1E2532) else Color(0xFFF3F5F8)
    val ink = if (dark) Color(0xFFF3F6FA) else Color(0xFF11151C)
    val muted = if (dark) Color(0xFF94A0B2) else Color(0xFF5A6577)
    val hairline = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
    val onAccent = MiniOsColors.inkOn(cardAccent)

    Column(modifier) {
        // === Floating HiOS Header Row RIGHT ABOVE the card ===
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 7.dp)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpenApp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)),
                contentAlignment = Alignment.Center
            ) {
                icon?.let { SquareIcon(it, fillsTile, 22.dp, true, radius = 6) }
            }
            Spacer(Modifier.width(8.dp))
            BasicText(
                label,
                style = textStyle(14, FontWeight.SemiBold, if (dark) Color.White else Color(0xFF11151C)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (unread > 0) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(cardAccent)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    BasicText(if (unread > 99) "99+" else "$unread", style = textStyle(10, FontWeight.SemiBold, onAccent))
                }
                Spacer(Modifier.width(6.dp))
            }
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onInfo),
                contentAlignment = Alignment.Center
            ) {
                Glyph(Glyphs.gear, (if (dark) Color.White else Color(0xFF11151C)).copy(alpha = 0.8f), 13.dp)
            }
        }

        // === HiOS Inner Window Card filled with real history! ===
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(windowShape)
                .background(winBg)
                .border(1.dp, cardAccent.copy(alpha = 0.35f), windowShape)
        ) {
            // App mini-header inside window (resembles real app top bar like WhatsApp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(cardAccent.copy(alpha = if (dark) 0.16f else 0.12f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    BasicText(label, style = textStyle(16, FontWeight.SemiBold, ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = buildList {
                        if (usage != null && usage.todayMs > 0L) add("${fmtUsage(usage.todayMs)} hari ini")
                        if (usage != null && usage.lastUsedMs > 0L) add(hubAgo(usage.lastUsedMs, now))
                        if (isEmpty()) add(tr("recent"))
                    }.joinToString(" · ")
                    BasicText(sub, style = textStyle(11, color = muted), maxLines = 1)
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(cardAccent)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpenApp)
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    BasicText(tr("Open"), style = textStyle(11, FontWeight.SemiBold, onAccent))
                }
            }

            // Scrollable REAL history feed inside the card!
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 1) Multi-chat / notification history list (looks like WhatsApp chat list inside HiOS!)
                if (appNotifs.isNotEmpty()) {
                    item(key = "sec-notif") {
                        BasicText("Pesan & Notifikasi (${appNotifs.size})", style = textStyle(10, FontWeight.SemiBold, muted))
                    }
                    items(appNotifs, key = { "n:${it.key}" }) { n ->
                        val sender = n.title.ifBlank { label }
                        val initial = sender.trim().firstOrNull()?.uppercase() ?: "•"
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(rowBg)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    onOpenNotif(n)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(avatarColorFor(sender)),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicText(initial, style = textStyle(14, FontWeight.SemiBold, Color.White))
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    BasicText(sender, style = textStyle(13, FontWeight.SemiBold, ink), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Spacer(Modifier.width(6.dp))
                                    BasicText(hubAgo(n.postedAt, now), style = textStyle(10, color = muted), maxLines = 1)
                                }
                                if (n.text.isNotBlank()) {
                                    BasicText(n.text, style = textStyle(11, color = muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (n.canReply) {
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(cardAccent.copy(alpha = 0.2f))
                                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onReplyNotif(n) }
                                        .padding(horizontal = 7.dp, vertical = 4.dp)
                                ) {
                                    BasicText(tr("reply"), style = textStyle(10, FontWeight.SemiBold, ink))
                                }
                            }
                        }
                    }
                }

                // 2) Real App Shortcuts (dynamic/manifest quick actions like WhatsApp chats / Chrome New Tab)
                if (shortcuts.isNotEmpty()) {
                    item(key = "sec-sc") {
                        BasicText(tr("shortcuts").replaceFirstChar { it.uppercase() }, style = textStyle(10, FontWeight.SemiBold, muted), modifier = Modifier.padding(top = 2.dp))
                    }
                    items(shortcuts, key = { "sc:${it.id}" }) { sc ->
                        val scIcon by produceState<ImageBitmap?>(null, app.key, sc.id) {
                            value = repo.shortcutIcon(app, sc.id, 96)
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(rowBg)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onOpenShortcut(sc) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(cardAccent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (scIcon != null) Image(scIcon!!, null, Modifier.size(20.dp))
                                else Glyph(Glyphs.open, cardAccent, 14.dp)
                            }
                            Spacer(Modifier.width(10.dp))
                            BasicText(sc.label, style = textStyle(13, FontWeight.Normal, ink), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Glyph(Glyphs.right, muted, 13.dp)
                        }
                    }
                }

                // 3) Real UsageEvents Open History Timeline Today!
                val sessions = usage?.sessions.orEmpty()
                if (sessions.isNotEmpty()) {
                    item(key = "sec-ses") {
                        BasicText("Riwayat hari ini", style = textStyle(10, FontWeight.SemiBold, muted), modifier = Modifier.padding(top = 2.dp))
                    }
                    items(sessions, key = { "ses:${it.startMs}" }) { ses ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(rowBg.copy(alpha = 0.7f))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(cardAccent))
                                Spacer(Modifier.width(8.dp))
                                BasicText("Dibuka ${fmtClock(ses.startMs)}", style = textStyle(12, color = ink))
                            }
                            BasicText(fmtUsage(ses.durationMs), style = textStyle(11, FontWeight.SemiBold, muted))
                        }
                    }
                }

                // Helpful real-permission prompts ONLY if both lists are empty
                if (appNotifs.isEmpty() && shortcuts.isEmpty() && sessions.isEmpty()) {
                    item(key = "empty-hist") {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(rowBg)
                                .border(1.dp, hairline, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BasicText("Aktifkan izin agar isi riwayat & chat asli aplikasi ini muncul di dalam kartu:", style = textStyle(12, color = muted))
                            if (!hasNotifAccess) {
                                Box(
                                    Modifier.clip(RoundedCornerShape(8.dp)).background(cardAccent)
                                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onGrantNotif)
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    BasicText("Izinkan akses notifikasi", style = textStyle(11, FontWeight.SemiBold, onAccent))
                                }
                            }
                            if (!hasUsageAccess) {
                                Box(
                                    Modifier.clip(RoundedCornerShape(8.dp)).background(cardAccent.copy(alpha = 0.22f))
                                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onGrantUsage)
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    BasicText("Izinkan akses penggunaan (riwayat buka)", style = textStyle(11, FontWeight.SemiBold, ink))
                                }
                            }
                        }
                    }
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
    accent: Color,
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
        Box(Modifier.width(3.dp).fillMaxHeight().background(accent))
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
                            style = textStyle(11, FontWeight.SemiBold, p.fg),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accent.copy(alpha = 0.24f))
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
                        cursorBrush = SolidColor(accent),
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
                            .border(2.dp, accent, CircleShape)
                            .semantics { contentDescription = tr("Send") }
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { send() },
                        contentAlignment = Alignment.Center
                    ) { Glyph(Glyphs.send, p.fg, 14.dp) }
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

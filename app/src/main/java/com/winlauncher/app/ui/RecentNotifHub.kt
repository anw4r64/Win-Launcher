package com.winlauncher.app.ui

import android.app.ActivityManager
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
import androidx.compose.ui.draw.alpha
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
import com.winlauncher.app.core.LiveInfo
import com.winlauncher.app.core.StorageBreakdown
import com.winlauncher.app.core.tr
import com.winlauncher.app.data.LauncherState
import com.winlauncher.app.service.LatestNote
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

/** Pulls a rich vibrant dominant color out of an app icon bitmap (falls back to accent). */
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
            // Favor vivid, non-white, non-black icon pixels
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

private data class AppUsageInfo(val todayMs: Long, val lastUsedMs: Long)

private fun readTodayUsage(context: Context): Map<String, AppUsageInfo> {
    if (!StorageBreakdown.hasAccess(context)) return emptyMap()
    return runCatching {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val list = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, cal.timeInMillis, System.currentTimeMillis()) ?: return emptyMap()
        val out = HashMap<String, AppUsageInfo>()
        for (u in list) {
            val prev = out[u.packageName]
            val fg = (prev?.todayMs ?: 0L) + u.totalTimeInForeground
            val last = maxOf(prev?.lastUsedMs ?: 0L, u.lastTimeUsed)
            if (fg > 0L || last > 0L) out[u.packageName] = AppUsageInfo(fg, last)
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
 * Modern Ambient Glass Activity Hub (swipe RIGHT from Start):
 * - Cross-fading ambient aura tinted with the centered app's real icon color
 * - 3D depth-scaled Recent Apps card deck with real UsageStats screen-time bars & live previews
 * - Quick-jump glowing mini-icon dock
 * - Live RAM / Battery / Storage telemetry bento strip
 * - Compact single-row swipeable "follow up" notification bar with inline reply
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
    val latest by NotificationHub.latest.collectAsState()
    val notifs = remember(allItems, context.packageName) {
        allItems.filter { it.packageName != context.packageName && !it.media }.take(40)
    }
    val hasAccess = remember(active, state.resumeSignal) { NotificationHub.isGranted(context) }
    var replyKey by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Cache dominant icon colors per app key for buttery 60fps ambient transitions
    val colorCache = remember { mutableStateMapOf<String, Color>() }
    var usageMap by remember { mutableStateOf<Map<String, AppUsageInfo>>(emptyMap()) }
    var telemetry by remember { mutableStateOf(readHubTelemetry(context)) }

    LaunchedEffect(active, state.resumeSignal) {
        if (!active) return@LaunchedEffect
        usageMap = withContext(Dispatchers.IO) { readTodayUsage(context) }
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

    val panelBg = if (p.dark) Color(0xCC141922) else Color(0xE8F3F5F8)
    val borderColor = if (p.dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
    val maxUsageMs = remember(usageMap, recentApps) {
        recentApps.maxOfOrNull { usageMap[it.packageName]?.todayMs ?: 0L }?.coerceAtLeast(60_000L) ?: 60_000L
    }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        // Dynamic ambient radial aura glow following the centered card's icon color!
        if (p.dark) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to auraColor.copy(alpha = 0.28f),
                            0.38f to auraColor.copy(alpha = 0.10f),
                            0.72f to Color.Transparent
                        )
                    )
            )
        }

        Column(Modifier.fillMaxSize().imePadding()) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.topBar))

            // Header
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = (state.topSpace / 2).dp + 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    BasicText(tr("Activity"), style = textStyle(26, FontWeight.Light, p.fg))
                    if (focusedApp != null) {
                        BasicText(
                            "${recentsPager.currentPage + 1}/${recentApps.size} · ${state.customs[focusedApp.key]?.label ?: focusedApp.label}",
                            style = textStyle(11, FontWeight.Normal, p.muted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (p.dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f))
                        .border(1.dp, borderColor, RoundedCornerShape(50))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onBackToStart)
                        .padding(horizontal = 13.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicText(tr("Start"), style = textStyle(12, FontWeight.SemiBold, p.fg))
                    Spacer(Modifier.width(4.dp))
                    Glyph(Glyphs.right, auraColor, 14.dp)
                }
            }

            if (!imeOpen && replyKey == null) {
                // === HERO: Modern 3D Ambient Glass Recent Apps Deck ===
                if (recentApps.isEmpty()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(panelBg)
                            .border(1.dp, borderColor, RoundedCornerShape(24.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(tr("Nothing here yet."), style = textStyle(15, color = p.muted))
                    }
                } else {
                    HorizontalPager(
                        state = recentsPager,
                        contentPadding = PaddingValues(horizontal = 30.dp),
                        pageSpacing = 10.dp,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) { page ->
                        val app = recentApps[page]
                        val signedOffset = (recentsPager.currentPage - page) + recentsPager.currentPageOffsetFraction
                        val dist = abs(signedOffset).coerceIn(0f, 1f)
                        val scale = 1f - 0.10f * dist
                        val alpha = 1f - 0.32f * dist
                        val rotY = (signedOffset * -10f).coerceIn(-12f, 12f)
                        val unread = counts[app.packageName] ?: 0
                        val appNote = latest[app.packageName]
                        val usage = usageMap[app.packageName]

                        val icon by produceState<ImageBitmap?>(null, app.key, state.iconPack, state.customs[app.key]?.icon) {
                            value = repo.icon(app, false, 240, state.iconPack, state.customs[app.key]?.icon)
                        }
                        LaunchedEffect(icon) {
                            if (icon != null && app.key !in colorCache) {
                                val bmp = icon!!
                                colorCache[app.key] = withContext(Dispatchers.Default) { dominantIconColor(bmp, p.accent) }
                            }
                        }
                        val cardAccent = colorCache[app.key] ?: p.accent

                        ModernAppDeckCard(
                            label = state.customs[app.key]?.label ?: app.label,
                            icon = icon,
                            fillsTile = state.customs[app.key]?.fillsTile == true,
                            cardAccent = cardAccent,
                            unread = unread,
                            note = appNote,
                            usage = usage,
                            maxUsageMs = maxUsageMs,
                            now = now,
                            dark = p.dark,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 10.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    this.alpha = alpha
                                    rotationY = rotY
                                    cameraDistance = 12f * density.density
                                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                                },
                            onOpen = { actions.openApp(app) },
                            onReply = if (appNote?.canReply == true && appNote.key.isNotEmpty()) {
                                { replyKey = appNote.key }
                            } else null,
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

                    // === Quick-Jump Glowing Mini-Icon Dock ===
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        recentApps.forEachIndexed { idx, app ->
                            val selected = idx == recentsPager.currentPage
                            val icon by produceState<ImageBitmap?>(null, app.key, state.iconPack, state.customs[app.key]?.icon) {
                                value = repo.icon(app, false, 128, state.iconPack, state.customs[app.key]?.icon)
                            }
                            val cAccent = colorCache[app.key] ?: p.accent
                            val boxSize by animateDpAsState(if (selected) 46.dp else 38.dp, spring(stiffness = 480f), label = "dockSz")
                            Box(
                                Modifier
                                    .size(boxSize)
                                    .clip(RoundedCornerShape(if (selected) 14.dp else 11.dp))
                                    .background(if (selected) cAccent.copy(alpha = 0.25f) else (if (p.dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) cAccent else borderColor,
                                        shape = RoundedCornerShape(if (selected) 14.dp else 11.dp)
                                    )
                                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                        scope.launch { recentsPager.animateScrollToPage(idx) }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                icon?.let { SquareIcon(it, state.customs[app.key]?.fillsTile == true, if (selected) 30.dp else 24.dp, true) }
                            }
                        }
                    }
                }

                // === Live System Telemetry Bento Strip (RAM / Battery / Storage) ===
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val ramTxt = telemetry?.ramFreeText ?: "--"
                    val ramPct = telemetry?.ramUsedPct ?: 0
                    val bat = live.battery
                    val batTxt = bat?.let { "${it.level}%" } ?: "--"
                    val batSub = if (bat != null) {
                        val chg = if (bat.charging) "⚡ " else ""
                        "$chg${String.format(Locale.getDefault(), "%.0f°C", bat.tempC)}"
                    } else tr("battery")
                    val st = live.storage
                    val freeGbTxt = st?.let { String.format(Locale.getDefault(), "%.1f GB", it.freeBytes / 1_000_000_000.0) } ?: "--"

                    TelemetryPill("RAM", ramTxt, "$ramPct% ${tr("In use").lowercase()}", auraColor, panelBg, borderColor, Modifier.weight(1f)) {
                        state.innerApp = com.winlauncher.app.data.InnerApp.Storage
                    }
                    TelemetryPill(tr("Battery"), batTxt, batSub, if (bat?.charging == true) Color(0xFF4ADE80) else auraColor, panelBg, borderColor, Modifier.weight(1f)) {
                        state.innerApp = com.winlauncher.app.data.InnerApp.Battery
                    }
                    TelemetryPill(tr("Storage"), freeGbTxt, tr("free"), auraColor, panelBg, borderColor, Modifier.weight(1f)) {
                        state.innerApp = com.winlauncher.app.data.InnerApp.Storage
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            // === BOTTOM: Compact Single-Row Follow-Up Notification Bar ===
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 5.dp, start = 2.dp, end = 2.dp),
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
                                    .background(auraColor.copy(alpha = 0.22f))
                                    .padding(horizontal = 7.dp, vertical = 1.dp)
                            ) {
                                BasicText("${notifs.size}", style = textStyle(10, FontWeight.SemiBold, p.fg))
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
                    HorizontalPager(
                        state = notifPager,
                        pageSpacing = 8.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) { page ->
                        val item = notifs[page]
                        CompactFollowUpBar(
                            item = item,
                            now = now,
                            accent = auraColor,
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

@Composable
private fun TelemetryPill(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    bg: Color,
    border: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(5.dp))
            BasicText(label, style = textStyle(10, FontWeight.SemiBold, p.muted), maxLines = 1)
        }
        Spacer(Modifier.height(3.dp))
        BasicText(value, style = textStyle(15, FontWeight.SemiBold, p.fg), maxLines = 1)
        BasicText(sub, style = textStyle(10, color = p.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Modern vibrant glass card derived from the app's real icon color + live screen time & notifications. */
@Composable
private fun ModernAppDeckCard(
    label: String,
    icon: ImageBitmap?,
    fillsTile: Boolean,
    cardAccent: Color,
    unread: Int,
    note: LatestNote?,
    usage: AppUsageInfo?,
    maxUsageMs: Long,
    now: Long,
    dark: Boolean,
    modifier: Modifier,
    onOpen: () -> Unit,
    onReply: (() -> Unit)?,
    onInfo: () -> Unit
) {
    val shape = RoundedCornerShape(26.dp)
    val ink = if (dark) Color(0xFFF5F7FB) else Color(0xFF11151C)
    val muted = if (dark) Color(0xFFC0CAD8).copy(alpha = 0.78f) else Color(0xFF4B5563)
    val onAccent = MiniOsColors.inkOn(cardAccent)

    Box(
        modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    if (dark) listOf(cardAccent.copy(alpha = 0.42f), Color(0xFF151A24), Color(0xFF0E1219))
                    else listOf(cardAccent.copy(alpha = 0.25f), Color.White, Color(0xFFF1F5F9))
                )
            )
            .border(1.2.dp, cardAccent.copy(alpha = if (dark) 0.48f else 0.35f), shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
    ) {
        // Oversized subtle watermark icon for rich visual depth (zero empty slab look!)
        icon?.let {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 6.dp)
                    .alpha(if (dark) 0.14f else 0.10f)
                    .graphicsLayer { rotationZ = -10f }
            ) {
                SquareIcon(it, fillsTile, 168.dp, true, radius = 38)
            }
        }

        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
            // Top bar: glossy icon orb + unread pill + app info button
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (dark) Color.Black.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.8f))
                        .border(1.dp, cardAccent.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    icon?.let { SquareIcon(it, fillsTile, 44.dp, true, radius = 12) }
                }
                Spacer(Modifier.weight(1f))
                if (unread > 0) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(cardAccent)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        BasicText(if (unread > 99) "99+" else "$unread baru", style = textStyle(11, FontWeight.SemiBold, onAccent))
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onInfo),
                    contentAlignment = Alignment.Center
                ) {
                    Glyph(Glyphs.gear, ink.copy(alpha = 0.85f), 16.dp)
                }
            }

            // Middle: bold title + live usage stats OR live notification bubble!
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column {
                    BasicText(label, style = textStyle(26, FontWeight.SemiBold, ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val meta = buildList {
                        if (usage != null && usage.lastUsedMs > 0L) add(hubAgo(usage.lastUsedMs, now))
                        if (usage != null && usage.todayMs > 0L) add("${fmtUsage(usage.todayMs)} hari ini")
                        if (isEmpty()) add(tr("recent"))
                    }.joinToString(" · ")
                    BasicText(meta, style = textStyle(12, FontWeight.Normal, muted), maxLines = 1)
                }

                // Real screen-time bar (when Usage Access is granted)
                if (usage != null && usage.todayMs > 0L) {
                    val frac = (usage.todayMs.toFloat() / maxUsageMs).coerceIn(0.06f, 1f)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f))
                    ) {
                        Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(CircleShape).background(cardAccent))
                    }
                }

                // Live notification bubble when present
                if (note != null && (note.title.isNotBlank() || note.text.isNotBlank())) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (dark) Color.Black.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.72f))
                            .border(1.dp, cardAccent.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (note.title.isNotBlank()) {
                            BasicText(note.title, style = textStyle(13, FontWeight.SemiBold, ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (note.text.isNotBlank()) {
                            BasicText(note.text, style = textStyle(12, color = muted), maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // Bottom action buttons
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (onReply == null) cardAccent else (if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        tr("Open"),
                        style = textStyle(14, FontWeight.SemiBold, if (onReply == null) onAccent else ink)
                    )
                }
                if (onReply != null) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(cardAccent)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onReply)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(tr("reply").replaceFirstChar { it.uppercase() }, style = textStyle(14, FontWeight.SemiBold, onAccent))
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

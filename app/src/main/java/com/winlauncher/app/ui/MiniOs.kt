package com.winlauncher.app.ui

import android.app.ActivityManager
import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlauncher.app.core.BatteryInfo
import com.winlauncher.app.core.LiveInfo
import com.winlauncher.app.core.StorageBreakdown
import com.winlauncher.app.core.StorageInfo
import com.winlauncher.app.core.StorageSplit
import com.winlauncher.app.core.WeatherNow
import com.winlauncher.app.core.WeatherParser
import com.winlauncher.app.core.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Shared Mini OS visual tokens: obsidian canvas, flat charcoal cards, sky-blue/lavender fills. */
object MiniOsColors {
    val ObsidianBg = Color(0xFF0A0D12)
    val Surface = Color(0xFF181C22)
    val SurfaceAlt = Color(0xFF232934)
    val SurfaceSub = Color(0xFF2D3542)
    val Hairline = Color(0x14FFFFFF)
    val OnAccent = Color(0xFF06090C)
    val TextPrimary = Color(0xFFF3F6FA)
    val TextMuted = Color(0xFF8E98A8)
    const val SKY_BLUE = 0xFF5CCCFC.toInt()
    const val LAVENDER = 0xFFC49CF0.toInt()

    /** Crisp dark ink over bright accents (like Mini OS sky-blue / lavender), white over dark fills. */
    fun inkOn(fill: Color): Color = if (fill.luminance() > 0.36f) OnAccent else Color.White
}

private data class RamSnapshot(val availBytes: Long, val totalBytes: Long)

private fun readRam(context: Context): RamSnapshot? = runCatching {
    val am = context.getSystemService(ActivityManager::class.java) ?: return null
    val info = ActivityManager.MemoryInfo()
    am.getMemoryInfo(info)
    if (info.totalMem <= 0L) null else RamSnapshot(info.availMem.coerceAtLeast(0L), info.totalMem)
}.getOrNull()

private fun fmtBytesShort(bytes: Long): String {
    val gb = bytes / 1_000_000_000.0
    return if (gb >= 1.0) String.format(Locale.getDefault(), "%.1f GB", gb)
    else String.format(Locale.getDefault(), "%d MB", (bytes / 1_000_000L).coerceAtLeast(0L))
}

/**
 * Mini OS Start header: clean date headline, single-line next event/alarm,
 * accent hairline divider, and compact live RAM dot-matrix card.
 */
@Composable
fun MiniStartHeader(
    live: LiveInfo,
    now: Long,
    accent: Color,
    rounded: Boolean,
    active: Boolean,
    onTapMemory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val dateLabel = remember(now / 60_000L, locale) {
        SimpleDateFormat("EEEE d", locale).format(Date(now))
    }
    val subLine = remember(live.nextEvent, live.nextAlarmMs, now / 60_000L) {
        val ev = live.nextEvent
        val alarm = live.nextAlarmMs
        val fmt = SimpleDateFormat("HH:mm", locale)
        when {
            ev != null && ev.startMs - now < 24 * 3600_000L && (ev.endMs > now || ev.allDay) -> {
                if (ev.allDay) ev.title else "${fmt.format(Date(ev.startMs))} · ${ev.title}"
            }
            alarm != null && alarm > now && alarm - now < 24 * 3600_000L -> {
                "${tr("Next alarm")}: ${fmt.format(Date(alarm))}"
            }
            else -> SimpleDateFormat("MMMM yyyy", locale).format(Date(now))
        }
    }

    var ram by remember { mutableStateOf(readRam(context)) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            ram = withContext(Dispatchers.IO) { readRam(context) }
            delay(5_000L)
        }
    }

    val shape = shapeOf(rounded, 8)
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        BasicText(
            dateLabel,
            style = textStyle(30, FontWeight.Light, MiniOsColors.TextPrimary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        BasicText(
            subLine,
            style = textStyle(13, FontWeight.Normal, MiniOsColors.TextMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(10.dp))
        // Accent hairline divider matching Mini OS Start screen
        Box(Modifier.fillMaxWidth().height(1.dp).background(accent.copy(alpha = 0.5f)))
        Spacer(Modifier.height(10.dp))

        // Compact live RAM dot-matrix card
        ram?.let { r ->
            val usedFrac = ((r.totalBytes - r.availBytes).toFloat() / r.totalBytes.coerceAtLeast(1L)).coerceIn(0f, 1f)
            val freeMb = r.availBytes / 1_000_000L
            val freeText = if (freeMb >= 1000L) String.format(locale, "%.1f GB", r.availBytes / 1_000_000_000.0) else "$freeMb MB"
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(MiniOsColors.Surface)
                    .border(1.dp, MiniOsColors.Hairline, shape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTapMemory)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    BasicText(freeText, style = textStyle(20, FontWeight.Light, MiniOsColors.TextPrimary), maxLines = 1)
                    BasicText(
                        "${tr("free")} · ${fmtBytesShort(r.totalBytes)}",
                        style = textStyle(11, FontWeight.Normal, MiniOsColors.TextMuted),
                        maxLines = 1
                    )
                }
                Spacer(Modifier.width(10.dp))
                RamDotMatrix(usedFrac = usedFrac, accent = accent, modifier = Modifier.width(126.dp).height(28.dp))
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** Mini OS dot-matrix RAM cell meter: active cells in accent, idle cells in muted slate. */
@Composable
fun RamDotMatrix(usedFrac: Float, accent: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cols = 14
        val rows = 3
        val gap = 2.5.dp.toPx()
        val cellW = ((size.width - gap * (cols - 1)) / cols).coerceAtLeast(1f)
        val cellH = ((size.height - gap * (rows - 1)) / rows).coerceAtLeast(1f)
        val total = cols * rows
        val active = (usedFrac * total).toInt().coerceIn(0, total)
        val rad = CornerRadius(1.5.dp.toPx())
        for (c in 0 until cols) {
            for (r in 0 until rows) {
                val idx = c * rows + (rows - 1 - r)
                val color = if (idx < active) accent else MiniOsColors.SurfaceSub
                drawRoundRect(
                    color = color,
                    topLeft = Offset(c * (cellW + gap), r * (cellH + gap)),
                    size = Size(cellW, cellH),
                    cornerRadius = rad
                )
            }
        }
    }
}

/**
 * Mini OS Battery / Liquid Fill Tile:
 * Bottom-up accent fill proportional to battery %, with high-contrast text splitting color cleanly across the waterline.
 */
@Composable
fun MiniBatteryTile(battery: BatteryInfo?, accent: Color, wDp: Float, hDp: Float) {
    val level = battery?.level?.coerceIn(0, 100) ?: 0
    val frac = level / 100f
    val onFill = MiniOsColors.inkOn(accent)
    val label = if (battery?.charging == true) tr("charging") else tr("battery")
    val numText = if (battery != null) "$level%" else "--"
    val small = hDp < 95f || wDp < 95f
    val numSize = if (small) 24 else 42
    val phase = rememberWavePhase(if (battery?.charging == true) 2200 else 3800)

    Box(Modifier.fillMaxSize().background(MiniOsColors.Surface)) {
        // Soft back crest wave for liquid depth
        if (frac > 0f) {
            Canvas(Modifier.fillMaxSize()) {
                val backWave = liquidWavePath(size.width, size.height, frac, -phase * 0.9f + 1.4f, if (small) 3.5.dp.toPx() else 5.5.dp.toPx(), cycles = 1.3f)
                drawPath(backWave, color = accent.copy(alpha = 0.42f))
            }
        }
        // Dark-background text layer (white ink)
        BatteryTileText(numText, label, battery?.charging == true, numSize, MiniOsColors.TextPrimary, MiniOsColors.TextMuted, small)
        // Front animated liquid wave layer (solid accent + pixel-clipped dark ink!)
        if (frac > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val wave = liquidWavePath(size.width, size.height, frac, phase, if (small) 3.dp.toPx() else 5.dp.toPx(), cycles = 1.5f)
                        clipPath(wave) {
                            drawRect(accent)
                            this@drawWithContent.drawContent()
                        }
                    }
            ) {
                BatteryTileText(numText, label, battery?.charging == true, numSize, onFill, onFill.copy(alpha = 0.78f), small)
            }
        }
    }
}

@Composable
private fun BatteryTileText(
    num: String,
    label: String,
    charging: Boolean,
    numSize: Int,
    primary: Color,
    secondary: Color,
    small: Boolean
) {
    Box(Modifier.fillMaxSize().padding(horizontal = if (small) 7.dp else 10.dp, vertical = if (small) 6.dp else 9.dp)) {
        BasicText(
            num,
            style = textStyle(numSize, FontWeight.Light, primary),
            maxLines = 1,
            modifier = Modifier.align(if (small) Alignment.TopStart else Alignment.CenterStart)
        )
        Row(
            Modifier.align(Alignment.BottomStart),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (charging && !small) {
                Glyph(Glyphs.bolt, secondary, 12.dp)
                Spacer(Modifier.width(3.dp))
            }
            BasicText(label, style = textStyle(if (small) 10 else 12, FontWeight.Normal, secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Mini OS Storage Treemap Tile:
 * Tall left accent block (Apps + free space), stacked right slate blocks (Media, Audio, Other).
 * Falls back cleanly to Free / Used treemap when Usage Access isn't granted.
 */
@Composable
fun MiniStorageTile(storage: StorageInfo?, accent: Color, wDp: Float, hDp: Float) {
    val context = LocalContext.current
    var split by remember { mutableStateOf<StorageSplit?>(null) }
    LaunchedEffect(storage?.totalBytes) {
        split = withContext(Dispatchers.IO) { StorageBreakdown.read(context) }
    }
    val onFill = MiniOsColors.inkOn(accent)
    val gap = 3.dp
    val small = wDp < 100f || hDp < 95f

    if (small) {
        // Compact 1x1 fallback: liquid fill showing free space
        val total = storage?.totalBytes?.coerceAtLeast(1L) ?: 1L
        val free = storage?.freeBytes ?: 0L
        val usedFrac = ((total - free).toFloat() / total).coerceIn(0f, 1f)
        BoxWithConstraints(Modifier.fillMaxSize().background(MiniOsColors.Surface)) {
            Box(Modifier.fillMaxWidth().height(maxHeight * usedFrac).align(Alignment.BottomCenter).background(accent))
            Column(Modifier.fillMaxSize().padding(7.dp), verticalArrangement = Arrangement.SpaceBetween) {
                BasicText(if (storage != null) fmtBytesShort(free) else "--", style = textStyle(15, FontWeight.Light, MiniOsColors.TextPrimary), maxLines = 1)
                BasicText(tr("free"), style = textStyle(10, color = if (usedFrac > 0.25f) onFill.copy(alpha = 0.8f) else MiniOsColors.TextMuted), maxLines = 1)
            }
        }
        return
    }

    val s = split
    if (s != null) {
        val rightTotal = (s.media + s.audio + s.other).coerceAtLeast(1L)
        val wMedia = (s.media.toFloat() / rightTotal).coerceIn(0.22f, 0.7f)
        val wAudio = (s.audio.toFloat() / rightTotal).coerceIn(0.16f, 0.45f)
        val wOther = (1f - wMedia - wAudio).coerceAtLeast(0.14f)
        Row(Modifier.fillMaxSize().background(MiniOsColors.ObsidianBg), horizontalArrangement = Arrangement.spacedBy(gap)) {
            Column(
                Modifier.weight(0.6f).fillMaxHeight().background(accent).padding(8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    BasicText(tr("Apps"), style = textStyle(11, FontWeight.SemiBold, onFill), maxLines = 1)
                    BasicText(fmtBytesShort(s.apps), style = textStyle(13, FontWeight.Light, onFill.copy(alpha = 0.88f)), maxLines = 1)
                }
                BasicText(
                    "${fmtBytesShort(s.free)} ${tr("free")}",
                    style = textStyle(11, FontWeight.SemiBold, onFill),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(Modifier.weight(0.4f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                TreemapCell(tr("Media"), fmtBytesShort(s.media), MiniOsColors.SurfaceAlt, Modifier.weight(wMedia))
                TreemapCell(tr("Audio"), fmtBytesShort(s.audio), MiniOsColors.Surface, Modifier.weight(wAudio))
                TreemapCell(tr("Other"), fmtBytesShort(s.other), MiniOsColors.SurfaceSub, Modifier.weight(wOther))
            }
        }
    } else {
        val total = storage?.totalBytes?.coerceAtLeast(1L) ?: 1L
        val free = storage?.freeBytes ?: 0L
        val used = (total - free).coerceAtLeast(0L)
        Row(Modifier.fillMaxSize().background(MiniOsColors.ObsidianBg), horizontalArrangement = Arrangement.spacedBy(gap)) {
            Column(
                Modifier.weight(0.6f).fillMaxHeight().background(accent).padding(8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    BasicText(tr("Storage"), style = textStyle(11, FontWeight.SemiBold, onFill), maxLines = 1)
                    BasicText(if (storage != null) fmtBytesShort(used) else "--", style = textStyle(14, FontWeight.Light, onFill), maxLines = 1)
                }
                BasicText(
                    if (storage != null) "${fmtBytesShort(free)} ${tr("free")}" else "",
                    style = textStyle(11, FontWeight.SemiBold, onFill),
                    maxLines = 1
                )
            }
            Column(Modifier.weight(0.4f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                TreemapCell(tr("free"), if (storage != null) fmtBytesShort(free) else "--", MiniOsColors.SurfaceAlt, Modifier.weight(1f))
                TreemapCell(tr("Total"), if (storage != null) fmtBytesShort(total) else "--", MiniOsColors.Surface, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TreemapCell(label: String, value: String, bg: Color, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().background(bg).padding(horizontal = 6.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.Top
    ) {
        BasicText(label, style = textStyle(10, FontWeight.Normal, MiniOsColors.TextMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(value, style = textStyle(11, FontWeight.Light, MiniOsColors.TextPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Mini OS Weather Tile:
 * Top temp + place, high + rain %, hourly rain-streak particle strip on Canvas, and dry/rain summary.
 */
@Composable
fun MiniWeatherTile(weather: WeatherNow?, fahrenheit: Boolean, hasPlace: Boolean, accent: Color, wDp: Float, hDp: Float) {
    if (weather == null) {
        Column(Modifier.fillMaxSize().background(MiniOsColors.Surface).padding(10.dp), verticalArrangement = Arrangement.SpaceBetween) {
            BasicText(tr("Weather"), style = textStyle(14, FontWeight.SemiBold, MiniOsColors.TextPrimary))
            BasicText(if (hasPlace) tr("Loading...") else tr("Pick a place in Win Settings"), style = textStyle(12, color = MiniOsColors.TextMuted), maxLines = 2)
        }
        return
    }
    val compact = hDp < 115f || wDp < 190f
    val hours = weather.hours.take(12)
    val maxRain = hours.maxOfOrNull { it.rain } ?: 0
    val dryIdx = hours.indexOfFirst { it.rain < 25 }
    val rainIdx = hours.indexOfFirst { it.rain >= 25 }
    val summary = when {
        rainIdx == 0 && dryIdx > 0 -> "${tr("Clear")} ~${hours[dryIdx].time.substringAfter('T').take(5)}"
        rainIdx > 0 -> "${tr("Rain")} ~${hours[rainIdx].time.substringAfter('T').take(5)}"
        maxRain >= 25 -> "${tr("Rain chance")} $maxRain%"
        else -> "${WeatherParser.temp(weather.maxC, fahrenheit)} / ${WeatherParser.temp(weather.minC, fahrenheit)}"
    }

    Column(Modifier.fillMaxSize().background(MiniOsColors.Surface).padding(horizontal = 12.dp, vertical = 9.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                BasicText(WeatherParser.temp(weather.tempC, fahrenheit), style = textStyle(if (compact) 28 else 36, FontWeight.Light, MiniOsColors.TextPrimary), maxLines = 1)
                BasicText(
                    listOf(weather.place, WeatherParser.describe(weather.code)).filter { it.isNotBlank() }.joinToString(", "),
                    style = textStyle(11, color = MiniOsColors.TextMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!compact) {
                Column(horizontalAlignment = Alignment.End) {
                    BasicText(WeatherParser.temp(weather.maxC, fahrenheit), style = textStyle(13, FontWeight.SemiBold, MiniOsColors.TextPrimary), maxLines = 1)
                    BasicText("$maxRain% ${tr("Rain").lowercase()}", style = textStyle(11, color = accent), maxLines = 1)
                }
            }
        }

        if (!compact && hours.isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            Canvas(Modifier.fillMaxWidth().height(34.dp)) {
                val n = hours.size
                val step = size.width / n.coerceAtLeast(1)
                hours.forEachIndexed { i, h ->
                    val cx = step * i + step / 2f
                    if (h.rain >= 25) {
                        val drops = when {
                            h.rain >= 70 -> 3
                            h.rain >= 45 -> 2
                            else -> 1
                        }
                        for (d in 0 until drops) {
                            val ox = cx + (d - (drops - 1) / 2f) * 5.dp.toPx()
                            val oy = 4.dp.toPx() + d * 8.dp.toPx()
                            drawLine(
                                color = accent.copy(alpha = 0.85f),
                                start = Offset(ox + 2.dp.toPx(), oy),
                                end = Offset(ox - 1.5.dp.toPx(), oy + 9.dp.toPx()),
                                strokeWidth = 2.dp.toPx()
                            )
                        }
                    } else {
                        drawCircle(
                            color = MiniOsColors.TextMuted.copy(alpha = 0.55f),
                            radius = 2.6.dp.toPx(),
                            center = Offset(cx, size.height / 2f),
                            style = Stroke(width = 1.3.dp.toPx())
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                hours.filterIndexed { i, _ -> i % 2 == 0 }.take(6).forEach { h ->
                    BasicText(h.time.substringAfter('T').take(2), style = textStyle(10, color = MiniOsColors.TextMuted), maxLines = 1)
                }
            }
            Spacer(Modifier.height(3.dp))
            BasicText(summary, style = textStyle(11, FontWeight.SemiBold, MiniOsColors.TextPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else if (compact) {
            Spacer(Modifier.weight(1f))
            BasicText(summary, style = textStyle(10, color = accent), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Mini OS Giant Stacked Lock Clock + Battery Fill Meter:
 * Full-screen bottom-up accent fill matching real battery %, splitting giant 2-row clock digits
 * cleanly between crisp white (unfilled obsidian area) and dark ink (filled accent area).
 */
/** Fixed top header on the Mini OS lock screen (date, event, battery %): stays still while the body slides up. */
@Composable
fun MiniOsLockHeader(
    now: Long,
    nextEventText: String?,
    battery: BatteryInfo?,
    showCharging: Boolean,
    lightBg: Boolean,
    hasPicture: Boolean,
    modifier: Modifier = Modifier
) {
    val locale = Locale.getDefault()
    val dateLine = SimpleDateFormat("EEEE, d MMMM", locale).format(Date(now))
    val primary = if (lightBg) Color.Black else MiniOsColors.TextPrimary
    val secondary = primary.copy(alpha = 0.72f)
    val bg = when {
        hasPicture -> if (lightBg) Color.White.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.45f)
        else -> MiniOsColors.ObsidianBg
    }
    Column(
        modifier
            .fillMaxWidth()
            .background(bg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 12.dp)
    ) {
        BasicText(dateLine, style = textStyle(19, FontWeight.Normal, primary), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!nextEventText.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            BasicText(nextEventText, style = textStyle(14, FontWeight.Normal, secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (showCharging && battery != null) {
            Spacer(Modifier.height(6.dp))
            val chg = if (battery.charging) " · ${tr("charging")}" else ""
            BasicText("${battery.level}%$chg", style = textStyle(13, FontWeight.SemiBold, secondary), maxLines = 1)
        }
    }
}

/** Sliding bottom body on the Mini OS lock screen: animated liquid wave fill + giant stacked clock digits. */
@Composable
fun MiniOsLockBody(
    now: Long,
    battery: BatteryInfo?,
    accent: Color,
    lightBg: Boolean,
    hasPicture: Boolean
) {
    val locale = Locale.getDefault()
    val hh = SimpleDateFormat("HH", locale).format(Date(now))
    val mm = SimpleDateFormat("mm", locale).format(Date(now))
    val level = battery?.level?.coerceIn(0, 100) ?: 50
    val frac = level / 100f
    val topInk = if (lightBg) Color.Black else MiniOsColors.TextPrimary
    val fillColor = if (hasPicture) accent.copy(alpha = 0.72f) else accent
    val fillInk = MiniOsColors.inkOn(accent)

    val phase = rememberWavePhase(if (battery?.charging == true) 2600 else 4400)
    Box(Modifier.fillMaxSize()) {
        if (frac > 0f) {
            Canvas(Modifier.fillMaxSize()) {
                val backWave = liquidWavePath(size.width, size.height, frac, -phase * 0.85f + 1.6f, 11.dp.toPx(), cycles = 1.25f)
                drawPath(backWave, color = fillColor.copy(alpha = 0.36f))
            }
        }
        MiniLockDigitsOnly(hh, mm, topInk)
        if (frac > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val wave = liquidWavePath(size.width, size.height, frac, phase, 9.dp.toPx(), cycles = 1.4f)
                        clipPath(wave) {
                            drawRect(fillColor)
                            this@drawWithContent.drawContent()
                        }
                    }
            ) {
                MiniLockDigitsOnly(hh, mm, fillInk)
            }
        }
    }
}

@Composable
private fun MiniLockDigitsOnly(hh: String, mm: String, primary: Color) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 24.dp)
    ) {
        val digitSize = (maxWidth.value * 0.56f).coerceIn(140f, 210f).sp
        val lineH = (maxWidth.value * 0.49f).coerceIn(124f, 186f).sp
        Column(
            Modifier.align(Alignment.BottomStart).padding(bottom = 78.dp),
            verticalArrangement = Arrangement.spacedBy((-8).dp)
        ) {
            BasicText(
                hh,
                style = TextStyle(fontFamily = Selawik, fontSize = digitSize, lineHeight = lineH, fontWeight = FontWeight.Light, color = primary),
                maxLines = 1,
                softWrap = false
            )
            BasicText(
                mm,
                style = TextStyle(fontFamily = Selawik, fontSize = digitSize, lineHeight = lineH, fontWeight = FontWeight.Light, color = primary),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/** Builds a smooth closed liquid wave region rising from the bottom to [levelFrac] (0..1). */
private fun liquidWavePath(w: Float, h: Float, levelFrac: Float, phase: Float, ampPx: Float, cycles: Float = 1.6f): Path {
    val path = Path()
    val f = levelFrac.coerceIn(0f, 1f)
    val baseY = h * (1f - f)
    val effAmp = if (f <= 0.01f || f >= 0.99f) 0f else ampPx
    val steps = 40
    path.moveTo(0f, h)
    for (i in 0..steps) {
        val x = w * i / steps
        val angle = (x / w.coerceAtLeast(1f)) * 2.0 * PI * cycles + phase
        val y = (baseY + sin(angle).toFloat() * effAmp).coerceIn(0f, h)
        path.lineTo(x, y)
    }
    path.lineTo(w, h)
    path.close()
    return path
}

/** Remember a smooth looping wave phase in radians (0..2PI). */
@Composable
private fun rememberWavePhase(durationMs: Int = 3400): Float {
    val inf = rememberInfiniteTransition(label = "liquidWave")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(durationMs, easing = LinearEasing), RepeatMode.Restart),
        label = "wavePhase"
    )
    return phase
}

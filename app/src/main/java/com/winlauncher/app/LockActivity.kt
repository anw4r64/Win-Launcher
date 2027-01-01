package com.winlauncher.app

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.winlauncher.app.core.LiveInfo
import com.winlauncher.app.core.LockScreen
import com.winlauncher.app.core.tr
import com.winlauncher.app.data.Prefs
import com.winlauncher.app.service.NotifItem
import com.winlauncher.app.service.NotificationHub
import com.winlauncher.app.ui.Glyph
import com.winlauncher.app.ui.MiniOsColors
import com.winlauncher.app.ui.MiniOsLockBody
import com.winlauncher.app.ui.MiniOsLockHeader
import com.winlauncher.app.ui.Glyphs
import com.winlauncher.app.ui.textStyle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * The Windows Phone 8.1 lock screen, shown in front of the phone's own (see [LockScreen]). The whole screen is a
 * curtain: it follows the finger up, flies away past a third of the screen (or on a quick flick) and drops back
 * with a small bounce otherwise; a tap makes it jump a little. Once it is gone the phone's own fingerprint, face
 * or PIN takes over. A fingerprint or face unlock while it shows lifts it away by itself.
 */
class LockActivity : ComponentActivity() {
    private lateinit var live: LiveInfo
    private lateinit var weather: com.winlauncher.app.core.WeatherRepository
    private val curtain = Animatable(0f)
    /** Bumped to make the curtain fly away (an unlock happened behind it) or come back down (a new lock). */
    private var liftSignal by mutableIntStateOf(0)
    private var resetSignal by mutableIntStateOf(0)
    private var dropSignal by mutableIntStateOf(0)
    /** The phone's own lock was on when this screen came up: only then does an unlock behind it lift it away. */
    private var keyguardShown = false
    /** Notification currently being replied to inline on the lock screen. */
    private var replyKey by mutableStateOf<String?>(null)
    /** Pending notification to open once the lock screen lifts (and phone keyguard unlocks if needed). */
    private var pendingOpenIntent: PendingIntent? = null
    private var pendingOpenPackage: String? = null

    private val presentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Unlocked behind the curtain (fingerprint, face, smart lock): it lifts away
            if (intent.action == Intent.ACTION_USER_PRESENT && keyguardShown) liftSignal++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLock()
        live = LiveInfo(applicationContext)
        weather = com.winlauncher.app.core.WeatherRepository(applicationContext)
        // Back closes an open inline reply box; otherwise does nothing on the lock screen
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (replyKey != null) replyKey = null
            }
        })
        androidx.core.content.ContextCompat.registerReceiver(this, presentReceiver, IntentFilter(Intent.ACTION_USER_PRESENT), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        val prefs = Prefs(this)
        val look = loadLook(prefs)
        // Dark status bar icons over a light picture
        val clear = android.graphics.Color.TRANSPARENT
        val miniLightBottom = prefs.miniOsLock && (live.battery?.level ?: 50) >= 12 && Color(prefs.accent).luminance() > 0.36f
        enableEdgeToEdge(
            if (look.topLight && (!prefs.miniOsLock || look.picture != null)) SystemBarStyle.light(clear, clear) else SystemBarStyle.dark(clear),
            if (look.bottomLight || miniLightBottom) SystemBarStyle.light(clear, clear) else SystemBarStyle.dark(clear)
        )
        setContent {
            LockContent(
                live = live, picture = look.picture, accent = Color(prefs.accent),
                bottomLight = look.bottomLight, topLight = look.topLight, appIcons = prefs.lockIcons == "apps",
                showMusic = prefs.lockMusic, showEvent = prefs.lockEvent, showCounts = prefs.lockCounts,
                weather = if (prefs.lockWeather) weather else null, showSteps = prefs.lockSteps, showCharging = prefs.lockCharging, showAlarm = prefs.lockAlarm, miniOsLock = prefs.miniOsLock,
                curtain = curtain, liftSignal = liftSignal, resetSignal = resetSignal, dropSignal = dropSignal,
                replyKey = replyKey,
                onReplyKeyChange = { replyKey = it },
                onOpenNotification = { item ->
                    pendingOpenIntent = item.intent
                    pendingOpenPackage = item.packageName
                    replyKey = null
                    liftSignal++
                },
                onGone = ::afterLift
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The screen went off again: the curtain is down, ready
        replyKey = null
        pendingOpenIntent = null
        pendingOpenPackage = null
        resetSignal++
    }

    override fun onStart() {
        super.onStart()
        com.winlauncher.app.core.GlobalStatusBar.setLockVisible(true)
        live.start()
        // The weather tile's forecast, fetched again only if it is old (as the tile does)
        if (Prefs(this).lockWeather && weather.hasPlace) lifecycleScope.launch { runCatching { weather.refresh() } }
    }

    override fun onResume() {
        super.onResume()
        keyguardShown = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
    }

    override fun onStop() {
        live.stop()
        com.winlauncher.app.core.GlobalStatusBar.setLockVisible(false)
        super.onStop()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(presentReceiver) }
        super.onDestroy()
    }

    /** The curtain is up: the phone's own lock takes over, or, if already unlocked, the lock screen just goes. */
    private fun afterLift() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km == null || !km.isKeyguardLocked) { done(); return }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { done() }
            // Backed out of the PIN: the curtain comes back down
            override fun onDismissCancelled() {
                pendingOpenIntent = null
                pendingOpenPackage = null
                dropSignal++
            }
            override fun onDismissError() {
                pendingOpenIntent = null
                pendingOpenPackage = null
                dropSignal++
            }
        })
    }

    private fun done() {
        val pi = pendingOpenIntent
        val pkg = pendingOpenPackage
        pendingOpenIntent = null
        pendingOpenPackage = null
        if (pi != null) {
            runCatching {
                val opts = if (Build.VERSION.SDK_INT >= 34) {
                    @Suppress("DEPRECATION") val mode = ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(mode).toBundle()
                } else null
                pi.send(this, 0, null, null, null, null, opts)
            }.onFailure {
                if (pkg != null) runCatching {
                    packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let(::startActivity)
                }
            }
        } else if (pkg != null) {
            runCatching {
                packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let(::startActivity)
            }
        }
        LockScreen.markUnlocked()
        finish()
        noTransition()
    }

    @Suppress("DEPRECATION")
    private fun showOverLock() {
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
    }

    @Suppress("DEPRECATION")
    private fun noTransition() = overridePendingTransition(0, 0)

    /**
     * The Start photo, a photo picked for the lock screen, or none (accent colour), sized to the screen; and whether
     * its top and bottom are light, so the time, date and status bar turn black over a light picture.
     */
    private fun loadLook(prefs: Prefs): LockLook {
        val accentLight = isLight(Color(prefs.accent))
        val accentOnly = LockLook(null, accentLight, accentLight)
        val file = when (prefs.lockPicture) {
            "own" -> LockScreen.ownPhoto(this).takeIf { it.exists() } ?: File(filesDir, "start_photo.jpg")
            "accent" -> return accentOnly
            else -> File(filesDir, "start_photo.jpg")
        }
        if (!file.exists()) return accentOnly
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            val target = maxOf(resources.displayMetrics.heightPixels, 1)
            var sample = 1
            while (bounds.outHeight / (sample * 2) >= target) sample *= 2
            val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 })
                ?: return accentOnly
            // The part of the picture the screen shows (it is cropped to the screen's shape), measured small
            val screen = resources.displayMetrics
            val screenRatio = screen.widthPixels.toFloat() / maxOf(screen.heightPixels, 1)
            val shownW = minOf(bitmap.width.toFloat(), bitmap.height * screenRatio).toInt().coerceAtLeast(1)
            val shown = Bitmap.createBitmap(bitmap, (bitmap.width - shownW) / 2, 0, shownW, bitmap.height)
            val small = Bitmap.createScaledBitmap(shown, 24, 48, true)
            LockLook(bitmap.asImageBitmap(), brightness(small, 0.55f, 1f) > LIGHT, brightness(small, 0f, 0.12f) > LIGHT)
        }.getOrDefault(accentOnly)
    }

    /** Average brightness (0 dark to 1 white) of a band of rows, from [from] to [to] of the height. */
    private fun brightness(b: Bitmap, from: Float, to: Float): Float {
        var sum = 0.0
        var n = 0
        for (y in (b.height * from).toInt() until (b.height * to).toInt().coerceAtMost(b.height)) {
            for (x in 0 until b.width) {
                val c = b.getPixel(x, y)
                sum += (0.2126 * android.graphics.Color.red(c) + 0.7152 * android.graphics.Color.green(c) + 0.0722 * android.graphics.Color.blue(c)) / 255.0
                n++
            }
        }
        return if (n == 0) 0f else (sum / n).toFloat()
    }

    private fun isLight(c: Color) = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue > LIGHT

}

/** The picture, and whether its bottom (time, date) and top (status bar, music) are light. */
private class LockLook(val picture: ImageBitmap?, val bottomLight: Boolean, val topLight: Boolean)

/** Above this brightness the text turns black. Fairly high: the shade at the bottom already helps white text. */
private const val LIGHT = 0.62f

private val FlyEase = CubicBezierEasing(0.3f, 0.6f, 0.4f, 1f)
private val FallEase = CubicBezierEasing(0.5f, 0f, 0.75f, 0f)
private val SettleEase = CubicBezierEasing(0.25f, 0.6f, 0.5f, 1f)
private val JumpEase = CubicBezierEasing(0.2f, 0.8f, 0.3f, 1f)
private val DropEase = CubicBezierEasing(0.6f, 0f, 0.8f, 0.3f)
private val LandEase = CubicBezierEasing(0.2f, 0.7f, 0.4f, 1f)
private val HopEase = CubicBezierEasing(0.5f, 0f, 0.8f, 0.4f)

@Composable
private fun LockContent(
    live: LiveInfo,
    picture: ImageBitmap?,
    accent: Color,
    bottomLight: Boolean,
    topLight: Boolean,
    appIcons: Boolean,
    showMusic: Boolean,
    showEvent: Boolean,
    showCounts: Boolean,
    weather: com.winlauncher.app.core.WeatherRepository?,
    showSteps: Boolean,
    showCharging: Boolean,
    showAlarm: Boolean,
    miniOsLock: Boolean,
    curtain: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    liftSignal: Int,
    resetSignal: Int,
    dropSignal: Int,
    replyKey: String?,
    onReplyKeyChange: (String?) -> Unit,
    onOpenNotification: (NotifItem) -> Unit,
    onGone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val h = constraints.maxHeight.toFloat()
        val bodyH = remember { floatArrayOf(0f) }
        fun liftH(): Float = if (miniOsLock && bodyH[0] > 0f) bodyH[0] else h
        val bounce = with(density) { 14.dp.toPx() }
        var gone by remember { mutableStateOf(false) }

        fun flyAway(velocity: Float = 0f) {
            if (gone) return
            gone = true
            scope.launch {
                curtain.animateTo(-liftH(), tween(260, easing = FlyEase), initialVelocity = velocity.coerceAtMost(0f))
                onGone()
            }
        }
        fun dropBack() {
            scope.launch {
                val from = curtain.value
                val up = minOf(-bounce, from * 0.12f)
                curtain.animateTo(0f, keyframes {
                    durationMillis = 520
                    from at 0 using FallEase
                    0f at 322 using SettleEase
                    up at 416 using FallEase
                })
            }
        }
        fun tapBounce() {
            scope.launch {
                curtain.snapTo(0f)
                curtain.animateTo(0f, keyframes {
                    durationMillis = 620
                    0f at 0 using JumpEase
                    -h * 0.14f at 205 using DropEase
                    0f at 446 using LandEase
                    -bounce * 0.7f at 533 using HopEase
                })
            }
        }

        LaunchedEffect(liftSignal) { if (liftSignal > 0) flyAway() }
        // A new lock (the screen went off again): the curtain is simply down
        LaunchedEffect(resetSignal) {
            if (resetSignal == 0) return@LaunchedEffect
            gone = false
            curtain.snapTo(0f)
        }
        // Backed out of the phone's PIN: the curtain falls back with its bounce
        LaunchedEffect(dropSignal) {
            if (dropSignal == 0) return@LaunchedEffect
            gone = false
            curtain.snapTo(-liftH())
            dropBack()
        }

        val context = androidx.compose.ui.platform.LocalContext.current
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                delay(60_000L - now % 60_000L + 50L)
            }
        }
        val song = live.nowPlaying
        val songKey = song?.let { "${it.packageName}|${it.title}" }
        var dismissedSong by remember { mutableStateOf(LockScreen.dismissedSong) }
        val musicVisible = showMusic && song != null && songKey != dismissedSong
        val dragModifier = Modifier
            .semantics {
                contentDescription = tr("Lock screen. Swipe up to unlock.")
                onClick(label = tr("Unlock")) { flyAway(); true }
            }
            .pointerInput(h, replyKey, miniOsLock) {
                val slop = viewConfiguration.touchSlop
                val flick = 450.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (gone || replyKey != null) return@awaitEachGesture
                    scope.launch { curtain.stop() }
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var travelled = 0f
                    var pos = curtain.value
                    var dragging = false
                    var tapTaken = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!change.pressed) { tapTaken = change.isConsumed; break }
                        val delta = change.positionChange()
                        val dy = delta.y
                        travelled += dy
                        if (!dragging && abs(travelled) > slop && abs(travelled) > abs(delta.x) * 1.4f) dragging = true
                        if (dragging) {
                            change.consume()
                            val maxLift = liftH()
                            pos = (pos + dy).coerceIn(-maxLift, 0f)
                            val next = pos
                            scope.launch { curtain.snapTo(next) }
                        }
                    }
                    val speed = tracker.calculateVelocity().y
                    val threshold = liftH() / 5f
                    when {
                        !dragging -> if (!tapTaken) tapBounce()
                        -pos > threshold || speed < -flick -> flyAway(speed)
                        else -> dropBack()
                    }
                }
            }

        if (miniOsLock) {
            val ev = live.nextEvent
            val evText = if (showEvent && ev != null && ev.startMs - now < 24 * 3600_000L && (ev.endMs > now || ev.allDay)) {
                "${ev.title} · ${eventWhen(context, ev.startMs, ev.endMs, ev.allDay, ev.location, now)}"
            } else null
            // Top header stays stationary above the clip line; only the bottom section scrolls up to unlock.
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth()) {
                    MiniOsLockHeader(
                        now = now,
                        nextEventText = evText,
                        battery = live.battery,
                        showCharging = showCharging,
                        lightBg = bottomLight && picture != null,
                        hasPicture = picture != null
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = musicVisible,
                        enter = slideInVertically(tween(320)) { -it },
                        exit = slideOutVertically(tween(220)) { -it },
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        if (song != null) MusicStrip(live, song.title, song.artist, song.playing, topLight) {
                            LockScreen.dismissedSong = songKey
                            dismissedSong = songKey
                        }
                    }
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .onSizeChanged { bodyH[0] = it.height.toFloat() }
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { translationY = curtain.value }
                            .background(if (picture != null) Color.Transparent else MiniOsColors.ObsidianBg)
                            .then(dragModifier)
                    ) {
                        if (picture != null) {
                            Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        MiniOsLockBody(
                            now = now,
                            battery = live.battery,
                            accent = accent,
                            lightBg = bottomLight && picture != null,
                            hasPicture = picture != null
                        )
                        LockFaceBody(
                            now = now,
                            live = live,
                            showEvent = showEvent,
                            showCounts = showCounts,
                            ink = if (bottomLight) Color.Black else Color.White,
                            bottomLight = bottomLight,
                            appIcons = appIcons,
                            weather = weather,
                            showSteps = showSteps,
                            showCharging = showCharging,
                            accent = accent,
                            showAlarm = showAlarm,
                            miniOsLock = true,
                            musicVisible = false,
                            replyKey = replyKey,
                            onReplyKeyChange = onReplyKeyChange,
                            onOpenNotification = onOpenNotification
                        )
                    }
                }
            }
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = curtain.value }
                    .background(Color.Black)
                    .then(dragModifier)
            ) {
                if (picture != null) {
                    Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Box(Modifier.fillMaxSize().background(accent))
                }
                val shade = if (bottomLight) Color.White else Color.Black
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 0.8f to shade.copy(alpha = 0.35f), 1f to shade.copy(alpha = 0.5f))))
                Box(Modifier.fillMaxSize()) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = musicVisible,
                        enter = slideInVertically(tween(320)) { -it },
                        exit = slideOutVertically(tween(220)) { -it },
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        if (song != null) MusicStrip(live, song.title, song.artist, song.playing, topLight) {
                            LockScreen.dismissedSong = songKey
                            dismissedSong = songKey
                        }
                    }
                    LockFaceBody(
                        now = now,
                        live = live,
                        showEvent = showEvent,
                        showCounts = showCounts,
                        ink = if (bottomLight) Color.Black else Color.White,
                        bottomLight = bottomLight,
                        appIcons = appIcons,
                        weather = weather,
                        showSteps = showSteps,
                        showCharging = showCharging,
                        accent = accent,
                        showAlarm = showAlarm,
                        miniOsLock = false,
                        musicVisible = musicVisible,
                        replyKey = replyKey,
                        onReplyKeyChange = onReplyKeyChange,
                        onOpenNotification = onOpenNotification
                    )
                }
            }
        }
    }
}

@Composable
private fun LockFaceBody(
    now: Long,
    live: LiveInfo, showEvent: Boolean, showCounts: Boolean, ink: Color, bottomLight: Boolean, appIcons: Boolean,
    weather: com.winlauncher.app.core.WeatherRepository?, showSteps: Boolean, showCharging: Boolean, accent: Color, showAlarm: Boolean,
    miniOsLock: Boolean, musicVisible: Boolean,
    replyKey: String?, onReplyKeyChange: (String?) -> Unit, onOpenNotification: (NotifItem) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val locale = Locale.getDefault()
    val time = SimpleDateFormat(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm", locale).format(Date(now))
    val weekday = SimpleDateFormat("EEEE", locale).format(Date(now))
    val day = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale).format(Date(now))

    Box(Modifier.fillMaxSize()) {
        val allItems by NotificationHub.items.collectAsState()
        val notifs = remember(allItems, context.packageName) {
            allItems.filter { it.packageName != context.packageName && !it.media }.take(20)
        }
        val density = LocalDensity.current
        val imeOpen = WindowInsets.ime.getBottom(density) > 0
        var showNotifs by remember { mutableStateOf(true) }

        // If the notification being replied to disappears (sent or dismissed), close reply mode
        LaunchedEffect(notifs, replyKey) {
            if (replyKey != null && notifs.none { it.key == replyKey }) onReplyKeyChange(null)
        }

        Column(
            Modifier
                .fillMaxSize()
                .then(if (miniOsLock) Modifier else Modifier.windowInsetsPadding(WindowInsets.statusBars))
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding()
                .padding(
                    start = 22.dp,
                    end = 22.dp,
                    top = if (miniOsLock) 10.dp else (if (musicVisible) 118.dp else 20.dp),
                    bottom = if (imeOpen) 12.dp else 32.dp
                ),
            verticalArrangement = if (miniOsLock && !imeOpen) Arrangement.SpaceBetween else Arrangement.Bottom
        ) {
            if ((showNotifs || replyKey != null) && notifs.isNotEmpty()) {
                val visibleNotifs = if (replyKey != null) {
                    notifs.filter { it.key == replyKey }.ifEmpty { notifs }
                } else notifs
                if (miniOsLock && replyKey == null) {
                    // Single horizontal swipeable row placed cleanly right below the battery % line!
                    val pagerState = rememberPagerState(pageCount = { visibleNotifs.size })
                    Column(Modifier.fillMaxWidth()) {
                        HorizontalPager(
                            state = pagerState,
                            pageSpacing = 10.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) { page ->
                            val item = visibleNotifs[page]
                            LockNotifCard(
                                item = item,
                                now = now,
                                ink = Color(0xFFF3F6FA),
                                lightBg = false,
                                accent = accent,
                                appIcons = appIcons,
                                replying = false,
                                compact = true,
                                onStartReply = { onReplyKeyChange(item.key) },
                                onCloseReply = { onReplyKeyChange(null) },
                                onOpen = { onOpenNotification(item) },
                                onDismiss = { NotificationHub.dismiss(item.key) }
                            )
                        }
                        if (visibleNotifs.size > 1) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    val dots = minOf(visibleNotifs.size, 8)
                                    val activeDot = pagerState.currentPage.coerceIn(0, dots - 1)
                                    repeat(dots) { idx ->
                                        Box(
                                            Modifier
                                                .size(width = if (idx == activeDot) 14.dp else 5.dp, height = 5.dp)
                                                .clip(CircleShape)
                                                .background(if (idx == activeDot) accent else Color.White.copy(alpha = 0.4f))
                                        )
                                    }
                                }
                                BasicText(
                                    "${pagerState.currentPage + 1} / ${visibleNotifs.size}",
                                    style = textStyle(11, FontWeight.SemiBold, Color.White.copy(alpha = 0.8f))
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)
                    ) {
                        items(visibleNotifs, key = { it.key }) { item ->
                            LockNotifCard(
                                item = item,
                                now = now,
                                ink = if (miniOsLock) Color(0xFFF3F6FA) else ink,
                                lightBg = if (miniOsLock) false else bottomLight,
                                accent = accent,
                                appIcons = appIcons,
                                replying = replyKey == item.key,
                                compact = false,
                                onStartReply = { onReplyKeyChange(item.key) },
                                onCloseReply = { onReplyKeyChange(null) },
                                onOpen = { onOpenNotification(item) },
                                onDismiss = {
                                    if (replyKey == item.key) onReplyKeyChange(null)
                                    NotificationHub.dismiss(item.key)
                                }
                            )
                        }
                    }
                }
                if (!imeOpen && !miniOsLock) Spacer(Modifier.height(14.dp))
            } else if (miniOsLock && !imeOpen) {
                Spacer(Modifier.height(1.dp))
            }

            if (!imeOpen && !miniOsLock) {
                BasicText(time, style = lockText(92, FontWeight.ExtraLight, ink))
                val battery = live.battery
                if (showCharging && battery != null && battery.charging) ChargingLine(live, battery.level, battery.full, now, ink)
                BasicText(weekday, style = lockText(21, FontWeight.Light, ink))
                BasicText(day, style = lockText(21, FontWeight.Light, ink))
                // The next alarm, when it rings within a day
                val alarmAt = live.nextAlarmMs
                val alarm = if (showAlarm && alarmAt != null && alarmAt > now && alarmAt - now < 24 * 3600_000L)
                    SimpleDateFormat(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm a", locale).format(Date(alarmAt)) else null
                WeatherSteps(weather, if (showSteps) live.stepsToday else null, alarm, ink)
                val event = live.nextEvent
                if (showEvent && event != null && event.startMs - now < 24 * 3600_000L && (event.endMs > now || event.allDay)) {
                    Spacer(Modifier.height(14.dp))
                    BasicText(event.title, style = lockText(15, FontWeight.SemiBold, ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(eventWhen(context, event.startMs, event.endMs, event.allDay, event.location, now), style = lockText(15, color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (showCounts) Counts(ink, appIcons, onToggle = { if (replyKey == null) showNotifs = !showNotifs })
            } else if (!imeOpen && miniOsLock && showCounts) {
                val lvl = live.battery?.level ?: 50
                val cInk = if (lvl >= 12) MiniOsColors.inkOn(accent) else MiniOsColors.TextPrimary
                Counts(cInk, appIcons, onToggle = { if (replyKey == null) showNotifs = !showNotifs })
            }
        }

        // While charging: a thin bar near the bottom, filled to the charge in the accent colour. Kept above the gesture
        // bar and in from the sides (as far as the text), so rounded corners and curved edges do not hide its ends.
        val battery = live.battery
        if (showCharging && battery != null && battery.charging) {
            val pill = androidx.compose.foundation.shape.RoundedCornerShape(50)
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = 22.dp, end = 22.dp, bottom = 14.dp)
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(pill)
                    .background(ink.copy(alpha = 0.25f))
            ) {
                Box(Modifier.fillMaxWidth(battery.level.coerceIn(0, 100) / 100f).height(4.dp).clip(pill).background(if (accent == ink) ink else accent))
            }
        }
    }
}

/** "Charging · 78% · full in 45 min" under the time, as long as the phone is plugged in. */
@Composable
private fun ChargingLine(live: LiveInfo, level: Int, full: Boolean, now: Long, ink: Color) {
    // Read again each minute, with the clock
    val left = remember(now, level) { live.chargeTimeLeftMs() }
    val text = when {
        full || level >= 100 -> tr("Charged") + " · 100%"
        left > 0 -> {
            val mins = ((left + 59_999) / 60_000).toInt()
            val span = if (mins >= 60) tr("{0} h {1} min", mins / 60, mins % 60) else tr("{0} min", mins)
            tr("Charging") + " · $level% · " + tr("full in {0}", span)
        }
        else -> tr("Charging") + " · $level%"
    }
    Row(Modifier.padding(top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(Glyphs.bolt, ink, 18.dp)
        Spacer(Modifier.width(6.dp))
        BasicText(text, style = lockText(15, color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One short row under the date: "13° Cloudy" and "6,240 steps", each only when there is something to show. */
@Composable
private fun WeatherSteps(weather: com.winlauncher.app.core.WeatherRepository?, steps: Int?, alarm: String?, ink: Color) {
    // Only a recent forecast (the weather tile refreshes it; an old one would be wrong)
    val fresh = weather != null && System.currentTimeMillis() - weather.fetchedAt < 6 * 3600_000L
    val now = if (fresh) weather?.weather else null
    val fahrenheit = weather?.fahrenheit == true
    if (now == null && steps == null && alarm == null) return
    Spacer(Modifier.height(12.dp))
    val items = buildList<Pair<androidx.compose.ui.graphics.vector.ImageVector, String>> {
        if (now != null) {
            val parser = com.winlauncher.app.core.WeatherParser
            val sky = parser.describe(now.code)
            // With all three in the row, a long word for the sky goes: the icon says it
            val full = steps == null || alarm == null || sky.length <= 8
            add(skyIcon(now.code) to parser.temp(now.tempC, fahrenheit) + if (full) " $sky" else "")
        }
        if (steps != null) add(Glyphs.steps to tr("{0} steps", java.text.NumberFormat.getIntegerInstance().format(steps)))
        if (alarm != null) add(Glyphs.clock to alarm)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        items.forEachIndexed { i, (icon, text) ->
            if (i > 0) Spacer(Modifier.width(16.dp))
            Glyph(icon, ink, 20.dp)
            Spacer(Modifier.width(6.dp))
            BasicText(text, style = lockText(15, color = ink), maxLines = 1, softWrap = false)
        }
    }
}

/** The lock screen's text: white text gets a soft shadow so it stays clear on busy or mid-tone pictures. */
private fun lockText(size: Int, weight: FontWeight = FontWeight.Normal, color: Color) =
    textStyle(size, weight, color).let {
        if (color.red > 0.9f && color.green > 0.9f && color.blue > 0.9f) it.copy(shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), androidx.compose.ui.geometry.Offset(0f, 2f), 8f)) else it
    }

/** The launcher's line icon for a weather code (Open-Meteo / WMO). */
private fun skyIcon(code: Int) = when (code) {
    0, 1 -> Glyphs.sun
    in 51..67, in 80..82, in 95..99 -> Glyphs.rain
    else -> Glyphs.cloud
}

/** "12:00 - 14:00, Boathouse", with "tomorrow" in front when it is not today. */
private fun eventWhen(context: Context, start: Long, end: Long, allDay: Boolean, location: String, now: Long): String {
    val fmt = SimpleDateFormat(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm a", Locale.getDefault())
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val on = Calendar.getInstance().apply { timeInMillis = start }
    val sameDay = today.get(Calendar.YEAR) == on.get(Calendar.YEAR) && today.get(Calendar.DAY_OF_YEAR) == on.get(Calendar.DAY_OF_YEAR)
    val whenText = if (allDay) tr("all day") else if (end > start) "${fmt.format(Date(start))} - ${fmt.format(Date(end))}" else fmt.format(Date(start))
    val text = if (sameDay || start <= now) whenText else tr("tomorrow") + " " + whenText
    return if (location.isBlank()) text else "$text, $location"
}

/** One app's mark in the quick status row: a white line icon, the app's own one-colour icon, or its full icon. */
private class QuickIcon(val glyph: androidx.compose.ui.graphics.vector.ImageVector? = null, val mono: ImageBitmap? = null, val full: ImageBitmap? = null)

/**
 * White icons, as on Windows Phone: messages, mail, calendar and calls get the launcher's own line icons; other apps
 * the icon they show in the status bar, else their one-colour icon (the one Android 13 uses for themed icons), else a
 * chat bubble for chat apps or a bell.
 */
private fun quickIcon(context: Context, pkg: String, appIcons: Boolean): QuickIcon {
    val pm = context.packageManager
    if (appIcons) return QuickIcon(full = runCatching { pm.getApplicationIcon(pkg).toBitmap(64, 64).asImageBitmap() }.getOrNull())
    val sms = runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
    val dialer = runCatching { context.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
    val name = pkg.lowercase()
    when {
        pkg == sms || name.contains("messaging") || name.contains(".mms") || name.contains(".sms") -> return QuickIcon(Glyphs.message)
        pkg == dialer || name.contains("dialer") || name.endsWith(".phone") -> return QuickIcon(Glyphs.phone)
        name.contains("mail") || name == "com.google.android.gm" || name.contains("outlook") -> return QuickIcon(Glyphs.mail)
        name.contains("calendar") -> return QuickIcon(Glyphs.calendar)
    }
    // The app's own status bar icon: what Android shows for it at the top of the screen, already one colour
    val small = runCatching {
        NotificationHub.smallIcon(pkg)?.loadDrawable(context)?.let { d ->
            val size = 64
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, size, size)
            d.draw(android.graphics.Canvas(bitmap))
            bitmap.takeIf { isMask(it) }?.asImageBitmap()
        }
    }.getOrNull()
    if (small != null) return QuickIcon(mono = small)
    if (Build.VERSION.SDK_INT >= 33) {
        val mono = runCatching {
            val icon = pm.getApplicationIcon(pkg) as? android.graphics.drawable.AdaptiveIconDrawable
            icon?.monochrome?.let { layer ->
                val size = 96
                val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                // The layer is drawn larger: its icon sits in the middle two thirds
                val pad = size / 4
                layer.setBounds(-pad, -pad, size + pad, size + pad)
                layer.draw(android.graphics.Canvas(bitmap))
                bitmap.takeIf { isMask(it) }?.asImageBitmap()
            }
        }.getOrNull()
        if (mono != null) return QuickIcon(mono = mono)
    }
    // No one-colour icon that works in white: the app's own icon tells you more than a bell would
    val full = runCatching { pm.getApplicationIcon(pkg).toBitmap(64, 64).asImageBitmap() }.getOrNull()
    if (full != null) return QuickIcon(full = full)
    val social = runCatching { pm.getApplicationInfo(pkg, 0).category == android.content.pm.ApplicationInfo.CATEGORY_SOCIAL }.getOrDefault(false)
    return QuickIcon(if (social) Glyphs.chat else Glyphs.bell)
}

/**
 * True when [b] is a real one-colour icon: a shape on a see-through background. Some apps give a full-colour picture
 * as their status bar icon, which turns into a plain white box once it is tinted white; those are left out.
 */
private fun isMask(b: Bitmap): Boolean {
    var solid = 0
    val total = b.width * b.height
    for (y in 0 until b.height) for (x in 0 until b.width) if (android.graphics.Color.alpha(b.getPixel(x, y)) > 128) solid++
    val share = solid.toFloat() / total
    return share in 0.03f..0.6f
}

/** Quick status, as on Windows Phone: the apps with unread notifications, each with its count. */
@Composable
private fun Counts(ink: Color, appIcons: Boolean, onToggle: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val counts by NotificationHub.counts.collectAsState()
    val top = counts.filter { it.value > 0 && it.key != context.packageName }.entries.sortedByDescending { it.value }.take(5)
    if (top.isEmpty()) return
    Spacer(Modifier.height(16.dp))
    Row(
        Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onToggle),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        top.forEach { (pkg, n) ->
            val icon = remember(pkg, appIcons) { quickIcon(context, pkg, appIcons) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    icon.glyph != null -> Glyph(icon.glyph, ink, 20.dp)
                    icon.mono != null -> Image(icon.mono, null, Modifier.size(22.dp), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(ink))
                    icon.full != null -> Image(icon.full, null, Modifier.size(20.dp))
                }
                Spacer(Modifier.width(6.dp))
                BasicText(if (n > 99) "99+" else n.toString(), style = lockText(15, color = ink))
            }
        }
    }
}

/**
 * The song playing, as on Windows Phone 8.1: no strip and no album art, just three ring buttons with the artist and
 * the song under them, straight on the picture (black over a light picture). An X at the side closes it.
 */
@Composable
private fun MusicStrip(live: LiveInfo, title: String, artist: String, playing: Boolean, light: Boolean, onClose: () -> Unit) {
    val ink = if (light) Color.Black else Color.White
    Column(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 22.dp, end = 12.dp, top = 18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RingButton(Glyphs.prev, tr("Previous"), ink) { live.skip(false) }
            Spacer(Modifier.width(22.dp))
            RingButton(if (playing) Glyphs.pause else Glyphs.play, if (playing) tr("Pause") else tr("Play"), ink) { live.playPause() }
            Spacer(Modifier.width(22.dp))
            RingButton(Glyphs.next, tr("Next"), ink) { live.skip(true) }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(40.dp)
                    .semantics { contentDescription = tr("Close") }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        com.winlauncher.app.core.Haptics.play(com.winlauncher.app.core.Feel.Tick, com.winlauncher.app.core.HapticArea.Music)
                        onClose()
                    },
                contentAlignment = Alignment.Center
            ) { Glyph(Glyphs.close, ink.copy(alpha = 0.7f), 14.dp) }
        }
        Spacer(Modifier.height(12.dp))
        val top = artist.ifBlank { title }
        BasicText(top, style = lockText(17, FontWeight.SemiBold, ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (artist.isNotBlank()) BasicText(title, style = lockText(16, color = ink.copy(alpha = 0.85f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RingButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, ink: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .border(2.dp, ink, CircleShape)
            .semantics { contentDescription = description }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Glyph(icon, ink, 17.dp) }
}


private fun lockAgoText(ms: Long, now: Long): String {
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
 * Flat Metro-style notification card on the lock screen.
 * Tapping a replyable notification opens an inline reply field directly on the lock screen;
 * tapping a non-reply notification (or the open icon) lifts the curtain and opens the app.
 */
@Composable
private fun LockNotifCard(
    item: NotifItem,
    now: Long,
    ink: Color,
    lightBg: Boolean,
    accent: Color,
    appIcons: Boolean,
    replying: Boolean,
    compact: Boolean = false,
    onStartReply: () -> Unit,
    onCloseReply: () -> Unit,
    onOpen: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val icon = remember(item.packageName, appIcons) { quickIcon(context, item.packageName, appIcons) }
    val appName = remember(item.packageName) {
        runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(item.packageName, 0)).toString()
        }.getOrNull()
    }
    val cardBg = if (lightBg) Color.White.copy(alpha = 0.85f) else Color(0xEE181C22)
    val barColor = accent
    var replyText by remember(item.key) { mutableStateOf("") }
    var sendFailed by remember(item.key) { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(replying) {
        if (replying) {
            delay(80L)
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }

    fun sendReply() {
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

    val cardShape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(cardShape)
            .background(cardBg)
            .border(1.dp, if (lightBg) Color.Black.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.12f), cardShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                when {
                    item.canReply && !replying -> onStartReply()
                    !item.canReply -> onOpen()
                }
            }
    ) {
        Box(
            Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(barColor)
        )
        Column(
            Modifier
                .weight(1f)
                .padding(start = 11.dp, end = 6.dp, top = if (compact) 7.dp else 10.dp, bottom = if (compact) 7.dp else 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    icon.glyph != null -> Glyph(icon.glyph, ink, 15.dp)
                    icon.mono != null -> Image(icon.mono, null, Modifier.size(16.dp), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(ink))
                    icon.full != null -> Image(icon.full, null, Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                BasicText(
                    listOfNotNull(appName, lockAgoText(item.postedAt, now)).joinToString(" · "),
                    style = lockText(12, color = ink.copy(alpha = 0.8f)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (item.canReply) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .semantics { contentDescription = tr("Open") }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onOpen
                            ),
                        contentAlignment = Alignment.Center
                    ) { Glyph(Glyphs.open, ink.copy(alpha = 0.8f), 14.dp) }
                }
                if (item.clearable) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .semantics { contentDescription = tr("Dismiss") }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismiss
                            ),
                        contentAlignment = Alignment.Center
                    ) { Glyph(Glyphs.close, ink.copy(alpha = 0.75f), 13.dp) }
                }
            }
            if (item.title.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    item.title,
                    style = lockText(15, FontWeight.SemiBold, ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.text.isNotBlank()) {
                BasicText(
                    item.text,
                    style = lockText(14, color = ink.copy(alpha = 0.9f)),
                    maxLines = when { replying -> 5; compact -> 1; else -> 2 },
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.canReply && !replying) {
                Spacer(Modifier.height(4.dp))
                BasicText(
                    tr("reply"),
                    style = lockText(12, FontWeight.SemiBold, accent),
                    modifier = Modifier
                        .semantics { contentDescription = tr("Reply to {0}", item.title) }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onStartReply
                        )
                )
            }
            if (item.canReply && replying) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = replyText,
                        onValueChange = { replyText = it; sendFailed = false },
                        textStyle = textStyle(15, color = Color(0xFF111111)),
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendReply() }),
                        maxLines = 4,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester)
                            .semantics { contentDescription = tr("Reply to {0}", item.title) },
                        decorationBox = { inner ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .background(Color.White.copy(alpha = 0.94f))
                                    .padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                if (replyText.isEmpty()) {
                                    BasicText(tr("type a reply"), style = textStyle(15, color = Color(0xFF666666)))
                                }
                                inner()
                            }
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .size(38.dp)
                            .border(2.dp, ink, CircleShape)
                            .semantics { contentDescription = tr("Send") }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { sendReply() },
                        contentAlignment = Alignment.Center
                    ) { Glyph(Glyphs.send, ink, 16.dp) }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier
                            .size(34.dp)
                            .semantics { contentDescription = tr("Close") }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                onCloseReply()
                            },
                        contentAlignment = Alignment.Center
                    ) { Glyph(Glyphs.close, ink.copy(alpha = 0.85f), 14.dp) }
                }
                if (sendFailed) {
                    Spacer(Modifier.height(4.dp))
                    BasicText(tr("Could not send"), style = lockText(12, color = ink))
                }
            }
        }
    }
}

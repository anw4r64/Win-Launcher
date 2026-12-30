package com.winlauncher.app.core

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.provider.Telephony
import android.text.format.DateFormat
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.winlauncher.app.GlobalShadeActivity
import com.winlauncher.app.data.Background
import com.winlauncher.app.data.Prefs
import com.winlauncher.app.service.NotificationHub
import com.winlauncher.app.ui.isMailApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Lightweight non-root global status bar overlay for other apps, using the user-granted
 * "Display over other apps" permission (SYSTEM_ALERT_WINDOW).
 *
 * - Masks the system status bar visually with Win Launcher's Mini OS / Windows Phone bar when
 *   [Prefs.globalStatusBar] is enabled (outside Win Launcher, lock screen, shade, and landscape).
 * - When [Prefs.globalShadePull] is enabled, pulling down on the top bar strip launches
 *   [GlobalShadeActivity] (Win Launcher's real Action Center with quick toggles & inline reply).
 *
 * Note: Android 12+ enforces anti-tapjacking (`hideOverlayWindows`), so system dialogs, Settings,
 * and some banking apps will still hide this overlay automatically.
 */
object GlobalStatusBar {
    private var app: Application? = null
    private var wm: WindowManager? = null
    private var view: GlobalBarView? = null
    private var signal: PhoneSignal? = null
    private var installed = false
    private var screenOn = true
    private var homeVisible = false
    private var lockVisible = false
    private var shadeVisible = false

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notifJob: Job? = null
    private var tickRunnable: Runnable? = null

    private var unreadMessages = 0
    private var unreadMails = 0
    private var batteryLevel = -1
    private var batteryCharging = false

    private var currentDrawBar = false
    private var currentPullShade = false
    private var currentDark = true
    private var currentMiniOs = true
    private var currentHeightPx = 0

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    updateState()
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    updateState()
                }
                Intent.ACTION_CONFIGURATION_CHANGED -> {
                    updateState()
                }
                Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                    view?.invalidate()
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    readBattery(intent)
                    view?.invalidate()
                }
            }
        }
    }

    fun install(application: Application) {
        if (installed) return
        installed = true
        app = application
        wm = application.getSystemService(WindowManager::class.java)
        screenOn = application.getSystemService(PowerManager::class.java)?.isInteractive != false
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(application, systemReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        // Seed initial battery value
        runCatching {
            application.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::readBattery)
        }
        main.post { updateState() }
    }

    fun setHomeVisible(visible: Boolean) {
        homeVisible = visible
        main.post { updateState() }
    }

    fun setLockVisible(visible: Boolean) {
        lockVisible = visible
        main.post { updateState() }
    }

    fun setShadeVisible(visible: Boolean) {
        shadeVisible = visible
        main.post { updateState() }
    }

    fun sync(context: Context) {
        if (app == null) {
            (context.applicationContext as? Application)?.let(::install)
        }
        main.post { updateState() }
    }

    fun allowed(context: Context): Boolean = Settings.canDrawOverlays(context)

    private fun readBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level >= 0) batteryLevel = (level * 100) / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun resolveDark(context: Context, prefs: Prefs): Boolean {
        val sysDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val bg = if (prefs.background == Background.System) {
            if (sysDark) Background.Dark else Background.Light
        } else prefs.background
        return bg != Background.Light
    }

    private fun statusBarHeightPx(context: Context): Int {
        val windowManager = wm
        if (Build.VERSION.SDK_INT >= 30 && windowManager != null) {
            val h = runCatching {
                val insets = windowManager.currentWindowMetrics.windowInsets
                val top = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
                val cutout = insets.displayCutout?.safeInsetTop ?: 0
                maxOf(top, cutout)
            }.getOrDefault(0)
            if (h > 0) return h
        }
        val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        val dimen = if (resId > 0) context.resources.getDimensionPixelSize(resId) else 0
        val minPx = (26f * context.resources.displayMetrics.density).toInt()
        return maxOf(dimen, minPx)
    }

    private fun updateState() {
        val context = app ?: return
        val prefs = Prefs(context)
        val wantBar = prefs.globalStatusBar
        val wantPull = prefs.globalShadePull
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val shouldShow = (wantBar || wantPull) &&
            allowed(context) &&
            screenOn &&
            !isLandscape &&
            !homeVisible &&
            !lockVisible &&
            !shadeVisible

        if (!shouldShow) {
            removeOverlay()
            return
        }

        val dark = resolveDark(context, prefs)
        val miniOs = prefs.miniOsLook
        val heightPx = statusBarHeightPx(context)

        val changed = view == null ||
            wantBar != currentDrawBar ||
            wantPull != currentPullShade ||
            dark != currentDark ||
            miniOs != currentMiniOs ||
            heightPx != currentHeightPx

        currentDrawBar = wantBar
        currentPullShade = wantPull
        currentDark = dark
        currentMiniOs = miniOs
        currentHeightPx = heightPx

        if (view == null) {
            attachOverlay(context, wantBar, wantPull, dark, miniOs, heightPx)
        } else if (changed) {
            updateOverlayLayout(wantBar, wantPull, heightPx)
            view?.applyStyle(wantBar, wantPull, dark, miniOs)
        }
    }

    private fun layoutParamsFor(drawBar: Boolean, pullShade: Boolean, heightPx: Int): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        if (!pullShade) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            @Suppress("UNUSED_EXPRESSION")
            drawBar
        }
    }

    private fun attachOverlay(context: Context, drawBar: Boolean, pullShade: Boolean, dark: Boolean, miniOs: Boolean, heightPx: Int) {
        val windowManager = wm ?: return
        val bar = GlobalBarView(context) { openShade(context) }.apply {
            applyStyle(drawBar, pullShade, dark, miniOs)
        }
        val params = layoutParamsFor(drawBar, pullShade, heightPx)
        val ok = runCatching { windowManager.addView(bar, params); true }.getOrDefault(false)
        if (!ok) return
        view = bar
        startWatchers(context)
    }

    private fun updateOverlayLayout(drawBar: Boolean, pullShade: Boolean, heightPx: Int) {
        val windowManager = wm ?: return
        val bar = view ?: return
        runCatching { windowManager.updateViewLayout(bar, layoutParamsFor(drawBar, pullShade, heightPx)) }
    }

    private fun removeOverlay() {
        stopWatchers()
        val bar = view
        view = null
        if (bar != null) {
            runCatching { wm?.removeViewImmediate(bar) }
        }
    }

    private fun startWatchers(context: Context) {
        if (signal == null) {
            signal = PhoneSignal(context).apply { start() }
        }
        if (notifJob == null) {
            notifJob = scope.launch {
                combine(NotificationHub.counts, NotificationHub.latest) { counts, latest ->
                    val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
                    val unread = counts.filter { it.value > 0 }
                    val mail = unread.filterKeys(::isMailApp)
                    val chat = unread.filterKeys { it !in mail && (it == sms || latest[it]?.canReply == true) }
                    chat.values.sum() to mail.values.sum()
                }.collect { (chat, mail) ->
                    unreadMessages = chat
                    unreadMails = mail
                    view?.invalidate()
                }
            }
        }
        if (tickRunnable == null) {
            val r = object : Runnable {
                override fun run() {
                    if (view == null) return
                    view?.invalidate()
                    main.postDelayed(this, 2000L)
                }
            }
            tickRunnable = r
            main.postDelayed(r, 2000L)
        }
    }

    private fun stopWatchers() {
        tickRunnable?.let { main.removeCallbacks(it) }
        tickRunnable = null
        notifJob?.cancel()
        notifJob = null
        signal?.stop()
        signal = null
    }

    private fun openShade(context: Context) {
        runCatching {
            val intent = Intent(context, GlobalShadeActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
            }
            context.startActivity(intent)
        }
    }

    private class GlobalBarView(
        context: Context,
        private val onPullDown: () -> Unit
    ) : View(context) {
        private var drawBar = false
        private var pullShade = false
        private var dark = true
        private var miniOs = true

        private val dens = context.resources.displayMetrics.density
        private val sp = context.resources.displayMetrics.scaledDensity
        private val pullThresholdPx = 14f * dens

        private var downX = 0f
        private var downY = 0f
        private var fired = false

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11.5f * sp
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12.5f * sp
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        private val rect = RectF()
        private val path = Path()

        fun applyStyle(drawBar: Boolean, pullShade: Boolean, dark: Boolean, miniOs: Boolean) {
            this.drawBar = drawBar
            this.pullShade = pullShade
            this.dark = dark
            this.miniOs = miniOs
            invalidate()
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (!pullShade) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    fired = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!fired) {
                        val dy = event.rawY - downY
                        val dx = abs(event.rawX - downX)
                        if (dy >= pullThresholdPx && dy > dx * 1.15f) {
                            fired = true
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onPullDown()
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    fired = false
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            if (!drawBar) {
                // Transparent pull strip only: no double status bar
                return
            }

            // Solid theme background masking the system status bar underneath
            val bgColor = when {
                dark && miniOs -> 0xFF0A0D12.toInt()
                dark -> Color.BLACK
                else -> Color.WHITE
            }
            val fgColor = if (dark) 0xFFF4F7FB.toInt() else 0xFF111111.toInt()
            val dimColor = if (dark) 0x4DF4F7FB else 0x4D111111

            fillPaint.color = bgColor
            canvas.drawRect(0f, 0f, w, h, fillPaint)

            // Bottom subtle accent pill when pull-down shade is active (placed low to dodge punch-hole cameras)
            if (pullShade) {
                fillPaint.color = if (dark) 0x40FFFFFF else 0x33000000
                val pillW = 28f * dens
                val pillH = 2.2f * dens
                rect.set((w - pillW) / 2f, h - pillH - 1.5f * dens, (w + pillW) / 2f, h - 1.5f * dens)
                canvas.drawRoundRect(rect, pillH, pillH, fillPaint)
            }

            val cy = h * 0.50f
            val sig = signal

            // --- Left side: signal / airplane / network type / wi-fi / unread ---
            var x = 16f * dens
            if (sig?.plane == true) {
                drawPlane(canvas, x, cy, 12f * dens, fgColor)
                x += 16f * dens
            } else {
                val bars = sig?.bars ?: -1
                drawSignalBars(canvas, x, cy, bars, fgColor, dimColor)
                x += 20f * dens
                val netType = sig?.type.orEmpty()
                if (netType.isNotEmpty() && bars >= 0) {
                    x += 4f * dens
                    textPaint.color = fgColor
                    textPaint.textAlign = Paint.Align.LEFT
                    val ty = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                    canvas.drawText(netType, x, ty, textPaint)
                    x += textPaint.measureText(netType)
                }
            }
            if ((sig?.wifi ?: -1) >= 0) {
                x += 7f * dens
                drawWifi(canvas, x, cy, 13f * dens, fgColor)
                x += 13f * dens
            }
            if (unreadMessages > 0) {
                x += 8f * dens
                drawChat(canvas, x, cy, 11f * dens, fgColor)
                x += 13f * dens
                val s = if (unreadMessages > 99) "99+" else unreadMessages.toString()
                textPaint.color = fgColor
                textPaint.textAlign = Paint.Align.LEFT
                val ty = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                canvas.drawText(s, x, ty, textPaint)
                x += textPaint.measureText(s)
            }
            if (unreadMails > 0) {
                x += 8f * dens
                drawMail(canvas, x, cy, 12f * dens, fgColor)
                x += 14f * dens
                val s = if (unreadMails > 99) "99+" else unreadMails.toString()
                textPaint.color = fgColor
                textPaint.textAlign = Paint.Align.LEFT
                val ty = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                canvas.drawText(s, x, ty, textPaint)
            }

            // --- Right side: time, battery %, battery icon, charging bolt ---
            var rx = w - 16f * dens
            val is24 = DateFormat.is24HourFormat(context)
            val timeStr = DateTimeFormatter.ofPattern(if (is24) "H:mm" else "h:mm", Locale.getDefault())
                .format(LocalTime.now())
            timePaint.color = fgColor
            timePaint.textAlign = Paint.Align.RIGHT
            val timeY = cy - (timePaint.descent() + timePaint.ascent()) / 2f
            canvas.drawText(timeStr, rx, timeY, timePaint)
            rx -= timePaint.measureText(timeStr) + 9f * dens

            if (batteryLevel >= 0) {
                val pct = "$batteryLevel"
                textPaint.color = fgColor
                textPaint.textAlign = Paint.Align.RIGHT
                val pctY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                canvas.drawText(pct, rx, pctY, textPaint)
                rx -= textPaint.measureText(pct) + 5f * dens

                val batW = 21f * dens
                val batH = 10f * dens
                drawBattery(canvas, rx - batW, cy, batW, batH, batteryLevel, fgColor)
                rx -= batW + 3f * dens

                if (batteryCharging) {
                    drawBolt(canvas, rx - 7f * dens, cy, 10f * dens, fgColor)
                }
            }
        }

        private fun drawSignalBars(canvas: Canvas, x: Float, cy: Float, level: Int, on: Int, off: Int) {
            val totalW = 18f * dens
            val totalH = 10.5f * dens
            val bottom = cy + totalH / 2f
            val gap = totalW / 5f
            val bw = gap * 0.7f
            for (i in 0 until 5) {
                val bh = totalH * (0.22f + 0.195f * i)
                fillPaint.color = if (level >= 0 && i <= level) on else off
                canvas.drawRect(x + i * gap, bottom - bh, x + i * gap + bw, bottom, fillPaint)
            }
        }

        private fun drawWifi(canvas: Canvas, x: Float, cy: Float, size: Float, color: Int) {
            val cx = x + size / 2f
            val by = cy + size * 0.36f
            strokePaint.color = color
            strokePaint.strokeWidth = 1.4f * dens
            strokePaint.strokeCap = Paint.Cap.ROUND
            for (f in listOf(0.85f, 0.56f)) {
                val r = size * f * 0.55f
                rect.set(cx - r, by - r * 1.45f, cx + r, by + r * 0.55f)
                canvas.drawArc(rect, 225f, 90f, false, strokePaint)
            }
            fillPaint.color = color
            canvas.drawCircle(cx, by - 0.8f * dens, 1.4f * dens, fillPaint)
        }

        private fun drawPlane(canvas: Canvas, x: Float, cy: Float, size: Float, color: Int) {
            fillPaint.color = color
            path.reset()
            val top = cy - size / 2f
            path.moveTo(x + size * 0.5f, top)
            path.lineTo(x + size * 0.62f, top + size * 0.35f)
            path.lineTo(x + size, top + size * 0.62f)
            path.lineTo(x + size * 0.62f, top + size * 0.58f)
            path.lineTo(x + size * 0.6f, top + size * 0.88f)
            path.lineTo(x + size * 0.78f, top + size)
            path.lineTo(x + size * 0.22f, top + size)
            path.lineTo(x + size * 0.4f, top + size * 0.88f)
            path.lineTo(x + size * 0.38f, top + size * 0.58f)
            path.lineTo(x, top + size * 0.62f)
            path.lineTo(x + size * 0.38f, top + size * 0.35f)
            path.close()
            canvas.drawPath(path, fillPaint)
        }

        private fun drawChat(canvas: Canvas, x: Float, cy: Float, size: Float, color: Int) {
            strokePaint.color = color
            strokePaint.strokeWidth = 1.2f * dens
            val top = cy - size * 0.45f
            rect.set(x, top, x + size, top + size * 0.72f)
            canvas.drawRoundRect(rect, 2f * dens, 2f * dens, strokePaint)
            fillPaint.color = color
            canvas.drawCircle(x + size * 0.32f, top + size * 0.9f, 1.0f * dens, fillPaint)
        }

        private fun drawMail(canvas: Canvas, x: Float, cy: Float, size: Float, color: Int) {
            strokePaint.color = color
            strokePaint.strokeWidth = 1.2f * dens
            val h = size * 0.7f
            val top = cy - h / 2f
            rect.set(x, top, x + size, top + h)
            canvas.drawRect(rect, strokePaint)
            path.reset()
            path.moveTo(x, top)
            path.lineTo(x + size / 2f, top + h * 0.58f)
            path.lineTo(x + size, top)
            canvas.drawPath(path, strokePaint)
        }

        private fun drawBattery(canvas: Canvas, x: Float, cy: Float, w: Float, h: Float, level: Int, color: Int) {
            val top = cy - h / 2f
            val nubW = 1.8f * dens
            val bodyW = w - nubW - 1f * dens
            val stroke = 1.15f * dens
            strokePaint.color = color
            strokePaint.strokeWidth = stroke
            rect.set(x + stroke / 2f, top + stroke / 2f, x + bodyW - stroke / 2f, top + h - stroke / 2f)
            canvas.drawRect(rect, strokePaint)
            val inset = stroke + 1f * dens
            val innerW = (bodyW - 2f * inset).coerceAtLeast(0f)
            val frac = level.coerceIn(0, 100) / 100f
            fillPaint.color = color
            canvas.drawRect(x + inset, top + inset, x + inset + innerW * frac, top + h - inset, fillPaint)
            canvas.drawRect(x + bodyW + 0.8f * dens, top + h * 0.3f, x + w, top + h * 0.7f, fillPaint)
        }

        private fun drawBolt(canvas: Canvas, x: Float, cy: Float, size: Float, color: Int) {
            fillPaint.color = color
            val top = cy - size / 2f
            path.reset()
            path.moveTo(x + size * 0.55f, top)
            path.lineTo(x + size * 0.15f, top + size * 0.54f)
            path.lineTo(x + size * 0.45f, top + size * 0.54f)
            path.lineTo(x + size * 0.35f, top + size)
            path.lineTo(x + size * 0.85f, top + size * 0.42f)
            path.lineTo(x + size * 0.52f, top + size * 0.42f)
            path.close()
            canvas.drawPath(path, fillPaint)
        }
    }
}

/**
 * Optional control for Android's global heads-up pop-up banner flag.
 * Requires the user to grant WRITE_SECURE_SETTINGS once via ADB (`pm grant`);
 * never bypasses Android security or affects Win Launcher's NotificationListener.
 */
object SystemNotifControl {
    const val GRANT_CMD = "adb -s 127.0.0.1:5555 shell pm grant com.winlauncher.app android.permission.WRITE_SECURE_SETTINGS"
    private const val KEY_HEADS_UP = "heads_up_notifications_enabled"

    fun hasGrant(context: Context): Boolean =
        context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    fun headsUpEnabled(context: Context): Boolean = runCatching {
        Settings.Global.getInt(context.contentResolver, KEY_HEADS_UP, 1) != 0
    }.getOrDefault(true)

    fun setHeadsUpEnabled(context: Context, enabled: Boolean): Boolean {
        if (!hasGrant(context)) return false
        return runCatching {
            Settings.Global.putInt(context.contentResolver, KEY_HEADS_UP, if (enabled) 1 else 0)
        }.getOrDefault(false)
    }
}

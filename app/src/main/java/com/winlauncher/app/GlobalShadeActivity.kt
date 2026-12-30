package com.winlauncher.app

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.winlauncher.app.core.AppItem
import com.winlauncher.app.core.AppRepository
import com.winlauncher.app.core.GlobalStatusBar
import com.winlauncher.app.core.LiveInfo
import com.winlauncher.app.core.Updater
import com.winlauncher.app.data.InnerApp
import com.winlauncher.app.data.LauncherState
import com.winlauncher.app.data.LockMethod
import com.winlauncher.app.data.Person
import com.winlauncher.app.data.Prefs
import com.winlauncher.app.data.TileModel
import com.winlauncher.app.service.NotifItem
import com.winlauncher.app.service.NotificationHub
import com.winlauncher.app.ui.ActionCenter
import com.winlauncher.app.ui.LauncherActions
import com.winlauncher.app.ui.LocalPalette
import com.winlauncher.app.ui.WinStatusBar
import com.winlauncher.app.ui.paletteOf
import com.winlauncher.app.ui.resolved
import kotlinx.coroutines.delay

/**
 * Translucent overlay activity hosting Win Launcher's real Compose [ActionCenter]
 * on top of whichever app the user was using when they pulled down the global status bar strip.
 * Keeps quick toggles, media controls, notifications, and inline reply working without kicking
 * the user back to Home.
 */
class GlobalShadeActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private lateinit var state: LauncherState
    private lateinit var repo: AppRepository
    private lateinit var live: LiveInfo
    private lateinit var updaterImpl: Updater

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        state = LauncherState(prefs)
        state.visible = true
        state.notificationAccess = NotificationHub.isGranted(this)
        repo = AppRepository(applicationContext)
        repo.refresh()
        live = LiveInfo(applicationContext)
        updaterImpl = Updater(applicationContext)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        hideSystemStatusBar()

        val shadeActions = object : LauncherActions {
            override fun tapInPlace(m: TileModel): Boolean = false
            override fun openTile(m: TileModel): Boolean = false
            override fun openApp(app: AppItem) {
                runCatching { repo.launch(app, repo.launchOptions()) }
                closeImmediate()
            }
            override fun pickPhoto() = Unit
            override fun pickIconPicture(onPicked: (Uri) -> Unit) = Unit
            override fun pickTilePhotos() = Unit
            override fun addTilePhotos() = Unit
            override fun removeTilePhoto(index: Int) = Unit
            override fun requestPermission(permission: String) = Unit
            override fun requestPermissions(permissions: List<String>) = Unit
            override fun openNotificationAccess() {
                startIntent(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                closeImmediate()
            }
            override fun openHomeSettings() = Unit
            override fun openUrl(url: String) {
                startIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                closeImmediate()
            }
            override fun setDarkBars(dark: Boolean) = Unit
            override fun setWinStatusBar(on: Boolean) {
                state.winStatusBar = on
                GlobalStatusBar.sync(this@GlobalShadeActivity)
            }
            override fun pickPerson() = Unit
            override fun openPerson(person: Person) = Unit
            override fun pickWidget() = Unit
            override fun pickWidgetSystem() = Unit
            override fun addWidget(provider: ComponentName, profile: UserHandle) = Unit
            override fun widgetView(id: Int): View? = null
            override fun pickContactTile() = Unit
            override fun exportBackup() = Unit
            override fun importBackup() = Unit
            override fun setLockEnabled(enabled: Boolean) = Unit
            override fun setLockMethod(method: LockMethod) = Unit
            override fun lockScreen() = Unit
            override fun endBlackout() = Unit
            override fun setShowWallpaper(show: Boolean) = Unit
            override fun setPortraitOnly(on: Boolean) = Unit
            override fun innerAppFor(m: TileModel): InnerApp? = null
            override fun unlockHidden(onOk: () -> Unit) = Unit
            override fun startIntent(intent: Intent): Boolean = runCatching {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            override fun callNumber(number: String) = Unit
            override fun openCalendarApp() = Unit
            override fun voiceSearch() = Unit
            override fun webSearch(query: String) = Unit
            override fun mediaPlayPause() { live.playPause() }
            override fun mediaNext() { live.skip(true) }
            override fun mediaPrevious() { live.skip(false) }
            override fun openNotification(item: NotifItem) {
                val sent = item.intent?.let { pi ->
                    runCatching {
                        val opts = if (Build.VERSION.SDK_INT >= 34) {
                            @Suppress("DEPRECATION") val mode = ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                            ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(mode).toBundle()
                        } else null
                        pi.send(this@GlobalShadeActivity, 0, null, null, null, null, opts)
                        true
                    }.getOrDefault(false)
                } ?: false
                if (!sent) {
                    val app = repo.apps.value.firstOrNull { it.packageName == item.packageName && it.isMainUser }
                    if (app != null) openApp(app)
                    else {
                        val launched = runCatching {
                            packageManager.getLaunchIntentForPackage(item.packageName)
                                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                ?.let(::startActivity)
                            true
                        }.getOrDefault(false)
                        if (!launched) Toast.makeText(this@GlobalShadeActivity, "Tidak bisa dibuka", Toast.LENGTH_SHORT).show()
                    }
                }
                if (item.autoCancel) NotificationHub.dismiss(item.key)
                closeImmediate()
            }
            override fun deleteMedia(uris: List<Uri>, onDone: (Boolean) -> Unit) = onDone(false)
            override val updater: Updater get() = updaterImpl
            override val version: String get() = BuildConfig.VERSION_NAME
        }

        setContent {
            val palette = paletteOf(
                state.background.resolved(isSystemInDarkTheme()),
                state.accent,
                miniOs = state.miniOsLook
            )
            var shown by remember { mutableStateOf(false) }
            var closing by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { shown = true }
            LaunchedEffect(closing) {
                if (closing) {
                    shown = false
                    delay(190)
                    closeImmediate()
                }
            }
            CompositionLocalProvider(LocalPalette provides palette) {
                Box(Modifier.fillMaxSize()) {
                    AnimatedVisibility(
                        visible = shown,
                        enter = slideInVertically(tween(220)) { -it },
                        exit = slideOutVertically(tween(180)) { -it }
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            ActionCenter(
                                state = state,
                                repo = repo,
                                live = live,
                                actions = shadeActions,
                                onClose = { if (!closing) closing = true }
                            )
                            if (state.winStatusBar || state.globalStatusBar) {
                                WinStatusBar(state, live)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        GlobalStatusBar.setShadeVisible(true)
        state.visible = true
        repo.setOnScreen(true)
        live.start()
        hideSystemStatusBar()
    }

    override fun onResume() {
        super.onResume()
        state.notificationAccess = NotificationHub.isGranted(this)
        state.resumeSignal++
        live.refresh()
        live.refreshMedia()
        hideSystemStatusBar()
    }

    override fun onStop() {
        live.stop()
        repo.setOnScreen(false)
        state.visible = false
        GlobalStatusBar.setShadeVisible(false)
        GlobalStatusBar.sync(this)
        super.onStop()
    }

    private fun hideSystemStatusBar() {
        WindowCompat.getInsetsController(window, window.decorView).let {
            it.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    @Suppress("DEPRECATION")
    private fun closeImmediate() {
        finish()
        overridePendingTransition(0, 0)
    }
}

package app.ridge.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.ridge.launcher.data.Condition
import app.ridge.launcher.data.Sky
import app.ridge.launcher.ui.RidgeApp
import app.ridge.launcher.ui.Scenes

/** The home screen. Registered for MAIN with HOME, DEFAULT and LEANBACK_LAUNCHER. */
class HomeActivity : ComponentActivity() {
    private val vm: LauncherViewModel by viewModels()
    private var homePresses by mutableIntStateOf(0)
    private var previewSky by mutableStateOf<Condition?>(null)
    private var debugStyle by mutableStateOf<Map<String, String>>(emptyMap())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readPreview(intent)
        // Parsing the scene art takes a moment; the home screen draws the wallpaper as soon as it's ready.
        Thread { Scenes.load(applicationContext) }.start()
        setContent { RidgeApp(vm, homePresses, previewSky, debugStyle) }
        // Apps installed or removed while Ridge is on screen (over ADB, or from a phone) show up straight away.
        val filter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        registerReceiver(packagesChanged, filter)
    }

    private val packagesChanged = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) { vm.refreshApps() }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(packagesChanged) }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        preferSmoothDisplayMode()
        app.ridge.launcher.setup.SelfSetup.run(this)
        // Apps may have been installed or removed, and access granted, while another app was in front.
        vm.refreshApps()
        vm.nowPlaying.start()
        vm.refreshMediaAccess()
    }

    /**
     * Film players ask the TV for 24 Hz and some (Stremio) keep asking after you leave, which leaves every
     * menu juddering at 24 frames a second. While Ridge is on screen it asks for the fastest mode at the
     * current resolution, up to 60 Hz, as Google's own home does. Players still get their rate while they play.
     */
    private fun preferSmoothDisplayMode() {
        val display = display ?: return
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight && it.refreshRate <= 60.5f }
            .maxByOrNull { it.refreshRate } ?: return
        if (window.attributes.preferredDisplayModeId != best.modeId) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
        }
    }

    override fun onPause() {
        vm.nowPlaying.stop()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homePresses++
        readPreview(intent)
    }

    /**
     * Debug builds only: force a weather effect to check it on a real TV, for example
     * `adb shell am start -n app.ridge.launcher/.HomeActivity --es preview rain` (or `night`, `off`).
     */
    private fun readPreview(intent: Intent?) {
        if (!BuildConfig.DEBUG) return
        // `--es font thin`, `--es icons glyph`, `--es accent FF4CC2FF`; `--es style off` clears them.
        val style = listOf("font", "icons", "accent").mapNotNull { k -> intent?.getStringExtra(k)?.let { k to it } }.toMap()
        if (intent?.getStringExtra("style") == "off") debugStyle = emptyMap() else if (style.isNotEmpty()) debugStyle = debugStyle + style
        val p = intent?.getStringExtra("preview") ?: return
        previewSky = when (p) {
            "off" -> null
            "night" -> Condition(Sky.Clear, night = true, level = 1)
            else -> Sky.entries.firstOrNull { it.name.equals(p, ignoreCase = true) }?.let { Condition(it, night = false, level = 1) }
        }
    }
}

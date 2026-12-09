package app.ridge.launcher.home

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import app.ridge.launcher.HomeActivity

/**
 * Google TV sends the remote's Home button to its own home screen, whatever app holds the Home role.
 * This watch catches the Home button itself and opens Ridge, so Google's home never flashes up (idea from
 * alexandre-farah's Ridge 1.2.0). Every other button passes straight through, untouched and unrecorded.
 * It also still jumps over Google's home if that comes forward some other way. It sees button presses
 * and which window opened (package and class), never what is on screen.
 *
 * Switched on once over ADB (see docs/SPEC.md, "Home button"):
 * `adb shell settings put secure enabled_accessibility_services app.ridge.launcher/app.ridge.launcher.home.HomeWatch`
 */
class HomeWatch : AccessibilityService() {
    private var lastJump = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return
        if (pkg !in STOCK_HOMES || !cls.contains("HomeActivity")) return
        // Google's home can report its window more than once per press; jump once.
        val now = SystemClock.elapsedRealtime()
        if (now - lastJump < 800) return
        openRidge()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME) return false   // every other button passes through
        if (event.action == KeyEvent.ACTION_UP) openRidge()
        return true
    }

    /** Opens Ridge as a Home press would: Ridge resets to the dock. */
    private fun openRidge() {
        lastJump = SystemClock.elapsedRealtime()
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setComponent(ComponentName(this, HomeActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { startActivity(intent) }
    }

    override fun onInterrupt() = Unit

    override fun onServiceConnected() {
        running = this
        afterUpdate()
    }

    /**
     * Installing a new Ridge stops it, and the TV shows Google's home before this watch is back, so the
     * jump above never sees it. When the watch comes back within two minutes of Ridge being updated
     * (once per update), open Ridge straight away.
     */
    private fun afterUpdate() {
        val updated = runCatching { packageManager.getPackageInfo(packageName, 0).lastUpdateTime }.getOrNull() ?: return
        val prefs = getSharedPreferences("home_watch", MODE_PRIVATE)
        if (prefs.getLong("seen_update", 0L) == updated) return
        prefs.edit().putLong("seen_update", updated).apply()
        if (System.currentTimeMillis() - updated in 0..120_000) openRidge()
    }

    override fun onDestroy() {
        if (running === this) running = null
        super.onDestroy()
    }

    companion object {
        /** Home screens that Google TV and Android TV builds bring up on Home. */
        val STOCK_HOMES = setOf(
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tvlauncher",
            "com.google.android.leanbacklauncher",
        )
        const val COMPONENT = "app.ridge.launcher/app.ridge.launcher.home.HomeWatch"

        @Volatile private var running: HomeWatch? = null

        /**
         * Settings › TV settings › Restart: the TV's own power menu (Restart, Power off). Only system apps
         * may restart the TV, but an accessibility service may open that menu. False when the helper is off.
         */
        fun powerMenu(): Boolean = running?.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG) == true

        /** True when "Ridge Home button" is on in the TV's accessibility settings. */
        fun isOn(context: android.content.Context): Boolean {
            val list = android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return list.split(':').any { it.equals(COMPONENT, ignoreCase = true) || it.equals("app.ridge.launcher/.home.HomeWatch", ignoreCase = true) }
        }
    }
}

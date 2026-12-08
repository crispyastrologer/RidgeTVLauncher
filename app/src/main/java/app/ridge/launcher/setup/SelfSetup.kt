package app.ridge.launcher.setup

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import app.ridge.launcher.home.HomeWatch
import app.ridge.launcher.media.MediaListener

/**
 * Once Ridge holds WRITE_SECURE_SETTINGS (granted over ADB by Ridge Setup, `tools/setup`), it keeps its own
 * Home button helper and Keep watching's media access switched on, so nobody has to find those menus.
 * Android switches an app's accessibility service off when the app is force-stopped, so this runs every
 * time Ridge comes to the front. Whether the Home button should open Ridge is Ridge's own choice (Settings,
 * TV settings, On or Off), so switching it off there sticks.
 */
object SelfSetup {
    private const val TAG = "RidgeSetup"
    private const val PREFS = "self_setup"
    private const val HOME_WANTED = "home_wanted"

    fun canWriteSecureSettings(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Ridge's own choice: should the remote's Home button open Ridge? On unless switched off in Ridge. */
    fun homeWanted(context: Context): Boolean = prefs(context).getBoolean(HOME_WANTED, true)

    fun run(context: Context) {
        if (!canWriteSecureSettings(context)) return
        runCatching {
            if (homeWanted(context) && !HomeWatch.isOn(context)) setHomeWatch(context, true)
            if (!MediaListener.isGranted(context)) addToList(context, "enabled_notification_listeners", MediaListener.COMPONENT)
        }.onFailure { Log.w(TAG, "Could not switch on the Home button or media access", it) }
    }

    /** Settings, TV settings: Home button opens Ridge, On or Off (only offered with WRITE_SECURE_SETTINGS). */
    fun setHomeWanted(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(HOME_WANTED, on).apply()
        if (canWriteSecureSettings(context)) runCatching { setHomeWatch(context, on) }
    }

    /** Ridge's screensaver, as the TV names it in its settings. */
    const val DREAM = "app.ridge.launcher/app.ridge.launcher.dream.RidgeDream"
    private const val SCREENSAVER = "screensaver_components"
    private const val SCREENSAVER_BEFORE = "screensaver_before"

    /** Whether the TV's screensaver is Ridge's. */
    fun isRidgeScreensaver(context: Context): Boolean =
        Settings.Secure.getString(context.contentResolver, SCREENSAVER).orEmpty().split(',')
            .any { it.equals(DREAM, ignoreCase = true) || it.equals("app.ridge.launcher/.dream.RidgeDream", ignoreCase = true) }

    /**
     * Settings › Wallpaper › Screensaver (only offered with WRITE_SECURE_SETTINGS): Ridge's scenes, or back to
     * the screensaver the TV had before (Google TV hides other apps' screensavers from its own menu).
     */
    fun setRidgeScreensaver(context: Context, on: Boolean) {
        if (!canWriteSecureSettings(context)) return
        runCatching {
            val resolver = context.contentResolver
            if (on) {
                if (!isRidgeScreensaver(context)) {
                    prefs(context).edit().putString(SCREENSAVER_BEFORE, Settings.Secure.getString(resolver, SCREENSAVER)).apply()
                }
                Settings.Secure.putString(resolver, SCREENSAVER, DREAM)
                Settings.Secure.putInt(resolver, "screensaver_enabled", 1)
            } else if (isRidgeScreensaver(context)) {
                Settings.Secure.putString(resolver, SCREENSAVER, prefs(context).getString(SCREENSAVER_BEFORE, null))
            }
            Log.i(TAG, "Screensaver " + if (on) "Ridge" else "the TV's own")
        }.onFailure { Log.w(TAG, "Could not change the screensaver", it) }
    }

    private fun setHomeWatch(context: Context, on: Boolean) {
        val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        if (on) {
            addToList(context, key, HomeWatch.COMPONENT)
            Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        } else {
            val items = Settings.Secure.getString(context.contentResolver, key).orEmpty().split(':')
                .filter { it.isNotBlank() && !it.equals(HomeWatch.COMPONENT, ignoreCase = true) && !it.equals("app.ridge.launcher/.home.HomeWatch", ignoreCase = true) }
            Settings.Secure.putString(context.contentResolver, key, items.joinToString(":"))
        }
        Log.i(TAG, "Home button helper " + if (on) "on" else "off")
    }

    private fun addToList(context: Context, key: String, component: String) {
        val current = Settings.Secure.getString(context.contentResolver, key).orEmpty()
        val items = current.split(':').filter { it.isNotBlank() }
        if (items.any { it.equals(component, ignoreCase = true) }) return
        Settings.Secure.putString(context.contentResolver, key, (items + component).joinToString(":"))
    }

    /**
     * The TV's own page for granting Keep watching's media access, if this TV has one (many Google TV builds
     * hide it); null when there's no such page, and ADB (Ridge Setup) is the only way.
     */
    fun notificationAccessIntent(context: Context): Intent? {
        val pm = context.packageManager
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, MediaListener.COMPONENT)
        val list = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        return listOf(detail, list).firstOrNull { it.resolveActivity(pm) != null }?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

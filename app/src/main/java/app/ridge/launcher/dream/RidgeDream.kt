package app.ridge.launcher.dream

import android.service.dreams.DreamService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.ridge.launcher.data.LauncherSettings
import app.ridge.launcher.data.SettingsRepository
import app.ridge.launcher.data.WeatherReading
import app.ridge.launcher.ui.AmbientScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Ridge's screensaver (Settings › Wallpaper › Screensaver): the wallpaper, clock, date and weather of the
 * active profile, from the saved settings and the last weather reading. Any button wakes the TV.
 */
class RidgeDream : DreamService(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    private var settings by mutableStateOf<LauncherSettings?>(null)
    private var weather by mutableStateOf<WeatherReading?>(null)

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = true
        val repo = SettingsRepository(this)
        lifecycleScope.launch { repo.settings.collect { settings = it } }
        lifecycleScope.launch { weather = repo.lastWeather.first()?.let(WeatherReading::fromJson) }
        val view = ComposeView(this).apply {
            setContent { settings?.let { AmbientScreen(it, weather) } }
        }
        setContentView(view)
        window.decorView.setViewTreeLifecycleOwner(this)
        window.decorView.setViewTreeSavedStateRegistryOwner(this)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onDreamingStopped() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onDreamingStopped()
    }

    override fun onDestroy() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }
}

package com.statusisland.app.app

import android.app.Application
import android.content.Context
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.permissions.PermissionManager
import com.statusisland.app.core.prefs.SettingsRepository
import com.statusisland.app.events.IslandEventManager
import com.statusisland.app.features.battery.BatteryFeatureModule
import com.statusisland.app.features.battery.BatteryFeatureRenderer
import com.statusisland.app.features.calls.CallFeatureModule
import com.statusisland.app.features.calls.CallFeatureRenderer
import com.statusisland.app.features.flashlight.FlashlightFeatureModule
import com.statusisland.app.features.flashlight.FlashlightFeatureRenderer
import com.statusisland.app.features.media.MediaFeatureModule
import com.statusisland.app.features.media.MediaFeatureRenderer
import com.statusisland.app.features.notifications.NotificationFeatureModule
import com.statusisland.app.features.notifications.NotificationFeatureRenderer
import com.statusisland.app.features.recorder.RecorderFeatureModule
import com.statusisland.app.features.recorder.RecorderFeatureRenderer
import com.statusisland.app.features.stopwatch.StopwatchFeatureModule
import com.statusisland.app.features.stopwatch.StopwatchFeatureRenderer
import com.statusisland.app.features.timer.TimerFeatureModule
import com.statusisland.app.features.timer.TimerFeatureRenderer
import com.statusisland.app.features.volume.VolumeFeatureModule
import com.statusisland.app.features.volume.VolumeFeatureRenderer
import com.statusisland.app.features.weather.WeatherFeatureModule
import com.statusisland.app.features.weather.WeatherFeatureRenderer
import com.statusisland.app.island.FeatureRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class AppGraph(context: Context) {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settingsRepository = SettingsRepository(context)
    val permissionManager = PermissionManager(context)

    val settingsState: StateFlow<IslandSettings> = settingsRepository.settings.stateIn(
        scope = applicationScope,
        started = SharingStarted.Eagerly,
        initialValue = IslandSettings(),
    )

    /**
     * Unsaved live preview override so dragging sliders in Settings updates the REAL floating
     * island immediately without persisting until the user explicitly taps Aceptar.
     */
    val liveDraftOverride = MutableStateFlow<IslandSettings?>(null)

    val effectiveSettings: StateFlow<IslandSettings> = combine(
        settingsState,
        liveDraftOverride,
    ) { saved, draft ->
        draft ?: saved
    }.stateIn(
        scope = applicationScope,
        started = SharingStarted.Eagerly,
        initialValue = IslandSettings(),
    )

    val mediaModule = MediaFeatureModule(context, applicationScope, settingsState)
    val notificationModule = NotificationFeatureModule(applicationScope, settingsState)
    val flashlightModule = FlashlightFeatureModule(context)
    val batteryModule = BatteryFeatureModule(context, settingsState)
    val volumeModule = VolumeFeatureModule(context, settingsState)
    val timerModule = TimerFeatureModule(context, applicationScope)
    val stopwatchModule = StopwatchFeatureModule(context, applicationScope)
    val recorderModule = RecorderFeatureModule(context, applicationScope)
    val callModule = CallFeatureModule(context, applicationScope)
    val weatherModule = WeatherFeatureModule(context, applicationScope, settingsState, settingsRepository)

    val featureRegistry = FeatureRegistry(
        modules = listOf(
            mediaModule,
            notificationModule,
            flashlightModule,
            batteryModule,
            volumeModule,
            timerModule,
            stopwatchModule,
            recorderModule,
            callModule,
            weatherModule,
        ),
        renderers = listOf(
            MediaFeatureRenderer(mediaModule),
            NotificationFeatureRenderer(notificationModule),
            FlashlightFeatureRenderer(flashlightModule),
            BatteryFeatureRenderer(),
            VolumeFeatureRenderer(volumeModule),
            TimerFeatureRenderer(timerModule),
            StopwatchFeatureRenderer(stopwatchModule),
            RecorderFeatureRenderer(recorderModule),
            CallFeatureRenderer(callModule),
            WeatherFeatureRenderer(weatherModule),
        ),
    )

    val eventManager = IslandEventManager(
        scope = applicationScope,
        settingsFlow = settingsState,
        modules = featureRegistry.allModules,
    )
}

class StatusIslandApplication : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}

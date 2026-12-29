package com.statusisland.app.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.statusisland.app.core.locale.AppLanguage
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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class AppGraph(context: Context) {
    private val appContext = context.applicationContext
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _selectedLanguageTag = MutableStateFlow(AppLanguage.selectedLanguageTag())
    val selectedLanguageTag: StateFlow<String> = _selectedLanguageTag.asStateFlow()

    private val _appLanguageTag = MutableStateFlow(
        AppLanguage.effectiveLanguageTag(appContext, _selectedLanguageTag.value),
    )
    val appLanguageTag: StateFlow<String> = _appLanguageTag.asStateFlow()

    val settingsRepository = SettingsRepository(appContext)
    val permissionManager = PermissionManager(appContext)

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

    val mediaModule = MediaFeatureModule(appContext, applicationScope, settingsState)
    val notificationModule = NotificationFeatureModule(applicationScope, settingsState)
    val flashlightModule = FlashlightFeatureModule(appContext)
    val batteryModule = BatteryFeatureModule(appContext, settingsState)
    val volumeModule = VolumeFeatureModule(appContext, settingsState)
    val timerModule = TimerFeatureModule(appContext, applicationScope)
    val stopwatchModule = StopwatchFeatureModule(appContext, applicationScope)
    val recorderModule = RecorderFeatureModule(appContext, applicationScope)
    val callModule = CallFeatureModule(appContext, applicationScope)
    val weatherModule = WeatherFeatureModule(
        context = appContext,
        scope = applicationScope,
        settingsState = settingsState,
        settingsRepository = settingsRepository,
        appLanguageTag = appLanguageTag,
    )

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

    private val screenWakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action != Intent.ACTION_SCREEN_ON && action != Intent.ACTION_USER_PRESENT) return
            if (settingsState.value.isIslandEnabled) {
                eventManager.showIsland()
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                screenWakeReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }

    fun refreshAppLanguage(context: Context) {
        val selected = AppLanguage.selectedLanguageTag()
        _selectedLanguageTag.value = selected
        _appLanguageTag.value = AppLanguage.effectiveLanguageTag(context, selected)
    }

    fun setAppLanguage(context: Context, languageTag: String) {
        if (languageTag == _selectedLanguageTag.value) return
        AppLanguage.setApplicationLanguage(languageTag)
        _selectedLanguageTag.value = languageTag
        _appLanguageTag.value = AppLanguage.effectiveLanguageTag(context, languageTag)
    }
}

class StatusIslandApplication : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}

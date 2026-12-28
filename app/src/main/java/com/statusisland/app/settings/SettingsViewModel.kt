package com.statusisland.app.settings

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.statusisland.app.R
import com.statusisland.app.app.StatusIslandApplication
import com.statusisland.app.core.model.DynamicColorMode
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandExpansionStyle
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.model.IslandStyle
import com.statusisland.app.core.permissions.PermissionStatus
import com.statusisland.app.events.IslandUiState
import com.statusisland.app.features.battery.BatteryPayload
import com.statusisland.app.features.live.LiveNotificationClassifier
import com.statusisland.app.features.live.MirroredLiveKind
import com.statusisland.app.features.live.MirroredLivePayload
import com.statusisland.app.features.media.MediaPayload
import com.statusisland.app.features.weather.GeocodedLocation
import com.statusisland.app.features.weather.WeatherCondition
import com.statusisland.app.features.weather.WeatherPayload
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandPresentation
import com.statusisland.app.island.IslandPriority
import com.statusisland.app.overlay.IslandOverlayService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PreviewSample(@param:StringRes val labelRes: Int) {
    MEDIA(R.string.preview_sample_media),
    RECORDER(R.string.preview_sample_recorder),
    BATTERY(R.string.preview_sample_battery),
    TIMER(R.string.preview_sample_timer),
    VOLUME(R.string.preview_sample_volume),
    WEATHER(R.string.preview_sample_weather),
}

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as StatusIslandApplication
    val graph = app.graph
    private val repo = graph.settingsRepository
    private val permissions = graph.permissionManager

    val settings: StateFlow<IslandSettings> = graph.settingsState
    val permissionStatus: StateFlow<PermissionStatus> = permissions.status

    val flashlightState = graph.flashlightModule.state
    val batteryState = graph.batteryModule.batteryState
    val volumeState = graph.volumeModule.volumeState
    val timerState = graph.timerModule.timerState
    val stopwatchState = graph.stopwatchModule.state
    val recorderState = graph.recorderModule.state
    val weatherState = graph.weatherModule.weatherState
    val weatherStatusMessage = graph.weatherModule.statusMessage
    val weatherIsRefreshing = graph.weatherModule.isRefreshing
    val weatherCitySuggestions = graph.weatherModule.citySuggestions
    val weatherIsSearchingCities = graph.weatherModule.isSearchingCities

    private val _previewSample = MutableStateFlow(PreviewSample.MEDIA)
    val previewSample: StateFlow<PreviewSample> = _previewSample.asStateFlow()

    private val _previewExpanded = MutableStateFlow(false)
    val previewExpanded: StateFlow<Boolean> = _previewExpanded.asStateFlow()

    private val _previewStacked = MutableStateFlow(false)
    val previewStacked: StateFlow<Boolean> = _previewStacked.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    init {
        graph.eventManager.start()
        refreshPermissionsAndOverlay()
    }

    fun refreshPermissionsAndOverlay() {
        permissions.refresh()
        graph.mediaModule.refreshSessions()
        graph.callModule.refreshPermissions()
        val current = settings.value
        if (current.isIslandEnabled && Settings.canDrawOverlays(app)) {
            IslandOverlayService.start(app)
        }
    }

    fun refreshAppLanguage(context: Context) {
        graph.refreshAppLanguage(context)
    }

    fun setAppLanguage(languageTag: String) {
        graph.setAppLanguage(app, languageTag)
    }

    fun setIslandEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.setIslandEnabled(enabled)
            if (enabled) {
                graph.eventManager.showIsland()
                if (Settings.canDrawOverlays(app)) {
                    IslandOverlayService.start(app)
                }
            } else {
                IslandOverlayService.stop(app)
            }
        }
    }

    fun publishLiveDraft(draft: IslandSettings?) {
        graph.liveDraftOverride.value = draft
    }

    fun clearLiveDraft() {
        graph.liveDraftOverride.value = null
    }

    fun setStartOnBoot(enabled: Boolean) = viewModelScope.launch { repo.setStartOnBoot(enabled) }

    fun applyAllDrafts(draft: IslandSettings) = viewModelScope.launch {
        repo.applyColors(
            backgroundArgb = draft.backgroundColorArgb,
            accentArgb = draft.accentColorArgb,
            transparency = draft.transparency,
            dynamicColorMode = draft.dynamicColorMode,
        )
        repo.applyGeometry(
            collapsedWidthDp = draft.collapsedWidthDp,
            collapsedHeightDp = draft.collapsedHeightDp,
            verticalOffsetDp = draft.verticalOffsetDp,
            horizontalOffsetDp = draft.horizontalOffsetDp,
            dockToTopEdge = draft.dockToTopEdge,
            cornerRadiusDp = draft.cornerRadiusDp,
            perCornerRadiusEnabled = draft.perCornerRadiusEnabled,
            topStartCornerDp = draft.topStartCornerDp,
            topEndCornerDp = draft.topEndCornerDp,
            bottomStartCornerDp = draft.bottomStartCornerDp,
            bottomEndCornerDp = draft.bottomEndCornerDp,
            iconSizeDp = draft.iconSizeDp,
        )
        repo.applyMotion(
            eventDisplayDurationMs = draft.eventDisplayDurationMs,
            expansionStyle = draft.expansionStyle,
            animationDurationMs = draft.animationDurationMs,
            animationSpeed = draft.animationSpeed,
            autoCollapseEnabled = draft.autoCollapseEnabled,
            autoCollapseDelayMs = draft.autoCollapseDelayMs,
            tapOutsideToCollapse = draft.tapOutsideToCollapse,
            swipeDownQuickAccessEnabled = draft.swipeDownQuickAccessEnabled,
            swipeUpToHideEnabled = draft.swipeUpToHideEnabled,
            swipeSidesToSwitchEnabled = draft.swipeSidesToSwitchEnabled,
            hideInLandscape = draft.hideInLandscape,
            showWhenIdle = draft.showWhenIdle,
        )
        graph.liveDraftOverride.value = null
    }

    fun applyColors(
        backgroundArgb: Long,
        accentArgb: Long,
        transparency: Float,
        dynamicColorMode: DynamicColorMode,
    ) = viewModelScope.launch {
        repo.applyColors(backgroundArgb, accentArgb, transparency, dynamicColorMode)
        graph.liveDraftOverride.value = null
    }

    fun applyGeometry(
        collapsedWidthDp: Float,
        collapsedHeightDp: Float,
        verticalOffsetDp: Float,
        horizontalOffsetDp: Float,
        dockToTopEdge: Boolean,
        cornerRadiusDp: Float,
        perCornerRadiusEnabled: Boolean,
        topStartCornerDp: Float,
        topEndCornerDp: Float,
        bottomStartCornerDp: Float,
        bottomEndCornerDp: Float,
        iconSizeDp: Float,
    ) = viewModelScope.launch {
        repo.applyGeometry(
            collapsedWidthDp = collapsedWidthDp,
            collapsedHeightDp = collapsedHeightDp,
            verticalOffsetDp = verticalOffsetDp,
            horizontalOffsetDp = horizontalOffsetDp,
            dockToTopEdge = dockToTopEdge,
            cornerRadiusDp = cornerRadiusDp,
            perCornerRadiusEnabled = perCornerRadiusEnabled,
            topStartCornerDp = topStartCornerDp,
            topEndCornerDp = topEndCornerDp,
            bottomStartCornerDp = bottomStartCornerDp,
            bottomEndCornerDp = bottomEndCornerDp,
            iconSizeDp = iconSizeDp,
        )
        graph.liveDraftOverride.value = null
    }

    fun applyExpansionAnimation(
        expansionStyle: IslandExpansionStyle,
        animationDurationMs: Int,
        animationSpeed: Float,
    ) = viewModelScope.launch {
        repo.applyExpansionAnimation(
            expansionStyle = expansionStyle,
            animationDurationMs = animationDurationMs,
            animationSpeed = animationSpeed,
        )
    }

    fun applyGestures(
        swipeDownQuickAccessEnabled: Boolean,
        swipeUpToHideEnabled: Boolean,
        swipeSidesToSwitchEnabled: Boolean,
    ) = viewModelScope.launch {
        repo.applyGestures(
            swipeDownQuickAccessEnabled = swipeDownQuickAccessEnabled,
            swipeUpToHideEnabled = swipeUpToHideEnabled,
            swipeSidesToSwitchEnabled = swipeSidesToSwitchEnabled,
        )
    }

    fun applyBehavior(
        eventDisplayDurationMs: Long,
        autoCollapseEnabled: Boolean,
        autoCollapseDelayMs: Long,
        tapOutsideToCollapse: Boolean,
        hideInLandscape: Boolean,
        showWhenIdle: Boolean,
    ) = viewModelScope.launch {
        repo.applyBehavior(
            eventDisplayDurationMs = eventDisplayDurationMs,
            autoCollapseEnabled = autoCollapseEnabled,
            autoCollapseDelayMs = autoCollapseDelayMs,
            tapOutsideToCollapse = tapOutsideToCollapse,
            hideInLandscape = hideInLandscape,
            showWhenIdle = showWhenIdle,
        )
    }

    fun applyMotion(
        eventDisplayDurationMs: Long,
        expansionStyle: IslandExpansionStyle,
        animationDurationMs: Int,
        animationSpeed: Float,
        autoCollapseEnabled: Boolean,
        autoCollapseDelayMs: Long,
        tapOutsideToCollapse: Boolean,
        swipeDownQuickAccessEnabled: Boolean,
        swipeUpToHideEnabled: Boolean,
        swipeSidesToSwitchEnabled: Boolean,
        hideInLandscape: Boolean,
        showWhenIdle: Boolean,
    ) = viewModelScope.launch {
        repo.applyMotion(
            eventDisplayDurationMs = eventDisplayDurationMs,
            expansionStyle = expansionStyle,
            animationDurationMs = animationDurationMs,
            animationSpeed = animationSpeed,
            autoCollapseEnabled = autoCollapseEnabled,
            autoCollapseDelayMs = autoCollapseDelayMs,
            tapOutsideToCollapse = tapOutsideToCollapse,
            swipeDownQuickAccessEnabled = swipeDownQuickAccessEnabled,
            swipeUpToHideEnabled = swipeUpToHideEnabled,
            swipeSidesToSwitchEnabled = swipeSidesToSwitchEnabled,
            hideInLandscape = hideInLandscape,
            showWhenIdle = showWhenIdle,
        )
        graph.liveDraftOverride.value = null
    }

    fun setShowCollapsedProgressRing(enabled: Boolean) = viewModelScope.launch { repo.setShowCollapsedProgressRing(enabled) }

    fun setMediaAppAllowed(packageName: String, allowed: Boolean) = viewModelScope.launch {
        repo.setMediaAppAllowed(packageName, allowed)
        graph.mediaModule.refreshSessions()
    }

    fun setAllMediaAppsAllowed(packages: Set<String>, allowed: Boolean) = viewModelScope.launch {
        repo.setAllMediaAppsAllowed(packages, allowed)
        graph.mediaModule.refreshSessions()
    }

    fun setNotificationAppAllowed(packageName: String, allowed: Boolean) = viewModelScope.launch {
        repo.setNotificationAppAllowed(packageName, allowed)
    }

    fun setAllNotificationAppsAllowed(packages: Set<String>, allowed: Boolean) = viewModelScope.launch {
        repo.setAllNotificationAppsAllowed(packages, allowed)
    }

    fun ensureAppsLoaded() {
        if (_installedApps.value.isNotEmpty() || _isLoadingApps.value) return
        viewModelScope.launch {
            _isLoadingApps.value = true
            val loaded = withContext(Dispatchers.IO) { loadInstalledApps(app) }
            _installedApps.value = loaded
            _isLoadingApps.value = false
        }
    }

    fun setIslandStyle(style: IslandStyle) = viewModelScope.launch { repo.setIslandStyle(style) }
    fun setExpandedIslandStyle(style: IslandStyle) = viewModelScope.launch { repo.setExpandedIslandStyle(style) }
    fun setFeatureEnabled(id: FeatureId, enabled: Boolean) = viewModelScope.launch { repo.setFeatureEnabled(id, enabled) }
    fun setShowMediaTitleInCollapsed(show: Boolean) = viewModelScope.launch { repo.setShowMediaTitleInCollapsed(show) }
    fun setHideNotificationContent(hide: Boolean) = viewModelScope.launch { repo.setHideNotificationContent(hide) }
    fun setShowChargingPulse(show: Boolean) = viewModelScope.launch { repo.setShowChargingPulse(show) }
    fun setShowVolumeOverlayOnChange(show: Boolean) = viewModelScope.launch { repo.setShowVolumeOverlayOnChange(show) }
    fun setWeatherUseGps(useGps: Boolean) = viewModelScope.launch { repo.setWeatherUseGps(useGps) }
    fun setWeatherCityQuery(city: String) = viewModelScope.launch {
        graph.weatherModule.clearCitySuggestions()
        repo.setWeatherCityQuery(city)
        repo.setWeatherUseGps(false)
        graph.weatherModule.refreshNow(force = true)
    }
    fun selectWeatherSuggestion(location: GeocodedLocation) = viewModelScope.launch {
        repo.setWeatherCityQuery(location.name)
        repo.setWeatherUseGps(false)
        graph.weatherModule.fetchForLocation(location)
    }
    fun searchWeatherCities(query: String) {
        graph.weatherModule.updateCityAutocompleteQuery(query)
    }
    fun clearWeatherSuggestions() {
        graph.weatherModule.clearCitySuggestions()
    }
    fun setWeatherUseFahrenheit(useFahrenheit: Boolean) = viewModelScope.launch {
        repo.setWeatherUseFahrenheit(useFahrenheit)
    }
    fun refreshWeatherNow() {
        graph.weatherModule.refreshNow(force = true)
    }
    fun resetDefaults() = viewModelScope.launch { repo.resetDefaults() }

    fun selectPreviewSample(sample: PreviewSample) {
        _previewSample.value = sample
    }

    fun nextPreviewSample() {
        val entries = PreviewSample.entries
        val idx = entries.indexOf(_previewSample.value)
        _previewSample.value = entries[(idx + 1) % entries.size]
    }

    fun previousPreviewSample() {
        val entries = PreviewSample.entries
        val idx = entries.indexOf(_previewSample.value)
        _previewSample.value = entries[(idx - 1 + entries.size) % entries.size]
    }

    fun togglePreviewExpanded() {
        if (_previewStacked.value) {
            _previewStacked.value = false
            _previewExpanded.value = false
        } else {
            _previewExpanded.value = !_previewExpanded.value
        }
    }

    fun openPreviewStack() {
        _previewExpanded.value = false
        _previewStacked.value = true
    }

    fun togglePreviewStacked() {
        if (_previewStacked.value) {
            _previewStacked.value = false
        } else {
            _previewExpanded.value = false
            _previewStacked.value = true
        }
    }

    fun collapsePreview() {
        _previewExpanded.value = false
        _previewStacked.value = false
    }

    fun buildPreviewUiState(
        sample: PreviewSample,
        expanded: Boolean,
        stacked: Boolean = false,
    ): IslandUiState {
        val presentation = when {
            stacked -> IslandPresentation.STACKED
            expanded -> IslandPresentation.EXPANDED
            else -> IslandPresentation.COLLAPSED
        }
        val sampleEvents = PreviewSample.entries.map { item ->
            previewEventFor(item)
        }
        val selected = sampleEvents.first { it.id == "preview_${sample.name.lowercase()}" }

        return IslandUiState(
            primaryEvent = selected,
            activeEvents = sampleEvents,
            presentation = presentation,
        )
    }

    private fun previewEventFor(sample: PreviewSample): IslandEvent = when (sample) {
        PreviewSample.MEDIA -> IslandEvent(
            id = "preview_media",
            featureId = FeatureId.MEDIA,
            priority = IslandPriority.MEDIUM,
            timestampMs = 1L,
            isOngoing = true,
            payload = MediaPayload(
                sessionId = "preview",
                title = "Midnight",
                artist = "Synthwave Collective",
                album = "Orbit",
                appName = "",
                packageName = app.packageName,
                artwork = null,
                appIcon = null,
                isPlaying = true,
                positionMs = 74_000L,
                durationMs = 210_000L,
                appAccentArgb = 0xFF1DB954L,
                artworkAccentArgb = 0xFF38BDF8L,
            ),
        )
        PreviewSample.RECORDER -> IslandEvent(
            id = "preview_recorder",
            featureId = FeatureId.RECORDER,
            priority = IslandPriority.HIGH,
            timestampMs = 1L,
            isOngoing = true,
            payload = recorderState.value ?: MirroredLivePayload(
                kind = MirroredLiveKind.RECORDER,
                key = "preview_rec",
                packageName = "com.sec.android.app.voicenote",
                appName = "",
                appIcon = null,
                title = "",
                subtitle = "",
                usesChronometer = false,
                isCountDown = false,
                baseTimeWallMs = 0L,
                isPaused = false,
                actions = emptyList(),
                contentIntent = null,
                postTimeMs = 1L,
            ),
        )
        PreviewSample.BATTERY -> {
            val payload = batteryState.value ?: BatteryPayload(
                percentage = 76,
                isCharging = true,
                isFull = false,
                chargeSourceRes = R.string.battery_source_ac,
                temperatureCelsius = 31.5f,
                voltageVolts = 4.10f,
                estimatedWatts = 24.0f,
                timeRemainingMinutes = 45,
                healthLabelRes = R.string.battery_health_good,
                isPlugBurst = true,
            )
            IslandEvent(
                id = "preview_battery",
                featureId = FeatureId.BATTERY,
                priority = IslandPriority.HIGH,
                timestampMs = 1L,
                isOngoing = true,
                collapsedProgress = (payload.percentage / 100f).coerceIn(0f, 1f),
                collapsedProgressColorArgb = 0xFF4ADE80L,
                payload = payload,
            )
        }
        PreviewSample.TIMER -> IslandEvent(
            id = "preview_timer",
            featureId = FeatureId.TIMER,
            priority = IslandPriority.HIGH,
            timestampMs = 1L,
            isOngoing = true,
            payload = timerState.value ?: MirroredLivePayload(
                kind = MirroredLiveKind.TIMER,
                key = "preview_timer",
                packageName = "com.sec.android.app.clockpackage",
                appName = "",
                appIcon = null,
                title = "",
                subtitle = "03:05",
                usesChronometer = false,
                isCountDown = true,
                baseTimeWallMs = 0L,
                isPaused = false,
                actions = emptyList(),
                contentIntent = null,
                postTimeMs = 1L,
            ),
        )
        PreviewSample.VOLUME -> IslandEvent(
            id = "preview_volume",
            featureId = FeatureId.VOLUME,
            priority = IslandPriority.HIGH,
            timestampMs = 1L,
            isOngoing = false,
            payload = volumeState.value,
        )
        PreviewSample.WEATHER -> IslandEvent(
            id = "preview_weather",
            featureId = FeatureId.WEATHER,
            priority = IslandPriority.AMBIENT,
            timestampMs = 1L,
            isOngoing = true,
            payload = weatherState.value ?: WeatherPayload(
                temperatureC = 24.0,
                apparentTempC = 25.0,
                tempMaxC = 27.0,
                tempMinC = 18.0,
                humidityPercent = 58,
                windKmh = 12.0,
                weatherCode = 0,
                isDay = true,
                condition = WeatherCondition.CLEAR_DAY,
                locationName = "",
                latitude = 0.0,
                longitude = 0.0,
                fetchedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    // Quick tools delegating to real device capabilities / native apps
    fun toggleFlashlight() = graph.flashlightModule.toggle()
    fun showVolumeHud() = graph.volumeModule.showCurrentInIsland()
    fun openClockTimers() = LiveNotificationClassifier.openSystemClockTimer(app)
    fun openClockApp() = LiveNotificationClassifier.openSystemClockApp(app)
    fun openRecorderApp() = LiveNotificationClassifier.openSystemRecorderApp(app)
}

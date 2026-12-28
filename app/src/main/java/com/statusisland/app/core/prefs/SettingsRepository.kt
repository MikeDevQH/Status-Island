package com.statusisland.app.core.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.statusisland.app.core.model.DynamicColorMode
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandExpansionStyle
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.model.IslandStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.statusIslandDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "status_island_settings",
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val ISLAND_ENABLED = booleanPreferencesKey("island_enabled")
        val START_ON_BOOT = booleanPreferencesKey("start_on_boot")
        val COLLAPSED_WIDTH_DP = floatPreferencesKey("collapsed_width_dp")
        val COLLAPSED_HEIGHT_DP = floatPreferencesKey("collapsed_height_dp")
        val VERTICAL_OFFSET_DP = floatPreferencesKey("vertical_offset_dp")
        val HORIZONTAL_OFFSET_DP = floatPreferencesKey("horizontal_offset_dp")
        val DOCK_TO_TOP_EDGE = booleanPreferencesKey("dock_to_top_edge")
        val CORNER_RADIUS_DP = floatPreferencesKey("corner_radius_dp")
        val PER_CORNER_RADIUS_ENABLED = booleanPreferencesKey("per_corner_radius_enabled")
        val TOP_START_CORNER_DP = floatPreferencesKey("top_start_corner_dp")
        val TOP_END_CORNER_DP = floatPreferencesKey("top_end_corner_dp")
        val BOTTOM_START_CORNER_DP = floatPreferencesKey("bottom_start_corner_dp")
        val BOTTOM_END_CORNER_DP = floatPreferencesKey("bottom_end_corner_dp")
        val BACKGROUND_COLOR_ARGB = longPreferencesKey("background_color_argb")
        val ACCENT_COLOR_ARGB = longPreferencesKey("accent_color_argb")
        val DYNAMIC_COLOR_MODE = stringPreferencesKey("dynamic_color_mode")
        val TRANSPARENCY = floatPreferencesKey("transparency")
        val ICON_SIZE_DP = floatPreferencesKey("icon_size_dp")
        val EVENT_DISPLAY_DURATION_MS = longPreferencesKey("event_display_duration_ms")
        val EXPANSION_STYLE = stringPreferencesKey("expansion_style")
        val ANIMATION_DURATION_MS = intPreferencesKey("animation_duration_ms")
        val ANIMATION_SPEED = floatPreferencesKey("animation_speed")
        val AUTO_COLLAPSE_ENABLED = booleanPreferencesKey("auto_collapse_enabled")
        val AUTO_COLLAPSE_DELAY_MS = longPreferencesKey("auto_collapse_delay_ms")
        val TAP_OUTSIDE_TO_COLLAPSE = booleanPreferencesKey("tap_outside_to_collapse")
        val SWIPE_DOWN_QUICK_ACCESS = booleanPreferencesKey("swipe_down_quick_access")
        val SWIPE_UP_TO_HIDE = booleanPreferencesKey("swipe_up_to_hide")
        val SWIPE_SIDES_TO_SWITCH = booleanPreferencesKey("swipe_sides_to_switch")
        val KEEP_EXPANDED_ON_INTERACTION = booleanPreferencesKey("keep_expanded_on_interaction")
        val SHOW_COLLAPSED_PROGRESS_RING = booleanPreferencesKey("show_collapsed_progress_ring")
        val SHOW_WHEN_IDLE = booleanPreferencesKey("show_when_idle")
        val HIDE_IN_LANDSCAPE = booleanPreferencesKey("hide_in_landscape")
        val ISLAND_STYLE = stringPreferencesKey("island_style")
        val EXPANDED_ISLAND_STYLE = stringPreferencesKey("expanded_island_style")
        val HIDE_NOTIFICATION_CONTENT = booleanPreferencesKey("hide_notification_content")
        val SHOW_MEDIA_TITLE_IN_COLLAPSED = booleanPreferencesKey("show_media_title_in_collapsed")
        val SHOW_CHARGING_PULSE = booleanPreferencesKey("show_charging_pulse")
        val SHOW_VOLUME_ON_CHANGE = booleanPreferencesKey("show_volume_on_change")
        val WEATHER_USE_GPS = booleanPreferencesKey("weather_use_gps")
        val WEATHER_CITY_QUERY = stringPreferencesKey("weather_city_query")
        val WEATHER_USE_FAHRENHEIT = booleanPreferencesKey("weather_use_fahrenheit")
        val WEATHER_CACHED_JSON = stringPreferencesKey("weather_cached_json")
        val ENABLED_FEATURES = stringSetPreferencesKey("enabled_features")
        val EXCLUDED_MEDIA_PACKAGES = stringSetPreferencesKey("excluded_media_packages")
        val EXCLUDED_NOTIFICATION_PACKAGES = stringSetPreferencesKey("excluded_notification_packages")
    }

    val settings: Flow<IslandSettings> = context.statusIslandDataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(androidx.datastore.preferences.core.emptyPreferences())
            } else {
                throw error
            }
        }
        .map { prefs ->
            val defaults = IslandSettings()
            val enabledNames = prefs[Keys.ENABLED_FEATURES]
            val enabledFeatures = if (enabledNames == null) {
                defaults.enabledFeatures
            } else {
                enabledNames.mapNotNull { name ->
                    FeatureId.entries.firstOrNull { it.name == name }
                }.toSet()
            }

            IslandSettings(
                isIslandEnabled = prefs[Keys.ISLAND_ENABLED] ?: defaults.isIslandEnabled,
                startOnBoot = prefs[Keys.START_ON_BOOT] ?: defaults.startOnBoot,
                collapsedWidthDp = (prefs[Keys.COLLAPSED_WIDTH_DP] ?: defaults.collapsedWidthDp)
                    .coerceIn(84f, 300f),
                collapsedHeightDp = (prefs[Keys.COLLAPSED_HEIGHT_DP] ?: defaults.collapsedHeightDp)
                    .coerceIn(24f, 56f),
                verticalOffsetDp = (prefs[Keys.VERTICAL_OFFSET_DP] ?: defaults.verticalOffsetDp)
                    .coerceIn(-12f, 64f),
                horizontalOffsetDp = (prefs[Keys.HORIZONTAL_OFFSET_DP] ?: defaults.horizontalOffsetDp)
                    .coerceIn(-48f, 48f),
                dockToTopEdge = prefs[Keys.DOCK_TO_TOP_EDGE] ?: defaults.dockToTopEdge,
                cornerRadiusDp = (prefs[Keys.CORNER_RADIUS_DP] ?: defaults.cornerRadiusDp)
                    .coerceIn(0f, 28f),
                perCornerRadiusEnabled = prefs[Keys.PER_CORNER_RADIUS_ENABLED]
                    ?: defaults.perCornerRadiusEnabled,
                topStartCornerDp = (prefs[Keys.TOP_START_CORNER_DP] ?: defaults.topStartCornerDp)
                    .coerceIn(0f, 28f),
                topEndCornerDp = (prefs[Keys.TOP_END_CORNER_DP] ?: defaults.topEndCornerDp)
                    .coerceIn(0f, 28f),
                bottomStartCornerDp = (prefs[Keys.BOTTOM_START_CORNER_DP] ?: defaults.bottomStartCornerDp)
                    .coerceIn(0f, 28f),
                bottomEndCornerDp = (prefs[Keys.BOTTOM_END_CORNER_DP] ?: defaults.bottomEndCornerDp)
                    .coerceIn(0f, 28f),
                backgroundColorArgb = prefs[Keys.BACKGROUND_COLOR_ARGB] ?: defaults.backgroundColorArgb,
                accentColorArgb = prefs[Keys.ACCENT_COLOR_ARGB] ?: defaults.accentColorArgb,
                dynamicColorMode = migrateColorMode(prefs[Keys.DYNAMIC_COLOR_MODE])
                    ?: defaults.dynamicColorMode,
                transparency = (prefs[Keys.TRANSPARENCY] ?: defaults.transparency)
                    .coerceIn(0.35f, 1.0f),
                iconSizeDp = (prefs[Keys.ICON_SIZE_DP] ?: defaults.iconSizeDp)
                    .coerceIn(12f, 28f),
                eventDisplayDurationMs = (prefs[Keys.EVENT_DISPLAY_DURATION_MS]
                    ?: defaults.eventDisplayDurationMs).coerceIn(2000L, 12000L),
                expansionStyle = IslandExpansionStyle.entries
                    .firstOrNull { it.name == prefs[Keys.EXPANSION_STYLE] }
                    ?: defaults.expansionStyle,
                animationDurationMs = (prefs[Keys.ANIMATION_DURATION_MS]
                    ?: defaults.animationDurationMs).coerceIn(150, 650),
                animationSpeed = (prefs[Keys.ANIMATION_SPEED]
                    ?: defaults.animationSpeed).coerceIn(0.5f, 2.0f),
                autoCollapseEnabled = prefs[Keys.AUTO_COLLAPSE_ENABLED]
                    ?: defaults.autoCollapseEnabled,
                autoCollapseDelayMs = (prefs[Keys.AUTO_COLLAPSE_DELAY_MS]
                    ?: defaults.autoCollapseDelayMs).coerceIn(2500L, 20000L),
                tapOutsideToCollapse = prefs[Keys.TAP_OUTSIDE_TO_COLLAPSE]
                    ?: defaults.tapOutsideToCollapse,
                swipeDownQuickAccessEnabled = prefs[Keys.SWIPE_DOWN_QUICK_ACCESS]
                    ?: defaults.swipeDownQuickAccessEnabled,
                swipeUpToHideEnabled = prefs[Keys.SWIPE_UP_TO_HIDE]
                    ?: defaults.swipeUpToHideEnabled,
                swipeSidesToSwitchEnabled = prefs[Keys.SWIPE_SIDES_TO_SWITCH]
                    ?: defaults.swipeSidesToSwitchEnabled,
                keepExpandedOnInteraction = prefs[Keys.KEEP_EXPANDED_ON_INTERACTION]
                    ?: defaults.keepExpandedOnInteraction,
                showCollapsedProgressRing = prefs[Keys.SHOW_COLLAPSED_PROGRESS_RING]
                    ?: defaults.showCollapsedProgressRing,
                showWhenIdle = prefs[Keys.SHOW_WHEN_IDLE] ?: defaults.showWhenIdle,
                hideInLandscape = prefs[Keys.HIDE_IN_LANDSCAPE] ?: defaults.hideInLandscape,
                islandStyle = migrateIslandStyle(prefs[Keys.ISLAND_STYLE]) ?: defaults.islandStyle,
                expandedIslandStyle = migrateIslandStyle(prefs[Keys.EXPANDED_ISLAND_STYLE])
                    ?: migrateIslandStyle(prefs[Keys.ISLAND_STYLE])
                    ?: defaults.expandedIslandStyle,
                hideNotificationContent = prefs[Keys.HIDE_NOTIFICATION_CONTENT]
                    ?: defaults.hideNotificationContent,
                showMediaTitleInCollapsed = prefs[Keys.SHOW_MEDIA_TITLE_IN_COLLAPSED]
                    ?: defaults.showMediaTitleInCollapsed,
                showChargingPulse = prefs[Keys.SHOW_CHARGING_PULSE]
                    ?: defaults.showChargingPulse,
                showVolumeOverlayOnChange = prefs[Keys.SHOW_VOLUME_ON_CHANGE]
                    ?: defaults.showVolumeOverlayOnChange,
                weatherUseGps = prefs[Keys.WEATHER_USE_GPS] ?: defaults.weatherUseGps,
                weatherCityQuery = prefs[Keys.WEATHER_CITY_QUERY] ?: defaults.weatherCityQuery,
                weatherUseFahrenheit = prefs[Keys.WEATHER_USE_FAHRENHEIT]
                    ?: defaults.weatherUseFahrenheit,
                weatherCachedJson = prefs[Keys.WEATHER_CACHED_JSON],
                enabledFeatures = enabledFeatures,
                excludedMediaPackages = prefs[Keys.EXCLUDED_MEDIA_PACKAGES] ?: emptySet(),
                excludedNotificationPackages = prefs[Keys.EXCLUDED_NOTIFICATION_PACKAGES] ?: emptySet(),
            )
        }

    private fun migrateColorMode(name: String?): DynamicColorMode? {
        if (name == null) return null
        DynamicColorMode.entries.firstOrNull { it.name == name }?.let { return it }
        return when (name) {
            "APP_ICON", "ALBUM_ART" -> DynamicColorMode.PER_APP
            else -> null
        }
    }

    private fun migrateIslandStyle(name: String?): IslandStyle? {
        if (name == null) return null
        IslandStyle.entries.firstOrNull { it.name == name }?.let { return it }
        return when (name) {
            "GLASS_EDGE" -> IslandStyle.LIQUID_GLASS
            "CLASSIC_PILL" -> IslandStyle.OBSIDIAN_EDGE
            "COMPACT_DOT" -> IslandStyle.FROST_CAPSULE
            else -> null
        }
    }

    suspend fun setIslandEnabled(enabled: Boolean) {
        context.statusIslandDataStore.edit { it[Keys.ISLAND_ENABLED] = enabled }
    }

    suspend fun setStartOnBoot(enabled: Boolean) {
        context.statusIslandDataStore.edit { it[Keys.START_ON_BOOT] = enabled }
    }

    suspend fun applyColors(
        backgroundArgb: Long,
        accentArgb: Long,
        transparency: Float,
        dynamicColorMode: DynamicColorMode,
    ) {
        context.statusIslandDataStore.edit { prefs ->
            prefs[Keys.BACKGROUND_COLOR_ARGB] = backgroundArgb
            prefs[Keys.ACCENT_COLOR_ARGB] = accentArgb
            prefs[Keys.TRANSPARENCY] = transparency.coerceIn(0.35f, 1.0f)
            prefs[Keys.DYNAMIC_COLOR_MODE] = dynamicColorMode.name
        }
    }

    suspend fun applyGeometry(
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
    ) {
        context.statusIslandDataStore.edit { prefs ->
            val maxCorner = (collapsedHeightDp.coerceIn(24f, 56f) / 2f).coerceAtLeast(4f)
            prefs[Keys.COLLAPSED_WIDTH_DP] = collapsedWidthDp.coerceIn(84f, 300f)
            prefs[Keys.COLLAPSED_HEIGHT_DP] = collapsedHeightDp.coerceIn(24f, 56f)
            prefs[Keys.VERTICAL_OFFSET_DP] = verticalOffsetDp.coerceIn(-12f, 64f)
            prefs[Keys.HORIZONTAL_OFFSET_DP] = horizontalOffsetDp.coerceIn(-48f, 48f)
            prefs[Keys.DOCK_TO_TOP_EDGE] = dockToTopEdge
            prefs[Keys.CORNER_RADIUS_DP] = cornerRadiusDp.coerceIn(0f, maxCorner)
            prefs[Keys.PER_CORNER_RADIUS_ENABLED] = perCornerRadiusEnabled
            prefs[Keys.TOP_START_CORNER_DP] = topStartCornerDp.coerceIn(0f, maxCorner)
            prefs[Keys.TOP_END_CORNER_DP] = topEndCornerDp.coerceIn(0f, maxCorner)
            prefs[Keys.BOTTOM_START_CORNER_DP] = bottomStartCornerDp.coerceIn(0f, maxCorner)
            prefs[Keys.BOTTOM_END_CORNER_DP] = bottomEndCornerDp.coerceIn(0f, maxCorner)
            prefs[Keys.ICON_SIZE_DP] = iconSizeDp.coerceIn(12f, 28f)
        }
    }

    suspend fun applyExpansionAnimation(
        expansionStyle: IslandExpansionStyle,
        animationDurationMs: Int,
        animationSpeed: Float,
    ) {
        context.statusIslandDataStore.edit { prefs ->
            prefs[Keys.EXPANSION_STYLE] = expansionStyle.name
            prefs[Keys.ANIMATION_DURATION_MS] = animationDurationMs.coerceIn(150, 650)
            prefs[Keys.ANIMATION_SPEED] = animationSpeed.coerceIn(0.5f, 2.0f)
        }
    }

    suspend fun applyGestures(
        swipeDownQuickAccessEnabled: Boolean,
        swipeUpToHideEnabled: Boolean,
        swipeSidesToSwitchEnabled: Boolean,
    ) {
        context.statusIslandDataStore.edit { prefs ->
            prefs[Keys.SWIPE_DOWN_QUICK_ACCESS] = swipeDownQuickAccessEnabled
            prefs[Keys.SWIPE_UP_TO_HIDE] = swipeUpToHideEnabled
            prefs[Keys.SWIPE_SIDES_TO_SWITCH] = swipeSidesToSwitchEnabled
        }
    }

    suspend fun applyBehavior(
        eventDisplayDurationMs: Long,
        autoCollapseEnabled: Boolean,
        autoCollapseDelayMs: Long,
        tapOutsideToCollapse: Boolean,
        hideInLandscape: Boolean,
        showWhenIdle: Boolean,
    ) {
        context.statusIslandDataStore.edit { prefs ->
            prefs[Keys.EVENT_DISPLAY_DURATION_MS] = eventDisplayDurationMs.coerceIn(2000L, 12000L)
            prefs[Keys.AUTO_COLLAPSE_ENABLED] = autoCollapseEnabled
            prefs[Keys.AUTO_COLLAPSE_DELAY_MS] = autoCollapseDelayMs.coerceIn(2500L, 20000L)
            prefs[Keys.TAP_OUTSIDE_TO_COLLAPSE] = tapOutsideToCollapse
            prefs[Keys.HIDE_IN_LANDSCAPE] = hideInLandscape
            prefs[Keys.SHOW_WHEN_IDLE] = showWhenIdle
        }
    }

    suspend fun applyMotion(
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
    ) {
        context.statusIslandDataStore.edit { prefs ->
            prefs[Keys.EVENT_DISPLAY_DURATION_MS] = eventDisplayDurationMs.coerceIn(2000L, 12000L)
            prefs[Keys.EXPANSION_STYLE] = expansionStyle.name
            prefs[Keys.ANIMATION_DURATION_MS] = animationDurationMs.coerceIn(150, 650)
            prefs[Keys.ANIMATION_SPEED] = animationSpeed.coerceIn(0.5f, 2.0f)
            prefs[Keys.AUTO_COLLAPSE_ENABLED] = autoCollapseEnabled
            prefs[Keys.AUTO_COLLAPSE_DELAY_MS] = autoCollapseDelayMs.coerceIn(2500L, 20000L)
            prefs[Keys.TAP_OUTSIDE_TO_COLLAPSE] = tapOutsideToCollapse
            prefs[Keys.SWIPE_DOWN_QUICK_ACCESS] = swipeDownQuickAccessEnabled
            prefs[Keys.SWIPE_UP_TO_HIDE] = swipeUpToHideEnabled
            prefs[Keys.SWIPE_SIDES_TO_SWITCH] = swipeSidesToSwitchEnabled
            prefs[Keys.HIDE_IN_LANDSCAPE] = hideInLandscape
            prefs[Keys.SHOW_WHEN_IDLE] = showWhenIdle
        }
    }

    suspend fun setShowCollapsedProgressRing(enabled: Boolean) {
        context.statusIslandDataStore.edit { it[Keys.SHOW_COLLAPSED_PROGRESS_RING] = enabled }
    }

    suspend fun setMediaAppAllowed(packageName: String, allowed: Boolean) {
        context.statusIslandDataStore.edit { prefs ->
            val updated = (prefs[Keys.EXCLUDED_MEDIA_PACKAGES] ?: emptySet()).toMutableSet()
            if (allowed) updated.remove(packageName) else updated.add(packageName)
            prefs[Keys.EXCLUDED_MEDIA_PACKAGES] = updated
        }
    }

    suspend fun setAllMediaAppsAllowed(allPackages: Set<String>, allowed: Boolean) {
        context.statusIslandDataStore.edit { prefs ->
            prefs[Keys.EXCLUDED_MEDIA_PACKAGES] = if (allowed) emptySet() else allPackages
        }
    }

    suspend fun setNotificationAppAllowed(packageName: String, allowed: Boolean) {
        context.statusIslandDataStore.edit { prefs ->
            val updated = (prefs[Keys.EXCLUDED_NOTIFICATION_PACKAGES] ?: emptySet()).toMutableSet()
            if (allowed) updated.remove(packageName) else updated.add(packageName)
            prefs[Keys.EXCLUDED_NOTIFICATION_PACKAGES] = updated
        }
    }

    suspend fun setAllNotificationAppsAllowed(allPackages: Set<String>, allowed: Boolean) {
        context.statusIslandDataStore.edit { prefs ->
            prefs[Keys.EXCLUDED_NOTIFICATION_PACKAGES] = if (allowed) emptySet() else allPackages
        }
    }

    suspend fun setIslandStyle(style: IslandStyle) {
        context.statusIslandDataStore.edit { it[Keys.ISLAND_STYLE] = style.name }
    }

    suspend fun setExpandedIslandStyle(style: IslandStyle) {
        context.statusIslandDataStore.edit { it[Keys.EXPANDED_ISLAND_STYLE] = style.name }
    }

    suspend fun setFeatureEnabled(featureId: FeatureId, enabled: Boolean) {
        context.statusIslandDataStore.edit { prefs ->
            val current = prefs[Keys.ENABLED_FEATURES]
                ?: IslandSettings().enabledFeatures.mapTo(mutableSetOf()) { it.name }
            val updated = current.toMutableSet()
            if (enabled) updated.add(featureId.name) else updated.remove(featureId.name)
            prefs[Keys.ENABLED_FEATURES] = updated
        }
    }

    suspend fun setShowMediaTitleInCollapsed(show: Boolean) {
        context.statusIslandDataStore.edit { it[Keys.SHOW_MEDIA_TITLE_IN_COLLAPSED] = show }
    }

    suspend fun setHideNotificationContent(hide: Boolean) {
        context.statusIslandDataStore.edit { it[Keys.HIDE_NOTIFICATION_CONTENT] = hide }
    }

    suspend fun setShowChargingPulse(show: Boolean) {
        context.statusIslandDataStore.edit { it[Keys.SHOW_CHARGING_PULSE] = show }
    }

    suspend fun setShowVolumeOverlayOnChange(show: Boolean) {
        context.statusIslandDataStore.edit { it[Keys.SHOW_VOLUME_ON_CHANGE] = show }
    }

    suspend fun setWeatherUseGps(useGps: Boolean) {
        context.statusIslandDataStore.edit { it[Keys.WEATHER_USE_GPS] = useGps }
    }

    suspend fun setWeatherCityQuery(city: String) {
        context.statusIslandDataStore.edit { it[Keys.WEATHER_CITY_QUERY] = city.trim() }
    }

    suspend fun setWeatherUseFahrenheit(useFahrenheit: Boolean) {
        context.statusIslandDataStore.edit { it[Keys.WEATHER_USE_FAHRENHEIT] = useFahrenheit }
    }

    suspend fun setWeatherCacheJson(json: String?) {
        context.statusIslandDataStore.edit { prefs ->
            if (json.isNullOrBlank()) {
                prefs.remove(Keys.WEATHER_CACHED_JSON)
            } else {
                prefs[Keys.WEATHER_CACHED_JSON] = json
            }
        }
    }

    suspend fun resetDefaults() {
        context.statusIslandDataStore.edit { it.clear() }
    }
}

package com.statusisland.app.core.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.statusisland.app.core.model.DynamicColorMode
import com.statusisland.app.core.model.ExpansionStyle
import com.statusisland.app.core.model.FeatureId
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
        val CORNER_RADIUS_DP = floatPreferencesKey("corner_radius_dp")
        val BACKGROUND_COLOR_ARGB = longPreferencesKey("background_color_argb")
        val ACCENT_COLOR_ARGB = longPreferencesKey("accent_color_argb")
        val DYNAMIC_COLOR_MODE = stringPreferencesKey("dynamic_color_mode")
        val TRANSPARENCY = floatPreferencesKey("transparency")
        val ICON_SIZE_DP = floatPreferencesKey("icon_size_dp")
        val ANIMATION_SPEED = floatPreferencesKey("animation_speed")
        val EVENT_DISPLAY_DURATION_MS = longPreferencesKey("event_display_duration_ms")
        val AUTO_COLLAPSE_ENABLED = booleanPreferencesKey("auto_collapse_enabled")
        val AUTO_COLLAPSE_DELAY_MS = longPreferencesKey("auto_collapse_delay_ms")
        val TAP_OUTSIDE_TO_COLLAPSE = booleanPreferencesKey("tap_outside_to_collapse")
        val KEEP_EXPANDED_ON_INTERACTION = booleanPreferencesKey("keep_expanded_on_interaction")
        val HAPTIC_FEEDBACK_ENABLED = booleanPreferencesKey("haptic_feedback_enabled")
        val SHOW_COLLAPSED_PROGRESS_RING = booleanPreferencesKey("show_collapsed_progress_ring")
        val SHOW_WHEN_IDLE = booleanPreferencesKey("show_when_idle")
        val HIDE_IN_LANDSCAPE = booleanPreferencesKey("hide_in_landscape")
        val ISLAND_STYLE = stringPreferencesKey("island_style")
        val EXPANSION_STYLE = stringPreferencesKey("expansion_style")
        val HIDE_NOTIFICATION_CONTENT = booleanPreferencesKey("hide_notification_content")
        val SHOW_MEDIA_TITLE_IN_COLLAPSED = booleanPreferencesKey("show_media_title_in_collapsed")
        val SHOW_CHARGING_PULSE = booleanPreferencesKey("show_charging_pulse")
        val SHOW_VOLUME_ON_CHANGE = booleanPreferencesKey("show_volume_on_change")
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
                cornerRadiusDp = (prefs[Keys.CORNER_RADIUS_DP] ?: defaults.cornerRadiusDp)
                    .coerceIn(2f, 28f),
                backgroundColorArgb = prefs[Keys.BACKGROUND_COLOR_ARGB] ?: defaults.backgroundColorArgb,
                accentColorArgb = prefs[Keys.ACCENT_COLOR_ARGB] ?: defaults.accentColorArgb,
                dynamicColorMode = migrateColorMode(prefs[Keys.DYNAMIC_COLOR_MODE])
                    ?: defaults.dynamicColorMode,
                transparency = (prefs[Keys.TRANSPARENCY] ?: defaults.transparency)
                    .coerceIn(0.35f, 1.0f),
                iconSizeDp = (prefs[Keys.ICON_SIZE_DP] ?: defaults.iconSizeDp)
                    .coerceIn(12f, 28f),
                animationSpeed = (prefs[Keys.ANIMATION_SPEED] ?: defaults.animationSpeed)
                    .coerceIn(0.5f, 2.0f),
                eventDisplayDurationMs = (prefs[Keys.EVENT_DISPLAY_DURATION_MS]
                    ?: defaults.eventDisplayDurationMs).coerceIn(2000L, 12000L),
                autoCollapseEnabled = prefs[Keys.AUTO_COLLAPSE_ENABLED]
                    ?: defaults.autoCollapseEnabled,
                autoCollapseDelayMs = (prefs[Keys.AUTO_COLLAPSE_DELAY_MS]
                    ?: defaults.autoCollapseDelayMs).coerceIn(2500L, 20000L),
                tapOutsideToCollapse = prefs[Keys.TAP_OUTSIDE_TO_COLLAPSE]
                    ?: defaults.tapOutsideToCollapse,
                keepExpandedOnInteraction = prefs[Keys.KEEP_EXPANDED_ON_INTERACTION]
                    ?: defaults.keepExpandedOnInteraction,
                hapticFeedbackEnabled = prefs[Keys.HAPTIC_FEEDBACK_ENABLED]
                    ?: defaults.hapticFeedbackEnabled,
                showCollapsedProgressRing = prefs[Keys.SHOW_COLLAPSED_PROGRESS_RING]
                    ?: defaults.showCollapsedProgressRing,
                showWhenIdle = prefs[Keys.SHOW_WHEN_IDLE] ?: defaults.showWhenIdle,
                hideInLandscape = prefs[Keys.HIDE_IN_LANDSCAPE] ?: defaults.hideInLandscape,
                islandStyle = migrateIslandStyle(prefs[Keys.ISLAND_STYLE]) ?: defaults.islandStyle,
                expansionStyle = migrateExpansionStyle(prefs[Keys.EXPANSION_STYLE]) ?: defaults.expansionStyle,
                hideNotificationContent = prefs[Keys.HIDE_NOTIFICATION_CONTENT]
                    ?: defaults.hideNotificationContent,
                showMediaTitleInCollapsed = prefs[Keys.SHOW_MEDIA_TITLE_IN_COLLAPSED]
                    ?: defaults.showMediaTitleInCollapsed,
                showChargingPulse = prefs[Keys.SHOW_CHARGING_PULSE]
                    ?: defaults.showChargingPulse,
                showVolumeOverlayOnChange = prefs[Keys.SHOW_VOLUME_ON_CHANGE]
                    ?: defaults.showVolumeOverlayOnChange,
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

    private fun migrateExpansionStyle(name: String?): ExpansionStyle? {
        if (name == null) return null
        ExpansionStyle.entries.firstOrNull { it.name == name }?.let { return it }
        return when (name) {
            "SPRING_BOUNCE" -> ExpansionStyle.ELASTIC_APPLE
            "SMOOTH_EASE" -> ExpansionStyle.FLUID_MORPH
            "SNAPPY_TIGHT" -> ExpansionStyle.INSTANT_SILK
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
        cornerRadiusDp: Float,
        iconSizeDp: Float,
    ) {
        context.statusIslandDataStore.edit { prefs ->
            val maxCorner = (collapsedHeightDp.coerceIn(24f, 56f) / 2f).coerceAtLeast(2f)
            prefs[Keys.COLLAPSED_WIDTH_DP] = collapsedWidthDp.coerceIn(84f, 300f)
            prefs[Keys.COLLAPSED_HEIGHT_DP] = collapsedHeightDp.coerceIn(24f, 56f)
            prefs[Keys.VERTICAL_OFFSET_DP] = verticalOffsetDp.coerceIn(-12f, 64f)
            prefs[Keys.HORIZONTAL_OFFSET_DP] = horizontalOffsetDp.coerceIn(-48f, 48f)
            prefs[Keys.CORNER_RADIUS_DP] = cornerRadiusDp.coerceIn(2f, maxCorner)
            prefs[Keys.ICON_SIZE_DP] = iconSizeDp.coerceIn(12f, 28f)
        }
    }

    suspend fun applyMotion(
        expansionStyle: ExpansionStyle,
        animationSpeed: Float,
        eventDisplayDurationMs: Long,
        hapticFeedbackEnabled: Boolean,
        autoCollapseEnabled: Boolean,
        autoCollapseDelayMs: Long,
        tapOutsideToCollapse: Boolean,
        hideInLandscape: Boolean,
        showWhenIdle: Boolean,
    ) {
        context.statusIslandDataStore.edit { prefs ->
            prefs[Keys.EXPANSION_STYLE] = expansionStyle.name
            prefs[Keys.ANIMATION_SPEED] = animationSpeed.coerceIn(0.5f, 2.0f)
            prefs[Keys.EVENT_DISPLAY_DURATION_MS] = eventDisplayDurationMs.coerceIn(2000L, 12000L)
            prefs[Keys.HAPTIC_FEEDBACK_ENABLED] = hapticFeedbackEnabled
            prefs[Keys.AUTO_COLLAPSE_ENABLED] = autoCollapseEnabled
            prefs[Keys.AUTO_COLLAPSE_DELAY_MS] = autoCollapseDelayMs.coerceIn(2500L, 20000L)
            prefs[Keys.TAP_OUTSIDE_TO_COLLAPSE] = tapOutsideToCollapse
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

    suspend fun resetDefaults() {
        context.statusIslandDataStore.edit { it.clear() }
    }
}

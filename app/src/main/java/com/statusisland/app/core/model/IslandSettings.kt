package com.statusisland.app.core.model

import androidx.annotation.StringRes
import com.statusisland.app.R

enum class FeatureId(
    @param:StringRes val titleRes: Int,
    @param:StringRes val subtitleRes: Int,
) {
    MEDIA(R.string.feature_media_title, R.string.feature_media_subtitle),
    WEATHER(R.string.feature_weather_title, R.string.feature_weather_subtitle),
    BATTERY(R.string.feature_battery_title, R.string.feature_battery_subtitle),
    VOLUME(R.string.feature_volume_title, R.string.feature_volume_subtitle),
    FLASHLIGHT(R.string.feature_flashlight_title, R.string.feature_flashlight_subtitle),
    TIMER(R.string.feature_timer_title, R.string.feature_timer_subtitle),
    STOPWATCH(R.string.feature_stopwatch_title, R.string.feature_stopwatch_subtitle),
    RECORDER(R.string.feature_recorder_title, R.string.feature_recorder_subtitle),
    CALLS(R.string.feature_calls_title, R.string.feature_calls_subtitle),
    NOTIFICATIONS(R.string.feature_notifications_title, R.string.feature_notifications_subtitle),
}

enum class IslandStyle(
    @param:StringRes val labelRes: Int,
    @param:StringRes val descriptionRes: Int,
) {
    LIQUID_GLASS(R.string.style_liquid_glass_title, R.string.style_liquid_glass_description),
    PURE_BORDERLESS(R.string.style_pure_borderless_title, R.string.style_pure_borderless_description),
    OBSIDIAN_EDGE(R.string.style_obsidian_edge_title, R.string.style_obsidian_edge_description),
    AURORA_HALO(R.string.style_aurora_halo_title, R.string.style_aurora_halo_description),
    FROST_CAPSULE(R.string.style_frost_capsule_title, R.string.style_frost_capsule_description),
}

enum class DynamicColorMode(
    @param:StringRes val labelRes: Int,
    @param:StringRes val descriptionRes: Int,
) {
    MANUAL(R.string.color_mode_manual_title, R.string.color_mode_manual_description),
    PER_APP(R.string.color_mode_per_app_title, R.string.color_mode_per_app_description),
}

enum class IslandExpansionStyle(
    @param:StringRes val labelRes: Int,
    @param:StringRes val descriptionRes: Int,
) {
    GROW(
        R.string.expansion_grow_title,
        R.string.expansion_grow_description,
    ),
    DROP_ELASTIC(
        R.string.expansion_drop_elastic_title,
        R.string.expansion_drop_elastic_description,
    ),
    BLOOM_FADE(
        R.string.expansion_bloom_fade_title,
        R.string.expansion_bloom_fade_description,
    ),
}

data class IslandSettings(
    val isIslandEnabled: Boolean = false,
    val startOnBoot: Boolean = true,
    val collapsedWidthDp: Float = 128f,
    val collapsedHeightDp: Float = 34f,
    val verticalOffsetDp: Float = 6f,
    val horizontalOffsetDp: Float = 0f,
    val dockToTopEdge: Boolean = false,
    val cornerRadiusDp: Float = 17f,
    val perCornerRadiusEnabled: Boolean = false,
    val topStartCornerDp: Float = 17f,
    val topEndCornerDp: Float = 17f,
    val bottomStartCornerDp: Float = 17f,
    val bottomEndCornerDp: Float = 17f,
    val backgroundColorArgb: Long = 0xFF000000L,
    val accentColorArgb: Long = 0xFFFFFFFFL,
    val dynamicColorMode: DynamicColorMode = DynamicColorMode.MANUAL,
    val transparency: Float = 0.94f,
    val iconSizeDp: Float = 17f,
    val eventDisplayDurationMs: Long = 4500L,
    val expansionStyle: IslandExpansionStyle = IslandExpansionStyle.GROW,
    val animationDurationMs: Int = 300,
    val animationSpeed: Float = 1.0f,
    val autoCollapseEnabled: Boolean = true,
    val autoCollapseDelayMs: Long = 6500L,
    val tapOutsideToCollapse: Boolean = true,
    val swipeDownQuickAccessEnabled: Boolean = true,
    val swipeUpToHideEnabled: Boolean = true,
    val swipeSidesToSwitchEnabled: Boolean = true,
    val keepExpandedOnInteraction: Boolean = true,
    val showCollapsedProgressRing: Boolean = true,
    val islandStyle: IslandStyle = IslandStyle.LIQUID_GLASS,
    val expandedIslandStyle: IslandStyle = IslandStyle.LIQUID_GLASS,
    val showWhenIdle: Boolean = false,
    val hideInLandscape: Boolean = true,
    val hideNotificationContent: Boolean = false,
    val showMediaTitleInCollapsed: Boolean = true,
    val showChargingPulse: Boolean = true,
    val showVolumeOverlayOnChange: Boolean = true,
    val weatherUseGps: Boolean = false,
    val weatherCityQuery: String = "",
    val weatherUseFahrenheit: Boolean = false,
    val weatherCachedJson: String? = null,
    val enabledFeatures: Set<FeatureId> = FeatureId.entries
        .filterNot { it == FeatureId.NOTIFICATIONS }
        .toSet(),
    val excludedMediaPackages: Set<String> = emptySet(),
    val excludedNotificationPackages: Set<String> = emptySet(),
) {
    fun isFeatureEnabled(featureId: FeatureId): Boolean = featureId in enabledFeatures
    fun isMediaAppAllowed(packageName: String): Boolean = packageName !in excludedMediaPackages
    fun isNotificationAppAllowed(packageName: String): Boolean = packageName !in excludedNotificationPackages

    val effectiveExpandDurationMs: Int
        get() = (animationDurationMs.coerceIn(150, 650) / animationSpeed.coerceIn(0.5f, 2.0f))
            .toInt()
            .coerceIn(90, 950)

    val effectiveCollapseDurationMs: Int
        get() = (effectiveExpandDurationMs * 0.80f)
            .toInt()
            .coerceIn(75, 760)

    fun effectiveCollapsedCornersDp(): IslandCornerRadii {
        val maxCorner = (collapsedHeightDp / 2f).coerceAtLeast(4f)
        return if (perCornerRadiusEnabled) {
            IslandCornerRadii(
                topStart = topStartCornerDp.coerceIn(0f, maxCorner),
                topEnd = topEndCornerDp.coerceIn(0f, maxCorner),
                bottomEnd = bottomEndCornerDp.coerceIn(0f, maxCorner),
                bottomStart = bottomStartCornerDp.coerceIn(0f, maxCorner),
            )
        } else {
            val r = cornerRadiusDp.coerceIn(0f, maxCorner)
            IslandCornerRadii(r, r, r, r)
        }
    }

    fun effectiveExpandedCornersDp(): IslandCornerRadii {
        val maxCorner = (collapsedHeightDp / 2f).coerceAtLeast(4f)
        fun scaleCorner(rawDp: Float): Float {
            val clamped = rawDp.coerceIn(0f, maxCorner)
            return if (clamped <= 0.5f) {
                0f
            } else {
                val ratio = (clamped / maxCorner).coerceIn(0f, 1f)
                6f + 22f * ratio
            }
        }
        val collapsed = effectiveCollapsedCornersDp()
        val scaled = IslandCornerRadii(
            topStart = scaleCorner(collapsed.topStart),
            topEnd = scaleCorner(collapsed.topEnd),
            bottomEnd = scaleCorner(collapsed.bottomEnd),
            bottomStart = scaleCorner(collapsed.bottomStart),
        )
        if (!dockToTopEdge) return scaled
        // When docked flush at the top edge, the expanded card floats cleanly below
        // the top bezel so all four corners should stay smoothly rounded.
        val minFloatingCorner = 22f
        return IslandCornerRadii(
            topStart = maxOf(scaled.topStart, scaled.bottomStart, minFloatingCorner),
            topEnd = maxOf(scaled.topEnd, scaled.bottomEnd, minFloatingCorner),
            bottomEnd = maxOf(scaled.bottomEnd, minFloatingCorner),
            bottomStart = maxOf(scaled.bottomStart, minFloatingCorner),
        )
    }
}

data class IslandCornerRadii(
    val topStart: Float,
    val topEnd: Float,
    val bottomEnd: Float,
    val bottomStart: Float,
)

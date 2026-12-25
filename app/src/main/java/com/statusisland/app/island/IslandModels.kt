package com.statusisland.app.island

import androidx.compose.runtime.Composable
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import kotlinx.coroutines.flow.StateFlow

enum class IslandPriority(val weight: Int) {
    AMBIENT(10),
    LOW(20),
    MEDIUM(40),
    HIGH(70),
    CRITICAL(100),
}

enum class IslandPresentation {
    COLLAPSED,
    EXPANDED,
    STACKED,
}

/**
 * Marker interface for feature-specific state rendered inside the island.
 * Each feature module defines its own immutable payload type.
 */
interface IslandPayload

/**
 * Normalized event emitted by any feature module into [com.statusisland.app.events.IslandEventManager].
 */
data class IslandEvent(
    val id: String,
    val featureId: FeatureId,
    val priority: IslandPriority,
    val timestampMs: Long,
    val isOngoing: Boolean,
    val expiresAtMs: Long? = null,
    val isTransientAlert: Boolean = false,
    val collapsedProgress: Float? = null,
    val collapsedProgressColorArgb: Long? = null,
    val payload: IslandPayload,
)

/**
 * Contract for any modular Status Island feature.
 * Features can be added or removed without altering the core overlay or event manager.
 */
interface IslandFeatureModule {
    val featureId: FeatureId
    val events: StateFlow<List<IslandEvent>>
    fun start()
    fun stop()
}

/**
 * UI renderer contract for a feature module inside both collapsed and expanded island states.
 */
interface IslandFeatureRenderer {
    val featureId: FeatureId

    @Composable
    fun CompactLeading(event: IslandEvent, settings: IslandSettings)

    @Composable
    fun CompactTrailing(event: IslandEvent, settings: IslandSettings)

    @Composable
    fun ExpandedContent(
        event: IslandEvent,
        settings: IslandSettings,
        onInteract: () -> Unit,
        onCollapse: () -> Unit,
    )
}

/**
 * Registry mapping [FeatureId] to its [IslandFeatureModule] and [IslandFeatureRenderer].
 */
class FeatureRegistry(
    modules: List<IslandFeatureModule>,
    renderers: List<IslandFeatureRenderer>,
) {
    val modulesById: Map<FeatureId, IslandFeatureModule> = modules.associateBy { it.featureId }
    val renderersById: Map<FeatureId, IslandFeatureRenderer> = renderers.associateBy { it.featureId }

    val allModules: List<IslandFeatureModule> = modules

    fun rendererFor(featureId: FeatureId): IslandFeatureRenderer? = renderersById[featureId]
}

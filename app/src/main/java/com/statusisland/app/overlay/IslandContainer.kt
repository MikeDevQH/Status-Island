package com.statusisland.app.overlay

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.statusisland.app.R
import com.statusisland.app.core.model.DynamicColorMode
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandCornerRadii
import com.statusisland.app.core.model.IslandExpansionStyle
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.model.IslandStyle
import com.statusisland.app.core.ui.theme.IslandColors
import com.statusisland.app.core.ui.theme.LocalIslandColors
import com.statusisland.app.core.ui.theme.buildIslandColors
import com.statusisland.app.events.IslandUiState
import com.statusisland.app.features.battery.BatteryPayload
import com.statusisland.app.features.media.MediaPayload
import com.statusisland.app.features.notifications.NotificationPayload
import com.statusisland.app.features.weather.WeatherPayload
import com.statusisland.app.island.FeatureRegistry
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandPresentation
import kotlinx.coroutines.launch
import kotlin.math.abs

private fun perAppAccentFor(event: IslandEvent): Color = when (event.featureId) {
    FeatureId.MEDIA -> {
        val payload = event.payload as? MediaPayload
        val argb = payload?.artworkAccentArgb ?: payload?.appAccentArgb
        argb?.let { Color(it) } ?: Color(0xFFFFFFFF)
    }
    FeatureId.RECORDER -> Color(0xFFEF4444)
    FeatureId.BATTERY -> {
        val payload = event.payload as? BatteryPayload
        if (payload != null && !payload.isCharging && payload.percentage <= 15) {
            Color(0xFFEF4444)
        } else {
            Color(0xFF4ADE80)
        }
    }
    FeatureId.STOPWATCH -> Color(0xFFA855F7)
    FeatureId.TIMER -> Color(0xFF7C5CFF)
    FeatureId.FLASHLIGHT -> Color(0xFFFBBF24)
    FeatureId.VOLUME -> Color(0xFF38BDF8)
    FeatureId.CALLS -> Color(0xFF22C55E)
    FeatureId.NOTIFICATIONS -> {
        val payload = event.payload as? NotificationPayload
        payload?.appAccentArgb?.let { Color(it) } ?: Color(0xFF60A5FA)
    }
    FeatureId.WEATHER -> {
        val payload = event.payload as? WeatherPayload
        payload?.condition?.accentArgb?.let { Color(it) } ?: Color(0xFFFBBF24)
    }
}

private fun resolveEventColors(
    event: IslandEvent?,
    settings: IslandSettings,
    style: IslandStyle,
): IslandColors {
    val isPerApp = settings.dynamicColorMode == DynamicColorMode.PER_APP && event != null
    val baseBg = if (isPerApp) Color(0xFF000000) else Color(settings.backgroundColorArgb)
    val effectiveAccent = if (isPerApp) perAppAccentFor(event!!) else Color(settings.accentColorArgb)

    val tintedBg = if (isPerApp && event?.featureId == FeatureId.MEDIA) {
        lerp(baseBg, effectiveAccent, 0.20f)
    } else if (isPerApp) {
        lerp(baseBg, effectiveAccent, 0.08f)
    } else {
        baseBg
    }

    val finalAlpha = when (style) {
        IslandStyle.LIQUID_GLASS -> (settings.transparency * 0.84f).coerceIn(0.42f, 0.90f)
        IslandStyle.FROST_CAPSULE -> (settings.transparency * 0.72f).coerceIn(0.48f, 0.82f)
        IslandStyle.PURE_BORDERLESS -> settings.transparency
        IslandStyle.OBSIDIAN_EDGE -> settings.transparency.coerceAtLeast(0.88f)
        IslandStyle.AURORA_HALO -> (settings.transparency * 0.94f).coerceIn(0.62f, 0.96f)
    }

    return buildIslandColors(
        background = tintedBg.copy(alpha = finalAlpha),
        accent = effectiveAccent,
    )
}

internal data class SidePeekVisibility(
    val showLeft: Boolean,
    val showRight: Boolean,
)

/**
 * Determines which outer side peeks should appear for the collapsed pill when 2+ apps are active,
 * keeping the center cutout area completely unobstructed.
 */
internal fun computeCollapsedSidePeeks(
    activeCount: Int,
    activeIndex: Int,
): SidePeekVisibility = when {
    activeCount <= 1 -> SidePeekVisibility(showLeft = false, showRight = false)
    else -> SidePeekVisibility(
        showLeft = activeIndex > 0,
        showRight = activeIndex < activeCount - 1,
    )
}

internal fun surfaceBorderFor(
    style: IslandStyle,
    colors: IslandColors,
    isOpen: Boolean,
    hasProgressRing: Boolean,
): BorderStroke? = when {
    hasProgressRing -> BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.08f))
    style == IslandStyle.PURE_BORDERLESS -> null
    // Liquid Glass stays untouched per design preference
    style == IslandStyle.LIQUID_GLASS -> BorderStroke(
        width = 1.1.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (colors.isLightSurface) 0.72f else 0.42f),
                colors.accentOnSurface.copy(alpha = if (isOpen) 0.28f else 0.18f),
                Color.White.copy(alpha = if (colors.isLightSurface) 0.28f else 0.08f),
            ),
        ),
    )
    style == IslandStyle.OBSIDIAN_EDGE -> BorderStroke(
        width = 0.95.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (colors.isLightSurface) 0.42f else 0.20f),
                Color.White.copy(alpha = if (colors.isLightSurface) 0.12f else 0.05f),
                Color.Black.copy(alpha = if (colors.isLightSurface) 0.10f else 0.35f),
            ),
        ),
    )
    style == IslandStyle.AURORA_HALO -> BorderStroke(
        width = if (isOpen) 1.55.dp else 1.35.dp,
        brush = Brush.linearGradient(
            colors = listOf(
                colors.accentOnSurface.copy(alpha = if (isOpen) 0.95f else 0.80f),
                lerp(colors.accentOnSurface, Color(0xFF60A5FA), 0.38f).copy(alpha = if (isOpen) 0.70f else 0.55f),
                colors.accent.copy(alpha = if (isOpen) 0.40f else 0.26f),
            ),
        ),
    )
    style == IslandStyle.FROST_CAPSULE -> BorderStroke(
        width = 1.0.dp,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (colors.isLightSurface) 0.85f else 0.50f),
                Color.White.copy(alpha = if (colors.isLightSurface) 0.35f else 0.14f),
                Color.White.copy(alpha = if (colors.isLightSurface) 0.58f else 0.30f),
            ),
        ),
    )
    else -> null
}

private fun Modifier.islandSurfaceFinish(
    style: IslandStyle,
    colors: IslandColors,
    isOpen: Boolean,
): Modifier = when (style) {
    // Liquid Glass stays strictly untouched
    IslandStyle.LIQUID_GLASS -> this.background(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (colors.isLightSurface) 0.26f else 0.12f),
                Color.Transparent,
                colors.accentOnSurface.copy(alpha = if (colors.isLightSurface) 0.05f else 0.06f),
            ),
        ),
    )
    IslandStyle.PURE_BORDERLESS -> this
    IslandStyle.OBSIDIAN_EDGE -> this.drawWithCache {
        val metallicSheen = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (colors.isLightSurface) 0.18f else 0.085f),
                Color.Transparent,
                Color.Black.copy(alpha = if (colors.isLightSurface) 0.06f else 0.22f),
            ),
            start = Offset(0f, 0f),
            end = Offset(size.width * 0.85f, size.height),
        )
        val topBevel = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = if (colors.isLightSurface) 0.36f else 0.16f),
                Color.Transparent,
            ),
        )
        onDrawBehind {
            drawRect(brush = metallicSheen)
            drawRect(
                brush = topBevel,
                topLeft = Offset(size.width * 0.12f, 0f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.76f, 1.dp.toPx()),
            )
        }
    }
    IslandStyle.AURORA_HALO -> this.drawWithCache {
        val auraRadius = maxOf(size.width, size.height) * 0.78f
        val leftGlow = Brush.radialGradient(
            colors = listOf(
                colors.accentOnSurface.copy(alpha = if (isOpen) 0.22f else 0.20f),
                Color.Transparent,
            ),
            center = Offset(size.width * 0.16f, size.height * 0.05f),
            radius = auraRadius,
        )
        val rightGlow = Brush.radialGradient(
            colors = listOf(
                lerp(colors.accent, Color(0xFF818CF8), 0.35f).copy(alpha = if (isOpen) 0.16f else 0.14f),
                Color.Transparent,
            ),
            center = Offset(size.width * 0.88f, size.height * 0.92f),
            radius = auraRadius * 0.82f,
        )
        onDrawBehind {
            drawRect(brush = leftGlow)
            drawRect(brush = rightGlow)
        }
    }
    IslandStyle.FROST_CAPSULE -> this.drawWithCache {
        val frostWash = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (colors.isLightSurface) 0.34f else 0.18f),
                Color.White.copy(alpha = if (colors.isLightSurface) 0.14f else 0.06f),
                Color.White.copy(alpha = if (colors.isLightSurface) 0.24f else 0.11f),
            ),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height),
        )
        val pearlBand = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (colors.isLightSurface) 0.24f else 0.12f),
                Color.Transparent,
            ),
            startY = 0f,
            endY = (size.height * 0.45f).coerceAtLeast(1f),
        )
        onDrawBehind {
            drawRect(brush = frostWash)
            drawRect(brush = pearlBand)
        }
    }
}

private fun shadowForStyle(
    style: IslandStyle,
    colors: IslandColors,
    isOpen: Boolean,
): Triple<Dp, Color, Color> = when (style) {
    IslandStyle.PURE_BORDERLESS -> if (isOpen) {
        Triple(14.dp, Color.Black.copy(alpha = 0.40f), Color.Black.copy(alpha = 0.48f))
    } else {
        Triple(0.dp, Color.Transparent, Color.Transparent)
    }
    IslandStyle.AURORA_HALO -> if (isOpen) {
        Triple(18.dp, colors.accentOnSurface.copy(alpha = 0.38f), colors.accentOnSurface.copy(alpha = 0.46f))
    } else {
        Triple(8.dp, colors.accentOnSurface.copy(alpha = 0.34f), colors.accentOnSurface.copy(alpha = 0.40f))
    }
    IslandStyle.FROST_CAPSULE -> if (isOpen) {
        Triple(14.dp, Color.White.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.26f))
    } else {
        Triple(6.dp, Color.White.copy(alpha = 0.14f), Color.Black.copy(alpha = 0.20f))
    }
    IslandStyle.OBSIDIAN_EDGE -> if (isOpen) {
        Triple(18.dp, Color.Black.copy(alpha = 0.50f), Color.Black.copy(alpha = 0.58f))
    } else {
        Triple(7.dp, Color.Black.copy(alpha = 0.42f), Color.Black.copy(alpha = 0.48f))
    }
    // Liquid Glass stays untouched
    IslandStyle.LIQUID_GLASS -> if (isOpen) {
        Triple(16.dp, colors.accent.copy(alpha = 0.24f), colors.accent.copy(alpha = 0.30f))
    } else {
        Triple(5.dp, colors.accent.copy(alpha = 0.24f), colors.accent.copy(alpha = 0.30f))
    }
}

data class IslandQuickAction(
    val id: String,
    val featureId: FeatureId,
    val label: String,
    val icon: ImageVector,
    val isActive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Computes damped harmonic spring stiffness calibrated so 98% settle time matches [durationMs].
 */
internal fun stiffnessForDurationMs(durationMs: Int, dampingRatio: Float = 0.74f): Float {
    val sec = (durationMs.coerceIn(90, 950) / 1000f)
    val omega = 4.0f / (dampingRatio.coerceIn(0.45f, 1.0f) * sec)
    return (omega * omega).coerceIn(55f, 2200f)
}

private val EmphasizedDecelerate = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

private fun enterSpecFor(settings: IslandSettings): AnimationSpec<Float> {
    val ms = settings.effectiveExpandDurationMs
    return when (settings.expansionStyle) {
        IslandExpansionStyle.GROW -> tween(durationMillis = ms, easing = EmphasizedDecelerate)
        IslandExpansionStyle.DROP_ELASTIC -> spring(
            dampingRatio = 0.62f,
            stiffness = stiffnessForDurationMs(ms, dampingRatio = 0.62f),
        )
        IslandExpansionStyle.BLOOM_FADE -> tween(durationMillis = ms, easing = FastOutSlowInEasing)
    }
}

private fun exitSpecFor(settings: IslandSettings): AnimationSpec<Float> {
    val ms = settings.effectiveCollapseDurationMs
    return when (settings.expansionStyle) {
        IslandExpansionStyle.GROW -> tween(durationMillis = ms, easing = EmphasizedAccelerate)
        IslandExpansionStyle.DROP_ELASTIC -> tween(durationMillis = ms, easing = FastOutLinearInEasing)
        IslandExpansionStyle.BLOOM_FADE -> tween(durationMillis = ms, easing = FastOutLinearInEasing)
    }
}

private fun Modifier.islandExpansionTransform(
    progress: () -> Float,
    settings: IslandSettings,
    isCard: Boolean,
): Modifier = graphicsLayer {
    val raw = progress()
    val clamped = raw.coerceIn(0f, 1f)
    transformOrigin = TransformOrigin(0.5f, 0f)
    when (settings.expansionStyle) {
        IslandExpansionStyle.GROW -> {
            // Subtle, faithful growth from pill proportions downward & exact shrink back
            val baseX = (settings.collapsedWidthDp / 342f).coerceIn(0.32f, 0.80f)
            val baseY = (settings.collapsedHeightDp / (if (isCard) 150f else 220f)).coerceIn(0.24f, 0.62f)
            scaleX = baseX + (1f - baseX) * clamped
            scaleY = baseY + (1f - baseY) * clamped
            translationY = 0f
            alpha = (0.18f + 0.82f * (clamped * 1.4f).coerceIn(0f, 1f))
        }
        IslandExpansionStyle.DROP_ELASTIC -> {
            // Noticeable elastic drop straight down from top cutout with subtle spring overshoot
            scaleX = 0.86f + 0.14f * raw.coerceIn(0f, 1.10f)
            scaleY = 0.78f + 0.22f * raw.coerceIn(0f, 1.12f)
            translationY = (1f - raw) * (-42.dp.toPx())
            alpha = (clamped * 1.55f).coerceIn(0f, 1f)
        }
        IslandExpansionStyle.BLOOM_FADE -> {
            // Calm, silky fade + gentle centered zoom (no drop, no bounce)
            scaleX = 0.88f + 0.12f * clamped
            scaleY = 0.88f + 0.12f * clamped
            translationY = 0f
            alpha = clamped
        }
    }
}

enum class IslandRenderSlot {
    ALL,
    COLLAPSED_ONLY,
    OPEN_ONLY,
}

@Composable
fun StatusIslandContainer(
    uiState: IslandUiState,
    settings: IslandSettings,
    registry: FeatureRegistry,
    onToggleExpand: () -> Unit,
    onOpenStack: () -> Unit,
    onCollapse: () -> Unit,
    onDismissEvent: (String) -> Unit,
    onHideIsland: () -> Unit,
    onInteract: () -> Unit,
    onNextEvent: () -> Unit,
    onPreviousEvent: () -> Unit,
    onSelectEvent: (String) -> Unit,
    quickActions: List<IslandQuickAction> = emptyList(),
    renderSlot: IslandRenderSlot = IslandRenderSlot.ALL,
    isOpenTargetVisible: Boolean = true,
    collapsedRotationDegrees: Float = 0f,
    onCloseAnimationFinished: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val reduceMotion = remember {
        runCatching { !ValueAnimator.areAnimatorsEnabled() }.getOrDefault(false)
    }
    val dismissOffsetY = remember { Animatable(0f) }
    val dismissAlpha = remember { Animatable(1f) }
    val dragPullY = remember { Animatable(0f) }
    val dragPullX = remember { Animatable(0f) }
    var switchDirection by remember { mutableIntStateOf(1) }
    var lastTrackedEventId by remember { mutableStateOf(uiState.primaryEvent?.id) }
    var lastTrackedEventIndex by remember { mutableIntStateOf(uiState.activeIndex) }
    var isDismissing by remember { mutableStateOf(false) }

    // Always expose fresh state & callbacks inside pointerInput gestures so
    // switching tabs never gets stuck on a stale activeIndex closure.
    val latestUiState by rememberUpdatedState(uiState)
    val latestSettings by rememberUpdatedState(settings)
    val latestOnOpenStack by rememberUpdatedState(onOpenStack)
    val latestOnCollapse by rememberUpdatedState(onCollapse)
    val latestOnPreviousEvent by rememberUpdatedState(onPreviousEvent)
    val latestOnNextEvent by rememberUpdatedState(onNextEvent)
    val latestOnToggleExpand by rememberUpdatedState(onToggleExpand)

    LaunchedEffect(uiState.primaryEvent?.id, uiState.activeIndex) {
        val newId = uiState.primaryEvent?.id
        val newIdx = uiState.activeIndex
        if (newId != null && newId != lastTrackedEventId && lastTrackedEventIndex >= 0 && newIdx >= 0) {
            val count = uiState.activeEvents.size
            if (count > 1 && newIdx != lastTrackedEventIndex) {
                // Infer circular direction only if not just explicitly set by a swipe/wing tap
                val deltaForward = (newIdx - lastTrackedEventIndex + count) % count
                val deltaBackward = (lastTrackedEventIndex - newIdx + count) % count
                switchDirection = when {
                    deltaForward == 1 -> 1
                    deltaBackward == 1 -> -1
                    newIdx > lastTrackedEventIndex -> 1
                    else -> -1
                }
            }
        }
        lastTrackedEventId = newId
        lastTrackedEventIndex = newIdx
    }

    LaunchedEffect(uiState.isHiddenByUser) {
        if (!uiState.isHiddenByUser && !isDismissing) {
            dismissOffsetY.snapTo(0f)
            dismissAlpha.snapTo(1f)
            dragPullY.snapTo(0f)
            dragPullX.snapTo(0f)
        }
    }

    fun triggerSwipeUpHide() {
        if (isDismissing) return
        isDismissing = true
        if (reduceMotion) {
            onHideIsland()
            isDismissing = false
            return
        }
        scope.launch {
            dragPullY.snapTo(0f)
            val targetOffsetPx = with(density) { (-110).dp.toPx() }
            launch {
                dismissOffsetY.animateTo(
                    targetValue = targetOffsetPx,
                    animationSpec = tween(durationMillis = 220, easing = FastOutLinearInEasing),
                )
            }
            dismissAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 190, easing = FastOutLinearInEasing),
            )
            onHideIsland()
            dismissOffsetY.snapTo(0f)
            dismissAlpha.snapTo(1f)
            isDismissing = false
        }
    }
    val latestTriggerSwipeUpHide by rememberUpdatedState(::triggerSwipeUpHide)
    val presentation = uiState.presentation
    val primaryEvent = uiState.primaryEvent
    val effectivePresentation = when {
        presentation == IslandPresentation.STACKED -> IslandPresentation.STACKED
        primaryEvent == null -> IslandPresentation.COLLAPSED
        else -> presentation
    }
    val isExpanded = when (renderSlot) {
        IslandRenderSlot.COLLAPSED_ONLY -> false
        IslandRenderSlot.OPEN_ONLY -> effectivePresentation == IslandPresentation.EXPANDED
        IslandRenderSlot.ALL -> effectivePresentation == IslandPresentation.EXPANDED
    }
    val isStacked = when (renderSlot) {
        IslandRenderSlot.COLLAPSED_ONLY -> false
        IslandRenderSlot.OPEN_ONLY -> effectivePresentation == IslandPresentation.STACKED
        IslandRenderSlot.ALL -> effectivePresentation == IslandPresentation.STACKED
    }
    val isOpen = isExpanded || isStacked

    val currentCorners = if (isExpanded) {
        settings.effectiveExpandedCornersDp()
    } else {
        settings.effectiveCollapsedCornersDp()
    }
    val shape = RoundedCornerShape(
        topStart = currentCorners.topStart.dp,
        topEnd = currentCorners.topEnd.dp,
        bottomEnd = currentCorners.bottomEnd.dp,
        bottomStart = currentCorners.bottomStart.dp,
    )

    val activeStyle = if (isExpanded) settings.expandedIslandStyle else settings.islandStyle

    // Key remember on media cover/app accents AND title so cover color updates live on EVERY song!
    val mediaPayload = primaryEvent?.payload as? MediaPayload
    val notifPayload = primaryEvent?.payload as? NotificationPayload
    val batteryPayload = primaryEvent?.payload as? BatteryPayload
    val weatherPayload = primaryEvent?.payload as? WeatherPayload
    val islandColors = remember(
        primaryEvent?.id,
        primaryEvent?.featureId,
        mediaPayload?.artworkAccentArgb,
        mediaPayload?.appAccentArgb,
        mediaPayload?.title,
        notifPayload?.appAccentArgb,
        batteryPayload?.isCharging,
        batteryPayload?.percentage,
        weatherPayload?.condition,
        settings.backgroundColorArgb,
        settings.accentColorArgb,
        settings.dynamicColorMode,
        settings.transparency,
        activeStyle,
    ) {
        resolveEventColors(primaryEvent, settings, activeStyle)
    }

    val collapsedProgress = if (
        settings.showCollapsedProgressRing &&
        !isExpanded
    ) {
        primaryEvent?.collapsedProgress?.coerceIn(0f, 1f)
    } else {
        null
    }
    val ringColor = if (settings.dynamicColorMode == DynamicColorMode.PER_APP) {
        primaryEvent?.collapsedProgressColorArgb?.let { Color(it) } ?: islandColors.accentOnSurface
    } else {
        islandColors.accentOnSurface
    }

    val borderStroke = if (isStacked || (collapsedProgress != null && settings.dockToTopEdge)) {
        null
    } else {
        surfaceBorderFor(
            style = activeStyle,
            colors = islandColors,
            isOpen = isOpen,
            hasProgressRing = collapsedProgress != null,
        )
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale = remember { Animatable(1f) }
    LaunchedEffect(isPressed, isExpanded, reduceMotion) {
        if (!isExpanded && !reduceMotion) {
            pressScale.animateTo(
                targetValue = if (isPressed) 0.94f else 1f,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
        } else {
            pressScale.snapTo(1f)
        }
    }

    Box(
        modifier = modifier
            .then(
                if (!isOpen && collapsedRotationDegrees != 0f) {
                    Modifier.rotateQuarterTurn(collapsedRotationDegrees)
                } else {
                    Modifier
                },
            )
            .graphicsLayer {
                translationY = dismissOffsetY.value + dragPullY.value
                alpha = dismissAlpha.value
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        CompositionLocalProvider(LocalIslandColors provides islandColors) {
            if (isStacked) {
                StackedDeckContainer(
                    events = uiState.activeEvents,
                    quickActions = quickActions,
                    settings = settings,
                    registry = registry,
                    reduceMotion = reduceMotion,
                    targetVisible = isOpenTargetVisible,
                    onInteract = onInteract,
                    onCollapse = onCollapse,
                    onCloseAnimationFinished = onCloseAnimationFinished,
                    onDismissEvent = onDismissEvent,
                    onHideIsland = { triggerSwipeUpHide() },
                    onSelectAndExpand = onSelectEvent,
                )
            } else {
                val expandProgress = remember {
                    Animatable(if (!isExpanded || reduceMotion) 1f else 0f)
                }
                var lastWasExpanded by remember { mutableStateOf(false) }
                LaunchedEffect(
                    isExpanded,
                    isOpenTargetVisible,
                    primaryEvent?.id,
                    settings.expansionStyle,
                    reduceMotion,
                ) {
                    if (!isExpanded) {
                        lastWasExpanded = false
                        expandProgress.snapTo(1f)
                        return@LaunchedEffect
                    }
                    if (isOpenTargetVisible) {
                        val justExpanded = !lastWasExpanded
                        lastWasExpanded = true
                        if (reduceMotion) {
                            expandProgress.snapTo(1f)
                        } else {
                            if (justExpanded) {
                                expandProgress.snapTo(0f)
                            }
                            expandProgress.animateTo(
                                targetValue = 1f,
                                animationSpec = enterSpecFor(settings),
                            )
                        }
                    } else {
                        lastWasExpanded = true
                        if (reduceMotion) {
                            expandProgress.snapTo(0f)
                        } else {
                            expandProgress.animateTo(
                                targetValue = 0f,
                                animationSpec = exitSpecFor(settings),
                            )
                        }
                        onCloseAnimationFinished?.invoke()
                    }
                }
                val (shadowElev, shadowAmbient, shadowSpot) = shadowForStyle(
                    style = activeStyle,
                    colors = islandColors,
                    isOpen = isExpanded,
                )
                val activeCount = uiState.activeEvents.size
                val currentIdx = uiState.activeIndex.coerceAtLeast(0)
                val sidePeeks = if (!isExpanded && primaryEvent != null && settings.swipeSidesToSwitchEnabled) {
                    computeCollapsedSidePeeks(activeCount = activeCount, activeIndex = currentIdx)
                } else {
                    SidePeekVisibility(showLeft = false, showRight = false)
                }
                val wingWidthDp = 10.dp
                val hasAnySideWing = sidePeeks.showLeft || sidePeeks.showRight
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.graphicsLayer {
                        if (!isExpanded) {
                            scaleX = pressScale.value
                            scaleY = pressScale.value
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                        }
                    },
                ) {
                    if (sidePeeks.showLeft) {
                        CollapsedSidePeekWing(
                            style = activeStyle,
                            colors = islandColors,
                            corners = currentCorners,
                            pillHeightDp = settings.collapsedHeightDp,
                            isLeft = true,
                            onClick = {
                                switchDirection = -1
                                onPreviousEvent()
                            },
                        )
                    } else if (hasAnySideWing) {
                        // Mirror empty space so the pill stays dead-center over the camera cutout
                        Spacer(modifier = Modifier.width(wingWidthDp))
                    }

                    Surface(
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = dragPullX.value
                            }
                            .then(
                                if (isExpanded) {
                                    Modifier.islandExpansionTransform(
                                        progress = { expandProgress.value },
                                        settings = settings,
                                        isCard = true,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .shadow(
                                elevation = shadowElev,
                                shape = shape,
                                ambientColor = shadowAmbient,
                                spotColor = shadowSpot,
                            )
                        .then(
                            if (collapsedProgress != null) {
                                Modifier.progressPillBorder(
                                    progress = collapsedProgress,
                                    corners = currentCorners,
                                    color = ringColor,
                                    trackColor = islandColors.onSurface.copy(alpha = 0.08f),
                                    openTopEdge = settings.dockToTopEdge,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .pointerInput(isOpen) {
                            if (isOpen) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitPointerEvent(PointerEventPass.Initial)
                                        onInteract()
                                    }
                                }
                            }
                        }
                        .pointerInput(isExpanded, reduceMotion) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var totalDx = 0f
                                var totalDy = 0f
                                var lastX = down.position.x
                                var lastY = down.position.y
                                var triggered = false
                                var blockedSwipe = false
                                val slop = viewConfiguration.touchSlop * 1.3f

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        if (change.isConsumed && !triggered && !blockedSwipe) break

                                        val dx = change.position.x - lastX
                                        val dy = change.position.y - lastY
                                        lastX = change.position.x
                                        lastY = change.position.y
                                        totalDx += dx
                                        totalDy += dy

                                        val curUiState = latestUiState
                                        val curSettings = latestSettings
                                        val activeSize = curUiState.activeEvents.size
                                        val curIdx = curUiState.activeIndex.coerceAtLeast(0)

                                        if (triggered || blockedSwipe) {
                                            // Keep consuming the rest of the drag so clickable never fires on release
                                            change.consume()
                                            if (blockedSwipe && !reduceMotion && curSettings.swipeSidesToSwitchEnabled && activeSize > 1) {
                                                val maxPullX = with(density) { 10.dp.toPx() }
                                                val dampedX = (totalDx * 0.06f).coerceIn(-maxPullX, maxPullX)
                                                scope.launch { dragPullX.snapTo(dampedX) }
                                            }
                                            continue
                                        }

                                        val absX = abs(totalDx)
                                        val absY = abs(totalDy)
                                        // Tactile rubber-band drag feedback while pulling horizontally or vertically
                                        if (!reduceMotion &&
                                            absX > absY &&
                                            curSettings.swipeSidesToSwitchEnabled &&
                                            activeSize > 1
                                        ) {
                                            val canPrev = curIdx > 0
                                            val canNext = curIdx < curUiState.activeEvents.lastIndex
                                            val maxPullX = with(density) { 14.dp.toPx() }
                                            val factor = when {
                                                totalDx > 0f && canPrev -> 0.22f
                                                totalDx < 0f && canNext -> 0.22f
                                                else -> 0.06f // Subtle edge resistance at left/right limit
                                            }
                                            val dampedX = (totalDx * factor).coerceIn(-maxPullX, maxPullX)
                                            scope.launch { dragPullX.snapTo(dampedX) }
                                        } else if (!isExpanded && !reduceMotion && absY > absX) {
                                            val maxPullDown = with(density) { 18.dp.toPx() }
                                            val maxPullUp = with(density) { -14.dp.toPx() }
                                            val canDown = curSettings.swipeDownQuickAccessEnabled || activeSize > 0
                                            val canUp = curSettings.swipeUpToHideEnabled
                                            val damped = when {
                                                totalDy > 0f && canDown -> (totalDy * 0.28f).coerceAtMost(maxPullDown)
                                                totalDy < 0f && canUp -> (totalDy * 0.28f).coerceAtLeast(maxPullUp)
                                                else -> 0f
                                            }
                                            if (damped != 0f) {
                                                scope.launch { dragPullY.snapTo(damped) }
                                            }
                                        }

                                        if (absY > slop && absY > absX * 1.2f) {
                                            if (!isExpanded && totalDy > 0f &&
                                                (curSettings.swipeDownQuickAccessEnabled || activeSize > 0)
                                            ) {
                                                // Swipe DOWN on collapsed pill -> unfold quick access / stacked deck
                                                triggered = true
                                                change.consume()
                                                scope.launch {
                                                    dragPullY.snapTo(0f)
                                                    dragPullX.snapTo(0f)
                                                }
                                                latestOnOpenStack()
                                            } else if (!isExpanded && totalDy < 0f && curSettings.swipeUpToHideEnabled) {
                                                // Swipe UP on collapsed pill -> slide up & hide all pills completely
                                                triggered = true
                                                change.consume()
                                                scope.launch { dragPullX.snapTo(0f) }
                                                latestTriggerSwipeUpHide()
                                            } else if (isExpanded && totalDy < 0f) {
                                                // Swipe UP on expanded card -> collapse back to pill
                                                triggered = true
                                                change.consume()
                                                scope.launch { dragPullX.snapTo(0f) }
                                                latestOnCollapse()
                                            }
                                        } else if (
                                            curSettings.swipeSidesToSwitchEnabled &&
                                            activeSize > 1 &&
                                            absX > slop &&
                                            absX > absY * 1.2f
                                        ) {
                                            val wantsPrev = totalDx > 0f
                                            val canSwitch = if (wantsPrev) {
                                                curIdx > 0
                                            } else {
                                                curIdx < curUiState.activeEvents.lastIndex
                                            }
                                            change.consume()
                                            if (canSwitch) {
                                                triggered = true
                                                if (wantsPrev) {
                                                    switchDirection = -1
                                                    latestOnPreviousEvent()
                                                } else {
                                                    switchDirection = 1
                                                    latestOnNextEvent()
                                                }
                                            } else {
                                                // At boundary: consume drag so it never collapses expanded card!
                                                blockedSwipe = true
                                            }
                                        }
                                    }
                                } finally {
                                    if (dragPullY.value != 0f) {
                                        scope.launch {
                                            dragPullY.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    stiffness = Spring.StiffnessMedium,
                                                    dampingRatio = 0.85f,
                                                ),
                                            )
                                        }
                                    }
                                    if (dragPullX.value != 0f) {
                                        scope.launch {
                                            dragPullX.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    stiffness = Spring.StiffnessMediumLow,
                                                    dampingRatio = 0.85f,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                if (latestUiState.hasActiveEvent) {
                                    latestOnToggleExpand()
                                }
                            },
                        ),
                    shape = shape,
                    color = islandColors.background,
                    border = borderStroke,
                ) {
                    Box(
                        modifier = Modifier
                            .islandSurfaceFinish(
                                style = activeStyle,
                                colors = islandColors,
                                isOpen = isExpanded,
                            ),
                    ) {
                        if (!isExpanded || primaryEvent == null) {
                            CollapsedIslandContent(
                                primaryEvent = primaryEvent,
                                switchDirection = switchDirection,
                                reduceMotion = reduceMotion,
                                settings = settings,
                                registry = registry,
                            )
                        } else {
                            ExpandedIslandShell(
                                event = primaryEvent,
                                uiState = uiState,
                                switchDirection = switchDirection,
                                reduceMotion = reduceMotion,
                                settings = settings,
                                registry = registry,
                                onInteract = onInteract,
                                onCollapse = onCollapse,
                                onDismissEvent = onDismissEvent,
                                onSelectEvent = { id ->
                                    val targetIdx = uiState.activeEvents.indexOfFirst { it.id == id }
                                    val curIdx = uiState.activeIndex
                                    if (targetIdx >= 0 && curIdx >= 0 && targetIdx != curIdx) {
                                        switchDirection = if (targetIdx > curIdx) 1 else -1
                                    }
                                    onSelectEvent(id)
                                },
                            )
                        }
                    }
                    }

                    if (sidePeeks.showRight) {
                        CollapsedSidePeekWing(
                            style = activeStyle,
                            colors = islandColors,
                            corners = currentCorners,
                            pillHeightDp = settings.collapsedHeightDp,
                            isLeft = false,
                            onClick = {
                                switchDirection = 1
                                onNextEvent()
                            },
                        )
                    } else if (hasAnySideWing) {
                        Spacer(modifier = Modifier.width(wingWidthDp))
                    }
                }
            }
        }
    }
}

private fun Modifier.rotateQuarterTurn(degrees: Float): Modifier =
    this.layout { measurable, constraints ->
        val placeable = measurable.measure(
            constraints.copy(
                minWidth = constraints.minHeight,
                maxWidth = constraints.maxHeight,
                minHeight = constraints.minWidth,
                maxHeight = constraints.maxWidth,
            ),
        )
        layout(placeable.height, placeable.width) {
            placeable.placeWithLayer(
                x = (placeable.height - placeable.width) / 2,
                y = (placeable.width - placeable.height) / 2,
            ) {
                rotationZ = degrees
                transformOrigin = TransformOrigin.Center
            }
        }
    }

private fun Modifier.progressPillBorder(
    progress: Float,
    corners: IslandCornerRadii,
    color: Color,
    trackColor: Color,
    openTopEdge: Boolean,
): Modifier = drawWithContent {
    drawContent()
    val strokePx = 2.dp.toPx()
    val inset = strokePx * 0.5f
    val rectW = size.width - strokePx
    val rectH = size.height - strokePx
    if (rectW <= 0f || rectH <= 0f) return@drawWithContent
    val maxR = minOf(rectW, rectH) * 0.5f
    fun radiusPx(dpVal: Float) = dpVal.dp.toPx().coerceIn(0f, maxR)
    fun cap(dpVal: Float) = CornerRadius(radiusPx(dpVal), radiusPx(dpVal))

    val fullPath = if (openTopEdge) {
        // U-shaped contour strictly omitting the top edge:
        // top-left -> left edge down -> bottom-left arc -> bottom -> bottom-right arc -> right edge up
        val left = inset
        val top = inset
        val right = inset + rectW
        val bottom = inset + rectH
        val rTL = radiusPx(corners.topStart)
        val rTR = radiusPx(corners.topEnd)
        val rBL = radiusPx(corners.bottomStart)
        val rBR = radiusPx(corners.bottomEnd)
        Path().apply {
            moveTo(left, top + rTL)
            lineTo(left, bottom - rBL)
            if (rBL > 0f) {
                arcTo(
                    rect = Rect(left, bottom - 2f * rBL, left + 2f * rBL, bottom),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false,
                )
            }
            lineTo(right - rBR, bottom)
            if (rBR > 0f) {
                arcTo(
                    rect = Rect(right - 2f * rBR, bottom - 2f * rBR, right, bottom),
                    startAngleDegrees = 90f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false,
                )
            }
            lineTo(right, top + rTR)
        }
    } else {
        Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = inset,
                    top = inset,
                    right = inset + rectW,
                    bottom = inset + rectH,
                    topLeftCornerRadius = cap(corners.topStart),
                    topRightCornerRadius = cap(corners.topEnd),
                    bottomRightCornerRadius = cap(corners.bottomEnd),
                    bottomLeftCornerRadius = cap(corners.bottomStart),
                ),
            )
        }
    }

    if (openTopEdge) {
        drawPath(
            path = fullPath,
            color = trackColor,
            style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
        )
    }

    val measure = PathMeasure()
    measure.setPath(fullPath, forceClosed = false)
    val len = measure.length
    val segment = Path()
    val clamped = progress.coerceIn(0.03f, 1f)
    measure.getSegment(0f, len * clamped, segment, startWithMoveTo = true)
    drawPath(
        path = segment,
        color = color,
        style = Stroke(width = strokePx, cap = StrokeCap.Round),
    )
}

private fun Modifier.deckCascadeItem(
    progress: () -> Float,
    index: Int,
): Modifier = graphicsLayer {
    val p = progress().coerceIn(0f, 1.08f)
    val start = (index * 0.08f).coerceAtMost(0.32f)
    val span = (1f - start).coerceAtLeast(0.2f)
    val localT = ((p - start) / span).coerceIn(0f, 1.06f)
    val clampedT = localT.coerceIn(0f, 1f)
    alpha = (clampedT * 1.45f).coerceIn(0f, 1f)
    translationY = (1f - localT) * ((-28f - index * 10f) * density)
    scaleX = 0.90f + 0.10f * clampedT
    scaleY = 0.86f + 0.14f * clampedT
    transformOrigin = TransformOrigin(0.5f, 0f)
}

@Composable
private fun StackedDeckContainer(
    events: List<IslandEvent>,
    quickActions: List<IslandQuickAction>,
    settings: IslandSettings,
    registry: FeatureRegistry,
    reduceMotion: Boolean,
    targetVisible: Boolean,
    onInteract: () -> Unit,
    onCollapse: () -> Unit,
    onCloseAnimationFinished: (() -> Unit)?,
    onDismissEvent: (String) -> Unit,
    onHideIsland: () -> Unit,
    onSelectAndExpand: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val maxDeckHeight = (configuration.screenHeightDp * 0.72f).dp.coerceIn(380.dp, 600.dp)
    val cardsScrollState = rememberScrollState()
    val deckProgress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val closeDragY = remember { Animatable(0f) }
    var isClosing by remember { mutableStateOf(false) }
    var hasBeenVisible by remember { mutableStateOf(targetVisible) }

    LaunchedEffect(targetVisible, reduceMotion) {
        if (targetVisible) {
            hasBeenVisible = true
            isClosing = false
            closeDragY.snapTo(0f)
            if (reduceMotion) {
                deckProgress.snapTo(1f)
            } else {
                deckProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = enterSpecFor(settings),
                )
            }
        } else if (hasBeenVisible) {
            isClosing = true
            closeDragY.snapTo(0f)
            if (reduceMotion) {
                deckProgress.snapTo(0f)
            } else {
                deckProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = exitSpecFor(settings),
                )
            }
            onCloseAnimationFinished?.invoke()
        }
    }

    fun animateCloseThenCollapse() {
        if (isClosing) return
        isClosing = true
        if (reduceMotion) {
            onCollapse()
            return
        }
        scope.launch {
            launch { closeDragY.snapTo(0f) }
            deckProgress.animateTo(
                targetValue = 0f,
                animationSpec = exitSpecFor(settings),
            )
            onCollapse()
        }
    }
    val latestAnimateClose by rememberUpdatedState(::animateCloseThenCollapse)

    val activeFeatureIds = remember(events) { events.map { it.featureId }.toSet() }
    val availableQuickActions = remember(
        quickActions,
        activeFeatureIds,
        settings.enabledFeatures,
        settings.swipeDownQuickAccessEnabled,
    ) {
        if (!settings.swipeDownQuickAccessEnabled) {
            emptyList()
        } else {
            quickActions.filter { action ->
                settings.isFeatureEnabled(action.featureId) && action.featureId !in activeFeatureIds
            }
        }
    }

    val isScrollable by remember {
        derivedStateOf { cardsScrollState.canScrollForward || cardsScrollState.canScrollBackward }
    }

    val closeOnSwipeUpModifier = Modifier.pointerInput(reduceMotion) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var dy = 0f
            var lastY = down.position.y
            var triggered = false
            try {
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Main)
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed || ch.isConsumed) break
                    dy += ch.position.y - lastY
                    lastY = ch.position.y
                    if (!triggered && !reduceMotion && dy < 0f) {
                        scope.launch { closeDragY.snapTo((dy * 0.35f).coerceAtLeast(-28f)) }
                    }
                    if (!triggered && dy < -70f) {
                        triggered = true
                        ch.consume()
                        latestAnimateClose()
                    }
                }
            } finally {
                if (!triggered && closeDragY.value != 0f) {
                    scope.launch {
                        closeDragY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMedium,
                                dampingRatio = 0.85f,
                            ),
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .width(346.dp)
            .heightIn(max = maxDeckHeight)
            .graphicsLayer {
                translationY = closeDragY.value
            }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(closeOnSwipeUpModifier)
                .deckCascadeItem(progress = { deckProgress.value }, index = 0)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (events.size >= 2) {
                val badgeText = if (isScrollable) {
                    stringResource(R.string.active_events_count_swipe, events.size)
                } else {
                    stringResource(R.string.active_events_count, events.size)
                }
                Text(
                    text = badgeText,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .clickable { onHideIsland() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.island_remove),
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        // Only active expanded cards scroll when they exceed available height;
        // Quick Access Dock below stays pinned and 100% visible at all times.
        if (events.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(cardsScrollState)
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                events.forEachIndexed { idx, item ->
                    val expandedStyle = settings.expandedIslandStyle
                    val cardColors = resolveEventColors(item, settings, expandedStyle)
                    val cardShape = RoundedCornerShape(26.dp)
                    CompositionLocalProvider(LocalIslandColors provides cardColors) {
                        val (cardElev, cardAmbient, cardSpot) = shadowForStyle(
                            style = expandedStyle,
                            colors = cardColors,
                            isOpen = true,
                        )
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .deckCascadeItem(
                                    progress = { deckProgress.value },
                                    index = (idx + 1).coerceAtMost(3),
                                )
                                .shadow(
                                    elevation = cardElev,
                                    shape = cardShape,
                                    ambientColor = cardAmbient,
                                    spotColor = cardSpot,
                                )
                                .clickable { onSelectAndExpand(item.id) },
                            shape = cardShape,
                            color = cardColors.background,
                            border = surfaceBorderFor(
                                style = expandedStyle,
                                colors = cardColors,
                                isOpen = true,
                                hasProgressRing = false,
                            ),
                        ) {
                            Box(
                                modifier = Modifier
                                    .islandSurfaceFinish(
                                        style = expandedStyle,
                                        colors = cardColors,
                                        isOpen = true,
                                    )
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(cardColors.accentOnSurface),
                                            )
                                            Text(
                                                text = stringResource(item.featureId.titleRes).uppercase(),
                                                color = cardColors.onSurfaceMuted,
                                                fontSize = 10.sp,
                                                letterSpacing = 0.6.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(cardColors.chipBackground)
                                                .clickable {
                                                    onInteract()
                                                    onDismissEvent(item.id)
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(
                                                    R.string.island_remove_feature,
                                                    stringResource(item.featureId.titleRes),
                                                ),
                                                tint = cardColors.onSurface,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    val renderer = registry.rendererFor(item.featureId)
                                    if (renderer != null) {
                                        renderer.ExpandedContent(
                                            event = item,
                                            settings = settings,
                                            onInteract = onInteract,
                                            onCollapse = onCollapse,
                                        )
                                    } else {
                                        Text(
                                            text = stringResource(item.featureId.titleRes),
                                            color = cardColors.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (availableQuickActions.isNotEmpty()) {
            val dockStyle = settings.expandedIslandStyle
            val dockColors = resolveEventColors(null, settings, dockStyle)
            val dockShape = RoundedCornerShape(24.dp)
            val dockIndex = (events.size + 1).coerceAtMost(3)
            val (dockElev, dockAmbient, dockSpot) = shadowForStyle(
                style = dockStyle,
                colors = dockColors,
                isOpen = true,
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(closeOnSwipeUpModifier)
                    .deckCascadeItem(progress = { deckProgress.value }, index = dockIndex)
                    .shadow(
                        elevation = (dockElev - 2.dp).coerceAtLeast(0.dp),
                        shape = dockShape,
                        ambientColor = dockAmbient,
                        spotColor = dockSpot,
                    ),
                shape = dockShape,
                color = dockColors.background,
                border = surfaceBorderFor(
                    style = dockStyle,
                    colors = dockColors,
                    isOpen = true,
                    hasProgressRing = false,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .islandSurfaceFinish(
                            style = dockStyle,
                            colors = dockColors,
                            isOpen = true,
                        )
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.quick_actions_heading),
                        color = dockColors.onSurfaceMuted,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        availableQuickActions.forEach { action ->
                            val bg = if (action.isActive) dockColors.accent else dockColors.chipBackground
                            val fg = if (action.isActive) dockColors.onAccent else dockColors.onSurface
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(bg)
                                    .clickable {
                                        onInteract()
                                        action.onClick()
                                    }
                                    .padding(vertical = 9.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = action.icon,
                                    contentDescription = action.label,
                                    tint = fg,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = action.label,
                                    color = fg,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(closeOnSwipeUpModifier)
                .deckCascadeItem(
                    progress = { deckProgress.value },
                    index = (events.size + if (availableQuickActions.isNotEmpty()) 2 else 1).coerceAtMost(4),
                )
                .clickable { animateCloseThenCollapse() }
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.45f)),
            )
        }
    }
}

/**
 * Builds a closed curved bracket `(` / `)` shape that follows the collapsed pill's rounded side contour
 * with uniform thickness and semicircular caps, so any [Surface] background, border, and finish
 * renders identically to the active island style.
 */
internal fun buildCurvedSidePeekPath(
    widthPx: Float,
    heightPx: Float,
    thicknessPx: Float,
    topCurveFactor: Float,
    bottomCurveFactor: Float,
    isLeft: Boolean,
): Path {
    val capR = (thicknessPx * 0.5f).coerceAtLeast(1f)
    val verticalPad = (heightPx * 0.14f).coerceAtLeast(capR)
    val yTop = (verticalPad + capR).coerceAtMost(heightPx * 0.45f)
    val yBot = (heightPx - verticalPad - capR).coerceAtLeast(heightPx * 0.55f)
    val yMid = (yTop + yBot) * 0.5f

    val xOuter = (widthPx - capR - 0.6f).coerceAtLeast(capR)
    val maxBend = (xOuter - capR - 0.6f).coerceAtLeast(0f)
    val xTop = xOuter - maxBend * topCurveFactor.coerceIn(0f, 1f)
    val xBot = xOuter - maxBend * bottomCurveFactor.coerceIn(0f, 1f)

    // Sample smooth quadratic Bezier centerline with a strictly vertical tangent at yMid
    // so the outer contour stays cleanly convex and never overshoots widthPx.
    val segments = 12
    val centerX = FloatArray(segments + 1)
    val centerY = FloatArray(segments + 1)
    for (i in 0..segments) {
        val u = i.toFloat() / segments.toFloat()
        if (u <= 0.5f) {
            val t = u * 2f
            val inv = 1f - t
            val cy = yTop + (yMid - yTop) * 0.42f
            centerX[i] = inv * inv * xTop + 2f * inv * t * xOuter + t * t * xOuter
            centerY[i] = inv * inv * yTop + 2f * inv * t * cy + t * t * yMid
        } else {
            val t = (u - 0.5f) * 2f
            val inv = 1f - t
            val cy = yMid + (yBot - yMid) * 0.58f
            centerX[i] = inv * inv * xOuter + 2f * inv * t * xOuter + t * t * xBot
            centerY[i] = inv * inv * yMid + 2f * inv * t * cy + t * t * yBot
        }
    }

    val outerX = FloatArray(segments + 1)
    val outerY = FloatArray(segments + 1)
    val innerX = FloatArray(segments + 1)
    val innerY = FloatArray(segments + 1)

    for (i in 0..segments) {
        val prev = (i - 1).coerceAtLeast(0)
        val next = (i + 1).coerceAtMost(segments)
        var tx = centerX[next] - centerX[prev]
        var ty = centerY[next] - centerY[prev]
        val len = kotlin.math.hypot(tx, ty).coerceAtLeast(0.001f)
        tx /= len
        ty /= len
        // For downward tangent (ty > 0), right-hand outward normal is (ty, -tx)
        val nx = ty
        val ny = -tx
        outerX[i] = centerX[i] + nx * capR
        outerY[i] = centerY[i] + ny * capR
        innerX[i] = centerX[i] - nx * capR
        innerY[i] = centerY[i] - ny * capR
    }

    fun mapX(x: Float): Float = if (isLeft) widthPx - x else x

    // End-cap semicircle control handle factor for a circular 180-degree arc
    val k = 1.3333334f * capR
    return Path().apply {
        moveTo(mapX(outerX[0]), outerY[0])
        for (i in 1..segments) {
            lineTo(mapX(outerX[i]), outerY[i])
        }
        // Bottom rounded cap (from outer end to inner end following bottom tangent)
        var btx = centerX[segments] - centerX[segments - 1]
        var bty = centerY[segments] - centerY[segments - 1]
        val blen = kotlin.math.hypot(btx, bty).coerceAtLeast(0.001f)
        btx /= blen
        bty /= blen
        cubicTo(
            mapX(outerX[segments] + btx * k),
            outerY[segments] + bty * k,
            mapX(innerX[segments] + btx * k),
            innerY[segments] + bty * k,
            mapX(innerX[segments]),
            innerY[segments],
        )
        for (i in segments - 1 downTo 0) {
            lineTo(mapX(innerX[i]), innerY[i])
        }
        // Top rounded cap (from inner start back to outer start opposing top tangent)
        var ttx = centerX[0] - centerX[1]
        var tty = centerY[0] - centerY[1]
        val tlen = kotlin.math.hypot(ttx, tty).coerceAtLeast(0.001f)
        ttx /= tlen
        tty /= tlen
        cubicTo(
            mapX(innerX[0] + ttx * k),
            innerY[0] + tty * k,
            mapX(outerX[0] + ttx * k),
            outerY[0] + tty * k,
            mapX(outerX[0]),
            outerY[0],
        )
        close()
    }
}

private class CurvedSidePeekShape(
    private val thicknessDp: Dp,
    private val topCurveFactor: Float,
    private val bottomCurveFactor: Float,
    private val isLeft: Boolean,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val thicknessPx = with(density) { thicknessDp.toPx() }
        return Outline.Generic(
            buildCurvedSidePeekPath(
                widthPx = size.width,
                heightPx = size.height,
                thicknessPx = thicknessPx,
                topCurveFactor = topCurveFactor,
                bottomCurveFactor = bottomCurveFactor,
                isLeft = isLeft,
            ),
        )
    }
}

@Composable
private fun CollapsedSidePeekWing(
    style: IslandStyle,
    colors: IslandColors,
    corners: IslandCornerRadii,
    pillHeightDp: Float,
    isLeft: Boolean,
    onClick: () -> Unit,
) {
    val maxCorner = (pillHeightDp * 0.5f).coerceAtLeast(4f)
    val topCurve = ((if (isLeft) corners.topStart else corners.topEnd) / maxCorner).coerceIn(0f, 1f)
    val bottomCurve = ((if (isLeft) corners.bottomStart else corners.bottomEnd) / maxCorner).coerceIn(0f, 1f)
    val wingShape = remember(topCurve, bottomCurve, isLeft) {
        CurvedSidePeekShape(
            thicknessDp = 4.6.dp,
            topCurveFactor = topCurve,
            bottomCurveFactor = bottomCurve,
            isLeft = isLeft,
        )
    }
    val (elev, ambient, spot) = shadowForStyle(style = style, colors = colors, isOpen = false)
    val border = if (style == IslandStyle.PURE_BORDERLESS) {
        // Subtle hairline accent outline so side peeks stay visible on borderless dark pills
        BorderStroke(
            width = 0.75.dp,
            color = colors.accentOnSurface.copy(alpha = 0.45f),
        )
    } else {
        surfaceBorderFor(style = style, colors = colors, isOpen = false, hasProgressRing = false)
    }
    Surface(
        modifier = Modifier
            .width(10.dp)
            .height(pillHeightDp.dp)
            .shadow(
                elevation = (elev * 0.7f),
                shape = wingShape,
                ambientColor = ambient,
                spotColor = spot,
            )
            .clickable(onClick = onClick),
        shape = wingShape,
        color = colors.background,
        border = border,
    ) {
        Box(
            modifier = Modifier.islandSurfaceFinish(
                style = style,
                colors = colors,
                isOpen = false,
            ),
        )
    }
}

@Composable
private fun CollapsedIslandContent(
    primaryEvent: IslandEvent?,
    switchDirection: Int,
    reduceMotion: Boolean,
    settings: IslandSettings,
    registry: FeatureRegistry,
) {
    val colors = LocalIslandColors.current
    val height = settings.collapsedHeightDp.dp
    val targetWidth = settings.collapsedWidthDp.coerceIn(84f, 300f).dp

    AnimatedContent(
        targetState = primaryEvent,
        contentKey = { it?.id },
        transitionSpec = {
            if (reduceMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                val dir = switchDirection
                val slideSpec = spring<IntOffset>(
                    stiffness = Spring.StiffnessMediumLow,
                    dampingRatio = 0.88f,
                )
                (slideInHorizontally(animationSpec = slideSpec) { w -> (w * 0.55f * dir).roundToInt() } +
                    fadeIn(animationSpec = tween(durationMillis = 200)) +
                    scaleIn(initialScale = 0.93f, animationSpec = tween(durationMillis = 220))) togetherWith
                    (slideOutHorizontally(animationSpec = slideSpec) { w -> (-w * 0.55f * dir).roundToInt() } +
                        fadeOut(animationSpec = tween(durationMillis = 150)) +
                        scaleOut(targetScale = 0.93f, animationSpec = tween(durationMillis = 160))) using
                    SizeTransform(clip = true)
            }
        },
        modifier = Modifier
            .width(targetWidth)
            .height(height)
            .clipToBounds(),
        label = "collapsedIslandSwitch",
    ) { event ->
        if (event == null) {
            // Completely clean idle pill — no dot/bar indicator when no apps are active
            Box(
                modifier = Modifier
                    .width(targetWidth)
                    .height(height),
            )
        } else {
            val renderer = registry.rendererFor(event.featureId)
            val showCenterText = event.featureId == FeatureId.MEDIA && settings.showMediaTitleInCollapsed

            Row(
                modifier = Modifier
                    .width(targetWidth)
                    .height(height)
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (showCenterText) {
                    Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                } else {
                    Arrangement.SpaceBetween
                },
            ) {
                Box(
                    modifier = Modifier.weight(1f, fill = false),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (renderer != null) {
                        renderer.CompactLeading(event = event, settings = settings)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = colors.accentOnSurface,
                            modifier = Modifier.size(settings.iconSizeDp.dp),
                        )
                    }
                }

                if (!showCenterText) {
                    // Keep the center area strictly empty so punch-hole / teardrop cameras
                    // never overlap the leading icon or trailing metric/waveform.
                    Spacer(modifier = Modifier.weight(1f))
                }

                Box(contentAlignment = Alignment.CenterEnd) {
                    if (renderer != null) {
                        renderer.CompactTrailing(event = event, settings = settings)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedIslandShell(
    event: IslandEvent,
    uiState: IslandUiState,
    switchDirection: Int,
    reduceMotion: Boolean,
    settings: IslandSettings,
    registry: FeatureRegistry,
    onInteract: () -> Unit,
    onCollapse: () -> Unit,
    onDismissEvent: (String) -> Unit,
    onSelectEvent: (String) -> Unit,
) {
    val colors = LocalIslandColors.current

    Column(
        modifier = Modifier
            .width(342.dp)
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            AnimatedContent(
                targetState = event,
                contentKey = { it.id },
                transitionSpec = {
                    if (reduceMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        val dir = switchDirection
                        val slideSpec = spring<IntOffset>(
                            stiffness = Spring.StiffnessMediumLow,
                            dampingRatio = 0.88f,
                        )
                        (slideInHorizontally(animationSpec = slideSpec) { w -> (w * 0.4f * dir).roundToInt() } +
                            fadeIn(animationSpec = tween(durationMillis = 190))) togetherWith
                            (slideOutHorizontally(animationSpec = slideSpec) { w -> (-w * 0.4f * dir).roundToInt() } +
                                fadeOut(animationSpec = tween(durationMillis = 130))) using
                            SizeTransform(clip = false)
                    }
                },
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clipToBounds(),
                label = "expandedHeaderSwitch",
            ) { targetEvent ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.accentOnSurface),
                    )
                    Text(
                        text = stringResource(targetEvent.featureId.titleRes).uppercase(),
                        color = colors.onSurfaceMuted,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (uiState.activeEvents.size > 1) {
                    SwipeDotsIndicator(
                        events = uiState.activeEvents,
                        selectedId = event.id,
                        accentColor = colors.accentOnSurface,
                        inactiveColor = colors.onSurfaceSubtle,
                        compact = false,
                        onSelectEvent = { id ->
                            onInteract()
                            onSelectEvent(id)
                        },
                    )
                }

                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(colors.chipBackground)
                        .clickable { onDismissEvent(event.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.island_remove_this),
                        tint = colors.onSurface,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        AnimatedContent(
            targetState = event,
            contentKey = { it.id },
            contentAlignment = Alignment.Center,
            transitionSpec = {
                if (reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val dir = switchDirection
                    val slideSpec = spring<IntOffset>(
                        stiffness = Spring.StiffnessMediumLow,
                        dampingRatio = 0.88f,
                    )
                    (slideInHorizontally(animationSpec = slideSpec) { w -> (w * 0.36f * dir).roundToInt() } +
                        fadeIn(animationSpec = tween(durationMillis = 210)) +
                        scaleIn(initialScale = 0.96f, animationSpec = tween(durationMillis = 210))) togetherWith
                        (slideOutHorizontally(animationSpec = slideSpec) { w -> (-w * 0.36f * dir).roundToInt() } +
                            fadeOut(animationSpec = tween(durationMillis = 140)) +
                            scaleOut(targetScale = 0.96f, animationSpec = tween(durationMillis = 150))) using
                        // Avoid animating WindowManager WRAP_CONTENT height per frame (prevents bottom-edge jitter)
                        SizeTransform(
                            clip = true,
                            sizeAnimationSpec = { _, _ -> snap() },
                        )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 144.dp)
                .clipToBounds(),
            label = "expandedBodySwitch",
        ) { targetEvent ->
            val renderer = registry.rendererFor(targetEvent.featureId)
            if (renderer != null) {
                renderer.ExpandedContent(
                    event = targetEvent,
                    settings = settings,
                    onInteract = onInteract,
                    onCollapse = onCollapse,
                )
            } else {
                Text(
                    text = stringResource(targetEvent.featureId.titleRes),
                    color = colors.onSurface,
                )
            }
        }
    }
}

@Composable
private fun SwipeDotsIndicator(
    events: List<IslandEvent>,
    selectedId: String,
    accentColor: Color,
    inactiveColor: Color,
    compact: Boolean,
    onSelectEvent: ((String) -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp),
    ) {
        events.take(5).forEach { item ->
            val selected = item.id == selectedId
            Box(
                modifier = Modifier
                    .height(if (compact) 4.dp else 4.5.dp)
                    .width(
                        if (selected) {
                            if (compact) 9.dp else 14.dp
                        } else {
                            if (compact) 4.dp else 5.dp
                        },
                    )
                    .clip(CircleShape)
                    .background(if (selected) accentColor else inactiveColor)
                    .then(
                        if (onSelectEvent != null) {
                            Modifier.clickable { onSelectEvent(item.id) }
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

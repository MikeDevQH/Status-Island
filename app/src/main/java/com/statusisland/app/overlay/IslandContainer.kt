package com.statusisland.app.overlay

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    val finalAlpha = if (settings.islandStyle == IslandStyle.LIQUID_GLASS) {
        (settings.transparency * 0.84f).coerceIn(0.42f, 0.90f)
    } else {
        settings.transparency
    }

    return buildIslandColors(
        background = tintedBg.copy(alpha = finalAlpha),
        accent = effectiveAccent,
    )
}

private fun surfaceBorderFor(
    style: IslandStyle,
    colors: IslandColors,
    isOpen: Boolean,
    hasProgressRing: Boolean,
): BorderStroke = when {
    hasProgressRing -> BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.08f))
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
    style == IslandStyle.AURORA_HALO -> BorderStroke(
        width = 1.15.dp,
        brush = Brush.linearGradient(
            colors = listOf(
                colors.accentOnSurface.copy(alpha = if (isOpen) 0.82f else 0.56f),
                colors.accent.copy(alpha = if (isOpen) 0.34f else 0.22f),
                colors.borderColor,
            ),
        ),
    )
    style == IslandStyle.FROST_CAPSULE -> BorderStroke(
        width = 0.9.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                colors.onSurface.copy(alpha = 0.26f),
                colors.onSurface.copy(alpha = 0.07f),
            ),
        ),
    )
    else -> BorderStroke(0.75.dp, colors.borderColor)
}

private fun Modifier.liquidGlassSheen(
    enabled: Boolean,
    colors: IslandColors,
): Modifier = if (!enabled) {
    this
} else {
    this.background(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (colors.isLightSurface) 0.26f else 0.12f),
                Color.Transparent,
                colors.accentOnSurface.copy(alpha = if (colors.isLightSurface) 0.05f else 0.06f),
            ),
        ),
    )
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
    var isDismissing by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.isHiddenByUser) {
        if (!uiState.isHiddenByUser && !isDismissing) {
            dismissOffsetY.snapTo(0f)
            dismissAlpha.snapTo(1f)
            dragPullY.snapTo(0f)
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
        settings.islandStyle,
    ) {
        resolveEventColors(primaryEvent, settings)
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

    val borderStroke = if (isStacked) {
        null
    } else {
        surfaceBorderFor(
            style = settings.islandStyle,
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
        modifier = modifier.graphicsLayer {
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
                Surface(
                    modifier = Modifier
                        .then(
                            if (isExpanded) {
                                Modifier.islandExpansionTransform(
                                    progress = { expandProgress.value },
                                    settings = settings,
                                    isCard = true,
                                )
                            } else {
                                Modifier.graphicsLayer {
                                    scaleX = pressScale.value
                                    scaleY = pressScale.value
                                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                                }
                            },
                        )
                        .shadow(
                            elevation = if (isExpanded) 16.dp else 5.dp,
                            shape = shape,
                            ambientColor = islandColors.accent.copy(alpha = 0.24f),
                            spotColor = islandColors.accent.copy(alpha = 0.30f),
                        )
                        .then(
                            if (collapsedProgress != null) {
                                Modifier.progressPillBorder(
                                    progress = collapsedProgress,
                                    corners = currentCorners,
                                    color = ringColor,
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
                        .pointerInput(
                            uiState.activeEvents.size,
                            isExpanded,
                            settings.swipeDownQuickAccessEnabled,
                            settings.swipeUpToHideEnabled,
                            settings.swipeSidesToSwitchEnabled,
                        ) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var totalDx = 0f
                                var totalDy = 0f
                                var lastX = down.position.x
                                var lastY = down.position.y
                                var triggered = false
                                val slop = viewConfiguration.touchSlop * 1.3f

                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed || change.isConsumed) break

                                    val dx = change.position.x - lastX
                                    val dy = change.position.y - lastY
                                    lastX = change.position.x
                                    lastY = change.position.y
                                    totalDx += dx
                                    totalDy += dy

                                    if (!triggered) {
                                        val absX = abs(totalDx)
                                        val absY = abs(totalDy)
                                        // Tactile rubber-band vertical drag feedback while pulling collapsed pill
                                        if (!isExpanded && !reduceMotion && absY > absX) {
                                            val maxPullDown = with(density) { 18.dp.toPx() }
                                            val maxPullUp = with(density) { -14.dp.toPx() }
                                            val canDown = settings.swipeDownQuickAccessEnabled || uiState.activeEvents.isNotEmpty()
                                            val canUp = settings.swipeUpToHideEnabled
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
                                                (settings.swipeDownQuickAccessEnabled || uiState.activeEvents.isNotEmpty())
                                            ) {
                                                // Swipe DOWN on collapsed pill -> unfold quick access / stacked deck
                                                triggered = true
                                                change.consume()
                                                scope.launch { dragPullY.snapTo(0f) }
                                                onOpenStack()
                                            } else if (!isExpanded && totalDy < 0f && settings.swipeUpToHideEnabled) {
                                                // Swipe UP on collapsed pill -> slide up & hide all pills completely
                                                triggered = true
                                                change.consume()
                                                triggerSwipeUpHide()
                                            } else if (isExpanded && totalDy < 0f) {
                                                // Swipe UP on expanded card -> collapse back to pill
                                                triggered = true
                                                change.consume()
                                                onCollapse()
                                            }
                                        } else if (
                                            settings.swipeSidesToSwitchEnabled &&
                                            uiState.activeEvents.size > 1 &&
                                            absX > slop &&
                                            absX > absY * 1.2f
                                        ) {
                                            // Swipe LEFT / RIGHT -> switch between active islands / apps
                                            triggered = true
                                            change.consume()
                                            if (totalDx > 0f) onPreviousEvent() else onNextEvent()
                                        }
                                    }
                                }
                                if (!triggered && dragPullY.value != 0f) {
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
                            }
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                if (uiState.hasActiveEvent) {
                                    onToggleExpand()
                                }
                            },
                        ),
                    shape = shape,
                    color = islandColors.background,
                    border = borderStroke,
                ) {
                    Box(
                        modifier = Modifier
                            .liquidGlassSheen(
                                enabled = settings.islandStyle == IslandStyle.LIQUID_GLASS,
                                colors = islandColors,
                            ),
                    ) {
                        if (!isExpanded || primaryEvent == null) {
                            CollapsedIslandContent(
                                primaryEvent = primaryEvent,
                                activeEvents = uiState.activeEvents,
                                settings = settings,
                                registry = registry,
                            )
                        } else {
                            ExpandedIslandShell(
                                event = primaryEvent,
                                uiState = uiState,
                                settings = settings,
                                registry = registry,
                                onInteract = onInteract,
                                onCollapse = onCollapse,
                                onDismissEvent = onDismissEvent,
                                onSelectEvent = onSelectEvent,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.progressPillBorder(
    progress: Float,
    corners: IslandCornerRadii,
    color: Color,
): Modifier = drawWithContent {
    drawContent()
    val strokePx = 2.dp.toPx()
    val inset = strokePx * 0.5f
    val rectW = size.width - strokePx
    val rectH = size.height - strokePx
    if (rectW <= 0f || rectH <= 0f) return@drawWithContent
    val maxR = minOf(rectW, rectH) * 0.5f
    fun cap(dpVal: Float) = CornerRadius(dpVal.dp.toPx().coerceIn(0f, maxR), dpVal.dp.toPx().coerceIn(0f, maxR))

    val fullPath = Path().apply {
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

    LaunchedEffect(targetVisible, reduceMotion) {
        if (targetVisible) {
            isClosing = false
            if (reduceMotion) {
                deckProgress.snapTo(1f)
            } else {
                deckProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = enterSpecFor(settings),
                )
            }
        } else {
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
            onCloseAnimationFinished?.invoke()
        }
    }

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

    val closeOnSwipeUpModifier = Modifier.pointerInput(reduceMotion) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var dy = 0f
            var lastY = down.position.y
            var triggered = false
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
                    animateCloseThenCollapse()
                }
            }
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
                val badgeText = if (cardsScrollState.canScrollForward || cardsScrollState.canScrollBackward) {
                    "${events.size} activas · desliza"
                } else {
                    "${events.size} activas"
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
                    contentDescription = "Quitar isla",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        // Only active expanded cards scroll when they exceed available height;
        // Quick Access Dock below stays pinned and 100% visible at all times.
        if (events.isNotEmpty()) {
            val fadeEdges = cardsScrollState.canScrollForward || cardsScrollState.canScrollBackward
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .then(
                        if (fadeEdges) {
                            Modifier
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    drawContent()
                                    val fadePx = 22.dp.toPx()
                                    if (cardsScrollState.canScrollBackward) {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Transparent, Color.Black),
                                                startY = 0f,
                                                endY = fadePx,
                                            ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                    if (cardsScrollState.canScrollForward) {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Black, Color.Transparent),
                                                startY = (size.height - fadePx).coerceAtLeast(0f),
                                                endY = size.height,
                                            ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                }
                        } else {
                            Modifier
                        },
                    )
                    .verticalScroll(cardsScrollState)
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                events.forEachIndexed { idx, item ->
                    val cardColors = resolveEventColors(item, settings)
                    val cardShape = RoundedCornerShape(26.dp)
                    CompositionLocalProvider(LocalIslandColors provides cardColors) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .deckCascadeItem(
                                    progress = { deckProgress.value },
                                    index = (idx + 1).coerceAtMost(3),
                                )
                                .shadow(
                                    elevation = 12.dp,
                                    shape = cardShape,
                                    ambientColor = cardColors.accent.copy(alpha = 0.22f),
                                    spotColor = cardColors.accent.copy(alpha = 0.28f),
                                )
                                .clickable { onSelectAndExpand(item.id) },
                            shape = cardShape,
                            color = cardColors.background,
                            border = surfaceBorderFor(
                                style = settings.islandStyle,
                                colors = cardColors,
                                isOpen = true,
                                hasProgressRing = false,
                            ),
                        ) {
                            Box(
                                modifier = Modifier
                                    .liquidGlassSheen(
                                        enabled = settings.islandStyle == IslandStyle.LIQUID_GLASS,
                                        colors = cardColors,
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
                                                text = item.featureId.title.uppercase(),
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
                                                contentDescription = "Quitar ${item.featureId.title}",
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
                                            text = item.featureId.title,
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
            val dockColors = LocalIslandColors.current
            val dockShape = RoundedCornerShape(24.dp)
            val dockIndex = (events.size + 1).coerceAtMost(3)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(closeOnSwipeUpModifier)
                    .deckCascadeItem(progress = { deckProgress.value }, index = dockIndex)
                    .shadow(
                        elevation = 10.dp,
                        shape = dockShape,
                        ambientColor = dockColors.accent.copy(alpha = 0.18f),
                        spotColor = dockColors.accent.copy(alpha = 0.22f),
                    ),
                shape = dockShape,
                color = dockColors.background,
                border = surfaceBorderFor(
                    style = settings.islandStyle,
                    colors = dockColors,
                    isOpen = true,
                    hasProgressRing = false,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .liquidGlassSheen(
                            enabled = settings.islandStyle == IslandStyle.LIQUID_GLASS,
                            colors = dockColors,
                        )
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "ACCESOS RÁPIDOS",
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

@Composable
private fun CollapsedIslandContent(
    primaryEvent: IslandEvent?,
    activeEvents: List<IslandEvent>,
    settings: IslandSettings,
    registry: FeatureRegistry,
) {
    val colors = LocalIslandColors.current
    val height = settings.collapsedHeightDp.dp
    val event = primaryEvent
    run {
        if (event == null) {
            // Completely clean idle pill — no dot/bar indicator when no apps are active
            Box(
                modifier = Modifier
                    .width(settings.collapsedWidthDp.coerceIn(84f, 300f).dp)
                    .height(height),
            )
        } else {
            val renderer = registry.rendererFor(event.featureId)
            val isMediaWithTitle = event.featureId == FeatureId.MEDIA && settings.showMediaTitleInCollapsed
            val targetWidth = settings.collapsedWidthDp.coerceIn(84f, 300f).dp

            Row(
                modifier = Modifier
                    .width(targetWidth)
                    .height(height)
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isMediaWithTitle) {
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

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (renderer != null) {
                        renderer.CompactTrailing(event = event, settings = settings)
                    }
                    if (activeEvents.size > 1) {
                        SwipeDotsIndicator(
                            events = activeEvents,
                            selectedId = event.id,
                            accentColor = colors.accentOnSurface,
                            inactiveColor = colors.onSurfaceSubtle,
                            compact = true,
                        )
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
                    text = event.featureId.title.uppercase(),
                    color = colors.onSurfaceMuted,
                    fontSize = 10.sp,
                    letterSpacing = 0.6.sp,
                    fontWeight = FontWeight.SemiBold,
                )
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
                        contentDescription = "Quitar esta isla",
                        tint = colors.onSurface,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val renderer = registry.rendererFor(event.featureId)
        if (renderer != null) {
            renderer.ExpandedContent(
                event = event,
                settings = settings,
                onInteract = onInteract,
                onCollapse = onCollapse,
            )
        } else {
            Text(
                text = event.featureId.title,
                color = colors.onSurface,
            )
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

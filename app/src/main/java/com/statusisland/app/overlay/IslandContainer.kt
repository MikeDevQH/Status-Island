package com.statusisland.app.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.statusisland.app.core.model.DynamicColorMode
import com.statusisland.app.core.model.ExpansionStyle
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.model.IslandStyle
import com.statusisland.app.core.ui.theme.IslandColors
import com.statusisland.app.core.ui.theme.LocalIslandColors
import com.statusisland.app.core.ui.theme.buildIslandColors
import com.statusisland.app.events.IslandUiState
import com.statusisland.app.features.battery.BatteryPayload
import com.statusisland.app.features.media.MediaPayload
import com.statusisland.app.features.notifications.NotificationPayload
import com.statusisland.app.island.FeatureRegistry
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandPresentation
import kotlin.math.abs
import kotlin.math.roundToInt

private val SoftDecelEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private val CleanCloseEasing = CubicBezierEasing(0.32f, 0.0f, 0.24f, 1.0f)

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

@Composable
fun StatusIslandContainer(
    uiState: IslandUiState,
    settings: IslandSettings,
    registry: FeatureRegistry,
    onToggleExpand: () -> Unit,
    onOpenStack: () -> Unit,
    onCollapse: () -> Unit,
    onHideIsland: () -> Unit,
    onInteract: () -> Unit,
    onNextEvent: () -> Unit,
    onPreviousEvent: () -> Unit,
    onSelectEvent: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val presentation = uiState.presentation
    val primaryEvent = uiState.primaryEvent
    val effectivePresentation = if (primaryEvent == null) IslandPresentation.COLLAPSED else presentation
    val isExpanded = effectivePresentation == IslandPresentation.EXPANDED
    val isStacked = effectivePresentation == IslandPresentation.STACKED
    val isOpen = effectivePresentation != IslandPresentation.COLLAPSED

    val durationScale = settings.durationScale()
    val haptics = LocalHapticFeedback.current

    fun triggerHaptic() {
        if (settings.hapticFeedbackEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // Single unified float morph progress (0f = collapsed pill, 1f = expanded card)
    // Pure tween with zero overshoot eliminates every rebound/double-move bug on collapse!
    val targetProgress = if (isExpanded) 1f else 0f
    val animDurationMs = if (isExpanded) {
        when (settings.expansionStyle) {
            ExpansionStyle.FLUID_MORPH -> (250 * durationScale).roundToInt().coerceIn(130, 420)
            ExpansionStyle.ELASTIC_APPLE -> (290 * durationScale).roundToInt().coerceIn(150, 460)
            ExpansionStyle.INSTANT_SILK -> (150 * durationScale).roundToInt().coerceIn(85, 250)
        }
    } else {
        when (settings.expansionStyle) {
            ExpansionStyle.FLUID_MORPH -> (200 * durationScale).roundToInt().coerceIn(110, 320)
            ExpansionStyle.ELASTIC_APPLE -> (210 * durationScale).roundToInt().coerceIn(120, 340)
            ExpansionStyle.INSTANT_SILK -> (125 * durationScale).roundToInt().coerceIn(75, 210)
        }
    }
    val animEasing = if (isExpanded) {
        when (settings.expansionStyle) {
            ExpansionStyle.FLUID_MORPH -> FastOutSlowInEasing
            ExpansionStyle.ELASTIC_APPLE -> SoftDecelEasing
            ExpansionStyle.INSTANT_SILK -> FastOutSlowInEasing
        }
    } else {
        CleanCloseEasing
    }

    val morphProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = animDurationMs, easing = animEasing),
        label = "singlePassIslandMorph",
    )

    val collapsedCorner = settings.cornerRadiusDp.dp
    val expandedCorner = (settings.cornerRadiusDp + 6f).coerceIn(22f, 32f).dp
    val currentCorner = lerp(collapsedCorner, expandedCorner, morphProgress)
    val shape = RoundedCornerShape(currentCorner)

    // Key remember on media cover/app accents AND title so cover color updates live on EVERY song!
    val mediaPayload = primaryEvent?.payload as? MediaPayload
    val notifPayload = primaryEvent?.payload as? NotificationPayload
    val batteryPayload = primaryEvent?.payload as? BatteryPayload
    val islandColors = remember(
        primaryEvent?.id,
        primaryEvent?.featureId,
        mediaPayload?.artworkAccentArgb,
        mediaPayload?.appAccentArgb,
        mediaPayload?.title,
        notifPayload?.appAccentArgb,
        batteryPayload?.isCharging,
        batteryPayload?.percentage,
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
        morphProgress < 0.15f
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

    Box(
        modifier = modifier,
        contentAlignment = Alignment.TopCenter,
    ) {
        CompositionLocalProvider(LocalIslandColors provides islandColors) {
            if (isStacked) {
                StackedDeckContainer(
                    events = uiState.activeEvents,
                    settings = settings,
                    registry = registry,
                    onInteract = onInteract,
                    onCollapse = {
                        triggerHaptic()
                        onCollapse()
                    },
                    onHideIsland = {
                        triggerHaptic()
                        onHideIsland()
                    },
                    onSelectAndExpand = { id ->
                        triggerHaptic()
                        onSelectEvent(id)
                    },
                )
            } else {
                Surface(
                    modifier = Modifier
                        .shadow(
                            elevation = (5f + 11f * morphProgress).dp,
                            shape = shape,
                            ambientColor = islandColors.accent.copy(alpha = 0.24f),
                            spotColor = islandColors.accent.copy(alpha = 0.30f),
                        )
                        .then(
                            if (collapsedProgress != null) {
                                Modifier.progressPillBorder(
                                    progress = collapsedProgress,
                                    cornerRadius = currentCorner,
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
                        .pointerInput(uiState.activeEvents.size, isExpanded, settings.hapticFeedbackEnabled) {
                            if (!uiState.hasActiveEvent) return@pointerInput
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var totalDx = 0f
                                var totalDy = 0f
                                var lastX = down.position.x
                                var lastY = down.position.y
                                var triggered = false
                                val slop = viewConfiguration.touchSlop * 1.4f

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
                                        if (absY > slop && absY > absX * 1.25f) {
                                            if (!isExpanded && totalDy > 0f) {
                                                triggered = true
                                                change.consume()
                                                triggerHaptic()
                                                onOpenStack()
                                            } else if (isExpanded && totalDy < 0f) {
                                                triggered = true
                                                change.consume()
                                                triggerHaptic()
                                                onCollapse()
                                            }
                                        } else if (
                                            uiState.activeEvents.size > 1 &&
                                            absX > slop &&
                                            absX > absY * 1.25f
                                        ) {
                                            triggered = true
                                            change.consume()
                                            triggerHaptic()
                                            if (totalDx > 0f) onPreviousEvent() else onNextEvent()
                                        }
                                    }
                                }
                            }
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                if (uiState.hasActiveEvent) {
                                    triggerHaptic()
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
                        if (primaryEvent == null) {
                            CollapsedIslandContent(
                                primaryEvent = null,
                                activeEvents = uiState.activeEvents,
                                settings = settings,
                                registry = registry,
                            )
                        } else {
                            // Pure single-pass Layout morph: smoothly interpolates width & height
                            // directly from morphProgress (0f..1f) with zero double-layout or overshoot!
                            val collapsedAlpha = (1f - morphProgress / 0.30f).coerceIn(0f, 1f)
                            val expandedAlpha = ((morphProgress - 0.24f) / 0.76f).coerceIn(0f, 1f)

                            Layout(
                                content = {
                                    Box(
                                        modifier = Modifier.graphicsLayer { alpha = collapsedAlpha },
                                    ) {
                                        CollapsedIslandContent(
                                            primaryEvent = primaryEvent,
                                            activeEvents = uiState.activeEvents,
                                            settings = settings,
                                            registry = registry,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier.graphicsLayer {
                                            alpha = expandedAlpha
                                            translationY = (1f - morphProgress) * -6.dp.toPx()
                                        },
                                    ) {
                                        ExpandedIslandShell(
                                            event = primaryEvent,
                                            uiState = uiState,
                                            settings = settings,
                                            registry = registry,
                                            onInteract = onInteract,
                                            onCollapse = onCollapse,
                                            onHideIsland = {
                                                triggerHaptic()
                                                onHideIsland()
                                            },
                                            onSelectEvent = { id ->
                                                triggerHaptic()
                                                onSelectEvent(id)
                                            },
                                        )
                                    }
                                },
                            ) { measurables, constraints ->
                                val safeMaxW = if (constraints.hasBoundedWidth && constraints.maxWidth > 0) {
                                    constraints.maxWidth
                                } else {
                                    352.dp.roundToPx()
                                }
                                val loose = Constraints(
                                    minWidth = 0,
                                    maxWidth = safeMaxW,
                                    minHeight = 0,
                                    maxHeight = Constraints.Infinity,
                                )
                                val cPlaceable = measurables[0].measure(loose)
                                val ePlaceable = measurables[1].measure(loose)

                                val w = (cPlaceable.width + (ePlaceable.width - cPlaceable.width) * morphProgress)
                                    .roundToInt()
                                    .coerceAtLeast(1)
                                val h = (cPlaceable.height + (ePlaceable.height - cPlaceable.height) * morphProgress)
                                    .roundToInt()
                                    .coerceAtLeast(1)

                                layout(w, h) {
                                    if (morphProgress < 0.99f) {
                                        cPlaceable.placeRelative(
                                            x = (w - cPlaceable.width) / 2,
                                            y = 0,
                                        )
                                    }
                                    if (morphProgress > 0.01f) {
                                        ePlaceable.placeRelative(
                                            x = (w - ePlaceable.width) / 2,
                                            y = 0,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.progressPillBorder(
    progress: Float,
    cornerRadius: Dp,
    color: Color,
): Modifier = drawWithContent {
    drawContent()
    val strokePx = 2.dp.toPx()
    val inset = strokePx * 0.5f
    val rectW = size.width - strokePx
    val rectH = size.height - strokePx
    val radius = cornerRadius.toPx().coerceAtMost(minOf(rectW, rectH) * 0.5f)
    if (rectW <= 0f || rectH <= 0f) return@drawWithContent

    val fullPath = Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                left = inset,
                top = inset,
                right = inset + rectW,
                bottom = inset + rectH,
                cornerRadius = CornerRadius(radius, radius),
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

@Composable
private fun StackedDeckContainer(
    events: List<IslandEvent>,
    settings: IslandSettings,
    registry: FeatureRegistry,
    onInteract: () -> Unit,
    onCollapse: () -> Unit,
    onHideIsland: () -> Unit,
    onSelectAndExpand: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .width(346.dp)
            .heightIn(max = 520.dp)
            .pointerInput(Unit) {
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
                        if (!triggered && dy < -70f) {
                            triggered = true
                            ch.consume()
                            onCollapse()
                        }
                    }
                }
            }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${events.size} activas",
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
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

        events.forEach { item ->
            val cardColors = resolveEventColors(item, settings)
            val cardShape = RoundedCornerShape(26.dp)
            CompositionLocalProvider(LocalIslandColors provides cardColors) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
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
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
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

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCollapse() }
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
    val switchMs = (110 * settings.durationScale()).roundToInt().coerceIn(60, 180)
    val height = settings.collapsedHeightDp.dp

    AnimatedContent(
        targetState = primaryEvent,
        contentKey = { it?.id ?: "idle" },
        transitionSpec = {
            fadeIn(tween(switchMs)).togetherWith(fadeOut(tween(switchMs)))
        },
        label = "collapsedEventSwitch",
    ) { event ->
        if (event == null) {
            Box(
                modifier = Modifier
                    .width(settings.collapsedWidthDp.dp)
                    .height(height)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.accentOnSurface.copy(alpha = 0.9f)),
                    )
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(colors.onSurface.copy(alpha = 0.16f)),
                    )
                }
            }
        } else {
            val renderer = registry.rendererFor(event.featureId)
            val isMediaWithTitle = event.featureId == FeatureId.MEDIA && settings.showMediaTitleInCollapsed
            val maxW = when {
                isMediaWithTitle && activeEvents.size > 1 -> 262.dp
                isMediaWithTitle -> 244.dp
                activeEvents.size > 1 -> maxOf(settings.collapsedWidthDp + 34f, 152f).coerceAtMost(248f).dp
                else -> settings.collapsedWidthDp.coerceAtLeast(116f).dp
            }
            val minW = if (isMediaWithTitle) 104.dp else settings.collapsedWidthDp.coerceAtMost(132f).dp

            Row(
                modifier = Modifier
                    .widthIn(min = minW, max = maxW)
                    .height(height)
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isMediaWithTitle) {
                    Arrangement.spacedBy(8.dp)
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
    onHideIsland: () -> Unit,
    onSelectEvent: (String) -> Unit,
) {
    val colors = LocalIslandColors.current
    val switchMs = (110 * settings.durationScale()).roundToInt().coerceIn(60, 180)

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
                        .clickable { onHideIsland() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Quitar isla",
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
            transitionSpec = {
                fadeIn(tween(switchMs)).togetherWith(fadeOut(tween(switchMs)))
            },
            label = "expandedFeatureSwitch",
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
                    text = targetEvent.featureId.title,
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

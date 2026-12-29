package com.statusisland.app.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.statusisland.app.R
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.events.IslandUiState
import com.statusisland.app.island.FeatureRegistry
import com.statusisland.app.island.IslandPresentation
import com.statusisland.app.overlay.IslandQuickAction
import com.statusisland.app.overlay.StatusIslandContainer
import kotlin.math.roundToInt

@Composable
fun LiveIslandPreviewCard(
    settings: IslandSettings,
    previewState: IslandUiState,
    registry: FeatureRegistry,
    selectedSample: PreviewSample,
    isExpanded: Boolean,
    isStacked: Boolean,
    onSelectSample: (PreviewSample) -> Unit,
    onNextSample: () -> Unit,
    onPreviousSample: () -> Unit,
    onToggleExpand: () -> Unit,
    onOpenStack: () -> Unit,
    onToggleStacked: () -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val flashlightLabel = stringResource(R.string.quick_action_flashlight)
    val recordLabel = stringResource(R.string.quick_action_record)
    val timerLabel = stringResource(R.string.quick_action_timer)
    val stopwatchLabel = stringResource(R.string.quick_action_stopwatch)
    val volumeLabel = stringResource(R.string.quick_action_volume)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(0.75.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(26.dp))
            .padding(14.dp),
    ) {
        // Subtle simulated phone top bezel with punch-hole camera
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0A0D14),
                            Color(0xFF121826),
                            Color(0xFF0B0E17),
                        ),
                    ),
                )
                .border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                .padding(bottom = 18.dp),
        ) {
            if (settings.dockToTopEdge) {
                // True docked preview: status indicators and island share the top bezel at y = 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "9:41",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "5G  84%",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (settings.dockToTopEdge) {
                    val dockedOpenGap by animateDpAsState(
                        targetValue = if (isExpanded || isStacked) {
                            28.dp + settings.verticalOffsetDp.coerceAtLeast(0f).dp / 2.2f
                        } else {
                            0.dp
                        },
                        animationSpec = tween(durationMillis = settings.effectiveExpandDurationMs),
                        label = "dockedPreviewOpenGap",
                    )
                    Spacer(modifier = Modifier.height(dockedOpenGap))
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "9:41",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color.Black)
                                .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                        )
                        Text(
                            text = "5G  84%",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(modifier = Modifier.height(settings.verticalOffsetDp.coerceAtLeast(0f).dp / 2.2f))
                }

                val previewQuickActions = remember(
                    flashlightLabel,
                    recordLabel,
                    timerLabel,
                    stopwatchLabel,
                    volumeLabel,
                ) {
                    listOf(
                        IslandQuickAction("p_flash", FeatureId.FLASHLIGHT, flashlightLabel, Icons.Rounded.FlashlightOn) {},
                        IslandQuickAction("p_rec", FeatureId.RECORDER, recordLabel, Icons.Rounded.Mic) {},
                        IslandQuickAction("p_timer", FeatureId.TIMER, timerLabel, Icons.Rounded.Schedule) {},
                        IslandQuickAction("p_sw", FeatureId.STOPWATCH, stopwatchLabel, Icons.Rounded.Timer) {},
                        IslandQuickAction("p_vol", FeatureId.VOLUME, volumeLabel, Icons.AutoMirrored.Rounded.VolumeUp) {},
                    )
                }

                // Keep preview open during exit animation so expand AND collapse match real overlay!
                val wantsOpen = isExpanded || isStacked
                var keepOpenRendered by remember { mutableStateOf(wantsOpen) }
                var lastOpenPreviewState by remember { mutableStateOf<IslandUiState?>(null) }

                LaunchedEffect(wantsOpen, previewState) {
                    if (wantsOpen) {
                        lastOpenPreviewState = previewState
                        keepOpenRendered = true
                    }
                }

                val effectivePreviewState = if (!wantsOpen && keepOpenRendered && lastOpenPreviewState != null) {
                    lastOpenPreviewState!!
                } else {
                    previewState
                }

                StatusIslandContainer(
                    uiState = effectivePreviewState,
                    settings = settings,
                    registry = registry,
                    quickActions = previewQuickActions,
                    isOpenTargetVisible = wantsOpen,
                    onCloseAnimationFinished = {
                        keepOpenRendered = false
                        lastOpenPreviewState = null
                    },
                    onToggleExpand = onToggleExpand,
                    onOpenStack = onOpenStack,
                    onCollapse = onCollapse,
                    onDismissEvent = { onCollapse() },
                    onHideIsland = onCollapse,
                    onInteract = {},
                    onNextEvent = onNextSample,
                    onPreviousEvent = onPreviousSample,
                    onSelectEvent = { id ->
                        val target = PreviewSample.entries.firstOrNull {
                            "preview_${it.name.lowercase()}" == id
                        }
                        if (target != null) {
                            onSelectSample(target)
                            if (isStacked) onToggleExpand()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset {
                            IntOffset(
                                x = (settings.horizontalOffsetDp * density * 0.5f).roundToInt(),
                                y = 0,
                            )
                        },
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PreviewSample.entries.forEach { sample ->
                    val active = sample == selectedSample
                    Text(
                        text = stringResource(sample.labelRes),
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (active) onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (active) primary else Color.White.copy(alpha = 0.05f),
                            )
                            .clickable { onSelectSample(sample) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Crisp vertical separator between island event options and Stack / Expand controls
            Box(
                modifier = Modifier
                    .size(width = 1.dp, height = 22.dp)
                    .background(Color.White.copy(alpha = 0.14f)),
            )

            Text(
                text = stringResource(if (isStacked) R.string.preview_stack_close else R.string.preview_stack),
                color = if (isStacked) onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (isStacked) primary else Color.White.copy(alpha = 0.06f),
                    )
                    .clickable(onClick = onToggleStacked)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )

            Text(
                text = stringResource(if (isExpanded) R.string.preview_close else R.string.preview_expand),
                color = primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(primary.copy(alpha = 0.14f))
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 11.dp, vertical = 6.dp),
            )
        }
    }
}

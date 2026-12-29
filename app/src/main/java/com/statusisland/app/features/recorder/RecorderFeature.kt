package com.statusisland.app.features.recorder

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.statusisland.app.R
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.ui.theme.LocalIslandColors
import com.statusisland.app.features.live.LiveNotificationClassifier
import com.statusisland.app.features.live.MirroredLiveCardContent
import com.statusisland.app.features.live.MirroredLiveKind
import com.statusisland.app.features.live.MirroredLivePayload
import com.statusisland.app.features.live.MirroredNotificationAction
import com.statusisland.app.features.live.formatMirroredTime
import com.statusisland.app.features.live.rememberLiveChronometerText
import com.statusisland.app.features.notifications.NotificationBridge
import com.statusisland.app.features.notifications.NotificationBridgeEvent
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandFeatureModule
import com.statusisland.app.island.IslandFeatureRenderer
import com.statusisland.app.island.IslandPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class RecorderFeatureModule(
    private val context: Context,
    private val scope: CoroutineScope,
) : IslandFeatureModule {

    override val featureId: FeatureId = FeatureId.RECORDER

    private val _events = MutableStateFlow<List<IslandEvent>>(emptyList())
    override val events: StateFlow<List<IslandEvent>> = _events.asStateFlow()

    private val _state = MutableStateFlow<MirroredLivePayload?>(null)
    val state: StateFlow<MirroredLivePayload?> = _state.asStateFlow()

    private var job: Job? = null
    private var trackedKey: String? = null
    private var sessionTimestampMs: Long = 0L
    private var pausedDisplayText: String? = null
    private var pausedRawFallback: String? = null
    private var pendingPauseKey: String? = null
    private var pendingPauseElapsedMs: Long? = null
    private var pendingPauseCapturedAtMs: Long = 0L

    override fun start() {
        if (job != null) return
        job = scope.launch {
            NotificationBridge.events.collect { ev ->
                when (ev) {
                    is NotificationBridgeEvent.LivePosted -> {
                        if (ev.payload.kind == MirroredLiveKind.RECORDER) {
                            val now = System.currentTimeMillis()
                            val prev = _state.value
                            if (trackedKey != ev.payload.key) {
                                trackedKey = ev.payload.key
                                sessionTimestampMs = now
                                clearPauseSnapshot()
                            }
                            val resolved = applyPauseSnapshot(prev = prev, incoming = ev.payload, nowMs = now)
                            _state.value = resolved
                            publish(resolved)
                        }
                    }
                    is NotificationBridgeEvent.Removed -> {
                        if (ev.key == trackedKey) {
                            trackedKey = null
                            sessionTimestampMs = 0L
                            clearPauseSnapshot()
                            _state.value = null
                            _events.value = emptyList()
                        }
                    }
                    NotificationBridgeEvent.ListenerConnected -> NotificationBridge.syncActiveNotifications()
                    is NotificationBridgeEvent.Posted -> Unit
                }
            }
        }
        NotificationBridge.syncActiveNotifications()
    }

    override fun stop() {
        job?.cancel()
        job = null
        trackedKey = null
        clearPauseSnapshot()
        _state.value = null
        _events.value = emptyList()
    }

    fun triggerAction(action: MirroredNotificationAction) {
        val current = _state.value
        val now = System.currentTimeMillis()
        if (current != null &&
            !current.isPaused &&
            current.usesChronometer &&
            !current.isCountDown &&
            current.baseTimeWallMs in 1L..now
        ) {
            pendingPauseKey = current.key
            pendingPauseElapsedMs = (now - current.baseTimeWallMs).coerceAtLeast(0L)
            pendingPauseCapturedAtMs = now
        }
        runCatching { action.actionIntent.send() }
    }

    private fun applyPauseSnapshot(
        prev: MirroredLivePayload?,
        incoming: MirroredLivePayload,
        nowMs: Long,
    ): MirroredLivePayload {
        if (!incoming.isPaused) {
            clearPauseSnapshot()
            return incoming
        }
        val existingPaused = pausedDisplayText
        if (prev != null &&
            prev.key == incoming.key &&
            prev.isPaused &&
            !existingPaused.isNullOrBlank() &&
            incoming.fallbackTimeText == pausedRawFallback
        ) {
            return incoming.copy(fallbackTimeText = existingPaused)
        }
        val tappedElapsed = if (
            pendingPauseKey == incoming.key &&
            pendingPauseElapsedMs != null &&
            (nowMs - pendingPauseCapturedAtMs) in 0L..3_000L
        ) {
            pendingPauseElapsedMs
        } else {
            null
        }
        val runningElapsed = if (
            prev != null &&
            prev.key == incoming.key &&
            !prev.isPaused &&
            prev.usesChronometer &&
            !prev.isCountDown &&
            prev.baseTimeWallMs in 1L..nowMs
        ) {
            (nowMs - prev.baseTimeWallMs).coerceAtLeast(0L)
        } else {
            null
        }
        val captured = tappedElapsed ?: runningElapsed
        pendingPauseKey = null
        pendingPauseElapsedMs = null
        pendingPauseCapturedAtMs = 0L

        val frozen = if (incoming.fallbackTimeText.isNotBlank()) {
            incoming.fallbackTimeText
        } else if (captured != null) {
            formatMirroredTime(captured)
        } else {
            ""
        }
        pausedRawFallback = incoming.fallbackTimeText
        pausedDisplayText = frozen.ifBlank { null }
        return incoming.copy(fallbackTimeText = frozen)
    }

    private fun clearPauseSnapshot() {
        pausedDisplayText = null
        pausedRawFallback = null
        pendingPauseKey = null
        pendingPauseElapsedMs = null
        pendingPauseCapturedAtMs = 0L
    }

    fun openSourceApp(payload: MirroredLivePayload) {
        val ci = payload.contentIntent
        if (ci != null) {
            runCatching { ci.send(); return }
        }
        val launch = context.packageManager.getLaunchIntentForPackage(payload.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch != null) {
            runCatching { context.startActivity(launch); return }
        }
        LiveNotificationClassifier.openSystemRecorderApp(context)
    }

    private fun publish(payload: MirroredLivePayload) {
        _events.value = listOf(
            IslandEvent(
                id = "recorder_live_${payload.key}",
                featureId = FeatureId.RECORDER,
                priority = IslandPriority.HIGH,
                timestampMs = if (sessionTimestampMs == 0L) System.currentTimeMillis() else sessionTimestampMs,
                isOngoing = true,
                isTransientAlert = false,
                payload = payload,
            ),
        )
    }
}

class RecorderFeatureRenderer(
    private val module: RecorderFeatureModule,
) : IslandFeatureRenderer {
    override val featureId: FeatureId = FeatureId.RECORDER

    @Composable
    override fun CompactLeading(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? MirroredLivePayload ?: return
        val colors = LocalIslandColors.current
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (!payload.isPaused) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(colors.accentOnSurface),
                )
            }
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = stringResource(R.string.recorder_title),
                tint = colors.accentOnSurface,
                modifier = Modifier.size(settings.iconSizeDp.dp),
            )
        }
    }

    @Composable
    override fun CompactTrailing(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? MirroredLivePayload ?: return
        val colors = LocalIslandColors.current
        val label = rememberLiveChronometerText(payload)
        Text(
            text = label.ifBlank {
                if (payload.isPaused) stringResource(R.string.recorder_paused) else "REC"
            },
            style = TextStyle(fontFeatureSettings = "tnum"),
            color = if (payload.isPaused) colors.onSurfaceMuted else colors.accentOnSurface,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }

    @Composable
    override fun ExpandedContent(
        event: IslandEvent,
        settings: IslandSettings,
        onInteract: () -> Unit,
        onCollapse: () -> Unit,
    ) {
        val payload = event.payload as? MirroredLivePayload ?: return
        MirroredLiveCardContent(
            payload = payload,
            showWaveform = true,
            onOpenApp = {
                module.openSourceApp(payload)
                onCollapse()
            },
            onTriggerAction = module::triggerAction,
            onInteract = onInteract,
        )
    }
}

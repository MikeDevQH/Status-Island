package com.statusisland.app.features.timer

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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

class TimerFeatureModule(
    private val context: Context,
    private val scope: CoroutineScope,
) : IslandFeatureModule {

    override val featureId: FeatureId = FeatureId.TIMER

    private val _events = MutableStateFlow<List<IslandEvent>>(emptyList())
    override val events: StateFlow<List<IslandEvent>> = _events.asStateFlow()

    private val _active = MutableStateFlow<MirroredLivePayload?>(null)
    val timerState: StateFlow<MirroredLivePayload?> = _active.asStateFlow()

    private var job: Job? = null
    private var trackedKey: String? = null
    private var sessionTimestampMs: Long = 0L
    private var pausedDisplayText: String? = null
    private var pausedRawFallback: String? = null
    private var pendingPauseKey: String? = null
    private var pendingPauseRemainingMs: Long? = null
    private var pendingPauseCapturedAtMs: Long = 0L

    override fun start() {
        if (job != null) return
        job = scope.launch {
            NotificationBridge.events.collect { ev ->
                when (ev) {
                    is NotificationBridgeEvent.LivePosted -> {
                        if (ev.payload.kind == MirroredLiveKind.TIMER) {
                            val now = System.currentTimeMillis()
                            val prev = _active.value
                            if (trackedKey != ev.payload.key) {
                                trackedKey = ev.payload.key
                                sessionTimestampMs = now
                                clearPauseSnapshot()
                            }
                            val resolved = applyPauseSnapshot(prev = prev, incoming = ev.payload, nowMs = now)
                            _active.value = resolved
                            publish(resolved)
                        }
                    }
                    is NotificationBridgeEvent.Removed -> {
                        if (ev.key == trackedKey) {
                            trackedKey = null
                            sessionTimestampMs = 0L
                            clearPauseSnapshot()
                            _active.value = null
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
        _active.value = null
        _events.value = emptyList()
    }

    fun triggerAction(action: MirroredNotificationAction) {
        val current = _active.value
        val now = System.currentTimeMillis()
        // Snapshot the exact remaining time at the tap instant before the Clock app processes Pause.
        if (current != null &&
            !current.isPaused &&
            current.usesChronometer &&
            current.isCountDown &&
            current.baseTimeWallMs > now
        ) {
            pendingPauseKey = current.key
            pendingPauseRemainingMs = (current.baseTimeWallMs - now).coerceAtLeast(0L)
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

        // Reuse the already-frozen text on repeated notifications/re-syncs while still paused,
        // as long as the raw notification fallback hasn't changed (e.g. user didn't add +1 min).
        val existingPausedText = pausedDisplayText
        if (prev != null &&
            prev.key == incoming.key &&
            prev.isPaused &&
            !existingPausedText.isNullOrBlank() &&
            incoming.fallbackTimeText == pausedRawFallback
        ) {
            return incoming.copy(fallbackTimeText = existingPausedText)
        }

        val tappedRemainingMs = if (
            pendingPauseKey == incoming.key &&
            pendingPauseRemainingMs != null &&
            (nowMs - pendingPauseCapturedAtMs) in 0L..3_000L
        ) {
            pendingPauseRemainingMs
        } else {
            null
        }
        val runningRemainingMs = if (
            prev != null &&
            prev.key == incoming.key &&
            !prev.isPaused &&
            prev.usesChronometer &&
            prev.isCountDown &&
            prev.baseTimeWallMs > nowMs
        ) {
            (prev.baseTimeWallMs - nowMs).coerceAtLeast(0L)
        } else {
            null
        }
        val capturedMs = tappedRemainingMs ?: runningRemainingMs
        pendingPauseKey = null
        pendingPauseRemainingMs = null
        pendingPauseCapturedAtMs = 0L

        val frozenText = resolvePausedTimerDisplayText(
            incomingFallbackText = incoming.fallbackTimeText,
            capturedRemainingMs = capturedMs,
        )
        pausedRawFallback = incoming.fallbackTimeText
        pausedDisplayText = frozenText.ifBlank { null }
        return incoming.copy(fallbackTimeText = frozenText)
    }

    private fun clearPauseSnapshot() {
        pausedDisplayText = null
        pausedRawFallback = null
        pendingPauseKey = null
        pendingPauseRemainingMs = null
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
        LiveNotificationClassifier.openSystemClockTimer(context)
    }

    private fun publish(payload: MirroredLivePayload) {
        _events.value = listOf(
            IslandEvent(
                id = "timer_live_${payload.key}",
                featureId = FeatureId.TIMER,
                priority = IslandPriority.HIGH,
                timestampMs = sessionTimestampMs.ifZero { System.currentTimeMillis() },
                isOngoing = true,
                isTransientAlert = false,
                payload = payload,
            ),
        )
    }

    private inline fun Long.ifZero(block: () -> Long): Long = if (this == 0L) block() else this
}

internal fun resolvePausedTimerDisplayText(
    incomingFallbackText: String,
    capturedRemainingMs: Long?,
): String {
    if (capturedRemainingMs == null) return incomingFallbackText
    val capturedText = formatMirroredTime(capturedRemainingMs)
    val parsedIncomingMs = parseSimpleTimerTokenMs(incomingFallbackText)
    // Prefer the notification's own text ONLY if it clearly reflects the paused remaining time
    // (within ±2s of our live countdown), rejecting stale initial durations like "01:17" at "00:59".
    if (parsedIncomingMs != null && kotlin.math.abs(parsedIncomingMs - capturedRemainingMs) <= 2_000L) {
        return incomingFallbackText
    }
    return capturedText
}

private fun parseSimpleTimerTokenMs(token: String): Long? {
    val parts = token.trim().split(':').mapNotNull { it.trim().toLongOrNull() }
    return when (parts.size) {
        2 -> (parts[0] * 60L + parts[1]) * 1000L
        3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
        else -> null
    }
}

class TimerFeatureRenderer(
    private val module: TimerFeatureModule,
) : IslandFeatureRenderer {
    override val featureId: FeatureId = FeatureId.TIMER

    @Composable
    override fun CompactLeading(event: IslandEvent, settings: IslandSettings) {
        val colors = LocalIslandColors.current
        Icon(
            imageVector = Icons.Rounded.HourglassTop,
            contentDescription = stringResource(R.string.timer_title),
            tint = colors.accentOnSurface,
            modifier = Modifier.size(settings.iconSizeDp.dp),
        )
    }

    @Composable
    override fun CompactTrailing(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? MirroredLivePayload ?: return
        val colors = LocalIslandColors.current
        val label = rememberLiveChronometerText(payload)
        Text(
            text = label.ifBlank { stringResource(R.string.live_timer) },
            style = TextStyle(fontFeatureSettings = "tnum"),
            color = colors.accentOnSurface,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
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
            showWaveform = false,
            onOpenApp = {
                module.openSourceApp(payload)
                onCollapse()
            },
            onTriggerAction = module::triggerAction,
            onInteract = onInteract,
        )
    }
}

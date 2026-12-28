package com.statusisland.app.features.stopwatch

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Timer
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

class StopwatchFeatureModule(
    private val context: Context,
    private val scope: CoroutineScope,
) : IslandFeatureModule {

    override val featureId: FeatureId = FeatureId.STOPWATCH

    private val _events = MutableStateFlow<List<IslandEvent>>(emptyList())
    override val events: StateFlow<List<IslandEvent>> = _events.asStateFlow()

    private val _state = MutableStateFlow<MirroredLivePayload?>(null)
    val state: StateFlow<MirroredLivePayload?> = _state.asStateFlow()

    private var job: Job? = null
    private var trackedKey: String? = null
    private var sessionTimestampMs: Long = 0L

    override fun start() {
        if (job != null) return
        job = scope.launch {
            NotificationBridge.events.collect { ev ->
                when (ev) {
                    is NotificationBridgeEvent.LivePosted -> {
                        if (ev.payload.kind == MirroredLiveKind.STOPWATCH) {
                            if (trackedKey != ev.payload.key) {
                                trackedKey = ev.payload.key
                                sessionTimestampMs = System.currentTimeMillis()
                            }
                            _state.value = ev.payload
                            publish(ev.payload)
                        }
                    }
                    is NotificationBridgeEvent.Removed -> {
                        if (ev.key == trackedKey) {
                            trackedKey = null
                            sessionTimestampMs = 0L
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
        _state.value = null
        _events.value = emptyList()
    }

    fun triggerAction(action: MirroredNotificationAction) {
        runCatching { action.actionIntent.send() }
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
        LiveNotificationClassifier.openSystemClockStopwatch(context)
    }

    private fun publish(payload: MirroredLivePayload) {
        _events.value = listOf(
            IslandEvent(
                id = "stopwatch_live_${payload.key}",
                featureId = FeatureId.STOPWATCH,
                priority = IslandPriority.MEDIUM,
                timestampMs = if (sessionTimestampMs == 0L) System.currentTimeMillis() else sessionTimestampMs,
                isOngoing = true,
                isTransientAlert = false,
                payload = payload,
            ),
        )
    }
}

class StopwatchFeatureRenderer(
    private val module: StopwatchFeatureModule,
) : IslandFeatureRenderer {
    override val featureId: FeatureId = FeatureId.STOPWATCH

    @Composable
    override fun CompactLeading(event: IslandEvent, settings: IslandSettings) {
        val colors = LocalIslandColors.current
        Icon(
            imageVector = Icons.Rounded.Timer,
            contentDescription = stringResource(R.string.stopwatch_title),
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
            text = label.ifBlank { "00:00" },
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

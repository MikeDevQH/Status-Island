package com.statusisland.app.features.notifications

import android.app.Notification
import android.app.PendingIntent
import android.graphics.Bitmap
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.statusisland.app.app.StatusIslandApplication
import com.statusisland.app.R
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.ui.theme.LocalIslandColors
import com.statusisland.app.features.live.LiveNotificationClassifier
import com.statusisland.app.features.live.MirroredLiveKind
import com.statusisland.app.features.live.MirroredLivePayload
import com.statusisland.app.features.media.MediaFeatureModule
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandFeatureModule
import com.statusisland.app.island.IslandFeatureRenderer
import com.statusisland.app.island.IslandPayload
import com.statusisland.app.island.IslandPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

data class NotificationPayload(
    val key: String,
    val packageName: String,
    val appName: String,
    val appIcon: Bitmap?,
    val appAccentArgb: Long? = null,
    val title: String,
    val text: String,
    val bigText: String,
    val isClearable: Boolean,
    val hasContentIntent: Boolean,
    val hideContent: Boolean,
    val postTimeMs: Long,
) : IslandPayload

internal sealed interface NotificationBridgeEvent {
    data class Posted(
        val key: String,
        val packageName: String,
        val appName: String,
        val appIcon: Bitmap?,
        val appAccentArgb: Long?,
        val title: String,
        val text: String,
        val bigText: String,
        val isClearable: Boolean,
        val contentIntent: PendingIntent?,
        val postTimeMs: Long,
        val isHighImportance: Boolean,
    ) : NotificationBridgeEvent

    data class LivePosted(val payload: MirroredLivePayload) : NotificationBridgeEvent
    data class Removed(val key: String) : NotificationBridgeEvent
    data object ListenerConnected : NotificationBridgeEvent
}

internal data class ActiveCallNotificationActions(
    val key: String,
    val contentIntent: PendingIntent?,
    val muteAction: PendingIntent?,
    val speakerAction: PendingIntent?,
)

internal enum class CallNotificationActionKind {
    MUTE,
    SPEAKER,
}

internal fun classifyCallNotificationAction(label: String): CallNotificationActionKind? {
    val l = label.trim().lowercase(java.util.Locale.ROOT)
    if (l.isEmpty()) return null
    return when {
        l.contains("altavoz") || l.contains("speaker") || l.contains("manos libres") ||
            l.contains("earpiece") || l.contains("auricular") -> CallNotificationActionKind.SPEAKER
        l.contains("silenc") || l.contains("mute") || l.contains("unmute") ||
            l.contains("activar audio") || l.contains("micrófono") || l.contains("microfono") ||
            l.contains("microphone") || l == "mic" -> CallNotificationActionKind.MUTE
        else -> null
    }
}

internal object CallNotificationBridge {
    @Volatile
    private var current: ActiveCallNotificationActions? = null

    fun currentActions(): ActiveCallNotificationActions? = current

    fun update(actions: ActiveCallNotificationActions) {
        current = actions
    }

    fun remove(key: String) {
        if (current?.key == key) current = null
    }

    fun clear() {
        current = null
    }
}

internal object NotificationBridge {
    private val _events = MutableSharedFlow<NotificationBridgeEvent>(extraBufferCapacity = 64)
    val events = _events.asSharedFlow()

    private var serviceRef: WeakReference<StatusNotificationListenerService>? = null

    fun attachService(service: StatusNotificationListenerService) {
        serviceRef = WeakReference(service)
        _events.tryEmit(NotificationBridgeEvent.ListenerConnected)
    }

    fun detachService() {
        serviceRef = null
    }

    fun emitPosted(event: NotificationBridgeEvent.Posted) {
        _events.tryEmit(event)
    }

    fun emitLivePosted(payload: MirroredLivePayload) {
        _events.tryEmit(NotificationBridgeEvent.LivePosted(payload))
    }

    fun emitRemoved(key: String) {
        _events.tryEmit(NotificationBridgeEvent.Removed(key))
    }

    fun syncActiveNotifications() {
        serviceRef?.get()?.scanActiveNotifications()
    }

    fun cancelNotification(key: String): Boolean {
        val service = serviceRef?.get() ?: return false
        return runCatching {
            service.cancelNotification(key)
            true
        }.getOrDefault(false)
    }
}

class StatusNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationBridge.attachService(this)
        scanActiveNotifications()
        val app = application as? StatusIslandApplication ?: return
        app.graph.mediaModule.refreshSessions()
        if (app.graph.settingsState.value.isIslandEnabled) {
            com.statusisland.app.overlay.IslandOverlayService.start(this)
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        NotificationBridge.detachService()
        CallNotificationBridge.clear()
    }

    fun scanActiveNotifications() {
        runCatching {
            activeNotifications?.forEach { sbn ->
                processNotification(sbn)
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        processNotification(sbn)
    }

    private fun processNotification(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (sbn.isOngoing && notification.category == Notification.CATEGORY_CALL) {
            var muteIntent: PendingIntent? = null
            var speakerIntent: PendingIntent? = null
            notification.actions?.forEach { action ->
                val intent = action.actionIntent ?: return@forEach
                val label = action.title?.toString().orEmpty()
                when (classifyCallNotificationAction(label)) {
                    CallNotificationActionKind.MUTE -> if (muteIntent == null) muteIntent = intent
                    CallNotificationActionKind.SPEAKER -> if (speakerIntent == null) speakerIntent = intent
                    null -> Unit
                }
            }
            CallNotificationBridge.update(
                ActiveCallNotificationActions(
                    key = sbn.key,
                    contentIntent = notification.contentIntent,
                    muteAction = muteIntent,
                    speakerAction = speakerIntent,
                ),
            )
        }
        if (sbn.isOngoing && notification.category == Notification.CATEGORY_TRANSPORT) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?.takeIf { it.isNotBlank() } ?: text

        val appName = runCatching {
            val info = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(sbn.packageName)

        val appIcon = runCatching {
            val drawable = packageManager.getApplicationIcon(sbn.packageName)
            MediaFeatureModule.drawableToBitmap(drawable, 72)
        }.getOrNull()

        // First check if this is a native Clock Timer, Clock Stopwatch, or Voice Recorder notification
        val liveKind: MirroredLiveKind? = LiveNotificationClassifier.classify(
            packageName = sbn.packageName,
            notification = notification,
            title = title,
            text = text,
            subText = subText,
            isOngoing = sbn.isOngoing,
            appName = appName,
        )
        if (liveKind != null) {
            val actions = LiveNotificationClassifier.extractActions(sbn.key, notification)
            val isPaused = LiveNotificationClassifier.isPausedHeuristic(title, "$text $subText", actions)
            val clockInfo = LiveNotificationClassifier.extractClockInfo(
                context = this,
                packageName = sbn.packageName,
                notification = notification,
                kind = liveKind,
                postTimeMs = sbn.postTime,
                isPaused = isPaused,
                title = title,
                text = text,
                subText = subText,
                bigText = bigText,
            )
            NotificationBridge.emitLivePosted(
                MirroredLivePayload(
                    kind = liveKind,
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appName = appName,
                    appIcon = appIcon,
                    title = title.ifBlank { appName },
                    subtitle = text.ifBlank { subText },
                    fallbackTimeText = clockInfo.fallbackTimeText,
                    usesChronometer = clockInfo.usesChronometer,
                    isCountDown = clockInfo.isCountDown,
                    baseTimeWallMs = clockInfo.baseTimeWallMs,
                    isPaused = isPaused,
                    actions = actions,
                    contentIntent = notification.contentIntent,
                    postTimeMs = sbn.postTime,
                ),
            )
            return
        }

        if (title.isBlank() && text.isBlank()) return

        val isHigh = notification.category == Notification.CATEGORY_MESSAGE ||
            notification.category == Notification.CATEGORY_ALARM
        val appAccent = appIcon?.let { MediaFeatureModule.extractDominantColor(it) }

        NotificationBridge.emitPosted(
            NotificationBridgeEvent.Posted(
                key = sbn.key,
                packageName = sbn.packageName,
                appName = appName,
                appIcon = appIcon,
                appAccentArgb = appAccent,
                title = title.ifBlank { appName },
                text = text,
                bigText = bigText,
                isClearable = sbn.isClearable,
                contentIntent = notification.contentIntent,
                postTimeMs = sbn.postTime,
                isHighImportance = isHigh,
            ),
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        CallNotificationBridge.remove(sbn.key)
        NotificationBridge.emitRemoved(sbn.key)
    }
}

class NotificationFeatureModule(
    private val scope: CoroutineScope,
    private val settingsState: StateFlow<IslandSettings>,
) : IslandFeatureModule {

    override val featureId: FeatureId = FeatureId.NOTIFICATIONS

    private val _events = MutableStateFlow<List<IslandEvent>>(emptyList())
    override val events: StateFlow<List<IslandEvent>> = _events.asStateFlow()

    private val contentIntents = HashMap<String, PendingIntent>()
    private var listenerJob: Job? = null

    override fun start() {
        if (listenerJob != null) return
        listenerJob = scope.launch {
            NotificationBridge.events.collect { bridgeEvent ->
                when (bridgeEvent) {
                    is NotificationBridgeEvent.Posted -> handlePosted(bridgeEvent)
                    is NotificationBridgeEvent.Removed -> handleRemoved(bridgeEvent.key)
                    is NotificationBridgeEvent.LivePosted -> Unit
                    NotificationBridgeEvent.ListenerConnected -> Unit
                }
            }
        }
    }

    override fun stop() {
        listenerJob?.cancel()
        listenerJob = null
        contentIntents.clear()
        _events.value = emptyList()
    }

    fun openNotification(key: String) {
        val intent = contentIntents[key] ?: return
        runCatching { intent.send() }
    }

    fun dismissNotification(key: String) {
        NotificationBridge.cancelNotification(key)
        handleRemoved(key)
    }

    private fun handlePosted(posted: NotificationBridgeEvent.Posted) {
        val settings = settingsState.value
        if (!settings.isNotificationAppAllowed(posted.packageName)) return
        if (posted.contentIntent != null) {
            contentIntents[posted.key] = posted.contentIntent
        }

        val payload = NotificationPayload(
            key = posted.key,
            packageName = posted.packageName,
            appName = posted.appName,
            appIcon = posted.appIcon,
            appAccentArgb = posted.appAccentArgb,
            title = posted.title,
            text = posted.text,
            bigText = posted.bigText,
            isClearable = posted.isClearable,
            hasContentIntent = posted.contentIntent != null,
            hideContent = settings.hideNotificationContent,
            postTimeMs = posted.postTimeMs,
        )

        val now = System.currentTimeMillis()
        val event = IslandEvent(
            id = "notif_${posted.key}",
            featureId = FeatureId.NOTIFICATIONS,
            priority = if (posted.isHighImportance) IslandPriority.HIGH else IslandPriority.LOW,
            timestampMs = now,
            isOngoing = false,
            expiresAtMs = now + settings.eventDisplayDurationMs,
            isTransientAlert = true,
            payload = payload,
        )

        // Keep up to 3 most recent active notification events
        val updated = (listOf(event) + _events.value.filterNot { it.id == event.id })
            .take(3)
        _events.value = updated
    }

    private fun handleRemoved(key: String) {
        contentIntents.remove(key)
        val targetId = "notif_$key"
        _events.value = _events.value.filterNot { it.id == targetId }
    }
}

class NotificationFeatureRenderer(
    private val module: NotificationFeatureModule,
) : IslandFeatureRenderer {
    override val featureId: FeatureId = FeatureId.NOTIFICATIONS

    @Composable
    override fun CompactLeading(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? NotificationPayload ?: return
        val colors = LocalIslandColors.current
        val hideText = settings.hideNotificationContent
        val maxIconDp = (settings.collapsedHeightDp - 10f).coerceAtLeast(16f)
        val iconSize = if (hideText) {
            (settings.iconSizeDp + 6f).coerceAtMost(maxIconDp).dp
        } else {
            (settings.iconSizeDp + 2f).coerceAtMost(maxIconDp).dp
        }
        val icon = payload.appIcon
        if (icon != null) {
            Image(
                bitmap = icon.asImageBitmap(),
                contentDescription = payload.appName,
                modifier = Modifier
                    .size(iconSize)
                    .clip(CircleShape),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Notifications,
                contentDescription = null,
                tint = colors.accentOnSurface,
                modifier = Modifier.size(if (hideText) iconSize - 2.dp else settings.iconSizeDp.dp),
            )
        }
    }

    @Composable
    override fun CompactTrailing(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? NotificationPayload ?: return
        val colors = LocalIslandColors.current
        val hideText = settings.hideNotificationContent
        if (hideText) {
            // Privacy mode: no text at all — show a crisp minimal unread halo indicator
            val haloSize = (settings.iconSizeDp + 2f)
                .coerceIn(18f, (settings.collapsedHeightDp - 12f).coerceAtLeast(18f))
                .dp
            Box(
                modifier = Modifier
                    .size(haloSize)
                    .clip(CircleShape)
                    .background(colors.accentOnSurface.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size((haloSize * 0.42f).coerceAtLeast(7.dp))
                        .clip(CircleShape)
                        .background(colors.accentOnSurface),
                )
            }
        } else {
            Text(
                text = payload.title,
                color = colors.onSurface.copy(alpha = 0.92f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(84.dp),
            )
        }
    }

    @Composable
    override fun ExpandedContent(
        event: IslandEvent,
        settings: IslandSettings,
        onInteract: () -> Unit,
        onCollapse: () -> Unit,
    ) {
        val payload = event.payload as? NotificationPayload ?: return
        val colors = LocalIslandColors.current

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val icon = payload.appIcon
                if (icon != null) {
                    Image(
                        bitmap = icon.asImageBitmap(),
                        contentDescription = payload.appName,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            tint = colors.accentOnSurface,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = payload.appName,
                        color = colors.accentOnSurface,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (settings.hideNotificationContent) {
                            stringResource(R.string.notification_private)
                        } else {
                            payload.title
                        },
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (settings.hideNotificationContent) {
                    stringResource(R.string.notification_private_description)
                } else {
                    payload.bigText.ifBlank { payload.text }
                },
                color = colors.onSurfaceMuted,
                fontSize = 13.sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (payload.hasContentIntent) {
                    FilledTonalButton(
                        onClick = {
                            onInteract()
                            module.openNotification(payload.key)
                            onCollapse()
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.notification_open), fontSize = 12.sp)
                    }
                }

                if (payload.isClearable) {
                    OutlinedButton(
                        onClick = {
                            onInteract()
                            module.dismissNotification(payload.key)
                            onCollapse()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = colors.onSurface,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.notification_dismiss),
                            color = colors.onSurface,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}

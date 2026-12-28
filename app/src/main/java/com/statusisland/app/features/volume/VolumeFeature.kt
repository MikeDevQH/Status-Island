package com.statusisland.app.features.volume

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.statusisland.app.R
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.ui.theme.LocalIslandColors
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandFeatureModule
import com.statusisland.app.island.IslandFeatureRenderer
import com.statusisland.app.island.IslandPayload
import com.statusisland.app.island.IslandPriority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

data class VolumePayload(
    val currentVolume: Int,
    val maxVolume: Int,
    val isMuted: Boolean,
    @param:StringRes val streamLabelRes: Int = R.string.volume_stream_media,
) : IslandPayload {
    val percentage: Int
        get() = if (maxVolume > 0) ((currentVolume * 100f) / maxVolume).roundToInt() else 0
}

class VolumeFeatureModule(
    private val context: Context,
    private val settingsState: StateFlow<IslandSettings>,
) : IslandFeatureModule {

    override val featureId: FeatureId = FeatureId.VOLUME

    private val _events = MutableStateFlow<List<IslandEvent>>(emptyList())
    override val events: StateFlow<List<IslandEvent>> = _events.asStateFlow()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val _volumeState = MutableStateFlow(readVolumePayload())
    val volumeState: StateFlow<VolumePayload> = _volumeState.asStateFlow()

    private var isStarted = false
    private var lastObservedVolume: Int = _volumeState.value.currentVolume

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val stream = intent?.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) ?: -1
            if (stream == -1 || stream == AudioManager.STREAM_MUSIC) {
                onSystemVolumeChanged()
            }
        }
    }

    private val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            onSystemVolumeChanged()
        }
    }

    override fun start() {
        if (isStarted) return
        isStarted = true
        lastObservedVolume = readVolumePayload().currentVolume
        ContextCompat.registerReceiver(
            context,
            volumeReceiver,
            IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            ContextCompat.RECEIVER_EXPORTED,
        )
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.System.CONTENT_URI,
                true,
                contentObserver,
            )
        }
    }

    override fun stop() {
        if (!isStarted) return
        isStarted = false
        runCatching { context.unregisterReceiver(volumeReceiver) }
        runCatching { context.contentResolver.unregisterContentObserver(contentObserver) }
        _events.value = emptyList()
    }

    fun showCurrentInIsland() {
        val payload = readVolumePayload()
        _volumeState.value = payload
        emitTransient(payload)
    }

    fun setVolume(volume: Int) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val clamped = volume.coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0)
        val payload = readVolumePayload()
        _volumeState.value = payload
        lastObservedVolume = payload.currentVolume
        emitTransient(payload)
    }

    fun stepUp() {
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_RAISE,
            0,
        )
        val payload = readVolumePayload()
        _volumeState.value = payload
        lastObservedVolume = payload.currentVolume
        emitTransient(payload)
    }

    fun stepDown() {
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_LOWER,
            0,
        )
        val payload = readVolumePayload()
        _volumeState.value = payload
        lastObservedVolume = payload.currentVolume
        emitTransient(payload)
    }

    fun toggleMute() {
        val current = readVolumePayload()
        val direction = if (current.isMuted || current.currentVolume == 0) {
            AudioManager.ADJUST_UNMUTE
        } else {
            AudioManager.ADJUST_MUTE
        }
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        val updated = readVolumePayload()
        _volumeState.value = updated
        lastObservedVolume = updated.currentVolume
        emitTransient(updated)
    }

    private fun onSystemVolumeChanged() {
        val updated = readVolumePayload()
        _volumeState.value = updated
        if (updated.currentVolume != lastObservedVolume) {
            lastObservedVolume = updated.currentVolume
            if (settingsState.value.showVolumeOverlayOnChange) {
                emitTransient(updated)
            }
        }
    }

    private fun readVolumePayload(): VolumePayload {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val muted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC) || current == 0
        return VolumePayload(
            currentVolume = current,
            maxVolume = max,
            isMuted = muted,
        )
    }

    private fun emitTransient(payload: VolumePayload) {
        if (!isStarted) return
        val now = System.currentTimeMillis()
        _events.value = listOf(
            IslandEvent(
                id = "volume_hud",
                featureId = FeatureId.VOLUME,
                priority = IslandPriority.HIGH,
                timestampMs = now,
                isOngoing = false,
                expiresAtMs = now + settingsState.value.eventDisplayDurationMs,
                isTransientAlert = true,
                payload = payload,
            ),
        )
    }
}

class VolumeFeatureRenderer(
    private val module: VolumeFeatureModule,
) : IslandFeatureRenderer {
    override val featureId: FeatureId = FeatureId.VOLUME

    @Composable
    override fun CompactLeading(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? VolumePayload ?: return
        val colors = LocalIslandColors.current
        val icon = when {
            payload.isMuted || payload.currentVolume == 0 -> Icons.AutoMirrored.Rounded.VolumeOff
            payload.percentage < 35 -> Icons.AutoMirrored.Rounded.VolumeMute
            payload.percentage < 70 -> Icons.AutoMirrored.Rounded.VolumeDown
            else -> Icons.AutoMirrored.Rounded.VolumeUp
        }
        Icon(
            imageVector = icon,
            contentDescription = stringResource(R.string.volume_title),
            tint = if (payload.isMuted) colors.onSurfaceMuted else colors.accentOnSurface,
            modifier = Modifier.size(settings.iconSizeDp.dp),
        )
    }

    @Composable
    override fun CompactTrailing(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? VolumePayload ?: return
        val colors = LocalIslandColors.current
        Text(
            text = if (payload.isMuted) stringResource(R.string.volume_muted) else "${payload.percentage}%",
            style = TextStyle(fontFeatureSettings = "tnum"),
            color = colors.onSurface,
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
        val payload = event.payload as? VolumePayload ?: return
        val colors = LocalIslandColors.current
        val fraction = if (payload.maxVolume > 0) {
            (payload.currentVolume.toFloat() / payload.maxVolume.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        // Unified compact horizontal layout matching Flashlight & Live cards
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.volume_stream,
                            stringResource(payload.streamLabelRes),
                        ),
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (payload.isMuted) stringResource(R.string.volume_muted) else "${payload.percentage}%",
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .pointerInput(payload.maxVolume) {
                            detectTapGestures { offset ->
                                onInteract()
                                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                module.setVolume((frac * payload.maxVolume).roundToInt())
                            }
                        }
                        .pointerInput(payload.maxVolume) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                onInteract()
                                val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                module.setVolume((frac * payload.maxVolume).roundToInt())
                            }
                        },
                ) {
                    val barH = 10.dp.toPx()
                    val topY = (size.height - barH) / 2f
                    val radius = CornerRadius(barH / 2f, barH / 2f)
                    val midY = size.height / 2f

                    drawRoundRect(
                        color = colors.chipBackground,
                        topLeft = Offset(0f, topY),
                        size = Size(size.width, barH),
                        cornerRadius = radius,
                    )

                    val activeW = (size.width * fraction).coerceAtLeast(barH)
                    drawRoundRect(
                        color = if (payload.isMuted) colors.onSurfaceMuted.copy(alpha = 0.4f) else colors.accent,
                        topLeft = Offset(0f, topY),
                        size = Size(activeW.coerceAtMost(size.width), barH),
                        cornerRadius = radius,
                    )

                    val knobX = (size.width * fraction).coerceIn(barH / 2f, size.width - barH / 2f)
                    drawCircle(
                        color = colors.onAccent,
                        radius = 3.2.dp.toPx(),
                        center = Offset(knobX, midY),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (payload.isMuted) colors.chipBackground else colors.accent)
                    .clickable {
                        onInteract()
                        module.toggleMute()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when {
                        payload.isMuted || payload.currentVolume == 0 -> Icons.AutoMirrored.Rounded.VolumeOff
                        payload.percentage < 35 -> Icons.AutoMirrored.Rounded.VolumeMute
                        payload.percentage < 70 -> Icons.AutoMirrored.Rounded.VolumeDown
                        else -> Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = stringResource(R.string.volume_mute),
                    tint = if (payload.isMuted) colors.onSurface else colors.onAccent,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

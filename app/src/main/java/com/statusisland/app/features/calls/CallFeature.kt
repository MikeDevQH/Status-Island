package com.statusisland.app.features.calls

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.telecom.TelecomManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.statusisland.app.features.notifications.CallNotificationBridge
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandFeatureModule
import com.statusisland.app.island.IslandFeatureRenderer
import com.statusisland.app.island.IslandPayload
import com.statusisland.app.island.IslandPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class CallStatus {
    IDLE,
    RINGING,
    ACTIVE,
}

data class CallPayload(
    val status: CallStatus,
    @param:StringRes val labelRes: Int,
    val durationSec: Long,
    val isMuted: Boolean,
    val isSpeakerOn: Boolean,
) : IslandPayload

class CallFeatureModule(
    private val context: Context,
    private val scope: CoroutineScope,
) : IslandFeatureModule {

    override val featureId: FeatureId = FeatureId.CALLS

    private val _events = MutableStateFlow<List<IslandEvent>>(emptyList())
    override val events: StateFlow<List<IslandEvent>> = _events.asStateFlow()

    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var isStarted = false
    private var durationJob: Job? = null
    private var callStartMs: Long = 0L
    private var currentStatus: CallStatus = CallStatus.IDLE

    private var telephonyCallback: TelephonyCallback? = null

    @Suppress("DEPRECATION")
    private var legacyPhoneListener: android.telephony.PhoneStateListener? = null

    override fun start() {
        if (isStarted) return
        isStarted = true
        registerIfPermitted()
    }

    override fun stop() {
        if (!isStarted) return
        isStarted = false
        unregisterCallbacks()
        durationJob?.cancel()
        durationJob = null
        _events.value = emptyList()
    }

    fun refreshPermissions() {
        if (!isStarted) return
        unregisterCallbacks()
        registerIfPermitted()
    }

    fun toggleMute() {
        val actionIntent = CallNotificationBridge.currentActions()?.muteAction
        val handledByCallNotif = actionIntent != null && runCatching {
            actionIntent.send()
            true
        }.getOrDefault(false)

        if (!handledByCallNotif) {
            runCatching {
                audioManager.isMicrophoneMute = !audioManager.isMicrophoneMute
            }
        }
        refreshCallStateSoon(handledByCallNotif)
    }

    fun toggleSpeaker() {
        val actionIntent = CallNotificationBridge.currentActions()?.speakerAction
        val handledByCallNotif = actionIntent != null && runCatching {
            actionIntent.send()
            true
        }.getOrDefault(false)

        if (!handledByCallNotif) {
            val activeSpeaker = isSpeakerCurrentlyOn()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val modernWorked = runCatching {
                    if (activeSpeaker) {
                        audioManager.clearCommunicationDevice()
                        true
                    } else {
                        val speaker = audioManager.availableCommunicationDevices
                            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                        speaker != null && audioManager.setCommunicationDevice(speaker)
                    }
                }.getOrDefault(false)
                if (!modernWorked) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        audioManager.isSpeakerphoneOn = !activeSpeaker
                    }
                }
            } else {
                runCatching {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = !activeSpeaker
                }
            }
        }
        refreshCallStateSoon(handledByCallNotif)
    }

    private fun refreshCallStateSoon(delayedFollowUp: Boolean) {
        if (currentStatus == CallStatus.IDLE) return
        emitCurrentCallState()
        if (delayedFollowUp) {
            scope.launch {
                delay(350L)
                if (isStarted && currentStatus != CallStatus.IDLE) {
                    emitCurrentCallState()
                }
            }
        }
    }

    private fun isSpeakerCurrentlyOn(): Boolean {
        val legacyOn = runCatching {
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn
        }.getOrDefault(false)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val deviceOn = runCatching {
                audioManager.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            }.getOrDefault(false)
            deviceOn || legacyOn
        } else {
            legacyOn
        }
    }

    @SuppressLint("MissingPermission")
    fun openInCallScreen() {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_PHONE_STATE,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            val shown = runCatching {
                telecomManager?.showInCallScreen(false)
                true
            }.getOrDefault(false)
            if (shown) return
        }
        val notifIntent = CallNotificationBridge.currentActions()?.contentIntent
        if (notifIntent != null && runCatching { notifIntent.send(); true }.getOrDefault(false)) {
            return
        }
        val dialIntent = Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(dialIntent) }
    }

    private fun registerIfPermitted() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED

        if (!granted) {
            _events.value = emptyList()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    handleCallState(state)
                }
            }
            telephonyCallback = cb
            runCatching {
                telephonyManager?.registerTelephonyCallback(context.mainExecutor, cb)
            }
        } else {
            @Suppress("DEPRECATION")
            val listener = object : android.telephony.PhoneStateListener() {
                @Suppress("OVERRIDE_DEPRECATION")
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    handleCallState(state)
                }
            }
            legacyPhoneListener = listener
            @Suppress("DEPRECATION")
            runCatching {
                telephonyManager?.listen(
                    listener,
                    android.telephony.PhoneStateListener.LISTEN_CALL_STATE,
                )
            }
        }

        // Query initial call state cleanly
        @Suppress("DEPRECATION")
        val initialState = runCatching { telephonyManager?.callState ?: TelephonyManager.CALL_STATE_IDLE }
            .getOrDefault(TelephonyManager.CALL_STATE_IDLE)
        handleCallState(initialState)
    }

    private fun unregisterCallbacks() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            telephonyCallback?.let { cb ->
                runCatching { telephonyManager?.unregisterTelephonyCallback(cb) }
            }
            telephonyCallback = null
        } else {
            @Suppress("DEPRECATION")
            legacyPhoneListener?.let { listener ->
                runCatching {
                    telephonyManager?.listen(
                        listener,
                        android.telephony.PhoneStateListener.LISTEN_NONE,
                    )
                }
            }
            legacyPhoneListener = null
        }
    }

    private fun handleCallState(state: Int) {
        val mapped = when (state) {
            TelephonyManager.CALL_STATE_RINGING -> CallStatus.RINGING
            TelephonyManager.CALL_STATE_OFFHOOK -> CallStatus.ACTIVE
            else -> CallStatus.IDLE
        }

        currentStatus = mapped
        when (mapped) {
            CallStatus.IDLE -> {
                durationJob?.cancel()
                durationJob = null
                _events.value = emptyList()
            }
            CallStatus.RINGING -> {
                durationJob?.cancel()
                callStartMs = System.currentTimeMillis()
                emitCurrentCallState()
            }
            CallStatus.ACTIVE -> {
                callStartMs = System.currentTimeMillis()
                emitCurrentCallState()
                startDurationTicker()
            }
        }
    }

    private fun startDurationTicker() {
        durationJob?.cancel()
        durationJob = scope.launch {
            while (isActive && currentStatus == CallStatus.ACTIVE) {
                emitCurrentCallState()
                delay(1000L)
            }
        }
    }

    private fun emitCurrentCallState() {
        if (!isStarted || currentStatus == CallStatus.IDLE) return
        val now = System.currentTimeMillis()
        val elapsedSec = if (currentStatus == CallStatus.ACTIVE) {
            ((now - callStartMs) / 1000L).coerceAtLeast(0L)
        } else {
            0L
        }

        val speakerOn = isSpeakerCurrentlyOn()
        val micMuted = runCatching { audioManager.isMicrophoneMute }.getOrDefault(false)

        val payload = CallPayload(
            status = currentStatus,
            labelRes = if (currentStatus == CallStatus.RINGING) {
                R.string.call_incoming
            } else {
                R.string.call_active
            },
            durationSec = elapsedSec,
            isMuted = micMuted,
            isSpeakerOn = speakerOn,
        )

        _events.value = listOf(
            IslandEvent(
                id = "call_active",
                featureId = FeatureId.CALLS,
                priority = IslandPriority.CRITICAL,
                timestampMs = now,
                isOngoing = true,
                isTransientAlert = false,
                payload = payload,
            ),
        )
    }
}

class CallFeatureRenderer(
    private val module: CallFeatureModule,
) : IslandFeatureRenderer {
    override val featureId: FeatureId = FeatureId.CALLS

    @Composable
    override fun CompactLeading(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? CallPayload ?: return
        val colors = LocalIslandColors.current
        Icon(
            imageVector = if (payload.status == CallStatus.RINGING) Icons.Rounded.Call else Icons.Rounded.PhoneInTalk,
            contentDescription = stringResource(payload.labelRes),
            tint = colors.accentOnSurface,
            modifier = Modifier.size(settings.iconSizeDp.dp),
        )
    }

    @Composable
    override fun CompactTrailing(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? CallPayload ?: return
        val colors = LocalIslandColors.current
        val text = if (payload.status == CallStatus.RINGING) {
            stringResource(R.string.call_incoming_short)
        } else {
            "%02d:%02d".format(payload.durationSec / 60L, payload.durationSec % 60L)
        }
        Text(
            text = text,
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
        val payload = event.payload as? CallPayload ?: return
        val colors = LocalIslandColors.current

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneInTalk,
                            contentDescription = null,
                            tint = colors.accentOnSurface,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(payload.labelRes),
                            color = colors.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (payload.status == CallStatus.ACTIVE) {
                                "%02d:%02d".format(payload.durationSec / 60L, payload.durationSec % 60L)
                            } else {
                                stringResource(R.string.call_system_managed)
                            },
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            color = colors.accentOnSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CallActionChip(
                    icon = if (payload.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    label = stringResource(if (payload.isMuted) R.string.call_muted else R.string.call_microphone),
                    active = payload.isMuted,
                    onClick = {
                        onInteract()
                        module.toggleMute()
                    },
                    modifier = Modifier.weight(1f),
                )

                CallActionChip(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    label = stringResource(R.string.call_speaker),
                    active = payload.isSpeakerOn,
                    onClick = {
                        onInteract()
                        module.toggleSpeaker()
                    },
                    modifier = Modifier.weight(1f),
                )

                CallActionChip(
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    label = stringResource(R.string.call_phone),
                    active = false,
                    onClick = {
                        onInteract()
                        module.openInCallScreen()
                        onCollapse()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CallActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIslandColors.current
    val bg = if (active) colors.accent else colors.chipBackground
    val fg = if (active) colors.onAccent else colors.onSurface
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

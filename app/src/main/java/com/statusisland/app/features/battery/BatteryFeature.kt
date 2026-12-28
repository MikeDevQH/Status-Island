package com.statusisland.app.features.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.statusisland.app.R
import com.statusisland.app.core.model.DynamicColorMode
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.ui.theme.LocalIslandColors
import com.statusisland.app.core.ui.theme.contrastOn
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandFeatureModule
import com.statusisland.app.island.IslandFeatureRenderer
import com.statusisland.app.island.IslandPayload
import com.statusisland.app.island.IslandPriority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.sin

data class BatteryPayload(
    val percentage: Int,
    val isCharging: Boolean,
    val isFull: Boolean,
    @param:StringRes val chargeSourceRes: Int,
    val temperatureCelsius: Float,
    val voltageVolts: Float,
    val estimatedWatts: Float?,
    val timeRemainingMinutes: Int?,
    @param:StringRes val healthLabelRes: Int,
    val isPlugBurst: Boolean,
) : IslandPayload

class BatteryFeatureModule(
    private val context: Context,
    private val settingsState: StateFlow<IslandSettings>,
) : IslandFeatureModule {

    override val featureId: FeatureId = FeatureId.BATTERY

    private val _events = MutableStateFlow<List<IslandEvent>>(emptyList())
    override val events: StateFlow<List<IslandEvent>> = _events.asStateFlow()

    private val _batteryState = MutableStateFlow<BatteryPayload?>(null)
    val batteryState: StateFlow<BatteryPayload?> = _batteryState.asStateFlow()

    private val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager

    private var isStarted = false
    private var wasCharging: Boolean? = null
    private var chargingSessionTimestampMs: Long = 0L

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            intent ?: return
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> handleBatteryIntent(intent, forceNewSession = false)
                Intent.ACTION_POWER_CONNECTED -> {
                    val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    if (sticky != null) handleBatteryIntent(sticky, forceNewSession = true)
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    if (sticky != null) handleBatteryIntent(sticky, forceNewSession = false)
                }
            }
        }
    }

    override fun start() {
        if (isStarted) return
        isStarted = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        val sticky = ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        if (sticky != null) {
            handleBatteryIntent(sticky, forceNewSession = false)
        }
    }

    override fun stop() {
        if (!isStarted) return
        isStarted = false
        runCatching { context.unregisterReceiver(receiver) }
        wasCharging = null
        chargingSessionTimestampMs = 0L
        _events.value = emptyList()
    }

    private fun handleBatteryIntent(intent: Intent, forceNewSession: Boolean) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 0

        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val isFull = status == BatteryManager.BATTERY_STATUS_FULL

        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val sourceRes = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> R.string.battery_source_ac
            BatteryManager.BATTERY_PLUGGED_USB -> R.string.battery_source_usb
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> R.string.battery_source_wireless
            else -> if (isCharging) R.string.battery_source_charging else R.string.battery_source_on_battery
        }

        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        val voltageVolts = voltageMv / 1000f
        val healthCode = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)
        val healthRes = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> R.string.battery_health_good
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> R.string.battery_health_overheat
            BatteryManager.BATTERY_HEALTH_DEAD -> R.string.battery_health_degraded
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> R.string.battery_health_overvoltage
            BatteryManager.BATTERY_HEALTH_COLD -> R.string.battery_health_cold
            else -> R.string.battery_health_normal
        }

        // Estimate charging power in watts when hardware exposes current microamps
        val currentUa = runCatching {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        }.getOrDefault(Int.MIN_VALUE)
        val estimatedWatts = if (
            isCharging &&
            currentUa != Int.MIN_VALUE &&
            currentUa != 0 &&
            voltageVolts > 0f
        ) {
            val amps = abs(currentUa) / 1_000_000f
            // Guard against OEMs reporting milliamps instead of microamps
            val normalizedAmps = if (amps < 0.05f) abs(currentUa) / 1_000f else amps
            val watts = normalizedAmps * voltageVolts
            if (watts in 0.5f..150f) watts else null
        } else {
            null
        }

        val timeRemainingMinutes = if (isCharging && !isFull && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val ms = runCatching { batteryManager?.computeChargeTimeRemaining() ?: -1L }.getOrDefault(-1L)
            if (ms > 0L) (ms / 60_000L).toInt().coerceAtLeast(1) else null
        } else {
            null
        }

        val now = System.currentTimeMillis()
        val transitionedToCharging = wasCharging == false && isCharging
        val isNewPlugEvent = forceNewSession || transitionedToCharging
        if (isNewPlugEvent || (isCharging && chargingSessionTimestampMs == 0L)) {
            chargingSessionTimestampMs = now
        }
        wasCharging = isCharging

        val keepPersistent = settingsState.value.showChargingPulse
        val usePerAppColors = settingsState.value.dynamicColorMode == DynamicColorMode.PER_APP
        val chargingRingColor = if (usePerAppColors) 0xFF4ADE80L else null
        val lowRingColor = if (usePerAppColors) 0xFFEF4444L else null
        val payload = BatteryPayload(
            percentage = pct,
            isCharging = isCharging,
            isFull = isFull,
            chargeSourceRes = sourceRes,
            temperatureCelsius = tempTenths / 10f,
            voltageVolts = voltageVolts,
            estimatedWatts = estimatedWatts,
            timeRemainingMinutes = timeRemainingMinutes,
            healthLabelRes = healthRes,
            isPlugBurst = isNewPlugEvent,
        )
        _batteryState.value = payload

        when {
            isCharging && keepPersistent -> {
                _events.value = listOf(
                    IslandEvent(
                        id = "battery_charging",
                        featureId = FeatureId.BATTERY,
                        priority = if (isNewPlugEvent) IslandPriority.HIGH else IslandPriority.LOW,
                        timestampMs = chargingSessionTimestampMs,
                        isOngoing = true,
                        isTransientAlert = false,
                        collapsedProgress = pct / 100f,
                        collapsedProgressColorArgb = chargingRingColor,
                        payload = payload,
                    ),
                )
            }
            isCharging && isNewPlugEvent -> {
                _events.value = listOf(
                    IslandEvent(
                        id = "battery_charging_pulse",
                        featureId = FeatureId.BATTERY,
                        priority = IslandPriority.HIGH,
                        timestampMs = now,
                        isOngoing = false,
                        expiresAtMs = now + settingsState.value.eventDisplayDurationMs,
                        isTransientAlert = true,
                        collapsedProgress = pct / 100f,
                        collapsedProgressColorArgb = chargingRingColor,
                        payload = payload,
                    ),
                )
            }
            isCharging -> {
                // Non-persistent mode: keep any active plug pulse until it expires; do not re-pin
                val existingPulse = _events.value.firstOrNull {
                    it.id == "battery_charging_pulse" && (it.expiresAtMs == null || it.expiresAtMs > now)
                }
                _events.value = if (existingPulse != null) {
                    listOf(
                        existingPulse.copy(
                            collapsedProgress = pct / 100f,
                            collapsedProgressColorArgb = chargingRingColor,
                            payload = payload,
                        ),
                    )
                } else {
                    emptyList()
                }
            }
            pct <= 15 -> {
                chargingSessionTimestampMs = 0L
                _events.value = listOf(
                    IslandEvent(
                        id = "battery_low",
                        featureId = FeatureId.BATTERY,
                        priority = IslandPriority.HIGH,
                        timestampMs = now,
                        isOngoing = false,
                        expiresAtMs = now + settingsState.value.eventDisplayDurationMs,
                        isTransientAlert = true,
                        collapsedProgress = pct / 100f,
                        collapsedProgressColorArgb = lowRingColor,
                        payload = payload,
                    ),
                )
            }
            else -> {
                chargingSessionTimestampMs = 0L
                _events.value = emptyList()
            }
        }
    }
}

class BatteryFeatureRenderer : IslandFeatureRenderer {
    override val featureId: FeatureId = FeatureId.BATTERY

    @Composable
    override fun CompactLeading(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? BatteryPayload ?: return
        val colors = LocalIslandColors.current
        val tint = if (settings.dynamicColorMode == DynamicColorMode.PER_APP) {
            if (payload.isCharging) Color(0xFF4ADE80) else Color(0xFFEF4444)
        } else {
            colors.accentOnSurface
        }

        if (payload.isCharging) {
            val infinite = rememberInfiniteTransition(label = "chargeBolt")
            val pulseScale by infinite.animateFloat(
                initialValue = 0.92f,
                targetValue = 1.14f,
                animationSpec = infiniteRepeatable(
                    tween(750, easing = FastOutSlowInEasing),
                    RepeatMode.Reverse,
                ),
                label = "boltScale",
            )
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = stringResource(R.string.battery_charging),
                tint = tint,
                modifier = Modifier
                    .size(settings.iconSizeDp.dp)
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                    },
            )
        } else {
            Icon(
                imageVector = if (payload.percentage <= 15) {
                    Icons.Rounded.BatteryAlert
                } else {
                    Icons.Rounded.BatteryFull
                },
                contentDescription = stringResource(R.string.battery_level),
                tint = tint,
                modifier = Modifier.size(settings.iconSizeDp.dp),
            )
        }
    }

    @Composable
    override fun CompactTrailing(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? BatteryPayload ?: return
        val colors = LocalIslandColors.current
        Text(
            text = "${payload.percentage}%",
            style = TextStyle(fontFeatureSettings = "tnum"),
            color = colors.onSurface,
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
        val payload = event.payload as? BatteryPayload ?: return
        val colors = LocalIslandColors.current
        val chargeFraction = (payload.percentage / 100f).coerceIn(0.05f, 1f)
        val liquidColor = if (settings.dynamicColorMode == DynamicColorMode.PER_APP) {
            when {
                payload.percentage <= 15 && !payload.isCharging -> Color(0xFFEF4444)
                payload.isCharging -> Color(0xFF4ADE80)
                else -> colors.accent
            }
        } else {
            colors.accent
        }
        val textOnLiquid = contrastOn(liquidColor)

        val infinite = rememberInfiniteTransition(label = "liquidWave")
        val wavePhase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2.0).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "wavePhase",
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(106.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surfaceSecondary),
        ) {
            // Animated horizontal liquid charge wave rising across the card
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val fillTopY = h * (1f - chargeFraction * 0.88f)
                val amp = if (payload.isCharging) 7.dp.toPx() else 3.dp.toPx()

                // Secondary subtle crest for depth
                val backPath = Path().apply {
                    moveTo(0f, h)
                    var x = 0f
                    while (x <= w + 12f) {
                        val y = fillTopY + sin((x / w) * Math.PI * 2.0 + wavePhase + 1.4).toFloat() * amp
                        lineTo(x, y)
                        x += 10f
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = backPath,
                    color = liquidColor.copy(alpha = 0.28f),
                )

                // Primary liquid wave fill
                val frontPath = Path().apply {
                    moveTo(0f, h)
                    var x = 0f
                    while (x <= w + 12f) {
                        val y = fillTopY + sin((x / w) * Math.PI * 2.0 + wavePhase).toFloat() * amp
                        lineTo(x, y)
                        x += 10f
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = frontPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            liquidColor.copy(alpha = 0.72f),
                            liquidColor.copy(alpha = 0.90f),
                        ),
                        startY = fillTopY,
                        endY = h,
                    ),
                )
            }

            // Foreground telemetry with automatic crisp contrast over liquid level
            val lowerTextColor = if (chargeFraction > 0.42f) textOnLiquid else colors.onSurface
            val headerTextColor = if (chargeFraction > 0.78f) textOnLiquid else colors.onSurface

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = if (payload.isFull) {
                            stringResource(R.string.battery_full)
                        } else if (payload.isCharging) {
                            stringResource(payload.chargeSourceRes)
                        } else {
                            stringResource(R.string.battery_low)
                        },
                        color = headerTextColor.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )

                    Text(
                        text = "${payload.percentage}%",
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = lowerTextColor,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-1).sp,
                    )

                    Text(
                        text = when {
                            payload.isFull -> stringResource(R.string.battery_ready)
                            payload.timeRemainingMinutes != null ->
                                formatChargeEta(payload.timeRemainingMinutes)
                            payload.isCharging -> stringResource(
                                R.string.battery_health,
                                stringResource(payload.healthLabelRes),
                            )
                            else -> stringResource(R.string.battery_connect_charger)
                        },
                        color = lowerTextColor.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                // Right-side telemetry stack (Voltage / Power / Temp)
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    BatteryMetricBadge(
                        icon = Icons.Rounded.Bolt,
                        value = "%.2f V".format(payload.voltageVolts),
                        textColor = headerTextColor,
                    )
                    if (payload.estimatedWatts != null) {
                        BatteryMetricBadge(
                            icon = Icons.Rounded.Speed,
                            value = "%.1f W".format(payload.estimatedWatts),
                            textColor = lowerTextColor,
                        )
                    }
                    BatteryMetricBadge(
                        icon = Icons.Rounded.DeviceThermostat,
                        value = "%.1f °C".format(payload.temperatureCelsius),
                        textColor = lowerTextColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun BatteryMetricBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    textColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = textColor.copy(alpha = 0.85f),
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = value,
            style = TextStyle(fontFeatureSettings = "tnum"),
            color = textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun formatChargeEta(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) {
        stringResource(R.string.battery_time_remaining_hours, h, m)
    } else {
        stringResource(R.string.battery_time_remaining, m)
    }
}

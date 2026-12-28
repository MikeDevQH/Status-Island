package com.statusisland.app.features.flashlight

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.ui.theme.LocalIslandColors
import com.statusisland.app.R
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandFeatureModule
import com.statusisland.app.island.IslandFeatureRenderer
import com.statusisland.app.island.IslandPayload
import com.statusisland.app.island.IslandPriority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

data class FlashlightPayload(
    val isOn: Boolean,
    val isAvailable: Boolean,
    val strengthLevel: Int,
    val maxStrengthLevel: Int,
    @param:StringRes val errorMessageRes: Int? = null,
) : IslandPayload {
    val supportsStrengthControl: Boolean
        get() = maxStrengthLevel > 1
}

class FlashlightFeatureModule(
    private val context: Context,
) : IslandFeatureModule {

    override val featureId: FeatureId = FeatureId.FLASHLIGHT

    private val _events = MutableStateFlow<List<IslandEvent>>(emptyList())
    override val events: StateFlow<List<IslandEvent>> = _events.asStateFlow()

    private val _state = MutableStateFlow(
        FlashlightPayload(
            isOn = false,
            isAvailable = false,
            strengthLevel = 1,
            maxStrengthLevel = 1,
        ),
    )
    val state: StateFlow<FlashlightPayload> = _state.asStateFlow()

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var torchCameraId: String? = null
    private var maxLevel: Int = 1
    private var isStarted = false
    private var callbackRegistered = false
    private var lastDesiredOn: Boolean? = null

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId != torchCameraId) return
            lastDesiredOn = enabled
            val currentStrength = if (enabled) {
                readCurrentStrength(cameraId)
            } else {
                _state.value.strengthLevel
            }
            updateState(
                _state.value.copy(
                    isOn = enabled,
                    isAvailable = true,
                    strengthLevel = currentStrength,
                    errorMessageRes = null,
                ),
                publishAlways = enabled && isStarted,
            )
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId != torchCameraId) return
            lastDesiredOn = false
            updateState(
                _state.value.copy(
                    isOn = false,
                    isAvailable = false,
                    errorMessageRes = R.string.flashlight_busy,
                ),
                publishAlways = false,
            )
        }

        override fun onTorchStrengthLevelChanged(cameraId: String, newStrengthLevel: Int) {
            if (cameraId != torchCameraId) return
            updateState(
                _state.value.copy(strengthLevel = newStrengthLevel),
                publishAlways = _state.value.isOn && isStarted,
            )
        }
    }

    init {
        discoverTorchCamera()
        ensureCallbackRegistered()
    }

    private fun ensureCallbackRegistered() {
        if (callbackRegistered) return
        discoverTorchCamera()
        runCatching {
            cameraManager?.registerTorchCallback(torchCallback, mainHandler)
            callbackRegistered = true
        }
    }

    override fun start() {
        if (isStarted) return
        isStarted = true
        ensureCallbackRegistered()
        if (_state.value.isOn) {
            updateState(_state.value, publishAlways = true)
        }
    }

    override fun stop() {
        if (!isStarted) return
        isStarted = false
        _events.value = emptyList()
    }

    fun toggle() {
        ensureCallbackRegistered()
        val camId = torchCameraId ?: run {
            publishError(R.string.flashlight_no_flash)
            return
        }
        val currentOn = lastDesiredOn ?: _state.value.isOn
        val targetOn = !currentOn
        runCatching {
            // Always use device default intensity when turning on/off via setTorchMode
            cameraManager?.setTorchMode(camId, targetOn)
            lastDesiredOn = targetOn
            updateState(
                _state.value.copy(
                    isOn = targetOn,
                    isAvailable = true,
                    errorMessageRes = null,
                ),
                publishAlways = targetOn && isStarted,
            )
        }.onFailure {
            publishError(R.string.flashlight_toggle_error)
        }
    }

    fun setStrength(level: Int) {
        ensureCallbackRegistered()
        val camId = torchCameraId ?: return
        val clamped = level.coerceIn(1, maxLevel)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxLevel > 1) {
                cameraManager?.turnOnTorchWithStrengthLevel(camId, clamped)
                lastDesiredOn = true
                updateState(
                    _state.value.copy(isOn = true, strengthLevel = clamped, errorMessageRes = null),
                    publishAlways = isStarted,
                )
            }
        }.onFailure {
            publishError(R.string.flashlight_strength_error)
        }
    }

    private fun discoverTorchCamera() {
        val manager = cameraManager ?: return
        runCatching {
            val candidates = manager.cameraIdList
            var fallbackId: String? = null
            var chosenId: String? = null
            var chosenMax = 1

            for (id in candidates) {
                val chars = manager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                val strengthMax = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                } else {
                    1
                }
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    chosenId = id
                    chosenMax = strengthMax.coerceAtLeast(1)
                    break
                } else if (fallbackId == null) {
                    fallbackId = id
                    chosenMax = strengthMax.coerceAtLeast(1)
                }
            }

            torchCameraId = chosenId ?: fallbackId
            maxLevel = chosenMax
            _state.value = _state.value.copy(
                isAvailable = torchCameraId != null,
                maxStrengthLevel = maxLevel,
                strengthLevel = _state.value.strengthLevel.coerceIn(1, maxLevel),
            )
        }
    }

    private fun readCurrentStrength(cameraId: String): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return 1
        return runCatching {
            cameraManager?.getTorchStrengthLevel(cameraId) ?: 1
        }.getOrDefault(1)
    }

    private fun publishError(@StringRes messageRes: Int) {
        val payload = _state.value.copy(errorMessageRes = messageRes)
        _state.value = payload
        val now = System.currentTimeMillis()
        _events.value = listOf(
            IslandEvent(
                id = "flashlight_error",
                featureId = FeatureId.FLASHLIGHT,
                priority = IslandPriority.MEDIUM,
                timestampMs = now,
                isOngoing = false,
                expiresAtMs = now + 3500L,
                isTransientAlert = true,
                payload = payload,
            ),
        )
    }

    private fun updateState(payload: FlashlightPayload, publishAlways: Boolean) {
        _state.value = payload
        if (publishAlways) {
            _events.value = listOf(
                IslandEvent(
                    id = "flashlight_active",
                    featureId = FeatureId.FLASHLIGHT,
                    priority = IslandPriority.MEDIUM,
                    timestampMs = System.currentTimeMillis(),
                    isOngoing = true,
                    isTransientAlert = false,
                    payload = payload,
                ),
            )
        } else {
            _events.value = emptyList()
        }
    }
}

class FlashlightFeatureRenderer(
    private val module: FlashlightFeatureModule,
) : IslandFeatureRenderer {
    override val featureId: FeatureId = FeatureId.FLASHLIGHT

    @Composable
    override fun CompactLeading(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? FlashlightPayload ?: return
        val colors = LocalIslandColors.current
        Icon(
            imageVector = if (payload.isOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
            contentDescription = stringResource(R.string.flashlight_title),
            tint = if (payload.isOn) colors.accentOnSurface else colors.onSurfaceMuted,
            modifier = Modifier.size(settings.iconSizeDp.dp),
        )
    }

    @Composable
    override fun CompactTrailing(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? FlashlightPayload ?: return
        val colors = LocalIslandColors.current
        val label = when {
            payload.errorMessageRes != null -> stringResource(R.string.flashlight_error)
            payload.isOn && payload.supportsStrengthControl ->
                stringResource(R.string.flashlight_on_strength, payload.strengthLevel, payload.maxStrengthLevel)
            payload.isOn -> stringResource(R.string.flashlight_active)
            else -> stringResource(R.string.flashlight_inactive)
        }
        Text(
            text = label,
            color = if (payload.isOn) colors.accentOnSurface else colors.onSurfaceMuted,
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
        val payload = event.payload as? FlashlightPayload ?: return
        val colors = LocalIslandColors.current

        val percentLabel = if (payload.supportsStrengthControl) {
            val pct = ((payload.strengthLevel.toFloat() / payload.maxStrengthLevel.coerceAtLeast(1)) * 100f).roundToInt()
            stringResource(R.string.flashlight_strength_percent, pct)
        } else if (payload.isOn) {
            stringResource(R.string.flashlight_active)
        } else {
            stringResource(R.string.flashlight_inactive)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.flashlight_title),
                    color = colors.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = payload.errorMessageRes?.let { stringResource(it) } ?: if (!payload.isAvailable) {
                        stringResource(R.string.flashlight_no_flash)
                    } else {
                        percentLabel
                    },
                    color = if (payload.errorMessageRes != null) {
                        colors.accentOnSurface
                    } else {
                        colors.onSurfaceMuted
                    },
                    fontSize = 12.sp,
                )

                if (payload.supportsStrengthControl) {
                    Spacer(modifier = Modifier.height(10.dp))
                    var sliderLevel by remember(payload.strengthLevel) {
                        mutableFloatStateOf(payload.strengthLevel.toFloat())
                    }
                    val fraction = ((sliderLevel - 1f) / (payload.maxStrengthLevel - 1).coerceAtLeast(1))
                        .coerceIn(0f, 1f)

                    StraightIntensityBar(
                        fraction = fraction,
                        steps = payload.maxStrengthLevel,
                        isActive = payload.isOn,
                        activeColor = colors.accent,
                        inactiveColor = colors.chipBackground,
                        thumbColor = colors.onAccent,
                        onFractionChange = { nextFrac ->
                            onInteract()
                            sliderLevel = 1f + nextFrac * (payload.maxStrengthLevel - 1)
                        },
                        onChangeFinished = {
                            module.setStrength(sliderLevel.roundToInt())
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (payload.isOn) colors.accent else colors.chipBackground)
                    .clickable {
                        onInteract()
                        module.toggle()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = stringResource(R.string.flashlight_toggle),
                    tint = if (payload.isOn) colors.onAccent else colors.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun StraightIntensityBar(
    fraction: Float,
    steps: Int,
    isActive: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    thumbColor: Color,
    onFractionChange: (Float) -> Unit,
    onChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onFractionChange(frac)
                    onChangeFinished()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = onChangeFinished,
                    onDragCancel = onChangeFinished,
                ) { change, _ ->
                    change.consume()
                    val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onFractionChange(frac)
                }
            },
    ) {
        val barH = 10.dp.toPx()
        val topY = (size.height - barH) / 2f
        val radius = CornerRadius(barH / 2f, barH / 2f)
        val midY = size.height / 2f

        // Straight pill track
        drawRoundRect(
            color = inactiveColor,
            topLeft = Offset(0f, topY),
            size = Size(size.width, barH),
            cornerRadius = radius,
        )

        // Straight active fill
        val activeW = (size.width * clamped).coerceAtLeast(barH)
        drawRoundRect(
            color = if (isActive) activeColor else activeColor.copy(alpha = 0.45f),
            topLeft = Offset(0f, topY),
            size = Size(activeW.coerceAtMost(size.width), barH),
            cornerRadius = radius,
        )

        // Subtle discrete step ticks when hardware exposes a manageable number of levels
        if (steps in 3..10) {
            for (i in 1 until steps - 1) {
                val tx = size.width * (i.toFloat() / (steps - 1))
                drawCircle(
                    color = if (tx <= activeW) {
                        thumbColor.copy(alpha = 0.35f)
                    } else {
                        activeColor.copy(alpha = 0.25f)
                    },
                    radius = 1.6.dp.toPx(),
                    center = Offset(tx, midY),
                )
            }
        }

        // Crisp knob indicator inside the end of the active fill
        val knobX = (size.width * clamped).coerceIn(barH / 2f, size.width - barH / 2f)
        drawCircle(
            color = thumbColor,
            radius = 3.2.dp.toPx(),
            center = Offset(knobX, midY),
        )
    }
}

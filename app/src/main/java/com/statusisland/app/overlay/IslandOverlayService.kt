package com.statusisland.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.statusisland.app.app.StatusIslandApplication
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.ui.theme.StatusTheme
import com.statusisland.app.features.live.LiveNotificationClassifier
import com.statusisland.app.island.IslandPresentation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class IslandOverlayService : LifecycleService(), SavedStateRegistryOwner, ViewModelStoreOwner {

    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = store

    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var isViewAddedToWm = false
    private var layoutParams: WindowManager.LayoutParams? = null
    private var currentSettings: IslandSettings = IslandSettings()
    private val isLandscapeFlow = MutableStateFlow(false)

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        val app = application as StatusIslandApplication
        val graph = app.graph
        graph.eventManager.start()

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        isLandscapeFlow.value =
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        lifecycleScope.launch {
            // Collect real DataStore settings directly so we never act on a default initialValue
            // or attach an orphaned blank window before persisted preferences are loaded.
            combine(
                graph.settingsRepository.settings,
                graph.liveDraftOverride,
                graph.eventManager.uiState,
                isLandscapeFlow,
            ) { saved, draft, uiState, isLandscape ->
                Triple(draft ?: saved, uiState, isLandscape)
            }.collect { (settings, uiState, isLandscape) ->
                currentSettings = settings
                if (!settings.isIslandEnabled || !Settings.canDrawOverlays(this@IslandOverlayService)) {
                    detachOverlayView()
                    stopSelf()
                    return@collect
                }
                val shouldShow = !(settings.hideInLandscape && isLandscape) &&
                    !uiState.isHiddenByUser &&
                    (uiState.hasActiveEvent || settings.showWhenIdle || uiState.presentation == IslandPresentation.STACKED)
                if (!shouldShow && uiState.presentation != IslandPresentation.COLLAPSED) {
                    graph.eventManager.collapse()
                }
                if (shouldShow) {
                    if (overlayView == null || !isViewAddedToWm) {
                        attachOverlayView(graph)
                    }
                    overlayView?.visibility = View.VISIBLE
                    updateOverlayWindowParams(settings = settings)
                } else {
                    detachOverlayView()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        isLandscapeFlow.value = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    override fun onDestroy() {
        super.onDestroy()
        detachOverlayView()
        store.clear()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlayView(graph: com.statusisland.app.app.AppGraph) {
        val wm = windowManager ?: return
        // Defensively detach any prior view so two overlay windows can never coexist
        detachOverlayView()
        val params = createBaseLayoutParams(currentSettings)
        layoutParams = params

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@IslandOverlayService)
            setViewTreeViewModelStoreOwner(this@IslandOverlayService)
            setViewTreeSavedStateRegistryOwner(this@IslandOverlayService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_OUTSIDE &&
                    currentSettings.tapOutsideToCollapse &&
                    graph.eventManager.uiState.value.presentation != IslandPresentation.COLLAPSED
                ) {
                    graph.eventManager.collapse()
                    return@setOnTouchListener true
                }
                false
            }
            setContent {
                OverlayRoot(graph = graph)
            }
        }

        overlayView = composeView
        runCatching {
            wm.addView(composeView, params)
            isViewAddedToWm = true
        }.onFailure {
            overlayView = null
            isViewAddedToWm = false
            stopSelf()
        }
    }

    @Composable
    private fun OverlayRoot(graph: com.statusisland.app.app.AppGraph) {
        val settings by graph.effectiveSettings.collectAsStateWithLifecycle()
        val uiState by graph.eventManager.uiState.collectAsStateWithLifecycle()
        val flashState by graph.flashlightModule.state.collectAsStateWithLifecycle()

        val quickActions = remember(flashState.isOn) {
            listOf(
                IslandQuickAction(
                    id = "quick_flashlight",
                    featureId = FeatureId.FLASHLIGHT,
                    label = "Linterna",
                    icon = Icons.Rounded.FlashlightOn,
                    isActive = flashState.isOn,
                    onClick = { graph.flashlightModule.toggle() },
                ),
                IslandQuickAction(
                    id = "quick_recorder",
                    featureId = FeatureId.RECORDER,
                    label = "Grabar",
                    icon = Icons.Rounded.Mic,
                    onClick = {
                        LiveNotificationClassifier.openSystemRecorderApp(this@IslandOverlayService)
                        graph.eventManager.collapse()
                    },
                ),
                IslandQuickAction(
                    id = "quick_timer",
                    featureId = FeatureId.TIMER,
                    label = "Timer",
                    icon = Icons.Rounded.Schedule,
                    onClick = {
                        LiveNotificationClassifier.openSystemClockTimer(this@IslandOverlayService)
                        graph.eventManager.collapse()
                    },
                ),
                IslandQuickAction(
                    id = "quick_stopwatch",
                    featureId = FeatureId.STOPWATCH,
                    label = "Crono",
                    icon = Icons.Rounded.Timer,
                    onClick = {
                        LiveNotificationClassifier.openSystemClockApp(this@IslandOverlayService)
                        graph.eventManager.collapse()
                    },
                ),
                IslandQuickAction(
                    id = "quick_volume",
                    featureId = FeatureId.VOLUME,
                    label = "Volumen",
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    onClick = {
                        graph.volumeModule.showCurrentInIsland()
                        graph.eventManager.collapse()
                    },
                ),
            )
        }

        val shouldRender = !uiState.isHiddenByUser &&
            (uiState.hasActiveEvent || settings.showWhenIdle || uiState.presentation == IslandPresentation.STACKED)
        if (!shouldRender) return

        StatusTheme(accentColor = Color(settings.accentColorArgb)) {
            val isOpen = uiState.presentation != IslandPresentation.COLLAPSED &&
                (uiState.hasActiveEvent || uiState.presentation == IslandPresentation.STACKED)
            val outerInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .wrapContentSize(Alignment.TopCenter)
                    .then(
                        if (isOpen && settings.tapOutsideToCollapse) {
                            Modifier.clickable(
                                interactionSource = outerInteraction,
                                indication = null,
                                onClick = { graph.eventManager.collapse() },
                            )
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                StatusIslandContainer(
                    uiState = uiState,
                    settings = settings,
                    registry = graph.featureRegistry,
                    quickActions = quickActions,
                    onToggleExpand = { graph.eventManager.toggleExpanded() },
                    onOpenStack = { graph.eventManager.openStack() },
                    onCollapse = { graph.eventManager.collapse() },
                    onHideIsland = { graph.eventManager.hideTemporarily() },
                    onInteract = { graph.eventManager.notifyInteraction() },
                    onNextEvent = { graph.eventManager.selectNextEvent() },
                    onPreviousEvent = { graph.eventManager.selectPreviousEvent() },
                    onSelectEvent = { id ->
                        if (uiState.presentation == IslandPresentation.STACKED) {
                            graph.eventManager.selectEventAndExpand(id)
                        } else {
                            graph.eventManager.selectEvent(id)
                        }
                    },
                )
            }
        }
    }

    private fun createBaseLayoutParams(settings: IslandSettings): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            windowAnimations = 0
            x = (settings.horizontalOffsetDp * resources.displayMetrics.density).roundToInt()
            y = computeTopOffsetPx(settings)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun updateOverlayWindowParams(settings: IslandSettings) {
        val wm = windowManager ?: return
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val targetY = computeTopOffsetPx(settings)
        val targetX = (settings.horizontalOffsetDp * resources.displayMetrics.density).roundToInt()

        // Keep width & height WRAP_CONTENT ALWAYS — zero delayed resize jumps or sideways shift!
        if (params.x != targetX ||
            params.y != targetY ||
            params.width != WindowManager.LayoutParams.WRAP_CONTENT ||
            params.height != WindowManager.LayoutParams.WRAP_CONTENT
        ) {
            params.x = targetX
            params.y = targetY
            params.width = WindowManager.LayoutParams.WRAP_CONTENT
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            runCatching {
                if (isViewAddedToWm) {
                    wm.updateViewLayout(view, params)
                }
            }
        }
    }

    /**
     * Respects display cutout / status bar inset and combines it with the user's vertical offset.
     */
    private fun computeTopOffsetPx(settings: IslandSettings): Int {
        val density = resources.displayMetrics.density
        val userOffsetPx = (settings.verticalOffsetDp * density).roundToInt()

        val safeTopPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager?.currentWindowMetrics
            val insets = metrics?.windowInsets?.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout(),
            )
            val cutoutTop = metrics?.windowInsets?.displayCutout?.safeInsetTop ?: 0
            val statusTop = insets?.top ?: 0
            if (cutoutTop > 0) {
                (cutoutTop * 0.25f).roundToInt()
            } else {
                (statusTop * 0.35f).roundToInt()
            }
        } else {
            val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
            val statusHeight = if (resId > 0) resources.getDimensionPixelSize(resId) else (24 * density).roundToInt()
            (statusHeight * 0.25f).roundToInt()
        }

        return (safeTopPx + userOffsetPx).coerceAtLeast(0)
    }

    private fun detachOverlayView() {
        val view = overlayView ?: return
        if (isViewAddedToWm) {
            runCatching {
                windowManager?.removeViewImmediate(view)
            }
        }
        overlayView = null
        isViewAddedToWm = false
    }

    companion object {
        const val ACTION_STOP = "com.statusisland.app.ACTION_STOP_OVERLAY"

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, IslandOverlayService::class.java)
            runCatching {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, IslandOverlayService::class.java))
        }
    }
}

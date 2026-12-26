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
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.statusisland.app.events.IslandUiState
import com.statusisland.app.features.live.LiveNotificationClassifier
import com.statusisland.app.island.IslandPresentation
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    private var collapsedView: ComposeView? = null
    private var isCollapsedAdded = false
    private var collapsedParams: WindowManager.LayoutParams? = null
    private var openView: ComposeView? = null
    private var isOpenAdded = false
    private var openParams: WindowManager.LayoutParams? = null
    private var currentSettings: IslandSettings = IslandSettings()
    private val isLandscapeFlow = MutableStateFlow(false)
    private val openTargetVisibleFlow = MutableStateFlow(false)
    private val lastOpenUiStateFlow = MutableStateFlow<IslandUiState?>(null)
    private var closeSafetyJob: Job? = null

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
                    detachAllViews()
                    stopSelf()
                    return@collect
                }
                val shouldShow = !(settings.hideInLandscape && isLandscape) &&
                    !uiState.isHiddenByUser &&
                    (uiState.hasActiveEvent || settings.showWhenIdle || uiState.presentation == IslandPresentation.STACKED)
                if (!shouldShow && uiState.presentation != IslandPresentation.COLLAPSED) {
                    graph.eventManager.collapse()
                }
                val shouldShowOpen = shouldShow &&
                    uiState.presentation != IslandPresentation.COLLAPSED &&
                    (uiState.hasActiveEvent || uiState.presentation == IslandPresentation.STACKED)
                if (shouldShow) {
                    if (collapsedView == null || !isCollapsedAdded) {
                        attachCollapsedView(graph)
                    }
                    // Keep collapsed window INVISIBLE (never removed/resized!) while the fixed-width
                    // open window is on top so WindowManager never runs a sideways move animation.
                    collapsedView?.visibility = if (shouldShowOpen) View.INVISIBLE else View.VISIBLE
                    updateWindowPosition(collapsedView, collapsedParams, isCollapsedAdded, settings, fixedWidthPx = null)

                    if (shouldShowOpen) {
                        closeSafetyJob?.cancel()
                        closeSafetyJob = null
                        lastOpenUiStateFlow.value = uiState
                        openTargetVisibleFlow.value = true
                        if (openView == null || !isOpenAdded) {
                            attachOpenView(graph)
                        }
                        openView?.visibility = View.VISIBLE
                        updateWindowPosition(
                            openView,
                            openParams,
                            isOpenAdded,
                            settings,
                            fixedWidthPx = openWindowWidthPx(),
                        )
                    } else if (isOpenAdded && lastOpenUiStateFlow.value != null) {
                        // Animate collapse smoothly before detaching openView
                        if (openTargetVisibleFlow.value) {
                            openTargetVisibleFlow.value = false
                            closeSafetyJob?.cancel()
                            val timeoutMs = settings.effectiveCollapseDurationMs.toLong() + 200L
                            closeSafetyJob = lifecycleScope.launch {
                                delay(timeoutMs)
                                finalizeOpenClose()
                            }
                        }
                    } else {
                        detachOpenView()
                    }
                } else {
                    detachAllViews()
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
        detachAllViews()
        store.clear()
    }

    private fun openWindowWidthPx(): Int {
        val density = resources.displayMetrics.density
        val desiredPx = (362f * density).roundToInt()
        return minOf(resources.displayMetrics.widthPixels, desiredPx)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachCollapsedView(graph: com.statusisland.app.app.AppGraph) {
        val wm = windowManager ?: return
        detachCollapsedView()
        val params = createBaseLayoutParams(currentSettings, fixedWidthPx = null)
        collapsedParams = params

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@IslandOverlayService)
            setViewTreeViewModelStoreOwner(this@IslandOverlayService)
            setViewTreeSavedStateRegistryOwner(this@IslandOverlayService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                OverlayRoot(graph = graph, renderSlot = IslandRenderSlot.COLLAPSED_ONLY)
            }
        }

        collapsedView = composeView
        runCatching {
            wm.addView(composeView, params)
            isCollapsedAdded = true
        }.onFailure {
            collapsedView = null
            isCollapsedAdded = false
            stopSelf()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOpenView(graph: com.statusisland.app.app.AppGraph) {
        val wm = windowManager ?: return
        detachOpenView()
        val params = createBaseLayoutParams(currentSettings, fixedWidthPx = openWindowWidthPx())
        openParams = params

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
                OverlayRoot(graph = graph, renderSlot = IslandRenderSlot.OPEN_ONLY)
            }
        }

        openView = composeView
        runCatching {
            wm.addView(composeView, params)
            isOpenAdded = true
        }.onFailure {
            openView = null
            isOpenAdded = false
        }
    }

    @Composable
    private fun OverlayRoot(
        graph: com.statusisland.app.app.AppGraph,
        renderSlot: IslandRenderSlot,
    ) {
        val settings by graph.effectiveSettings.collectAsStateWithLifecycle()
        val liveUiState by graph.eventManager.uiState.collectAsStateWithLifecycle()
        val openTargetVisible by openTargetVisibleFlow.collectAsStateWithLifecycle()
        val lastOpenUiState by lastOpenUiStateFlow.collectAsStateWithLifecycle()
        val flashState by graph.flashlightModule.state.collectAsStateWithLifecycle()
        val isOpenSlot = renderSlot == IslandRenderSlot.OPEN_ONLY
        val uiState = if (isOpenSlot && !openTargetVisible && lastOpenUiState != null) {
            lastOpenUiState!!
        } else {
            liveUiState
        }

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
                        LiveNotificationClassifier.openSystemClockStopwatch(this@IslandOverlayService)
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

        val shouldRender = !uiState.isHiddenByUser && if (isOpenSlot) {
            (uiState.presentation != IslandPresentation.COLLAPSED || lastOpenUiState != null) &&
                (uiState.hasActiveEvent || uiState.presentation == IslandPresentation.STACKED)
        } else {
            uiState.hasActiveEvent || settings.showWhenIdle || uiState.presentation == IslandPresentation.STACKED
        }
        if (!shouldRender) return

        StatusTheme(accentColor = Color(settings.accentColorArgb)) {
            val outerInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .then(
                        if (isOpenSlot) {
                            Modifier.fillMaxWidth()
                        } else {
                            Modifier.wrapContentSize(Alignment.TopCenter)
                        },
                    )
                    .then(
                        if (isOpenSlot && settings.tapOutsideToCollapse) {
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
                    renderSlot = renderSlot,
                    isOpenTargetVisible = if (isOpenSlot) openTargetVisible else true,
                    onCloseAnimationFinished = if (isOpenSlot) {
                        { finalizeOpenClose() }
                    } else {
                        null
                    },
                    onToggleExpand = { graph.eventManager.toggleExpanded() },
                    onOpenStack = { graph.eventManager.openStack() },
                    onCollapse = { graph.eventManager.collapse() },
                    onDismissEvent = { id -> graph.eventManager.dismissEvent(id) },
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

    private fun createBaseLayoutParams(
        settings: IslandSettings,
        fixedWidthPx: Int?,
    ): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

        return WindowManager.LayoutParams(
            fixedWidthPx ?: WindowManager.LayoutParams.WRAP_CONTENT,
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

    private fun updateWindowPosition(
        view: ComposeView?,
        params: WindowManager.LayoutParams?,
        isAdded: Boolean,
        settings: IslandSettings,
        fixedWidthPx: Int?,
    ) {
        val wm = windowManager ?: return
        if (view == null || params == null || !isAdded) return
        val targetY = computeTopOffsetPx(settings)
        val targetX = (settings.horizontalOffsetDp * resources.displayMetrics.density).roundToInt()
        val targetWidth = fixedWidthPx ?: WindowManager.LayoutParams.WRAP_CONTENT

        if (params.x != targetX ||
            params.y != targetY ||
            params.width != targetWidth ||
            params.height != WindowManager.LayoutParams.WRAP_CONTENT
        ) {
            params.x = targetX
            params.y = targetY
            params.width = targetWidth
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            runCatching {
                wm.updateViewLayout(view, params)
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

    private fun detachCollapsedView() {
        val view = collapsedView ?: return
        if (isCollapsedAdded) {
            runCatching {
                windowManager?.removeViewImmediate(view)
            }
        }
        collapsedView = null
        collapsedParams = null
        isCollapsedAdded = false
    }

    private fun finalizeOpenClose() {
        closeSafetyJob?.cancel()
        closeSafetyJob = null
        openTargetVisibleFlow.value = false
        lastOpenUiStateFlow.value = null
        detachOpenView()
        if (collapsedView != null && isCollapsedAdded) {
            collapsedView?.visibility = View.VISIBLE
        }
    }

    private fun detachOpenView() {
        closeSafetyJob?.cancel()
        closeSafetyJob = null
        val view = openView ?: return
        if (isOpenAdded) {
            runCatching {
                windowManager?.removeViewImmediate(view)
            }
        }
        openView = null
        openParams = null
        isOpenAdded = false
        openTargetVisibleFlow.value = false
        lastOpenUiStateFlow.value = null
    }

    private fun detachAllViews() {
        detachOpenView()
        detachCollapsedView()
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

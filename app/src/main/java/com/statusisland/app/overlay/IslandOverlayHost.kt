package com.statusisland.app.overlay

import android.annotation.SuppressLint
import android.content.Context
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.statusisland.app.app.AppGraph
import com.statusisland.app.core.locale.AppLanguage
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.ui.theme.StatusTheme
import com.statusisland.app.R
import com.statusisland.app.events.IslandUiState
import com.statusisland.app.features.live.LiveNotificationClassifier
import com.statusisland.app.island.IslandPresentation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Shared dual-window Compose overlay controller reused by both:
 * - [IslandOverlayService] (`TYPE_APPLICATION_OVERLAY`, default mode)
 * - [StatusAccessibilityOverlayService] (`TYPE_ACCESSIBILITY_OVERLAY`, optional top-edge mode above status bar)
 *
 * Only ONE host actively renders at a time so two overlay windows can never coexist.
 */
internal class IslandOverlayHost(
    private val context: Context,
    private val graph: AppGraph,
    private val scope: CoroutineScope,
    private val lifecycleOwner: LifecycleOwner,
    private val viewModelStoreOwner: ViewModelStoreOwner,
    private val savedStateRegistryOwner: SavedStateRegistryOwner,
    private val windowType: Int,
    private val onShouldStopSelf: () -> Unit = {},
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var collapsedView: ComposeView? = null
    private var isCollapsedAdded = false
    private var collapsedParams: WindowManager.LayoutParams? = null
    private var openView: ComposeView? = null
    private var isOpenAdded = false
    private var openParams: WindowManager.LayoutParams? = null

    private var currentSettings: IslandSettings = IslandSettings()
    private var lastWasDockedFlush: Boolean = false
    private val isLandscapeFlow = MutableStateFlow(
        context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
    )
    private val openTargetVisibleFlow = MutableStateFlow(false)
    private val lastOpenUiStateFlow = MutableStateFlow<IslandUiState?>(null)
    private var collectJob: Job? = null
    private var closeSafetyJob: Job? = null

    private val isAccessibilityHost: Boolean
        get() = windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY

    fun start() {
        if (collectJob != null) return
        graph.eventManager.start()

        collectJob = scope.launch {
            combine(
                graph.settingsRepository.settings,
                graph.liveDraftOverride,
                graph.eventManager.uiState,
                isLandscapeFlow,
                StatusAccessibilityOverlayService.isConnected,
            ) { saved, draft, uiState, isLandscape, accessibilityConnected ->
                HostSnapshot(
                    settings = draft ?: saved,
                    uiState = uiState,
                    isLandscape = isLandscape,
                    accessibilityConnected = accessibilityConnected,
                )
            }.collect { snap ->
                val settings = snap.settings
                val uiState = snap.uiState
                currentSettings = settings

                if (!settings.isIslandEnabled) {
                    detachAllViews()
                    if (!isAccessibilityHost) onShouldStopSelf()
                    return@collect
                }

                // Arbitrate single owner: Accessibility host owns rendering when user wants
                // docked top-edge mode AND the Accessibility service is connected.
                val accessibilityOwns = settings.dockToTopEdge && snap.accessibilityConnected
                val isOwner = if (isAccessibilityHost) accessibilityOwns else !accessibilityOwns
                if (!isOwner) {
                    detachAllViews()
                    return@collect
                }

                if (!isAccessibilityHost && !Settings.canDrawOverlays(context)) {
                    detachAllViews()
                    onShouldStopSelf()
                    return@collect
                }

                val shouldShow = !(settings.hideInLandscape && snap.isLandscape) &&
                    !uiState.isHiddenByUser &&
                    (uiState.hasActiveEvent || settings.showWhenIdle || uiState.presentation == IslandPresentation.STACKED)

                if (!shouldShow && uiState.presentation != IslandPresentation.COLLAPSED) {
                    graph.eventManager.collapse()
                }

                val shouldShowOpen = shouldShow &&
                    uiState.presentation != IslandPresentation.COLLAPSED &&
                    (uiState.hasActiveEvent || uiState.presentation == IslandPresentation.STACKED)

                if (shouldShow) {
                    val isDockedFlushNow = isAccessibilityHost && settings.dockToTopEdge
                    // When switching between floating and top-docked modes on the accessibility host,
                    // recreate the window cleanly so OEM input/touch regions always refresh at y = 0.
                    if (isAccessibilityHost && isCollapsedAdded && lastWasDockedFlush != isDockedFlushNow) {
                        detachAllViews()
                    }
                    lastWasDockedFlush = isDockedFlushNow

                    if (collapsedView == null || !isCollapsedAdded) {
                        attachCollapsedView()
                    }
                    // Keep collapsed window INVISIBLE (never removed/resized!) while the fixed-width
                    // open window is on top so WindowManager never runs a sideways move animation.
                    collapsedView?.visibility = if (shouldShowOpen) View.INVISIBLE else View.VISIBLE
                    updateWindowPosition(
                        view = collapsedView,
                        params = collapsedParams,
                        isAdded = isCollapsedAdded,
                        settings = settings,
                        fixedWidthPx = null,
                        isOpenSlot = false,
                    )

                    if (shouldShowOpen) {
                        closeSafetyJob?.cancel()
                        closeSafetyJob = null
                        lastOpenUiStateFlow.value = uiState
                        openTargetVisibleFlow.value = true
                        if (openView == null || !isOpenAdded) {
                            attachOpenView()
                        }
                        openView?.visibility = View.VISIBLE
                        updateWindowPosition(
                            view = openView,
                            params = openParams,
                            isAdded = isOpenAdded,
                            settings = settings,
                            fixedWidthPx = openWindowWidthPx(),
                            isOpenSlot = true,
                        )
                    } else if (isOpenAdded && lastOpenUiStateFlow.value != null) {
                        // Animate collapse smoothly before detaching openView
                        if (openTargetVisibleFlow.value) {
                            openTargetVisibleFlow.value = false
                            closeSafetyJob?.cancel()
                            val timeoutMs = settings.effectiveCollapseDurationMs.toLong() + 200L
                            closeSafetyJob = scope.launch {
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

    fun onConfigurationChanged(newConfig: Configuration) {
        isLandscapeFlow.value = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    fun stop() {
        collectJob?.cancel()
        collectJob = null
        detachAllViews()
    }

    private fun openWindowWidthPx(): Int {
        val density = context.resources.displayMetrics.density
        val desiredPx = (362f * density).roundToInt()
        return minOf(context.resources.displayMetrics.widthPixels, desiredPx)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachCollapsedView() {
        detachCollapsedView()
        val params = createBaseLayoutParams(currentSettings, fixedWidthPx = null, isOpenSlot = false)
        collapsedParams = params

        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(viewModelStoreOwner)
            setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                OverlayRoot(renderSlot = IslandRenderSlot.COLLAPSED_ONLY)
            }
        }

        collapsedView = composeView
        runCatching {
            windowManager.addView(composeView, params)
            isCollapsedAdded = true
        }.onFailure {
            collapsedView = null
            isCollapsedAdded = false
            if (isAccessibilityHost) {
                StatusAccessibilityOverlayService.reportAttachFailure()
            } else {
                onShouldStopSelf()
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOpenView() {
        detachOpenView()
        val params = createBaseLayoutParams(
            currentSettings,
            fixedWidthPx = openWindowWidthPx(),
            isOpenSlot = true,
        )
        openParams = params

        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(viewModelStoreOwner)
            setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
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
                OverlayRoot(renderSlot = IslandRenderSlot.OPEN_ONLY)
            }
        }

        openView = composeView
        runCatching {
            windowManager.addView(composeView, params)
            isOpenAdded = true
        }.onFailure {
            openView = null
            isOpenAdded = false
            if (isAccessibilityHost) {
                StatusAccessibilityOverlayService.reportAttachFailure()
            }
        }
    }

    @Composable
    private fun OverlayRoot(renderSlot: IslandRenderSlot) {
        val appLanguageTag by graph.appLanguageTag.collectAsStateWithLifecycle()
        val localizedContext = remember(context, appLanguageTag) {
            AppLanguage.localizedContext(context, appLanguageTag)
        }
        val localizedConfiguration = remember(localizedContext) {
            localizedContext.resources.configuration
        }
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

        val quickActions = remember(flashState.isOn, localizedContext) {
            listOf(
                IslandQuickAction(
                    id = "quick_flashlight",
                    featureId = FeatureId.FLASHLIGHT,
                    label = localizedContext.getString(R.string.quick_action_flashlight),
                    icon = Icons.Rounded.FlashlightOn,
                    isActive = flashState.isOn,
                    onClick = { graph.flashlightModule.toggle() },
                ),
                IslandQuickAction(
                    id = "quick_recorder",
                    featureId = FeatureId.RECORDER,
                    label = localizedContext.getString(R.string.quick_action_record),
                    icon = Icons.Rounded.Mic,
                    onClick = {
                        LiveNotificationClassifier.openSystemRecorderApp(context)
                        graph.eventManager.collapse()
                    },
                ),
                IslandQuickAction(
                    id = "quick_timer",
                    featureId = FeatureId.TIMER,
                    label = localizedContext.getString(R.string.quick_action_timer),
                    icon = Icons.Rounded.Schedule,
                    onClick = {
                        LiveNotificationClassifier.openSystemClockTimer(context)
                        graph.eventManager.collapse()
                    },
                ),
                IslandQuickAction(
                    id = "quick_stopwatch",
                    featureId = FeatureId.STOPWATCH,
                    label = localizedContext.getString(R.string.quick_action_stopwatch),
                    icon = Icons.Rounded.Timer,
                    onClick = {
                        LiveNotificationClassifier.openSystemClockStopwatch(context)
                        graph.eventManager.collapse()
                    },
                ),
                IslandQuickAction(
                    id = "quick_volume",
                    featureId = FeatureId.VOLUME,
                    label = localizedContext.getString(R.string.quick_action_volume),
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

        CompositionLocalProvider(
            LocalContext provides localizedContext,
            LocalConfiguration provides localizedConfiguration,
        ) {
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
                        .padding(
                            start = 6.dp,
                            end = 6.dp,
                            top = if (!isOpenSlot && isAccessibilityHost && settings.dockToTopEdge) 0.dp else 4.dp,
                            bottom = 4.dp,
                        ),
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
    }

    private fun createBaseLayoutParams(
        settings: IslandSettings,
        fixedWidthPx: Int?,
        isOpenSlot: Boolean,
    ): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

        return WindowManager.LayoutParams(
            fixedWidthPx ?: WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            windowAnimations = 0
            x = (settings.horizontalOffsetDp * context.resources.displayMetrics.density).roundToInt()
            y = computeTopOffsetPx(settings, isOpenSlot = isOpenSlot)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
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
        isOpenSlot: Boolean,
    ) {
        if (view == null || params == null || !isAdded) return
        val targetY = computeTopOffsetPx(settings, isOpenSlot = isOpenSlot)
        val targetX = (settings.horizontalOffsetDp * context.resources.displayMetrics.density).roundToInt()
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
                windowManager.updateViewLayout(view, params)
            }
        }
    }

    private fun computeTopOffsetPx(
        settings: IslandSettings,
        isOpenSlot: Boolean,
    ): Int {
        // ONLY flush the collapsed pill to physical y = 0 on the Accessibility overlay layer!
        // Standard TYPE_APPLICATION_OVERLAY sits UNDER the status bar, so y = 0 there
        // gets covered by notifications and loses touch input completely.
        // When expanded or stacked (isOpenSlot), always float cleanly below the top edge
        // just like undocked mode.
        if (!isOpenSlot && isAccessibilityHost && settings.dockToTopEdge) return 0

        val density = context.resources.displayMetrics.density
        val userOffsetPx = (settings.verticalOffsetDp * density).roundToInt()

        val safeTopPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout(),
            )
            val cutoutTop = metrics.windowInsets.displayCutout?.safeInsetTop ?: 0
            val statusTop = insets.top
            if (cutoutTop > 0) {
                (cutoutTop * 0.25f).roundToInt()
            } else {
                (statusTop * 0.35f).roundToInt()
            }
        } else {
            val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
            val statusHeight = if (resId > 0) {
                context.resources.getDimensionPixelSize(resId)
            } else {
                (24 * density).roundToInt()
            }
            (statusHeight * 0.25f).roundToInt()
        }

        val baseOffset = (safeTopPx + userOffsetPx).coerceAtLeast(0)
        return if (isOpenSlot && settings.dockToTopEdge) {
            maxOf(baseOffset, (6f * density).roundToInt())
        } else {
            baseOffset
        }
    }

    private fun detachCollapsedView() {
        val view = collapsedView ?: return
        if (isCollapsedAdded) {
            runCatching { windowManager.removeViewImmediate(view) }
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
            runCatching { windowManager.removeViewImmediate(view) }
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

    private data class HostSnapshot(
        val settings: IslandSettings,
        val uiState: IslandUiState,
        val isLandscape: Boolean,
        val accessibilityConnected: Boolean,
    )
}

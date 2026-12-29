package com.statusisland.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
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
    private val displayRotationFlow = MutableStateFlow(readDisplayRotation())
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
                displayRotationFlow,
                StatusAccessibilityOverlayService.isConnected,
            ) { values ->
                @Suppress("UNCHECKED_CAST")
                val saved = values[0] as IslandSettings
                val draft = values[1] as IslandSettings?
                val uiState = values[2] as IslandUiState
                val isLandscape = values[3] as Boolean
                val accessibilityConnected = values[5] as Boolean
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
                    // recreate the windows cleanly so OEM input/touch regions always refresh at y = 0.
                    if (isAccessibilityHost && isCollapsedAdded && lastWasDockedFlush != isDockedFlushNow) {
                        detachAllViews()
                    }
                    lastWasDockedFlush = isDockedFlushNow

                    if (collapsedView == null || !isCollapsedAdded) {
                        attachCollapsedView()
                    }
                    // Pre-attach the fixed-width open window as View.GONE so swipe-down / expand
                    // opens instantly without WindowManager.addView IPC lag or cold Compose init.
                    if (openView == null || !isOpenAdded) {
                        attachOpenView(initialVisibility = if (shouldShowOpen) View.VISIBLE else View.GONE)
                    }

                    updateWindowPosition(
                        view = collapsedView,
                        params = collapsedParams,
                        isAdded = isCollapsedAdded,
                        settings = settings,
                        fixedWidthPx = null,
                        isOpenSlot = false,
                    )

                    if (shouldShowOpen) {
                        if (isOpenAdded) {
                            closeSafetyJob?.cancel()
                            closeSafetyJob = null
                            lastOpenUiStateFlow.value = uiState
                            openTargetVisibleFlow.value = true
                            updateWindowPosition(
                                view = openView,
                                params = openParams,
                                isAdded = isOpenAdded,
                                settings = settings,
                                fixedWidthPx = openWindowWidthPx(),
                                isOpenSlot = true,
                            )
                            openView?.visibility = View.VISIBLE
                            // Only hide collapsed pill once the open window is guaranteed attached
                            collapsedView?.visibility = View.INVISIBLE
                        } else {
                            // Defensive fallback: never leave both windows hidden if addView failed
                            collapsedView?.visibility = View.VISIBLE
                            graph.eventManager.collapse()
                        }
                    } else if (isOpenAdded && lastOpenUiStateFlow.value != null && openView?.visibility == View.VISIBLE) {
                        // Animate collapse smoothly before hiding openView to GONE
                        if (openTargetVisibleFlow.value) {
                            openTargetVisibleFlow.value = false
                            closeSafetyJob?.cancel()
                            val timeoutMs = settings.effectiveCollapseDurationMs.toLong() + 180L
                            closeSafetyJob = scope.launch {
                                delay(timeoutMs)
                                finalizeOpenClose()
                            }
                        }
                    } else {
                        closeSafetyJob?.cancel()
                        closeSafetyJob = null
                        openTargetVisibleFlow.value = false
                        lastOpenUiStateFlow.value = null
                        if (isOpenAdded) {
                            openView?.visibility = View.GONE
                        }
                        if (isCollapsedAdded) {
                            collapsedView?.visibility = View.VISIBLE
                        }
                    }
                } else {
                    detachAllViews()
                }
            }
        }
    }

    fun onConfigurationChanged(newConfig: Configuration) {
        isLandscapeFlow.value = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        displayRotationFlow.value = readDisplayRotation()
    }

    private fun readDisplayRotation(): Int = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.display?.rotation ?: Surface.ROTATION_0
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay?.rotation ?: Surface.ROTATION_0
        }
    }.getOrDefault(Surface.ROTATION_0)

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
    private fun attachOpenView(initialVisibility: Int = View.GONE) {
        detachOpenView()
        val params = createBaseLayoutParams(
            currentSettings,
            fixedWidthPx = openWindowWidthPx(),
            isOpenSlot = true,
        )
        openParams = params

        val composeView = ComposeView(context).apply {
            visibility = initialVisibility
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
        val isLandscape by isLandscapeFlow.collectAsStateWithLifecycle()
        val displayRotation by displayRotationFlow.collectAsStateWithLifecycle()
        val cameraSide = if (isLandscape) currentLandscapeCameraSide(displayRotation).first else null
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
                            start = when {
                                isLandscape && cameraSide == LandscapeCameraSide.LEFT && !isOpenSlot && isAccessibilityHost && settings.dockToTopEdge -> 0.dp
                                isLandscape && cameraSide == LandscapeCameraSide.LEFT -> 4.dp
                                else -> 6.dp
                            },
                            end = when {
                                isLandscape && cameraSide == LandscapeCameraSide.RIGHT && !isOpenSlot && isAccessibilityHost && settings.dockToTopEdge -> 0.dp
                                isLandscape && cameraSide == LandscapeCameraSide.RIGHT -> 4.dp
                                else -> 6.dp
                            },
                            top = when {
                                isLandscape && !isOpenSlot -> 6.dp
                                !isLandscape && !isOpenSlot && isAccessibilityHost && settings.dockToTopEdge -> 0.dp
                                else -> 4.dp
                            },
                            bottom = if (isLandscape && !isOpenSlot) 6.dp else 4.dp,
                        ),
                    contentAlignment = when {
                        isLandscape && cameraSide == LandscapeCameraSide.LEFT -> Alignment.CenterStart
                        isLandscape && cameraSide == LandscapeCameraSide.RIGHT -> Alignment.CenterEnd
                        else -> Alignment.TopCenter
                    },
                ) {
                    StatusIslandContainer(
                        uiState = uiState,
                        settings = settings,
                        registry = graph.featureRegistry,
                        quickActions = quickActions,
                        renderSlot = renderSlot,
                        isOpenTargetVisible = if (isOpenSlot) openTargetVisible else true,
                        collapsedRotationDegrees = when {
                            isOpenSlot || !isLandscape -> 0f
                            cameraSide == LandscapeCameraSide.RIGHT -> 90f
                            else -> -90f
                        },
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

        val anchor = computeWindowAnchor(settings, isOpenSlot = isOpenSlot)
        return WindowManager.LayoutParams(
            fixedWidthPx ?: WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = anchor.gravity
            windowAnimations = 0
            x = anchor.x
            y = anchor.y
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
        val anchor = computeWindowAnchor(settings, isOpenSlot = isOpenSlot)
        val targetWidth = fixedWidthPx ?: WindowManager.LayoutParams.WRAP_CONTENT

        if (params.gravity != anchor.gravity ||
            params.x != anchor.x ||
            params.y != anchor.y ||
            params.width != targetWidth ||
            params.height != WindowManager.LayoutParams.WRAP_CONTENT
        ) {
            params.gravity = anchor.gravity
            params.x = anchor.x
            params.y = anchor.y
            params.width = targetWidth
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            runCatching {
                windowManager.updateViewLayout(view, params)
            }
        }
    }

    private enum class LandscapeCameraSide {
        LEFT,
        RIGHT,
    }

    private data class WindowAnchor(
        val gravity: Int,
        val x: Int,
        val y: Int,
    )

    private fun currentLandscapeCameraSide(rotation: Int): Pair<LandscapeCameraSide, Int> {
        var cutoutLeft = 0
        var cutoutRight = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cutout = windowManager.currentWindowMetrics.windowInsets.displayCutout
            cutoutLeft = cutout?.safeInsetLeft ?: 0
            cutoutRight = cutout?.safeInsetRight ?: 0
        }
        return when {
            cutoutLeft > 0 -> LandscapeCameraSide.LEFT to cutoutLeft
            cutoutRight > 0 -> LandscapeCameraSide.RIGHT to cutoutRight
            rotation == Surface.ROTATION_270 -> LandscapeCameraSide.RIGHT to 0
            else -> LandscapeCameraSide.LEFT to 0
        }
    }

    private fun computeWindowAnchor(
        settings: IslandSettings,
        isOpenSlot: Boolean,
    ): WindowAnchor {
        val density = context.resources.displayMetrics.density
        if (!isLandscapeFlow.value) {
            return WindowAnchor(
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL,
                x = (settings.horizontalOffsetDp * density).roundToInt(),
                y = computeTopOffsetPx(settings, isOpenSlot = isOpenSlot),
            )
        }

        // In landscape, keep the island anchored upright on the physical camera edge
        // (left for ROTATION_90, right for ROTATION_270) instead of moving to the top long edge.
        val (side, cutoutSidePx) = currentLandscapeCameraSide(displayRotationFlow.value)
        val userShiftAlongEdgePx = (settings.horizontalOffsetDp * density).roundToInt()
        val userDepthPx = (settings.verticalOffsetDp * density).roundToInt()
        val edgeGravity = if (side == LandscapeCameraSide.LEFT) {
            Gravity.LEFT or Gravity.CENTER_VERTICAL
        } else {
            Gravity.RIGHT or Gravity.CENTER_VERTICAL
        }
        val depthFromCameraEdgePx = when {
            !isOpenSlot && isAccessibilityHost && settings.dockToTopEdge -> 0
            !isOpenSlot -> ((cutoutSidePx * 0.25f).roundToInt() + userDepthPx).coerceAtLeast(0)
            else -> {
                // Expanded / stacked card sits upright right next to the camera cutout
                val baseClearance = cutoutSidePx.takeIf { it > 0 } ?: (24f * density).roundToInt()
                baseClearance + (8f * density).roundToInt()
            }
        }
        return WindowAnchor(
            gravity = edgeGravity,
            x = depthFromCameraEdgePx,
            y = userShiftAlongEdgePx,
        )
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

        val (safeTopPx, barClearancePx) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout(),
            )
            val cutoutTop = metrics.windowInsets.displayCutout?.safeInsetTop ?: 0
            val statusTop = insets.top
            val safe = if (cutoutTop > 0) {
                (cutoutTop * 0.25f).roundToInt()
            } else {
                (statusTop * 0.35f).roundToInt()
            }
            val clearance = maxOf(statusTop, cutoutTop).takeIf { it > 0 } ?: (24 * density).roundToInt()
            safe to clearance
        } else {
            val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
            val statusHeight = if (resId > 0) {
                context.resources.getDimensionPixelSize(resId)
            } else {
                (24 * density).roundToInt()
            }
            (statusHeight * 0.25f).roundToInt() to statusHeight
        }

        val baseOffset = (safeTopPx + userOffsetPx).coerceAtLeast(0)
        return if (isOpenSlot && settings.dockToTopEdge) {
            // Sit just below the status bar icons/battery with minimal extra gap (+4.dp Compose padding)
            maxOf(baseOffset, barClearancePx)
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
        // Guard against stale exit-animation callbacks firing after the user already re-opened
        if (openTargetVisibleFlow.value ||
            graph.eventManager.uiState.value.presentation != IslandPresentation.COLLAPSED
        ) {
            closeSafetyJob?.cancel()
            closeSafetyJob = null
            return
        }
        closeSafetyJob?.cancel()
        closeSafetyJob = null
        lastOpenUiStateFlow.value = null
        if (openView != null && isOpenAdded) {
            openView?.visibility = View.GONE
        }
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

package com.statusisland.app.settings

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.SwipeVertical
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.statusisland.app.R
import com.statusisland.app.core.locale.AppLanguage
import com.statusisland.app.core.model.DynamicColorMode
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandExpansionStyle
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.model.IslandStyle
import com.statusisland.app.core.permissions.PermissionStatus
import com.statusisland.app.core.ui.theme.CuratedThemePresets
import com.statusisland.app.core.ui.theme.buildIslandColors
import com.statusisland.app.core.ui.theme.contrastRatio
import com.statusisland.app.features.weather.GeocodedLocation
import com.statusisland.app.features.weather.WeatherPayload
import com.statusisland.app.features.weather.weatherConditionDescriptionRes
import com.statusisland.app.features.weather.weatherIconFor
import com.statusisland.app.overlay.StatusAccessibilityOverlayService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class SettingsTab(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    HOME(R.string.tab_home, Icons.Rounded.AutoAwesome),
    STYLE(R.string.tab_style, Icons.Rounded.Palette),
    MOTION(R.string.tab_motion, Icons.Rounded.TouchApp),
    MODULES(R.string.tab_features, Icons.Rounded.Layers),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusSettingsScreen(
    viewModel: SettingsViewModel,
    onRequestPhoneState: () -> Unit,
    onRequestLocation: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val perms by viewModel.permissionStatus.collectAsStateWithLifecycle()
    val a11yConnected by StatusAccessibilityOverlayService.isConnected.collectAsStateWithLifecycle()
    val a11yEnabledInSettings = perms.accessibilityOverlayEnabled
    val previewSample by viewModel.previewSample.collectAsStateWithLifecycle()
    val previewExpanded by viewModel.previewExpanded.collectAsStateWithLifecycle()
    val previewStacked by viewModel.previewStacked.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val flashState by viewModel.flashlightState.collectAsStateWithLifecycle()
    val timerState by viewModel.timerState.collectAsStateWithLifecycle()
    val stopwatchState by viewModel.stopwatchState.collectAsStateWithLifecycle()
    val recorderState by viewModel.recorderState.collectAsStateWithLifecycle()
    val weatherState by viewModel.weatherState.collectAsStateWithLifecycle()
    val weatherStatusMsg by viewModel.weatherStatusMessage.collectAsStateWithLifecycle()
    val weatherRefreshing by viewModel.weatherIsRefreshing.collectAsStateWithLifecycle()
    val weatherSuggestions by viewModel.weatherCitySuggestions.collectAsStateWithLifecycle()
    val weatherSearchingCities by viewModel.weatherIsSearchingCities.collectAsStateWithLifecycle()
    val selectedLanguageTag by viewModel.graph.selectedLanguageTag.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    var currentTab by rememberSaveable { mutableStateOf(SettingsTab.HOME) }
    var showMediaFilterDialog by rememberSaveable { mutableStateOf(false) }
    var showNotifFilterDialog by rememberSaveable { mutableStateOf(false) }
    var showResetAllDialog by rememberSaveable { mutableStateOf(false) }
    var pendingLanguageTag by rememberSaveable { mutableStateOf<String?>(null) }

    // Collapsible card state (first key card per tab starts open for fast orientation)
    var openPermissionsCard by rememberSaveable { mutableStateOf(true) }
    var openSystemCard by rememberSaveable { mutableStateOf(false) }
    var openColorsCard by rememberSaveable { mutableStateOf(true) }
    var openFinishCard by rememberSaveable { mutableStateOf(false) }
    var finishTargetTab by rememberSaveable { mutableIntStateOf(0) } // 0 = collapsed, 1 = expanded
    var openGeometryCard by rememberSaveable { mutableStateOf(false) }
    var openAnimationCard by rememberSaveable { mutableStateOf(true) }
    var openGesturesCard by rememberSaveable { mutableStateOf(false) }
    var openBehaviorCard by rememberSaveable { mutableStateOf(false) }

    // Draft state for Colors (only persisted when user taps Aceptar)
    var draftBgArgb by remember(settings.backgroundColorArgb) { mutableLongStateOf(settings.backgroundColorArgb) }
    var draftAccentArgb by remember(settings.accentColorArgb) { mutableLongStateOf(settings.accentColorArgb) }
    var draftTransparency by remember(settings.transparency) { mutableFloatStateOf(settings.transparency) }
    var draftColorMode by remember(settings.dynamicColorMode) { mutableStateOf(settings.dynamicColorMode) }

    // Draft state for Geometry (px shown to user; persisted on Aceptar)
    var draftWidthDp by remember(settings.collapsedWidthDp) { mutableFloatStateOf(settings.collapsedWidthDp) }
    var draftHeightDp by remember(settings.collapsedHeightDp) { mutableFloatStateOf(settings.collapsedHeightDp) }
    var draftVerticalDp by remember(settings.verticalOffsetDp) { mutableFloatStateOf(settings.verticalOffsetDp) }
    var draftHorizontalDp by remember(settings.horizontalOffsetDp) { mutableFloatStateOf(settings.horizontalOffsetDp) }
    var draftDockToTop by remember(settings.dockToTopEdge) { mutableStateOf(settings.dockToTopEdge) }
    var draftCornerDp by remember(settings.cornerRadiusDp) { mutableFloatStateOf(settings.cornerRadiusDp) }
    var draftPerCorner by remember(settings.perCornerRadiusEnabled) { mutableStateOf(settings.perCornerRadiusEnabled) }
    var draftTopStartCornerDp by remember(settings.topStartCornerDp) { mutableFloatStateOf(settings.topStartCornerDp) }
    var draftTopEndCornerDp by remember(settings.topEndCornerDp) { mutableFloatStateOf(settings.topEndCornerDp) }
    var draftBottomStartCornerDp by remember(settings.bottomStartCornerDp) { mutableFloatStateOf(settings.bottomStartCornerDp) }
    var draftBottomEndCornerDp by remember(settings.bottomEndCornerDp) { mutableFloatStateOf(settings.bottomEndCornerDp) }
    var draftIconDp by remember(settings.iconSizeDp) { mutableFloatStateOf(settings.iconSizeDp) }

    // Draft state for Motion & Behavior (persisted on Aceptar)
    var draftEventDurationMs by remember(settings.eventDisplayDurationMs) { mutableLongStateOf(settings.eventDisplayDurationMs) }
    var draftExpansionStyle by remember(settings.expansionStyle) { mutableStateOf(settings.expansionStyle) }
    var draftAnimDurationMs by remember(settings.animationDurationMs) { mutableIntStateOf(settings.animationDurationMs) }
    var draftAnimSpeed by remember(settings.animationSpeed) { mutableFloatStateOf(settings.animationSpeed) }
    var draftAutoCollapse by remember(settings.autoCollapseEnabled) { mutableStateOf(settings.autoCollapseEnabled) }
    var draftAutoCollapseDelayMs by remember(settings.autoCollapseDelayMs) { mutableLongStateOf(settings.autoCollapseDelayMs) }
    var draftTapOutside by remember(settings.tapOutsideToCollapse) { mutableStateOf(settings.tapOutsideToCollapse) }
    var draftSwipeDownQuickAccess by remember(settings.swipeDownQuickAccessEnabled) {
        mutableStateOf(settings.swipeDownQuickAccessEnabled)
    }
    var draftSwipeUpToHide by remember(settings.swipeUpToHideEnabled) {
        mutableStateOf(settings.swipeUpToHideEnabled)
    }
    var draftSwipeSidesToSwitch by remember(settings.swipeSidesToSwitchEnabled) {
        mutableStateOf(settings.swipeSidesToSwitchEnabled)
    }
    var draftHideLandscape by remember(settings.hideInLandscape) { mutableStateOf(settings.hideInLandscape) }
    var draftShowWhenIdle by remember(settings.showWhenIdle) { mutableStateOf(settings.showWhenIdle) }

    // Live preview reflects draft edits immediately WITHOUT saving to disk accidentally
    val previewSettings = settings.copy(
        backgroundColorArgb = draftBgArgb,
        accentColorArgb = draftAccentArgb,
        transparency = draftTransparency,
        dynamicColorMode = draftColorMode,
        collapsedWidthDp = draftWidthDp,
        collapsedHeightDp = draftHeightDp,
        verticalOffsetDp = draftVerticalDp,
        horizontalOffsetDp = draftHorizontalDp,
        dockToTopEdge = draftDockToTop,
        cornerRadiusDp = draftCornerDp,
        perCornerRadiusEnabled = draftPerCorner,
        topStartCornerDp = draftTopStartCornerDp,
        topEndCornerDp = draftTopEndCornerDp,
        bottomStartCornerDp = draftBottomStartCornerDp,
        bottomEndCornerDp = draftBottomEndCornerDp,
        iconSizeDp = draftIconDp,
        eventDisplayDurationMs = draftEventDurationMs,
        expansionStyle = draftExpansionStyle,
        animationDurationMs = draftAnimDurationMs,
        animationSpeed = draftAnimSpeed,
        autoCollapseEnabled = draftAutoCollapse,
        autoCollapseDelayMs = draftAutoCollapseDelayMs,
        tapOutsideToCollapse = draftTapOutside,
        swipeDownQuickAccessEnabled = draftSwipeDownQuickAccess,
        swipeUpToHideEnabled = draftSwipeUpToHide,
        swipeSidesToSwitchEnabled = draftSwipeSidesToSwitch,
        hideInLandscape = draftHideLandscape,
        showWhenIdle = draftShowWhenIdle,
    )

    val colorsDirty = draftBgArgb != settings.backgroundColorArgb ||
        draftAccentArgb != settings.accentColorArgb ||
        draftTransparency != settings.transparency ||
        draftColorMode != settings.dynamicColorMode

    val geometryDirty = draftWidthDp != settings.collapsedWidthDp ||
        draftHeightDp != settings.collapsedHeightDp ||
        draftVerticalDp != settings.verticalOffsetDp ||
        draftHorizontalDp != settings.horizontalOffsetDp ||
        draftDockToTop != settings.dockToTopEdge ||
        draftCornerDp != settings.cornerRadiusDp ||
        draftPerCorner != settings.perCornerRadiusEnabled ||
        draftTopStartCornerDp != settings.topStartCornerDp ||
        draftTopEndCornerDp != settings.topEndCornerDp ||
        draftBottomStartCornerDp != settings.bottomStartCornerDp ||
        draftBottomEndCornerDp != settings.bottomEndCornerDp ||
        draftIconDp != settings.iconSizeDp

    val expansionAnimDirty = draftExpansionStyle != settings.expansionStyle ||
        draftAnimDurationMs != settings.animationDurationMs ||
        draftAnimSpeed != settings.animationSpeed

    val gesturesDirty = draftSwipeDownQuickAccess != settings.swipeDownQuickAccessEnabled ||
        draftSwipeUpToHide != settings.swipeUpToHideEnabled ||
        draftSwipeSidesToSwitch != settings.swipeSidesToSwitchEnabled

    val behaviorDirty = draftEventDurationMs != settings.eventDisplayDurationMs ||
        draftAutoCollapse != settings.autoCollapseEnabled ||
        draftAutoCollapseDelayMs != settings.autoCollapseDelayMs ||
        draftTapOutside != settings.tapOutsideToCollapse ||
        draftHideLandscape != settings.hideInLandscape ||
        draftShowWhenIdle != settings.showWhenIdle

    val motionDirty = expansionAnimDirty || gesturesDirty || behaviorDirty

    val anyDirty = colorsDirty || geometryDirty || motionDirty
    var showUnsavedExitDialog by rememberSaveable { mutableStateOf(false) }
    var pendingTab by rememberSaveable { mutableStateOf<SettingsTab?>(null) }

    fun discardColorsDraft() {
        draftBgArgb = settings.backgroundColorArgb
        draftAccentArgb = settings.accentColorArgb
        draftTransparency = settings.transparency
        draftColorMode = settings.dynamicColorMode
    }

    fun discardGeometryDraft() {
        draftWidthDp = settings.collapsedWidthDp
        draftHeightDp = settings.collapsedHeightDp
        draftVerticalDp = settings.verticalOffsetDp
        draftHorizontalDp = settings.horizontalOffsetDp
        draftDockToTop = settings.dockToTopEdge
        draftCornerDp = settings.cornerRadiusDp
        draftPerCorner = settings.perCornerRadiusEnabled
        draftTopStartCornerDp = settings.topStartCornerDp
        draftTopEndCornerDp = settings.topEndCornerDp
        draftBottomStartCornerDp = settings.bottomStartCornerDp
        draftBottomEndCornerDp = settings.bottomEndCornerDp
        draftIconDp = settings.iconSizeDp
    }

    fun discardExpansionAnimDraft() {
        draftExpansionStyle = settings.expansionStyle
        draftAnimDurationMs = settings.animationDurationMs
        draftAnimSpeed = settings.animationSpeed
    }

    fun discardGesturesDraft() {
        draftSwipeDownQuickAccess = settings.swipeDownQuickAccessEnabled
        draftSwipeUpToHide = settings.swipeUpToHideEnabled
        draftSwipeSidesToSwitch = settings.swipeSidesToSwitchEnabled
    }

    fun discardBehaviorDraft() {
        draftEventDurationMs = settings.eventDisplayDurationMs
        draftAutoCollapse = settings.autoCollapseEnabled
        draftAutoCollapseDelayMs = settings.autoCollapseDelayMs
        draftTapOutside = settings.tapOutsideToCollapse
        draftHideLandscape = settings.hideInLandscape
        draftShowWhenIdle = settings.showWhenIdle
    }

    fun discardMotionDraft() {
        discardExpansionAnimDraft()
        discardGesturesDraft()
        discardBehaviorDraft()
    }

    fun discardAllDrafts() {
        viewModel.clearLiveDraft()
        discardColorsDraft()
        discardGeometryDraft()
        discardMotionDraft()
    }

    fun completePendingNavigation() {
        val nextLanguageTag = pendingLanguageTag
        val nextTab = pendingTab
        pendingLanguageTag = null
        pendingTab = null
        val exiting = showUnsavedExitDialog
        showUnsavedExitDialog = false
        if (nextLanguageTag != null) {
            viewModel.setAppLanguage(nextLanguageTag)
        } else if (nextTab != null) {
            currentTab = nextTab
        } else if (exiting) {
            (context as? Activity)?.finish()
        }
    }

    // Immediately mirror draft tweaks onto the REAL floating overlay without persisting!
    LaunchedEffect(previewSettings, anyDirty) {
        viewModel.publishLiveDraft(if (anyDirty) previewSettings else null)
    }

    // Intercept Back when unsaved edits exist so user can Save, Discard, or Keep editing
    BackHandler(enabled = anyDirty) {
        pendingTab = null
        showUnsavedExitDialog = true
    }

    val showUnsavedDialog = showUnsavedExitDialog || pendingTab != null || pendingLanguageTag != null
    if (showUnsavedDialog) {
        val isSwitchingTab = pendingTab != null
        AlertDialog(
            onDismissRequest = {
                showUnsavedExitDialog = false
                pendingTab = null
                pendingLanguageTag = null
            },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = Color(0xFFF59E0B),
                )
            },
            title = { Text(stringResource(R.string.unsaved_title)) },
            text = {
                val messageRes = when {
                    pendingLanguageTag != null -> R.string.unsaved_language_message
                    isSwitchingTab -> R.string.unsaved_tab_message
                    else -> R.string.unsaved_exit_message
                }
                Text(stringResource(messageRes))
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.applyAllDrafts(previewSettings)
                        completePendingNavigation()
                    },
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            discardAllDrafts()
                            completePendingNavigation()
                        },
                    ) {
                        Text(stringResource(R.string.discard))
                    }
                    TextButton(
                        onClick = {
                            showUnsavedExitDialog = false
                            pendingTab = null
                            pendingLanguageTag = null
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
        )
    }

    if (showResetAllDialog) {
        AlertDialog(
            onDismissRequest = { showResetAllDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    tint = Color(0xFFF59E0B),
                )
            },
            title = { Text(stringResource(R.string.reset_title)) },
            text = {
                Text(stringResource(R.string.reset_message))
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearLiveDraft()
                        viewModel.resetDefaults()
                        showResetAllDialog = false
                    },
                ) {
                    Text(stringResource(R.string.reset_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetAllDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    val primary = MaterialTheme.colorScheme.primary
    val previewUiState = viewModel.buildPreviewUiState(previewSample, previewExpanded, previewStacked)

    if (showMediaFilterDialog) {
        AppFilterPickerDialog(
            title = stringResource(R.string.media_apps_title),
            subtitle = stringResource(R.string.media_apps_summary),
            apps = installedApps,
            isLoading = isLoadingApps,
            excludedPackages = settings.excludedMediaPackages,
            onToggleApp = viewModel::setMediaAppAllowed,
            onSetAllApps = viewModel::setAllMediaAppsAllowed,
            onDismiss = { showMediaFilterDialog = false },
        )
    }

    if (showNotifFilterDialog) {
        AppFilterPickerDialog(
            title = stringResource(R.string.notification_apps_title),
            subtitle = stringResource(R.string.notification_apps_summary),
            apps = installedApps,
            isLoading = isLoadingApps,
            excludedPackages = settings.excludedNotificationPackages,
            onToggleApp = viewModel::setNotificationAppAllowed,
            onSetAllApps = viewModel::setAllNotificationAppsAllowed,
            onDismiss = { showNotifFilterDialog = false },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    if (settings.isIslandEnabled && perms.canDrawOverlays) {
                                        primary
                                    } else {
                                        Color.White.copy(alpha = 0.25f)
                                    },
                                ),
                        )
                        Column {
                            Text(
                                text = "Status Island",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 19.sp,
                                letterSpacing = (-0.4).sp,
                            )
                            Text(
                                text = stringResource(
                                    when {
                                        anyDirty -> R.string.status_unsaved
                                        settings.isIslandEnabled && perms.canDrawOverlays -> R.string.status_active
                                        else -> R.string.status_paused
                                    },
                                ),
                                fontSize = 11.sp,
                                color = when {
                                    anyDirty -> Color(0xFFF59E0B)
                                    settings.isIslandEnabled && perms.canDrawOverlays -> primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                },
                actions = {
                    Switch(
                        checked = settings.isIslandEnabled,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && !perms.canDrawOverlays) {
                                context.startActivity(viewModel.graph.permissionManager.overlaySettingsIntent())
                            }
                            viewModel.setIslandEnabled(wantEnable)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = primary,
                        ),
                        modifier = Modifier.padding(end = 12.dp),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
            ) {
                SettingsTab.entries.forEach { tab ->
                    val tabLabel = stringResource(tab.labelRes)
                    NavigationBarItem(
                        selected = tab == currentTab,
                        onClick = {
                            if (tab != currentTab) {
                                if (anyDirty) {
                                    showUnsavedExitDialog = false
                                    pendingTab = tab
                                } else {
                                    currentTab = tab
                                }
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tabLabel) },
                        label = { Text(tabLabel, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                            selectedTextColor = primary,
                            indicatorColor = primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 6.dp,
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "live_preview", contentType = "preview") {
                LiveIslandPreviewCard(
                    settings = previewSettings,
                    previewState = previewUiState,
                    registry = viewModel.graph.featureRegistry,
                    selectedSample = previewSample,
                    isExpanded = previewExpanded,
                    isStacked = previewStacked,
                    onSelectSample = viewModel::selectPreviewSample,
                    onNextSample = viewModel::nextPreviewSample,
                    onPreviousSample = viewModel::previousPreviewSample,
                    onToggleExpand = viewModel::togglePreviewExpanded,
                    onOpenStack = viewModel::openPreviewStack,
                    onToggleStacked = viewModel::togglePreviewStacked,
                    onCollapse = viewModel::collapsePreview,
                )
            }

            when (currentTab) {
                SettingsTab.HOME -> {
                    item(key = "bento_actions", contentType = "bento") {
                        BentoQuickActions(
                            flashOn = flashState.isOn,
                            flashAvailable = flashState.isAvailable,
                            timerActive = timerState != null,
                            stopwatchActive = stopwatchState != null,
                            recorderActive = recorderState != null,
                            onToggleFlashlight = viewModel::toggleFlashlight,
                            onOpenTimer = viewModel::openClockTimers,
                            onOpenStopwatch = viewModel::openClockApp,
                            onOpenRecorder = viewModel::openRecorderApp,
                            onShowVolume = viewModel::showVolumeHud,
                        )
                    }

                    item(key = "permissions_card", contentType = "card") {
                        val pendingPerms = buildList {
                            if (!perms.canDrawOverlays) add("overlay")
                            if (!perms.notificationListenerEnabled) add("notif")
                            if (settings.dockToTopEdge && !a11yConnected) add("a11y")
                            if (settings.isFeatureEnabled(FeatureId.CALLS) && !perms.phoneStateGranted) add("calls")
                            if (settings.isFeatureEnabled(FeatureId.WEATHER) && settings.weatherUseGps && !perms.locationGranted) add("loc")
                        }.size
                        CollapsibleSectionCard(
                            icon = Icons.Rounded.Shield,
                            title = stringResource(R.string.permissions_title),
                            summary = if (pendingPerms == 0) {
                                stringResource(R.string.permissions_ready)
                            } else {
                                stringResource(R.string.permissions_pending, pendingPerms)
                            },
                            badgeText = if (pendingPerms == 0) {
                                stringResource(R.string.badge_ready)
                            } else {
                                stringResource(R.string.badge_pending, pendingPerms)
                            },
                            badgeColor = if (pendingPerms == 0) Color(0xFF4ADE80) else Color(0xFFF59E0B),
                            expanded = openPermissionsCard,
                            onToggle = { openPermissionsCard = !openPermissionsCard },
                        ) {
                            PermissionsRowsContent(
                                perms = perms.copy(accessibilityOverlayConnected = a11yConnected),
                                showAccessibility = settings.dockToTopEdge,
                                showPhoneState = settings.isFeatureEnabled(FeatureId.CALLS),
                                showLocation = settings.isFeatureEnabled(FeatureId.WEATHER) && settings.weatherUseGps,
                                onGrantOverlay = {
                                    context.startActivity(viewModel.graph.permissionManager.overlaySettingsIntent())
                                },
                                onGrantNotifListener = {
                                    context.startActivity(viewModel.graph.permissionManager.notificationListenerSettingsIntent())
                                },
                                onGrantAccessibility = {
                                    context.startActivity(viewModel.graph.permissionManager.accessibilitySettingsIntent())
                                },
                                onRequestPhoneState = onRequestPhoneState,
                                onRequestLocation = onRequestLocation,
                            )
                        }
                    }

                    item(key = "system_card", contentType = "card") {
                        CollapsibleSectionCard(
                            icon = Icons.Rounded.Settings,
                            title = stringResource(R.string.system_title),
                            summary = if (settings.startOnBoot) {
                                stringResource(R.string.system_startup_summary)
                            } else {
                                stringResource(R.string.system_startup_disabled)
                            },
                            expanded = openSystemCard,
                            onToggle = { openSystemCard = !openSystemCard },
                        ) {
                            LanguagePreferenceRow(
                                selectedLanguageTag = selectedLanguageTag,
                                onSelect = { languageTag ->
                                    if (languageTag != selectedLanguageTag) {
                                        if (anyDirty) {
                                            pendingTab = null
                                            pendingLanguageTag = languageTag
                                        } else {
                                            viewModel.setAppLanguage(languageTag)
                                        }
                                    }
                                },
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                            SwitchSettingRow(
                                title = stringResource(R.string.system_startup_toggle),
                                subtitle = stringResource(R.string.system_startup_description),
                                checked = settings.startOnBoot,
                                onCheckedChange = viewModel::setStartOnBoot,
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                            OutlinedButton(
                                onClick = { showResetAllDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.reset_defaults))
                            }
                        }
                    }
                }

                SettingsTab.STYLE -> {
                    item(key = "colors_card", contentType = "card") {
                        val colorSummary = "${stringResource(draftColorMode.labelRes)} · ${(draftTransparency * 100).roundToInt()}% ${stringResource(R.string.visible)}"
                        CollapsibleSectionCard(
                            icon = Icons.Rounded.Palette,
                            title = stringResource(R.string.style_colors_title),
                            summary = colorSummary,
                            badgeText = if (colorsDirty) stringResource(R.string.status_unsaved) else null,
                            badgeColor = Color(0xFFF59E0B),
                            expanded = openColorsCard,
                            onToggle = { openColorsCard = !openColorsCard },
                        ) {
                            ColorCustomizationContent(
                                bgArgb = draftBgArgb,
                                accentArgb = draftAccentArgb,
                                transparency = draftTransparency,
                                dynamicColorMode = draftColorMode,
                                isDirty = colorsDirty,
                                onSelectBg = { draftBgArgb = it },
                                onSelectAccent = { draftAccentArgb = it },
                                onTransparencyChange = { draftTransparency = it },
                                onSelectColorMode = { draftColorMode = it },
                                onDiscard = ::discardColorsDraft,
                                onApply = {
                                    viewModel.applyColors(
                                        backgroundArgb = draftBgArgb,
                                        accentArgb = draftAccentArgb,
                                        transparency = draftTransparency,
                                        dynamicColorMode = draftColorMode,
                                    )
                                },
                            )
                        }
                    }

                    item(key = "style_selector", contentType = "card") {
                        val finishSummary = if (settings.islandStyle == settings.expandedIslandStyle) {
                            stringResource(settings.islandStyle.labelRes)
                        } else {
                            "${stringResource(settings.islandStyle.labelRes)} · ${stringResource(settings.expandedIslandStyle.labelRes)}"
                        }
                        val editingExpanded = finishTargetTab == 1
                        val activeFinishStyle = if (editingExpanded) {
                            settings.expandedIslandStyle
                        } else {
                            settings.islandStyle
                        }
                        CollapsibleSectionCard(
                            icon = Icons.Rounded.AutoAwesome,
                            title = stringResource(R.string.style_finish_title),
                            summary = finishSummary,
                            badgeText = stringResource(R.string.style_finish_instant),
                            badgeColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            expanded = openFinishCard,
                            onToggle = { openFinishCard = !openFinishCard },
                        ) {
                            SwitchSettingRow(
                                title = stringResource(R.string.style_progress_ring_title),
                                subtitle = stringResource(R.string.style_progress_ring_description),
                                checked = settings.showCollapsedProgressRing,
                                onCheckedChange = viewModel::setShowCollapsedProgressRing,
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                            Text(
                                text = stringResource(R.string.style_choose),
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CornerPresetChip(
                                    label = stringResource(R.string.style_small),
                                    selected = !editingExpanded,
                                    onClick = {
                                        finishTargetTab = 0
                                        if (previewExpanded) viewModel.collapsePreview()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                CornerPresetChip(
                                    label = stringResource(R.string.style_open),
                                    selected = editingExpanded,
                                    onClick = {
                                        finishTargetTab = 1
                                        if (!previewExpanded) viewModel.togglePreviewExpanded()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            IslandStyle.entries.forEach { style ->
                                StyleFinishOptionRow(
                                    style = style,
                                    selected = activeFinishStyle == style,
                                    accentColor = primary,
                                    onClick = {
                                        if (editingExpanded) {
                                            viewModel.setExpandedIslandStyle(style)
                                        } else {
                                            viewModel.setIslandStyle(style)
                                        }
                                    },
                                )
                            }
                        }
                    }

                    item(key = "dimensions_card", contentType = "card") {
                        val defaults = IslandSettings()
                        fun toPx(dp: Float) = (dp * density).roundToInt()
                        val maxCornerDp = (draftHeightDp / 2f).coerceAtLeast(4f)
                        val displayCornerDp = draftCornerDp.coerceIn(0f, maxCornerDp)
                        val displayTopStart = draftTopStartCornerDp.coerceIn(0f, maxCornerDp)
                        val displayTopEnd = draftTopEndCornerDp.coerceIn(0f, maxCornerDp)
                        val displayBottomStart = draftBottomStartCornerDp.coerceIn(0f, maxCornerDp)
                        val displayBottomEnd = draftBottomEndCornerDp.coerceIn(0f, maxCornerDp)
                        val positionLabel = stringResource(
                            if (draftDockToTop) R.string.style_position_summary else R.string.style_position_floating,
                        )
                        val cornerLabel = if (draftPerCorner) {
                            stringResource(R.string.style_custom_corners)
                        } else {
                            stringResource(R.string.style_corner_roundness, toPx(displayCornerDp))
                        }
                        val positionSummary = "$positionLabel · $cornerLabel"

                        CollapsibleSectionCard(
                            icon = Icons.Rounded.Straighten,
                            title = stringResource(R.string.style_dimensions_title),
                            summary = positionSummary,
                            badgeText = if (geometryDirty) stringResource(R.string.status_unsaved) else null,
                            badgeColor = Color(0xFFF59E0B),
                            expanded = openGeometryCard,
                            onToggle = { openGeometryCard = !openGeometryCard },
                        ) {
                            SwitchSettingRow(
                                title = stringResource(R.string.style_attach_top_title),
                                subtitle = stringResource(R.string.style_attach_top_description),
                                checked = draftDockToTop,
                                onCheckedChange = { enableDock ->
                                    draftDockToTop = enableDock
                                    if (enableDock) {
                                        draftPerCorner = true
                                        draftTopStartCornerDp = 0f
                                        draftTopEndCornerDp = 0f
                                        draftBottomStartCornerDp = maxCornerDp
                                        draftBottomEndCornerDp = maxCornerDp
                                    } else {
                                        draftPerCorner = false
                                        draftCornerDp = maxCornerDp
                                        draftTopStartCornerDp = maxCornerDp
                                        draftTopEndCornerDp = maxCornerDp
                                        draftBottomStartCornerDp = maxCornerDp
                                        draftBottomEndCornerDp = maxCornerDp
                                    }
                                },
                            )
                            AnimatedVisibility(
                                visible = draftDockToTop,
                                enter = expandVertically(tween(200)) + fadeIn(tween(160)),
                                exit = shrinkVertically(tween(160)) + fadeOut(tween(120)),
                            ) {
                                val a11yReady = a11yConnected
                                val needsReconnect = !a11yConnected && a11yEnabledInSettings
                                val statusColor = if (a11yReady) Color(0xFF4ADE80) else Color(0xFFF59E0B)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(statusColor.copy(alpha = 0.08f))
                                        .border(
                                            width = 0.75.dp,
                                            color = statusColor.copy(alpha = 0.28f),
                                            shape = RoundedCornerShape(16.dp),
                                        )
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (a11yReady) {
                                                Icons.Rounded.CheckCircle
                                            } else {
                                                Icons.Rounded.WarningAmber
                                            },
                                            contentDescription = null,
                                            tint = statusColor,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = when {
                                                a11yReady -> stringResource(R.string.style_a11y_ready_title)
                                                needsReconnect -> stringResource(R.string.style_a11y_reconnect_title)
                                                else -> stringResource(R.string.style_a11y_optional_title)
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    Text(
                                        text = when {
                                            a11yReady -> stringResource(R.string.style_a11y_ready_description)
                                            needsReconnect -> stringResource(R.string.style_a11y_reconnect_description)
                                            else -> stringResource(R.string.style_a11y_optional_description)
                                        },
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (!a11yReady) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Button(
                                                onClick = {
                                                    context.startActivity(
                                                        viewModel.graph.permissionManager.accessibilitySettingsIntent(),
                                                    )
                                                },
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text(
                                                    stringResource(if (needsReconnect) R.string.style_reenable_permission else R.string.style_enable_permission),
                                                    fontSize = 11.sp,
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    context.startActivity(
                                                        viewModel.graph.permissionManager.appInfoSettingsIntent(),
                                                    )
                                                },
                                            ) {
                                                Text(stringResource(R.string.style_app_info), fontSize = 11.sp)
                                            }
                                        }
                                        Text(
                                            text = stringResource(R.string.style_restricted_settings),
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f),
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                            SliderSettingRow(
                                title = stringResource(R.string.style_pill_width),
                                valueLabel = "${toPx(draftWidthDp)} px",
                                value = draftWidthDp,
                                valueRange = 84f..300f,
                                onValueChange = { draftWidthDp = it },
                            )
                            SliderSettingRow(
                                title = stringResource(R.string.style_pill_height),
                                valueLabel = "${toPx(draftHeightDp)} px",
                                value = draftHeightDp,
                                valueRange = 24f..56f,
                                onValueChange = { newHeight ->
                                    draftHeightDp = newHeight
                                    val newMaxCorner = (newHeight / 2f).coerceAtLeast(4f)
                                    if (draftCornerDp > newMaxCorner) draftCornerDp = newMaxCorner
                                    if (draftTopStartCornerDp > newMaxCorner) draftTopStartCornerDp = newMaxCorner
                                    if (draftTopEndCornerDp > newMaxCorner) draftTopEndCornerDp = newMaxCorner
                                    if (draftBottomStartCornerDp > newMaxCorner) draftBottomStartCornerDp = newMaxCorner
                                    if (draftBottomEndCornerDp > newMaxCorner) draftBottomEndCornerDp = newMaxCorner
                                },
                            )
                            if (!draftDockToTop) {
                                SliderSettingRow(
                                    title = stringResource(R.string.style_top_distance),
                                    valueLabel = "${toPx(draftVerticalDp)} px",
                                    value = draftVerticalDp,
                                    valueRange = -12f..64f,
                                    onValueChange = { draftVerticalDp = it },
                                )
                            }
                            SliderSettingRow(
                                title = stringResource(R.string.style_horizontal_position),
                                valueLabel = "${toPx(draftHorizontalDp)} px",
                                value = draftHorizontalDp,
                                valueRange = -48f..48f,
                                onValueChange = { draftHorizontalDp = it },
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                            if (!draftPerCorner) {
                                SliderSettingRow(
                                    title = stringResource(R.string.style_roundness),
                                    valueLabel = "${toPx(displayCornerDp)} px",
                                    value = displayCornerDp,
                                    valueRange = 0f..maxCornerDp,
                                    onValueChange = { draftCornerDp = it.coerceIn(0f, maxCornerDp) },
                                )
                            }
                            SwitchSettingRow(
                                title = stringResource(R.string.style_individual_corners),
                                subtitle = stringResource(R.string.style_individual_corners_description),
                                checked = draftPerCorner,
                                onCheckedChange = { enablePerCorner ->
                                    if (enablePerCorner && !draftPerCorner) {
                                        draftTopStartCornerDp = displayCornerDp
                                        draftTopEndCornerDp = displayCornerDp
                                        draftBottomStartCornerDp = displayCornerDp
                                        draftBottomEndCornerDp = displayCornerDp
                                    }
                                    draftPerCorner = enablePerCorner
                                },
                            )
                            AnimatedVisibility(
                                visible = draftPerCorner,
                                enter = expandVertically(tween(200)) + fadeIn(tween(160)),
                                exit = shrinkVertically(tween(160)) + fadeOut(tween(120)),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color.White.copy(alpha = 0.035f))
                                        .border(
                                            width = 0.75.dp,
                                            color = Color.White.copy(alpha = 0.06f),
                                            shape = RoundedCornerShape(16.dp),
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        val isNotchPreset = displayTopStart == 0f && displayTopEnd == 0f &&
                                            displayBottomStart >= maxCornerDp - 0.5f &&
                                            displayBottomEnd >= maxCornerDp - 0.5f
                                        val isCapsulePreset = displayTopStart >= maxCornerDp - 0.5f &&
                                            displayTopEnd >= maxCornerDp - 0.5f &&
                                            displayBottomStart >= maxCornerDp - 0.5f &&
                                            displayBottomEnd >= maxCornerDp - 0.5f
                                        CornerPresetChip(
                                            label = stringResource(R.string.style_notch),
                                            selected = isNotchPreset,
                                            onClick = {
                                                draftTopStartCornerDp = 0f
                                                draftTopEndCornerDp = 0f
                                                draftBottomStartCornerDp = maxCornerDp
                                                draftBottomEndCornerDp = maxCornerDp
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                        CornerPresetChip(
                                            label = stringResource(R.string.style_capsule),
                                            selected = isCapsulePreset,
                                            onClick = {
                                                draftTopStartCornerDp = maxCornerDp
                                                draftTopEndCornerDp = maxCornerDp
                                                draftBottomStartCornerDp = maxCornerDp
                                                draftBottomEndCornerDp = maxCornerDp
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    SliderSettingRow(
                                        title = stringResource(R.string.style_top_left),
                                        valueLabel = "${toPx(displayTopStart)} px",
                                        value = displayTopStart,
                                        valueRange = 0f..maxCornerDp,
                                        onValueChange = { draftTopStartCornerDp = it.coerceIn(0f, maxCornerDp) },
                                    )
                                    SliderSettingRow(
                                        title = stringResource(R.string.style_top_right),
                                        valueLabel = "${toPx(displayTopEnd)} px",
                                        value = displayTopEnd,
                                        valueRange = 0f..maxCornerDp,
                                        onValueChange = { draftTopEndCornerDp = it.coerceIn(0f, maxCornerDp) },
                                    )
                                    SliderSettingRow(
                                        title = stringResource(R.string.style_bottom_left),
                                        valueLabel = "${toPx(displayBottomStart)} px",
                                        value = displayBottomStart,
                                        valueRange = 0f..maxCornerDp,
                                        onValueChange = { draftBottomStartCornerDp = it.coerceIn(0f, maxCornerDp) },
                                    )
                                    SliderSettingRow(
                                        title = stringResource(R.string.style_bottom_right),
                                        valueLabel = "${toPx(displayBottomEnd)} px",
                                        value = displayBottomEnd,
                                        valueRange = 0f..maxCornerDp,
                                        onValueChange = { draftBottomEndCornerDp = it.coerceIn(0f, maxCornerDp) },
                                    )
                                }
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                            SliderSettingRow(
                                title = stringResource(R.string.style_icon_size),
                                valueLabel = "${toPx(draftIconDp)} px",
                                value = draftIconDp,
                                valueRange = 12f..28f,
                                onValueChange = { draftIconDp = it },
                            )
                            DraftActionBar(
                                isDirty = geometryDirty,
                                applyLabel = stringResource(R.string.save),
                                factoryResetLabel = stringResource(R.string.reset_defaults),
                                onDiscard = ::discardGeometryDraft,
                                onApply = {
                                    viewModel.applyGeometry(
                                        collapsedWidthDp = draftWidthDp,
                                        collapsedHeightDp = draftHeightDp,
                                        verticalOffsetDp = draftVerticalDp,
                                        horizontalOffsetDp = draftHorizontalDp,
                                        dockToTopEdge = draftDockToTop,
                                        cornerRadiusDp = draftCornerDp,
                                        perCornerRadiusEnabled = draftPerCorner,
                                        topStartCornerDp = draftTopStartCornerDp,
                                        topEndCornerDp = draftTopEndCornerDp,
                                        bottomStartCornerDp = draftBottomStartCornerDp,
                                        bottomEndCornerDp = draftBottomEndCornerDp,
                                        iconSizeDp = draftIconDp,
                                    )
                                },
                                onFactoryReset = {
                                    draftWidthDp = defaults.collapsedWidthDp
                                    draftHeightDp = defaults.collapsedHeightDp
                                    draftVerticalDp = defaults.verticalOffsetDp
                                    draftHorizontalDp = defaults.horizontalOffsetDp
                                    draftDockToTop = defaults.dockToTopEdge
                                    draftCornerDp = defaults.cornerRadiusDp
                                    draftPerCorner = defaults.perCornerRadiusEnabled
                                    draftTopStartCornerDp = defaults.topStartCornerDp
                                    draftTopEndCornerDp = defaults.topEndCornerDp
                                    draftBottomStartCornerDp = defaults.bottomStartCornerDp
                                    draftBottomEndCornerDp = defaults.bottomEndCornerDp
                                    draftIconDp = defaults.iconSizeDp
                                },
                            )
                        }
                    }
                }

                SettingsTab.MOTION -> {
                    item(key = "expansion_animation_card", contentType = "card") {
                        val defaults = IslandSettings()
                        val testScope = rememberCoroutineScope()
                        var isPlayingTestCycle by remember { mutableStateOf(false) }

                        fun playExpandCollapseDemo() {
                            if (isPlayingTestCycle) return
                            isPlayingTestCycle = true
                            testScope.launch {
                                listState.animateScrollToItem(0)
                                viewModel.collapsePreview()
                                delay(120L)
                                viewModel.togglePreviewExpanded()
                                delay(previewSettings.effectiveExpandDurationMs.toLong() + 500L)
                                viewModel.collapsePreview()
                                delay(previewSettings.effectiveCollapseDurationMs.toLong() + 120L)
                                isPlayingTestCycle = false
                            }
                        }

                        val speedFeel = when {
                            previewSettings.effectiveExpandDurationMs <= 210 -> stringResource(R.string.motion_speed_very_fast)
                            previewSettings.effectiveExpandDurationMs <= 340 -> stringResource(R.string.motion_speed_balanced)
                            else -> stringResource(R.string.motion_speed_slow)
                        }

                        CollapsibleSectionCard(
                            icon = Icons.Rounded.AutoAwesome,
                            title = stringResource(R.string.motion_expand_collapse),
                            summary = "${stringResource(draftExpansionStyle.labelRes)} · $speedFeel",
                            badgeText = if (expansionAnimDirty) stringResource(R.string.status_unsaved) else null,
                            badgeColor = Color(0xFFF59E0B),
                            expanded = openAnimationCard,
                            onToggle = { openAnimationCard = !openAnimationCard },
                        ) {
                            IslandExpansionStyle.entries.forEach { style ->
                                SelectableOptionRow(
                                    title = stringResource(style.labelRes),
                                    subtitle = stringResource(style.descriptionRes),
                                    selected = draftExpansionStyle == style,
                                    accentColor = primary,
                                    onClick = { draftExpansionStyle = style },
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                            SliderSettingRow(
                                title = stringResource(R.string.motion_feel),
                                valueLabel = stringResource(R.string.seconds_format_precise, draftAnimDurationMs / 1000f),
                                value = draftAnimDurationMs.toFloat(),
                                valueRange = 150f..650f,
                                onValueChange = { draftAnimDurationMs = it.roundToInt() },
                            )
                            SliderSettingRow(
                                title = stringResource(R.string.motion_speed),
                                valueLabel = stringResource(R.string.speed_format, draftAnimSpeed),
                                value = draftAnimSpeed,
                                valueRange = 0.5f..2.0f,
                                onValueChange = {
                                    draftAnimSpeed = ((it * 10f).roundToInt() / 10f).coerceIn(0.5f, 2.0f)
                                },
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.045f))
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.motion_test_summary,
                                        previewSettings.effectiveExpandDurationMs / 1000f,
                                        previewSettings.effectiveCollapseDurationMs / 1000f,
                                    ),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = stringResource(if (isPlayingTestCycle) R.string.motion_testing else R.string.motion_test),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (isPlayingTestCycle) primary.copy(alpha = 0.55f) else primary)
                                        .clickable(enabled = !isPlayingTestCycle) { playExpandCollapseDemo() }
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                )
                            }
                            DraftActionBar(
                                isDirty = expansionAnimDirty,
                                applyLabel = stringResource(R.string.save),
                                factoryResetLabel = stringResource(R.string.reset_defaults),
                                onDiscard = ::discardExpansionAnimDraft,
                                onApply = {
                                    viewModel.applyExpansionAnimation(
                                        expansionStyle = draftExpansionStyle,
                                        animationDurationMs = draftAnimDurationMs,
                                        animationSpeed = draftAnimSpeed,
                                    )
                                },
                                onFactoryReset = {
                                    draftExpansionStyle = defaults.expansionStyle
                                    draftAnimDurationMs = defaults.animationDurationMs
                                    draftAnimSpeed = defaults.animationSpeed
                                },
                            )
                        }
                    }

                    item(key = "gestures_card", contentType = "card") {
                        val activeGestures = listOf(
                            draftSwipeDownQuickAccess,
                            draftSwipeUpToHide,
                            draftSwipeSidesToSwitch,
                        ).count { it }
                        CollapsibleSectionCard(
                            icon = Icons.Rounded.SwipeVertical,
                            title = stringResource(R.string.motion_gestures),
                            summary = stringResource(R.string.motion_gestures_summary, activeGestures),
                            badgeText = if (gesturesDirty) stringResource(R.string.status_unsaved) else null,
                            badgeColor = Color(0xFFF59E0B),
                            expanded = openGesturesCard,
                            onToggle = { openGesturesCard = !openGesturesCard },
                        ) {
                            SwitchSettingRow(
                                title = stringResource(R.string.gesture_swipe_down),
                                subtitle = stringResource(R.string.gesture_swipe_down_description),
                                checked = draftSwipeDownQuickAccess,
                                onCheckedChange = { draftSwipeDownQuickAccess = it },
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                            SwitchSettingRow(
                                title = stringResource(R.string.gesture_swipe_up),
                                subtitle = stringResource(R.string.gesture_swipe_up_description),
                                checked = draftSwipeUpToHide,
                                onCheckedChange = { draftSwipeUpToHide = it },
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                            SwitchSettingRow(
                                title = stringResource(R.string.gesture_swipe_sides),
                                subtitle = stringResource(R.string.gesture_swipe_sides_description),
                                checked = draftSwipeSidesToSwitch,
                                onCheckedChange = { draftSwipeSidesToSwitch = it },
                            )
                            DraftActionBar(
                                isDirty = gesturesDirty,
                                applyLabel = stringResource(R.string.save),
                                onDiscard = ::discardGesturesDraft,
                                onApply = {
                                    viewModel.applyGestures(
                                        swipeDownQuickAccessEnabled = draftSwipeDownQuickAccess,
                                        swipeUpToHideEnabled = draftSwipeUpToHide,
                                        swipeSidesToSwitchEnabled = draftSwipeSidesToSwitch,
                                    )
                                },
                            )
                        }
                    }

                    item(key = "timing_behavior", contentType = "card") {
                        val defaults = IslandSettings()
                        val behaviorSummary = if (draftAutoCollapse) {
                            stringResource(R.string.behavior_collapse_delay_summary, draftAutoCollapseDelayMs / 1000f)
                        } else {
                            stringResource(R.string.behavior_manual_collapse_summary)
                        }
                        CollapsibleSectionCard(
                            icon = Icons.Rounded.Tune,
                            title = stringResource(R.string.behavior_rules),
                            summary = behaviorSummary,
                            badgeText = if (behaviorDirty) stringResource(R.string.status_unsaved) else null,
                            badgeColor = Color(0xFFF59E0B),
                            expanded = openBehaviorCard,
                            onToggle = { openBehaviorCard = !openBehaviorCard },
                        ) {
                            SliderSettingRow(
                                title = stringResource(R.string.behavior_visible_time),
                                valueLabel = stringResource(R.string.seconds_format, draftEventDurationMs / 1000f),
                                value = draftEventDurationMs.toFloat(),
                                valueRange = 2000f..12000f,
                                onValueChange = { draftEventDurationMs = it.toLong() },
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                            SwitchSettingRow(
                                title = stringResource(R.string.behavior_auto_collapse),
                                subtitle = stringResource(R.string.behavior_auto_collapse_description),
                                checked = draftAutoCollapse,
                                onCheckedChange = { draftAutoCollapse = it },
                            )
                            if (draftAutoCollapse) {
                                SliderSettingRow(
                                    title = stringResource(R.string.behavior_collapse_delay),
                                    valueLabel = stringResource(R.string.seconds_format, draftAutoCollapseDelayMs / 1000f),
                                    value = draftAutoCollapseDelayMs.toFloat(),
                                    valueRange = 2500f..20000f,
                                    onValueChange = { draftAutoCollapseDelayMs = it.toLong() },
                                )
                            }
                            SwitchSettingRow(
                                title = stringResource(R.string.behavior_close_outside),
                                subtitle = stringResource(R.string.behavior_close_outside_description),
                                checked = draftTapOutside,
                                onCheckedChange = { draftTapOutside = it },
                            )
                            SwitchSettingRow(
                                title = stringResource(R.string.behavior_hide_landscape),
                                subtitle = stringResource(R.string.behavior_hide_landscape_description),
                                checked = draftHideLandscape,
                                onCheckedChange = { draftHideLandscape = it },
                            )
                            SwitchSettingRow(
                                title = stringResource(R.string.behavior_show_idle),
                                subtitle = stringResource(R.string.behavior_show_idle_description),
                                checked = draftShowWhenIdle,
                                onCheckedChange = { draftShowWhenIdle = it },
                            )
                            DraftActionBar(
                                isDirty = behaviorDirty,
                                applyLabel = stringResource(R.string.save),
                                factoryResetLabel = stringResource(R.string.reset_defaults),
                                onDiscard = ::discardBehaviorDraft,
                                onApply = {
                                    viewModel.applyBehavior(
                                        eventDisplayDurationMs = draftEventDurationMs,
                                        autoCollapseEnabled = draftAutoCollapse,
                                        autoCollapseDelayMs = draftAutoCollapseDelayMs,
                                        tapOutsideToCollapse = draftTapOutside,
                                        hideInLandscape = draftHideLandscape,
                                        showWhenIdle = draftShowWhenIdle,
                                    )
                                },
                                onFactoryReset = {
                                    draftEventDurationMs = defaults.eventDisplayDurationMs
                                    draftAutoCollapse = defaults.autoCollapseEnabled
                                    draftAutoCollapseDelayMs = defaults.autoCollapseDelayMs
                                    draftTapOutside = defaults.tapOutsideToCollapse
                                    draftHideLandscape = defaults.hideInLandscape
                                    draftShowWhenIdle = defaults.showWhenIdle
                                },
                            )
                        }
                    }
                }

                SettingsTab.MODULES -> {
                    item(key = "modules_list", contentType = "card") {
                        val mediaBlocked = settings.excludedMediaPackages.size
                        val notifBlocked = settings.excludedNotificationPackages.size
                        SectionCard(title = stringResource(R.string.modules_visible_title)) {
                            Text(
                                text = stringResource(R.string.modules_description),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FeatureId.entries.forEachIndexed { index, feature ->
                                if (index > 0) {
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                                }
                                val isEnabled = settings.isFeatureEnabled(feature)
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SwitchSettingRow(
                                        title = stringResource(feature.titleRes),
                                        subtitle = stringResource(feature.subtitleRes),
                                        checked = isEnabled,
                                        onCheckedChange = { enabled ->
                                            viewModel.setFeatureEnabled(feature, enabled)
                                            if (enabled && feature == FeatureId.CALLS && !perms.phoneStateGranted) {
                                                onRequestPhoneState()
                                            }
                                        },
                                    )

                                    val hasInlineOptions = feature == FeatureId.WEATHER ||
                                        feature == FeatureId.MEDIA ||
                                        feature == FeatureId.NOTIFICATIONS ||
                                        feature == FeatureId.BATTERY ||
                                        feature == FeatureId.VOLUME

                                    if (hasInlineOptions) {
                                        AnimatedVisibility(
                                            visible = isEnabled,
                                            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                                            exit = shrinkVertically(tween(160)) + fadeOut(tween(120)),
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 6.dp, bottom = 4.dp)
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(Color.White.copy(alpha = 0.035f))
                                                    .border(
                                                        width = 0.75.dp,
                                                        color = Color.White.copy(alpha = 0.06f),
                                                        shape = RoundedCornerShape(16.dp),
                                                    )
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                when (feature) {
                                                    FeatureId.WEATHER -> WeatherInlineOptions(
                                                        settings = settings,
                                                        weather = weatherState,
                                                        statusMessage = weatherStatusMsg,
                                                        isRefreshing = weatherRefreshing,
                                                        suggestions = weatherSuggestions,
                                                        isSearchingCities = weatherSearchingCities,
                                                        locationGranted = perms.locationGranted,
                                                        onToggleGps = { enableGps ->
                                                            if (enableGps && !perms.locationGranted) {
                                                                onRequestLocation()
                                                            } else {
                                                                viewModel.setWeatherUseGps(enableGps)
                                                                if (enableGps) viewModel.refreshWeatherNow()
                                                            }
                                                        },
                                                        onQueryChange = viewModel::searchWeatherCities,
                                                        onSelectSuggestion = viewModel::selectWeatherSuggestion,
                                                        onClearSuggestions = viewModel::clearWeatherSuggestions,
                                                        onSaveCity = viewModel::setWeatherCityQuery,
                                                        onSelectFahrenheit = viewModel::setWeatherUseFahrenheit,
                                                        onRefresh = viewModel::refreshWeatherNow,
                                                        onRequestLocation = onRequestLocation,
                                                    )

                                                    FeatureId.MEDIA -> {
                                                        ActionSettingRow(
                                                            icon = Icons.Rounded.Apps,
                                                            title = stringResource(R.string.media_apps_title),
                                                            subtitle = if (mediaBlocked == 0) {
                                                                stringResource(R.string.all_apps_allowed)
                                                            } else {
                                                                stringResource(R.string.apps_hidden, mediaBlocked)
                                                            },
                                                            onClick = {
                                                                viewModel.ensureAppsLoaded()
                                                                showMediaFilterDialog = true
                                                            },
                                                        )
                                                        HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                                                        SwitchSettingRow(
                                                            title = stringResource(R.string.media_show_title),
                                                            subtitle = stringResource(R.string.media_show_title_description),
                                                            checked = settings.showMediaTitleInCollapsed,
                                                            onCheckedChange = viewModel::setShowMediaTitleInCollapsed,
                                                        )
                                                    }

                                                    FeatureId.NOTIFICATIONS -> {
                                                        ActionSettingRow(
                                                            icon = Icons.Rounded.Apps,
                                                            title = stringResource(R.string.notification_apps_title),
                                                            subtitle = if (notifBlocked == 0) {
                                                                stringResource(R.string.all_apps_allowed)
                                                            } else {
                                                                stringResource(R.string.apps_hidden, notifBlocked)
                                                            },
                                                            onClick = {
                                                                viewModel.ensureAppsLoaded()
                                                                showNotifFilterDialog = true
                                                            },
                                                        )
                                                        HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                                                        SwitchSettingRow(
                                                            title = stringResource(R.string.notifications_hide_content),
                                                            subtitle = stringResource(R.string.notifications_hide_content_description),
                                                            checked = settings.hideNotificationContent,
                                                            onCheckedChange = viewModel::setHideNotificationContent,
                                                        )
                                                    }

                                                    FeatureId.BATTERY -> SwitchSettingRow(
                                                        title = stringResource(R.string.battery_persistent),
                                                        subtitle = stringResource(R.string.battery_persistent_description),
                                                        checked = settings.showChargingPulse,
                                                        onCheckedChange = viewModel::setShowChargingPulse,
                                                    )

                                                    FeatureId.VOLUME -> SwitchSettingRow(
                                                        title = stringResource(R.string.volume_overlay),
                                                        subtitle = stringResource(R.string.volume_overlay_description),
                                                        checked = settings.showVolumeOverlayOnChange,
                                                        onCheckedChange = viewModel::setShowVolumeOverlayOnChange,
                                                    )

                                                    else -> Unit
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguagePreferenceRow(
    selectedLanguageTag: String,
    onSelect: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val selectorDescription = stringResource(R.string.language_selector_description)
    val selectedLabel = when (selectedLanguageTag) {
        AppLanguage.SPANISH -> stringResource(R.string.language_spanish)
        AppLanguage.ENGLISH -> stringResource(R.string.language_english)
        else -> stringResource(R.string.language_system)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.language_title),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = stringResource(R.string.language_summary),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics {
                        contentDescription = "$selectorDescription: $selectedLabel"
                    },
            ) {
                Text(selectedLabel)
                Spacer(modifier = Modifier.width(4.dp))
                Icon(Icons.Rounded.ExpandMore, contentDescription = null)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                listOf(
                    AppLanguage.SYSTEM to stringResource(R.string.language_system),
                    AppLanguage.SPANISH to stringResource(R.string.language_spanish),
                    AppLanguage.ENGLISH to stringResource(R.string.language_english),
                ).forEach { (tag, label) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            expanded = false
                            onSelect(tag)
                        },
                        trailingIcon = {
                            if (tag == selectedLanguageTag) {
                                Icon(Icons.Rounded.Check, contentDescription = null)
                            }
                        },
                        modifier = Modifier.semantics {
                            selected = tag == selectedLanguageTag
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DraftActionBar(
    isDirty: Boolean,
    applyLabel: String,
    onDiscard: () -> Unit,
    onApply: () -> Unit,
    factoryResetLabel: String? = null,
    onFactoryReset: (() -> Unit)? = null,
) {
    Spacer(modifier = Modifier.height(6.dp))
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isDirty) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xFFF59E0B).copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF59E0B)),
                )
                Text(
                    text = stringResource(R.string.status_unsaved),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFF59E0B),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onDiscard,
                enabled = isDirty,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.discard), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Button(
                onClick = onApply,
                enabled = isDirty,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(applyLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (factoryResetLabel != null && onFactoryReset != null) {
            TextButton(
                onClick = onFactoryReset,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = factoryResetLabel,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BentoQuickActions(
    flashOn: Boolean,
    flashAvailable: Boolean,
    timerActive: Boolean,
    stopwatchActive: Boolean,
    recorderActive: Boolean,
    onToggleFlashlight: () -> Unit,
    onOpenTimer: () -> Unit,
    onOpenStopwatch: () -> Unit,
    onOpenRecorder: () -> Unit,
    onShowVolume: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BentoTile(
                icon = Icons.Rounded.FlashlightOn,
                title = stringResource(R.string.flashlight_title),
                subtitle = when {
                    !flashAvailable -> stringResource(R.string.flashlight_unavailable)
                    flashOn -> stringResource(R.string.flashlight_active)
                    else -> stringResource(R.string.flashlight_inactive)
                },
                active = flashOn,
                enabled = flashAvailable,
                onClick = onToggleFlashlight,
                modifier = Modifier.weight(1f),
            )
            BentoTile(
                icon = Icons.Rounded.Mic,
                title = stringResource(R.string.recorder_title),
                subtitle = if (recorderActive) stringResource(R.string.live_recording) else stringResource(R.string.open_native_app),
                active = recorderActive,
                onClick = onOpenRecorder,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BentoTile(
                icon = Icons.Rounded.Schedule,
                title = stringResource(R.string.timer_title),
                subtitle = if (timerActive) stringResource(R.string.active_in_clock) else stringResource(R.string.open_clock),
                active = timerActive,
                onClick = onOpenTimer,
                modifier = Modifier.weight(1f),
            )
            BentoTile(
                icon = Icons.Rounded.Timer,
                title = stringResource(R.string.stopwatch_title),
                subtitle = if (stopwatchActive) stringResource(R.string.active_in_clock) else stringResource(R.string.open_clock),
                active = stopwatchActive,
                onClick = onOpenStopwatch,
                modifier = Modifier.weight(1f),
            )
        }

        FilledTonalButton(
            onClick = onShowVolume,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.volume_overlay), fontSize = 12.sp)
        }
    }
}

@Composable
private fun BentoTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(
        targetValue = if (active) accent else MaterialTheme.colorScheme.surface,
        animationSpec = tween(180),
        label = "bentoBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(180),
        label = "bentoFg",
    )
    val borderColor = if (active) accent else Color.White.copy(alpha = 0.06f)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (enabled) bg else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
            .border(0.75.dp, borderColor, RoundedCornerShape(20.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    if (active) contentColor.copy(alpha = 0.20f) else accent.copy(alpha = 0.14f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (active) contentColor else accent,
                modifier = Modifier.size(18.dp),
            )
        }

        Column {
            Text(
                text = title,
                color = contentColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                color = contentColor.copy(alpha = 0.68f),
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun WeatherInlineOptions(
    settings: IslandSettings,
    weather: WeatherPayload?,
    statusMessage: Int?,
    isRefreshing: Boolean,
    suggestions: List<GeocodedLocation>,
    isSearchingCities: Boolean,
    locationGranted: Boolean,
    onToggleGps: (Boolean) -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectSuggestion: (GeocodedLocation) -> Unit,
    onClearSuggestions: () -> Unit,
    onSaveCity: (String) -> Unit,
    onSelectFahrenheit: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onRequestLocation: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    var cityInput by rememberSaveable(settings.weatherCityQuery) {
        mutableStateOf(settings.weatherCityQuery)
    }
    var isInputFocused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (weather != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(weather.condition.accentArgb).copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = weatherIconFor(weather.condition),
                        contentDescription = stringResource(weather.condition.labelRes),
                        tint = Color(weather.condition.accentArgb),
                        modifier = Modifier.size(19.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${weather.formatTempWithUnit(settings.weatherUseFahrenheit)} · ${weather.locationName.ifBlank { stringResource(R.string.weather_location) }}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(weatherConditionDescriptionRes(weather.weatherCode, weather.isDay)),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.weather_refresh),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WbSunny,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = if (isRefreshing) {
                        stringResource(R.string.weather_searching)
                    } else {
                        statusMessage?.let { stringResource(it) }
                            ?: stringResource(R.string.weather_setup_city_or_gps)
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (statusMessage != null && weather != null) {
            Text(
                text = stringResource(statusMessage),
                fontSize = 11.sp,
                color = Color(0xFFF59E0B),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.weather_unit_temperature),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = stringResource(R.string.weather_unit_hint),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                TemperatureUnitChip(
                    label = "°C",
                    selected = !settings.weatherUseFahrenheit,
                    onClick = { onSelectFahrenheit(false) },
                )
                TemperatureUnitChip(
                    label = "°F",
                    selected = settings.weatherUseFahrenheit,
                    onClick = { onSelectFahrenheit(true) },
                )
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.05f))

        SwitchSettingRow(
            title = stringResource(R.string.weather_use_gps),
            subtitle = stringResource(R.string.weather_gps_description),
            checked = settings.weatherUseGps,
            onCheckedChange = onToggleGps,
        )

        if (settings.weatherUseGps && !locationGranted) {
            OutlinedButton(
                onClick = onRequestLocation,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.weather_allow_location), fontSize = 12.sp)
            }
        }

        if (!settings.weatherUseGps) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(bringIntoViewRequester),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = cityInput,
                    onValueChange = { next ->
                        cityInput = next
                        onQueryChange(next)
                    },
                    label = { Text(stringResource(R.string.weather_city_hint)) },
                    singleLine = true,
                    trailingIcon = {
                        if (isSearchingCities) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { state ->
                            isInputFocused = state.isFocused
                            if (state.isFocused) {
                                coroutineScope.launch {
                                    delay(220L)
                                    bringIntoViewRequester.bringIntoView()
                                }
                            }
                        },
                )

                val showSuggestionsBox = isInputFocused &&
                    cityInput.trim().length >= 2 &&
                    (suggestions.isNotEmpty() || isSearchingCities)

                LaunchedEffect(suggestions.size, showSuggestionsBox) {
                    if (showSuggestionsBox) {
                        delay(80L)
                        bringIntoViewRequester.bringIntoView()
                    }
                }

                AnimatedVisibility(visible = showSuggestionsBox) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(
                                width = 0.75.dp,
                                color = Color.White.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(14.dp),
                            ),
                    ) {
                        if (isSearchingCities && suggestions.isEmpty()) {
                            Text(
                                text = stringResource(R.string.weather_searching_cities),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        } else {
                            suggestions.forEachIndexed { idx, loc ->
                                if (idx > 0) {
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            cityInput = loc.name
                                            onSelectSuggestion(loc)
                                            focusManager.clearFocus()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LocationOn,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = loc.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        if (loc.region.isNotBlank()) {
                                            Text(
                                                text = loc.region,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            onClearSuggestions()
                            onSaveCity(cityInput)
                            focusManager.clearFocus()
                        },
                        enabled = cityInput.trim().length >= 2 && !isRefreshing,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(if (isRefreshing) R.string.searching else R.string.weather_save_city),
                            fontSize = 12.sp,
                        )
                    }
                    OutlinedButton(
                        onClick = onRefresh,
                        enabled = !isRefreshing && settings.weatherCityQuery.isNotBlank(),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Text(
            text = stringResource(R.string.weather_data_source),
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        )
    }
}

@Composable
private fun CornerPresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) primary else Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TemperatureUnitChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CollapsibleSectionCard(
    icon: ImageVector,
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    badgeText: String? = null,
    badgeColor: Color = Color(0xFFF59E0B),
    content: @Composable ColumnScope.() -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(200),
        label = "sectionChevron",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = 0.75.dp,
                color = if (badgeText == stringResource(R.string.status_unsaved)) {
                    Color(0xFFF59E0B).copy(alpha = 0.35f)
                } else {
                    Color.White.copy(alpha = 0.06f)
                },
                shape = RoundedCornerShape(24.dp),
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = summary,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (badgeText != null) {
                Text(
                    text = badgeText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeColor,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(badgeColor.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = stringResource(if (expanded) R.string.collapse else R.string.expand),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(220)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(170)) + fadeOut(tween(120)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                content()
            }
        }
    }
}

@Composable
private fun PermissionsRowsContent(
    perms: PermissionStatus,
    showAccessibility: Boolean,
    showPhoneState: Boolean,
    showLocation: Boolean,
    onGrantOverlay: () -> Unit,
    onGrantNotifListener: () -> Unit,
    onGrantAccessibility: () -> Unit,
    onRequestPhoneState: () -> Unit,
    onRequestLocation: () -> Unit,
) {
    PermissionRow(
        title = stringResource(R.string.permission_overlay_title),
        reason = stringResource(R.string.permission_overlay_reason),
        granted = perms.canDrawOverlays,
        actionLabel = stringResource(R.string.permission_activate),
        onAction = onGrantOverlay,
    )
    HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
    PermissionRow(
        title = stringResource(R.string.permission_notifications_title),
        reason = stringResource(R.string.permission_notifications_reason),
        granted = perms.notificationListenerEnabled,
        actionLabel = stringResource(R.string.permission_activate),
        onAction = onGrantNotifListener,
    )
    if (showAccessibility) {
        HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
        val needsReconnect = !perms.accessibilityOverlayConnected && perms.accessibilityOverlayEnabled
        PermissionRow(
            title = stringResource(R.string.style_attach_top_title),
            reason = if (needsReconnect) {
                stringResource(R.string.permission_a11y_disconnected)
            } else {
                stringResource(R.string.permission_a11y_optional)
            },
            granted = perms.accessibilityOverlayConnected,
            actionLabel = stringResource(if (needsReconnect) R.string.permission_reactivate else R.string.permission_activate),
            onAction = onGrantAccessibility,
        )
    }
    if (showPhoneState) {
        HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
        PermissionRow(
            title = stringResource(R.string.permission_calls_title),
            reason = stringResource(R.string.permission_calls_reason),
            granted = perms.phoneStateGranted,
            actionLabel = stringResource(R.string.permission_allow),
            onAction = onRequestPhoneState,
        )
    }
    if (showLocation) {
        HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
        PermissionRow(
            title = stringResource(R.string.permission_location_title),
            reason = stringResource(R.string.permission_location_reason),
            granted = perms.locationGranted,
            actionLabel = stringResource(R.string.permission_allow),
            onAction = onRequestLocation,
        )
    }
}

@Composable
private fun ColorCustomizationContent(
    bgArgb: Long,
    accentArgb: Long,
    transparency: Float,
    dynamicColorMode: DynamicColorMode,
    isDirty: Boolean,
    onSelectBg: (Long) -> Unit,
    onSelectAccent: (Long) -> Unit,
    onTransparencyChange: (Float) -> Unit,
    onSelectColorMode: (DynamicColorMode) -> Unit,
    onDiscard: () -> Unit,
    onApply: () -> Unit,
) {
    var activeTarget by rememberSaveable { mutableIntStateOf(1) }
    val selectedArgb = if (activeTarget == 0) bgArgb else accentArgb

    val initialHsv = remember(activeTarget) {
        FloatArray(3).also {
            android.graphics.Color.colorToHSV(selectedArgb.toInt(), it)
        }
    }
    var hue by remember(activeTarget) { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember(activeTarget) { mutableFloatStateOf(initialHsv[1]) }
    var value by remember(activeTarget) { mutableFloatStateOf(initialHsv[2]) }

    LaunchedEffect(selectedArgb, activeTarget) {
        val current = android.graphics.Color.HSVToColor(255, floatArrayOf(hue, sat, value)).toLong() and 0xFFFFFFFFL
        if (current != selectedArgb) {
            val next = FloatArray(3)
            android.graphics.Color.colorToHSV(selectedArgb.toInt(), next)
            hue = next[0]
            sat = next[1]
            value = next[2]
        }
    }

    fun emitColor(h: Float, s: Float, v: Float) {
        val argb = android.graphics.Color.HSVToColor(255, floatArrayOf(h, s, v)).toLong() and 0xFFFFFFFFL
        if (activeTarget == 0) onSelectBg(argb) else onSelectAccent(argb)
    }

    val livePreviewColors = buildIslandColors(
        background = Color(bgArgb),
        accent = Color(accentArgb),
    )
    val ratio = contrastRatio(livePreviewColors.onSurface, livePreviewColors.background)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.color_mode),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DynamicColorMode.entries.forEach { mode ->
                SelectableOptionRow(
                    title = stringResource(mode.labelRes),
                    subtitle = stringResource(mode.descriptionRes),
                    selected = dynamicColorMode == mode,
                    accentColor = MaterialTheme.colorScheme.primary,
                    onClick = { onSelectColorMode(mode) },
                )
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

        if (dynamicColorMode == DynamicColorMode.PER_APP) {
            Text(
                text = stringResource(R.string.color_mode_each_module),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val appSwatches = listOf(
                stringResource(R.string.color_mode_music) to Color(0xFF38BDF8) to stringResource(R.string.color_mode_music_description),
                stringResource(R.string.color_mode_recorder) to Color(0xFFEF4444) to stringResource(R.string.color_mode_recorder_description),
                stringResource(R.string.color_mode_charging) to Color(0xFF4ADE80) to stringResource(R.string.color_mode_charging_description),
                stringResource(R.string.color_mode_stopwatch) to Color(0xFFA855F7) to stringResource(R.string.color_mode_stopwatch_description),
                stringResource(R.string.color_mode_timer) to Color(0xFF7C5CFF) to stringResource(R.string.color_mode_timer_description),
                stringResource(R.string.color_mode_flashlight) to Color(0xFFFBBF24) to stringResource(R.string.color_mode_flashlight_description),
                stringResource(R.string.color_mode_volume) to Color(0xFF38BDF8) to stringResource(R.string.color_mode_volume_description),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                appSwatches.forEach { (pair, desc) ->
                    val (label, swatchColor) = pair
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor),
                            )
                            Text(text = label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                        Text(
                            text = desc,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            // Curated presets (Manual mode)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CuratedThemePresets.forEach { preset ->
                    val isSelected = bgArgb == preset.backgroundArgb && accentArgb == preset.accentArgb
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                } else {
                                    Color.White.copy(alpha = 0.04f)
                                },
                            )
                            .border(
                                width = 0.9.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color.White.copy(alpha = 0.08f)
                                },
                                shape = CircleShape,
                            )
                            .clickable {
                                onSelectBg(preset.backgroundArgb)
                                onSelectAccent(preset.accentArgb)
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(Color(preset.backgroundArgb))
                                .border(2.dp, Color(preset.accentArgb), CircleShape),
                        )
                        Text(
                            text = stringResource(preset.nameRes),
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }

            // Contrast badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(livePreviewColors.background)
                    .border(0.75.dp, livePreviewColors.borderColor, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.color_contrast_auto),
                        color = livePreviewColors.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = stringResource(R.string.color_contrast_ratio, ratio),
                        color = livePreviewColors.onSurfaceMuted,
                        fontSize = 10.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(livePreviewColors.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FlashlightOn,
                            contentDescription = null,
                            tint = livePreviewColors.onAccent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(livePreviewColors.chipBackground),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = null,
                            tint = livePreviewColors.accentOnSurface,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ColorTargetChip(
                    label = stringResource(R.string.color_background),
                    color = Color(bgArgb),
                    selected = activeTarget == 0,
                    onClick = { activeTarget = 0 },
                    modifier = Modifier.weight(1f),
                )
                ColorTargetChip(
                    label = stringResource(R.string.color_primary),
                    color = Color(accentArgb),
                    selected = activeTarget == 1,
                    onClick = { activeTarget = 1 },
                    modifier = Modifier.weight(1f),
                )
            }

            val pureHueColor = Color(android.graphics.Color.HSVToColor(255, floatArrayOf(hue, 1f, 1f)))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp)),
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(activeTarget, hue) {
                            detectTapGestures { offset ->
                                val s = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val v = (1f - offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                sat = s
                                value = v
                                emitColor(hue, s, v)
                            }
                        }
                        .pointerInput(activeTarget, hue) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                val s = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val v = (1f - change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                sat = s
                                value = v
                                emitColor(hue, s, v)
                            }
                        },
                ) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.White, pureHueColor),
                        ),
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black),
                        ),
                    )
                    val cx = sat * size.width
                    val cy = (1f - value) * size.height
                    drawCircle(
                        color = Color.White,
                        radius = 8.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.45f),
                        radius = 9.5.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }

            val hueSpectrum = remember {
                listOf(
                    Color.Red,
                    Color.Yellow,
                    Color.Green,
                    Color.Cyan,
                    Color.Blue,
                    Color.Magenta,
                    Color.Red,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(CircleShape)
                    .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape),
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(activeTarget) {
                            detectTapGestures { offset ->
                                val h = ((offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)) * 360f
                                hue = h
                                emitColor(h, sat, value)
                            }
                        }
                        .pointerInput(activeTarget) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                val h = ((change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)) * 360f
                                hue = h
                                emitColor(h, sat, value)
                            }
                        },
                ) {
                    drawRect(brush = Brush.horizontalGradient(colors = hueSpectrum))
                    val hx = (hue / 360f).coerceIn(0f, 1f) * size.width
                    drawCircle(
                        color = Color.White,
                        radius = 8.dp.toPx(),
                        center = Offset(hx, size.height * 0.5f),
                        style = Stroke(width = 2.2.dp.toPx()),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(selectedArgb))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    )
                    Text(
                        text = "#%06X".format(selectedArgb and 0xFFFFFFL),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SliderSettingRow(
            title = stringResource(R.string.color_darkness),
            valueLabel = "${(transparency * 100).roundToInt()}%",
            value = transparency,
            valueRange = 0.35f..1.0f,
            onValueChange = onTransparencyChange,
        )

        DraftActionBar(
            isDirty = isDirty,
            applyLabel = stringResource(R.string.save),
            onDiscard = onDiscard,
            onApply = onApply,
        )
    }
}

@Composable
private fun ColorTargetChip(
    label: String,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.03f),
            )
            .border(
                width = 0.9.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(color)
                .border(0.75.dp, Color.White.copy(alpha = 0.35f), CircleShape),
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(0.75.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        content()
    }
}

@Composable
private fun ActionSettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = primary,
            ),
        )
    }
}

@Composable
private fun SliderSettingRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(
                text = valueLabel,
                fontSize = 13.sp,
                color = primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = primary,
                activeTrackColor = primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.14f),
            ),
        )
    }
}

@Composable
private fun StyleFinishOptionRow(
    style: IslandStyle,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val swatchShape = CircleShape
    val swatchBorder = when (style) {
        IslandStyle.PURE_BORDERLESS -> null
        IslandStyle.LIQUID_GLASS -> androidx.compose.foundation.BorderStroke(
            width = 1.2.dp,
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.55f), accentColor.copy(alpha = 0.35f), Color.White.copy(alpha = 0.10f)),
            ),
        )
        IslandStyle.OBSIDIAN_EDGE -> androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.06f), Color.Black.copy(alpha = 0.4f)),
            ),
        )
        IslandStyle.AURORA_HALO -> androidx.compose.foundation.BorderStroke(
            width = 1.5.dp,
            brush = Brush.linearGradient(
                listOf(accentColor, Color(0xFF60A5FA), accentColor.copy(alpha = 0.3f)),
            ),
        )
        IslandStyle.FROST_CAPSULE -> androidx.compose.foundation.BorderStroke(
            width = 1.1.dp,
            brush = Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.8f), Color.White.copy(alpha = 0.2f), Color.White.copy(alpha = 0.5f)),
            ),
        )
    }
    val swatchFill = when (style) {
        IslandStyle.PURE_BORDERLESS -> Brush.horizontalGradient(listOf(Color(0xFF000000), Color(0xFF000000)))
        IslandStyle.LIQUID_GLASS -> Brush.verticalGradient(listOf(Color(0xFF272B35), Color(0xFF0B0D12)))
        IslandStyle.OBSIDIAN_EDGE -> Brush.linearGradient(listOf(Color(0xFF23252A), Color(0xFF08090B)))
        IslandStyle.AURORA_HALO -> Brush.linearGradient(
            listOf(accentColor.copy(alpha = 0.36f), Color(0xFF0B0D12), Color(0xFF818CF8).copy(alpha = 0.26f)),
        )
        IslandStyle.FROST_CAPSULE -> Brush.linearGradient(listOf(Color(0xFF647082), Color(0xFF3E4654)))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) accentColor.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.03f),
            )
            .border(
                width = 0.9.dp,
                color = if (selected) accentColor.copy(alpha = 0.65f) else Color.Transparent,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(42.dp)
                .height(22.dp)
                .clip(swatchShape)
                .background(brush = swatchFill)
                .then(
                    if (swatchBorder != null) {
                        Modifier.border(swatchBorder, swatchShape)
                    } else {
                        Modifier
                    },
                ),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(style.labelRes), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = stringResource(style.descriptionRes),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = stringResource(R.string.selected),
                tint = accentColor,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SelectableOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) accentColor.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.03f),
            )
            .border(
                width = 0.9.dp,
                color = if (selected) accentColor.copy(alpha = 0.65f) else Color.Transparent,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = stringResource(R.string.selected),
                tint = accentColor,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    reason: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = if (granted) primary else Color(0xFFF59E0B),
                modifier = Modifier.padding(top = 2.dp).size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = reason,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (granted) {
            Text(
                text = stringResource(R.string.active),
                color = primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        } else {
            FilledTonalButton(
                onClick = onAction,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = primary.copy(alpha = 0.18f),
                    contentColor = primary,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(actionLabel, fontSize = 12.sp)
            }
        }
    }
}

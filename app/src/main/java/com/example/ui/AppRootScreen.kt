package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.LocalAppHapticsEnabled
import com.example.ui.components.PermissionOnboardingSheet
import com.example.ui.components.ScheduleEditorSheet
import com.example.ui.components.ScheduleLongPressSheet
import com.example.ui.components.SmartDraftPreviewSheet
import com.example.ui.components.SmartQuickCaptureSheet
import com.example.ui.components.rememberAppHaptics
import com.example.ui.mine.MineScreen
import com.example.ui.navigation.AppDestination
import com.example.ui.smart.SmartCaptureUiState
import com.example.ui.smart.SmartCaptureViewModel
import com.example.ui.study.StudyScreen
import com.example.ui.study.StudyViewModel
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import com.example.ui.theme.FlowTheme
import com.example.ui.timetable.TimetableScreen
import com.example.ui.timetable.TimetableViewModel
import com.example.ui.update.AppUpdateViewModel
import com.example.ui.update.UpdateAvailableDialog
import com.example.update.AppUpdateChecker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AppRootScreen(
    scheduleViewModel: ScheduleViewModel,
    timetableViewModel: TimetableViewModel,
    studyViewModel: StudyViewModel,
    smartCaptureViewModel: SmartCaptureViewModel,
    appUpdateViewModel: AppUpdateViewModel,
    deepLinkDestination: AppDestination?,
    onDeepLinkConsumed: () -> Unit,
    pendingShortcutAction: String? = null,
    onShortcutActionConsumed: () -> Unit = {},
    onRequestPostNotifications: () -> Unit,
    onOpenPromotedSettings: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenDndPolicySettings: () -> Unit,
) {
    // Timetable is the default home tab
    var currentTab by rememberSaveable { mutableStateOf(AppDestination.TIMETABLE) }
    val scheduleState by scheduleViewModel.uiState.collectAsStateWithLifecycle()
    val timetableState by timetableViewModel.uiState.collectAsStateWithLifecycle()
    val smartState by smartCaptureViewModel.uiState.collectAsStateWithLifecycle()
    val updateState by appUpdateViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarEvent by scheduleViewModel.snackbarEvent.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val colorScheme = MaterialTheme.colorScheme
    val flowColors = FlowTheme.colors
    val context = LocalContext.current
    val undoLabel = stringResource(R.string.action_undo)
    val testTitle = stringResource(R.string.test_schedule_title)
    val testNotes = stringResource(R.string.test_schedule_notes)

    LaunchedEffect(Unit) {
        appUpdateViewModel.maybeAutoCheckOnStartup()
    }

    LaunchedEffect(deepLinkDestination) {
        if (deepLinkDestination != null) {
            currentTab = deepLinkDestination
            onDeepLinkConsumed()
        }
    }

    LaunchedEffect(pendingShortcutAction) {
        when (pendingShortcutAction) {
            com.example.MainActivity.ACTION_SHORTCUT_SMART_CAPTURE -> {
                smartCaptureViewModel.openInputSheet()
                onShortcutActionConsumed()
            }
            com.example.MainActivity.ACTION_SHORTCUT_NEW_SCHEDULE -> {
                currentTab = AppDestination.SCHEDULE
                scheduleViewModel.openNewScheduleEditor()
                onShortcutActionConsumed()
            }
            com.example.MainActivity.ACTION_SHORTCUT_TODAY_TIMETABLE -> {
                currentTab = AppDestination.TIMETABLE
                onShortcutActionConsumed()
            }
        }
    }

    LaunchedEffect(snackbarEvent?.id) {
        val event = snackbarEvent ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        val result = snackbarHostState.showSnackbar(
            message = event.message,
            actionLabel = if (event.canUndoDelete) undoLabel else null,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed && event.canUndoDelete) {
            scheduleViewModel.undoDelete()
        }
        scheduleViewModel.consumeSnackbar()
    }

    // Back press on secondary tabs returns to the default Timetable tab
    BackHandler(enabled = currentTab != AppDestination.TIMETABLE) {
        currentTab = AppDestination.TIMETABLE
    }

    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val autoDismissJob = launch {
                delay(1_400L)
                snackbarHostState.currentSnackbarData?.dismiss()
            }
            try {
                snackbarHostState.showSnackbar(
                    message = msg,
                    duration = SnackbarDuration.Short,
                )
            } finally {
                autoDismissJob.cancel()
            }
        }
    }

    val triggerTestFluidCloud: () -> Unit = {
        scheduleViewModel.triggerFluidCloudTest(
            title = testTitle,
            notes = testNotes,
        )
    }
    val stopTestFluidCloud: () -> Unit = {
        scheduleViewModel.stopFluidCloudTest()
    }

    // Subtle Gemini-inspired ambient blue-violet top atmospheric glow behind the transparent status bar
    val glowPrimary = flowColors.glowPrimary.copy(alpha = if (flowColors.isDark) 0.13f else 0.065f)
    val glowSecondary = flowColors.glowSecondary.copy(alpha = if (flowColors.isDark) 0.10f else 0.05f)

    CompositionLocalProvider(
        LocalAppHapticsEnabled provides timetableState.settings.hapticFeedbackEnabled,
    ) {
    val haptics = rememberAppHaptics()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowPrimary, Color.Transparent),
                        center = Offset(size.width * 0.18f, size.height * 0.04f),
                        radius = size.width * 0.85f,
                    ),
                    radius = size.width * 0.85f,
                    center = Offset(size.width * 0.18f, size.height * 0.04f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowSecondary, Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.08f),
                        radius = size.width * 0.72f,
                    ),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.88f, size.height * 0.08f),
                )
            },
    ) {
        val useNavigationRail = maxWidth >= 600.dp

        if (useNavigationRail) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding),
                ) {
                    NavigationRail(
                        containerColor = colorScheme.surfaceContainerLow,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        AppDestination.entries.forEach { destination ->
                            val selected = currentTab == destination
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    haptics.tick()
                                    currentTab = destination
                                },
                                icon = {
                                    val showUpdateDot = destination == AppDestination.MINE && updateState.availableRelease != null
                                    BadgedBox(
                                        badge = {
                                            if (showUpdateDot) {
                                                Badge(containerColor = colorScheme.error)
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                            contentDescription = destination.label,
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = destination.label,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = colorScheme.onPrimaryContainer,
                                    selectedTextColor = colorScheme.primary,
                                    indicatorColor = colorScheme.primaryContainer,
                                    unselectedIconColor = colorScheme.onSurfaceVariant,
                                    unselectedTextColor = colorScheme.onSurfaceVariant,
                                ),
                                modifier = Modifier.testTag(destination.testTag),
                            )
                        }
                    }

                    VerticalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.65f))

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        TabContentHost(
                            currentTab = currentTab,
                            scheduleViewModel = scheduleViewModel,
                            timetableViewModel = timetableViewModel,
                            studyViewModel = studyViewModel,
                            smartCaptureViewModel = smartCaptureViewModel,
                            appUpdateViewModel = appUpdateViewModel,
                            smartState = smartState,
                            onShowMessage = showMessage,
                            onOpenPermissions = { scheduleViewModel.openPermissionSheet() },
                            onOpenDndPolicySettings = onOpenDndPolicySettings,
                            onTriggerFluidCloudTest = triggerTestFluidCloud,
                            onStopFluidCloudTest = stopTestFluidCloud,
                        )
                    }
                }
            }
        } else {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    Column {
                        HorizontalDivider(
                            thickness = 0.75.dp,
                            color = colorScheme.outlineVariant.copy(alpha = 0.55f),
                        )
                        NavigationBar(
                            containerColor = colorScheme.surfaceContainerLow,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets.navigationBars,
                        ) {
                            AppDestination.entries.forEach { destination ->
                                val selected = currentTab == destination
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        haptics.tick()
                                        currentTab = destination
                                    },
                                    icon = {
                                        val showUpdateDot = destination == AppDestination.MINE && updateState.availableRelease != null
                                        BadgedBox(
                                            badge = {
                                                if (showUpdateDot) {
                                                    Badge(containerColor = colorScheme.error)
                                                }
                                            },
                                        ) {
                                            Icon(
                                                imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                                contentDescription = destination.label,
                                            )
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = destination.label,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = colorScheme.onPrimaryContainer,
                                        selectedTextColor = colorScheme.primary,
                                        indicatorColor = colorScheme.primaryContainer,
                                        unselectedIconColor = colorScheme.onSurfaceVariant,
                                        unselectedTextColor = colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier.testTag(destination.testTag),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding),
                ) {
                    TabContentHost(
                        currentTab = currentTab,
                        scheduleViewModel = scheduleViewModel,
                        timetableViewModel = timetableViewModel,
                        studyViewModel = studyViewModel,
                        smartCaptureViewModel = smartCaptureViewModel,
                        appUpdateViewModel = appUpdateViewModel,
                        smartState = smartState,
                        onShowMessage = showMessage,
                        onOpenPermissions = { scheduleViewModel.openPermissionSheet() },
                        onOpenDndPolicySettings = onOpenDndPolicySettings,
                        onTriggerFluidCloudTest = triggerTestFluidCloud,
                        onStopFluidCloudTest = stopTestFluidCloud,
                    )
                }
            }
        }
    }

    if (smartState.showInputSheet) {
        SmartQuickCaptureSheet(
            value = smartState.inputText,
            isParsing = smartState.isParsing,
            isCustomAiReady = smartState.customAiConfig.isReady,
            customAiDomain = smartState.customAiConfig.targetHost,
            onValueChange = { smartCaptureViewModel.updateInput(it) },
            onSubmit = { smartCaptureViewModel.submitQuickInput(showMessage) },
            onDismiss = { smartCaptureViewModel.dismissInputSheet() },
        )
    }

    if (smartState.showPreviewSheet && smartState.drafts.isNotEmpty()) {
        SmartDraftPreviewSheet(
            drafts = smartState.drafts,
            parseSource = smartState.parseSource,
            parseNotice = smartState.parseNotice,
            isSaving = smartState.isSaving,
            onUpdateDraft = { smartCaptureViewModel.updateDraft(it) },
            onRemoveDraft = { smartCaptureViewModel.removeDraft(it) },
            onConfirm = { smartCaptureViewModel.confirmAndCommit(showMessage) },
            onDismiss = { smartCaptureViewModel.dismissPreview() },
        )
    }

    if (scheduleState.showPermissionSheet) {
        PermissionOnboardingSheet(
            status = scheduleState.permissionStatus,
            onRequestPostNotifications = onRequestPostNotifications,
            onOpenPromotedSettings = onOpenPromotedSettings,
            onOpenExactAlarmSettings = onOpenExactAlarmSettings,
            onOpenDndPolicySettings = onOpenDndPolicySettings,
            onDismiss = { scheduleViewModel.dismissPermissionSheet() },
        )
    }
    val pendingRelease = updateState.availableRelease
    if (updateState.showUpdateDialog && pendingRelease != null) {
        val openUnknownSources: () -> Unit = {
            runCatching {
                context.startActivity(AppUpdateChecker.buildUnknownSourcesSettingsIntent(context))
            }.onFailure {
                showMessage("无法直接跳转设置，请在系统设置中允许本应用安装未知来源应用")
            }
        }
        val launchInstaller: () -> Unit = {
            appUpdateViewModel.tryInstallOrRequestPermission(
                context = context,
                onOpenUnknownSources = openUnknownSources,
                onShowMessage = showMessage,
            )
        }
        UpdateAvailableDialog(
            release = pendingRelease,
            selectedMirrorSource = updateState.selectedMirrorSource,
            onSelectMirrorSource = { appUpdateViewModel.setUpdateMirrorSource(it) },
            onDismiss = { appUpdateViewModel.dismissUpdateDialog() },
            onShowMessage = showMessage,
            downloadState = updateState.downloadState,
            onStartInAppUpdate = {
                appUpdateViewModel.startInAppUpdate {
                    launchInstaller()
                }
            },
            onCancelDownload = { appUpdateViewModel.cancelDownload() },
            onInstallApk = launchInstaller,
        )
    }

    if (scheduleState.showEditorSheet) {
        ScheduleEditorSheet(
            editingSchedule = scheduleState.editingSchedule,
            customTags = scheduleState.customTags,
            onAddCustomTag = { name, hex, iconKey -> scheduleViewModel.addCustomTag(name, hex, iconKey) },
            onUpdateCustomTag = { id, name, hex, iconKey -> scheduleViewModel.updateCustomTag(id, name, hex, iconKey) },
            onDeleteCustomTag = { id -> scheduleViewModel.deleteCustomTag(id) },
            onDismiss = { scheduleViewModel.dismissEditorSheet() },
            onSave = { id, title, notes, start, end, repeat, lead, cat, customTagId, customTagName, customTagColorHex ->
                scheduleViewModel.saveSchedule(
                    existingId = id,
                    title = title,
                    notes = notes,
                    startTimeMillis = start,
                    endTimeMillis = end,
                    repeatRule = repeat,
                    reminderMinutesBefore = lead,
                    category = cat,
                    customTagId = customTagId,
                    customTagName = customTagName,
                    customTagColorHex = customTagColorHex,
                )
            },
            onDelete = if (scheduleState.editingSchedule != null) {
                { scheduleViewModel.deleteSchedule(it) }
            } else {
                null
            },
            onOpenSmartCapture = { smartCaptureViewModel.openInputSheet() },
        )
    }

    scheduleState.quickActionSchedule?.let { targetSchedule ->
        val activeReReminder = remember(targetSchedule.id, scheduleState.reReminderVersion) {
            scheduleViewModel.getScheduleReReminderMillis(targetSchedule.id)
        }
        ScheduleLongPressSheet(
            schedule = targetSchedule,
            nowMillis = scheduleState.nowMillis,
            customTags = scheduleState.customTags,
            activeReReminderMillis = activeReReminder,
            onDismiss = { scheduleViewModel.dismissQuickActionMenu() },
            onMoveToDate = { targetDateMillis ->
                scheduleViewModel.moveScheduleToDate(targetSchedule, targetDateMillis)
            },
            onSelectTag = { category, customTag ->
                scheduleViewModel.updateScheduleTag(targetSchedule, category, customTag)
            },
            onSetReminderLead = { minutes ->
                scheduleViewModel.updateScheduleReminderLead(targetSchedule, minutes)
            },
            onScheduleReReminder = { minutes ->
                scheduleViewModel.scheduleItemReReminder(targetSchedule, minutes)
            },
            onCancelReReminder = {
                scheduleViewModel.cancelItemReReminder(targetSchedule)
            },
            onToggleComplete = {
                scheduleViewModel.toggleComplete(targetSchedule)
            },
            onEdit = {
                scheduleViewModel.openEditScheduleEditor(targetSchedule)
            },
            onDelete = {
                scheduleViewModel.deleteSchedule(targetSchedule)
            },
        )
    }
    }
}

@Composable
private fun TabContentHost(
    currentTab: AppDestination,
    scheduleViewModel: ScheduleViewModel,
    timetableViewModel: TimetableViewModel,
    studyViewModel: StudyViewModel,
    smartCaptureViewModel: SmartCaptureViewModel,
    appUpdateViewModel: AppUpdateViewModel,
    smartState: SmartCaptureUiState,
    onShowMessage: (String) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenDndPolicySettings: () -> Unit,
    onTriggerFluidCloudTest: () -> Unit,
    onStopFluidCloudTest: () -> Unit,
) {
    AnimatedContent(
        targetState = currentTab,
        transitionSpec = {
            val direction = if (targetState.ordinal >= initialState.ordinal) 1 else -1
            val enterSpec = tween<androidx.compose.ui.unit.IntOffset>(
                durationMillis = 220,
                easing = FastOutSlowInEasing,
            )
            val exitSpec = tween<androidx.compose.ui.unit.IntOffset>(
                durationMillis = 200,
                easing = FastOutSlowInEasing,
            )
            (fadeIn(animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)) +
                slideInHorizontally(animationSpec = enterSpec) { fullWidth ->
                    direction * (fullWidth / 24)
                }) togetherWith (
                fadeOut(animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)) +
                    slideOutHorizontally(animationSpec = exitSpec) { fullWidth ->
                        -direction * (fullWidth / 32)
                    }
                ) using SizeTransform(clip = false)
        },
        label = "root_tab_transition",
    ) { tab ->
        when (tab) {
            AppDestination.SCHEDULE -> HomeScreen(
                viewModel = scheduleViewModel,
                onOpenSmartCapture = { smartCaptureViewModel.openInputSheet() },
            )

            AppDestination.TIMETABLE -> {
                val scheduleUiState = scheduleViewModel.uiState.collectAsStateWithLifecycle().value
                TimetableScreen(
                    viewModel = timetableViewModel,
                    schedules = scheduleUiState.allSchedules,
                    activeLiveActivity = scheduleUiState.activeLiveActivity,
                    permissionStatus = scheduleUiState.permissionStatus,
                    onToggleScheduleComplete = { scheduleViewModel.toggleComplete(it) },
                    onEditSchedule = { scheduleViewModel.openEditScheduleEditor(it) },
                    onLongClickSchedule = { scheduleViewModel.openQuickActionMenu(it) },
                    onOpenSmartCapture = { smartCaptureViewModel.openInputSheet() },
                    onShowMessage = onShowMessage,
                    onOpenPermissions = onOpenPermissions,
                )
            }

            AppDestination.STUDY -> StudyScreen(
                viewModel = studyViewModel,
                onShowMessage = onShowMessage,
                onOpenDndPolicySettings = onOpenDndPolicySettings,
            )

            AppDestination.MINE -> MineScreen(
                timetableViewModel = timetableViewModel,
                scheduleViewModel = scheduleViewModel,
                smartCaptureViewModel = smartCaptureViewModel,
                appUpdateViewModel = appUpdateViewModel,
                onOpenPermissions = onOpenPermissions,
                onOpenDndPolicySettings = onOpenDndPolicySettings,
                onTriggerFluidCloudTest = onTriggerFluidCloudTest,
                onStopFluidCloudTest = onStopFluidCloudTest,
                onShowMessage = onShowMessage,
            )
        }
    }
}

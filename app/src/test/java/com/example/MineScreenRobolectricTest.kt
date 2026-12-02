package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.ui.ScheduleViewModel
import com.example.ui.mine.MineScreen
import com.example.ui.smart.SmartCaptureViewModel
import com.example.ui.theme.FlowScheduleTheme
import com.example.ui.timetable.TimetableViewModel
import com.example.ui.update.AppUpdateViewModel
import kotlinx.coroutines.flow.first
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MineScreenRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `mine screen groups start with group 1 expanded and groups 2 to 4 collapsed then expand on click`() {
        val app = ApplicationProvider.getApplicationContext<ScheduleApp>()
        val container = app.container
        val scheduleVm = ScheduleViewModel(
            repository = container.scheduleRepository,
            preferencesRepository = container.preferencesRepository,
            liveUpdateManager = container.liveUpdateManager,
        )
        val timetableVm = TimetableViewModel(
            timetableRepository = container.timetableRepository,
            preferencesRepository = container.preferencesRepository,
            liveUpdateCoordinator = container.liveUpdateCoordinator,
        )
        val smartVm = SmartCaptureViewModel(
            orchestrator = container.smartCaptureOrchestrator,
            preferencesRepository = container.preferencesRepository,
        )
        val updateVm = AppUpdateViewModel(
            preferencesRepository = container.preferencesRepository,
        )

        val vmStore = ViewModelStore().apply {
            put("schedule", scheduleVm)
            put("timetable", timetableVm)
            put("smart", smartVm)
            put("update", updateVm)
        }
        try {
            composeTestRule.setContent {
                FlowScheduleTheme {
                    MineScreen(
                        timetableViewModel = timetableVm,
                        scheduleViewModel = scheduleVm,
                        smartCaptureViewModel = smartVm,
                        appUpdateViewModel = updateVm,
                        onOpenPermissions = {},
                        onOpenDndPolicySettings = {},
                        onTriggerFluidCloudTest = {},
                        onShowMessage = {},
                    )
                }
            }

            composeTestRule.waitForIdle()

            // Overview card displays single-line version + build and privacy badge
            composeTestRule.onNodeWithTag("mine_app_version_badge").assertIsDisplayed()
            composeTestRule.onNodeWithText("本地优先 · 零数据收集").assertIsDisplayed()

            // Group 1 expanded by default
            composeTestRule.onNodeWithTag("mine_group_notification_header").assertIsDisplayed()
            composeTestRule.onNodeWithTag("mine_permissions_button").assertExists()

            // Groups 2, 3, 4 collapsed by default
            composeTestRule.onNodeWithTag("mine_switch_haptic_feedback").assertDoesNotExist()
            composeTestRule.onNodeWithTag("mine_export_json_button").assertDoesNotExist()
            composeTestRule.onNodeWithTag("mine_test_fluid_cloud_button").assertDoesNotExist()
            composeTestRule.onNodeWithTag("mine_about_help_entry").assertDoesNotExist()

            // Expand Group 2: Appearance & Interaction
            composeTestRule.onNodeWithTag("mine_lazy_list")
                .performScrollToKey("group_appearance_interaction")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mine_group_appearance_header").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mine_switch_haptic_feedback").assertExists()

            // Expand Group 3: Smart Parsing & Data Backup
            composeTestRule.onNodeWithTag("mine_lazy_list")
                .performScrollToKey("group_ai_backup")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mine_group_ai_backup_header").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mine_export_json_button").assertExists()

            // Expand Group 4: Advanced Debugging & About
            composeTestRule.onNodeWithTag("mine_lazy_list")
                .performScrollToKey("group_advanced_about")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mine_group_advanced_header").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mine_test_fluid_cloud_button").assertExists()
            composeTestRule.onNodeWithTag("mine_update_mirror_official_direct").assertExists()
            composeTestRule.onNodeWithTag("mine_update_mirror_fast_mirror").assertExists()
            composeTestRule.onNodeWithTag("mine_update_mirror_stable_mirror").assertExists()
            composeTestRule.onNodeWithTag("mine_about_help_entry").assertExists()
            composeTestRule.onNodeWithTag("mine_stop_fluid_cloud_button").assertDoesNotExist()
        } finally {
            vmStore.clear()
        }
    }

    @Test
    fun `update available dialog renders 3 mirror chips and updates selected route`() {
        val release = com.example.update.ReleaseInfo(
            tagName = "v2.2.9",
            versionName = "2.2.9",
            releaseNotes = "双路并发检查更新与三线路下载",
            downloadUrl = "https://github.com/xialia-cheng/ripple-plan/releases/download/v2.2.9/RipplePlan-v2.2.9-release.apk",
            releasePageUrl = "https://github.com/xialia-cheng/ripple-plan/releases/tag/v2.2.9",
            hasApkAsset = true,
        )
        var selectedRoute = com.example.data.UpdateMirrorSource.OFFICIAL_DIRECT
        composeTestRule.setContent {
            FlowScheduleTheme {
                com.example.ui.update.UpdateAvailableDialog(
                    release = release,
                    selectedMirrorSource = selectedRoute,
                    onSelectMirrorSource = { selectedRoute = it },
                    onDismiss = {},
                    onShowMessage = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_available_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_dialog_mirror_official_direct").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_dialog_mirror_fast_mirror").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_dialog_mirror_stable_mirror").assertIsDisplayed()

        composeTestRule.onNodeWithTag("update_dialog_mirror_fast_mirror").performClick()
        composeTestRule.waitForIdle()
        org.junit.Assert.assertEquals(com.example.data.UpdateMirrorSource.FAST_MIRROR, selectedRoute)
    }

    @Test
    fun `import quick guide card collapses by default and expands with copyable CSV template`() {
        var copiedLabel = ""
        var copiedText = ""
        composeTestRule.setContent {
            FlowScheduleTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                    com.example.ui.components.TimetableImportQuickGuideCard(
                        onCopyTemplate = { label, text ->
                            copiedLabel = label
                            copiedText = text
                        },
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("import_quick_guide_header").assertIsDisplayed()
        composeTestRule.onNodeWithTag("import_quick_guide_content").assertDoesNotExist()

        composeTestRule.onNodeWithTag("import_quick_guide_header").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("import_quick_guide_content").assertIsDisplayed()
        composeTestRule.onNodeWithTag("import_guide_copy_csv_template_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        org.junit.Assert.assertEquals("标准 CSV 模板", copiedLabel)
        org.junit.Assert.assertEquals(
            com.example.data.TimetableImportExport.SAMPLE_CSV_TEMPLATE,
            copiedText,
        )
    }

    @Test
    fun `about help license sheet renders 4 expandable tutorial sections covering import and rom anti-kill`() {
        composeTestRule.setContent {
            FlowScheduleTheme {
                com.example.ui.mine.AboutHelpLicenseSheet(
                    onDismiss = {},
                    onShowMessage = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tutorial_section_1_header")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("tutorial_section_1_content").assertExists()
        composeTestRule.onNodeWithTag("tutorial_section_3_content").assertDoesNotExist()

        composeTestRule.onNodeWithTag("tutorial_section_3_header")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tutorial_section_3_content").assertExists()

        composeTestRule.onNodeWithTag("tutorial_section_4_header")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tutorial_section_4_content").assertExists()
    }

    @Test
    fun `fluid cloud test card shows stop test button when active test exists and triggers stop callback`() {
        val app = ApplicationProvider.getApplicationContext<ScheduleApp>()
        val container = app.container
        kotlinx.coroutines.runBlocking {
            app.awaitInitialSync()
            container.scheduleRepository.createTestFluidCloudSchedule("高等数学", "@教A-301")
        }

        val scheduleVm = ScheduleViewModel(
            repository = container.scheduleRepository,
            preferencesRepository = container.preferencesRepository,
            liveUpdateManager = container.liveUpdateManager,
        )
        val timetableVm = TimetableViewModel(
            timetableRepository = container.timetableRepository,
            preferencesRepository = container.preferencesRepository,
            liveUpdateCoordinator = container.liveUpdateCoordinator,
        )
        val smartVm = SmartCaptureViewModel(
            orchestrator = container.smartCaptureOrchestrator,
            preferencesRepository = container.preferencesRepository,
        )
        val updateVm = AppUpdateViewModel(
            preferencesRepository = container.preferencesRepository,
        )

        val vmStore = ViewModelStore().apply {
            put("schedule", scheduleVm)
            put("timetable", timetableVm)
            put("smart", smartVm)
            put("update", updateVm)
        }
        try {
            var stopCalled = false
            composeTestRule.setContent {
                FlowScheduleTheme {
                    MineScreen(
                        timetableViewModel = timetableVm,
                        scheduleViewModel = scheduleVm,
                        smartCaptureViewModel = smartVm,
                        appUpdateViewModel = updateVm,
                        onOpenPermissions = {},
                        onOpenDndPolicySettings = {},
                        onTriggerFluidCloudTest = {},
                        onStopFluidCloudTest = { stopCalled = true },
                        onShowMessage = {},
                    )
                }
            }

            composeTestRule.waitUntil(timeoutMillis = 15_000L) {
                scheduleVm.uiState.value.hasActiveTestSchedule
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mine_lazy_list")
                .performScrollToKey("group_advanced_about")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mine_group_advanced_header").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mine_lazy_list")
                .performScrollToKey("mine_bottom_spacer")
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("mine_stop_fluid_cloud_button")
                .assertExists()
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            composeTestRule.onNodeWithText("停止测试").assertIsDisplayed()
            composeTestRule.waitForIdle()
            org.junit.Assert.assertTrue(stopCalled)
        } finally {
            vmStore.clear()
            kotlinx.coroutines.runBlocking {
                container.scheduleRepository.stopTestFluidCloudSchedules()
            }
        }
    }

    @Test
    fun `fluid cloud disclosure exposes short capsule toggle and persists selection`() {
        val app = ApplicationProvider.getApplicationContext<ScheduleApp>()
        val container = app.container
        kotlinx.coroutines.runBlocking {
            app.awaitInitialSync()
            container.preferencesRepository.setFluidCloudShortCapsuleText(false)
        }

        val scheduleVm = ScheduleViewModel(
            repository = container.scheduleRepository,
            preferencesRepository = container.preferencesRepository,
            liveUpdateManager = container.liveUpdateManager,
        )
        val timetableVm = TimetableViewModel(
            timetableRepository = container.timetableRepository,
            preferencesRepository = container.preferencesRepository,
            liveUpdateCoordinator = container.liveUpdateCoordinator,
        )
        val smartVm = SmartCaptureViewModel(
            orchestrator = container.smartCaptureOrchestrator,
            preferencesRepository = container.preferencesRepository,
        )
        val updateVm = AppUpdateViewModel(
            preferencesRepository = container.preferencesRepository,
        )
        val vmStore = ViewModelStore().apply {
            put("schedule", scheduleVm)
            put("timetable", timetableVm)
            put("smart", smartVm)
            put("update", updateVm)
        }
        try {
            composeTestRule.setContent {
                FlowScheduleTheme {
                    MineScreen(
                        timetableViewModel = timetableVm,
                        scheduleViewModel = scheduleVm,
                        smartCaptureViewModel = smartVm,
                        appUpdateViewModel = updateVm,
                        onOpenPermissions = {},
                        onOpenDndPolicySettings = {},
                        onTriggerFluidCloudTest = {},
                        onShowMessage = {},
                    )
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mine_fc_fields_toggle")
                .performScrollTo()
                .performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mine_switch_fc_short_capsule")
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            val deadline = System.currentTimeMillis() + 5_000L
            while (!timetableVm.uiState.value.settings.fluidCloudShortCapsuleText) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                composeTestRule.waitForIdle()
                if (timetableVm.uiState.value.settings.fluidCloudShortCapsuleText) break
                if (System.currentTimeMillis() >= deadline) {
                    org.junit.Assert.fail("Expected fluidCloudShortCapsuleText to become true within 5000ms")
                }
                Thread.sleep(20L)
            }
        } finally {
            kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                    container.preferencesRepository.setFluidCloudShortCapsuleText(false)
                }
            }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            vmStore.clear()
        }
    }
}

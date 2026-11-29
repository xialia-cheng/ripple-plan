package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.UpdateMirrorSource
import com.example.ui.components.FlowCircularProgressBar
import com.example.ui.components.FlowLinearProgressBar
import com.example.ui.components.FlowLoadingBanner
import com.example.ui.theme.FlowScheduleTheme
import com.example.ui.update.ApkDownloadState
import com.example.ui.update.AppUpdateViewModel
import com.example.ui.update.UpdateAvailableDialog
import com.example.update.ApkDownloadResult
import com.example.update.ApkInstallLaunchResult
import com.example.update.AppUpdateChecker
import com.example.update.ReleaseInfo
import com.example.update.UpdateCheckResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateAndMotionRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleRelease = ReleaseInfo(
        tagName = "v9.9.9",
        versionName = "9.9.9",
        releaseNotes = "1. 应用内下载与覆盖安装\n2. Material 3 主题自适应进度条与防掉帧动效",
        downloadUrl = "https://github.com/xialia-cheng/ripple-plan/releases/download/v9.9.9/RipplePlan-v9.9.9.apk",
        releasePageUrl = "https://github.com/xialia-cheng/ripple-plan/releases/tag/v9.9.9",
        hasApkAsset = true,
    )

    @Test
    fun `manifest declares install packages permission and FileProvider resolves updates apk uri`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        @Suppress("DEPRECATION")
        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_PROVIDERS,
        )
        val permissions = pkgInfo.requestedPermissions?.toList().orEmpty()
        assertTrue(
            "REQUEST_INSTALL_PACKAGES must be declared in AndroidManifest.xml",
            Manifest.permission.REQUEST_INSTALL_PACKAGES in permissions,
        )

        val expectedAuthority = "${context.packageName}.fileprovider"
        val fileProvider = pkgInfo.providers?.firstOrNull {
            it.authority == expectedAuthority
        }
        assertTrue("FileProvider with authority $expectedAuthority must be configured", fileProvider != null)
        assertFalse("FileProvider must not be exported", fileProvider!!.exported)
        assertTrue("FileProvider must grantUriPermissions", fileProvider.grantUriPermissions)

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val apkFile = File(updatesDir, "RipplePlan-v9.9.9.apk").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00))
        }
        try {
            val contentUri = AppUpdateChecker.resolveApkContentUri(context, apkFile)
            assertEquals("content", contentUri.scheme)
            assertEquals(expectedAuthority, contentUri.authority)
            assertEquals("/updates/RipplePlan-v9.9.9.apk", contentUri.path)

            val installIntent = AppUpdateChecker.buildInstallApkIntent(context, apkFile)
            assertEquals(Intent.ACTION_VIEW, installIntent.action)
            assertEquals("application/vnd.android.package-archive", installIntent.type)
            assertEquals(contentUri, installIntent.data)
            assertTrue((installIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        } finally {
            apkFile.delete()
        }
    }

    @Test
    fun `streaming apk download reports progress validates PK magic routes mirrors and cleans stale cache`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testCacheDir = File(context.cacheDir, "test_updates_stream_${System.nanoTime()}").apply { mkdirs() }
        val updatesDir = AppUpdateChecker.resolveUpdatesDir(testCacheDir).apply { mkdirs() }
        val staleApk = File(updatesDir, "RipplePlan-v1.0.0.apk").apply { writeText("stale") }
        val stalePart = File(updatesDir, "old.apk.part").apply { writeText("partial") }

        val payload = ByteArray(1024) { index ->
            when (index) {
                0 -> 0x50
                1 -> 0x4B
                2 -> 0x03
                3 -> 0x04
                else -> (index % 127).toByte()
            }
        }
        val progressEvents = mutableListOf<Triple<Long, Long, Float?>>()
        var requestedUrl = ""

        try {
            val result = runBlocking {
                AppUpdateChecker.downloadApkWithStreamOpener(
                    release = sampleRelease,
                    mirrorSource = UpdateMirrorSource.FAST_MIRROR,
                    cacheDir = testCacheDir,
                    ioDispatcher = Dispatchers.IO,
                    onProgress = { downloaded, total, progress ->
                        progressEvents.add(Triple(downloaded, total, progress))
                    },
                    streamOpener = { url, _, _ ->
                        requestedUrl = url
                        AppUpdateChecker.ApkHttpResponse(
                            contentLength = payload.size.toLong(),
                            contentType = "application/vnd.android.package-archive",
                            inputStream = ByteArrayInputStream(payload),
                            disconnect = {},
                        )
                    },
                )
            }

            assertTrue(result is ApkDownloadResult.Success)
            val success = result as ApkDownloadResult.Success
            assertEquals("https://gh-proxy.com/${sampleRelease.downloadUrl}", requestedUrl)
            assertEquals("RipplePlan-v9.9.9.apk", success.apkFile.name)
            assertEquals(payload.size.toLong(), success.apkFile.length())
            assertFalse("Stale APK must be deleted", staleApk.exists())
            assertFalse("Stale partial file must be deleted", stalePart.exists())
            assertTrue("Progress callbacks should be emitted", progressEvents.isNotEmpty())
            assertEquals(payload.size.toLong(), progressEvents.last().first)
            assertEquals(1f, progressEvents.last().third ?: -1f, 0.001f)
        } finally {
            testCacheDir.deleteRecursively()
        }
    }

    @Test
    fun `streaming apk download rejects html mirror responses and cleans up partial file on cancellation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testCacheDir = File(context.cacheDir, "test_updates_err_${System.nanoTime()}").apply { mkdirs() }
        try {
            val htmlError = runBlocking {
                AppUpdateChecker.downloadApkWithStreamOpener(
                    release = sampleRelease,
                    mirrorSource = UpdateMirrorSource.STABLE_MIRROR,
                    cacheDir = testCacheDir,
                    ioDispatcher = Dispatchers.IO,
                    onProgress = { _, _, _ -> },
                    streamOpener = { _, _, _ ->
                        AppUpdateChecker.ApkHttpResponse(
                            contentLength = 64L,
                            contentType = "text/html; charset=utf-8",
                            inputStream = ByteArrayInputStream("<html>mirror error</html>".toByteArray()),
                            disconnect = {},
                        )
                    },
                )
            }
            assertTrue(htmlError is ApkDownloadResult.Error)
            assertEquals(0, AppUpdateChecker.resolveUpdatesDir(testCacheDir).listFiles()?.size ?: 0)

            val disconnected = java.util.concurrent.atomic.AtomicBoolean(false)
            val started = CompletableDeferred<Unit>()
            val releaseGate = java.util.concurrent.CountDownLatch(1)
            runBlocking {
                val job = launch(Dispatchers.IO) {
                    AppUpdateChecker.downloadApkWithStreamOpener(
                        release = sampleRelease,
                        mirrorSource = UpdateMirrorSource.OFFICIAL_DIRECT,
                        cacheDir = testCacheDir,
                        ioDispatcher = Dispatchers.IO,
                        onProgress = { _, _, _ -> },
                        streamOpener = { _, _, _ ->
                            val slowStream = object : InputStream() {
                                private var sentHeader = false
                                override fun read(): Int = -1
                                override fun read(b: ByteArray, off: Int, len: Int): Int {
                                    if (!sentHeader) {
                                        sentHeader = true
                                        b[off] = 0x50
                                        b[off + 1] = 0x4B
                                        b[off + 2] = 0x03
                                        b[off + 3] = 0x04
                                        started.complete(Unit)
                                        return 4
                                    }
                                    releaseGate.await(5, java.util.concurrent.TimeUnit.SECONDS)
                                    throw java.io.IOException("Disconnected")
                                }
                                override fun close() {
                                    disconnected.set(true)
                                    releaseGate.countDown()
                                }
                            }
                            AppUpdateChecker.ApkHttpResponse(
                                contentLength = 1_000_000L,
                                contentType = "application/octet-stream",
                                inputStream = slowStream,
                                disconnect = {
                                    disconnected.set(true)
                                    releaseGate.countDown()
                                },
                            )
                        },
                    )
                }
                started.await()
                delay(40)
                job.cancelAndJoin()
            }
            assertTrue("Connection must disconnect on coroutine cancellation", disconnected.get())
            assertEquals(
                "Cancelled .part files must be removed",
                0,
                AppUpdateChecker.resolveUpdatesDir(testCacheDir).listFiles()?.size ?: 0,
            )
        } finally {
            testCacheDir.deleteRecursively()
        }
    }

    @Test
    fun `update viewModel handles download cancellation unknown sources permission redirect and resume auto install`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = (context.applicationContext as ScheduleApp).container
        val testCacheDir = File(context.cacheDir, "test_vm_${System.nanoTime()}").apply { mkdirs() }
        val dummyApk = File(testCacheDir, "RipplePlan-v9.9.9.apk").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
        }

        var canInstall by mutableStateOf(false)
        var installLaunchedCount = 0
        var openSettingsCount = 0

        val vm = AppUpdateViewModel(
            preferencesRepository = container.preferencesRepository,
            cacheDirProvider = { testCacheDir },
            apkDownloader = { _, _, _, onProgress ->
                onProgress(512L, 1024L, 0.5f)
                onProgress(1024L, 1024L, 1f)
                ApkDownloadResult.Success(dummyApk, 1024L)
            },
            installerLauncher = { _, _ ->
                if (!canInstall) {
                    ApkInstallLaunchResult.PermissionRequired
                } else {
                    installLaunchedCount += 1
                    ApkInstallLaunchResult.Launched
                }
            },
            canInstallChecker = { canInstall },
            releaseFetcher = { UpdateCheckResult.UpdateAvailable(sampleRelease) },
        )

        val waitForCondition: (() -> Boolean) -> Unit = { predicate ->
            val deadline = System.currentTimeMillis() + 5_000L
            while (!predicate()) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                if (predicate()) break
                if (System.currentTimeMillis() >= deadline) {
                    org.junit.Assert.fail("Condition not satisfied within 5000ms")
                }
                Thread.sleep(15)
            }
        }

        val vmStore = androidx.lifecycle.ViewModelStore().apply { put("vm", vm) }
        try {
            vm.checkForUpdatesManually {}
            waitForCondition { vm.uiState.value.availableRelease != null }
            assertTrue(vm.uiState.value.showUpdateDialog)

            vm.startInAppUpdate {
                vm.tryInstallOrRequestPermission(
                    context = context,
                    onOpenUnknownSources = { openSettingsCount += 1 },
                    onShowMessage = {},
                )
            }
            waitForCondition {
                vm.uiState.value.downloadState is ApkDownloadState.ReadyToInstall && openSettingsCount == 1
            }

            val readyState = vm.uiState.value.downloadState as ApkDownloadState.ReadyToInstall
            assertTrue(readyState.needsInstallPermission)
            assertEquals(0, installLaunchedCount)

            // User enables "Allow from this source" and returns to app
            canInstall = true
            vm.onHostResumed(context) {}
            waitForCondition { installLaunchedCount == 1 }
            val afterResume = vm.uiState.value.downloadState as ApkDownloadState.ReadyToInstall
            assertFalse(afterResume.needsInstallPermission)

            // Test cancelDownload resets state cleanly
            vm.cancelDownload(testCacheDir)
            assertEquals(ApkDownloadState.Idle, vm.uiState.value.downloadState)
        } finally {
            vmStore.clear()
            testCacheDir.deleteRecursively()
        }
    }

    @Test
    fun `update dialog morphs cleanly from idle to downloading with progress to ready to install`() {
        var dlState by mutableStateOf<ApkDownloadState>(ApkDownloadState.Idle)
        var startClicked = 0
        var cancelClicked = 0
        var installClicked = 0

        composeTestRule.setContent {
            FlowScheduleTheme {
                UpdateAvailableDialog(
                    release = sampleRelease,
                    selectedMirrorSource = UpdateMirrorSource.FAST_MIRROR,
                    onSelectMirrorSource = {},
                    onDismiss = {},
                    onShowMessage = {},
                    downloadState = dlState,
                    onStartInAppUpdate = { startClicked += 1 },
                    onCancelDownload = { cancelClicked += 1 },
                    onInstallApk = { installClicked += 1 },
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_dialog_in_app_update").assertIsDisplayed()
        composeTestRule.onNodeWithText("应用内更新").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_dialog_in_app_update").performClick()
        assertEquals(1, startClicked)

        // Morph to downloading state
        composeTestRule.runOnUiThread {
            dlState = ApkDownloadState.Downloading(
                releaseTag = sampleRelease.tagName,
                mirrorSource = UpdateMirrorSource.FAST_MIRROR,
                downloadedBytes = 650L * 1024L,
                totalBytes = 1000L * 1024L,
                progress = 0.65f,
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_dialog_downloading_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_dialog_download_progress").assertIsDisplayed()
        composeTestRule.onNodeWithText("65%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_dialog_cancel_download").performClick()
        assertEquals(1, cancelClicked)

        // Morph to ready to install state
        composeTestRule.runOnUiThread {
            dlState = ApkDownloadState.ReadyToInstall(
                releaseTag = sampleRelease.tagName,
                apkFile = File("RipplePlan-v9.9.9.apk"),
                totalBytes = 1000L * 1024L,
                needsInstallPermission = false,
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_dialog_ready_panel").assertIsDisplayed()
        composeTestRule.onNodeWithText("立即安装").assertIsDisplayed()
        composeTestRule.onNodeWithTag("update_dialog_install_now").performClick()
        assertEquals(1, installClicked)
    }

    @Test
    fun `theme adaptive progress indicators and loading banner render cleanly across light and dark themes`() {
        var darkTheme by mutableStateOf(false)
        var loadingVisible by mutableStateOf(true)
        var progressFraction by mutableStateOf(0.45f)

        composeTestRule.setContent {
            FlowScheduleTheme(darkTheme = darkTheme, dynamicColor = false) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FlowLoadingBanner(
                        visible = loadingVisible,
                        message = "正在初始化数据...",
                        modifier = Modifier.testTag("test_loading_banner"),
                    )
                    FlowLinearProgressBar(
                        progress = { progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_linear_progress"),
                    )
                    FlowCircularProgressBar(
                        progress = { progressFraction },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("test_circular_progress"),
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("正在初始化数据...").assertIsDisplayed()
        composeTestRule.onNodeWithTag("test_linear_progress").assertIsDisplayed()
        composeTestRule.onNodeWithTag("test_circular_progress").assertIsDisplayed()

        // Switch theme to Dark & hide loading banner
        composeTestRule.runOnUiThread {
            darkTheme = true
            loadingVisible = false
            progressFraction = 0.9f
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("正在初始化数据...").assertDoesNotExist()
        composeTestRule.onNodeWithTag("test_linear_progress").assertIsDisplayed()
        composeTestRule.onNodeWithTag("test_circular_progress").assertIsDisplayed()
    }
}

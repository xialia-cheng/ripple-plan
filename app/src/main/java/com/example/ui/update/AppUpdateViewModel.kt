package com.example.ui.update

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.UpdateMirrorSource
import com.example.data.UserPreferencesRepository
import com.example.update.ApkDownloadResult
import com.example.update.ApkInstallLaunchResult
import com.example.update.AppUpdateChecker
import com.example.update.ReleaseInfo
import com.example.update.UpdateCheckResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface ApkDownloadState {
    data object Idle : ApkDownloadState

    data class Downloading(
        val releaseTag: String,
        val mirrorSource: UpdateMirrorSource,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progress: Float?,
    ) : ApkDownloadState

    data class ReadyToInstall(
        val releaseTag: String,
        val apkFile: File,
        val totalBytes: Long,
        val needsInstallPermission: Boolean = false,
    ) : ApkDownloadState

    data class Failed(
        val releaseTag: String,
        val message: String,
    ) : ApkDownloadState
}

data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val lastCheckMillis: Long = 0L,
    val selectedMirrorSource: UpdateMirrorSource = UpdateMirrorSource.OFFICIAL_DIRECT,
    val availableRelease: ReleaseInfo? = null,
    val showUpdateDialog: Boolean = false,
    val lastStatusHint: String? = null,
    val downloadState: ApkDownloadState = ApkDownloadState.Idle,
)

class AppUpdateViewModel(
    private val preferencesRepository: UserPreferencesRepository,
    private val cacheDirProvider: () -> File = ::defaultFallbackCacheDir,
    private val apkDownloader: suspend (
        release: ReleaseInfo,
        mirrorSource: UpdateMirrorSource,
        cacheDir: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long, progress: Float?) -> Unit,
    ) -> ApkDownloadResult = { release, mirror, cacheDir, onProgress ->
        AppUpdateChecker.downloadApkToFile(
            release = release,
            mirrorSource = mirror,
            cacheDir = cacheDir,
            onProgress = onProgress,
        )
    },
    private val installerLauncher: (Context, File) -> ApkInstallLaunchResult = AppUpdateChecker::launchApkInstaller,
    private val canInstallChecker: (Context) -> Boolean = AppUpdateChecker::canRequestPackageInstalls,
    private val releaseFetcher: suspend (String) -> UpdateCheckResult = AppUpdateChecker::fetchLatestRelease,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AppUpdateUiState())
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private var startupCheckAttempted = false
    private var downloadJob: Job? = null
    private var awaitingInstallPermission = false

    init {
        viewModelScope.launch {
            preferencesRepository.settings.collect { settings ->
                _uiState.update { state ->
                    state.copy(
                        autoCheckUpdates = settings.autoCheckUpdates,
                        lastCheckMillis = settings.lastUpdateCheckMillis,
                        selectedMirrorSource = settings.updateMirrorSource,
                    )
                }
            }
        }
    }

    fun maybeAutoCheckOnStartup() {
        if (startupCheckAttempted) return
        startupCheckAttempted = true
        viewModelScope.launch {
            val settings = preferencesRepository.settings.first()
            if (!settings.autoCheckUpdates) return@launch
            val now = System.currentTimeMillis()
            if (now - settings.lastUpdateCheckMillis < AppUpdateChecker.AUTO_CHECK_INTERVAL_MILLIS) {
                return@launch
            }
            performCheck(manual = false, onShowMessage = {})
        }
    }

    fun checkForUpdatesManually(onShowMessage: (String) -> Unit) {
        if (_uiState.value.isChecking) return
        viewModelScope.launch {
            performCheck(manual = true, onShowMessage = onShowMessage)
        }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAutoCheckUpdates(enabled)
        }
    }

    fun setUpdateMirrorSource(source: UpdateMirrorSource) {
        viewModelScope.launch {
            preferencesRepository.setUpdateMirrorSource(source)
        }
        _uiState.update { state ->
            if (state.downloadState is ApkDownloadState.Failed) {
                state.copy(downloadState = ApkDownloadState.Idle)
            } else {
                state
            }
        }
    }

    fun openUpdateDialog() {
        val current = _uiState.value
        val release = current.availableRelease ?: return
        val sanitizedDownload = when (val dl = current.downloadState) {
            is ApkDownloadState.ReadyToInstall -> {
                if (dl.releaseTag == release.tagName && dl.apkFile.exists()) {
                    dl
                } else {
                    ApkDownloadState.Idle
                }
            }
            is ApkDownloadState.Downloading,
            is ApkDownloadState.Failed, -> {
                val tag = if (dl is ApkDownloadState.Downloading) dl.releaseTag else (dl as ApkDownloadState.Failed).releaseTag
                if (tag == release.tagName) dl else ApkDownloadState.Idle
            }
            ApkDownloadState.Idle -> ApkDownloadState.Idle
        }
        _uiState.update {
            it.copy(
                showUpdateDialog = true,
                downloadState = sanitizedDownload,
            )
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun startInAppUpdate(
        cacheDirOverride: File? = null,
        onReadyToInstall: ((File) -> Unit)? = null,
    ) {
        val current = _uiState.value
        val release = current.availableRelease ?: return
        if (current.downloadState is ApkDownloadState.Downloading) return

        val currentReady = current.downloadState as? ApkDownloadState.ReadyToInstall
        if (currentReady != null && currentReady.releaseTag == release.tagName && currentReady.apkFile.exists()) {
            onReadyToInstall?.invoke(currentReady.apkFile)
            return
        }

        val mirror = current.selectedMirrorSource
        val targetCacheDir = cacheDirOverride ?: cacheDirProvider()
        awaitingInstallPermission = false
        downloadJob?.cancel()

        _uiState.update {
            it.copy(
                downloadState = ApkDownloadState.Downloading(
                    releaseTag = release.tagName,
                    mirrorSource = mirror,
                    downloadedBytes = 0L,
                    totalBytes = -1L,
                    progress = 0f,
                ),
            )
        }

        downloadJob = viewModelScope.launch {
            val result = apkDownloader(release, mirror, targetCacheDir) { downloaded, total, progress ->
                _uiState.update { state ->
                    val active = state.downloadState as? ApkDownloadState.Downloading ?: return@update state
                    if (active.releaseTag != release.tagName) return@update state
                    state.copy(
                        downloadState = active.copy(
                            downloadedBytes = downloaded,
                            totalBytes = total,
                            progress = progress,
                        ),
                    )
                }
            }

            when (result) {
                is ApkDownloadResult.Success -> {
                    _uiState.update {
                        it.copy(
                            downloadState = ApkDownloadState.ReadyToInstall(
                                releaseTag = release.tagName,
                                apkFile = result.apkFile,
                                totalBytes = result.totalBytes,
                            ),
                            lastStatusHint = "安装包已就绪，点击立即安装",
                        )
                    }
                    onReadyToInstall?.invoke(result.apkFile)
                }

                is ApkDownloadResult.Error -> {
                    _uiState.update {
                        it.copy(
                            downloadState = ApkDownloadState.Failed(
                                releaseTag = release.tagName,
                                message = result.message,
                            ),
                            lastStatusHint = result.message,
                        )
                    }
                }
            }
        }
    }

    fun cancelDownload(cacheDirOverride: File? = null) {
        downloadJob?.cancel()
        downloadJob = null
        awaitingInstallPermission = false
        val targetCacheDir = cacheDirOverride ?: cacheDirProvider()
        runCatching { AppUpdateChecker.cleanupOldUpdateApks(targetCacheDir) }
        _uiState.update {
            it.copy(
                downloadState = ApkDownloadState.Idle,
                lastStatusHint = "已取消更新下载",
            )
        }
    }

    fun clearDownloadError() {
        _uiState.update { state ->
            if (state.downloadState is ApkDownloadState.Failed) {
                state.copy(downloadState = ApkDownloadState.Idle)
            } else {
                state
            }
        }
    }

    fun tryInstallOrRequestPermission(
        context: Context,
        onOpenUnknownSources: () -> Unit,
        onShowMessage: (String) -> Unit,
    ) {
        val ready = _uiState.value.downloadState as? ApkDownloadState.ReadyToInstall ?: return
        when (val result = installerLauncher(context, ready.apkFile)) {
            ApkInstallLaunchResult.Launched -> {
                awaitingInstallPermission = false
                _uiState.update {
                    it.copy(
                        downloadState = ready.copy(needsInstallPermission = false),
                        lastStatusHint = "已打开系统安装器",
                    )
                }
            }

            ApkInstallLaunchResult.PermissionRequired -> {
                awaitingInstallPermission = true
                _uiState.update {
                    it.copy(
                        downloadState = ready.copy(needsInstallPermission = true),
                        lastStatusHint = "请授予「安装未知应用」权限后自动继续安装",
                    )
                }
                onShowMessage("请开启「允许安装来自此来源的应用」权限")
                onOpenUnknownSources()
            }

            is ApkInstallLaunchResult.Error -> {
                awaitingInstallPermission = false
                _uiState.update {
                    it.copy(
                        downloadState = ApkDownloadState.Failed(
                            releaseTag = ready.releaseTag,
                            message = result.message,
                        ),
                        lastStatusHint = result.message,
                    )
                }
                onShowMessage(result.message)
            }
        }
    }

    fun onHostResumed(
        context: Context,
        onShowMessage: (String) -> Unit,
    ) {
        if (!awaitingInstallPermission) return
        val ready = _uiState.value.downloadState as? ApkDownloadState.ReadyToInstall
        if (ready == null || !ready.apkFile.exists()) {
            awaitingInstallPermission = false
            return
        }
        if (canInstallChecker(context)) {
            awaitingInstallPermission = false
            tryInstallOrRequestPermission(
                context = context,
                onOpenUnknownSources = {},
                onShowMessage = onShowMessage,
            )
        } else {
            awaitingInstallPermission = false
            _uiState.update {
                it.copy(
                    downloadState = ready.copy(needsInstallPermission = true),
                )
            }
        }
    }

    override fun onCleared() {
        downloadJob?.cancel()
        super.onCleared()
    }

    private suspend fun performCheck(
        manual: Boolean,
        onShowMessage: (String) -> Unit,
    ) {
        _uiState.update { it.copy(isChecking = true) }
        val result = releaseFetcher(BuildConfig.VERSION_NAME)
        val now = System.currentTimeMillis()
        when (result) {
            is UpdateCheckResult.UpdateAvailable -> {
                preferencesRepository.setLastUpdateCheckMillis(now)
                _uiState.update { current ->
                    val preservedDownload = when (val dl = current.downloadState) {
                        is ApkDownloadState.Downloading -> dl.takeIf { it.releaseTag == result.release.tagName }
                        is ApkDownloadState.ReadyToInstall -> {
                            dl.takeIf { it.releaseTag == result.release.tagName && it.apkFile.exists() }
                        }
                        else -> null
                    } ?: ApkDownloadState.Idle
                    current.copy(
                        isChecking = false,
                        availableRelease = result.release,
                        showUpdateDialog = true,
                        lastStatusHint = "发现新版本 v${result.release.versionName}",
                        downloadState = preservedDownload,
                    )
                }
            }

            is UpdateCheckResult.UpToDate -> {
                preferencesRepository.setLastUpdateCheckMillis(now)
                downloadJob?.cancel()
                downloadJob = null
                runCatching { AppUpdateChecker.cleanupOldUpdateApks(cacheDirProvider()) }
                val msg = "当前已是最新版本 v${result.currentVersion}"
                _uiState.update {
                    it.copy(
                        isChecking = false,
                        availableRelease = null,
                        showUpdateDialog = false,
                        lastStatusHint = msg,
                        downloadState = ApkDownloadState.Idle,
                    )
                }
                if (manual) onShowMessage(msg)
            }

            is UpdateCheckResult.Error -> {
                _uiState.update {
                    it.copy(
                        isChecking = false,
                        lastStatusHint = if (manual) result.message else it.lastStatusHint,
                    )
                }
                if (manual) onShowMessage(result.message)
            }
        }
    }

    class Factory(
        private val preferencesRepository: UserPreferencesRepository,
        private val cacheDir: File? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val provider: () -> File = if (cacheDir != null) {
                { cacheDir }
            } else {
                ::defaultFallbackCacheDir
            }
            return AppUpdateViewModel(
                preferencesRepository = preferencesRepository,
                cacheDirProvider = provider,
            ) as T
        }
    }

    companion object {
        private fun defaultFallbackCacheDir(): File {
            return File(System.getProperty("java.io.tmpdir") ?: ".", "ripple_updates_fallback").apply {
                mkdirs()
            }
        }
    }
}

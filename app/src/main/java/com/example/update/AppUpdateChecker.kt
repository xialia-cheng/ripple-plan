package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.UpdateMirrorSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val hasApkAsset: Boolean,
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

sealed interface ApkDownloadResult {
    data class Success(
        val apkFile: File,
        val totalBytes: Long,
    ) : ApkDownloadResult

    data class Error(val message: String) : ApkDownloadResult
}

sealed interface ApkInstallLaunchResult {
    data object Launched : ApkInstallLaunchResult
    data object PermissionRequired : ApkInstallLaunchResult
    data class Error(val message: String) : ApkInstallLaunchResult
}

object AppUpdateChecker {
    const val REPO_URL = "https://github.com/xialia-cheng/ripple-plan"
    const val RELEASES_PAGE_URL = "$REPO_URL/releases"
    const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/xialia-cheng/ripple-plan/releases/latest"
    const val MIRROR_RELEASE_API_URL =
        "https://ghproxy.net/https://api.github.com/repos/xialia-cheng/ripple-plan/releases/latest"
    const val AUTO_CHECK_INTERVAL_MILLIS = 24L * 60L * 60L * 1000L

    internal const val CONNECT_TIMEOUT_MS = 3_000
    internal const val READ_TIMEOUT_MS = 3_000
    internal const val DOWNLOAD_CONNECT_TIMEOUT_MS = 10_000
    internal const val DOWNLOAD_READ_TIMEOUT_MS = 15_000
    private const val MAX_DOWNLOAD_REDIRECTS = 8
    internal const val UPDATES_DIR_NAME = "updates"

    fun resolveUpdatesDir(cacheDir: File): File = File(cacheDir, UPDATES_DIR_NAME)

    fun resolveTargetApkFile(cacheDir: File, release: ReleaseInfo): File {
        val rawVersion = normalizeVersionDisplay(release.versionName)
            .ifBlank { normalizeVersionDisplay(release.tagName) }
            .ifBlank { "latest" }
        val safeVersion = rawVersion.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(resolveUpdatesDir(cacheDir), "RipplePlan-v$safeVersion.apk")
    }

    fun cleanupOldUpdateApks(
        cacheDir: File,
        keepFileName: String? = null,
    ) {
        val updatesDir = resolveUpdatesDir(cacheDir)
        if (!updatesDir.exists() || !updatesDir.isDirectory) return
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && (keepFileName == null || file.name != keepFileName)) {
                runCatching { file.delete() }
            }
        }
    }

    fun formatFileSize(bytes: Long): String {
        val safeBytes = bytes.coerceAtLeast(0L)
        return when {
            safeBytes < 1024L -> "${safeBytes} B"
            safeBytes < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", safeBytes / 1024.0)
            else -> String.format(Locale.US, "%.1f MB", safeBytes / (1024.0 * 1024.0))
        }
    }

    fun resolveDownloadUrl(
        release: ReleaseInfo,
        mirrorSource: UpdateMirrorSource,
    ): String {
        return if (release.hasApkAsset) {
            mirrorSource.resolveDownloadUrl(release.downloadUrl)
        } else {
            release.releasePageUrl
        }
    }

    /**
     * Normalizes a version string or GitHub tag such as "v2.1.2", "V2.2.0-beta.1"
     * into a clean display version without the leading 'v' prefix.
     */
    fun normalizeVersionDisplay(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").trim()
    }

    /**
     * Compares two semantic version strings (e.g. "v2.2.0" vs "2.1.2", "2.1.10" vs "2.1.2").
     * Returns > 0 if [first] > [second], < 0 if [first] < [second], and 0 if equal.
     */
    fun compareSemanticVersions(first: String, second: String): Int {
        val parsedFirst = parseSemanticVersion(first)
        val parsedSecond = parseSemanticVersion(second)
        val maxSegments = maxOf(parsedFirst.numbers.size, parsedSecond.numbers.size)
        for (i in 0 until maxSegments) {
            val a = parsedFirst.numbers.getOrElse(i) { 0 }
            val b = parsedSecond.numbers.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        val preA = parsedFirst.preRelease
        val preB = parsedSecond.preRelease
        if (preA == null && preB == null) return 0
        if (preA == null) return 1 // Stable release > pre-release with same core version
        if (preB == null) return -1
        return comparePreReleaseTags(preA, preB)
    }

    /**
     * Returns true strictly when [remoteTagOrVersion] represents a newer version
     * than [currentVersion].
     */
    fun isRemoteVersionNewer(
        remoteTagOrVersion: String,
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): Boolean {
        val parsedRemote = parseSemanticVersion(remoteTagOrVersion)
        if (parsedRemote.numbers.all { it == 0 }) return false
        return compareSemanticVersions(remoteTagOrVersion, currentVersion) > 0
    }

    fun parseLatestReleaseJson(
        jsonText: String,
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): UpdateCheckResult {
        return runCatching {
            val root = JSONObject(jsonText)
            val tagName = root.optString("tag_name").trim()
            if (tagName.isBlank()) {
                return UpdateCheckResult.Error("版本信息格式异常，请稍后重试")
            }

            val normalizedVersion = normalizeVersionDisplay(tagName)
            val htmlUrl = root.optString("html_url")
                .trim()
                .takeIf { it.startsWith("https://") || it.startsWith("http://") }
                ?: RELEASES_PAGE_URL
            val releaseNotes = root.optString("body")
                .trim()
                .ifEmpty { "本次发布包含功能优化与稳定性改进，可前往发布页查看详情。" }

            var apkDownloadUrl: String? = null
            val assets = root.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").trim()
                    val url = asset.optString("browser_download_url").trim()
                    if (name.endsWith(".apk", ignoreCase = true) &&
                        (url.startsWith("https://") || url.startsWith("http://"))
                    ) {
                        apkDownloadUrl = url
                        break
                    }
                }
            }

            if (isRemoteVersionNewer(tagName, currentVersion)) {
                UpdateCheckResult.UpdateAvailable(
                    ReleaseInfo(
                        tagName = tagName,
                        versionName = normalizedVersion,
                        releaseNotes = releaseNotes,
                        downloadUrl = apkDownloadUrl ?: htmlUrl,
                        releasePageUrl = htmlUrl,
                        hasApkAsset = apkDownloadUrl != null,
                    ),
                )
            } else {
                UpdateCheckResult.UpToDate(currentVersion = currentVersion)
            }
        }.getOrElse {
            UpdateCheckResult.Error("解析更新信息失败，请稍后重试")
        }
    }

    suspend fun fetchLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): UpdateCheckResult = raceLatestRelease(currentVersion = currentVersion)

    internal suspend fun raceLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME,
        endpoints: List<String> = listOf(LATEST_RELEASE_API_URL, MIRROR_RELEASE_API_URL),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        fetcher: suspend (endpointUrl: String, currentVersion: String) -> UpdateCheckResult = ::fetchSingleEndpoint,
    ): UpdateCheckResult = coroutineScope {
        if (endpoints.isEmpty()) {
            return@coroutineScope UpdateCheckResult.Error("未配置更新检查地址，不影响本地正常使用")
        }
        val resultsChannel = Channel<UpdateCheckResult>(capacity = endpoints.size)
        val jobs = endpoints.map { endpoint ->
            launch(ioDispatcher) {
                val outcome = try {
                    fetcher(endpoint, currentVersion)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    UpdateCheckResult.Error("检查更新失败，不影响本地正常使用")
                }
                resultsChannel.trySend(outcome)
            }
        }

        var lastError: UpdateCheckResult.Error? = null
        try {
            repeat(endpoints.size) {
                val candidate = resultsChannel.receive()
                if (candidate is UpdateCheckResult.UpdateAvailable || candidate is UpdateCheckResult.UpToDate) {
                    jobs.forEach { it.cancel() }
                    return@coroutineScope candidate
                }
                if (candidate is UpdateCheckResult.Error) {
                    lastError = candidate
                }
            }
            lastError ?: UpdateCheckResult.Error("双路检查更新均失败或超时，请稍后重试")
        } finally {
            jobs.forEach { it.cancel() }
            resultsChannel.close()
        }
    }

    private suspend fun fetchSingleEndpoint(
        endpointUrl: String,
        currentVersion: String,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        val cancelHook = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                runCatching { connection?.disconnect() }
            }
        }
        try {
            val url = URL(endpointUrl)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "RipplePlan-Android/$currentVersion")
            }

            ensureActive()
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_OK) {
                val body = connection.inputStream
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                ensureActive()
                parseLatestReleaseJson(body, currentVersion)
            } else {
                runCatching { connection.errorStream?.close() }
                when {
                    code == 404 -> UpdateCheckResult.Error("仓库暂无公开发布版本，请稍后再试")
                    code == 403 || code == 429 ->
                        UpdateCheckResult.Error("GitHub 接口请求过于频繁，请稍后再试")
                    else -> UpdateCheckResult.Error("检查更新失败（HTTP $code），不影响本地正常使用")
                }
            }
        } catch (ce: CancellationException) {
            runCatching { connection?.disconnect() }
            throw ce
        } catch (_: SocketTimeoutException) {
            UpdateCheckResult.Error("连接更新服务超时（3 秒），请检查网络后重试")
        } catch (_: UnknownHostException) {
            UpdateCheckResult.Error("当前无网络连接或无法访问更新服务，不影响本地正常使用")
        } catch (_: IOException) {
            UpdateCheckResult.Error("网络请求失败，请检查网络连接后重试")
        } catch (_: Exception) {
            UpdateCheckResult.Error("检查更新失败，不影响本地正常使用")
        } finally {
            cancelHook?.dispose()
            runCatching { connection?.disconnect() }
        }
    }

    private data class ParsedVersion(
        val numbers: List<Int>,
        val preRelease: String?,
    )

    private fun parseSemanticVersion(raw: String): ParsedVersion {
        val cleaned = normalizeVersionDisplay(raw).substringBefore('+').trim()
        if (cleaned.isEmpty()) return ParsedVersion(listOf(0), null)

        val dashIndex = cleaned.indexOf('-')
        val corePart = if (dashIndex >= 0) cleaned.substring(0, dashIndex) else cleaned
        val prePart = if (dashIndex >= 0) {
            cleaned.substring(dashIndex + 1).trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }

        val numbers = corePart
            .split('.')
            .map { segment ->
                val digits = segment.takeWhile { it.isDigit() }
                digits.toIntOrNull() ?: 0
            }
            .ifEmpty { listOf(0) }

        return ParsedVersion(numbers = numbers, preRelease = prePart)
    }

    private fun comparePreReleaseTags(first: String, second: String): Int {
        val partsA = first.split('.')
        val partsB = second.split('.')
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val a = partsA.getOrNull(i) ?: return -1
            val b = partsB.getOrNull(i) ?: return 1
            val numA = a.toIntOrNull()
            val numB = b.toIntOrNull()
            val cmp = when {
                numA != null && numB != null -> numA.compareTo(numB)
                numA != null -> -1
                numB != null -> 1
                else -> a.compareTo(b, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    internal data class ApkHttpResponse(
        val contentLength: Long,
        val contentType: String?,
        val inputStream: InputStream,
        val disconnect: () -> Unit,
    )

    suspend fun downloadApkToFile(
        release: ReleaseInfo,
        mirrorSource: UpdateMirrorSource,
        cacheDir: File,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        onProgress: (downloadedBytes: Long, totalBytes: Long, progress: Float?) -> Unit,
    ): ApkDownloadResult = downloadApkWithStreamOpener(
        release = release,
        mirrorSource = mirrorSource,
        cacheDir = cacheDir,
        ioDispatcher = ioDispatcher,
        onProgress = onProgress,
        streamOpener = ::openApkHttpStream,
    )

    internal suspend fun downloadApkWithStreamOpener(
        release: ReleaseInfo,
        mirrorSource: UpdateMirrorSource,
        cacheDir: File,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        onProgress: (downloadedBytes: Long, totalBytes: Long, progress: Float?) -> Unit,
        streamOpener: (url: String, userAgent: String, onConnectionReady: (HttpURLConnection) -> Unit) -> ApkHttpResponse,
    ): ApkDownloadResult = withContext(ioDispatcher) {
        if (!release.hasApkAsset) {
            return@withContext ApkDownloadResult.Error("当前版本未附带 APK 安装包，请点击发布页查看")
        }

        val resolvedUrl = resolveDownloadUrl(release, mirrorSource)
        if (!resolvedUrl.startsWith("https://") && !resolvedUrl.startsWith("http://")) {
            return@withContext ApkDownloadResult.Error("更新下载地址无效，请切换线路或前往发布页下载")
        }

        val updatesDir = resolveUpdatesDir(cacheDir)
        if (!updatesDir.exists() && !updatesDir.mkdirs() && !updatesDir.exists()) {
            return@withContext ApkDownloadResult.Error("无法创建更新缓存目录，请检查存储空间")
        }

        val targetFile = resolveTargetApkFile(cacheDir, release)
        val partFile = File(updatesDir, "${targetFile.name}.part")
        cleanupOldUpdateApks(cacheDir, keepFileName = null)
        runCatching { partFile.delete() }

        var activeConnection: HttpURLConnection? = null
        var openedResponse: ApkHttpResponse? = null
        val cancelHook = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                runCatching { activeConnection?.disconnect() }
                runCatching { openedResponse?.disconnect?.invoke() }
            }
        }

        var downloadSucceeded = false
        try {
            ensureActive()
            val response = streamOpener(
                resolvedUrl,
                "RipplePlan-Android/${BuildConfig.VERSION_NAME}",
            ) { connection ->
                activeConnection = connection
            }
            openedResponse = response

            val contentType = response.contentType.orEmpty().lowercase(Locale.ROOT)
            if (contentType.contains("text/html") || contentType.contains("application/json")) {
                return@withContext ApkDownloadResult.Error("当前线路返回了网页内容，请切换其他线路或前往发布页下载")
            }

            val totalBytes = response.contentLength.takeIf { it > 0L } ?: -1L
            onProgress(0L, totalBytes, if (totalBytes > 0L) 0f else null)

            var downloadedBytes = 0L
            var lastReportedBytes = 0L
            val magicBytes = ByteArray(2)
            var magicReadCount = 0

            BufferedInputStream(response.inputStream).use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        ensureActive()
                        val bytesRead = input.read(buffer)
                        if (bytesRead < 0) break
                        if (bytesRead == 0) continue

                        if (magicReadCount < 2) {
                            val needed = minOf(2 - magicReadCount, bytesRead)
                            for (i in 0 until needed) {
                                magicBytes[magicReadCount + i] = buffer[i]
                            }
                            magicReadCount += needed
                            if (magicReadCount == 2 &&
                                (magicBytes[0] != 0x50.toByte() || magicBytes[1] != 0x4B.toByte())
                            ) {
                                return@withContext ApkDownloadResult.Error(
                                    "下载文件校验失败（非有效 APK 包），请切换线路或前往发布页下载",
                                )
                            }
                        }

                        output.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead

                        val shouldReport = totalBytes in 1L..(64L * 1024L) ||
                            totalBytes <= 0L ||
                            downloadedBytes - lastReportedBytes >= 32L * 1024L ||
                            downloadedBytes == totalBytes
                        if (shouldReport) {
                            lastReportedBytes = downloadedBytes
                            val progress = if (totalBytes > 0L) {
                                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                null
                            }
                            onProgress(downloadedBytes, totalBytes, progress)
                        }
                    }
                    output.flush()
                }
            }

            ensureActive()

            if (downloadedBytes <= 0L || magicReadCount < 2) {
                return@withContext ApkDownloadResult.Error("安装包内容为空，请切换线路后重试")
            }
            if (totalBytes > 0L && downloadedBytes != totalBytes) {
                return@withContext ApkDownloadResult.Error("安装包下载未完成，请重新下载或切换线路")
            }

            val finalTotal = if (totalBytes > 0L) totalBytes else downloadedBytes
            onProgress(downloadedBytes, finalTotal, 1f)

            if (targetFile.exists()) {
                targetFile.delete()
            }
            val moved = partFile.renameTo(targetFile) || runCatching {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
                true
            }.getOrDefault(false)

            if (!moved || !targetFile.exists()) {
                return@withContext ApkDownloadResult.Error("保存更新安装包失败，请检查存储空间")
            }

            cleanupOldUpdateApks(cacheDir, keepFileName = targetFile.name)
            downloadSucceeded = true
            ApkDownloadResult.Success(
                apkFile = targetFile,
                totalBytes = downloadedBytes,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: SocketTimeoutException) {
            ApkDownloadResult.Error("下载超时，请尝试切换高速镜像或稳定镜像重试")
        } catch (_: UnknownHostException) {
            ApkDownloadResult.Error("当前无网络连接或镜像域名不可达，请检查网络后重试")
        } catch (io: IOException) {
            ApkDownloadResult.Error(io.message?.takeIf { it.isNotBlank() } ?: "安装包下载中断，请检查网络后重试")
        } catch (_: Exception) {
            ApkDownloadResult.Error("安装包下载失败，可切换线路重试或前往发布页下载")
        } finally {
            cancelHook?.dispose()
            runCatching { openedResponse?.inputStream?.close() }
            runCatching { openedResponse?.disconnect?.invoke() }
            runCatching { activeConnection?.disconnect() }
            if (!downloadSucceeded) {
                runCatching { partFile.delete() }
            }
        }
    }

    private fun openApkHttpStream(
        startUrl: String,
        userAgent: String,
        onConnectionReady: (HttpURLConnection) -> Unit,
    ): ApkHttpResponse {
        var currentUrl = URL(startUrl)
        var redirects = 0
        while (true) {
            val connection = (currentUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = DOWNLOAD_CONNECT_TIMEOUT_MS
                readTimeout = DOWNLOAD_READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                setRequestProperty("User-Agent", userAgent)
            }
            onConnectionReady(connection)

            val code = connection.responseCode
            if (code in setOf(
                    HttpURLConnection.HTTP_MOVED_PERM,
                    HttpURLConnection.HTTP_MOVED_TEMP,
                    HttpURLConnection.HTTP_SEE_OTHER,
                    307,
                    308,
                )
            ) {
                val location = connection.getHeaderField("Location")
                runCatching { connection.disconnect() }
                if (location.isNullOrBlank()) {
                    throw IOException("下载重定向地址为空")
                }
                redirects += 1
                if (redirects > MAX_DOWNLOAD_REDIRECTS) {
                    throw IOException("下载重定向次数过多，请切换其他线路")
                }
                currentUrl = URL(currentUrl, location)
                continue
            }

            if (code != HttpURLConnection.HTTP_OK) {
                runCatching { connection.errorStream?.close() }
                runCatching { connection.disconnect() }
                val message = when (code) {
                    404 -> "更新包文件暂不可用（HTTP 404），请切换线路或前往发布页下载"
                    403, 429 -> "当前线路下载请求受限（HTTP $code），请切换线路后重试"
                    else -> "下载失败（HTTP $code），请切换线路后重试"
                }
                throw IOException(message)
            }

            val contentLength = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                connection.contentLengthLong
            } else {
                connection.contentLength.toLong()
            }
            return ApkHttpResponse(
                contentLength = contentLength,
                contentType = connection.contentType,
                inputStream = connection.inputStream,
                disconnect = { runCatching { connection.disconnect() } },
            )
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            )
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            )
        }
    }

    fun resolveApkContentUri(context: Context, apkFile: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
    }

    fun buildInstallApkIntent(context: Context, apkFile: File): Intent {
        val apkUri = resolveApkContentUri(context, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): ApkInstallLaunchResult {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return ApkInstallLaunchResult.Error("安装包文件不存在或已失效，请重新下载")
        }
        if (!canRequestPackageInstalls(context)) {
            return ApkInstallLaunchResult.PermissionRequired
        }
        return runCatching {
            val installIntent = buildInstallApkIntent(context, apkFile)
            context.startActivity(installIntent)
            ApkInstallLaunchResult.Launched
        }.getOrElse { error ->
            ApkInstallLaunchResult.Error(
                "无法调起系统安装器：${error.localizedMessage ?: "请在发布页下载安装"}",
            )
        }
    }
}

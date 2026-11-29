package com.example.ui.update

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.UpdateMirrorSource
import com.example.ui.components.FlowLinearProgressBar
import com.example.ui.components.SelectablePillOption
import com.example.ui.components.rememberAppHaptics
import com.example.ui.theme.FlowTheme
import com.example.ui.theme.MonoFontFamily
import com.example.update.AppUpdateChecker
import com.example.update.ReleaseInfo

@Composable
fun UpdateMirrorChipRow(
    selectedSource: UpdateMirrorSource,
    onSelectSource: (UpdateMirrorSource) -> Unit,
    tagPrefix: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (enabled) 1f else 0.62f },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "下载线路",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
            )
            Text(
                text = selectedSource.description,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UpdateMirrorSource.entries.forEach { source ->
                SelectablePillOption(
                    label = source.label,
                    selected = source == selectedSource,
                    showCheckIcon = true,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    onClick = {
                        if (enabled) onSelectSource(source)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("${tagPrefix}_mirror_${source.name.lowercase()}"),
                )
            }
        }
    }
}

@Composable
fun UpdateAvailableDialog(
    release: ReleaseInfo,
    selectedMirrorSource: UpdateMirrorSource = UpdateMirrorSource.OFFICIAL_DIRECT,
    onSelectMirrorSource: (UpdateMirrorSource) -> Unit = {},
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit,
    downloadState: ApkDownloadState = ApkDownloadState.Idle,
    onStartInAppUpdate: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onInstallApk: () -> Unit = {},
) {
    val colorScheme = MaterialTheme.colorScheme
    val flowColors = FlowTheme.colors
    val context = LocalContext.current
    val haptics = rememberAppHaptics()

    val dialogPhase = when (downloadState) {
        ApkDownloadState.Idle -> 0
        is ApkDownloadState.Downloading -> 1
        is ApkDownloadState.ReadyToInstall -> 2
        is ApkDownloadState.Failed -> 3
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("update_available_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Rounded.NewReleases,
                contentDescription = null,
                tint = colorScheme.primary,
            )
        },
        title = {
            Text(
                text = "发现新版本 v${release.versionName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            text = "当前 v${BuildConfig.VERSION_NAME}",
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Text(
                        text = "→",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = "最新 v${release.versionName}",
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                AnimatedVisibility(
                    visible = dialogPhase == 0 || dialogPhase == 3,
                    enter = expandVertically(
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    ) + fadeIn(animationSpec = tween(durationMillis = 180)),
                    exit = shrinkVertically(
                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                    ) + fadeOut(animationSpec = tween(durationMillis = 140)),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                        ) {
                            Text(
                                text = release.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                lineHeight = 18.sp,
                                color = colorScheme.onSurface,
                            )
                        }
                    }
                }

                if (release.hasApkAsset) {
                    UpdateMirrorChipRow(
                        selectedSource = selectedMirrorSource,
                        onSelectSource = onSelectMirrorSource,
                        tagPrefix = "update_dialog",
                        enabled = downloadState !is ApkDownloadState.Downloading,
                    )
                }

                AnimatedContent(
                    targetState = dialogPhase,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                            expandVertically(
                                animationSpec = tween(220, easing = FastOutSlowInEasing),
                                expandFrom = Alignment.Top,
                            )) togetherWith (
                            fadeOut(animationSpec = tween(160, easing = FastOutSlowInEasing)) +
                                shrinkVertically(
                                    animationSpec = tween(180, easing = FastOutSlowInEasing),
                                    shrinkTowards = Alignment.Top,
                                )
                            )
                    },
                    label = "update_dialog_status_morph",
                ) { phase ->
                    when (phase) {
                        1 -> {
                            val downloading = downloadState as? ApkDownloadState.Downloading
                            val rawProgress = downloading?.progress
                            val animatedProgressState = animateFloatAsState(
                                targetValue = (rawProgress ?: 0f).coerceIn(0f, 1f),
                                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                                label = "apk_download_progress_fraction",
                            )
                            val percentLabel = if (rawProgress != null) {
                                "${kotlin.math.round(rawProgress * 100f).toInt().coerceIn(0, 100)}%"
                            } else {
                                "下载中"
                            }
                            val downloadedText = AppUpdateChecker.formatFileSize(downloading?.downloadedBytes ?: 0L)
                            val totalText = downloading?.totalBytes?.takeIf { it > 0L }
                                ?.let(AppUpdateChecker::formatFileSize)
                                ?: "计算总大小中"

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_dialog_downloading_panel"),
                                shape = MaterialTheme.shapes.medium,
                                color = colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.28f)),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = "正在通过「${(downloading?.mirrorSource ?: selectedMirrorSource).label}」下载",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = percentLabel,
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.testTag("update_dialog_progress_percent"),
                                        )
                                    }

                                    FlowLinearProgressBar(
                                        progress = if (rawProgress != null) {
                                            { animatedProgressState.value }
                                        } else {
                                            null
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .testTag("update_dialog_download_progress"),
                                        color = colorScheme.primary,
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "$downloadedText / $totalText",
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.testTag("update_dialog_progress_bytes"),
                                        )
                                        Text(
                                            text = "应用内流式缓存",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        2 -> {
                            val ready = downloadState as? ApkDownloadState.ReadyToInstall
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_dialog_ready_panel"),
                                shape = MaterialTheme.shapes.medium,
                                color = colorScheme.primaryContainer.copy(
                                    alpha = if (flowColors.isDark) 0.42f else 0.68f,
                                ),
                                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f)),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "安装包已下载完成",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = colorScheme.primary,
                                        )
                                        if (ready != null && ready.totalBytes > 0L) {
                                            Text(
                                                text = AppUpdateChecker.formatFileSize(ready.totalBytes),
                                                fontFamily = MonoFontFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }

                                    FlowLinearProgressBar(
                                        progress = { 1f },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp),
                                        color = colorScheme.primary,
                                    )

                                    Text(
                                        text = if (ready?.needsInstallPermission == true) {
                                            "需先开启系统「安装未知应用」开关；授权并返回后将自动继续覆盖安装。"
                                        } else {
                                            "点击下方「立即安装」将通过系统安装器直接覆盖升级，原有日程与设置保持保留。"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurface,
                                    )
                                }
                            }
                        }

                        3 -> {
                            val failed = downloadState as? ApkDownloadState.Failed
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_dialog_error_panel"),
                                shape = MaterialTheme.shapes.medium,
                                color = colorScheme.errorContainer.copy(
                                    alpha = if (flowColors.isDark) 0.45f else 0.72f,
                                ),
                                border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                            ) {
                                Text(
                                    text = failed?.message ?: "安装包下载失败，请切换线路重试或前往发布页下载",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }

                        else -> {
                            Text(
                                text = if (release.hasApkAsset) {
                                    "将通过「${selectedMirrorSource.label}」在应用内下载安装包并引导安装；若超时可点选上方其他线路重试。"
                                } else {
                                    "当前 Release 未包含直接 APK 资源，将打开 GitHub Releases 发布页查看下载。"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            AnimatedContent(
                targetState = dialogPhase,
                transitionSpec = {
                    fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(140, easing = FastOutSlowInEasing))
                },
                label = "update_dialog_confirm_cta",
            ) { phase ->
                when (phase) {
                    1 -> {
                        FilledTonalButton(
                            onClick = {
                                haptics.tick()
                                onCancelDownload()
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colorScheme.errorContainer,
                                contentColor = colorScheme.onErrorContainer,
                            ),
                            modifier = Modifier.testTag("update_dialog_cancel_download"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("取消下载")
                        }
                    }

                    2 -> {
                        val needsPermission = (downloadState as? ApkDownloadState.ReadyToInstall)
                            ?.needsInstallPermission == true
                        Button(
                            onClick = {
                                haptics.confirm()
                                onInstallApk()
                            },
                            modifier = Modifier.testTag("update_dialog_install_now"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.InstallMobile,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (needsPermission) "去授权并安装" else "立即安装")
                        }
                    }

                    3 -> {
                        Button(
                            onClick = {
                                haptics.tick()
                                onStartInAppUpdate()
                            },
                            modifier = Modifier.testTag("update_dialog_in_app_update"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("重新下载")
                        }
                    }

                    else -> {
                        if (release.hasApkAsset) {
                            Button(
                                onClick = {
                                    haptics.confirm()
                                    onStartInAppUpdate()
                                },
                                modifier = Modifier.testTag("update_dialog_in_app_update"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("应用内更新")
                            }
                        } else {
                            Button(
                                onClick = {
                                    haptics.tick()
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(release.releasePageUrl))
                                    runCatching { context.startActivity(intent) }.onFailure {
                                        onShowMessage("无法打开浏览器，请访问：${release.releasePageUrl}")
                                    }
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("update_dialog_release_page"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("前往发布页")
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (release.hasApkAsset && release.releasePageUrl.isNotBlank() && dialogPhase != 1) {
                    TextButton(
                        onClick = {
                            haptics.tick()
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(release.releasePageUrl))
                            runCatching { context.startActivity(intent) }.onFailure {
                                onShowMessage("无法打开浏览器，请访问：${release.releasePageUrl}")
                            }
                        },
                        modifier = Modifier.testTag("update_dialog_release_page"),
                    ) {
                        Text("发布页")
                    }
                }
                TextButton(
                    onClick = {
                        haptics.tick()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("update_dialog_dismiss"),
                ) {
                    Text(if (dialogPhase == 1) "后台下载" else "稍后再说")
                }
            }
        },
    )
}


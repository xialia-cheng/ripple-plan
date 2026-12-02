package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BackupRestoreMode
import com.example.data.FullBackupPayload
import com.example.ui.theme.FlowTheme

@Composable
fun SelectablePillOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showCheckIcon: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val containerColor = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerLow
    val contentColor = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
    val borderColor = if (selected) colorScheme.primary.copy(alpha = 0.55f) else colorScheme.outlineVariant

    Surface(
        onClick = {
            haptics.tick()
            onClick()
        },
        modifier = modifier.height(38.dp),
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (showCheckIcon && selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun SwitchSettingRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    switchTestTag: String? = null,
    useLargeTitle: Boolean = false,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (useLargeTitle) Modifier.padding(vertical = 6.dp) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(
                text = title,
                style = if (useLargeTitle) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                fontWeight = if (useLargeTitle) FontWeight.Normal else FontWeight.Medium,
                color = colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = {
                haptics.tick()
                onCheckedChange(it)
            },
            modifier = if (switchTestTag != null) Modifier.testTag(switchTestTag) else Modifier,
        )
    }
}

@Composable
fun SettingsGroupCard(
    icon: ImageVector,
    title: String,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val flowColors = FlowTheme.colors

    Surface(
        shape = MaterialTheme.shapes.large,
        color = flowColors.cardElevated,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                    )
                }
                trailing?.invoke()
            }
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.65f))
            content()
        }
    }
}

@Composable
fun ExpandableSettingSection(
    icon: ImageVector,
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    headerTestTag: String? = null,
    summaryColor: Color? = null,
    trailingBadge: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val flowColors = FlowTheme.colors
    val haptics = rememberAppHaptics()
    val arrowRotationState = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "expandable_section_arrow_rotation",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = flowColors.cardElevated,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            val headerModifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .clickable {
                    haptics.tick()
                    onToggle()
                }
                .let { base ->
                    if (headerTestTag != null) base.testTag(headerTestTag) else base
                }
                .padding(horizontal = 16.dp, vertical = 14.dp)

            Row(
                modifier = headerModifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            colorScheme.primaryContainer.copy(
                                alpha = if (flowColors.isDark) 0.45f else 0.78f,
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = summaryColor ?: colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                trailingBadge?.invoke()

                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起$title" else "展开$title",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            rotationZ = arrowRotationState.value
                        },
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                ) + fadeIn(animationSpec = tween(durationMillis = 200)),
                exit = shrinkVertically(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                ) + fadeOut(animationSpec = tween(durationMillis = 150)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.65f))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = content,
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable {
                haptics.tick()
                onClick()
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun BackupRestoreConfirmDialog(
    payload: FullBackupPayload,
    onSelectMode: (BackupRestoreMode) -> Unit,
    onDismiss: () -> Unit,
    testTagPrefix: String = "backup_restore_",
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "选择 JSON 备份恢复方式",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val lunchSuffix = if (payload.lunchBreakBackup != null) "及午休分隔带配置" else ""
                Text(
                    text = "已解析到 ${payload.timetables.size} 张课表、${payload.courses.size} 门课程、${payload.schedules.size} 条日程（含已完成记录）$lunchSuffix。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = "• 智能合并（推荐）：保留现有本地数据并自动跳过完全重复的课程与日程。\n• 清空覆盖：先清空当前所有课表、节次与日程，再按备份完全还原。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptics.confirm()
                    onSelectMode(BackupRestoreMode.SMART_MERGE)
                },
                modifier = Modifier.testTag("${testTagPrefix}merge"),
            ) {
                Text("智能合并")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = {
                        haptics.tick()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("${testTagPrefix}cancel"),
                ) {
                    Text("取消")
                }
                TextButton(
                    onClick = {
                        haptics.tick()
                        onSelectMode(BackupRestoreMode.OVERWRITE_ALL)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.error),
                    modifier = Modifier.testTag("${testTagPrefix}overwrite"),
                ) {
                    Text("清空覆盖")
                }
            }
        },
    )
}

/**
 * Returns a soft theme-adaptive track color harmonizing with Light, Dark, and Dynamic themes.
 */
@Composable
fun flowProgressTrackColor(
    activeColor: Color = MaterialTheme.colorScheme.primary,
): Color {
    val isDark = FlowTheme.colors.isDark
    return activeColor.copy(alpha = if (isDark) 0.22f else 0.16f)
}

/**
 * Theme-adaptive native Material 3 linear progress bar with rounded stroke caps.
 * Pass `progress = { fraction }` for draw-phase determinate updates without recomposition,
 * or `progress = null` for indeterminate mode.
 */
@Composable
fun FlowLinearProgressBar(
    modifier: Modifier = Modifier,
    progress: (() -> Float)? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = flowProgressTrackColor(color),
    strokeCap: StrokeCap = StrokeCap.Round,
) {
    if (progress != null) {
        LinearProgressIndicator(
            progress = { progress().coerceIn(0f, 1f) },
            modifier = modifier,
            color = color,
            trackColor = trackColor,
            strokeCap = strokeCap,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    } else {
        LinearProgressIndicator(
            modifier = modifier,
            color = color,
            trackColor = trackColor,
            strokeCap = strokeCap,
            gapSize = 0.dp,
        )
    }
}

/**
 * Draw-phase two-stage Material 3 Live Update progress track matching Android 16 ProgressStyle:
 * - When [hasLeadPrepSegment] is true: 0..30% represents prep/lead stage and 30%..100% represents
 *   the active session with a crisp stage divider at 30%.
 * - Reads [progress] inside Canvas draw scope to stay free of frame recompositions.
 */
@Composable
fun FlowSegmentedLiveProgressBar(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    hasLeadPrepSegment: Boolean = false,
    prepColor: Color = MaterialTheme.colorScheme.tertiary,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    prepTrackColor: Color = flowProgressTrackColor(prepColor),
    activeTrackColor: Color = flowProgressTrackColor(activeColor),
    dividerColor: Color = MaterialTheme.colorScheme.surface,
) {
    if (!hasLeadPrepSegment) {
        FlowLinearProgressBar(
            progress = progress,
            modifier = modifier,
            color = activeColor,
            trackColor = activeTrackColor,
        )
        return
    }
    Canvas(modifier = modifier.fillMaxWidth()) {
        val barWidth = size.width
        val barHeight = size.height
        if (barWidth <= 0f || barHeight <= 0f) return@Canvas

        val current = progress().coerceIn(0f, 1f)
        val corner = CornerRadius(barHeight / 2f, barHeight / 2f)
        val splitX = barWidth * 0.30f
        val gap = (barHeight * 0.45f).coerceIn(1.5.dp.toPx(), 3.dp.toPx())
        val halfGap = gap / 2f
        val prepRight = (splitX - halfGap).coerceAtLeast(0f)
        val activeLeft = (splitX + halfGap).coerceAtMost(barWidth)

        if (prepRight > 0f) {
            drawRoundRect(
                color = prepTrackColor,
                topLeft = Offset.Zero,
                size = Size(prepRight, barHeight),
                cornerRadius = corner,
            )
            val prepFraction = (current / 0.30f).coerceIn(0f, 1f)
            val prepFillWidth = prepRight * prepFraction
            if (prepFillWidth > 0f) {
                drawRoundRect(
                    color = prepColor,
                    topLeft = Offset.Zero,
                    size = Size(prepFillWidth, barHeight),
                    cornerRadius = corner,
                )
            }
        }

        val activeTrackWidth = (barWidth - activeLeft).coerceAtLeast(0f)
        if (activeTrackWidth > 0f) {
            drawRoundRect(
                color = activeTrackColor,
                topLeft = Offset(activeLeft, 0f),
                size = Size(activeTrackWidth, barHeight),
                cornerRadius = corner,
            )
            val activeFraction = ((current - 0.30f) / 0.70f).coerceIn(0f, 1f)
            val activeFillWidth = activeTrackWidth * activeFraction
            if (activeFillWidth > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(activeLeft, 0f),
                    size = Size(activeFillWidth, barHeight),
                    cornerRadius = corner,
                )
            }
        }

        drawLine(
            color = dividerColor.copy(alpha = 0.65f),
            start = Offset(splitX, 0f),
            end = Offset(splitX, barHeight),
            strokeWidth = 1.dp.toPx(),
        )
    }
}

/**
 * Theme-adaptive native Material 3 circular progress indicator with rounded stroke caps.
 * Pass `progress = { fraction }` for draw-phase determinate arcs, or `null` for indeterminate spinner.
 */
@Composable
fun FlowCircularProgressBar(
    modifier: Modifier = Modifier,
    progress: (() -> Float)? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = flowProgressTrackColor(color),
    strokeWidth: Dp = 3.dp,
    strokeCap: StrokeCap = StrokeCap.Round,
) {
    if (progress != null) {
        CircularProgressIndicator(
            progress = { progress().coerceIn(0f, 1f) },
            modifier = modifier,
            color = color,
            strokeWidth = strokeWidth,
            trackColor = trackColor,
            strokeCap = strokeCap,
            gapSize = 0.dp,
        )
    } else {
        CircularProgressIndicator(
            modifier = modifier,
            color = color,
            strokeWidth = strokeWidth,
            trackColor = trackColor,
            strokeCap = strokeCap,
        )
    }
}

/**
 * Animated loading feedback pill/banner that mounts the Material 3 spinner ONLY when [visible]
 * is true so idle infinite animations never run in background/hidden containers.
 */
@Composable
fun FlowLoadingBanner(
    visible: Boolean,
    message: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically(
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        ) + fadeIn(animationSpec = tween(durationMillis = 180)),
        exit = shrinkVertically(
            animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        ) + fadeOut(animationSpec = tween(durationMillis = 140)),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = colorScheme.primaryContainer.copy(
                alpha = if (FlowTheme.colors.isDark) 0.42f else 0.65f,
            ),
            border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.28f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FlowCircularProgressBar(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.2.dp,
                    color = colorScheme.primary,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}


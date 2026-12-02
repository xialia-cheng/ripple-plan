package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.CustomScheduleTag
import com.example.data.DateTimeUtils
import com.example.data.ScheduleCategory
import com.example.data.ScheduleEntity
import com.example.data.TagIconCatalog
import com.example.data.WeekStartDay
import com.example.ui.components.CustomTagManagerDialog
import com.example.ui.components.FlowCircularProgressBar
import com.example.ui.components.FlowLoadingBanner
import com.example.ui.components.HeroLiveCard
import com.example.ui.components.ScheduleItemCard
import com.example.ui.components.ScheduleListSectionHeader
import com.example.ui.components.SmartCaptureFab
import com.example.ui.components.rememberAppHaptics
import com.example.ui.components.rememberScrollAwareFabState
import com.example.ui.theme.FlowMotion
import com.example.ui.theme.FlowTheme
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun HomeScreen(
    viewModel: ScheduleViewModel,
    onOpenSmartCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val swipeThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }
    var horizontalDragTotal by remember { mutableFloatStateOf(0f) }
    var showCustomTagManager by remember { mutableStateOf(false) }
    val fabScrollState = rememberScrollAwareFabState()
    val compactListState = rememberLazyListState()

    androidx.compose.runtime.LaunchedEffect(state.selectedDateMillis, state.selectedFilter) {
        fabScrollState.expand()
    }
    androidx.compose.runtime.LaunchedEffect(compactListState) {
        snapshotFlow {
            compactListState.firstVisibleItemIndex == 0 && compactListState.firstVisibleItemScrollOffset <= 12
        }
            .distinctUntilChanged()
            .collect { atTop ->
                if (atTop) {
                    fabScrollState.expand()
                }
            }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                .pointerInput(state.selectedDateMillis) {
                    detectHorizontalDragGestures(
                        onDragStart = { horizontalDragTotal = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            horizontalDragTotal += dragAmount
                        },
                        onDragEnd = {
                            if (horizontalDragTotal <= -swipeThresholdPx) {
                                viewModel.shiftSelectedDate(1)
                            } else if (horizontalDragTotal >= swipeThresholdPx) {
                                viewModel.shiftSelectedDate(-1)
                            }
                            horizontalDragTotal = 0f
                        },
                        onDragCancel = { horizontalDragTotal = 0f },
                    )
                },
        ) {
            // Pinned top bar + weekday strip with statusBarsPadding so scrolling never clips under status bar
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding(),
                color = colorScheme.background.copy(alpha = 0.96f),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 1120.dp)
                            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TopHeaderRow(
                            selectedDateMillis = state.selectedDateMillis,
                            nowMillis = state.nowMillis,
                            onJumpToday = { viewModel.jumpToToday() },
                            onAddSchedule = { viewModel.openNewScheduleEditor() },
                        )

                        ScheduleWeekdayDateStrip(
                            weekDatesMillis = state.weekDatesMillis,
                            weekStartDay = state.weekStartDay,
                            selectedDateMillis = state.selectedDateMillis,
                            nowMillis = state.nowMillis,
                            scheduledDateKeys = state.scheduledDateKeys,
                            onSelectDate = { viewModel.selectDate(it) },
                            onShiftWeek = { delta -> viewModel.shiftSelectedDate(delta * 7) },
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.75.dp,
                color = colorScheme.outlineVariant.copy(alpha = 0.6f),
            )

            // Scrollable schedule content below the pinned header
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .nestedScroll(fabScrollState.nestedScrollConnection),
            ) {
                val isExpanded = maxWidth >= 700.dp
                val singlePaneExtraPadding = ((maxWidth - 640.dp) / 2).coerceAtLeast(0.dp)

                if (isExpanded) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 1120.dp)
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(0.45f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(bottom = 84.dp),
                            ) {
                                item(key = "expanded_loading_banner", contentType = "loading_banner") {
                                    FlowLoadingBanner(
                                        visible = state.isInitializing,
                                        message = "正在加载今日日程...",
                                    )
                                }
                                item(key = "expanded_today_summary", contentType = "today_summary") {
                                    TodaySummaryCard(
                                        pendingCount = state.todayPendingCount,
                                        completedCount = state.todayCompletedCount,
                                        totalCount = state.todayTotalCount,
                                    )
                                }
                                item(key = "expanded_hero_card", contentType = "hero_card") {
                                    HeroLiveCard(
                                        schedule = state.heroSchedule,
                                        nowMillis = state.nowMillis,
                                        isLiveActive = state.isHeroLiveActive,
                                        customTags = state.customTags,
                                        onComplete = { viewModel.toggleComplete(it) },
                                        onSnooze10Min = { viewModel.snoozeSchedule10Minutes(it) },
                                        onEdit = { viewModel.openEditScheduleEditor(it) },
                                    )
                                }
                            }

                            ScheduleTimelinePane(
                                state = state,
                                onSelectFilter = { viewModel.selectFilter(it) },
                                onSelectTagFilter = { viewModel.selectTagFilter(it) },
                                onResetTagFilter = { viewModel.resetTagFilter() },
                                onManageTags = { showCustomTagManager = true },
                                onToggleComplete = { viewModel.toggleComplete(it) },
                                onDelete = { viewModel.deleteSchedule(it) },
                                onEdit = { viewModel.openEditScheduleEditor(it) },
                                onLongClick = { viewModel.openQuickActionMenu(it) },
                                modifier = Modifier
                                    .weight(0.55f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = compactListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("home_schedule_list"),
                        contentPadding = PaddingValues(
                            start = 16.dp + singlePaneExtraPadding,
                            end = 16.dp + singlePaneExtraPadding,
                            top = 12.dp,
                            bottom = 84.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(key = "home_loading_banner", contentType = "loading_banner") {
                            FlowLoadingBanner(
                                visible = state.isInitializing,
                                message = "正在加载日程数据...",
                            )
                        }

                        item(key = "today_summary", contentType = "today_summary") {
                            TodaySummaryCard(
                                pendingCount = state.todayPendingCount,
                                completedCount = state.todayCompletedCount,
                                totalCount = state.todayTotalCount,
                            )
                        }

                        item(key = "hero_section_title", contentType = "section_title") {
                            SectionTitleRow(
                                title = if (state.isHeroLiveActive) "当前进行中 · 实况通知已激活" else "当前进行中 / 即将开始",
                                trailingHint = if (state.isHeroLiveActive) "状态栏实况胶囊或进度通知同步中" else null,
                            )
                        }

                        item(key = "hero_card", contentType = "hero_card") {
                            HeroLiveCard(
                                schedule = state.heroSchedule,
                                nowMillis = state.nowMillis,
                                isLiveActive = state.isHeroLiveActive,
                                customTags = state.customTags,
                                onComplete = { viewModel.toggleComplete(it) },
                                onSnooze10Min = { viewModel.snoozeSchedule10Minutes(it) },
                                onEdit = { viewModel.openEditScheduleEditor(it) },
                            )
                        }

                        item(key = "filter_row", contentType = "filter_row") {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                FilterChipsRow(
                                    selected = state.selectedFilter,
                                    selectedDateMillis = state.selectedDateMillis,
                                    onSelect = { viewModel.selectFilter(it) },
                                )
                                TagQuickFilterStrip(
                                    selectedTagFilter = state.selectedTagFilter,
                                    customTags = state.customTags,
                                    onSelectTagFilter = { viewModel.selectTagFilter(it) },
                                    onManageTags = { showCustomTagManager = true },
                                )
                            }
                        }

                        scheduleTimelineItems(
                            groups = state.groupedSchedules,
                            nowMillis = state.nowMillis,
                            selectedDateMillis = state.selectedDateMillis,
                            isDayScopedFilter = state.isDayScopedFilter,
                            showDateBadge = !state.isDayScopedFilter,
                            customTags = state.customTags,
                            selectedTagFilter = state.selectedTagFilter,
                            onResetTagFilter = { viewModel.resetTagFilter() },
                            onToggleComplete = { viewModel.toggleComplete(it) },
                            onDelete = { viewModel.deleteSchedule(it) },
                            onEdit = { viewModel.openEditScheduleEditor(it) },
                            onLongClick = { viewModel.openQuickActionMenu(it) },
                        )
                    }
                }
            }
            }

            // Unified sparkle trigger button (bottom-right) with spring rebound & scroll collapse/expand
            SmartCaptureFab(
                visible = fabScrollState.isVisible,
                contentDescription = "一句话智能创建日程",
                testTag = "schedule_smart_capture_fab",
                onClick = onOpenSmartCapture,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }

    if (showCustomTagManager) {
        CustomTagManagerDialog(
            customTags = state.customTags,
            onAddTag = { name, hex, iconKey -> viewModel.addCustomTag(name, hex, iconKey) },
            onUpdateTag = { id, name, hex, iconKey -> viewModel.updateCustomTag(id, name, hex, iconKey) },
            onDeleteTag = { id -> viewModel.deleteCustomTag(id) },
            onDismiss = { showCustomTagManager = false },
        )
    }
}

private fun LazyListScope.scheduleTimelineItems(
    groups: List<ScheduleTimelineGroup>,
    nowMillis: Long,
    selectedDateMillis: Long,
    isDayScopedFilter: Boolean,
    showDateBadge: Boolean,
    customTags: List<CustomScheduleTag>,
    selectedTagFilter: ScheduleTagFilter,
    onResetTagFilter: () -> Unit,
    onToggleComplete: (ScheduleEntity) -> Unit,
    onDelete: (ScheduleEntity) -> Unit,
    onEdit: (ScheduleEntity) -> Unit,
    onLongClick: (ScheduleEntity) -> Unit,
) {
    if (groups.isEmpty()) {
        item(key = "empty_state", contentType = "empty_state") {
            EmptyScheduleCard(
                selectedDateMillis = selectedDateMillis,
                nowMillis = nowMillis,
                isDayScopedFilter = isDayScopedFilter,
                selectedTagFilter = selectedTagFilter,
                customTags = customTags,
                onResetTagFilter = onResetTagFilter,
                modifier = Modifier.animateItem(
                    fadeInSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    placementSpec = FlowMotion.standardSpring(),
                    fadeOutSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                ),
            )
        }
        return
    }

    groups.forEach { group ->
        item(key = "header_${group.key}", contentType = "section_header") {
            ScheduleListSectionHeader(
                title = group.title,
                count = group.items.size,
                isCompletedGroup = group.isCompletedGroup,
                modifier = Modifier.animateItem(
                    fadeInSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    placementSpec = FlowMotion.standardSpring(),
                    fadeOutSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                ),
            )
        }
        itemsIndexed(
            items = group.items,
            key = { _, item -> item.id },
            contentType = { _, _ -> "schedule_item_card" },
        ) { index, schedule ->
            ScheduleItemCard(
                schedule = schedule,
                nowMillis = nowMillis,
                showDateBadge = showDateBadge,
                isFirstInGroup = index == 0,
                isLastInGroup = index == group.items.lastIndex,
                customTags = customTags,
                onToggleComplete = onToggleComplete,
                onDelete = onDelete,
                onClick = onEdit,
                onLongClick = onLongClick,
                modifier = Modifier.animateItem(
                    fadeInSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    placementSpec = FlowMotion.standardSpring(),
                    fadeOutSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                ),
            )
        }
    }
}

@Composable
private fun TopHeaderRow(
    selectedDateMillis: Long,
    nowMillis: Long,
    onJumpToday: () -> Unit,
    onAddSchedule: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val isSelectedToday = DateTimeUtils.isSameDay(selectedDateMillis, nowMillis)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "日程",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f),
            )

            // Primary "+ 新建日程" pill button placed cleanly in top bar right
            Surface(
                onClick = {
                    haptics.tick()
                    onAddSchedule()
                },
                shape = CircleShape,
                color = colorScheme.primary,
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("add_schedule_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.cd_add_schedule),
                        tint = colorScheme.onPrimary,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        text = stringResource(R.string.action_add_schedule),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onPrimary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AnimatedContent(
                targetState = selectedDateMillis,
                modifier = Modifier.weight(1f, fill = false),
                transitionSpec = {
                    val movingForward = targetState >= initialState
                    val enter = slideInHorizontally(
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                        initialOffsetX = { fullWidth -> if (movingForward) fullWidth / 3 else -fullWidth / 3 },
                    ) + fadeIn(
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    )
                    val exit = slideOutHorizontally(
                        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth -> if (movingForward) -fullWidth / 3 else fullWidth / 3 },
                    ) + fadeOut(
                        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                    )
                    (enter togetherWith exit).using(SizeTransform(clip = false))
                },
                label = "schedule_header_date_transition",
            ) { targetDateMillis ->
                Text(
                    text = DateTimeUtils.formatDateHeader(targetDateMillis),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("schedule_selected_date_subtitle"),
                )
            }
            AnimatedVisibility(
                visible = !isSelectedToday,
                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.88f, animationSpec = tween(180)),
                exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.88f, animationSpec = tween(140)),
            ) {
                Surface(
                    shape = CircleShape,
                    color = colorScheme.secondaryContainer,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            haptics.tick()
                            onJumpToday()
                        }
                        .testTag("schedule_jump_today_pill"),
                ) {
                    Text(
                        text = "回今天",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScheduleWeekdayDateStrip(
    weekDatesMillis: List<Long>,
    weekStartDay: WeekStartDay,
    selectedDateMillis: Long,
    nowMillis: Long,
    scheduledDateKeys: Set<String>,
    onSelectDate: (Long) -> Unit,
    onShiftWeek: (Int) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val flowColors = FlowTheme.colors
    val haptics = rememberAppHaptics()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("schedule_weekday_strip"),
        shape = MaterialTheme.shapes.large,
        color = flowColors.cardElevated,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    haptics.tick()
                    onShiftWeek(-1)
                },
                modifier = Modifier
                    .size(32.dp)
                    .testTag("schedule_prev_week_btn"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "上一周",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            val currentWeekStartMillis = weekDatesMillis.firstOrNull()
                ?: DateTimeUtils.weekStartOfWeekMillis(selectedDateMillis, weekStartDay)

            AnimatedContent(
                targetState = currentWeekStartMillis,
                modifier = Modifier
                    .weight(1f)
                    .clipToBounds(),
                transitionSpec = {
                    val movingForward = targetState >= initialState
                    val enter = slideInHorizontally(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                        initialOffsetX = { fullWidth -> if (movingForward) fullWidth / 2 else -fullWidth / 2 },
                    ) + fadeIn(
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    )
                    val exit = slideOutHorizontally(
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth -> if (movingForward) -fullWidth / 2 else fullWidth / 2 },
                    ) + fadeOut(
                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                    )
                    (enter togetherWith exit).using(SizeTransform(clip = false))
                },
                label = "schedule_weekday_strip_transition",
            ) { targetWeekStart ->
                val animatedWeekDates = remember(targetWeekStart, weekStartDay) {
                    DateTimeUtils.weekDatesContaining(targetWeekStart, weekStartDay)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (index in 0 until 7) {
                        val dateMillis = animatedWeekDates.getOrNull(index) ?: nowMillis
                        val isSelected = DateTimeUtils.isSameDay(dateMillis, selectedDateMillis)
                        val isToday = DateTimeUtils.isSameDay(dateMillis, nowMillis)
                        val hasSchedule = DateTimeUtils.formatDateKey(dateMillis) in scheduledDateKeys
                        val dayLabel = DateTimeUtils.dayOfWeekShortChinese(DateTimeUtils.isoDayOfWeek(dateMillis))
                        val dayNum = DateTimeUtils.formatDayOfMonth(dateMillis)

                        val pillBg by animateColorAsState(
                            targetValue = when {
                                isSelected -> colorScheme.primary
                                isToday -> colorScheme.primaryContainer.copy(alpha = if (flowColors.isDark) 0.42f else 0.55f)
                                else -> Color.Transparent
                            },
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                            label = "schedule_day_pill_bg_$index",
                        )
                        val pillBorder = when {
                            !isSelected && isToday -> BorderStroke(1.5.dp, colorScheme.primary)
                            else -> null
                        }
                        val topColor by animateColorAsState(
                            targetValue = when {
                                isSelected -> colorScheme.onPrimary
                                isToday -> colorScheme.primary
                                else -> colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                            },
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                            label = "schedule_day_top_color_$index",
                        )
                        val numColor by animateColorAsState(
                            targetValue = when {
                                isSelected -> colorScheme.onPrimary
                                isToday -> colorScheme.primary
                                else -> colorScheme.onSurface.copy(alpha = 0.76f)
                            },
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                            label = "schedule_day_num_color_$index",
                        )
                        val dotColor by animateColorAsState(
                            targetValue = when {
                                isSelected && (hasSchedule || isToday) -> colorScheme.onPrimary
                                isToday -> colorScheme.primary
                                hasSchedule -> colorScheme.outline.copy(alpha = 0.75f)
                                else -> Color.Transparent
                            },
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                            label = "schedule_day_dot_color_$index",
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 1.5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = pillBg,
                                border = pillBorder,
                                shadowElevation = if (isSelected) 2.dp else 0.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        haptics.tick()
                                        onSelectDate(dateMillis)
                                    }
                                    .testTag("schedule_weekday_${index + 1}"),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = dayLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                                        color = topColor,
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = dayNum,
                                        fontFamily = MonoFontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected || isToday) FontWeight.ExtraBold else FontWeight.Medium,
                                        color = numColor,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(if (isToday && !isSelected) 5.dp else 4.dp)
                                            .clip(CircleShape)
                                            .background(dotColor),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            IconButton(
                onClick = {
                    haptics.tick()
                    onShiftWeek(1)
                },
                modifier = Modifier
                    .size(32.dp)
                    .testTag("schedule_next_week_btn"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "下一周",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun TodaySummaryCard(
    pendingCount: Int,
    completedCount: Int,
    totalCount: Int,
) {
    val colorScheme = MaterialTheme.colorScheme
    val flowColors = FlowTheme.colors
    val cardShape = MaterialTheme.shapes.large

    val ratio = if (totalCount == 0) 0f else completedCount.toFloat() / totalCount.toFloat()
    val animatedRatioState = animateFloatAsState(
        targetValue = ratio,
        animationSpec = FlowMotion.standardSpring(),
        label = "today_ring",
    )
    val ringColor = if (totalCount > 0 && pendingCount == 0) {
        flowColors.completedAccent
    } else {
        colorScheme.primary
    }

    val cardModifier = if (!flowColors.isDark) {
        Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 4.dp,
                shape = cardShape,
                ambientColor = flowColors.cardShadowColor,
                spotColor = flowColors.cardShadowColor,
            )
    } else {
        Modifier.fillMaxWidth()
    }

    Surface(
        modifier = cardModifier.testTag("today_todo_summary_card"),
        shape = cardShape,
        color = flowColors.cardElevated,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.today_todo_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "$pendingCount",
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp,
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = "项待完成",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (totalCount == 0) {
                        "本地离线存储 · 无需登录"
                    } else {
                        "今日共 $totalCount 项 · 已完成 $completedCount 项"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }

            Box(
                modifier = Modifier.size(60.dp),
                contentAlignment = Alignment.Center,
            ) {
                FlowCircularProgressBar(
                    progress = { animatedRatioState.value },
                    modifier = Modifier.size(56.dp),
                    color = ringColor,
                    trackColor = colorScheme.surfaceContainerHigh,
                    strokeWidth = 6.dp,
                )
                Text(
                    text = "${(ratio * 100).toInt()}%",
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = ringColor,
                )
            }
        }
    }
}

@Composable
private fun SectionTitleRow(
    title: String,
    trailingHint: String?,
) {
    val colorScheme = MaterialTheme.colorScheme
    val flowColors = FlowTheme.colors
    var retainedHint by remember { mutableStateOf(trailingHint) }
    if (trailingHint != null) {
        retainedHint = trailingHint
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        AnimatedContent(
            targetState = title,
            modifier = Modifier.weight(1f, fill = false),
            transitionSpec = {
                fadeIn(tween(durationMillis = 260, easing = FastOutSlowInEasing)) togetherWith
                    fadeOut(tween(durationMillis = 180, easing = FastOutSlowInEasing))
            },
            label = "home_hero_section_title",
        ) { targetTitle ->
            Text(
                text = targetTitle,
                style = MaterialTheme.typography.titleSmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(
            visible = trailingHint != null && retainedHint != null,
            enter = fadeIn(tween(durationMillis = 280, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.94f, animationSpec = tween(durationMillis = 260)),
            exit = fadeOut(tween(durationMillis = 200, easing = FastOutSlowInEasing)) +
                scaleOut(targetScale = 0.94f, animationSpec = tween(durationMillis = 180)),
            label = "home_hero_live_hint",
        ) {
            retainedHint?.let { hint ->
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = flowColors.liveAccent,
                )
            }
        }
    }
}

@Composable
private fun FilterChipsRow(
    selected: ScheduleFilter,
    selectedDateMillis: Long,
    onSelect: (ScheduleFilter) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val flowColors = FlowTheme.colors
    val haptics = rememberAppHaptics()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val visibleFilters = remember {
            listOf(
                ScheduleFilter.TODAY,
                ScheduleFilter.TOMORROW,
                ScheduleFilter.UPCOMING,
                ScheduleFilter.ALL,
            )
        }
        visibleFilters.forEach { filter ->
            val isSelected = filter == selected
            FilterChip(
                selected = isSelected,
                onClick = {
                    haptics.tick()
                    onSelect(filter)
                },
                label = { Text(filter.label, maxLines = 1, softWrap = false) },
                modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}"),
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = flowColors.cardElevated,
                    labelColor = colorScheme.onSurfaceVariant,
                    selectedContainerColor = colorScheme.primaryContainer,
                    selectedLabelColor = colorScheme.onPrimaryContainer,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = colorScheme.outlineVariant,
                    selectedBorderColor = colorScheme.primary.copy(alpha = 0.45f),
                ),
            )
        }
        if (selected == ScheduleFilter.SELECTED_DAY) {
            FilterChip(
                selected = true,
                onClick = { },
                label = {
                    Text(
                        text = DateTimeUtils.formatMonthDay(selectedDateMillis),
                        maxLines = 1,
                        softWrap = false,
                    )
                },
                modifier = Modifier.testTag("filter_chip_selected_day"),
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colorScheme.primaryContainer,
                    selectedLabelColor = colorScheme.onPrimaryContainer,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = true,
                    borderColor = colorScheme.primary.copy(alpha = 0.45f),
                    selectedBorderColor = colorScheme.primary.copy(alpha = 0.45f),
                ),
            )
        }
    }
}

@Composable
private fun TagQuickFilterStrip(
    selectedTagFilter: ScheduleTagFilter,
    customTags: List<CustomScheduleTag>,
    onSelectTagFilter: (ScheduleTagFilter) -> Unit,
    onManageTags: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val flowColors = FlowTheme.colors
    val haptics = rememberAppHaptics()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val isAll = selectedTagFilter == ScheduleTagFilter.All
        Surface(
            onClick = {
                haptics.tick()
                onSelectTagFilter(ScheduleTagFilter.All)
            },
            shape = CircleShape,
            color = if (isAll) colorScheme.secondaryContainer else flowColors.cardElevated,
            border = BorderStroke(
                width = 1.dp,
                color = if (isAll) colorScheme.secondary.copy(alpha = 0.45f) else colorScheme.outlineVariant,
            ),
            modifier = Modifier.testTag("tag_filter_all"),
        ) {
            Text(
                text = "全部标签",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isAll) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isAll) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            )
        }

        customTags.forEach { tag ->
            val targetFilter = ScheduleTagFilter.Custom(tag.id)
            val isSelected = selectedTagFilter == targetFilter
            val tagColor = tag.resolvedColor()
            Surface(
                onClick = {
                    haptics.tick()
                    onSelectTagFilter(targetFilter)
                },
                shape = CircleShape,
                color = if (isSelected) {
                    tagColor.copy(alpha = if (flowColors.isDark) 0.18f else 0.12f)
                } else {
                    flowColors.cardElevated
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) tagColor.copy(alpha = 0.55f) else colorScheme.outlineVariant,
                ),
                modifier = Modifier.testTag("tag_filter_custom_${tag.id}"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = tag.resolvedIcon(),
                        contentDescription = null,
                        tint = if (isSelected) tagColor else tagColor.copy(alpha = 0.85f),
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = tag.name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) tagColor else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        ScheduleCategory.entries
            .filter { it != ScheduleCategory.TEST }
            .forEach { category ->
                val targetFilter = ScheduleTagFilter.BuiltIn(category)
                val isSelected = selectedTagFilter == targetFilter
                val accent = category.accentColor
                Surface(
                    onClick = {
                        haptics.tick()
                        onSelectTagFilter(targetFilter)
                    },
                    shape = CircleShape,
                    color = if (isSelected) {
                        accent.copy(alpha = if (flowColors.isDark) 0.18f else 0.12f)
                    } else {
                        flowColors.cardElevated
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isSelected) accent.copy(alpha = 0.55f) else colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.testTag("tag_filter_category_${category.name.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = TagIconCatalog.iconForCategory(category),
                            contentDescription = null,
                            tint = if (isSelected) accent else accent.copy(alpha = 0.82f),
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = category.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) accent else colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

        Surface(
            onClick = {
                haptics.tick()
                onManageTags()
            },
            shape = CircleShape,
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            modifier = Modifier.testTag("schedule_manage_tags_chip"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Label,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = if (customTags.isEmpty()) "+ 标签" else "管理",
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun ScheduleTimelinePane(
    state: ScheduleUiState,
    onSelectFilter: (ScheduleFilter) -> Unit,
    onSelectTagFilter: (ScheduleTagFilter) -> Unit,
    onResetTagFilter: () -> Unit,
    onManageTags: () -> Unit,
    onToggleComplete: (ScheduleEntity) -> Unit,
    onDelete: (ScheduleEntity) -> Unit,
    onEdit: (ScheduleEntity) -> Unit,
    onLongClick: (ScheduleEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.testTag("home_schedule_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 84.dp),
    ) {
        item(key = "filter_row", contentType = "filter_row") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FilterChipsRow(
                    selected = state.selectedFilter,
                    selectedDateMillis = state.selectedDateMillis,
                    onSelect = onSelectFilter,
                )
                TagQuickFilterStrip(
                    selectedTagFilter = state.selectedTagFilter,
                    customTags = state.customTags,
                    onSelectTagFilter = onSelectTagFilter,
                    onManageTags = onManageTags,
                )
            }
        }
        scheduleTimelineItems(
            groups = state.groupedSchedules,
            nowMillis = state.nowMillis,
            selectedDateMillis = state.selectedDateMillis,
            isDayScopedFilter = state.isDayScopedFilter,
            showDateBadge = !state.isDayScopedFilter,
            customTags = state.customTags,
            selectedTagFilter = state.selectedTagFilter,
            onResetTagFilter = onResetTagFilter,
            onToggleComplete = onToggleComplete,
            onDelete = onDelete,
            onEdit = onEdit,
            onLongClick = onLongClick,
        )
    }
}

@Composable
private fun EmptyScheduleCard(
    selectedDateMillis: Long,
    nowMillis: Long,
    isDayScopedFilter: Boolean,
    selectedTagFilter: ScheduleTagFilter = ScheduleTagFilter.All,
    customTags: List<CustomScheduleTag> = emptyList(),
    onResetTagFilter: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val flowColors = FlowTheme.colors
    val haptics = rememberAppHaptics()
    val cardShape = MaterialTheme.shapes.large
    val isCustomNonToday = isDayScopedFilter && !DateTimeUtils.isSameDay(selectedDateMillis, nowMillis)
    val activeTagLabel = when (selectedTagFilter) {
        ScheduleTagFilter.All -> null
        is ScheduleTagFilter.BuiltIn -> selectedTagFilter.category.label
        is ScheduleTagFilter.Custom -> customTags.firstOrNull { it.id == selectedTagFilter.tagId }?.name ?: "所选标签"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("empty_schedule_card"),
        shape = cardShape,
        color = flowColors.cardElevated,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (flowColors.isDark) {
                Image(
                    painter = painterResource(id = R.drawable.img_empty_schedule_1795285804505),
                    contentDescription = stringResource(R.string.cd_empty_illustration),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .clip(MaterialTheme.shapes.medium),
                )
            } else {
                // Airy ColorOS 17 Aquamorphic light-mode serenity header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    colorScheme.primaryContainer.copy(alpha = 0.7f),
                                    colorScheme.secondaryContainer.copy(alpha = 0.75f),
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(colorScheme.surfaceContainerLowest),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EventAvailable,
                            contentDescription = stringResource(R.string.cd_empty_illustration),
                            tint = colorScheme.primary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = when {
                    activeTagLabel != null -> "「$activeTagLabel」标签下暂无日程"
                    isCustomNonToday -> "${DateTimeUtils.formatDateShort(selectedDateMillis)} 暂无安排日程"
                    else -> stringResource(R.string.empty_schedule_title)
                },
                style = MaterialTheme.typography.titleMedium,
                color = colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = when {
                    activeTagLabel != null -> "可点击下方按钮切回全部标签，或为该分类新建日程"
                    isCustomNonToday -> "左右滑动可切换前一天 / 后一天，或点击右上角「+ 新建」/ 右下角 ✨ 添加日程"
                    else -> "点击右上角「+ 新建」或右下角 ✨ 一句话快速创建你的下一条日程"
                },
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (activeTagLabel != null) {
                Spacer(modifier = Modifier.height(10.dp))
                TextButton(
                    onClick = {
                        haptics.tick()
                        onResetTagFilter()
                    },
                    modifier = Modifier.testTag("reset_tag_filter_button"),
                ) {
                    Text("查看全部标签")
                }
            }
        }
    }
}

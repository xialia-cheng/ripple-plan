package com.example

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.CourseColorPalette
import com.example.data.CourseEntity
import com.example.data.DateTimeUtils
import com.example.data.RepeatRule
import com.example.data.ScheduleDatabase
import com.example.data.ScheduleEntity
import com.example.data.SectionTimeEntity
import com.example.data.TimetableEntity
import com.example.data.TimetableRepository
import com.example.data.WeekStartDay
import com.example.notification.LiveActivityItem
import com.example.notification.LiveActivitySourceType
import com.example.notification.LiveUpdateCoordinator
import com.example.notification.LiveUpdateManager
import com.example.notification.ScheduleAlarmReceiver
import com.example.notification.ScheduleAlarmScheduler
import com.example.notification.ScheduleGuardService
import com.example.ui.study.StudyViewModel
import org.robolectric.Robolectric
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveUpdatePolishRobolectricTest {

    @Test
    fun `same item transitions in place without cancelling capsule and exposes prep snooze action`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as Application
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { (app as? ScheduleApp)?.awaitInitialSync() }

        assertFalse(LiveUpdateManager.shouldCancelBeforeRepost(isSameItem = true, isCurrentlyActiveInSystem = true))
        assertTrue(LiveUpdateManager.shouldCancelBeforeRepost(isSameItem = false, isCurrentlyActiveInSystem = true))
        assertFalse(LiveUpdateManager.shouldCancelBeforeRepost(isSameItem = false, isCurrentlyActiveInSystem = false))

        val manager = LiveUpdateManager(context)
        manager.ensureNotificationChannel()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)

        val baseNow = 1_795_000_000_000L
        val start = baseNow + 10 * 60_000L
        val end = start + 90 * 60_000L
        val item = LiveActivityItem(
            sourceType = LiveActivitySourceType.COURSE,
            sourceId = 31L,
            dateKey = "2026-11-26",
            title = "编译原理",
            location = "计科楼204",
            startTimeMillis = start,
            endTimeMillis = end,
            reminderMinutesBefore = 15,
            isTest = false,
        )

        try {
            manager.syncLiveActivity(listOf(item), nowMillis = baseNow, forceAlert = true)
            val prepNotif = shadowNm.getNotification(LiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
            assertNotNull(prepNotif)
            assertEquals(start, prepNotif.`when`)
            assertEquals(R.drawable.ic_stat_course_prep, prepNotif.smallIcon.resId)
            assertEquals("推迟 10 分", prepNotif.actions?.firstOrNull()?.title?.toString())
            assertEquals("立即结束", prepNotif.actions?.getOrNull(1)?.title?.toString())

            // In-place transition across PREP -> ACTIVE must keep active notification, swap targetMillis & action
            manager.syncLiveActivity(listOf(item), nowMillis = start + 1_000L, forceAlert = false)
            val activeNotif = shadowNm.getNotification(LiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
            assertNotNull(activeNotif)
            assertEquals(end, activeNotif.`when`)
            assertEquals(R.drawable.ic_stat_course_live, activeNotif.smallIcon.resId)
            assertEquals(0, activeNotif.flags and Notification.FLAG_ONLY_ALERT_ONCE)
            assertEquals("切换免打扰", activeNotif.actions?.firstOrNull()?.title?.toString())
            assertEquals("立即结束", activeNotif.actions?.getOrNull(1)?.title?.toString())

            // Snooze target update also updates in-place with updated end timestamp
            val snoozedEnd = end + 10 * 60_000L
            manager.syncLiveActivity(
                listOf(item.copy(endTimeMillis = snoozedEnd)),
                nowMillis = start + 2_000L,
                forceAlert = false,
            )
            val snoozedNotif = shadowNm.getNotification(LiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
            assertEquals(snoozedEnd, snoozedNotif.`when`)
        } finally {
            manager.cancelLiveUpdate()
        }
    }

    @Test
    @Config(sdk = [35])
    fun `legacy ongoing notification on API 35 omits requestPromotedOngoing extra and sets prep snooze action`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as Application
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val manager = LiveUpdateManager(context)
        manager.ensureNotificationChannel()

        val start = 1_795_000_600_000L
        val end = start + 60 * 60_000L
        val courseItem = LiveActivityItem(
            sourceType = LiveActivitySourceType.COURSE,
            sourceId = 18L,
            dateKey = "2026-11-26",
            title = "计算机组成",
            startTimeMillis = start,
            endTimeMillis = end,
            reminderMinutesBefore = 15,
            isTest = false,
        )

        val prepNotif = manager.buildLiveActivityNotification(
            item = courseItem,
            nowMillis = start - 5 * 60_000L,
            silentUpdate = false,
        )
        assertFalse(prepNotif.extras.containsKey(NotificationCompat.EXTRA_REQUEST_PROMOTED_ONGOING))
        assertEquals("推迟 10 分", prepNotif.actions?.firstOrNull()?.title?.toString())

        val activeNotif = manager.buildLiveActivityNotification(
            item = courseItem,
            nowMillis = start + 5 * 60_000L,
            silentUpdate = true,
        )
        assertFalse(activeNotif.extras.containsKey(NotificationCompat.EXTRA_REQUEST_PROMOTED_ONGOING))
        assertEquals("切换免打扰", activeNotif.actions?.firstOrNull()?.title?.toString())
    }

    @Test
    fun `preferShortCapsuleText preference persists and controls shortCriticalText with 60s Chronometer handoff`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as ScheduleApp
        Shadows.shadowOf(app as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking {
            app.awaitInitialSync()
            val repo = app.container.preferencesRepository
            try {
                assertFalse(repo.settings.first().fluidCloudShortCapsuleText)
                repo.setFluidCloudShortCapsuleText(true)
                assertTrue(repo.settings.first().fluidCloudShortCapsuleText)
                repo.setFluidCloudShortCapsuleText(false)
                assertFalse(repo.settings.first().fluidCloudShortCapsuleText)
            } finally {
                repo.setFluidCloudShortCapsuleText(false)
            }
        }

        val manager = LiveUpdateManager(context)
        manager.ensureNotificationChannel()

        val start = 1_795_000_000_000L
        val end = start + 30 * 60_000L
        val courseItem = LiveActivityItem(
            sourceType = LiveActivitySourceType.COURSE,
            sourceId = 9L,
            dateKey = "2026-11-26",
            title = "高等数学",
            startTimeMillis = start,
            endTimeMillis = end,
            reminderMinutesBefore = 15,
            preferShortCapsuleText = true,
            isTest = false,
        )

        // With short mode enabled and >60s left -> shows compact course abbreviation + minutes
        val shortPrep = manager.buildLiveActivityNotification(
            item = courseItem,
            nowMillis = start - 12 * 60_000L,
            silentUpdate = false,
        )
        assertEquals("高数 12m", shortPrep.shortCriticalText)

        // Focus short mode shows compact label + minutes
        val focusItem = LiveActivityItem(
            sourceType = LiveActivitySourceType.FOCUS,
            sourceId = 0L,
            dateKey = "2026-11-26",
            title = "专注学习",
            startTimeMillis = start,
            endTimeMillis = start + 25 * 60_000L,
            reminderMinutesBefore = 0,
            preferShortCapsuleText = true,
        )
        val focusNotif = manager.buildLiveActivityNotification(
            item = focusItem,
            nowMillis = start + 5 * 60_000L,
            silentUpdate = false,
        )
        assertEquals("专注 20m", focusNotif.shortCriticalText)

        // Inside final <= 60s of real session -> yields to native Chronometer
        val lastMinutePrep = manager.buildLiveActivityNotification(
            item = courseItem,
            nowMillis = start - 45_000L,
            silentUpdate = true,
        )
        assertNull(lastMinutePrep.shortCriticalText)

        // Test drill keeps shortCriticalText visible even under 60s
        val testPreview = courseItem.copy(
            startTimeMillis = start,
            endTimeMillis = start + 60_000L,
            reminderMinutesBefore = 1,
            isTest = true,
        )
        val testShortNotif = manager.buildLiveActivityNotification(
            item = testPreview,
            nowMillis = start - 12_000L,
            silentUpdate = false,
        )
        assertEquals("高数 12s", testShortNotif.shortCriticalText)

        // Verify 2% fine progress bucket triggers silent repost on short <=45m / focus sessions
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)
        try {
            manager.syncLiveActivity(listOf(focusItem), nowMillis = start, forceAlert = true)
            manager.syncLiveActivity(listOf(focusItem), nowMillis = start + 45_000L, forceAlert = false)
            val progressed = shadowNm.getNotification(LiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
            assertNotNull(progressed)
            assertTrue((progressed.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0)
            assertEquals(30, progressed.extras.getInt(Notification.EXTRA_PROGRESS))
        } finally {
            manager.cancelLiveUpdate()
        }
    }

    @Test
    fun `ScheduleAlarmReceiver PHASE_END does not cancel ongoing concurrent Focus notification`() {
        val app = ApplicationProvider.getApplicationContext<ScheduleApp>()
        Shadows.shadowOf(app as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { app.awaitInitialSync() }

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)
        val manager = app.container.liveUpdateManager
        val now = System.currentTimeMillis()

        try {
            manager.postFocusLiveActivity(
                title = "论文写作",
                isBreak = false,
                startTimeMillis = now,
                endTimeMillis = now + 25 * 60_000L,
                accentColorArgb = Color.rgb(124, 58, 237),
                nowMillis = now,
            )
            assertEquals(LiveActivitySourceType.FOCUS, manager.activeLiveActivity.value?.sourceType)

            val endIntent = Intent(app, ScheduleAlarmReceiver::class.java).apply {
                action = ScheduleAlarmReceiver.ACTION_SCHEDULE_TRIGGER
                putExtra(ScheduleAlarmScheduler.EXTRA_ALARM_PHASE, ScheduleAlarmScheduler.PHASE_END)
                putExtra(ScheduleAlarmScheduler.EXTRA_TRIGGER_MILLIS, now - 2_000L)
            }
            ScheduleAlarmReceiver().onReceive(app, endIntent)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertEquals(LiveActivitySourceType.FOCUS, manager.activeLiveActivity.value?.sourceType)
            assertNotNull(shadowNm.getNotification(LiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID))
        } finally {
            manager.clearFocusLiveActivity()
        }
    }

    @Test
    fun `ScheduleAlarmScheduler restricts setAlarmClock to imminent 2h starts and cancels disabled course alarms`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = ApplicationProvider.getApplicationContext<ScheduleApp>()
        runBlocking { app.awaitInitialSync() }

        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val scheduler = ScheduleAlarmScheduler(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAm = Shadows.shadowOf(am)
        val now = 1_795_000_000_000L

        val soonCourse = LiveActivityItem(
            sourceType = LiveActivitySourceType.COURSE,
            sourceId = 501L,
            dateKey = "2026-11-26",
            title = "软件测试",
            startTimeMillis = now + 30 * 60_000L,
            endTimeMillis = now + 120 * 60_000L,
            reminderMinutesBefore = 10,
        )
        scheduler.scheduleAlarmsFor(soonCourse, nowMillis = now)

        val soonStartKey = soonCourse.alarmRequestKey() + ScheduleAlarmScheduler.PHASE_START
        val soonReminderKey = soonCourse.alarmRequestKey() + ScheduleAlarmScheduler.PHASE_REMINDER
        val soonEndKey = soonCourse.alarmRequestKey() + ScheduleAlarmScheduler.PHASE_END

        val soonStartAlarm = shadowAm.scheduledAlarms.firstOrNull {
            it.operation != null && Shadows.shadowOf(it.operation).requestCode == soonStartKey
        }
        val soonReminderAlarm = shadowAm.scheduledAlarms.firstOrNull {
            it.operation != null && Shadows.shadowOf(it.operation).requestCode == soonReminderKey
        }
        val soonEndAlarm = shadowAm.scheduledAlarms.firstOrNull {
            it.operation != null && Shadows.shadowOf(it.operation).requestCode == soonEndKey
        }

        assertNotNull(soonStartAlarm?.showIntent)
        assertNull(soonReminderAlarm?.showIntent)
        assertNull(soonEndAlarm?.showIntent)

        // Distant start (> 2 hours) uses setExactAndAllowWhileIdle instead of setAlarmClock
        val farCourse = soonCourse.copy(
            sourceId = 502L,
            startTimeMillis = now + 5 * 3_600_000L,
            endTimeMillis = now + 6 * 3_600_000L,
        )
        scheduler.scheduleAlarmsFor(farCourse, nowMillis = now)
        val farStartKey = farCourse.alarmRequestKey() + ScheduleAlarmScheduler.PHASE_START
        val farStartAlarm = shadowAm.scheduledAlarms.firstOrNull {
            it.operation != null && Shadows.shadowOf(it.operation).requestCode == farStartKey
        }
        assertNotNull(farStartAlarm)
        assertNull(farStartAlarm?.showIntent)

        // Turning off courseReminderEnabled clears existing course alarms on rescheduleAlarms = true
        val db = Room.inMemoryDatabaseBuilder(context, ScheduleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val ttId = db.timetableDao().insertTimetable(
                    TimetableEntity(
                        name = "测试课表",
                        semesterStartMondayMillis = now,
                        totalWeeks = 20,
                        isActive = true,
                    ),
                )
                val courseId = db.timetableDao().insertCourse(
                    CourseEntity(
                        timetableId = ttId,
                        name = "算法设计",
                        dayOfWeek = DateTimeUtils.isoDayOfWeek(now),
                        startSection = 1,
                        endSection = 2,
                    ),
                )
                val coordinator = LiveUpdateCoordinator(
                    scheduleDao = db.scheduleDao(),
                    timetableDao = db.timetableDao(),
                    preferencesRepository = app.container.preferencesRepository,
                    alarmScheduler = scheduler,
                    liveUpdateManager = LiveUpdateManager(context),
                )
                val dummyCourseItem = soonCourse.copy(sourceId = courseId)
                scheduler.scheduleAlarmsFor(dummyCourseItem, nowMillis = now)
                assertTrue(
                    shadowAm.scheduledAlarms.any {
                        it.operation != null && Shadows.shadowOf(it.operation).requestCode == dummyCourseItem.alarmRequestKey() + ScheduleAlarmScheduler.PHASE_START
                    },
                )
                app.container.preferencesRepository.setCourseReminderEnabled(false)
                coordinator.syncAll(nowMillis = now, forceAlert = false, rescheduleAlarms = true)
                assertFalse(
                    shadowAm.scheduledAlarms.any {
                        it.operation != null && Shadows.shadowOf(it.operation).requestCode == dummyCourseItem.alarmRequestKey() + ScheduleAlarmScheduler.PHASE_START
                    },
                )
            }
        } finally {
            runBlocking { app.container.preferencesRepository.setCourseReminderEnabled(true) }
            db.close()
        }
    }

    @Test
    fun `course snooze 10m keeps delayed startTimeMillis without snapping back after passing rawStart`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as ScheduleApp
        Shadows.shadowOf(app as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { app.awaitInitialSync() }

        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 23, 0, 0, 0) // Monday week 1
            set(Calendar.MILLISECOND, 0)
        }
        val dayMillis = cal.timeInMillis
        val dateKey = DateTimeUtils.formatDateKey(dayMillis)
        val rawStart = DateTimeUtils.combineDateAndTime(dayMillis, 8, 0)
        val rawEnd = DateTimeUtils.combineDateAndTime(dayMillis, 9, 40)

        val db = Room.inMemoryDatabaseBuilder(context, ScheduleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val manager = LiveUpdateManager(context).apply { ensureNotificationChannel() }
        try {
            runBlocking {
                app.container.preferencesRepository.setCourseReminderEnabled(true)
                app.container.preferencesRepository.setCourseReminderLeadMinutes(15)

                val ttId = db.timetableDao().insertTimetable(
                    TimetableEntity(
                        name = "主课表",
                        semesterStartMondayMillis = dayMillis,
                        totalWeeks = 20,
                        isActive = true,
                    ),
                )
                db.timetableDao().upsertSectionTimes(CourseColorPalette.defaultSectionTimes(ttId))
                val courseId = db.timetableDao().insertCourse(
                    CourseEntity(
                        timetableId = ttId,
                        name = "高等数学",
                        location = "教A-301",
                        dayOfWeek = DateTimeUtils.isoDayOfWeek(dayMillis),
                        startSection = 1,
                        endSection = 2,
                    ),
                )
                val coordinator = LiveUpdateCoordinator(
                    scheduleDao = db.scheduleDao(),
                    timetableDao = db.timetableDao(),
                    preferencesRepository = app.container.preferencesRepository,
                    alarmScheduler = ScheduleAlarmScheduler(context),
                    liveUpdateManager = manager,
                )

                coordinator.handleSnooze10MinAction(
                    sourceType = LiveActivitySourceType.COURSE,
                    sourceId = courseId,
                    dateKey = dateKey,
                )

                // Check at rawStart + 2m (past original 08:00 start, inside snoozed 08:00..08:10 prep)
                val afterRawStart = rawStart + 2 * 60_000L
                coordinator.syncAll(nowMillis = afterRawStart, forceAlert = false, rescheduleAlarms = false)
                val active = manager.activeLiveActivity.value
                assertNotNull(active)
                assertEquals(rawStart + 10 * 60_000L, active?.startTimeMillis)
                assertEquals(rawEnd + 10 * 60_000L, active?.endTimeMillis)
                assertFalse("Should still remain in prep phase during snoozed delay", active!!.isInProgress(afterRawStart))
            }
        } finally {
            manager.cancelLiveUpdate()
            db.close()
        }
    }

    @Test
    fun `concurrent coordinator syncAll calls serialize safely without duplicating repeating schedules`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as ScheduleApp
        Shadows.shadowOf(app as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { app.awaitInitialSync() }

        val db = Room.inMemoryDatabaseBuilder(context, ScheduleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val manager = LiveUpdateManager(context).apply { ensureNotificationChannel() }
        try {
            runBlocking {
                val start = 1_795_000_000_000L
                val end = start + 30 * 60_000L
                db.scheduleDao().insertSchedule(
                    ScheduleEntity(
                        title = "每日晨会",
                        startTimeMillis = start,
                        endTimeMillis = end,
                        repeatRule = RepeatRule.DAILY,
                        reminderMinutesBefore = 10,
                    ),
                )
                val coordinator = LiveUpdateCoordinator(
                    scheduleDao = db.scheduleDao(),
                    timetableDao = db.timetableDao(),
                    preferencesRepository = app.container.preferencesRepository,
                    alarmScheduler = ScheduleAlarmScheduler(context),
                    liveUpdateManager = manager,
                )

                (1..6).map {
                    async(Dispatchers.Default) {
                        coordinator.syncAll(nowMillis = end + 5_000L, forceAlert = false, rescheduleAlarms = false)
                    }
                }.awaitAll()

                val remaining = db.scheduleDao().getAllIncompleteSchedules()
                assertEquals(1, remaining.size)
                assertEquals(start + 86_400_000L, remaining.first().startTimeMillis)
            }
        } finally {
            manager.cancelLiveUpdate()
            db.close()
        }
    }

    @Test
    fun `subject badge bitmap reuses cache cleanly and recovers if recycled`() {
        val item = LiveActivityItem(
            sourceType = LiveActivitySourceType.COURSE,
            sourceId = 1L,
            dateKey = "2026-11-26",
            title = "离散数学",
            startTimeMillis = 1_795_000_000_000L,
            endTimeMillis = 1_795_003_600_000L,
            reminderMinutesBefore = 15,
        )
        val color1 = Color.rgb(66, 133, 244)
        val color2 = Color.rgb(234, 67, 53)

        val first = LiveUpdateManager.buildSubjectBadgeBitmap(item, color1)
        val second = LiveUpdateManager.buildSubjectBadgeBitmap(item, color1)
        val diffColor = LiveUpdateManager.buildSubjectBadgeBitmap(item, color2)
        val diffChar = LiveUpdateManager.buildSubjectBadgeBitmap(item.copy(title = "线性代数"), color1)

        assertSame(first, second)
        assertNotSame(first, diffColor)
        assertNotSame(first, diffChar)

        diffColor.recycle()
        val regenerated = LiveUpdateManager.buildSubjectBadgeBitmap(item, color2)
        assertFalse(regenerated.isRecycled)
        assertEquals(128, regenerated.width)
        assertEquals(128, regenerated.height)
    }

    @Test
    fun `StudyViewModel anchors countdown to wall clock and resets cleanly when Focus notification is ended externally`() {
        val app = ApplicationProvider.getApplicationContext<ScheduleApp>()
        Shadows.shadowOf(app as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { app.awaitInitialSync() }

        var fakeNow = 1_795_000_000_000L
        val vm = StudyViewModel(
            timetableRepository = app.container.timetableRepository,
            preferencesRepository = app.container.preferencesRepository,
            liveUpdateManager = app.container.liveUpdateManager,
            liveUpdateCoordinator = app.container.liveUpdateCoordinator,
            clockMillis = { fakeNow },
        )
        val store = ViewModelStore().apply { put("study", vm) }
        val uiCollector = CoroutineScope(Dispatchers.Main.immediate).launch {
            vm.uiState.collect {}
        }
        try {
            val initDeadline = System.currentTimeMillis() + 3_000L
            while (System.currentTimeMillis() < initDeadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(25L)
                if (vm.uiState.value.selectedPresetMinutes > 0 && app.container.liveUpdateManager.activeLiveActivity.value == null) {
                    break
                }
            }
            val presetSeconds = vm.uiState.value.selectedPresetMinutes * 60

            vm.toggleTimer()
            val startDeadline = System.currentTimeMillis() + 3_000L
            while (System.currentTimeMillis() < startDeadline && !vm.uiState.value.isTimerRunning) {
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(50L, java.util.concurrent.TimeUnit.MILLISECONDS)
                Thread.sleep(10L)
            }
            assertTrue(vm.uiState.value.isTimerRunning)
            assertEquals(LiveActivitySourceType.FOCUS, app.container.liveUpdateManager.activeLiveActivity.value?.sourceType)

            // Jump wall clock forward by 2 minutes (Doze wake simulation) and advance looper past 250ms delay
            fakeNow += 120_000L
            val deadline = System.currentTimeMillis() + 3_000L
            while (System.currentTimeMillis() < deadline && vm.uiState.value.remainingSeconds > presetSeconds - 120) {
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(300L, java.util.concurrent.TimeUnit.MILLISECONDS)
                Thread.sleep(10L)
            }
            assertEquals(presetSeconds - 120, vm.uiState.value.remainingSeconds)

            // Externally end Focus session from the notification action
            val focusSourceId = app.container.liveUpdateManager.activeLiveActivity.value?.sourceId ?: -9_001L
            runBlocking {
                app.container.liveUpdateCoordinator.handleCompleteAction(
                    sourceType = LiveActivitySourceType.FOCUS,
                    sourceId = focusSourceId,
                    dateKey = "",
                )
            }
            val resetDeadline = System.currentTimeMillis() + 3_000L
            while (System.currentTimeMillis() < resetDeadline && vm.uiState.value.isTimerRunning) {
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(100L, java.util.concurrent.TimeUnit.MILLISECONDS)
                Thread.sleep(15L)
            }
            assertFalse(vm.uiState.value.isTimerRunning)
            assertEquals(presetSeconds, vm.uiState.value.remainingSeconds)
            assertEquals("已在通知栏结束本次专注计时", vm.toastMessage.value)
        } finally {
            uiCollector.cancel()
            app.container.liveUpdateManager.clearFocusLiveActivity()
            store.clear()
        }
    }

    @Test
    fun `editing live course metadata and non-target bounds reposts notification silently in place and updates StateFlow`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as Application
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { (app as? ScheduleApp)?.awaitInitialSync() }

        val manager = LiveUpdateManager(context)
        manager.ensureNotificationChannel()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)

        // Pick a clean local wall-clock slot 10:00..12:00 (120m -> 5% bucket = 6m)
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 2, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        val end = start + 120 * 60_000L
        val prepNow = start - 5 * 60_000L

        val baseCourse = LiveActivityItem(
            sourceType = LiveActivitySourceType.COURSE,
            sourceId = 701L,
            dateKey = DateTimeUtils.formatDateKey(start),
            title = "计算机网络",
            location = "教A-301",
            teacher = "张老师",
            notes = "带教材",
            sectionLabel = "第1-2节",
            startTimeMillis = start,
            endTimeMillis = end,
            reminderMinutesBefore = 15,
            showLocation = true,
            showTeacher = true,
            showNotes = true,
        )

        try {
            manager.syncLiveActivity(listOf(baseCourse), nowMillis = prepNow, forceAlert = true)
            val initial = shadowNm.getNotification(LiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
            assertNotNull(initial)
            assertEquals("计算机网络 @教A-301", initial.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())

            // 1. Edit only classroom/location in prep -> must update notification in place silently + update StateFlow
            val locEdited = baseCourse.copy(location = "流-515实")
            manager.syncLiveActivity(listOf(locEdited), nowMillis = prepNow, forceAlert = false)
            val afterLoc = shadowNm.getNotification(LiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
            assertEquals("计算机网络 @流-515实", afterLoc.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
            assertTrue((afterLoc.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0)
            assertTrue(afterLoc.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().contains("地点 流-515实"))
            assertEquals("流-515实", manager.activeLiveActivity.value?.location)

            // 2. Edit teacher, notes, and sectionLabel -> must update notification in place
            val metaEdited = locEdited.copy(
                teacher = "李教授",
                notes = "带实验报告",
                sectionLabel = "第1-3节",
            )
            manager.syncLiveActivity(listOf(metaEdited), nowMillis = prepNow, forceAlert = false)
            val afterMeta = shadowNm.getNotification(LiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
            val metaSub = afterMeta.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
            val metaText = afterMeta.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            assertTrue((afterMeta.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0)
            assertTrue(metaSub.contains("第1-3节"))
            assertTrue(metaText.contains("教师 李教授"))
            assertTrue(metaText.contains("备注 带实验报告"))

            // 3. Extend endTimeMillis during prep (targetMillis == startTimeMillis unchanged!) -> must update end clock & timeout
            val extendedEnd = end + 45 * 60_000L
            val endEdited = metaEdited.copy(endTimeMillis = extendedEnd)
            manager.syncLiveActivity(listOf(endEdited), nowMillis = prepNow, forceAlert = false)
            val afterPrepEnd = shadowNm.getNotification(LiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
            val expectedRange = DateTimeUtils.formatTimeRange(start, extendedEnd)
            assertTrue(afterPrepEnd.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty().contains(expectedRange))
            assertEquals(extendedEnd, afterPrepEnd.extras.getLong(LiveUpdateManager.EXTRA_LIVE_END_TIME_MILLIS))
            assertEquals(extendedEnd, manager.activeLiveActivity.value?.endTimeMillis)

            // 4. Transition into active phase, then shift startTimeMillis by 1m inside the SAME 5% bucket -> must still update subText
            val activeNow = start + 15 * 60_000L
            manager.syncLiveActivity(listOf(endEdited), nowMillis = activeNow, forceAlert = false)
            val shiftedStart = start + 60_000L
            val startEdited = endEdited.copy(startTimeMillis = shiftedStart)
            manager.syncLiveActivity(listOf(startEdited), nowMillis = activeNow, forceAlert = false)
            val afterStartShift = shadowNm.getNotification(LiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
            val shiftedRange = DateTimeUtils.formatTimeRange(shiftedStart, extendedEnd)
            assertTrue(afterStartShift.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty().contains(shiftedRange))
            assertEquals(shiftedStart, manager.activeLiveActivity.value?.startTimeMillis)

            // 5. Changing reminderMinutesBefore toggles lead prep segment safely
            val leadEdited = startEdited.copy(reminderMinutesBefore = 0)
            manager.syncLiveActivity(listOf(leadEdited), nowMillis = activeNow, forceAlert = false)
            assertEquals(0, manager.activeLiveActivity.value?.reminderMinutesBefore)
            assertFalse(manager.activeLiveActivity.value!!.hasLeadPrepSegment())
        } finally {
            manager.cancelLiveUpdate()
        }
    }

    @Test
    fun `TimetableRepository edits and section time changes clear stale occurrence state while color change keeps it`() {
        val app = ApplicationProvider.getApplicationContext<ScheduleApp>()
        Shadows.shadowOf(app as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { app.awaitInitialSync() }

        val cal = Calendar.getInstance().apply {
            setTimeInMillis(System.currentTimeMillis())
        }
        val todayMidnight = DateTimeUtils.startOfDayMillis(cal.timeInMillis)
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        // Pick an active slot spanning `now` inside today [00:05 .. 23:55] safely regardless of time-of-day
        val slotStartTotalMins = (minuteOfDay - 5).coerceIn(0, 23 * 60 + 10)
        val slotEndTotalMins = (slotStartTotalMins + 45).coerceAtMost(23 * 60 + 55)
        val afternoonStartTotalMins = (slotEndTotalMins + 30).coerceAtMost(23 * 60 + 30)
        val afternoonEndTotalMins = (afternoonStartTotalMins + 20).coerceAtMost(23 * 60 + 58)

        val dateKey = DateTimeUtils.formatDateKey(todayMidnight)
        val isoDay = DateTimeUtils.isoDayOfWeek(todayMidnight)

        val db = Room.inMemoryDatabaseBuilder(app, ScheduleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val manager = LiveUpdateManager(app).apply { ensureNotificationChannel() }
        val scheduler = ScheduleAlarmScheduler(app)
        val coordinator = LiveUpdateCoordinator(
            scheduleDao = db.scheduleDao(),
            timetableDao = db.timetableDao(),
            preferencesRepository = app.container.preferencesRepository,
            alarmScheduler = scheduler,
            liveUpdateManager = manager,
        )
        val repo = TimetableRepository(
            timetableDao = db.timetableDao(),
            scheduleDao = db.scheduleDao(),
            alarmScheduler = scheduler,
            liveUpdateCoordinator = coordinator,
            database = db,
            preferencesRepository = app.container.preferencesRepository,
        )

        try {
            runBlocking {
                app.container.preferencesRepository.setCourseReminderEnabled(true)
                app.container.preferencesRepository.setCourseReminderLeadMinutes(15)
                app.container.preferencesRepository.setFluidCloudDisplayOptions(
                    showLocation = true,
                    showTeacher = true,
                    showNotes = false,
                )

                val semesterStart = DateTimeUtils.weekStartOfWeekMillis(todayMidnight, WeekStartDay.MONDAY)
                val ttId = db.timetableDao().insertTimetable(
                    TimetableEntity(
                        name = "测试课表",
                        semesterStartMondayMillis = semesterStart,
                        totalWeeks = 20,
                        isActive = true,
                    ),
                )
                val times = listOf(
                    SectionTimeEntity(ttId, 1, slotStartTotalMins / 60, slotStartTotalMins % 60, slotEndTotalMins / 60, slotEndTotalMins % 60),
                    SectionTimeEntity(ttId, 2, slotStartTotalMins / 60, slotStartTotalMins % 60, slotEndTotalMins / 60, slotEndTotalMins % 60),
                    SectionTimeEntity(ttId, 3, afternoonStartTotalMins / 60, afternoonStartTotalMins % 60, afternoonEndTotalMins / 60, afternoonEndTotalMins % 60),
                )
                db.timetableDao().replaceSectionTimes(ttId, times)

                val course1Id = repo.saveCourse(
                    CourseEntity(
                        timetableId = ttId,
                        name = "操作系统",
                        location = "教A-301",
                        dayOfWeek = isoDay,
                        startSection = 1,
                        endSection = 2,
                    ),
                )
                val course2Id = repo.saveCourse(
                    CourseEntity(
                        timetableId = ttId,
                        name = "软件工程",
                        location = "教B-201",
                        dayOfWeek = isoDay,
                        startSection = 3,
                        endSection = 3,
                    ),
                )
                val course1 = db.timetableDao().getCourseById(course1Id)!!
                val course2 = db.timetableDao().getCourseById(course2Id)!!

                assertEquals("操作系统", manager.activeLiveActivity.value?.title)

                // Dismiss course1 & complete course2 today
                coordinator.handleDismissAction(LiveActivitySourceType.COURSE, course1Id, dateKey)
                coordinator.handleCompleteAction(LiveActivitySourceType.COURSE, course2Id, dateKey)
                assertNull(manager.activeLiveActivity.value)

                // Pure color change keeps dismissed occurrence state intact
                repo.updateCourseColor(course1, emptyList(), colorIndex = 3, customColorHex = "#10B981")
                assertNull(manager.activeLiveActivity.value)
                assertTrue(db.timetableDao().getCourseState(course1Id, dateKey)?.dismissedLiveUpdate == true)

                // Editing course1 metadata/details clears its stale dismissed state and restores Fluid Cloud immediately
                repo.saveCourse(course1.copy(location = "新教楼402"))
                assertEquals("@新教楼402", manager.activeLiveActivity.value?.location)
                assertNull(db.timetableDao().getCourseState(course1Id, dateKey))

                // Snooze course1 by +10m, then edit section 1-2 bell time -> stale +10m must NOT stick onto new bell time
                coordinator.handleSnooze10MinAction(LiveActivitySourceType.COURSE, course1Id, dateKey)
                assertEquals(10, db.timetableDao().getCourseState(course1Id, dateKey)?.snoozeMinutes)

                val shiftedStartMins = (slotStartTotalMins - 2).coerceAtLeast(0)
                val shiftedEndMins = slotEndTotalMins
                val expectedRawStart = DateTimeUtils.combineDateAndTime(todayMidnight, shiftedStartMins / 60, shiftedStartMins % 60)
                repo.saveSectionTimes(
                    timetableId = ttId,
                    times = listOf(
                        SectionTimeEntity(ttId, 1, shiftedStartMins / 60, shiftedStartMins % 60, shiftedEndMins / 60, shiftedEndMins % 60),
                        SectionTimeEntity(ttId, 2, shiftedStartMins / 60, shiftedStartMins % 60, shiftedEndMins / 60, shiftedEndMins % 60),
                        SectionTimeEntity(ttId, 3, afternoonStartTotalMins / 60, afternoonStartTotalMins % 60, afternoonEndTotalMins / 60, afternoonEndTotalMins % 60),
                    ),
                )
                assertEquals(expectedRawStart, manager.activeLiveActivity.value?.startTimeMillis)
                assertNull(db.timetableDao().getCourseState(course1Id, dateKey))
                // Unchanged section 3 keeps completed state for course2
                assertTrue(db.timetableDao().getCourseState(course2Id, dateKey)?.isCompleted == true)

                // Moving a previously dismissed course to another day clears stale occurrence state
                coordinator.handleDismissAction(LiveActivitySourceType.COURSE, course1Id, dateKey)
                val otherDay = if (isoDay == 7) 1 else isoDay + 1
                repo.moveCourseToDay(db.timetableDao().getCourseById(course1Id)!!, otherDay)
                assertNull(db.timetableDao().getCourseState(course1Id, dateKey))
            }
        } finally {
            manager.cancelLiveUpdate()
            db.close()
        }
    }

    @Test
    fun `ScheduleGuardService ACTION_REFRESH_GUARD updates persistent notification when upcoming course is edited`() {
        val app = ApplicationProvider.getApplicationContext<ScheduleApp>()
        Shadows.shadowOf(app as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { app.awaitInitialSync() }

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)

        val cal = Calendar.getInstance()
        val now = cal.timeInMillis
        val todayMidnight = DateTimeUtils.startOfDayMillis(now)
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        // Schedule an upcoming course cleanly later today when clock allows, or currently active near end of day
        val targetStartMins = if (minuteOfDay <= 23 * 60 + 20) minuteOfDay + 20 else minuteOfDay - 5
        val targetEndMins = (targetStartMins + 30).coerceAtMost(23 * 60 + 58)
        val isoDay = DateTimeUtils.isoDayOfWeek(todayMidnight)
        val semesterStart = DateTimeUtils.weekStartOfWeekMillis(todayMidnight, WeekStartDay.MONDAY)

        val db = ScheduleDatabase.getInstance(app)
        var createdCourseId = 0L
        var createdTtId = 0L
        var previousActiveTimetable: TimetableEntity? = null
        var previousSectionTimes: List<SectionTimeEntity> = emptyList()

        val serviceController = Robolectric.buildService(ScheduleGuardService::class.java).create()
        try {
            runBlocking {
                app.container.preferencesRepository.setBackgroundGuardEnabled(true)
                app.container.preferencesRepository.setCourseReminderEnabled(true)

                val existingActive = db.timetableDao().getActiveTimetable()
                previousActiveTimetable = existingActive
                val ttId = existingActive?.id ?: db.timetableDao().insertTimetable(
                    TimetableEntity(
                        name = "守护测试课表",
                        semesterStartMondayMillis = semesterStart,
                        totalWeeks = 20,
                        isActive = true,
                    ),
                ).also { createdTtId = it }
                if (existingActive != null) {
                    previousSectionTimes = db.timetableDao().getSectionTimes(existingActive.id)
                    if (existingActive.semesterStartMondayMillis != semesterStart) {
                        db.timetableDao().updateTimetable(existingActive.copy(semesterStartMondayMillis = semesterStart))
                    }
                }
                db.timetableDao().replaceSectionTimes(
                    ttId,
                    listOf(
                        SectionTimeEntity(ttId, 1, targetStartMins / 60, targetStartMins % 60, targetEndMins / 60, targetEndMins % 60),
                    ),
                )
                createdCourseId = db.timetableDao().insertCourse(
                    CourseEntity(
                        timetableId = ttId,
                        name = "离散数学",
                        dayOfWeek = isoDay,
                        startSection = 1,
                        endSection = 1,
                    ),
                )
            }

            serviceController.get().onStartCommand(
                Intent(app, ScheduleGuardService::class.java).apply {
                    action = ScheduleGuardService.ACTION_REFRESH_GUARD
                },
                0,
                1,
            )

            val firstDeadline = System.currentTimeMillis() + 5_000L
            var hasInitial = false
            while (System.currentTimeMillis() < firstDeadline) {
                val guardText = shadowNm.getNotification(ScheduleGuardService.GUARD_NOTIFICATION_ID)
                    ?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                if (guardText.contains("离散数学")) {
                    hasInitial = true
                    break
                }
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(25L)
            }
            assertTrue("Guard notification should display 离散数学 after ACTION_REFRESH_GUARD", hasInitial)

            runBlocking {
                val current = db.timetableDao().getCourseById(createdCourseId)!!
                db.timetableDao().updateCourse(current.copy(name = "离散数学（实验班）"))
            }

            serviceController.get().onStartCommand(
                Intent(app, ScheduleGuardService::class.java).apply {
                    action = ScheduleGuardService.ACTION_REFRESH_GUARD
                },
                0,
                2,
            )

            val secondDeadline = System.currentTimeMillis() + 5_000L
            var updated = false
            while (System.currentTimeMillis() < secondDeadline) {
                val guardText = shadowNm.getNotification(ScheduleGuardService.GUARD_NOTIFICATION_ID)
                    ?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                if (guardText.contains("离散数学（实验班）")) {
                    updated = true
                    break
                }
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(25L)
            }
            assertTrue("Guard notification should immediately update to 离散数学（实验班）", updated)
        } finally {
            serviceController.destroy()
            runBlocking {
                if (createdCourseId != 0L) {
                    db.timetableDao().deleteCourseById(createdCourseId)
                }
                previousActiveTimetable?.let { prev ->
                    db.timetableDao().updateTimetable(prev)
                    if (previousSectionTimes.isNotEmpty()) {
                        db.timetableDao().replaceSectionTimes(prev.id, previousSectionTimes)
                    }
                }
                if (createdTtId != 0L) {
                    db.timetableDao().deleteTimetableById(createdTtId)
                }
                app.container.preferencesRepository.setBackgroundGuardEnabled(false)
                app.container.liveUpdateManager.cancelLiveUpdate()
            }
        }
    }
}

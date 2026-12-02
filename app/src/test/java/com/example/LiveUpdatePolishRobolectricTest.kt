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
import com.example.data.TimetableEntity
import com.example.notification.LiveActivityItem
import com.example.notification.LiveActivitySourceType
import com.example.notification.LiveUpdateCoordinator
import com.example.notification.LiveUpdateManager
import com.example.notification.ScheduleAlarmReceiver
import com.example.notification.ScheduleAlarmScheduler
import com.example.ui.study.StudyViewModel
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
}

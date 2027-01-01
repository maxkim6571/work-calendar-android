package com.taehyeon.workcalendar

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.time.ZoneId

/**
 * v1.2.8 인앱 자동 출근 알람 스케줄러.
 *
 *  - 시계 앱 알람 목록에는 쌓이지 않도록, 앱 안에 **다음 출근 알람 1건만** 예약합니다.
 *  - `AlarmManager.setAlarmClock(...)` 우선 사용(정확한 알람 · 도즈 모드 통과 · 상태바 알람 아이콘).
 *    정확한 알람 권한(SCHEDULE_EXACT_ALARM)이 없으면 `setAndAllowWhileIdle`로 안전하게 폴백하고,
 *    설정 화면 배너로 권한 허용을 안내합니다.
 *  - 근무 데이터·설정 변경, 기기 재부팅(BOOT_COMPLETED), 앱 시작, 알람 울림/끄기 때마다 재계산·재예약합니다.
 */
object CommuteAlarmScheduler {

    const val ACTION_FIRE = "com.taehyeon.workcalendar.action.COMMUTE_ALARM_FIRE"
    const val ACTION_TEST = "com.taehyeon.workcalendar.action.COMMUTE_ALARM_TEST"
    const val ACTION_SNOOZE = "com.taehyeon.workcalendar.action.COMMUTE_ALARM_SNOOZE"
    /** 알림의 「끄기」 액션 → 수신기가 알림 취소 · 재예약 · 울리는 화면 정지를 처리합니다. */
    const val ACTION_STOP_RINGING = "com.taehyeon.workcalendar.action.COMMUTE_ALARM_STOP_RINGING"
    /** v1.0.1 알림의 「5분 뒤」 액션 → 수신기가 울림을 멈추고 5분 뒤 스누즈를 예약합니다. (예약된 스누즈 ACTION_SNOOZE 와는 다른 action) */
    const val ACTION_SNOOZE_RINGING = "com.taehyeon.workcalendar.action.COMMUTE_ALARM_SNOOZE_RINGING"
    /** 울리는 중인 AlarmRingActivity 를 즉시 정지시키는 앱 내부 방송. */
    const val ACTION_RING_STOP = "com.taehyeon.workcalendar.action.COMMUTE_ALARM_RING_STOP"
    /** v1.3.8 별도 알람(반복 · 1회성) 울림 — 출근 알람과 다른 action · requestCode 로 따로 예약합니다. */
    const val ACTION_CUSTOM_FIRE = "com.taehyeon.workcalendar.action.CUSTOM_ALARM_FIRE"

    const val EXTRA_TEST = "extra_test"
    const val EXTRA_SNOOZE = "extra_snooze"
    const val EXTRA_TRIGGER_AT = "extra_trigger_at"
    const val EXTRA_SHIFT_LABEL = "extra_shift_label"
    const val EXTRA_CUSTOM = "extra_custom"
    const val EXTRA_CUSTOM_ID = "extra_custom_id"
    const val EXTRA_CUSTOM_SUMMARY = "extra_custom_summary"

    private const val REQ_REAL = 1001
    private const val REQ_TEST = 1002
    private const val REQ_SNOOZE = 1003
    private const val REQ_SHOW = 1004
    private const val REQ_CUSTOM_SNOOZE = 1005
    /** 별도 알람 1건마다 고유한 requestCode = REQ_CUSTOM_BASE + 알람 id (출근 알람 1001~1005 와 겹치지 않음). */
    private const val REQ_CUSTOM_BASE = 5000

    const val TEST_DELAY_MS = 5_000L
    const val SNOOZE_DELAY_MS = 5 * 60_000L

    private fun receiverPendingIntent(
        context: Context,
        action: String,
        requestCode: Int,
        triggerAt: Long = 0L,
        label: String = ""
    ): PendingIntent {
        val intent = Intent(context, CommuteAlarmReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_TRIGGER_AT, triggerAt)
            putExtra(EXTRA_SHIFT_LABEL, label)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * 출근 알람 · 별도 알람을 모두 다시 예약합니다 (앱 시작 · 근무 데이터 변경 · 재부팅 · 앱 업데이트 때 사용).
     * 두 예약은 action · requestCode 가 서로 달라 같은 시각이어도 둘 다 울립니다.
     */
    fun rescheduleAll(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val app = context.applicationContext
        reschedule(app, nowMillis)
        rescheduleCustom(app, nowMillis)
    }

    private fun customPendingIntent(
        app: Context,
        action: String,
        requestCode: Int,
        triggerAt: Long = 0L,
        label: String = "",
        customId: Int = 0,
        summary: String = "",
        isSnooze: Boolean = false
    ): PendingIntent {
        val intent = Intent(app, CommuteAlarmReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_TRIGGER_AT, triggerAt)
            putExtra(EXTRA_SHIFT_LABEL, label)
            putExtra(EXTRA_CUSTOM, true)
            putExtra(EXTRA_CUSTOM_ID, customId)
            putExtra(EXTRA_CUSTOM_SUMMARY, summary)
            if (isSnooze) putExtra(EXTRA_SNOOZE, true)
        }
        return PendingIntent.getBroadcast(
            app,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun scheduleAlarmAt(app: Context, at: Long, pi: PendingIntent, exact: Boolean): Boolean {
        val am = app.getSystemService(AlarmManager::class.java) ?: return false
        return try {
            if (exact) {
                try {
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showAppPendingIntent(app)), pi)
                } catch (e: SecurityException) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                }
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * v1.3.8 별도 알람 재예약.
     *  - 켜져 있고 다음 울림이 있는 알람마다 고유 requestCode 로 1건씩 예약합니다(같은 시각 여러 건 · 출근 알람과 같은 시각도 각각 울림).
     *  - 출근 알람 전체 ON/OFF · 근무표(OFF · 연차 · 병가) · 건너뛰기와 무관합니다.
     *  - 시각이 지난 1회성 알람은 자동으로 꺼 둔 상태(enabled = false)로 정리합니다.
     */
    fun rescheduleCustom(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val app = context.applicationContext
        val prefs = UserPrefs.get(app)
        val am = app.getSystemService(AlarmManager::class.java)
        // 이전에 예약해 둔 별도 알람 전부 취소 (삭제 · 수정 · 끔 반영)
        for (id in prefs.customAlarmScheduledIds) {
            try {
                am?.cancel(customPendingIntent(app, ACTION_CUSTOM_FIRE, REQ_CUSTOM_BASE + id))
            } catch (_: Exception) {
            }
        }
        val stored = prefs.customAlarms
        val cleaned = CustomAlarmLogic.disableExpiredOneshot(stored, nowMillis, ZoneId.systemDefault())
        if (cleaned != stored) prefs.customAlarms = cleaned
        val active = CustomAlarmLogic.upcoming(cleaned, nowMillis, ZoneId.systemDefault())
        val scheduled = LinkedHashSet<Int>()
        val exact = canScheduleExact(app)
        for (item in active) {
            val a = item.alarm
            val pi = customPendingIntent(
                app,
                ACTION_CUSTOM_FIRE,
                REQ_CUSTOM_BASE + a.id,
                item.triggerAtMillis,
                CustomAlarmLogic.displayLabel(a),
                a.id,
                CustomAlarmLogic.scheduleSummary(a)
            )
            if (scheduleAlarmAt(app, item.triggerAtMillis, pi, exact)) scheduled.add(a.id)
        }
        prefs.customAlarmScheduledIds = scheduled
    }

    /**
     * 별도 알람 1건이 울렸을 때: 1회성이면 자동으로 끄고, 반복이면 그 알람의 다음 회차만 다시 예약합니다.
     * 다른 별도 알람(같은 시각에 대기 중인 것 포함)은 건드리지 않습니다.
     */
    fun onCustomAlarmFired(context: Context, customId: Int, triggerAtMillis: Long) {
        if (customId <= 0) return
        val app = context.applicationContext
        val prefs = UserPrefs.get(app)
        val am = app.getSystemService(AlarmManager::class.java)
        val updated = CustomAlarmLogic.markFired(prefs.customAlarms, customId)
        prefs.customAlarms = updated
        val scheduled = prefs.customAlarmScheduledIds.toMutableSet()
        scheduled.remove(customId)
        try {
            am?.cancel(customPendingIntent(app, ACTION_CUSTOM_FIRE, REQ_CUSTOM_BASE + customId))
        } catch (_: Exception) {
        }
        val alarm = updated.firstOrNull { it.id == customId }
        if (alarm != null && alarm.enabled) {
            val anchor = maxOf(System.currentTimeMillis(), triggerAtMillis + 1000L)
            val next = CustomAlarmLogic.nextTriggerMillis(alarm, anchor, ZoneId.systemDefault())
            if (next != null) {
                val pi = customPendingIntent(
                    app,
                    ACTION_CUSTOM_FIRE,
                    REQ_CUSTOM_BASE + customId,
                    next,
                    CustomAlarmLogic.displayLabel(alarm),
                    customId,
                    CustomAlarmLogic.scheduleSummary(alarm)
                )
                if (scheduleAlarmAt(app, next, pi, canScheduleExact(app))) scheduled.add(customId)
            }
        }
        prefs.customAlarmScheduledIds = scheduled
    }

    /** 화면 표시용: 지금 설정 기준 가장 가까운 별도 알람 1건 (상태를 바꾸지 않음). */
    fun computeNextCustom(context: Context): CustomAlarmNext? {
        val app = context.applicationContext
        return CustomAlarmLogic.nextAlarm(
            UserPrefs.get(app).customAlarms,
            System.currentTimeMillis(),
            ZoneId.systemDefault()
        )
    }

    /**
     * 다음 출근 알람 1건을 계산해 다시 예약합니다.
     * [nowMillis]보다 뒤의 알람만 대상으로 합니다(알람이 막 울린 직후에는 그 알람을 건너뛰도록 +1초 후 기준).
     */
    fun reschedule(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val app = context.applicationContext
        val prefs = UserPrefs.get(app)
        val settings = prefs.commuteAlarmSettings()
        val am = app.getSystemService(AlarmManager::class.java)
        val realPi = receiverPendingIntent(app, ACTION_FIRE, REQ_REAL)
        try {
            am?.cancel(realPi)
        } catch (_: Exception) {
        }
        if (!settings.enabled) {
            prefs.saveCommuteNextAlarm(null, true)
            return
        }
        val days = WorkDataRepository.getInstance(app).daysSnapshot()
        val next = CommuteAlarmLogic.nextAlarmTrigger(days, settings, nowMillis, ZoneId.systemDefault())
        if (next == null) {
            prefs.saveCommuteNextAlarm(null, true)
            return
        }
        val exact = canScheduleExact(app)
        val pi = receiverPendingIntent(app, ACTION_FIRE, REQ_REAL, next.triggerAtMillis, next.label)
        var exactScheduled = exact
        if (am != null) {
            if (exact) {
                try {
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(next.triggerAtMillis, showAppPendingIntent(app)), pi)
                } catch (e: SecurityException) {
                    // 권한이 도중에 사라진 경우 → 부정확 알람으로라도 울리게 폴백
                    exactScheduled = false
                    try {
                        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.triggerAtMillis, pi)
                    } catch (_: Exception) {
                    }
                }
            } else {
                try {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.triggerAtMillis, pi)
                } catch (_: Exception) {
                }
            }
        }
        prefs.saveCommuteNextAlarm(next, exactScheduled)
    }

    /** 5초 뒤 테스트 알람 1건 예약 (실제 출근 알람 예약은 건드리지 않음). */
    fun scheduleTest(context: Context, delayMs: Long = TEST_DELAY_MS): Boolean {
        val app = context.applicationContext
        val at = System.currentTimeMillis() + delayMs
        val pi = receiverPendingIntent(app, ACTION_TEST, REQ_TEST, at, "테스트 알람")
        return scheduleOneShot(app, at, pi)
    }

    /** 5분 뒤 다시 울림 예약 (실제 출근 알람 예약은 건드리지 않음). 별도 알람이면 custom = true · 라벨을 그대로 넘깁니다. */
    fun scheduleSnooze(
        context: Context,
        delayMs: Long = SNOOZE_DELAY_MS,
        label: String = "5분 뒤 다시 울림",
        custom: Boolean = false,
        summary: String = ""
    ): Boolean {
        val app = context.applicationContext
        val at = System.currentTimeMillis() + delayMs
        val pi = if (custom) {
            customPendingIntent(app, ACTION_SNOOZE, REQ_CUSTOM_SNOOZE, at, label, 0, summary, isSnooze = true)
        } else {
            receiverPendingIntent(app, ACTION_SNOOZE, REQ_SNOOZE, at, label)
        }
        return scheduleOneShot(app, at, pi)
    }

    /** 모든 출근 알람 끄기: 마스터 OFF 저장 + 예약 취소 + 울리는 중인 알람 · 알림 즉시 정지. */
    fun turnAllOff(context: Context) {
        val app = context.applicationContext
        val prefs = UserPrefs.get(app)
        val cur = prefs.commuteAlarmSettings()
        prefs.saveCommuteAlarmSettings(cur.copy(enabled = false, skipThroughMillis = 0L))
        reschedule(app)
        stopRingingNow(app)
    }

    private fun scheduleOneShot(app: Context, at: Long, pi: PendingIntent): Boolean {
        val am = app.getSystemService(AlarmManager::class.java) ?: return false
        return try {
            if (canScheduleExact(app)) {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showAppPendingIntent(app)), pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
            true
        } catch (e: SecurityException) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                true
            } catch (_: Exception) {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun showAppPendingIntent(app: Context): PendingIntent {
        val show = Intent(app, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            app,
            REQ_SHOW,
            show,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * 지금 울리고 있는 알람을 즉시 멈춥니다(소리 · 진동 · 알림 취소).
     *  - v1.0.1: 포그라운드 알람 서비스([AlarmRingService])도 함께 종료해 소리 · 진동 · WakeLock 을 정리합니다.
     *  - AlarmRingActivity 가 떠 있으면 ACTION_RING_STOP 방송으로 화면을 닫습니다.
     */
    fun stopRingingNow(context: Context) {
        val app = context.applicationContext
        CommuteAlarmNotifier.cancel(app)
        try {
            AlarmRingService.stop(app)
        } catch (_: Exception) {
        }
        try {
            app.sendBroadcast(Intent(ACTION_RING_STOP).setPackage(app.packageName))
        } catch (_: Exception) {
        }
    }

    /** 지금 설정 기준으로 계산한 다음 출근 알람 1건 (화면 표시용 · 저장소 상태를 바꾸지 않음). */
    fun computeNext(context: Context): NextCommuteAlarm? {
        val app = context.applicationContext
        val settings = UserPrefs.get(app).commuteAlarmSettings()
        if (!settings.enabled) return null
        val days = WorkDataRepository.getInstance(app).daysSnapshot()
        return CommuteAlarmLogic.nextAlarmTrigger(days, settings, System.currentTimeMillis(), ZoneId.systemDefault())
    }

    // ── 권한 · 시스템 설정 안내 ──

    /** 정확한 알람 권한(SCHEDULE_EXACT_ALARM). Android 12(API 31)+ 에서 확인합니다. */
    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return try {
            am.canScheduleExactAlarms()
        } catch (e: Exception) {
            false
        }
    }

    /** 알림 권한(POST_NOTIFICATIONS + 시스템 알림 사용 여부). */
    fun canPostNotifications(context: Context): Boolean {
        val granted = if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        if (!granted) return false
        val nm = context.getSystemService(NotificationManager::class.java) ?: return true
        return try {
            nm.areNotificationsEnabled()
        } catch (e: Exception) {
            true
        }
    }

    /** 전체 화면 알림 허용(Android 14/API 34+). */
    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        val nm = context.getSystemService(NotificationManager::class.java) ?: return true
        return try {
            nm.canUseFullScreenIntent()
        } catch (e: Exception) {
            true
        }
    }

    /** 배터리 최적화(절전) 예외 여부. */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java) ?: return true
        return try {
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } catch (e: Exception) {
            true
        }
    }

    fun exactAlarmSettingsIntent(context: Context): Intent {
        val pkg = Uri.parse("package:${context.packageName}")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        }
    }

    fun notificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun fullScreenIntentSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < 34) return null
        return try {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
        } catch (e: Exception) {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }
    }

    fun batteryOptimizationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
}

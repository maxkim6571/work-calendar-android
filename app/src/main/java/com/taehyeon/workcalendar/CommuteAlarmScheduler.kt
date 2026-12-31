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
    /** 울리는 중인 AlarmRingActivity 를 즉시 정지시키는 앱 내부 방송. */
    const val ACTION_RING_STOP = "com.taehyeon.workcalendar.action.COMMUTE_ALARM_RING_STOP"

    const val EXTRA_TEST = "extra_test"
    const val EXTRA_SNOOZE = "extra_snooze"
    const val EXTRA_TRIGGER_AT = "extra_trigger_at"
    const val EXTRA_SHIFT_LABEL = "extra_shift_label"

    private const val REQ_REAL = 1001
    private const val REQ_TEST = 1002
    private const val REQ_SNOOZE = 1003
    private const val REQ_SHOW = 1004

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

    /** 5분 뒤 다시 울림 예약 (실제 출근 알람 예약은 건드리지 않음). */
    fun scheduleSnooze(context: Context, delayMs: Long = SNOOZE_DELAY_MS): Boolean {
        val app = context.applicationContext
        val at = System.currentTimeMillis() + delayMs
        val pi = receiverPendingIntent(app, ACTION_SNOOZE, REQ_SNOOZE, at, "5분 뒤 다시 울림")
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
     * AlarmRingActivity 가 떠 있으면 ACTION_RING_STOP 방송으로 소리를 끄고 화면을 닫습니다.
     */
    fun stopRingingNow(context: Context) {
        val app = context.applicationContext
        CommuteAlarmNotifier.cancel(app)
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

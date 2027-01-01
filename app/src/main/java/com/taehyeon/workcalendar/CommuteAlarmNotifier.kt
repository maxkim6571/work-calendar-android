package com.taehyeon.workcalendar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * 출근 알람 · 별도 알람 알림 · 잠금화면 전체 화면 인텐트.
 *
 *  - 알림 채널은 IMPORTANCE_HIGH + 알림 자체 소리 없음(소리는 [AlarmRingService] 또는 폴백 시 [AlarmRingActivity] 가
 *    `USAGE_ALARM` 으로 직접 재생).
 *  - 잠금화면 · 화면 꺼짐 상태에서도 알람 화면이 바로 뜨도록 fullScreenIntent 를 붙입니다.
 *  - v1.0.1: 상단 알림에서도 바로 「끄기」 · 「5분 뒤」를 누를 수 있도록 두 액션을 붙입니다.
 */
object CommuteAlarmNotifier {

    const val CHANNEL_ID = "commute_alarm_channel"
    const val NOTIFICATION_ID = 8801
    private const val REQ_FULLSCREEN = 8802
    private const val REQ_STOP = 8803
    private const val REQ_SNOOZE = 8804

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        // 이미 있는 채널도 이름 · 설명을 최신 문구로 맞춥니다(사용자가 바꾼 소리 · 알림 설정은 그대로 유지).
        val channel = NotificationChannel(
            CHANNEL_ID,
            "알람 (출근 · 별도)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "근무표 출근 알람과 별도 알람(반복 · 1회성)"
            setSound(null, null) // 소리는 알람 서비스 · 울림 화면에서 직접 재생
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    /** 알람 알림을 만듭니다. 포그라운드 서비스의 startForeground · 폴백 알림 표시에 함께 씁니다. */
    fun build(
        context: Context,
        ringIntent: Intent,
        isTest: Boolean,
        isSnooze: Boolean,
        label: String,
        isCustom: Boolean = false,
        customSummary: String = ""
    ): Notification {
        val app = context.applicationContext
        ensureChannel(app)
        val title = when {
            isTest -> "🔔 테스트 출근 알람"
            isCustom && isSnooze -> "⏰ 별도 알람 · 5분 뒤 다시 울림"
            isCustom -> "⏰ 별도 알람"
            isSnooze -> "⏰ 출근 알람 · 5분 뒤 다시 울림"
            else -> "⏰ 출근 알람"
        }
        val text = label.ifBlank { if (isCustom) CustomAlarmLogic.DEFAULT_LABEL else "출근 준비 시간이에요" }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getActivity(app, REQ_FULLSCREEN, ringIntent, flags)
        // 알림 상단의 「끄기」 액션: 소리 · 진동 즉시 정지 + 다음 알람 재예약
        val stopIntent = Intent(app, CommuteAlarmReceiver::class.java).apply {
            action = CommuteAlarmScheduler.ACTION_STOP_RINGING
        }
        val stopPi = PendingIntent.getBroadcast(app, REQ_STOP, stopIntent, flags)
        // v1.0.1 알림 상단의 「5분 뒤」 액션: 소리 · 진동 즉시 정지 + 5분 뒤 다시 울림 예약
        val snoozeIntent = Intent(app, CommuteAlarmReceiver::class.java).apply {
            action = CommuteAlarmScheduler.ACTION_SNOOZE_RINGING
            putExtra(CommuteAlarmScheduler.EXTRA_SHIFT_LABEL, label)
            putExtra(CommuteAlarmScheduler.EXTRA_CUSTOM, isCustom)
            putExtra(CommuteAlarmScheduler.EXTRA_CUSTOM_SUMMARY, customSummary)
        }
        val snoozePi = PendingIntent.getBroadcast(app, REQ_SNOOZE, snoozeIntent, flags)
        return NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .addAction(0, "끄기", stopPi)
            .addAction(0, "5분 뒤", snoozePi)
            .setOngoing(true)
            .setAutoCancel(false)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .build()
    }

    /**
     * 일반 알림으로 표시합니다. (v1.0.1 포그라운드 서비스 시작이 실패한 폴백 경로에서만 사용)
     */
    fun show(
        context: Context,
        ringIntent: Intent,
        isTest: Boolean,
        isSnooze: Boolean,
        label: String,
        isCustom: Boolean = false,
        customSummary: String = ""
    ) {
        val app = context.applicationContext
        val notification = build(app, ringIntent, isTest, isSnooze, label, isCustom, customSummary)
        try {
            val nm = app.getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // 알림 권한이 없으면 알림은 건너뛰고 AlarmRingActivity 직접 실행에 맡깁니다.
        } catch (_: Exception) {
        }
    }

    fun cancel(context: Context) {
        try {
            val nm = context.applicationContext.getSystemService(NotificationManager::class.java) ?: return
            nm.cancel(NOTIFICATION_ID)
        } catch (_: Exception) {
        }
    }
}

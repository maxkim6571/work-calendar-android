package com.taehyeon.workcalendar

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat

/**
 * v1.0.1 포그라운드 알람 울림 서비스.
 *
 *  - 화면이 켜져 있을 때(홈 화면 · 다른 앱 사용 중)에도 Android 10~15 의 백그라운드 활동 시작 제한과
 *    상관없이 알람 소리(USAGE_ALARM) · 진동을 즉시 재생합니다.
 *  - 알림(전체 화면 인텐트 + 「끄기」 · 「5분 뒤」 액션)을 포그라운드 알림으로 표시합니다.
 *  - [AlarmRingSession] 으로 울림 화면([AlarmRingActivity])과 중복 재생하지 않습니다.
 *  - 끄기 · 스누즈 · 모든 출근 알람 끄기 · 안전 자동 종료(15분) 시 소리 · 진동 · WakeLock 을 해제하고
 *    `stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()` 로 정리합니다.
 */
class AlarmRingService : Service() {

    companion object {
        const val ACTION_START = "com.taehyeon.workcalendar.action.ALARM_RING_SERVICE_START"

        /** 안전 자동 종료 시간 (사용자가 끄지 않아도 배터리 · 소음이 무한히 이어지지 않도록). */
        const val MAX_RING_DURATION_MS = 15 * 60_000L

        /** 울림 화면이 폴백 안내를 그대로 보여 줄 수 있도록 마지막 재생 결과를 보관합니다. */
        @Volatile
        var lastOutcome: CommuteAlarmSoundPolicy.Outcome<Unit>? = null
            private set

        /** 알람 울림 화면 Intent 의 extras 를 그대로 서비스 시작 Intent 로 옮깁니다. */
        fun startIntent(context: Context, ringIntent: Intent): Intent =
            Intent(context, AlarmRingService::class.java).apply {
                action = ACTION_START
                putExtras(ringIntent)
            }

        /** 서비스 종료 요청. onDestroy 에서 소리 · 진동 · WakeLock · 포그라운드 알림을 정리합니다. */
        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, AlarmRingService::class.java))
            } catch (_: Exception) {
            }
        }

        fun isRinging(): Boolean = AlarmRingSession.isServiceRinging()
    }

    private var player: CommuteAlarmSoundPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private val autoStopRunnable = Runnable { stopRingingFromTimeout() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action != ACTION_START) {
            stopSelfSafely()
            return START_NOT_STICKY
        }
        val isTest = intent.getBooleanExtra(AlarmRingActivity.EXTRA_TEST, false)
        val isSnooze = intent.getBooleanExtra(AlarmRingActivity.EXTRA_SNOOZE, false)
        val label = intent.getStringExtra(AlarmRingActivity.EXTRA_SHIFT_LABEL).orEmpty()
        val isCustom = intent.getBooleanExtra(AlarmRingActivity.EXTRA_CUSTOM, false)
        val summary = intent.getStringExtra(AlarmRingActivity.EXTRA_CUSTOM_SUMMARY).orEmpty()

        val ringIntent = Intent(this, AlarmRingActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            putExtra(AlarmRingActivity.EXTRA_TEST, isTest)
            putExtra(AlarmRingActivity.EXTRA_SNOOZE, isSnooze)
            putExtra(AlarmRingActivity.EXTRA_SHIFT_LABEL, label)
            putExtra(AlarmRingActivity.EXTRA_CUSTOM, isCustom)
            putExtra(AlarmRingActivity.EXTRA_CUSTOM_SUMMARY, summary)
        }

        val notification = try {
            CommuteAlarmNotifier.build(this, ringIntent, isTest, isSnooze, label, isCustom, summary)
        } catch (_: Exception) {
            null
        }

        var foregroundShown = false
        if (notification != null) {
            foregroundShown = try {
                val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(this, CommuteAlarmNotifier.NOTIFICATION_ID, notification, type)
                true
            } catch (_: Exception) {
                // Android 12+ 백그라운드 FGS 제한 · 권한 문제 등 → 예전 방식(알림 + 활동)으로 폴백합니다.
                false
            }
        }

        if (!foregroundShown) {
            val wasStarting = AlarmRingSession.serviceFailedToStart()
            if (wasStarting) {
                // 서비스가 소리를 맡지 못했으므로 알림 · 울림 화면(직접 재생)으로 넘깁니다.
                try {
                    CommuteAlarmNotifier.show(this, ringIntent, isTest, isSnooze, label, isCustom, summary)
                } catch (_: Exception) {
                }
                try {
                    startActivity(ringIntent)
                } catch (_: Exception) {
                }
            }
            stopSelfSafely()
            return START_NOT_STICKY
        }

        val shouldStartSound = AlarmRingSession.serviceStartForeground()
        if (shouldStartSound) {
            acquireWakeLock()
            val settings = UserPrefs.get(this).commuteAlarmSettings()
            val soundPlayer = CommuteAlarmSoundPlayer(this)
            lastOutcome = try {
                soundPlayer.start(settings, vibrate = settings.vibrate)
            } catch (_: Exception) {
                null
            }
            player = soundPlayer
            handler.removeCallbacks(autoStopRunnable)
            handler.postDelayed(autoStopRunnable, MAX_RING_DURATION_MS)
        }
        // 이미 소리를 재생 중이면(같은 시각에 알람이 여러 개 울린 경우) 중복 재생하지 않고
        // 최신 라벨 · 요약으로 포그라운드 알림만 갱신합니다.
        return START_NOT_STICKY
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        try {
            val pm = getSystemService(PowerManager::class.java) ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "workcalendar:AlarmRingService").apply {
                setReferenceCounted(false)
                acquire(MAX_RING_DURATION_MS + 5_000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun stopRingingFromTimeout() {
        try {
            CommuteAlarmNotifier.cancel(this)
        } catch (_: Exception) {
        }
        stopSelfSafely()
    }

    private fun stopSelfSafely() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        try {
            stopSelf()
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoStopRunnable)
        val p = player
        player = null
        try {
            p?.stop()
        } catch (_: Exception) {
        }
        val wl = wakeLock
        wakeLock = null
        try {
            if (wl != null && wl.isHeld) wl.release()
        } catch (_: Exception) {
        }
        lastOutcome = null
        AlarmRingSession.serviceStopped()
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}

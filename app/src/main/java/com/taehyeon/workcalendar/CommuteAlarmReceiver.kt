package com.taehyeon.workcalendar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/**
 * 출근 알람 수신기 · 별도 알람(반복 · 1회성) 수신 겸용.
 *
 *  - 실제 출근 알람이 울리면: 즉시 그다음 출근 알람 1건을 다시 예약하고(앱 화면을 끄지 않아도 이어짐),
 *    v1.0.1부터는 포그라운드 알람 서비스([AlarmRingService])를 바로 시작해 화면이 켜져 있어도
 *    알람 소리 · 진동이 즉시 울리게 합니다. 이어서 울림 화면([AlarmRingActivity])을 띄워 봅니다.
 *    (서비스 시작이 막히는 기기에서는 예전처럼 알림 + 울림 화면이 직접 소리를 재생하는 폴백)
 *  - 테스트 알람 · 5분 뒤 다시 울림은 실제 출근 알람 예약을 건드리지 않습니다.
 *  - 별도 알람(ACTION_CUSTOM_FIRE)이 울리면: 1회성은 자동으로 끄고 반복은 그 알람의 다음 회차만 다시 예약한 뒤,
 *    출근 알람과 같은 서비스 · 알림 · 소리로 라벨과 함께 띄웁니다. 출근 알람 예약은 건드리지 않습니다.
 *  - 상단 알림 액션: 「끄기」(ACTION_STOP_RINGING) · v1.0.1 「5분 뒤」(ACTION_SNOOZE_RINGING).
 */
class CommuteAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: CommuteAlarmScheduler.ACTION_FIRE
        when (AlarmRingActionLogic.routeFor(action)) {
            AlarmRingActionLogic.ReceiverRoute.STOP_RINGING -> {
                // 알림의 「끄기」 액션: 알림 취소 + 울리는 서비스 · 화면 정지 + 다음 알람 재예약
                try {
                    CommuteAlarmScheduler.stopRingingNow(context)
                } catch (_: Exception) {
                }
                try {
                    CommuteAlarmScheduler.reschedule(context)
                } catch (_: Exception) {
                }
                return
            }
            AlarmRingActionLogic.ReceiverRoute.SNOOZE_FROM_NOTIFICATION -> {
                // v1.0.1 알림의 「5분 뒤」 액션: 알림 취소 + 울림 정지 + 5분 뒤 다시 울림 예약
                val label = intent.getStringExtra(CommuteAlarmScheduler.EXTRA_SHIFT_LABEL).orEmpty()
                val custom = intent.getBooleanExtra(CommuteAlarmScheduler.EXTRA_CUSTOM, false)
                val summary = intent.getStringExtra(CommuteAlarmScheduler.EXTRA_CUSTOM_SUMMARY).orEmpty()
                try {
                    CommuteAlarmScheduler.stopRingingNow(context)
                } catch (_: Exception) {
                }
                try {
                    CommuteAlarmScheduler.scheduleSnooze(
                        context,
                        label = AlarmRingActionLogic.snoozeLabel(label, custom),
                        custom = custom,
                        summary = summary
                    )
                } catch (_: Exception) {
                }
                return
            }
            AlarmRingActionLogic.ReceiverRoute.FIRE -> Unit
        }

        val isCustom = action == CommuteAlarmScheduler.ACTION_CUSTOM_FIRE ||
            intent.getBooleanExtra(CommuteAlarmScheduler.EXTRA_CUSTOM, false)
        val isTest = action == CommuteAlarmScheduler.ACTION_TEST || intent.getBooleanExtra(CommuteAlarmScheduler.EXTRA_TEST, false)
        val isSnooze = action == CommuteAlarmScheduler.ACTION_SNOOZE || intent.getBooleanExtra(CommuteAlarmScheduler.EXTRA_SNOOZE, false)
        val triggerAt = intent.getLongExtra(CommuteAlarmScheduler.EXTRA_TRIGGER_AT, 0L)
        val label = intent.getStringExtra(CommuteAlarmScheduler.EXTRA_SHIFT_LABEL).orEmpty()
        val customId = intent.getIntExtra(CommuteAlarmScheduler.EXTRA_CUSTOM_ID, 0)
        val customSummary = intent.getStringExtra(CommuteAlarmScheduler.EXTRA_CUSTOM_SUMMARY).orEmpty()

        if (isCustom) {
            if (!isSnooze && !isTest) {
                // 별도 알람 1건: 1회성은 끄고, 반복은 그 알람의 다음 회차만 다시 예약 (다른 별도 알람 · 출근 알람은 그대로)
                try {
                    CommuteAlarmScheduler.onCustomAlarmFired(context, customId, triggerAt)
                } catch (_: Exception) {
                }
            }
        } else if (!isTest && !isSnooze) {
            // 울린 출근 알람을 건너뛰고(+1초) 다음 출근 알람 1건을 바로 재예약
            val notBefore = maxOf(System.currentTimeMillis(), triggerAt + 1000L)
            try {
                CommuteAlarmScheduler.reschedule(context, notBefore)
            } catch (_: Exception) {
            }
        }

        val ringIntent = Intent(context, AlarmRingActivity::class.java).apply {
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
            putExtra(AlarmRingActivity.EXTRA_CUSTOM_SUMMARY, customSummary)
        }

        // v1.0.1: 화면이 켜져 있어도 소리 · 진동이 즉시 울리도록 포그라운드 서비스를 먼저 시작합니다.
        AlarmRingSession.beforeStartService()
        val serviceRequested = try {
            ContextCompat.startForegroundService(context, AlarmRingService.startIntent(context, ringIntent))
            true
        } catch (_: Exception) {
            // Android 12+ 백그라운드 FGS 제한 등으로 막히면 예전 방식으로 폴백합니다.
            false
        }
        if (!serviceRequested) {
            AlarmRingSession.serviceFailedToStart()
        }
        val soundOwnedByService = serviceRequested || AlarmRingSession.isServiceRinging()
        if (!soundOwnedByService) {
            // 폴백: 알림 표시 + 울림 화면이 직접 소리 재생 (AlarmRingSession 이 화면 재생을 허용)
            CommuteAlarmNotifier.show(context, ringIntent, isTest, isSnooze, label, isCustom, customSummary)
        }
        try {
            context.startActivity(ringIntent)
        } catch (_: Exception) {
            // 백그라운드 활동 시작 제한에 걸리면 전체 화면 알림(fullScreenIntent) · 포그라운드 알림 배너로 안내합니다.
        }
    }
}

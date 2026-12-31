package com.taehyeon.workcalendar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * v1.2.8 출근 알람 수신기 · v1.3.8 별도 알람(반복 · 1회성) 수신 겸용.
 *
 *  - 실제 출근 알람이 울리면: 즉시 그다음 출근 알람 1건을 다시 예약하고(앱 화면을 끄지 않아도 이어짐),
 *    잠금화면 위 전체 화면 알람 화면(AlarmRingActivity)을 띄웁니다.
 *  - 테스트 알람 · 5분 뒤 다시 울림은 실제 출근 알람 예약을 건드리지 않습니다.
 *  - 별도 알람(ACTION_CUSTOM_FIRE)이 울리면: 1회성은 자동으로 끄고 반복은 그 알람의 다음 회차만 다시 예약한 뒤,
 *    출근 알람과 같은 알람 화면 · 알림 · 소리로 라벨과 함께 띄웁니다. 출근 알람 예약은 건드리지 않습니다.
 */
class CommuteAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: CommuteAlarmScheduler.ACTION_FIRE
        if (action == CommuteAlarmScheduler.ACTION_STOP_RINGING) {
            // 알림의 「끄기」 액션: 알림 취소 + 울리는 화면 정지 + 다음 알람 재예약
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
        CommuteAlarmNotifier.show(context, ringIntent, isTest, isSnooze, label, isCustom)
        try {
            context.startActivity(ringIntent)
        } catch (_: Exception) {
            // 백그라운드 활동 시작 제한에 걸리면 전체 화면 알림(fullScreenIntent)이 알람 화면을 띄웁니다.
        }
    }
}

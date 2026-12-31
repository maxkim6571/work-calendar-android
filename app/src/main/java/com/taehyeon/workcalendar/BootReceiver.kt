package com.taehyeon.workcalendar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * v1.2.8 기기 재부팅 · 앱 업데이트 후 다음 출근 알람 1건을 자동으로 다시 예약합니다.
 * v1.3.8: 켜져 있는 별도 알람(반복 · 1회성)도 함께 다시 예약합니다.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            try {
                CommuteAlarmScheduler.rescheduleAll(context)
            } catch (_: Exception) {
            }
        }
    }
}

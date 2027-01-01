package com.taehyeon.workcalendar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.time.LocalDate

/**
 * v1.2.8 출근 알람 울림 화면.
 *
 *  - 잠금화면 위에서도 바로 뜨도록 showWhenLocked · turnScreenOn 을 켭니다.
 *  - 알람음(선택한 음악 · 시스템 알람음, 실패 시 기본 알람음 폴백) + 진동 + 현재 시각 · 오늘 근무 안내.
 *  - 큰 **끄기** 버튼: 소리 · 진동 즉시 정지 → 다음 출근 알람 1건 자동 재예약 → 화면 종료.
 *  - **5분 뒤 다시 울림** 버튼: 소리 정지 후 5분 뒤 한 번 더 울림 예약.
 */
class AlarmRingActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TEST = "extra_test"
        const val EXTRA_SNOOZE = "extra_snooze"
        const val EXTRA_SHIFT_LABEL = "extra_shift_label"
        /** v1.3.8: 별도 알람(반복 · 1회성) 울림인지 */
        const val EXTRA_CUSTOM = "extra_custom"
        /** v1.3.8: 별도 알람의 날짜 · 요일 요약 (예: "매일 · 반복") */
        const val EXTRA_CUSTOM_SUMMARY = "extra_custom_summary"
    }

    private var soundPlayer: CommuteAlarmSoundPlayer? = null
    private var handled = false
    private var alarmIsCustom = false
    private var alarmLabel = ""
    private var alarmSummary = ""
    private var clockTv: TextView? = null
    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockTicker = object : Runnable {
        override fun run() {
            clockTv?.text = WorkCalendarLogic.nowHM()
            clockHandler.postDelayed(this, 1000L)
        }
    }
    private var stopReceiverRegistered = false

    /** 모든 출근 알람 끄기 · 알림 「끄기」 액션 시 즉시 소리 · 진동 정지 */
    private val ringStopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == CommuteAlarmScheduler.ACTION_RING_STOP) {
                stopAndFinish(snooze = false)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // v1.0.0: 알람이 울리는 화면에서도 옆면 볼륨 버튼은 미디어가 아니라 알람 볼륨을 조절합니다.
        volumeControlStream = AudioManager.STREAM_ALARM
        showOverLockScreen()
        val isTest = intent.getBooleanExtra(EXTRA_TEST, false)
        val isSnooze = intent.getBooleanExtra(EXTRA_SNOOZE, false)
        val label = intent.getStringExtra(EXTRA_SHIFT_LABEL).orEmpty()
        alarmIsCustom = intent.getBooleanExtra(EXTRA_CUSTOM, false)
        alarmLabel = label
        alarmSummary = intent.getStringExtra(EXTRA_CUSTOM_SUMMARY).orEmpty()
        buildUi(isTest, isSnooze, label, alarmIsCustom, alarmSummary)
        startAlarmSound()
        clockHandler.post(clockTicker)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // 같은 시각에 알람이 여러 개 울린 경우(출근 알람 + 별도 알람, 별도 알람 2건 등) 화면의 제목 · 라벨을 최신 알람으로 바꿔 보여 줍니다.
        if (!handled) {
            val isTest = intent.getBooleanExtra(EXTRA_TEST, false)
            val isSnooze = intent.getBooleanExtra(EXTRA_SNOOZE, false)
            val label = intent.getStringExtra(EXTRA_SHIFT_LABEL).orEmpty()
            alarmIsCustom = intent.getBooleanExtra(EXTRA_CUSTOM, false)
            alarmLabel = label
            alarmSummary = intent.getStringExtra(EXTRA_CUSTOM_SUMMARY).orEmpty()
            buildUi(isTest, isSnooze, label, alarmIsCustom, alarmSummary)
            if (soundPlayer == null) startAlarmSound()
        }
    }

    override fun onStart() {
        super.onStart()
        if (!stopReceiverRegistered) {
            try {
                ContextCompat.registerReceiver(
                    this,
                    ringStopReceiver,
                    IntentFilter(CommuteAlarmScheduler.ACTION_RING_STOP),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                stopReceiverRegistered = true
            } catch (_: Exception) {
            }
        }
    }

    override fun onStop() {
        if (stopReceiverRegistered) {
            stopReceiverRegistered = false
            try {
                unregisterReceiver(ringStopReceiver)
            } catch (_: Exception) {
            }
        }
        super.onStop()
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun rounded(color: Int, radiusDp: Float, strokeColor: Int? = null, strokeDp: Float = 0f): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(radiusDp.toInt()).toFloat()
        d.setColor(color)
        if (strokeColor != null && strokeDp > 0f) {
            d.setStroke(dp(strokeDp.toInt().coerceAtLeast(1)), strokeColor)
        }
        return d
    }

    private fun text(value: CharSequence, sizeSp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = value
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        t.setTextColor(color)
        t.includeFontPadding = false
        t.gravity = Gravity.CENTER
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        return t
    }

    private fun buildUi(isTest: Boolean, isSnooze: Boolean, label: String, isCustom: Boolean = false, summary: String = "") {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.setBackgroundColor(WcColors.NAVY_DEEP)
        root.setPadding(dp(24), dp(56), dp(24), dp(32))
        root.fitsSystemWindows = true

        val topTitle = when {
            isTest -> "🔔 테스트 출근 알람"
            isCustom && isSnooze -> "⏰ 별도 알람 · 다시 울림"
            isCustom -> "⏰ 별도 알람"
            isSnooze -> "⏰ 출근 알람 · 다시 울림"
            else -> "⏰ 출근 알람"
        }
        root.addView(text(topTitle, 20f, WcColors.ACCENT_YELLOW, true), match())

        val clock = text(WorkCalendarLogic.nowHM(), 68f, Color.WHITE, true)
        clockTv = clock
        root.addView(clock, match().apply { topMargin = dp(20) })

        val today = LocalDate.now()
        root.addView(
            text(WorkCalendarLogic.dateTitle(today), 17f, 0xFFD8E0EC.toInt(), true),
            match().apply { topMargin = dp(6) }
        )

        val mainLabel = when {
            label.isNotBlank() -> label
            isCustom && isSnooze -> "5분 뒤 다시 울림"
            isCustom -> CustomAlarmLogic.DEFAULT_LABEL
            isSnooze -> "5분 뒤 다시 울림"
            else -> "출근 준비 시간이에요"
        }
        root.addView(
            text(mainLabel, 24f, Color.WHITE, true),
            match().apply { topMargin = dp(22) }
        )

        // 별도 알람이면 날짜 · 요일 요약을, 출근 알람이면 오늘 근무 안내(예: 오늘 TPR근무 11:30~20:30)를 보여 줍니다.
        val subLine = if (isCustom) {
            summary
        } else {
            try {
                val day = WorkDataRepository.getInstance(this).getDay(today.toString())
                CommuteAlarmLogic.todayShiftText(day)
            } catch (e: Exception) {
                ""
            }
        }
        if (subLine.isNotBlank()) {
            root.addView(
                text(subLine, 16f, WcColors.ACCENT_YELLOW, true),
                match().apply { topMargin = dp(10) }
            )
        }

        val fallbackTv = text("", 12.5f, 0xFFFFD7D7.toInt(), true)
        fallbackTv.visibility = View.GONE
        fallbackNoticeRef = fallbackTv
        root.addView(fallbackTv, match().apply { topMargin = dp(12) })

        val spacer = View(this)
        root.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))

        val offBtn = text("끄기", 24f, WcColors.NAVY, true)
        offBtn.setPadding(dp(16), dp(20), dp(16), dp(20))
        offBtn.background = rounded(Color.WHITE, 20f)
        offBtn.isClickable = true
        offBtn.setOnClickListener { stopAndFinish(snooze = false) }
        root.addView(offBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(76)))

        val snoozeBtn = text("5분 뒤 다시 울림", 16f, Color.WHITE, true)
        snoozeBtn.setPadding(dp(16), dp(14), dp(16), dp(14))
        snoozeBtn.background = rounded(WcColors.NAVY_DEEP, 18f, Color.WHITE, 1.5f)
        snoozeBtn.isClickable = true
        snoozeBtn.setOnClickListener { stopAndFinish(snooze = true) }
        root.addView(
            snoozeBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)).apply { topMargin = dp(12) }
        )

        root.addView(
            text(
                if (isCustom) "끄기를 누르면 소리 · 진동을 멈춰요."
                else "끄기를 누르면 소리 · 진동을 멈추고 다음 출근 알람을 자동으로 다시 예약해요.",
                11.5f, 0xFF9FB3CC.toInt(), false
            ),
            match().apply { topMargin = dp(14) }
        )

        setContentView(root)
    }

    private fun match(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun startAlarmSound() {
        val settings = UserPrefs.get(this).commuteAlarmSettings()
        // v1.0.1: 포그라운드 알람 서비스가 이미 소리 · 진동을 재생 중이면 중복 재생하지 않고 UI · 버튼만 연동합니다.
        if (!AlarmRingSession.claimForActivity()) {
            soundPlayer = null
            val outcome = AlarmRingService.lastOutcome
            val notice = outcome?.let { CommuteAlarmSoundPolicy.fallbackNotice(settings, it) }
            if (notice != null) {
                fallbackNoticeRef?.let {
                    it.text = notice
                    it.visibility = View.VISIBLE
                }
            }
            return
        }
        val player = CommuteAlarmSoundPlayer(this)
        val outcome = player.start(settings, vibrate = settings.vibrate)
        soundPlayer = player
        val fallbackNotice = findFallbackNoticeView()
        // v1.2.9: 다단계 폴백 결과(기본 알람음 / 기본 벨소리 / 앱 내장 알람음 / 진동만)를 사용자 친화적으로 안내합니다.
        val notice = CommuteAlarmSoundPolicy.fallbackNotice(settings, outcome)
        if (notice != null) {
            fallbackNotice?.let {
                it.text = notice
                it.visibility = View.VISIBLE
            }
        }
    }

    private var fallbackNoticeRef: TextView? = null

    private fun findFallbackNoticeView(): TextView? = fallbackNoticeRef

    private fun stopAndFinish(snooze: Boolean) {
        if (handled) return
        handled = true
        try {
            soundPlayer?.stop()
        } catch (_: Exception) {
        }
        soundPlayer = null
        AlarmRingSession.releaseFromActivity()
        CommuteAlarmNotifier.cancel(this)
        // v1.0.1: 포그라운드 알람 서비스가 소리를 재생 중이면 함께 종료합니다.
        try {
            AlarmRingService.stop(this)
        } catch (_: Exception) {
        }
        try {
            if (snooze) {
                CommuteAlarmScheduler.scheduleSnooze(
                    this,
                    label = AlarmRingActionLogic.snoozeLabel(alarmLabel, alarmIsCustom),
                    custom = alarmIsCustom,
                    summary = alarmSummary
                )
            } else if (!alarmIsCustom) {
                // 끄기 → 다음 출근 알람 1건을 즉시 다시 예약 (별도 알람은 울리는 순간 이미 처리됨)
                CommuteAlarmScheduler.reschedule(this)
            }
        } catch (_: Exception) {
        }
        finishAndRemoveTask()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        stopAndFinish(snooze = false)
    }

    override fun onDestroy() {
        clockHandler.removeCallbacks(clockTicker)
        try {
            soundPlayer?.stop()
        } catch (_: Exception) {
        }
        soundPlayer = null
        // 이 화면이 직접 소리를 재생하던 상태였다면 풀어 줍니다. (서비스가 재생 중이면 서비스는 그대로 유지)
        AlarmRingSession.releaseFromActivity()
        super.onDestroy()
    }
}

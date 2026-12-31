package com.taehyeon.workcalendar

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import kotlin.math.roundToInt

/**
 * 인앱 알람 소리 크기 슬라이더 — 순수 로직 (v1.0.0).
 *
 *  - 슬라이더의 단계(index)는 폰의 시스템 알람 볼륨 단계와 1:1 입니다. (0 ~ AudioManager.getStreamMaxVolume(STREAM_ALARM))
 *  - 화면 오른쪽에는 단계를 %로 바꾼 값을 크게 보여 줍니다. (0단계 = "무음 (0%)")
 *  - Android · AudioManager 에 의존하지 않는 계산만 모아 두어 JVM 단위 테스트로 검증합니다.
 */
object AlarmVolumeLogic {

    const val PERCENT_MIN = 0
    const val PERCENT_MAX = 100

    /** 시스템이 알려 준 최대 단계를 안전한 값으로 보정합니다. (0 이하면 슬라이더를 쓸 수 없음) */
    fun sanitizeMax(maxIndex: Int): Int = if (maxIndex < 0) 0 else maxIndex

    /** 단계 값을 0..maxIndex 범위로 자릅니다. 최대 단계가 0 이면 항상 0. */
    fun clampIndex(index: Int, maxIndex: Int): Int {
        val max = sanitizeMax(maxIndex)
        if (max <= 0) return 0
        return index.coerceIn(0, max)
    }

    /** 현재 단계 → % (0 ~ 100, 반올림). 최대 단계가 0 이면 0%. */
    fun percentOf(index: Int, maxIndex: Int): Int {
        val max = sanitizeMax(maxIndex)
        if (max <= 0) return 0
        val i = clampIndex(index, max)
        return (i * 100f / max).roundToInt().coerceIn(PERCENT_MIN, PERCENT_MAX)
    }

    /** % → 단계 (반올림 후 0..max 로 자름). 최대 단계가 0 이면 0. */
    fun indexForPercent(percent: Int, maxIndex: Int): Int {
        val max = sanitizeMax(maxIndex)
        if (max <= 0) return 0
        val p = percent.coerceIn(PERCENT_MIN, PERCENT_MAX)
        return clampIndex((p * max / 100f).roundToInt(), max)
    }

    /** 오른쪽에 크게 보여 줄 현재 볼륨 라벨. 0%면 "무음 (0%)". */
    fun percentLabel(percent: Int): String {
        val p = percent.coerceIn(PERCENT_MIN, PERCENT_MAX)
        return if (p <= 0) "무음 (0%)" else "$p%"
    }

    /** 슬라이더 단계를 % 라벨로 바로 바꿉니다. (예: 5/7 → "71%") */
    fun labelFor(index: Int, maxIndex: Int): String = percentLabel(percentOf(index, maxIndex))

    /** 지금 단계로는 소리가 나지 않는지(0%). */
    fun isEffectivelySilent(index: Int, maxIndex: Int): Boolean = percentOf(index, maxIndex) <= 0

    /**
     * 슬라이더 아래 작은 안내 문구.
     *  - 알람음 설정이 '무음 (진동만)'이면 슬라이더를 올려도 소리가 나지 않는다고 알려 줍니다.
     *  - 그 밖에 알람 볼륨이 0%면 슬라이더를 올리면 소리가 다시 켜진다고 알려 줍니다.
     *  - 평소에는 빈 문자열(안내 줄 숨김).
     */
    fun hintText(index: Int, maxIndex: Int, silentModeSelected: Boolean): String {
        if (silentModeSelected) {
            return "지금은 알람음이 '무음 (진동만)'으로 선택되어 있어 슬라이더를 올려도 소리는 나지 않아요. 소리를 들으려면 위에서 벨소리·음악을 먼저 고르세요."
        }
        return if (isEffectivelySilent(index, maxIndex)) {
            "알람 볼륨이 0%라 소리 없이 진동만 울려요. 슬라이더를 올리면 알람 소리가 다시 켜져요."
        } else {
            ""
        }
    }

    /** 옆면 하드웨어 볼륨 버튼(위/아래)인지. */
    fun isVolumeKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

    /** 볼륨 버튼 한 번이 올리기(+1)인지 내리기(-1)인지. 볼륨 버튼이 아니면 0. */
    fun volumeKeyStep(keyCode: Int): Int = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> 1
        KeyEvent.KEYCODE_VOLUME_DOWN -> -1
        else -> 0
    }
}

/**
 * 시스템 알람 볼륨(STREAM_ALARM) 읽기 · 쓰기 도우미 (v1.0.0).
 *
 *  - 방해금지(DND) · 무음 정책 등으로 시스템이 거부하면 SecurityException 이 날 수 있어 모두 잡고 false 를 돌려줍니다.
 *  - 알람 재생기([CommuteAlarmSoundPlayer])는 USAGE_ALARM(알람 스트림)으로 소리를 내므로
 *    여기서 바꾼 알람 볼륨이 미리듣기 · 실제 알람 소리에 즉시 반영됩니다.
 */
class AlarmVolumeController(context: Context) {

    private val audioManager: AudioManager? = try {
        val app = context.applicationContext ?: context
        app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    } catch (e: Exception) {
        null
    }

    /** 시스템 알람 볼륨의 최대 단계(보통 7). 쓸 수 없으면 0. */
    fun maxIndex(): Int {
        return try {
            AlarmVolumeLogic.sanitizeMax(audioManager?.getStreamMaxVolume(AudioManager.STREAM_ALARM) ?: 0)
        } catch (e: Exception) {
            0
        }
    }

    /** 시스템 알람 볼륨의 현재 단계. */
    fun currentIndex(): Int {
        return try {
            AlarmVolumeLogic.clampIndex(audioManager?.getStreamVolume(AudioManager.STREAM_ALARM) ?: 0, maxIndex())
        } catch (e: Exception) {
            0
        }
    }

    /** 슬라이더 단계를 시스템 알람 볼륨에 그대로 적용합니다. 성공하면 true. */
    fun setIndex(index: Int): Boolean {
        val am = audioManager ?: return false
        val max = maxIndex()
        if (max <= 0) return false
        return try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, AlarmVolumeLogic.clampIndex(index, max), 0)
            true
        } catch (e: SecurityException) {
            false
        } catch (e: Exception) {
            false
        }
    }

    /** 하드웨어 볼륨 버튼 한 단계 (−1 내리기 / +1 올리기). 시스템 볼륨 패널을 함께 보여 줍니다. */
    fun adjustBy(step: Int): Boolean {
        val am = audioManager ?: return false
        if (step == 0) return false
        return try {
            val direction = if (step > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            am.adjustStreamVolume(AudioManager.STREAM_ALARM, direction, AudioManager.FLAG_SHOW_UI)
            true
        } catch (e: SecurityException) {
            false
        } catch (e: Exception) {
            false
        }
    }
}

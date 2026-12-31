package com.taehyeon.workcalendar

import java.net.URLDecoder
import java.util.Locale

/**
 * v1.2.8 출근 알람음 · 음악 선택 정책 (순수 Kotlin — JVM 단위 테스트 대상).
 *
 *  - 기본 알람음(default) / 선택한 알람음·음악(custom) / 무음·진동만(silent) 3가지 모드.
 *  - 재생 실패(파일 삭제 · 읽기 권한 만료 · SecurityException · IOException 등)하면
 *    절대 조용히 실패하지 않고 기본 알람음으로 자동 폴백 → 기본 알람음도 실패하면 무음(진동만)으로 폴백합니다.
 */
object CommuteAlarmSoundPolicy {

    const val MODE_DEFAULT = "default"
    const val MODE_CUSTOM = "custom"
    const val MODE_SILENT = "silent"

    const val DEFAULT_TITLE = "기본 알람음"
    const val SILENT_TITLE = "무음 (진동만)"
    const val FALLBACK_CUSTOM_TITLE = "내 음악"

    enum class Source { CUSTOM, DEFAULT, SILENT }

    /** 재생 시도 결과. errors 에는 예외 클래스 이름만 담습니다(민감 정보 없음). */
    data class Outcome<T>(
        val source: Source,
        val uri: String?,
        val value: T?,
        val fallbackUsed: Boolean,
        val errors: List<String>
    )

    /** 모드 문자열 정규화 (대소문자 · 공백 무시, 모르는 값은 default). */
    fun normalizeMode(mode: String?): String {
        return when ((mode ?: "").trim().lowercase(Locale.US)) {
            MODE_CUSTOM -> MODE_CUSTOM
            MODE_SILENT -> MODE_SILENT
            else -> MODE_DEFAULT
        }
    }

    /** URI 마지막 조각을 표시 이름으로 (content://.../document/music%3A123 → music:123). */
    fun titleFromUri(uri: String?): String {
        val cleaned = (uri ?: "").substringBefore('?').substringBefore('#').trimEnd('/')
        val seg = cleaned.substringAfterLast('/').trim()
        val decoded = try {
            URLDecoder.decode(seg, "UTF-8")
        } catch (e: Exception) {
            seg
        }
        return decoded.ifBlank { FALLBACK_CUSTOM_TITLE }
    }

    /**
     * 알람음 선택을 정리해 돌려줍니다.
     *  - custom 인데 URI가 비어 있으면 default로 되돌림
     *  - custom 제목이 비어 있으면 URI에서 이름을 만듦
     *  - silent/default 는 URI를 비우고 표준 제목으로
     */
    fun withSound(settings: CommuteAlarmSettings, mode: String?, uri: String?, title: String?): CommuteAlarmSettings {
        val m = normalizeMode(mode)
        if (m == MODE_CUSTOM) {
            val u = (uri ?: "").trim()
            if (u.isEmpty()) {
                return settings.copy(soundMode = MODE_DEFAULT, soundUri = "", soundTitle = DEFAULT_TITLE)
            }
            val t = (title ?: "").trim().ifEmpty { titleFromUri(u) }
            return settings.copy(soundMode = MODE_CUSTOM, soundUri = u, soundTitle = t)
        }
        if (m == MODE_SILENT) {
            return settings.copy(soundMode = MODE_SILENT, soundUri = "", soundTitle = SILENT_TITLE)
        }
        return settings.copy(soundMode = MODE_DEFAULT, soundUri = "", soundTitle = DEFAULT_TITLE)
    }

    /** 설정을 읽은 뒤 실제 적용될 모드 (custom URI가 비어 있으면 default). */
    fun effectiveMode(settings: CommuteAlarmSettings): String {
        val m = normalizeMode(settings.soundMode)
        if (m == MODE_CUSTOM && settings.soundUri.trim().isEmpty()) return MODE_DEFAULT
        return m
    }

    fun isSilent(settings: CommuteAlarmSettings): Boolean = effectiveMode(settings) == MODE_SILENT

    /** 화면 표시용 알람음 이름. */
    fun displayTitle(settings: CommuteAlarmSettings): String {
        return when (effectiveMode(settings)) {
            MODE_SILENT -> SILENT_TITLE
            MODE_CUSTOM -> settings.soundTitle.trim().ifEmpty { titleFromUri(settings.soundUri) }
            else -> DEFAULT_TITLE
        }
    }

    /** 설정 패널용 한 줄 요약: "기본 알람음" / "내 음악.mp3" / "무음 (진동만)" */
    fun soundSummary(settings: CommuteAlarmSettings): String = displayTitle(settings)

    /**
     * 실제 재생 시도 순서와 폴백 정책.
     *  1) silent 모드면 재생하지 않고 무음(진동만) 반환.
     *  2) custom 이면 선택한 URI 재생 시도 → 실패 시 예외를 잡고 3)으로.
     *  3) 기본 알람음 URI 재생 시도 → 실패 시 4)으로.
     *  4) 무음(진동만) 반환 (fallbackUsed = true) — 알람 화면 · 진동은 계속 동작.
     *
     * @param play URI를 받아 재생을 시작하고 결과를 돌려주는 함수. 실패하면 예외를 던져야 합니다.
     */
    fun <T> playWithFallback(
        settings: CommuteAlarmSettings,
        defaultAlarmUri: String?,
        play: (String) -> T
    ): Outcome<T> {
        val errors = ArrayList<String>()
        val mode = effectiveMode(settings)
        if (mode == MODE_SILENT) {
            return Outcome(Source.SILENT, null, null, false, errors)
        }
        val customUri = settings.soundUri.trim()
        if (mode == MODE_CUSTOM && customUri.isNotEmpty()) {
            try {
                val v = play(customUri)
                return Outcome(Source.CUSTOM, customUri, v, false, errors)
            } catch (e: Exception) {
                errors.add("custom:" + e.javaClass.simpleName)
            }
        }
        val def = defaultAlarmUri?.trim().orEmpty()
        if (def.isNotEmpty() && !(mode == MODE_CUSTOM && def == customUri)) {
            try {
                val v = play(def)
                return Outcome(Source.DEFAULT, def, v, mode == MODE_CUSTOM, errors)
            } catch (e: Exception) {
                errors.add("default:" + e.javaClass.simpleName)
            }
        }
        return Outcome(Source.SILENT, null, null, true, errors)
    }
}

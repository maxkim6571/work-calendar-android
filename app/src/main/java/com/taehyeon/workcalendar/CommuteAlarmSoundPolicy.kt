package com.taehyeon.workcalendar

import java.net.URLDecoder
import java.util.Locale

/**
 * v1.2.9 출근 알람음 · 음악 선택 · 다단계 재생 정책 (순수 Kotlin — JVM 단위 테스트 대상).
 *
 *  - 기본 알람음(default) / 선택한 알람음·음악(custom) / 무음·진동만(silent) 3가지 모드.
 *  - v1.2.9: 삼성 One UI 등에서 `RingtoneManager.getDefaultUri(TYPE_ALARM)` 이 돌려주는 가상 설정 URI
 *    (`content://settings/system/alarm_alert`)를 MediaPlayer 가 열지 못해 미리듣기·실제 알람이
 *    실패하던 문제를 막기 위해 재생 후보를 아래 순서로 하나씩 시도합니다.
 *      1) chosen        — 사용자가 직접 고른 알람음/음악 파일 URI (custom 모드)
 *      2) actualAlarm   — `RingtoneManager.getActualDefaultRingtoneUri(TYPE_ALARM)` (실제 오디오 URI)
 *      3) defaultAlarm  — `RingtoneManager.getDefaultUri(TYPE_ALARM)` (가상 설정 URI 포함)
 *      4) ringtone      — `getActualDefaultRingtoneUri(TYPE_RINGTONE)` (벨소리 기본음)
 *      5) notification  — `getActualDefaultRingtoneUri(TYPE_NOTIFICATION)` (알림 기본음)
 *      6) bundledRaw    — 앱 내장 알람음 (`res/raw/default_commute_alarm.wav` · 최후 보루)
 *    같은 URI 는 한 번만 시도하고, 각 URI 는 호출자(플레이어)가 MediaPlayer → Ringtone 양쪽으로 시도합니다.
 *  - 모두 실패하면 무음(진동만)으로 폴백합니다.
 */
object CommuteAlarmSoundPolicy {

    const val MODE_DEFAULT = "default"
    const val MODE_CUSTOM = "custom"
    const val MODE_SILENT = "silent"

    const val DEFAULT_TITLE = "기본 알람음"
    const val SILENT_TITLE = "무음 (진동만)"
    const val FALLBACK_CUSTOM_TITLE = "내 음악"
    const val BUNDLED_TITLE = "앱 내장 알람음"

    // v1.2.9 다단계 폴백 단계 이름
    const val STAGE_CHOSEN = "chosen"
    const val STAGE_ACTUAL_ALARM = "actualAlarm"
    const val STAGE_DEFAULT_ALARM = "defaultAlarm"
    const val STAGE_RINGTONE = "ringtone"
    const val STAGE_NOTIFICATION = "notification"
    const val STAGE_BUNDLED_RAW = "bundledRaw"

    enum class Source { CUSTOM, DEFAULT, BUNDLED, SILENT }

    /** 재생 후보 1개 (시도 단계 이름 + URI). */
    data class Candidate(val stage: String, val uri: String)

    /** 재생 시도 결과. errors 에는 예외 클래스 이름만 담습니다(민감 정보 없음). */
    data class Outcome<T>(
        val source: Source,
        val uri: String?,
        val value: T?,
        val fallbackUsed: Boolean,
        val errors: List<String>,
        val stage: String? = null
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
     * v1.2.9 다단계 재생 후보 목록을 만듭니다.
     *  - silent 모드 → 빈 목록.
     *  - custom 모드 → chosen 을 맨 앞에.
     *  - actualAlarm → defaultAlarm → ringtone → notification → bundledRaw 순서.
     *  - 빈 URI · 중복 URI 는 건너뜁니다.
     */
    fun buildCandidates(
        settings: CommuteAlarmSettings,
        actualAlarmUri: String?,
        defaultAlarmUri: String?,
        actualRingtoneUri: String?,
        actualNotificationUri: String?,
        bundledRawUri: String?
    ): List<Candidate> {
        val mode = effectiveMode(settings)
        if (mode == MODE_SILENT) return emptyList()
        val out = ArrayList<Candidate>(6)
        val seen = HashSet<String>()
        fun add(stage: String, uri: String?) {
            val u = (uri ?: "").trim()
            if (u.isEmpty()) return
            if (seen.add(u)) out.add(Candidate(stage, u))
        }
        if (mode == MODE_CUSTOM) add(STAGE_CHOSEN, settings.soundUri)
        add(STAGE_ACTUAL_ALARM, actualAlarmUri)
        add(STAGE_DEFAULT_ALARM, defaultAlarmUri)
        add(STAGE_RINGTONE, actualRingtoneUri)
        add(STAGE_NOTIFICATION, actualNotificationUri)
        add(STAGE_BUNDLED_RAW, bundledRawUri)
        return out
    }

    /**
     * 후보를 순서대로 시도하는 v1.2.9 다단계 재생.
     *
     *  - `play` 가 예외를 던지면 그 후보는 실패로 기록(`단계:예외클래스`)하고 다음 후보로 넘어갑니다.
     *  - 성공한 후보의 단계로 [Outcome.source] · [Outcome.stage] 를 정합니다.
     *  - `fallbackUsed` 는 "원래 1순위가 아닌 후보로 재생됐는지"입니다
     *    (custom 모드의 1순위는 `chosen`, default 모드의 1순위는 `actualAlarm`/`defaultAlarm`).
     *  - 모두 실패하면 SILENT (fallbackUsed = true).
     */
    fun <T> playWithCandidates(
        settings: CommuteAlarmSettings,
        candidates: List<Candidate>,
        play: (String) -> T
    ): Outcome<T> {
        val errors = ArrayList<String>()
        val mode = effectiveMode(settings)
        if (mode == MODE_SILENT) {
            return Outcome(Source.SILENT, null, null, false, errors, null)
        }
        for (c in candidates) {
            val uri = c.uri.trim()
            if (uri.isEmpty()) continue
            try {
                val v = play(uri)
                val source = when (c.stage) {
                    STAGE_CHOSEN -> Source.CUSTOM
                    STAGE_BUNDLED_RAW -> Source.BUNDLED
                    else -> Source.DEFAULT
                }
                val isPrimary = if (mode == MODE_CUSTOM) {
                    c.stage == STAGE_CHOSEN
                } else {
                    c.stage == STAGE_ACTUAL_ALARM || c.stage == STAGE_DEFAULT_ALARM
                }
                return Outcome(source, uri, v, !isPrimary, errors, c.stage)
            } catch (e: Exception) {
                errors.add(errorPrefix(c.stage) + ":" + e.javaClass.simpleName)
            }
        }
        return Outcome(Source.SILENT, null, null, true, errors, null)
    }

    /**
     * v1.2.8 호환 재생 정책 (custom → 기본 알람음 1개 → 무음).
     * v1.2.9 플레이어는 [buildCandidates] + [playWithCandidates] 를 사용합니다.
     *
     * @param play URI를 받아 재생을 시작하고 결과를 돌려주는 함수. 실패하면 예외를 던져야 합니다.
     */
    fun <T> playWithFallback(
        settings: CommuteAlarmSettings,
        defaultAlarmUri: String?,
        play: (String) -> T
    ): Outcome<T> {
        val candidates = buildCandidates(
            settings = settings,
            actualAlarmUri = null,
            defaultAlarmUri = defaultAlarmUri,
            actualRingtoneUri = null,
            actualNotificationUri = null,
            bundledRawUri = null
        )
        return playWithCandidates(settings, candidates, play)
    }

    /**
     * 미리듣기 · 알람 울림 화면에 보여 줄 짧고 사용자 친화적인 폴백 안내.
     *  - 평소대로 재생됐으면 null.
     *  - 대신 재생된 소리를 알려 줍니다(내부 예외 이름은 노출하지 않음).
     */
    fun fallbackNotice(settings: CommuteAlarmSettings, outcome: Outcome<*>): String? {
        if (isSilent(settings)) return null
        if (outcome.source == Source.SILENT) {
            return if (outcome.fallbackUsed) "소리를 재생하지 못했어요. 진동으로 대신 울려요." else null
        }
        if (!outcome.fallbackUsed) return null
        val custom = effectiveMode(settings) == MODE_CUSTOM
        val playedPhrase = when (outcome.stage) {
            STAGE_BUNDLED_RAW -> "앱 내장 알람음으로"
            STAGE_RINGTONE, STAGE_NOTIFICATION -> "기본 벨소리로"
            STAGE_ACTUAL_ALARM, STAGE_DEFAULT_ALARM -> "기본 알람음으로"
            else -> "다른 알람음으로"
        }
        return if (custom) {
            "선택한 소리를 재생하지 못해 ${playedPhrase} 대신 재생했어요."
        } else {
            "기본 알람음 대신 ${playedPhrase} 재생했어요."
        }
    }

    /** v1.2.8 오류 기록 형식과 같은 접두사 (chosen → custom, defaultAlarm → default). */
    private fun errorPrefix(stage: String): String = when (stage) {
        STAGE_CHOSEN -> "custom"
        STAGE_DEFAULT_ALARM -> "default"
        else -> stage
    }
}

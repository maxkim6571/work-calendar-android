package com.taehyeon.workcalendar

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/**
 * v1.2.8 인앱 자동 출근 알람 순수 Kotlin 로직 (android.* 의존 없음 → JVM 단위 테스트 대상).
 *
 * 기본 규칙 (시작용 기본값 — 사용자가 설정에서 직접 추가 · 수정 · 개별 ON/OFF · 삭제 가능)
 *  - 11:30 출근: 09:00 · 09:30 · 10:00 · 10:20
 *  - 12:30 출근: 09:00 · 09:30 · 10:00 · 11:00 · 11:20
 *  - OFF · 전일 연차 · 전일 병가: 자동 패스 (알람 없음)
 *  - 근무일 부분 연차: 원칙적으로 정상 출근 기준 적용.
 *    단, 연차 시간대(leaveStart)가 출근 시작 시각과 같거나 더 이르면(예: 11:30~15:30, 09:00~13:00)
 *    출근 자체를 하지 않는 것으로 보고 알람을 생략합니다.
 *    연차 시간대가 없이 시간만 적은 부분 연차(예: 4시간 반차)나 출근 뒤 시간대(예: 17:30~20:30)는 정상 출근 기준.
 *  - '연차' 구분이지만 하루(8시간)를 다 쓰지 않은 부분 연차는 원래 스케줄(original)의 근무 시작 시각을 기준으로
 *    위와 같은 규칙을 적용합니다. 원래 스케줄이 없으면 11:30 출근으로 간주합니다.
 *  - 근무 시간이 비어 있거나 형식이 이상한 근무일은 11:30 기준으로 계산합니다.
 *  - 알람 시각은 출근 시작 시각보다 이른 것만 사용하며, 개별 ON/OFF 스위치로 꺼 둔 시각은 제외합니다.
 *  - '다음 알람 건너뛰기'는 [CommuteAlarmSettings.skipThroughMillis] 이하의 알람(보통 다음 알람이 있는 날 하루 전체)을
 *    건너뛰고 그다음 출근일부터 자동으로 다시 울립니다.
 */
data class CommuteAlarmTime(
    val time: String,
    val enabled: Boolean = true
)

data class CommuteAlarmSettings(
    /** 기본 OFF — 기존 사용자가 업데이트 직후 갑자기 알람을 받지 않도록. */
    val enabled: Boolean = false,
    val times1130: List<CommuteAlarmTime> = CommuteAlarmLogic.DEFAULT_ALARMS_1130,
    val times1230: List<CommuteAlarmTime> = CommuteAlarmLogic.DEFAULT_ALARMS_1230,
    val soundMode: String = CommuteAlarmSoundPolicy.MODE_DEFAULT,
    val soundUri: String = "",
    val soundTitle: String = CommuteAlarmSoundPolicy.DEFAULT_TITLE,
    val vibrate: Boolean = true,
    /** 이 시각(epoch millis) 이하의 알람은 건너뜁니다. 0이면 건너뛰기 없음. */
    val skipThroughMillis: Long = 0L
)

/** 예약할 다음 출근 알람 1건. */
data class NextCommuteAlarm(
    val date: LocalDate,
    val time: String,
    val label: String,
    val shiftStart: String,
    val shiftType: String,
    val triggerAtMillis: Long
)

object CommuteAlarmLogic {

    const val SHIFT_1130 = "11:30"
    const val SHIFT_1230 = "12:30"

    val DEFAULT_TIMES_1130: List<String> = listOf("09:00", "09:30", "10:00", "10:20")
    val DEFAULT_TIMES_1230: List<String> = listOf("09:00", "09:30", "10:00", "11:00", "11:20")

    val DEFAULT_ALARMS_1130: List<CommuteAlarmTime> = DEFAULT_TIMES_1130.map { CommuteAlarmTime(it, true) }
    val DEFAULT_ALARMS_1230: List<CommuteAlarmTime> = DEFAULT_TIMES_1230.map { CommuteAlarmTime(it, true) }

    const val DEFAULT_TIMES_1130_TEXT = "09:00, 09:30, 10:00, 10:20"
    const val DEFAULT_TIMES_1230_TEXT = "09:00, 09:30, 10:00, 11:00, 11:20"

    private val TIME_TOKEN = Regex("^(\\d{1,2}):(\\d{1,2})$")
    private val TOKEN_SPLIT = Regex("[,，;；/·\\s]+")

    // ── 시간 토큰 파싱 · 정규화 · 검증 ──

    /** "9:5" → "09:05", "25:00" → null. HH:mm 만 허용합니다. */
    fun normalizeTimeToken(raw: String?): String? {
        val t = (raw ?: "").trim()
        if (t.isEmpty()) return null
        val m = TIME_TOKEN.matchEntire(t) ?: return null
        val h = m.groupValues[1].toIntOrNull() ?: return null
        val min = m.groupValues[2].toIntOrNull() ?: return null
        if (h !in 0..23 || min !in 0..59) return null
        return String.format(Locale.US, "%02d:%02d", h, min)
    }

    fun isValidTimeToken(raw: String?): Boolean = normalizeTimeToken(raw) != null

    private fun tokens(raw: String?): List<String> =
        (raw ?: "").split(TOKEN_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }

    /** 쉼표·공백·줄바꿈으로 구분된 입력에서 유효한 HH:mm 만 뽑아 중복 제거 · 오름차순 정렬합니다. */
    fun parseAlarmTimes(raw: String?): List<String> {
        val out = LinkedHashSet<String>()
        for (t in tokens(raw)) {
            normalizeTimeToken(t)?.let { out.add(it) }
        }
        return out.sortedBy { toMinute(it) ?: Int.MAX_VALUE }
    }

    /** 입력 중 형식이 틀린 토큰 목록 (예: ["25:00", "abc"]). 비어 있으면 모두 유효. */
    fun invalidAlarmTokens(raw: String?): List<String> =
        tokens(raw).filter { normalizeTimeToken(it) == null }.distinct()

    /** 화면 · 표시용 문자열: "09:00, 09:30, 10:00, 10:20" */
    fun formatAlarmTimes(times: Collection<String>?): String {
        if (times == null) return ""
        val norm = times.mapNotNull { normalizeTimeToken(it) }
            .distinct()
            .sortedBy { toMinute(it) ?: Int.MAX_VALUE }
        return norm.joinToString(", ")
    }

    private fun toMinute(hhmm: String?): Int? {
        val n = normalizeTimeToken(hhmm) ?: return null
        return WorkCalendarLogic.toMin(n)
    }

    // ── 개별 ON/OFF 가 있는 알람 목록 관리 ──

    /** 알람 목록 정리: 시각 정규화 · 중복 제거(하나라도 ON이면 ON) · 시각 오름차순 정렬. */
    fun normalizeAlarms(list: Collection<CommuteAlarmTime>?): List<CommuteAlarmTime> {
        if (list == null) return emptyList()
        val map = LinkedHashMap<String, Boolean>()
        for (a in list) {
            val t = normalizeTimeToken(a.time) ?: continue
            map[t] = (map[t] ?: false) || a.enabled
        }
        return map.entries
            .map { CommuteAlarmTime(it.key, it.value) }
            .sortedBy { toMinute(it.time) ?: Int.MAX_VALUE }
    }

    /** 저장용 인코딩: "09:00=1, 09:30=0, 10:00=1" */
    fun encodeAlarms(alarms: Collection<CommuteAlarmTime>?): String =
        normalizeAlarms(alarms).joinToString(", ") { "${it.time}=${if (it.enabled) 1 else 0}" }

    /**
     * 저장 · 붙여넣기 문자열 해석. 토큰은 "HH:mm"(= ON) 또는 "HH:mm=1/0/on/off".
     * 형식이 틀린 토큰은 무시합니다.
     */
    fun parseAlarms(raw: String?): List<CommuteAlarmTime> {
        val out = ArrayList<CommuteAlarmTime>()
        for (tok in tokens(raw)) {
            val parts = tok.split("=")
            val time = normalizeTimeToken(parts[0]) ?: continue
            val enabled = if (parts.size >= 2) {
                when (parts[1].trim().lowercase(Locale.US)) {
                    "0", "off", "false", "n", "no", "꺼짐", "끔" -> false
                    else -> true
                }
            } else true
            out.add(CommuteAlarmTime(time, enabled))
        }
        return normalizeAlarms(out)
    }

    /** 알람 추가 (이미 있는 시각이면 null). 성공 시 정렬된 새 목록. */
    fun addAlarm(alarms: Collection<CommuteAlarmTime>?, time: String, enabled: Boolean = true): List<CommuteAlarmTime>? {
        val t = normalizeTimeToken(time) ?: return null
        val current = normalizeAlarms(alarms)
        if (current.any { it.time == t }) return null
        return normalizeAlarms(current + CommuteAlarmTime(t, enabled))
    }

    /** 개별 알람 ON/OFF 변경. 해당 시각이 없으면 그대로 돌려줍니다. */
    fun toggleAlarm(alarms: Collection<CommuteAlarmTime>?, time: String, enabled: Boolean): List<CommuteAlarmTime> {
        val t = normalizeTimeToken(time) ?: return normalizeAlarms(alarms)
        val current = normalizeAlarms(alarms)
        if (current.none { it.time == t }) return current
        return normalizeAlarms(current.map { if (it.time == t) it.copy(enabled = enabled) else it })
    }

    /** 개별 알람 삭제. */
    fun removeAlarm(alarms: Collection<CommuteAlarmTime>?, time: String): List<CommuteAlarmTime> {
        val t = normalizeTimeToken(time) ?: return normalizeAlarms(alarms)
        return normalizeAlarms(alarms?.filter { normalizeTimeToken(it.time) != t }.orEmpty())
    }

    /** "+ 시간 추가" 시 처음 보여 줄 추천 시각: 마지막 알람 + 30분 (최대 23:30), 알람이 없으면 09:00. */
    fun suggestNextAlarmTime(alarms: Collection<CommuteAlarmTime>?): String {
        val sorted = normalizeAlarms(alarms)
        val last = sorted.lastOrNull()?.let { toMinute(it.time) } ?: return "09:00"
        val next = (last + 30).coerceAtMost(23 * 60 + 30)
        return WorkCalendarLogic.fmtMin(next)
    }

    // ── 날짜별 알람 시각 ──

    /** 이 날이 전일 연차인지 (연차인데 하루 8시간을 다 쓴 경우. 시간 정보가 없으면 전일). */
    fun isFullDayLeave(day: DayInfo?): Boolean {
        if (day == null || day.type != "연차") return false
        val range = WorkCalendarLogic.leaveRange(day)
        val rangeHours = if (range != null) WorkCalendarLogic.hoursBetween(range.start, range.end) else null
        val h = day.leaveHours ?: rangeHours ?: return true
        return h >= WorkCalendarLogic.LEAVE_HOURS_PER_DAY - 0.001
    }

    /** '연차' 구분이지만 하루를 다 쓰지 않은 부분 연차인지. */
    fun isPartialLeaveDay(day: DayInfo?): Boolean {
        if (day == null || day.type != "연차") return false
        return !isFullDayLeave(day)
    }

    /**
     * 이 날 출근 알람을 걸 근무 시작 시각("HH:mm"). 알람 대상이 아니면 null.
     */
    fun commuteShiftStart(day: DayInfo?): String? {
        if (day == null) return null
        return when (day.type) {
            "", "OFF", "병가", "연장근무" -> null
            "연차" -> {
                // 전일 연차는 패스, 부분 연차만 원래 근무 시작 시각 기준으로 판단
                if (!isPartialLeaveDay(day)) return null
                val orig = day.original
                val origStart = if (orig != null && WorkCalendarLogic.isWork(orig.type)) {
                    WorkCalendarLogic.rangeStartEnd(orig.time)?.start?.let { normalizeTimeToken(it) }
                } else null
                val start = origStart ?: SHIFT_1130
                if (leaveStartsAtOrBeforeShift(day, start)) null else start
            }
            else -> {
                if (!WorkCalendarLogic.isWork(day.type)) return null
                val parsed = WorkCalendarLogic.rangeStartEnd(day.time)?.start?.let { normalizeTimeToken(it) }
                val start = parsed ?: SHIFT_1130
                // 근무일 부분 연차가 출근 시작 시각과 같거나 더 이르면 출근을 안 하는 것으로 판단 → 알람 생략
                if (leaveStartsAtOrBeforeShift(day, start)) null else start
            }
        }
    }

    /** 연차 시작 시각이 출근 시작 시각과 같거나 더 이른지. 연차 시작 시각이 없으면 false. */
    fun leaveStartsAtOrBeforeShift(day: DayInfo?, shiftStart: String): Boolean {
        val ls = normalizeTimeToken(day?.leaveStart) ?: return false
        val leaveMin = toMinute(ls) ?: return false
        val shiftMin = toMinute(shiftStart) ?: return false
        return leaveMin <= shiftMin
    }

    /** 출근 시작 시각에 맞는 알람 목록 그룹. 11:30 이하 → 11:30 기준, 그 뒤 → 12:30 기준. */
    private fun timesForShift(settings: CommuteAlarmSettings, shiftStart: String): List<CommuteAlarmTime> {
        val m = toMinute(shiftStart) ?: return emptyList()
        return when {
            shiftStart == SHIFT_1130 -> settings.times1130
            shiftStart == SHIFT_1230 -> settings.times1230
            m <= (11 * 60 + 30) -> settings.times1130
            else -> settings.times1230
        }
    }

    /**
     * 해당 날짜에 울려야 하는 알람 시각("HH:mm") 목록. 알람 대상이 아니거나 모두 개별 OFF면 빈 목록.
     * 개별 ON인 시각만 남기고, 정규화 · 중복 제거 · 정렬하며, 출근 시작 시각보다 이른 시각만 사용합니다.
     */
    fun alarmTimesForDay(day: DayInfo?, prefs: CommuteAlarmSettings): List<String> {
        val shiftStart = commuteShiftStart(day) ?: return emptyList()
        val shiftMin = toMinute(shiftStart) ?: return emptyList()
        return timesForShift(prefs, shiftStart)
            .filter { it.enabled }
            .mapNotNull { normalizeTimeToken(it.time) }
            .distinct()
            .filter { (toMinute(it) ?: Int.MAX_VALUE) < shiftMin }
            .sortedBy { toMinute(it) ?: Int.MAX_VALUE }
    }

    // ── 다음 알람 1건 계산 ──

    /**
     * [nowMillis] 이후 가장 이른 출근 알람 1건. 알람이 꺼져 있거나 앞으로 대상 날짜가 없으면 null.
     * [CommuteAlarmSettings.skipThroughMillis] 이하(건너뛰기)의 알람은 제외합니다.
     * [days]는 "YYYY-MM-DD" → 하루 정보 맵(저장소 스냅샷).
     */
    fun nextAlarmTrigger(
        days: Map<String, DayInfo>,
        prefs: CommuteAlarmSettings,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): NextCommuteAlarm? {
        if (!prefs.enabled) return null
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val candidates = ArrayList<Pair<LocalDate, DayInfo>>()
        for ((key, day) in days) {
            val d = WorkCalendarLogic.parseDate(key) ?: continue
            if (d.isBefore(today)) continue
            candidates.add(d to day)
        }
        candidates.sortBy { it.first }
        var best: NextCommuteAlarm? = null
        for ((date, day) in candidates) {
            val shiftStart = commuteShiftStart(day) ?: continue
            val times = alarmTimesForDay(day, prefs)
            for (t in times) {
                val min = toMinute(t) ?: continue
                val ldt = LocalDateTime.of(date, LocalTime.of(min / 60, min % 60))
                val millis = ldt.atZone(zoneId).toInstant().toEpochMilli()
                if (millis <= prefs.skipThroughMillis) continue
                if (millis > nowMillis && (best == null || millis < best!!.triggerAtMillis)) {
                    best = NextCommuteAlarm(
                        date = date,
                        time = t,
                        label = "${shiftStart} 출근",
                        shiftStart = shiftStart,
                        shiftType = day.type,
                        triggerAtMillis = millis
                    )
                }
            }
        }
        return best
    }

    /** 해당 날짜 하루의 끝(23:59:59.999) epoch millis — 그날 남은 알람을 모두 건너뛸 때 씁니다. */
    fun endOfDayMillis(date: LocalDate, zoneId: ZoneId = ZoneId.systemDefault()): Long =
        date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1L

    /** 다음 알람의 날짜 하루 전체를 건너뛰는 기준 시각. */
    fun skipThroughForNextAlarm(next: NextCommuteAlarm, zoneId: ZoneId = ZoneId.systemDefault()): Long =
        endOfDayMillis(next.date, zoneId)

    /** 건너뛰기 기준 시각이 지금 이후(아직 유효)인지. */
    fun isSkipActive(settings: CommuteAlarmSettings, nowMillis: Long): Boolean =
        settings.enabled && settings.skipThroughMillis > nowMillis

    /** 건너뛰기 중인 날짜 표시: "2026-12-31(목)" */
    fun formatSkipDate(skipThroughMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        if (skipThroughMillis <= 0L) return ""
        val d = Instant.ofEpochMilli(skipThroughMillis).atZone(zoneId).toLocalDate()
        return "${d}(${dowKR(d)})"
    }

    /** 요일 한 글자: 월 · 화 · 수 · 목 · 금 · 토 · 일 */
    fun dowKR(date: LocalDate): String {
        // WorkCalendarLogic.DOW_KR 은 일요일이 0 (일, 월, 화, 수, 목, 금, 토)
        return WorkCalendarLogic.DOW_KR[WorkCalendarLogic.dowIndex(date)]
    }

    /** 예: "2027-01-01(금) 09:00 · 12:30 출근" */
    fun formatNextAlarm(a: NextCommuteAlarm): String =
        "${a.date}(${dowKR(a.date)}) ${a.time} · ${a.label}"

    /** 설정 화면에 보여 줄 다음 알람 상태 문구. */
    fun nextAlarmStatusText(
        next: NextCommuteAlarm?,
        enabled: Boolean,
        exact: Boolean = true,
        skipActiveDate: String = ""
    ): String {
        if (!enabled) return "출근 알람이 꺼져 있어요."
        val skipLine = if (skipActiveDate.isNotBlank()) "⏭ $skipActiveDate 출근 알람은 건너뛰는 중이에요.\n" else ""
        if (next == null) {
            return skipLine + "예약할 다음 출근 알람이 없어요. (근무 일정이 없거나 알람 시간이 비어 있어요)"
        }
        val base = "다음 알람: ${formatNextAlarm(next)}"
        val exactLine = if (exact) "" else "\n⚠ 정확한 알람 권한이 없어 조금 늦게 울릴 수 있어요."
        return skipLine + base + exactLine
    }

    /** 알림 · 알람 화면에 쓸 오늘 근무 안내 (예: "오늘 TPR근무 11:30~20:30"). */
    fun todayShiftText(day: DayInfo?): String {
        if (day == null || day.type.isBlank()) return "오늘 근무 일정이 없어요"
        return "오늘 " + WorkCalendarLogic.shiftText(day.type, day.time, day.leaveHours, day.leaveStart, day.leaveEnd)
    }
}

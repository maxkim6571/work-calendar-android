package com.taehyeon.workcalendar

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/**
 * v1.3.8 별도 알람(반복 · 1회성) 모델과 순수 Kotlin 로직 (android.* 의존 없음 → JVM 단위 테스트 대상).
 *
 *  - 출근 알람과 완전히 독립: OFF · 연차 · 병가인 날에도, 출근 알람 전체 ON/OFF 여부와 상관없이 울립니다.
 *  - 기본값은 빈 목록 → 앱을 처음 설치한 사람에게 저절로 울리는 별도 알람은 없습니다.
 *  - mode: ONCE(1회성, dateIso 필수) / REPEAT(반복, repeatDays 필수 — 1=월 … 7=일, java.time.DayOfWeek.value 와 같은 ISO 번호)
 *  - 저장은 SharedPreferences 문자열에 담는 JSON 배열. 형식이 깨져 있어도 예외 없이 빈 목록/유효 항목만 돌려줍니다.
 */
data class CustomAlarm(
    val id: Int = 0,
    val enabled: Boolean = true,
    val label: String = "",
    val hour: Int = 9,
    val minute: Int = 0,
    val mode: String = CustomAlarmLogic.MODE_ONCE,
    val dateIso: String = "",
    val repeatDays: Set<Int> = emptySet()
)

/** 예약 대상 별도 알람 1건과 다음 울림 시각(epoch millis). */
data class CustomAlarmNext(
    val alarm: CustomAlarm,
    val triggerAtMillis: Long
)

object CustomAlarmLogic {

    const val MODE_ONCE = "ONCE"
    const val MODE_REPEAT = "REPEAT"
    const val DEFAULT_LABEL = "알람"
    const val MAX_LABEL_LENGTH = 40
    const val MAX_ID = 900_000

    /** 1 = 월요일 … 7 = 일요일 (java.time.DayOfWeek.value 와 같은 ISO 번호). */
    val ALL_DAYS: Set<Int> = (1..7).toSet()
    val WEEKDAYS: Set<Int> = setOf(1, 2, 3, 4, 5)
    val WEEKEND: Set<Int> = setOf(6, 7)

    private val DAY_KR = listOf("월", "화", "수", "목", "금", "토", "일")
    private val DATE_RE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    // ── 날짜 · 요일 도우미 ──

    /** "YYYY-MM-DD" 만 허용. 형식이 다르거나 없는 날짜면 null. */
    fun parseDateOrNull(raw: String?): LocalDate? {
        val t = (raw ?: "").trim()
        if (!DATE_RE.matches(t)) return null
        return try {
            LocalDate.parse(t)
        } catch (_: Exception) {
            null
        }
    }

    /** 요일 한 글자 (1=월 … 7=일). 범위 밖이면 빈 문자열. */
    fun dayLabel(isoDay: Int): String = DAY_KR.getOrNull(isoDay - 1) ?: ""

    fun dowKR(date: LocalDate): String =
        WorkCalendarLogic.DOW_KR[WorkCalendarLogic.dowIndex(date)]

    /** "2027-01-05(화)" */
    fun dateText(date: LocalDate): String = "${date}(${dowKR(date)})"

    // ── 정규화 · 검증 ──

    /**
     * 알람 1건 정리. 시각(0~23 / 0~59) · mode · ONCE 날짜 · REPEAT 요일이 하나라도 잘못되면 null.
     * ONCE 는 날짜만 남기고 repeatDays 를 비우며, REPEAT 는 날짜를 비우고 요일을 1~7 로 거릅니다.
     */
    fun normalize(a: CustomAlarm): CustomAlarm? {
        if (a.hour !in 0..23 || a.minute !in 0..59) return null
        val mode = when (a.mode.trim().uppercase(Locale.US)) {
            MODE_ONCE -> MODE_ONCE
            MODE_REPEAT -> MODE_REPEAT
            else -> return null
        }
        val label = a.label.trim().take(MAX_LABEL_LENGTH)
        val id = if (a.id in 1..MAX_ID) a.id else 0
        return when (mode) {
            MODE_ONCE -> {
                val d = parseDateOrNull(a.dateIso) ?: return null
                a.copy(id = id, label = label, mode = MODE_ONCE, dateIso = d.toString(), repeatDays = emptySet())
            }
            else -> {
                val days = a.repeatDays.filter { it in 1..7 }.toSet()
                if (days.isEmpty()) return null
                a.copy(id = id, label = label, mode = MODE_REPEAT, dateIso = "", repeatDays = days)
            }
        }
    }

    private fun nextFreeId(used: Set<Int>): Int {
        val max = used.maxOrNull() ?: 0
        if (max < MAX_ID) return max + 1
        for (i in 1..MAX_ID) if (i !in used) return i
        return 1
    }

    /** 목록 정리: 잘못된 항목 제거 · id 누락/중복 보정 · 시각 오름차순(같으면 id) 정렬. */
    fun parseList(alarms: Collection<CustomAlarm>?): List<CustomAlarm> {
        if (alarms == null) return emptyList()
        val out = ArrayList<CustomAlarm>()
        val used = HashSet<Int>()
        for (raw in alarms) {
            val n = normalize(raw) ?: continue
            var id = n.id
            if (id <= 0 || id in used) id = nextFreeId(used)
            used.add(id)
            out.add(n.copy(id = id))
        }
        return out.sortedWith(compareBy<CustomAlarm> { it.hour * 60 + it.minute }.thenBy { it.id })
    }

    /** 새 알람에 붙일 id (현재 최대 id + 1, 자리가 없으면 빈 번호). */
    fun nextId(alarms: Collection<CustomAlarm>?): Int =
        nextFreeId(parseList(alarms).map { it.id }.toSet())

    // ── 목록 편집 ──

    fun addAlarm(alarms: Collection<CustomAlarm>?, alarm: CustomAlarm): List<CustomAlarm> {
        val current = parseList(alarms)
        val n = normalize(alarm) ?: return current
        val id = if (n.id > 0 && current.none { it.id == n.id }) n.id else nextId(current)
        return parseList(current + n.copy(id = id))
    }

    fun updateAlarm(alarms: Collection<CustomAlarm>?, alarm: CustomAlarm): List<CustomAlarm> {
        val current = parseList(alarms)
        val n = normalize(alarm) ?: return current
        if (current.none { it.id == n.id }) return addAlarm(current, n)
        return parseList(current.map { if (it.id == n.id) n else it })
    }

    fun removeAlarm(alarms: Collection<CustomAlarm>?, id: Int): List<CustomAlarm> =
        parseList(alarms).filter { it.id != id }

    fun toggleAlarm(alarms: Collection<CustomAlarm>?, id: Int, enabled: Boolean): List<CustomAlarm> =
        parseList(alarms).map { if (it.id == id) it.copy(enabled = enabled) else it }

    /** 울린 알람 처리: ONCE 는 자동으로 enabled = false, REPEAT 는 그대로 둡니다. */
    fun markFired(alarms: Collection<CustomAlarm>?, id: Int): List<CustomAlarm> =
        parseList(alarms).map {
            if (it.id == id && it.mode == MODE_ONCE) it.copy(enabled = false) else it
        }

    // ── 다음 울림 시각 계산 ──

    /**
     * [nowMillis] 이후 가장 가까운 울림 시각(epoch millis).
     *  - 꺼져 있거나 형식이 잘못되면 null.
     *  - ONCE: 날짜+시각이 지금보다 뒤일 때만 그 시각, 지났으면 null(울림 불가).
     *  - REPEAT: 오늘 포함 8일 안에서 고른 요일 + 시각 중 지금보다 뒤인 가장 가까운 시각.
     */
    fun nextTriggerMillis(
        alarm: CustomAlarm,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (!alarm.enabled) return null
        val n = normalize(alarm) ?: return null
        return when (n.mode) {
            MODE_ONCE -> {
                val d = parseDateOrNull(n.dateIso) ?: return null
                val t = LocalDateTime.of(d, LocalTime.of(n.hour, n.minute))
                    .atZone(zoneId).toInstant().toEpochMilli()
                if (t > nowMillis) t else null
            }
            else -> nextRepeatMillis(n, nowMillis, zoneId)
        }
    }

    private fun nextRepeatMillis(n: CustomAlarm, nowMillis: Long, zoneId: ZoneId): Long? {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        for (offset in 0..7) {
            val d = today.plusDays(offset.toLong())
            if (d.dayOfWeek.value !in n.repeatDays) continue
            val t = LocalDateTime.of(d, LocalTime.of(n.hour, n.minute))
                .atZone(zoneId).toInstant().toEpochMilli()
            if (t > nowMillis) return t
        }
        return null
    }

    /** 지금 기준으로 예약할 수 있는(켜져 있고 다음 울림이 있는) 별도 알람 전체 — 시각 오름차순. */
    fun upcoming(
        alarms: Collection<CustomAlarm>?,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<CustomAlarmNext> {
        val out = ArrayList<CustomAlarmNext>()
        for (a in parseList(alarms)) {
            if (!a.enabled) continue
            val t = nextTriggerMillis(a, nowMillis, zoneId) ?: continue
            out.add(CustomAlarmNext(a, t))
        }
        return out.sortedWith(compareBy<CustomAlarmNext> { it.triggerAtMillis }.thenBy { it.alarm.id })
    }

    /** 목록 전체에서 가장 가까운 다음 별도 알람 1건 (없으면 null). */
    fun nextAlarm(
        alarms: Collection<CustomAlarm>?,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): CustomAlarmNext? = upcoming(alarms, nowMillis, zoneId).firstOrNull()

    /** ONCE 인데 시각이 이미 지났는지 (켜짐 여부와 무관 — 목록 표시 · 토글 막기용). */
    fun isPastOneshot(
        alarm: CustomAlarm,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (alarm.mode.trim().uppercase(Locale.US) != MODE_ONCE) return false
        val n = normalize(alarm) ?: return false
        val d = parseDateOrNull(n.dateIso) ?: return false
        val t = LocalDateTime.of(d, LocalTime.of(n.hour, n.minute))
            .atZone(zoneId).toInstant().toEpochMilli()
        return t <= nowMillis
    }

    /** ONCE 인데 켜져 있으나 이미 시각이 지나 울릴 수 없는 상태인지. */
    fun isExpired(
        alarm: CustomAlarm,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean = alarm.enabled && isPastOneshot(alarm, nowMillis, zoneId)

    /** 시각이 지난 ONCE 알람은 꺼 둡니다 (재부팅 후 · 예약 재계산 시 정리). */
    fun disableExpiredOneshot(
        alarms: Collection<CustomAlarm>?,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<CustomAlarm> = parseList(alarms).map {
        if (it.enabled && it.mode == MODE_ONCE && isPastOneshot(it, nowMillis, zoneId)) it.copy(enabled = false) else it
    }

    // ── 표시 문자열 ──

    /** "09:05" */
    fun timeText(a: CustomAlarm): String =
        String.format(Locale.US, "%02d:%02d", a.hour, a.minute)

    /** 라벨이 비어 있으면 "알람". */
    fun displayLabel(a: CustomAlarm): String = a.label.trim().ifBlank { DEFAULT_LABEL }

    /** "매일" · "평일 (월~금)" · "주말 (토·일)" · "월·수·금" */
    fun repeatSummary(days: Collection<Int>?): String {
        val set = days.orEmpty().filter { it in 1..7 }.toSet()
        if (set.isEmpty()) return ""
        if (set == ALL_DAYS) return "매일"
        if (set == WEEKDAYS) return "평일 (월~금)"
        if (set == WEEKEND) return "주말 (토·일)"
        return set.sorted().joinToString("·") { DAY_KR[it - 1] }
    }

    /** "2027-01-05(화) · 1회성" / "매일 · 반복" / "평일 (월~금) · 반복" */
    fun scheduleSummary(a: CustomAlarm): String = when (a.mode.trim().uppercase(Locale.US)) {
        MODE_ONCE -> parseDateOrNull(a.dateIso)?.let { "${dateText(it)} · 1회성" } ?: "1회성"
        MODE_REPEAT -> repeatSummary(a.repeatDays).let { if (it.isBlank()) "반복" else "$it · 반복" }
        else -> ""
    }

    /** 목록 행 두 번째 줄: "2027-01-05(화) · 1회성 · 오일 교환" */
    fun rowSubtitle(a: CustomAlarm): String =
        listOf(scheduleSummary(a), displayLabel(a)).filter { it.isNotBlank() }.joinToString(" · ")

    // ── 저장용 JSON (예외 방어) ──

    /** 저장용 JSON 배열 문자열. */
    fun encodeJson(alarms: Collection<CustomAlarm>?): String {
        val list = parseList(alarms)
        val arr = JSONArray()
        for (a in list) {
            val o = JSONObject()
            o.put("id", a.id)
            o.put("enabled", a.enabled)
            o.put("label", a.label)
            o.put("hour", a.hour)
            o.put("minute", a.minute)
            o.put("mode", a.mode)
            o.put("dateIso", a.dateIso)
            val days = JSONArray()
            for (d in a.repeatDays.sorted()) days.put(d)
            o.put("repeatDays", days)
            arr.put(o)
        }
        return arr.toString()
    }

    /**
     * 저장 문자열 해석. 비었거나 깨진 JSON, 잘못된 항목은 조용히 건너뛰고 유효한 알람만 돌려줍니다.
     * 배열(`[...]`) 또는 `{"alarms":[...]}` 형태를 모두 받습니다.
     */
    fun parseJson(raw: String?): List<CustomAlarm> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return emptyList()
        return try {
            val arr: JSONArray = if (text.startsWith("[")) {
                JSONArray(text)
            } else {
                JSONObject(text).optJSONArray("alarms") ?: return emptyList()
            }
            val out = ArrayList<CustomAlarm>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                try {
                    val days = LinkedHashSet<Int>()
                    val da = o.optJSONArray("repeatDays")
                    if (da != null) {
                        for (j in 0 until da.length()) {
                            val v = da.optInt(j, -1)
                            if (v in 1..7) days.add(v)
                        }
                    }
                    out.add(
                        CustomAlarm(
                            id = o.optInt("id", 0),
                            enabled = o.optBoolean("enabled", true),
                            label = o.optString("label", ""),
                            hour = o.optInt("hour", -1),
                            minute = o.optInt("minute", -1),
                            mode = o.optString("mode", ""),
                            dateIso = o.optString("dateIso", ""),
                            repeatDays = days
                        )
                    )
                } catch (_: Exception) {
                    // 이 항목만 건너뜁니다.
                }
            }
            parseList(out)
        } catch (_: Exception) {
            emptyList()
        }
    }
}

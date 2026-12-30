package com.taehyeon.workcalendar

import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** 앱의 계산 로직 모음 (Muse 공유 앱의 동작을 그대로 옮겼습니다). */
object WorkCalendarLogic {

    val KINDS = listOf("TPR근무", "1층근무", "백룸근무", "근무", "특근", "OFF", "연차", "병가")
    val WORK_KINDS = setOf("TPR근무", "1층근무", "백룸근무", "근무", "특근")
    val GROUPS = listOf("백룸", "1층", "TPR", "얼리팀")
    val GROUP_LABEL = mapOf(
        "백룸" to "백룸근무",
        "1층" to "1층근무",
        "TPR" to "TPR근무",
        "얼리팀" to "얼리팀"
    )
    val DOW_KR = listOf("일", "월", "화", "수", "목", "금", "토")
    val QUICK_TIMES = listOf("11:30" to "20:30", "12:30" to "21:30")

    private val RANGE_SPLIT = Regex("[~-]")
    private val DATE_PATTERN = Regex("\\d{4}-\\d{2}-\\d{2}")

    fun isWork(type: String?): Boolean = type != null && WORK_KINDS.contains(type)

    fun isAllDay(type: String?): Boolean = type == "OFF" || type == "연차" || type == "병가"

    fun isMeeting(title: String): Boolean = title.trim() == "미팅"

    /**
     * 동료 목록에서 '나'인지 판별합니다.
     * 설정의 '내 이름'(myName)이 이름에 들어 있거나, 이름이 '나'이면 나로 봅니다.
     * (공개 배포판은 특정인의 이름을 코드에 넣지 않습니다.)
     */
    fun isMeName(name: String, myName: String = ""): Boolean {
        val n = name.trim()
        if (n == "나" || n == "(나)") return true
        val me = myName.trim()
        return me.isNotEmpty() && n.contains(me)
    }

    fun parseDate(ds: String?): LocalDate? {
        if (ds.isNullOrBlank() || !DATE_PATTERN.matches(ds)) return null
        return try {
            LocalDate.parse(ds)
        } catch (e: Exception) {
            null
        }
    }

    fun dowIndex(d: LocalDate): Int = d.dayOfWeek.value % 7

    fun dateTitle(ds: String): String {
        val d = parseDate(ds) ?: return ds
        return dateTitle(d)
    }

    fun dateTitle(d: LocalDate): String =
        "${d.monthValue}월 ${d.dayOfMonth}일 ${DOW_KR[dowIndex(d)]}요일"

    fun fullDate(d: LocalDate): String =
        "${d.year}년 ${d.monthValue}월 ${d.dayOfMonth}일"

    fun monthPrefix(year: Int, month: Int): String =
        String.format(Locale.US, "%04d-%02d-", year, month)

    fun nowHM(): String = String.format(Locale.US, "%02d:%02d", LocalTime.now().hour, LocalTime.now().minute)

    fun toMin(hhmm: String?): Int? {
        val parts = (hhmm ?: "").trim().split(":")
        if (parts.size < 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    fun fmtMin(v: Int): String = String.format(Locale.US, "%02d:%02d", v / 60, v % 60)

    fun rangeParts(time: String?): List<String> =
        (time ?: "").split(RANGE_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }

    fun rangeStartEnd(time: String?): TimeRange? {
        val parts = rangeParts(time)
        if (parts.size < 2) return null
        if (toMin(parts[0]) == null || toMin(parts[1]) == null) return null
        return TimeRange(parts[0], parts[1])
    }

    fun minutesText(minutes: Int): String {
        if (minutes <= 0) return "0분"
        val h = minutes / 60
        val m = minutes % 60
        if (h == 0) return "${m}분"
        return if (m == 0) "${h}시간" else "${h}시간 ${m}분"
    }

    fun durationBetween(start: String?, end: String?): String {
        val s = toMin(start) ?: return ""
        val e = toMin(end) ?: return ""
        val diff = e - s
        if (diff <= 0) return ""
        return minutesText(diff)
    }

    fun durationText(time: String?): String {
        val r = rangeStartEnd(time) ?: return ""
        return durationBetween(r.start, r.end)
    }

    /** 예: "TPR근무(11:30~20:30)", "OFF", "연차(하루종일)", "미정"
     *  v1.2.3: 사용자가 바꾼 표시 이름(WorkStyle.displayLabel)을 사용합니다. */
    fun shiftText(type: String?, time: String?): String {
        if (type.isNullOrBlank()) return "미정"
        val label = WorkStyle.displayLabel(type)
        return when (type) {
            "OFF" -> label
            "연차", "병가" -> "$label(하루종일)"
            else -> "$label(${time ?: ""})"
        }
    }

    /** 동료 그룹 배지에 쓸 표시 이름(백룸→백룸근무 등, 사용자 지정 이름이 있으면 그 이름). */
    fun groupLabel(group: String?): String {
        if (group.isNullOrBlank()) return "기타"
        val base = GROUP_LABEL[group] ?: group
        return WorkStyle.displayLabel(base)
    }

    fun daySubText(day: DayInfo?): String {
        if (day == null || day.type.isBlank()) return "미정"
        return shiftText(day.type, day.time)
    }

    /**
     * 원래 스케줄 표시 문자열.
     * Muse의 Ld와 동일: origKind가 SPECIAL이면 "근무"로 표시하고,
     * original이 없으면 null(=미정, 되돌리기 불가)을 돌려줍니다.
     */
    fun originalText(day: DayInfo?): String? {
        val orig = day?.original ?: return null
        val type = if (orig.type == "특근") "근무" else orig.type
        return shiftText(type, orig.time)
    }

    data class DayTaskStatus(
        val current: TaskItem? = null,
        val next: TaskItem? = null,
        val nextNext: TaskItem? = null
    )

    fun taskStatus(tasks: List<TaskItem>, nowHM: String): DayTaskStatus {
        if (tasks.isEmpty()) return DayTaskStatus()
        val sorted = tasks.sortedBy { t ->
            rangeStartEnd(t.time)?.let { toMin(it.start) } ?: 9999
        }
        val current = sorted.firstOrNull { t ->
            val r = rangeStartEnd(t.time)
            r != null && r.start <= nowHM && nowHM < r.end
        }
        val next = sorted.firstOrNull { t ->
            val r = rangeStartEnd(t.time)
            r != null && r.start > nowHM
        }
        val nextNext = next?.let { nt ->
            val nr = rangeStartEnd(nt.time)
            if (nr == null) null
            else sorted.firstOrNull { t ->
                val r = rangeStartEnd(t.time)
                r != null && r.start >= nr.end
            }
        }
        return DayTaskStatus(current, next, nextNext)
    }

    private fun overlaps(a: TimeRange, b: TimeRange): Boolean {
        val as0 = toMin(a.start) ?: return false
        val ae = toMin(a.end) ?: return false
        val bs = toMin(b.start) ?: return false
        val be = toMin(b.end) ?: return false
        return minOf(ae, be) > maxOf(as0, bs)
    }

    fun intersect(a: TimeRange, b: TimeRange): TimeRange? {
        val a0 = toMin(a.start) ?: return null
        val a1 = toMin(a.end) ?: return null
        val b0 = toMin(b.start) ?: return null
        val b1 = toMin(b.end) ?: return null
        val s = maxOf(a0, b0)
        val e = minOf(a1, b1)
        if (e <= s) return null
        return TimeRange(fmtMin(s), fmtMin(e))
    }

    /**
     * 타임라인 업무 하나에 대해 "같이 하는 동료" 목록.
     * 동료의 같은 이름 업무가 겹치면 이름별로 묶고, 한 구간이고 내 업무 시간과 다르면
     * 괄호 안에 그 동료의 시간을 붙입니다. (Muse의 kd와 동일)
     */
    fun taskMates(task: TaskItem, coworkers: List<Coworker>, myName: String = ""): List<TaskMate> {
        val tr = rangeStartEnd(task.time) ?: return emptyList()
        val target = task.name.trim().uppercase(Locale.KOREA)
        val byName = LinkedHashMap<String, MutableList<TimeRange>>()
        for (cow in coworkers) {
            if (isMeName(cow.name, myName)) continue
            for (ct in cow.tasks) {
                if (ct.name.trim().uppercase(Locale.KOREA) != target) continue
                val cr = rangeStartEnd(ct.time) ?: continue
                if (!overlaps(tr, cr)) continue
                val list = byName[cow.name]
                if (list != null) list.add(cr) else byName[cow.name] = mutableListOf(cr)
            }
        }
        val out = ArrayList<TaskMate>()
        for ((name, list) in byName) {
            val sorted = list.sortedBy { toMin(it.start) ?: 0 }
            val single = if (sorted.size == 1) sorted[0] else null
            val rangeLabel = if (single != null && (single.start != tr.start || single.end != tr.end)) {
                "${single.start}~${single.end}"
            } else null
            out.add(TaskMate(name, rangeLabel, sorted.map { "${it.start}~${it.end}" }))
        }
        return out
    }

    fun taskMatesDisplay(mates: List<TaskMate>): String =
        mates.joinToString(", ") { m -> if (m.range != null) "${m.name}(${m.range})" else m.name }

    fun overlapRanges(task: TaskItem, mate: TaskMate): List<TimeRange> {
        val tr = rangeStartEnd(task.time) ?: return emptyList()
        val out = ArrayList<TimeRange>()
        for (rStr in mate.ranges) {
            val r = rangeStartEnd(rStr) ?: continue
            intersect(tr, r)?.let { out.add(it) }
        }
        return out
    }

    /** JS의 new Date(y, m + n, d)처럼 월을 넘겨 계산 (첫 근무일 1일이면 매월 1일) */
    fun addMonthsJs(date: LocalDate, n: Int): LocalDate {
        val first = LocalDate.of(date.year, date.monthValue, 1).plusMonths(n.toLong())
        return first.plusDays((date.dayOfMonth - 1).toLong())
    }

    fun accruals(firstWorkDate: String): List<LocalDate> {
        val base = parseDate(firstWorkDate) ?: return emptyList()
        val out = ArrayList<LocalDate>()
        for (n in 1..11) out.add(addMonthsJs(base, n))
        return out
    }

    // ── v1.2.2 이케아코리아 공식 연차 규정 ──
    //  - 1년 미만: 한 달 개근할 때마다 1일 (최대 11일) → accruals()
    //  - 1년 이상: 연 20일, 최초 1년 초과 후 매 2년마다 +1일, 최대 25일
    //    → min(25, 20 + max(0, (completedYears - 1) / 2))
    //    1~2년차 20 · 3~4년차 21 · 5~6년차 22 · 7~8년차 23 · 9~10년차 24 · 11년차 이상 25

    /** [base] 입사(첫 근무일) 기준 [asOf] 시점까지 채운 만 근속 연차. */
    fun completedYears(base: LocalDate, asOf: LocalDate): Int {
        if (asOf.isBefore(base)) return 0
        var years = asOf.year - base.year
        if (asOf.monthValue < base.monthValue ||
            (asOf.monthValue == base.monthValue && asOf.dayOfMonth < base.dayOfMonth)
        ) {
            years -= 1
        }
        return if (years < 0) 0 else years
    }

    /** 만 [completedYears]년 근속 시 부여되는 이케아코리아 연차 일수 (1년 미만은 0). */
    fun annualLeaveDays(completedYears: Int): Int {
        if (completedYears < 1) return 0
        return minOf(25, 20 + maxOf(0, (completedYears - 1) / 2))
    }

    /** [asOf] 시점까지 자동 발생한 연차(월차) 일수. */
    fun earnedLeave(firstWorkDate: String, asOf: LocalDate): Int {
        val base = parseDate(firstWorkDate) ?: return 0
        if (asOf.isBefore(base)) return 0
        val years = completedYears(base, asOf)
        if (years < 1) return accruals(firstWorkDate).count { !it.isAfter(asOf) }
        return annualLeaveDays(years)
    }

    /** "YYYY-MM-DD" 문자열 기준 [earnedLeave] 편의 오버로드. */
    fun earnedLeave(firstWorkDate: String, asOf: String): Int {
        val d = parseDate(asOf) ?: return 0
        return earnedLeave(firstWorkDate, d)
    }

    /** 1년차 이후 연차 부여 기준일 (1년차 20일 · 3년차 21일 · … · 11년차 25일). */
    data class AnnualGrant(val completedYears: Int, val date: LocalDate, val days: Int)

    fun annualGrants(firstWorkDate: String): List<AnnualGrant> {
        val base = parseDate(firstWorkDate) ?: return emptyList()
        val out = ArrayList<AnnualGrant>()
        var prev = 0
        for (y in 1..11) {
            val days = annualLeaveDays(y)
            if (days > prev) {
                out.add(AnnualGrant(y, base.plusYears(y.toLong()), days))
                prev = days
            }
        }
        return out
    }
}

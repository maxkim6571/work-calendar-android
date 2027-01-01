package com.taehyeon.workcalendar

import java.time.LocalDate
import java.time.YearMonth

/** 오늘 태스크 위젯 타임라인 한 줄. */
data class TodayTaskRow(
    val time: String,
    val name: String,
    val current: Boolean
)

/** 오늘 태스크 위젯에 그릴 데이터 (v1.2.7). */
data class TodayTaskWidgetData(
    val dateShort: String,
    val shiftText: String,
    val kindType: String,
    val timeline: List<TodayTaskRow>,
    val memoLine: String?,
    val hasTasks: Boolean,
    /** v1.0.2: 오늘 내 당일 직책 한 줄 (없으면 null) */
    val dutyLine: String? = null
)

/** 연차·병가 위젯에 그릴 데이터 (v1.2.7). */
data class LeaveWidgetData(
    val annualRemaining: String,
    val annualRemainingNegative: Boolean,
    val annualSub: String,
    val sickRemaining: Int,
    val sickRemainingNegative: Boolean,
    val sickSub: String,
    val todayLine: String,
    val monthOvertime: String,
    val monthOvertimeHours: Double
)

/**
 * 위젯 3종(월간 · 오늘 태스크 · 연차·병가) 렌더러가 쓰는 데이터 계산 (순수 Kotlin · JVM 테스트 대상).
 */
object WidgetData {

    /** "12/30 수" 형식의 짧은 날짜. */
    fun shortDate(d: LocalDate): String =
        "${d.monthValue}/${d.dayOfMonth} ${WorkCalendarLogic.DOW_KR[WorkCalendarLogic.dowIndex(d)]}"

    /** 근무일은 "TPR근무 11:30~20:30" 처럼 괄호 없이, 나머지는 daySubText 그대로. */
    fun compactShiftText(day: DayInfo?): String {
        if (day == null || day.type.isBlank()) return "미정"
        val full = WorkCalendarLogic.daySubText(day)
        if (WorkCalendarLogic.isWork(day.type)) {
            val r = WorkCalendarLogic.rangeStartEnd(day.time)
            if (r != null && day.time != "하루종일") {
                val label = WorkStyle.displayLabel(day.type)
                return full.replaceFirst("$label(${day.time})", "$label ${r.start}~${r.end}")
            }
        }
        return full
    }

    fun buildTodayTask(today: LocalDate, day: DayInfo?, nowHM: String): TodayTaskWidgetData {
        val rows = ArrayList<TodayTaskRow>()
        for (t in day?.tasks ?: emptyList()) {
            val r = WorkCalendarLogic.rangeStartEnd(t.time)
            if (r == null) {
                rows.add(TodayTaskRow(t.time, t.name, false))
            } else {
                val cur = r.start <= nowHM && nowHM < r.end
                rows.add(TodayTaskRow("${r.start}~${r.end}", t.name, cur))
            }
        }
        rows.sortBy { row ->
            val start = row.time.substringBefore("~").trim()
            WorkCalendarLogic.toMin(start) ?: 9999
        }
        return TodayTaskWidgetData(
            dateShort = shortDate(today),
            shiftText = compactShiftText(day),
            kindType = day?.type.orEmpty(),
            timeline = rows,
            memoLine = MemoJson.oneLine(day?.memo),
            hasTasks = rows.isNotEmpty(),
            dutyLine = DutyMatcher.summary(day?.duties ?: emptyList()).ifBlank { null }
        )
    }

    fun buildLeave(leave: LeaveSettings, days: Map<String, DayInfo>, today: LocalDate): LeaveWidgetData {
        val ym = YearMonth.of(today.year, today.monthValue)
        val go = ym.atEndOfMonth().toString()
        val autoEarned = WorkCalendarLogic.earnedLeave(leave.firstWorkDate, go)
        val earned = leave.manualAccrued ?: autoEarned
        var usedDays = 0.0
        var usedSick = 0
        var overtimeThisMonth = 0.0
        val prefix = WorkCalendarLogic.monthPrefix(today.year, today.monthValue)
        for ((ds, d) in days) {
            if (ds <= go) {
                usedDays += WorkCalendarLogic.leaveDaysOf(d)
                if (d.type == "병가") usedSick++
            }
            if (ds.startsWith(prefix)) overtimeThisMonth += WorkCalendarLogic.overtimeHoursOf(d)
        }
        val remain = earned - usedDays
        val remainSick = leave.sickAllowance - usedSick
        val todayDay = days[today.toString()]
        return LeaveWidgetData(
            annualRemaining = WorkCalendarLogic.formatLeaveBalance(remain),
            annualRemainingNegative = remain < 0,
            annualSub = "발생 ${earned}일 · 사용 ${WorkCalendarLogic.formatLeaveBalance(usedDays)}",
            sickRemaining = remainSick,
            sickRemainingNegative = remainSick < 0,
            sickSub = "사용 ${usedSick}일 · 연 ${leave.sickAllowance}일",
            todayLine = "오늘 ${compactShiftText(todayDay)}",
            monthOvertime = "연장 ${WorkCalendarLogic.formatHoursCompact(overtimeThisMonth)}",
            monthOvertimeHours = overtimeThisMonth
        )
    }
}

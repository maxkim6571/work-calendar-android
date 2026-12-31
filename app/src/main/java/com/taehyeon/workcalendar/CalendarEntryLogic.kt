package com.taehyeon.workcalendar

import java.time.LocalDate

/**
 * v1.3.1: 위젯 탭 → 앱 진입 · 자정 경계 · 한 화면 핏(셀 높이)에 관한 순수 계산 로직.
 *
 * - 위젯 3종(월간 달력 · 오늘 태스크 · 연차·병가)을 누르면 [EXTRA_OPEN_TODAY_CALENDAR]가 실려
 *   MainActivity 로 들어옵니다. 그러면 열려 있던 시트를 닫고 오늘 월 · 오늘 날짜 · 스크롤 맨 위로 초기화합니다.
 * - 앱이 백그라운드에 있는 동안 자정이 지나면 들고 있던 today 캐시가 전날에 머무르므로
 *   [refreshOnDateBoundary] 로 새 날짜(오늘 월·오늘 날짜)를 계산해 돌려줍니다.
 * - 달력 격자의 셀 높이는 화면에 실제로 주어진 높이와 그 달의 주 수(4·5·6주)로 계산해
 *   "월 헤더 + 달력 한 달"이 한 화면 안에 위·아래 잘림 없이 들어오도록 합니다.
 */
object CalendarEntryLogic {

    /** 위젯 클릭 Intent에 실리는 extra 키. 값이 true면 "오늘 달력 화면으로 열기" 요청입니다. */
    const val EXTRA_OPEN_TODAY_CALENDAR = "com.taehyeon.workcalendar.extra.OPEN_TODAY_CALENDAR"

    /** 달력 화면이 보고 있는 날짜 상태(오늘 포커스 + 보고 있는 연·월). */
    data class CalendarViewState(
        val today: LocalDate,
        val viewYear: Int,
        val viewMonth: Int
    )

    /** now(실제 오늘) 기준의 기본 상태 — 오늘 날짜, 오늘 월. */
    fun todayState(now: LocalDate): CalendarViewState =
        CalendarViewState(now, now.year, now.monthValue)

    /**
     * 자정 경계 갱신: 앱이 들고 있던 today 캐시(storedToday)가 실제 오늘(now)와 다르면
     * 오늘 월·오늘 날짜 상태를 돌려주고, 같으면 null(변경 없음)을 돌려줍니다.
     */
    fun refreshOnDateBoundary(storedToday: LocalDate, now: LocalDate): CalendarViewState? =
        if (storedToday != now) todayState(now) else null

    /** 위젯 진입 extra 값이 "오늘 달력으로 열기" 요청인지. null/false 는 요청 아님. */
    fun isOpenTodayCalendarRequest(extraValue: Boolean?): Boolean = extraValue == true

    /** 일요일 시작 달력에서 그 달이 차지하는 주 수(4·5·6주). */
    fun weekRows(year: Int, month: Int): Int {
        val first = LocalDate.of(year, month, 1)
        val startDow = first.dayOfWeek.value % 7 // 일요일 = 0
        return (startDow + first.lengthOfMonth() + 6) / 7
    }

    /**
     * 화면에 주어진 달력 격자 가용 높이(px)와 주 수(rows)에 맞는 셀 높이(px).
     *  - 셀 사이 gapPx * (rows - 1) 을 뺀 나머지를 rows 로 나눕니다.
     *  - 가용 높이가 부족하면 minCellPx(가독 하한), 넘치면 maxCellPx(기존 최대 높이)로 보정합니다.
     */
    fun fitCellHeightPx(
        availableGridHeightPx: Int,
        rows: Int,
        gapPx: Float,
        minCellPx: Int,
        maxCellPx: Int
    ): Int {
        val r = rows.coerceAtLeast(1)
        val usable = availableGridHeightPx - gapPx * (r - 1)
        if (usable <= 0f) return minCellPx
        val raw = (usable / r).toInt()
        return raw.coerceIn(minCellPx, maxCellPx)
    }
}

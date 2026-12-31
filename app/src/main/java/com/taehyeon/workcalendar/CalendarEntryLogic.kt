package com.taehyeon.workcalendar

import java.time.LocalDate

/**
 * v1.3.1~v1.3.2: 위젯 탭 → 앱 진입 · 자정 경계 · 한 화면 핏(셀 높이 · 시스템 바 인셋 보정)에 관한 순수 계산 로직.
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

    // ── v1.3.2: Android 15 edge-to-edge 시스템 바 인셋 보정 ──

    /**
     * v1.3.2: 시스템 바(상태바·내비게이션 바) 인셋을 ScrollView 패딩으로 직접 넣어야 하는지.
     *
     * targetSdk 35 + Android 15(API 35)+ 에서는 edge-to-edge 가 강제되어 액티비티의 루트(ScrollView)가
     * 상태바·내비게이션 바 밑까지 차지합니다. 이때만 [visibleViewportHeightPx] 로 보이는 높이를 계산하고
     * ScrollView 에 인셋 패딩을 넣습니다. Android 14 이하에서는 시스템이 이미 창을 인셋 안에 배치하므로
     * 패딩을 더하지 않습니다(이중 여백 방지).
     */
    fun needsManualSystemBarInsets(sdkInt: Int): Boolean = sdkInt >= 35

    /**
     * v1.3.2: 실제로 보이는 뷰포트 높이(px) = ScrollView 높이 − 위 패딩(상태바 인셋) − 아래 패딩(내비게이션 바 인셋).
     * v1.3.1 은 ScrollView.height(상태바·내비게이션 바까지 포함한 전체 창 높이)를 그대로 썼기 때문에
     * 그만큼 달력이 아래로 넘쳐 마지막 주가 시스템 바에 가렸습니다.
     */
    fun visibleViewportHeightPx(scrollHeightPx: Int, paddingTopPx: Int, paddingBottomPx: Int): Int =
        scrollHeightPx - paddingTopPx - paddingBottomPx

    /**
     * v1.3.2: ScrollView 내용 좌표에서 달력 격자 윗면까지의 거리(px).
     *
     * 내용 좌표 0 은 (뷰포트 위 + ScrollView 위 패딩) − scrollY 위치이므로:
     *   content = (gridTopInWindow − scrollTopInWindow) − scrollPaddingTopPx + scrollY
     * scrollY 가 얼마든 이 값은 스크롤과 무관한 고정값이 됩니다(스크롤 위치가 달력 셀 높이를 흔들지 않음).
     */
    fun gridTopInContentPx(
        gridTopInWindow: Int,
        scrollTopInWindow: Int,
        scrollPaddingTopPx: Int,
        scrollY: Int
    ): Int = (gridTopInWindow - scrollTopInWindow) - scrollPaddingTopPx + scrollY

    /**
     * v1.3.2: 달력 격자에 쓸 수 있는 높이(px) = 보이는 뷰포트 − 격자 윗면까지의 거리 − 안전 여유.
     */
    fun availableGridHeightPx(visibleViewportPx: Int, gridTopInContentPx: Int, safetyMarginPx: Int): Int =
        visibleViewportPx - gridTopInContentPx - safetyMarginPx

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

package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.3.1~v1.3.2 JVM 단위 테스트:
 *  - 위젯 진입(EXTRA_OPEN_TODAY_CALENDAR) 시 오늘 월 · 오늘 날짜로 리셋되는 순수 로직
 *  - 자정 경계(today 캐시 갱신)에서 오늘 포커스가 새 날짜로 넘어가는 로직
 *  - 주 수(4·5·6주)별 한 화면 핏 셀 높이 계산
 *  - v1.3.2: Android 15 edge-to-edge 상태바·내비게이션 바 인셋 보정(보이는 뷰포트·격자 윗면 좌표·가용 높이)
 */
class CalendarEntryLogicTest {

    // ── 1. 위젯 진입 extra ──

    @Test
    fun extraKey_isNonBlankAndNamespaced() {
        assertTrue(CalendarEntryLogic.EXTRA_OPEN_TODAY_CALENDAR.isNotBlank())
        assertTrue(CalendarEntryLogic.EXTRA_OPEN_TODAY_CALENDAR.startsWith("com.taehyeon.workcalendar"))
    }

    @Test
    fun isOpenTodayCalendarRequest_onlyTrueIsRequest() {
        assertTrue(CalendarEntryLogic.isOpenTodayCalendarRequest(true))
        assertFalse(CalendarEntryLogic.isOpenTodayCalendarRequest(false))
        assertFalse(CalendarEntryLogic.isOpenTodayCalendarRequest(null))
    }

    // ── 2. 위젯 진입 · 자정 경계 오늘 포커스 ──

    @Test
    fun todayState_usesNowDateAndMonth() {
        val s = CalendarEntryLogic.todayState(LocalDate.of(2026, 12, 31))
        assertEquals(LocalDate.of(2026, 12, 31), s.today)
        assertEquals(2026, s.viewYear)
        assertEquals(12, s.viewMonth)
    }

    @Test
    fun refreshOnDateBoundary_sameDay_returnsNull() {
        assertNull(
            CalendarEntryLogic.refreshOnDateBoundary(
                LocalDate.of(2026, 12, 31),
                LocalDate.of(2026, 12, 31)
            )
        )
    }

    @Test
    fun refreshOnDateBoundary_nextDay_movesTodayFocusAndMonth() {
        val s = CalendarEntryLogic.refreshOnDateBoundary(
            LocalDate.of(2026, 12, 31),
            LocalDate.of(2027, 1, 1)
        )
        assertNotNull(s)
        assertEquals(LocalDate.of(2027, 1, 1), s!!.today)
        assertEquals(2027, s.viewYear)
        assertEquals(1, s.viewMonth)
    }

    @Test
    fun refreshOnDateBoundary_staleCacheFromPreviousMonth_resetsToTodayMonth() {
        // 앱이 백그라운드에 오래 있었을 때(전날/전달 캐시)도 실제 오늘의 달로 돌아옵니다.
        val s = CalendarEntryLogic.refreshOnDateBoundary(
            LocalDate.of(2026, 11, 30),
            LocalDate.of(2026, 12, 31)
        )
        assertEquals(LocalDate.of(2026, 12, 31), s!!.today)
        assertEquals(12, s.viewMonth)
    }

    // ── 3. 월별 주 수 (4·5·6주) ──

    @Test
    fun weekRows_matchesCalendarRows() {
        assertEquals(5, CalendarEntryLogic.weekRows(2026, 12)) // 화요일 시작 · 31일 → 5주
        assertEquals(6, CalendarEntryLogic.weekRows(2027, 1))  // 금요일 시작 · 31일 → 6주
        assertEquals(5, CalendarEntryLogic.weekRows(2027, 2))  // 월요일 시작 · 28일 → 5주
        assertEquals(4, CalendarEntryLogic.weekRows(2026, 2))  // 일요일 시작 · 28일 → 4주
        assertEquals(5, CalendarEntryLogic.weekRows(2027, 3))  // 월요일 시작 · 31일 → 5주
    }

    // ── 4. 한 화면 핏 셀 높이 계산 ──

    @Test
    fun fitCellHeight_fiveRowMonth_fillsAvailableHeightWithoutOverflow() {
        // 사용자 폰과 비슷한 조건: 격자 가용 높이 551dp × density 3 = 1653px, gap 3dp=9px, min 76dp=228px, max 112dp=336px
        val cell = CalendarEntryLogic.fitCellHeightPx(1653, 5, 9f, 228, 336)
        assertEquals(323, cell)
        val gridH = cell * 5 + (9f * 4).toInt()
        assertTrue("5주 달력이 가용 높이 안에 들어와야 합니다: $gridH <= 1653", gridH <= 1653)
        assertTrue("기존 최대 높이(112dp=336px)를 넘지 않아야 합니다", cell <= 336)
        assertTrue("가독 하한(76dp=228px) 이상이어야 합니다", cell >= 228)
    }

    @Test
    fun fitCellHeight_sixRowMonth_isCompactButReadable() {
        val cell = CalendarEntryLogic.fitCellHeightPx(1653, 6, 9f, 228, 336)
        assertEquals(268, cell)
        val gridH = cell * 6 + (9f * 5).toInt()
        assertTrue("6주 달력도 가용 높이 안에 들어와야 합니다: $gridH <= 1653", gridH <= 1653)
        assertTrue("5주보다 셀이 낮아야 합니다", cell < CalendarEntryLogic.fitCellHeightPx(1653, 5, 9f, 228, 336))
        assertTrue("가독 하한 이상이어야 합니다", cell >= 228)
    }

    @Test
    fun fitCellHeight_largeScreen_capsAtMaximumHeight() {
        val cell = CalendarEntryLogic.fitCellHeightPx(2400, 4, 9f, 228, 336)
        assertEquals(336, cell)
    }

    @Test
    fun fitCellHeight_shortScreen_clampsAtReadableMinimum() {
        val cell = CalendarEntryLogic.fitCellHeightPx(700, 6, 9f, 228, 336)
        assertEquals(228, cell)
    }

    @Test
    fun fitCellHeight_nonPositiveAvailable_returnsMinimum() {
        assertEquals(228, CalendarEntryLogic.fitCellHeightPx(0, 5, 9f, 228, 336))
        assertEquals(228, CalendarEntryLogic.fitCellHeightPx(-100, 5, 9f, 228, 336))
    }

    @Test
    fun fitCellHeight_zeroRows_doesNotCrash() {
        assertEquals(336, CalendarEntryLogic.fitCellHeightPx(2000, 0, 9f, 228, 336))
    }

    // ── 5. v1.3.2: Android 15 edge-to-edge 시스템 바 인셋 보정 ──

    @Test
    fun needsManualSystemBarInsets_onlyAndroid15AndAbove() {
        assertTrue(CalendarEntryLogic.needsManualSystemBarInsets(35))
        assertTrue(CalendarEntryLogic.needsManualSystemBarInsets(36))
        assertFalse(CalendarEntryLogic.needsManualSystemBarInsets(34))
        assertFalse(CalendarEntryLogic.needsManualSystemBarInsets(26))
    }

    @Test
    fun visibleViewportHeightPx_excludesStatusAndNavigationBarPadding() {
        // 사용자 폰 실측: 전체 창 2280px, 상태바 인셋 121px(≈44dp), 내비게이션 바 인셋 116px(≈42dp), density 2.76
        assertEquals(2043, CalendarEntryLogic.visibleViewportHeightPx(2280, 121, 116))
        assertEquals(2280, CalendarEntryLogic.visibleViewportHeightPx(2280, 0, 0))
    }

    @Test
    fun gridTopInContentPx_subtractsScrollPaddingAndIsStableAcrossScroll() {
        // 스크롤 전: 격자 윗면이 창 좌표 844px, ScrollView 위 패딩 121px → 내용 좌표 723px
        assertEquals(723, CalendarEntryLogic.gridTopInContentPx(844, 0, 121, 0))
        // 80px 스크롤한 상태(창 좌표 764px, scrollY 80)에서도 내용 좌표는 그대로 723px
        assertEquals(723, CalendarEntryLogic.gridTopInContentPx(764, 0, 121, 80))
        // ScrollView 자체가 창에서 30px 아래에 있는 경우도 동일
        assertEquals(723, CalendarEntryLogic.gridTopInContentPx(30 + 844, 30, 121, 0))
    }

    @Test
    fun availableGridHeightPx_isVisibleViewportMinusOffsetAndSafetyMargin() {
        val viewport = CalendarEntryLogic.visibleViewportHeightPx(2280, 121, 116)
        assertEquals(1281, CalendarEntryLogic.availableGridHeightPx(viewport, 723, 39))
        assertTrue(CalendarEntryLogic.availableGridHeightPx(viewport, 2100, 39) < 0)
    }

    @Test
    fun v131Formula_withoutInsets_overflowedBySystemBars() {
        // v1.3.1 은 ScrollView.height(2280px, 전체 창)를 뷰포트로 쓰고 격자 윗면(844px, 창 좌표)을 그대로 뺐습니다.
        val oldAvailable = 2280 - 844 - 39
        assertEquals(1397, oldAvailable)
        // 실제로 보이는 내용 영역은 2043px 이므로, 격자 윗면(723) + 옛 가용 높이(1397) = 2120px → 77px 넘침(내비게이션 바에 가림)
        val visibleViewport = CalendarEntryLogic.visibleViewportHeightPx(2280, 121, 116)
        assertTrue(723 + oldAvailable > visibleViewport)
        assertEquals(2120 - visibleViewport, 723 + oldAvailable - visibleViewport)

        // v1.3.2: 인셋을 뺀 보이는 뷰포트(2043px)에서 계산 → 1281px → 격자 아랫면 723 + 1281 = 2004 ≤ 2043 (한 화면에 쏙)
        val gridTop = CalendarEntryLogic.gridTopInContentPx(844, 0, 121, 0)
        val newAvailable = CalendarEntryLogic.availableGridHeightPx(visibleViewport, gridTop, 39)
        assertEquals(1281, newAvailable)
        assertTrue(gridTop + newAvailable <= visibleViewport)
    }

    @Test
    fun deviceFit_fiveRowMonth_2026_12_fitsOneScreen() {
        // 사용자 폰 실측 조건 (density 2.76): 보이는 뷰포트 2043px(≈740dp), 격자 윗면 723px(≈262dp), 안전 여유 14dp=39px
        val gap = 8f // 3dp
        val minCell = (64 * 2.76f).toInt() // 176px
        val maxCell = (112 * 2.76f).toInt() // 309px
        val viewport = CalendarEntryLogic.visibleViewportHeightPx(2280, 121, 116)
        val available = CalendarEntryLogic.availableGridHeightPx(viewport, 723, 39)
        val cell = CalendarEntryLogic.fitCellHeightPx(available, 5, gap, minCell, maxCell)
        val gridH = cell * 5 + (gap * 4).toInt()
        println("5주(2026-12): available=$available cell=$cell(${cell / 2.76f}dp) gridH=$gridH bottom=${723 + gridH} / viewport=$viewport")
        assertEquals(249, cell)
        assertTrue("5주 격자가 보이는 영역을 넘으면 안 됩니다: ${723 + gridH} <= $viewport", 723 + gridH <= viewport)
        assertTrue("셀은 가독 하한 64dp(176px) 이상", cell >= minCell)
    }

    @Test
    fun deviceFit_sixRowMonth_2027_01_fitsOneScreen() {
        val gap = 8f
        val minCell = (64 * 2.76f).toInt() // 176px
        val maxCell = (112 * 2.76f).toInt() // 309px
        val viewport = CalendarEntryLogic.visibleViewportHeightPx(2280, 121, 116)
        val available = CalendarEntryLogic.availableGridHeightPx(viewport, 723, 39)
        val cell = CalendarEntryLogic.fitCellHeightPx(available, 6, gap, minCell, maxCell)
        val gridH = cell * 6 + (gap * 5).toInt()
        println("6주(2027-01): available=$available cell=$cell(${cell / 2.76f}dp) gridH=$gridH bottom=${723 + gridH} / viewport=$viewport")
        assertEquals(206, cell)
        assertTrue("6주 격자가 보이는 영역을 넘으면 안 됩니다: ${723 + gridH} <= $viewport", 723 + gridH <= viewport)
        assertTrue("셀은 가독 하한 64dp(176px) 이상 — 미니 컴팩트 모드", cell >= minCell)
        assertEquals(6, CalendarEntryLogic.weekRows(2027, 1))
    }

    @Test
    fun fitCellHeight_usesLower64dpFloorForTightScreens() {
        // 6주가 64dp(176px) 하한에 닿는 짧은 화면: 6행 가용 1150px → (1150-40)/6 = 185px(67dp) → 들어옴
        val minCell = (64 * 2.76f).toInt()
        val maxCell = (112 * 2.76f).toInt()
        val cell = CalendarEntryLogic.fitCellHeightPx(1150, 6, 8f, minCell, maxCell)
        assertEquals(185, cell)
        assertTrue(cell * 6 + 40 <= 1150)
        // 그보다 더 짧으면 76dp 가 아니라 64dp 하한에서 멈춥니다.
        val floored = CalendarEntryLogic.fitCellHeightPx(900, 6, 8f, minCell, maxCell)
        assertEquals(176, floored)
        assertTrue(floored < (76 * 2.76f).toInt())
    }
}

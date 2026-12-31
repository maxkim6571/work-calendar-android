package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.3.1 JVM 단위 테스트:
 *  - 위젯 진입(EXTRA_OPEN_TODAY_CALENDAR) 시 오늘 월 · 오늘 날짜로 리셋되는 순수 로직
 *  - 자정 경계(today 캐시 갱신)에서 오늘 포커스가 새 날짜로 넘어가는 로직
 *  - 주 수(4·5·6주)별 한 화면 핏 셀 높이 계산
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
}

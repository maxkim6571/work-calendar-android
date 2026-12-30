package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * v1.2.2 이케아코리아 연차 규정 JVM 단위 테스트.
 *  - 1년 미만(0~11개월): 한 달 개근마다 1일, 최대 11일
 *  - 1년 이상: 연 20일, 최초 1년 초과 후 매 2년마다 +1일, 최대 25일
 *  - 입사(첫 근무일) 2026-12-01 기준
 */
class WorkCalendarLogicTest {

    private val hire = "2026-12-01"

    private fun on(y: Int, m: Int, d: Int): Int =
        WorkCalendarLogic.earnedLeave(hire, LocalDate.of(y, m, d))

    /** 그 달 말일 기준 발생 일수 */
    private fun monthEnd(y: Int, m: Int): Int =
        on(y, m, YearMonth.of(y, m).lengthOfMonth())

    @Test
    fun firstYearMonthlyAccrual_0to11() {
        // 2026-12: 입사한 달은 아직 0일
        assertEquals(0, on(2026, 12, 1))
        assertEquals(0, monthEnd(2026, 12))
        // 2027-01: 1일 (1개월째)
        assertEquals(1, on(2027, 1, 1))
        assertEquals(1, monthEnd(2027, 1))
        // 2027-02: 2일 ...
        assertEquals(2, monthEnd(2027, 2))
        // 2027-11: 11일 (11개월째, 첫 1년 월차 최대)
        assertEquals(11, on(2027, 11, 1))
        assertEquals(11, monthEnd(2027, 11))
    }

    @Test
    fun ikeaAnnualRule_anniversaryAndMonthEnd() {
        // 2027-12: 1년차 도래 → 20일
        assertEquals(20, on(2027, 12, 1))
        assertEquals(20, monthEnd(2027, 12))
        // 2028-12: 2년차 → 20일
        assertEquals(20, on(2028, 12, 1))
        assertEquals(20, monthEnd(2028, 12))
        // 2029-12: 3년차 → 21일
        assertEquals(21, on(2029, 12, 1))
        assertEquals(21, monthEnd(2029, 12))
        // 2031-12: 5년차 → 22일
        assertEquals(22, on(2031, 12, 1))
        assertEquals(22, monthEnd(2031, 12))
        // 2033-12: 7년차 → 23일
        assertEquals(23, on(2033, 12, 1))
        assertEquals(23, monthEnd(2033, 12))
        // 2035-12: 9년차 → 24일
        assertEquals(24, on(2035, 12, 1))
        assertEquals(24, monthEnd(2035, 12))
        // 2037-12: 11년차 → 25일 (최대)
        assertEquals(25, on(2037, 12, 1))
        assertEquals(25, monthEnd(2037, 12))
        // 2040-12: 최대 25일 유지
        assertEquals(25, on(2040, 12, 1))
        assertEquals(25, monthEnd(2040, 12))
    }

    @Test
    fun annualDaysByCompletedYears_1to12() {
        val expected = mapOf(
            0 to 0, 1 to 20, 2 to 20, 3 to 21, 4 to 21, 5 to 22, 6 to 22,
            7 to 23, 8 to 23, 9 to 24, 10 to 24, 11 to 25, 12 to 25, 20 to 25
        )
        for ((years, days) in expected) {
            assertEquals("completedYears=$years", days, WorkCalendarLogic.annualLeaveDays(years))
        }
    }

    @Test
    fun dayBeforeFirstAnniversary_still11Days() {
        // 2027-11-30: 아직 1년 미만 → 월차 11일
        assertEquals(11, on(2027, 11, 30))
        // 2027-12-01: 만 1년 → 20일
        assertEquals(20, on(2027, 12, 1))
    }

    @Test
    fun midMonthHire_anniversaryFollowsHireDay() {
        val midHire = "2026-12-15"
        // 2027-11-14: 10일 → 2027-11-15에 11개월째 도래해 11일 (첫 1년 월차 최대)
        assertEquals(10, WorkCalendarLogic.earnedLeave(midHire, LocalDate.of(2027, 11, 14)))
        assertEquals(11, WorkCalendarLogic.earnedLeave(midHire, LocalDate.of(2027, 11, 15)))
        assertEquals(11, WorkCalendarLogic.earnedLeave(midHire, LocalDate.of(2027, 11, 30)))
        // 2027-12-14: 아직 만 1년 전날 → 월차 11일 유지, 2027-12-15 만 1년 → 20일
        assertEquals(11, WorkCalendarLogic.earnedLeave(midHire, LocalDate.of(2027, 12, 14)))
        assertEquals(20, WorkCalendarLogic.earnedLeave(midHire, LocalDate.of(2027, 12, 15)))
    }

    @Test
    fun beforeFirstWorkDate_isZero() {
        assertEquals(0, WorkCalendarLogic.earnedLeave(hire, LocalDate.of(2026, 11, 30)))
        assertEquals(0, WorkCalendarLogic.earnedLeave(hire, "2026-12-01"))
        assertEquals(0, WorkCalendarLogic.earnedLeave("not-a-date", "2027-12-31"))
    }

    @Test
    fun stringOverloadMatchesLocalDate() {
        assertEquals(20, WorkCalendarLogic.earnedLeave(hire, "2027-12-31"))
        assertEquals(11, WorkCalendarLogic.earnedLeave(hire, "2027-11-30"))
    }

    @Test
    fun firstYearAccrualDates_unchanged() {
        val dates = WorkCalendarLogic.accruals(hire)
        assertEquals(11, dates.size)
        assertEquals(LocalDate.of(2027, 1, 1), dates[0])
        assertEquals(LocalDate.of(2027, 11, 1), dates[10])
    }

    @Test
    fun annualGrantMilestones() {
        val grants = WorkCalendarLogic.annualGrants(hire)
        val expected = listOf(
            Triple(1, LocalDate.of(2027, 12, 1), 20),
            Triple(3, LocalDate.of(2029, 12, 1), 21),
            Triple(5, LocalDate.of(2031, 12, 1), 22),
            Triple(7, LocalDate.of(2033, 12, 1), 23),
            Triple(9, LocalDate.of(2035, 12, 1), 24),
            Triple(11, LocalDate.of(2037, 12, 1), 25)
        )
        assertEquals(expected.size, grants.size)
        for ((i, e) in expected.withIndex()) {
            assertEquals(e.first, grants[i].completedYears)
            assertEquals(e.second, grants[i].date)
            assertEquals(e.third, grants[i].days)
        }
    }
}

package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.2.6 시간단위 연차 (1일 = 8시간) · 근무일 부분 연차(시간대) · 연장근무 · 비비드 색상 JVM 단위 테스트.
 */
class LeaveOvertimeTest {

    @Test
    fun formatLeaveBalance_integerDays() {
        assertEquals("0일", WorkCalendarLogic.formatLeaveBalance(0.0))
        assertEquals("20일", WorkCalendarLogic.formatLeaveBalance(20.0))
        assertEquals("1일", WorkCalendarLogic.formatLeaveBalance(1.0))
        assertEquals("25일", WorkCalendarLogic.formatLeaveBalance(25.0))
    }

    @Test
    fun formatLeaveBalance_fractionalDaysInHours() {
        assertEquals("19일 4시간", WorkCalendarLogic.formatLeaveBalance(19.5))
        assertEquals("19일 6시간", WorkCalendarLogic.formatLeaveBalance(19.75))
        assertEquals("19일 7시간", WorkCalendarLogic.formatLeaveBalance(19.0 + 7.0 / 8.0))
        assertEquals("4시간", WorkCalendarLogic.formatLeaveBalance(0.5))
        assertEquals("-4시간", WorkCalendarLogic.formatLeaveBalance(-0.5))
    }

    @Test
    fun legacyLeaveNull_meansFullDay8Hours() {
        val legacy = DayInfo(type = "연차", time = "하루종일")
        assertEquals(8.0, WorkCalendarLogic.leaveHoursOf(legacy), 0.0001)
        assertEquals(1.0, WorkCalendarLogic.leaveDaysOf(legacy), 0.0001)
        assertEquals(
            "연차(하루종일)",
            WorkCalendarLogic.shiftText(legacy.type, legacy.time, legacy.leaveHours, legacy.leaveStart, legacy.leaveEnd)
        )
        assertEquals("8시간(1일)", WorkCalendarLogic.leaveUsageText(legacy))
    }

    @Test
    fun leaveHours_halfDayAndCustomHours() {
        val half = DayInfo(type = "연차", time = "하루종일", leaveHours = 4.0)
        assertEquals(4.0, WorkCalendarLogic.leaveHoursOf(half), 0.0001)
        assertEquals(0.5, WorkCalendarLogic.leaveDaysOf(half), 0.0001)
        assertEquals("연차 4시간(반차)", WorkCalendarLogic.shiftText("연차", "하루종일", 4.0))
        assertEquals("4시간(반차)", WorkCalendarLogic.leaveUsageText(half))

        val three = DayInfo(type = "연차", time = "하루종일", leaveHours = 3.0)
        assertEquals("연차 3시간", WorkCalendarLogic.shiftText("연차", "하루종일", 3.0))
        assertEquals("3시간", WorkCalendarLogic.leaveUsageText(three))

        val full = DayInfo(type = "연차", time = "하루종일", leaveHours = 8.0)
        assertEquals("연차(하루종일)", WorkCalendarLogic.shiftText("연차", "하루종일", 8.0))
        assertEquals("8시간(1일)", WorkCalendarLogic.leaveUsageText(full))
    }

    @Test
    fun leaveTimeRange_1730to2030_is3Hours() {
        assertEquals(3.0, WorkCalendarLogic.hoursBetween("17:30", "20:30")!!, 0.0001)
        assertEquals(1.0, WorkCalendarLogic.hoursBetween("11:30", "12:30")!!, 0.0001)
        assertNull(WorkCalendarLogic.hoursBetween("20:30", "17:30"))
        assertNull(WorkCalendarLogic.hoursBetween("bad", "20:30"))

        val d = DayInfo(type = "연차", time = "하루종일", leaveHours = 3.0, leaveStart = "17:30", leaveEnd = "20:30")
        assertEquals(3.0, WorkCalendarLogic.leaveHoursOf(d), 0.0001)
        assertEquals(
            "연차 17:30~20:30 (3시간)",
            WorkCalendarLogic.shiftText(d.type, d.time, d.leaveHours, d.leaveStart, d.leaveEnd)
        )
        assertEquals("17:30~20:30 (3시간)", WorkCalendarLogic.leaveUsageText(d))

        // leaveHours 없이 시간대만 있어도 3시간으로 자동 계산
        val onlyRange = DayInfo(type = "연차", time = "하루종일", leaveStart = "17:30", leaveEnd = "20:30")
        assertEquals(3.0, WorkCalendarLogic.leaveHoursOf(onlyRange), 0.0001)
        assertEquals("17:30~20:30 (3시간)", WorkCalendarLogic.leaveUsageText(onlyRange))
        assertEquals(3.0 / 8.0, WorkCalendarLogic.leaveDaysOf(onlyRange), 0.0001)
    }

    @Test
    fun workDayWithPartialLeave_keepsWorkAndComputesLeave() {
        val d = DayInfo(
            type = "TPR근무",
            time = "11:30~20:30",
            leaveHours = 3.0,
            leaveStart = "17:30",
            leaveEnd = "20:30"
        )
        assertTrue(WorkCalendarLogic.isWork(d.type))
        assertEquals("TPR근무", d.type)
        assertEquals("11:30~20:30", d.time)
        assertEquals(3.0, WorkCalendarLogic.leaveHoursOf(d), 0.0001)
        assertEquals(3.0 / 8.0, WorkCalendarLogic.leaveDaysOf(d), 0.0001)
        assertTrue(WorkCalendarLogic.isPartialLeave(d))
        assertEquals("TPR근무(11:30~20:30) · 연차 17:30~20:30 (3시간)", WorkCalendarLogic.daySubText(d))

        // copy(저장·보존)해도 근무와 부분 연차 정보가 그대로 유지됩니다.
        val copied = d.copy(userEdited = true, original = DayRef("TPR근무", "11:30~20:30"))
        assertEquals(d.type, copied.type)
        assertEquals(d.time, copied.time)
        assertEquals(d.leaveHours, copied.leaveHours)
        assertEquals(d.leaveStart, copied.leaveStart)
        assertEquals(d.leaveEnd, copied.leaveEnd)
        assertEquals("TPR근무(11:30~20:30) · 연차 17:30~20:30 (3시간)", WorkCalendarLogic.daySubText(copied))
    }

    @Test
    fun usedAndRemainingLeaveDays_timeBased() {
        val days = listOf(
            DayInfo(type = "연차", time = "하루종일"),                                        // 8h = 1일
            DayInfo(type = "연차", time = "하루종일", leaveHours = 4.0),                     // 0.5일
            DayInfo(type = "TPR근무", time = "11:30~20:30", leaveHours = 3.0,
                leaveStart = "17:30", leaveEnd = "20:30"),                                    // 3/8일
            DayInfo(type = "OFF", time = "하루종일"),
            DayInfo(type = "병가", time = "하루종일")
        )
        assertEquals(1.0 + 0.5 + 0.375, WorkCalendarLogic.usedLeaveDays(days), 0.0001)
        val remain = WorkCalendarLogic.remainingLeaveDays(20.0, days)
        assertEquals(18.125, remain, 0.0001)
        assertEquals("18일 1시간", WorkCalendarLogic.formatLeaveBalance(remain))
    }

    @Test
    fun overtimeAggregation_workDayAndStandalone() {
        val workWithOt = DayInfo(type = "TPR근무", time = "11:30~20:30", overtimeHours = 1.5)
        val standalone = DayInfo(type = "연장근무", time = "하루종일", overtimeHours = 2.0)
        val off = DayInfo(type = "OFF", time = "하루종일")

        assertEquals(1.5, WorkCalendarLogic.overtimeHoursOf(workWithOt), 0.0001)
        assertEquals(2.0, WorkCalendarLogic.overtimeHoursOf(standalone), 0.0001)
        assertEquals(0.0, WorkCalendarLogic.overtimeHoursOf(off), 0.0001)
        assertEquals(3.5, WorkCalendarLogic.totalOvertimeHours(listOf(workWithOt, standalone, off)), 0.0001)
        assertEquals("3시간 30분", WorkCalendarLogic.formatHoursKorean(3.5))
        assertEquals("3.5h", WorkCalendarLogic.formatHoursCompact(3.5))
        assertEquals("2h", WorkCalendarLogic.formatHoursCompact(2.0))
        assertTrue(WorkCalendarLogic.hasOvertime(workWithOt))
        assertTrue(WorkCalendarLogic.hasOvertime(standalone))
        assertFalse(WorkCalendarLogic.hasOvertime(off))
        assertTrue(WorkCalendarLogic.isOvertime(standalone.type))
        assertFalse(WorkCalendarLogic.isOvertime("TPR근무"))
    }

    @Test
    fun badgeKinds_replacedWorkWithOvertime_butCalendarSyncWorkStillWorks() {
        assertTrue(WorkCalendarLogic.KINDS.contains("연장근무"))
        assertFalse(WorkCalendarLogic.KINDS.contains("근무"))
        assertEquals(8, WorkCalendarLogic.KINDS.size)
        // v1.2.3 이전 사용자가 바꾼 「근무」 색·이름 설정을 불러올 수 있도록 STYLE_KINDS에는 남아 있습니다.
        assertTrue(WorkCalendarLogic.STYLE_KINDS.contains("연장근무"))
        assertTrue(WorkCalendarLogic.STYLE_KINDS.contains("근무"))

        // 구글 캘린더 동기화의 일반 "근무" 분류·표시는 그대로 동작합니다.
        assertEquals("근무", CalendarShiftParser.classify("FO Out Co-worker 스케줄"))
        assertEquals("TPR근무", CalendarShiftParser.classify("TPR 11:30"))
        assertTrue(WorkCalendarLogic.isWork("근무"))
        assertTrue(WorkCalendarLogic.isWork("TPR근무"))
        assertTrue(WorkCalendarLogic.isWork("1층근무"))
        assertTrue(WorkCalendarLogic.isWork("백룸근무"))
        assertNotNull(WcColors.kind("연장근무"))
        assertNotNull(WcColors.kind("근무"))
        assertNotNull(WcColors.DEFAULT_PRESET_ID["연장근무"])
        assertEquals(
            WcColors.defaultKind("연장근무"),
            WcColors.preset(WcColors.DEFAULT_PRESET_ID["연장근무"])!!.colors
        )

        // 표시 이름 변경이 연장근무에도 적용됩니다.
        WorkStyle.setLabelsForTest(mapOf("연장근무" to "추가근무"))
        assertEquals("추가근무", WorkStyle.displayLabel("연장근무"))
        WorkStyle.resetForTest()
        assertEquals("연장근무", WorkStyle.displayLabel("연장근무"))
    }

    @Test
    fun calendarParser_timeText_unchanged() {
        assertEquals("하루종일", CalendarShiftParser.timeText("연차", true, null, null))
        assertEquals("하루종일", CalendarShiftParser.timeText("병가", true, null, null))
        assertEquals("11:30~20:30", CalendarShiftParser.timeText("TPR근무", false, 11 * 60 + 30, 20 * 60 + 30))
    }

    @Test
    fun weekdayWorkWithoutLeave_isNotPartial() {
        val plain = DayInfo(type = "1층근무", time = "12:30~21:30")
        assertFalse(WorkCalendarLogic.isPartialLeave(plain))
        assertFalse(WorkCalendarLogic.hasLeave(plain))
        assertEquals(0.0, WorkCalendarLogic.leaveHoursOf(plain), 0.0001)
        assertEquals("1층근무(12:30~21:30)", WorkCalendarLogic.daySubText(plain))
    }
}

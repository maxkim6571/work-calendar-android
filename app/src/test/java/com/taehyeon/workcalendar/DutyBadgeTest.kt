package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.0.3 JVM 단위 테스트 — 월간 달력 날짜 칸 `Duty` 배지 표시 조건 · 라벨 · 자리 선택.
 *
 * 실제 직책 문구는 익명 예시(`TPR Duty` 등)만 사용합니다.
 */
class DutyBadgeTest {

    private fun duty(role: String = "TPR Duty", time: String = "13-19") =
        PersonalDuty(role = role, time = time, section = "Transport Room")

    private fun workDay(vararg duties: PersonalDuty) = DayInfo(
        type = "TPR근무",
        time = "13:00~21:30",
        duties = duties.toList()
    )

    // ── 1. 표시 조건 ──

    @Test
    fun shouldShow_falseForEmptyDate() {
        assertFalse(DutyBadgeLogic.shouldShow(null))
    }

    @Test
    fun shouldShow_falseWhenNoDuties() {
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = "TPR근무", time = "13:00~21:30")))
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = "1층근무", time = "11:30~20:30", duties = emptyList())))
    }

    @Test
    fun shouldShow_falseForOffDayEvenIfDutiesExist() {
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = "OFF", duties = listOf(duty()))))
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = " off ", duties = listOf(duty()))))
    }

    @Test
    fun shouldShow_falseForBlankTypeEvenIfDutiesExist() {
        // 구분이 비어 있는 날은 "빈 날짜"로 보고 표시하지 않습니다.
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = "", duties = listOf(duty()))))
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = "   ", duties = listOf(duty()))))
    }

    @Test
    fun shouldShow_trueForWorkDayWithDuties() {
        assertTrue(DutyBadgeLogic.shouldShow(workDay(duty())))
        assertTrue(DutyBadgeLogic.shouldShow(DayInfo(type = "1층근무", duties = listOf(duty()))))
        assertTrue(DutyBadgeLogic.shouldShow(DayInfo(type = "백룸근무", duties = listOf(duty(role = "Backroom Duty", time = "14-20")))))
        assertTrue(DutyBadgeLogic.shouldShow(DayInfo(type = "근무", duties = listOf(duty()))))
        assertTrue(DutyBadgeLogic.shouldShow(DayInfo(type = "특근", duties = listOf(duty()))))
    }

    @Test
    fun shouldShow_trueWithMultipleDuties() {
        val day = workDay(duty(), duty(role = "Roll-call notetaker", time = ""))
        assertTrue(DutyBadgeLogic.shouldShow(day))
    }

    @Test
    fun shouldShow_trueEvenWhenDutyHasNoTime() {
        assertTrue(DutyBadgeLogic.shouldShow(workDay(duty(role = "Roll-call notetaker", time = ""))))
    }

    // ── 2. 라벨 ──

    @Test
    fun labelFor_returnsDutyOnlyWhenShown() {
        assertEquals("Duty", DutyBadgeLogic.labelFor(workDay(duty())))
        assertEquals("Duty", DutyBadgeLogic.FULL_LABEL)
        assertNull(DutyBadgeLogic.labelFor(null))
        assertNull(DutyBadgeLogic.labelFor(DayInfo(type = "TPR근무")))
        assertNull(DutyBadgeLogic.labelFor(DayInfo(type = "OFF", duties = listOf(duty()))))
        assertNull(DutyBadgeLogic.labelFor(DayInfo(type = "", duties = listOf(duty()))))
    }

    // ── 3. 자리 선택 ──

    // 사용자 폰 기준: full = 62px, compact = 28px, dot = 14px 정도로 가정
    private val full = 62f
    private val compact = 28f
    private val dot = 14f

    @Test
    fun choose_fullBadgeOnDateRowWhenSpaceIsEnough() {
        val p = DutyBadgeLogic.choose(
            dateRowSpacePx = 80f,
            secondRowSpacePx = 120f,
            fullBadgeWidthPx = full,
            compactBadgeWidthPx = compact,
            dotDiameterPx = dot
        )
        assertNotNull(p)
        assertEquals("Duty", p!!.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, p.row)
        assertFalse(p.dotOnly)
    }

    @Test
    fun choose_exactFitCountsAsFitting() {
        val p = DutyBadgeLogic.choose(full, full, full, compact, dot)
        assertEquals(DutyBadgeLogic.Placement("Duty", DutyBadgeLogic.ROW_DATE), p)
        val c = DutyBadgeLogic.choose(compact, compact, full, compact, dot)
        assertEquals(DutyBadgeLogic.Placement("D", DutyBadgeLogic.ROW_DATE), c)
    }

    @Test
    fun choose_compactChipOnDateRowWhenFullLabelDoesNotFit() {
        // 2자리 날짜 · 좁은 폰: 날짜 줄 남은 폭 40px → `Duty`(62px)는 안 들어가고 `D`(28px)는 들어감
        val p = DutyBadgeLogic.choose(40f, 120f, full, compact, dot)
        assertEquals("D", p!!.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, p.row)
        assertFalse(p.dotOnly)
        assertEquals("D", DutyBadgeLogic.COMPACT_LABEL)
    }

    @Test
    fun choose_fullBadgeMovesToSecondRowWhenDateRowIsFull() {
        // 오늘 칸(날짜 배지 + `오늘` 필)처럼 날짜 줄이 꽉 찬 경우 → 아래 줄 오른쪽에 `Duty`
        val p = DutyBadgeLogic.choose(3f, 120f, full, compact, dot)
        assertEquals("Duty", p!!.label)
        assertEquals(DutyBadgeLogic.ROW_SECOND, p.row)
        assertFalse(p.dotOnly)
    }

    @Test
    fun choose_compactChipOnSecondRowWhenHolidayTakesSpace() {
        // 아래 줄에 공휴일 이름이 있어 남은 폭 40px → 소형 칩 `D`
        val p = DutyBadgeLogic.choose(0f, 40f, full, compact, dot)
        assertEquals("D", p!!.label)
        assertEquals(DutyBadgeLogic.ROW_SECOND, p.row)
        assertFalse(p.dotOnly)
    }

    @Test
    fun choose_dotFallbackWhenNoRoomForText() {
        // 날짜 줄 0px · 아래 줄 20px(공휴일 이름이 넓음) → 글자 칩은 안 들어가고 점(14px)만 아래 줄에
        val p = DutyBadgeLogic.choose(0f, 20f, full, compact, dot)
        assertNotNull(p)
        assertTrue(p!!.dotOnly)
        assertEquals(DutyBadgeLogic.ROW_SECOND, p.row)
        assertEquals("", p.label)

        // 점은 날짜 줄에 들어가면 날짜 줄을 먼저 씁니다.
        val d = DutyBadgeLogic.choose(16f, 0f, full, compact, dot)
        assertNotNull(d)
        assertTrue(d!!.dotOnly)
        assertEquals(DutyBadgeLogic.ROW_DATE, d!!.row)
    }

    @Test
    fun choose_returnsNullWhenEvenDotDoesNotFit() {
        assertNull(DutyBadgeLogic.choose(0f, 0f, full, compact, dot))
        assertNull(DutyBadgeLogic.choose(dot - 1f, dot - 1f, full, compact, dot))
    }

    @Test
    fun choose_prefersDateRowFullOverSecondRowFull() {
        val p = DutyBadgeLogic.choose(80f, 120f, full, compact, dot)
        assertEquals(DutyBadgeLogic.ROW_DATE, p!!.row)
        assertEquals("Duty", p.label)
    }

    @Test
    fun choose_prefersCompactOnDateRowOverFullOnSecondRow() {
        val p = DutyBadgeLogic.choose(40f, 120f, full, compact, dot)
        assertEquals(DutyBadgeLogic.ROW_DATE, p!!.row)
        assertEquals("D", p.label)
    }
}

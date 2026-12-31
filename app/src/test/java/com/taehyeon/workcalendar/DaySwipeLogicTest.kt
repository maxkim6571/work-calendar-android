package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.3.7: 일별 상세 시트 좌우 스와이프(전날·다음날 이동) 순수 로직 JVM 단위 테스트.
 */
class DaySwipeLogicTest {

    private val slop = 24f          // 일반적인 8dp * 3배율 touchSlop(px)
    private val minDist = 192f      // 64dp * 3
    private val flickMin = 72f      // 24dp * 3
    private val flickVel = 1800f    // 600dp/s * 3

    private fun resolve(dx: Float, dy: Float, vx: Float = 0f): Int =
        DaySwipeLogic.resolveSwipe(dx, dy, vx, slop, minDist, flickMin, flickVel)

    // ── 날짜 이동 ──

    @Test
    fun shiftDate_nextAndPrevDay() {
        assertEquals("2027-01-01", DaySwipeLogic.shiftDate("2026-12-31", 1))
        assertEquals("2026-12-30", DaySwipeLogic.shiftDate("2026-12-31", -1))
        assertEquals("2026-12-02", DaySwipeLogic.shiftDate("2026-12-01", 1))
        assertEquals("2026-11-30", DaySwipeLogic.shiftDate("2026-12-01", -1))
    }

    @Test
    fun shiftDate_crossesYearAndMonthBoundaries() {
        // 12월 31일 → 1월 1일 (다음날)
        assertEquals("2027-01-01", DaySwipeLogic.shiftDate("2026-12-31", DaySwipeLogic.NEXT_DAY))
        // 1월 1일 → 12월 31일 (전날)
        assertEquals("2026-12-31", DaySwipeLogic.shiftDate("2027-01-01", DaySwipeLogic.PREV_DAY))
        // 월 말 → 다음 달 1일
        assertEquals("2027-03-01", DaySwipeLogic.shiftDate("2027-02-28", 1))
        // 윤년 2월 29일
        assertEquals("2028-02-29", DaySwipeLogic.shiftDate("2028-02-28", 1))
        assertEquals("2028-03-01", DaySwipeLogic.shiftDate("2028-02-29", 1))
    }

    @Test
    fun shiftDate_invalidInputReturnsNull() {
        assertNull(DaySwipeLogic.shiftDate("", 1))
        assertNull(DaySwipeLogic.shiftDate("2026-13-01", 1))
        assertNull(DaySwipeLogic.shiftDate("not-a-date", 1))
    }

    @Test
    fun monthOf_detectsMonthBoundarySync() {
        assertEquals(Pair(2026, 12), DaySwipeLogic.monthOf("2026-12-31"))
        assertEquals(Pair(2027, 1), DaySwipeLogic.monthOf("2027-01-01"))
        val before = DaySwipeLogic.monthOf("2026-12-31")
        val after = DaySwipeLogic.monthOf(DaySwipeLogic.shiftDate("2026-12-31", 1)!!)
        assertTrue(before != after)
        assertNull(DaySwipeLogic.monthOf("bad"))
    }

    // ── 제스처 판정 ──

    @Test
    fun horizontalIntent_requiresDistanceAndRatio() {
        // 수평 우선: |dx| > touchSlop*2 이고 |dx| > |dy|*1.5
        assertTrue(DaySwipeLogic.isHorizontalIntent(-120f, 30f, slop))
        assertTrue(DaySwipeLogic.isHorizontalIntent(120f, -30f, slop))
        // touchSlop*2 이하(48px)는 아직 가로 제스처 아님
        assertFalse(DaySwipeLogic.isHorizontalIntent(48f, 0f, slop))
        assertFalse(DaySwipeLogic.isHorizontalIntent(-47f, 0f, slop))
        // 대각선(45°)은 가로 우선 아님
        assertFalse(DaySwipeLogic.isHorizontalIntent(100f, 100f, slop))
        // 정확히 1.5배 경계는 통과하지 못함
        assertFalse(DaySwipeLogic.isHorizontalIntent(150f, 100f, slop))
        // 세로 이동
        assertFalse(DaySwipeLogic.isHorizontalIntent(-40f, 160f, slop))
    }

    @Test
    fun verticalIntent_takesOverForScroll() {
        assertTrue(DaySwipeLogic.isVerticalIntent(10f, 80f, slop))
        assertFalse(DaySwipeLogic.isVerticalIntent(10f, 20f, slop))
        assertFalse(DaySwipeLogic.isVerticalIntent(0f, -24f, slop))
        assertFalse(DaySwipeLogic.isVerticalIntent(100f, 80f, slop))
    }

    @Test
    fun resolveSwipe_leftGoesNext_day_rightGoesPrev() {
        // 왼쪽으로 충분히 밀기 → 다음날
        assertEquals(DaySwipeLogic.NEXT_DAY, resolve(-220f, 20f))
        // 오른쪽으로 충분히 밀기 → 전날
        assertEquals(DaySwipeLogic.PREV_DAY, resolve(220f, -20f))
        // 위아래 흔들림이 섞여도 세로가 작으면 그대로 인정
        assertEquals(DaySwipeLogic.NEXT_DAY, resolve(-220f, 100f))
    }

    @Test
    fun resolveSwipe_ignoresVerticalOrShortSlowDrags() {
        // 세로 스크롤
        assertEquals(0, resolve(-50f, 260f))
        // 대각선
        assertEquals(0, resolve(-200f, 180f))
        // 짧고 느린 드래그 (최소 거리 미만, 튕김 아님)
        assertEquals(0, resolve(-120f, 0f, 300f))
        // 이동 거리 0
        assertEquals(0, resolve(0f, 0f, -5000f))
    }

    @Test
    fun resolveSwipe_fastFlickAcceptedEvenWhenShort() {
        // 짧아도 빠르게 왼쪽으로 튕기면 다음날
        assertEquals(DaySwipeLogic.NEXT_DAY, resolve(-90f, 10f, -2200f))
        // 짧아도 빠르게 오른쪽으로 튕기면 전날
        assertEquals(DaySwipeLogic.PREV_DAY, resolve(90f, -10f, 2200f))
        // 속도가 이동 방향과 반대면 튕김으로 보지 않음
        assertEquals(0, resolve(-90f, 10f, 2200f))
        // 최소 튕김 거리 미만이면 속도가 빨라도 무시
        assertEquals(0, resolve(-60f, 0f, -5000f))
    }

    @Test
    fun resolveSwipe_boundaryAtMinDistance() {
        // 정확히 최소 거리(>=)면 이동 인정
        assertEquals(DaySwipeLogic.NEXT_DAY, resolve(-192f, 0f, 0f))
        // 1px 부족 + 느린 속도면 무시
        assertEquals(0, resolve(-191f, 0f, 0f))
        // 정확히 1.5배 비율은 기울어진 제스처로 보고 무시
        assertEquals(0, resolve(-150f, 100f, 0f))
        // 비율을 넘고 최소 거리도 넘으면 인정
        assertEquals(DaySwipeLogic.NEXT_DAY, resolve(-200f, 100f, 0f))
    }

    // ── 탭 유지 ──

    @Test
    fun keepTab_preservesAllFourTabs() {
        for (t in listOf("tasks", "coworkers", "edit", "memo")) {
            assertEquals(t, DaySwipeLogic.keepTab(t))
        }
    }

    @Test
    fun keepTab_fallsBackToTasksForUnknown() {
        assertEquals("tasks", DaySwipeLogic.keepTab(null))
        assertEquals("tasks", DaySwipeLogic.keepTab(""))
        assertEquals("tasks", DaySwipeLogic.keepTab("unknown"))
        assertEquals(4, DaySwipeLogic.TABS.size)
    }
}

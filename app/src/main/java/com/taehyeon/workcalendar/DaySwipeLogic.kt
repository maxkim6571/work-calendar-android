package com.taehyeon.workcalendar

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max

/**
 * v1.3.7: 일별 상세 시트 좌우 스와이프(전날·다음날 이동)의 순수 판정 로직.
 * Android View와 분리해 JVM 단위 테스트로 검증합니다.
 *
 *  - 왼쪽으로 밀기(dx < 0)  → 다음날(+1일)
 *  - 오른쪽으로 밀기(dx > 0) → 전날(-1일)
 */
object DaySwipeLogic {

    /** 왼쪽으로 밀기 → 다음날(+1일) */
    const val NEXT_DAY = 1

    /** 오른쪽으로 밀기 → 전날(-1일) */
    const val PREV_DAY = -1

    /** 천천히 밀어도 이동으로 인정하는 최소 수평 이동거리 (dp) */
    const val MIN_DISTANCE_DP = 64f

    /** 짧고 빠르게 튕길 때 인정하는 최소 수평 이동거리 (dp) */
    const val FLICK_MIN_DISTANCE_DP = 24f

    /** 튕김으로 인정하는 최소 수평 속도 (dp/초) */
    const val FLICK_MIN_VELOCITY_DP = 600f

    /** 수평 우선 판정 배율 — |dx| > |dy| * 1.5 일 때만 가로 제스처로 봅니다. */
    const val HORIZONTAL_RATIO = 1.5f

    /** 상세 시트의 4개 탭 키 (순서 = 화면 표시 순서) */
    val TABS = listOf("tasks", "coworkers", "edit", "memo")

    /**
     * 가로 제스처 의도가 명확한지 판정합니다.
     * touchSlop의 2배를 넘으면서 세로 이동보다 1.5배 이상 커야 합니다.
     */
    fun isHorizontalIntent(dx: Float, dy: Float, touchSlopPx: Float): Boolean {
        val adx = abs(dx)
        val ady = abs(dy)
        return adx > touchSlopPx * 2f && adx > ady * HORIZONTAL_RATIO
    }

    /**
     * 세로 스크롤로 돌릴 의도인지 판정합니다.
     * 가로 의도가 아니고 세로 이동이 touchSlop을 넘으며 가로보다 클 때 true.
     */
    fun isVerticalIntent(dx: Float, dy: Float, touchSlopPx: Float): Boolean {
        val adx = abs(dx)
        val ady = abs(dy)
        return ady > touchSlopPx && ady > adx
    }

    /**
     * 손을 뗀 시점의 최종 스와이프 판정.
     *
     * - 가로 이동이 세로 이동의 1.5배를 넘지 않으면 무시합니다.
     * - [minDistancePx] 이상 밀었으면 이동, 그보다 짧아도 [touchSlopPx]의 2배·[flickMinDistancePx] 이상이면서
     *   [flickMinVelocityPx] 이상으로 같은 방향으로 튕겼으면 이동으로 인정합니다.
     *
     * @return [NEXT_DAY](+1) / [PREV_DAY](-1) / 0(무시)
     */
    fun resolveSwipe(
        dx: Float,
        dy: Float,
        velocityX: Float,
        touchSlopPx: Float,
        minDistancePx: Float,
        flickMinDistancePx: Float,
        flickMinVelocityPx: Float
    ): Int {
        val adx = abs(dx)
        val ady = abs(dy)
        if (adx <= 0f) return 0
        if (adx <= ady * HORIZONTAL_RATIO) return 0
        val farEnough = adx >= minDistancePx
        val minFlickPx = max(touchSlopPx * 2f, flickMinDistancePx)
        val flick = adx >= minFlickPx &&
            abs(velocityX) >= flickMinVelocityPx &&
            (velocityX < 0f) == (dx < 0f)
        if (!farEnough && !flick) return 0
        return if (dx < 0f) NEXT_DAY else PREV_DAY
    }

    /**
     * "yyyy-MM-dd" 날짜를 [deltaDays]일 이동한 문자열을 돌려줍니다.
     * 월·해 경계(12월 31일 → 1월 1일, 1월 1일 → 12월 31일)는 java.time 이 그대로 처리합니다.
     * 형식이 잘못되면 null.
     */
    fun shiftDate(ds: String, deltaDays: Int): String? =
        try {
            LocalDate.parse(ds).plusDays(deltaDays.toLong()).toString()
        } catch (_: Exception) {
            null
        }

    /** 날짜가 속한 (연도, 월) — 달력 표시 월 동기화 판정용. 형식이 잘못되면 null. */
    fun monthOf(ds: String): Pair<Int, Int>? =
        try {
            val d = LocalDate.parse(ds)
            d.year to d.monthValue
        } catch (_: Exception) {
            null
        }

    /** 스와이프 후에도 현재 보고 있던 활성 탭을 유지합니다. 알 수 없는 값이면 기본 탭("tasks")으로 보정. */
    fun keepTab(tab: String?): String = if (tab != null && tab in TABS) tab else TABS.first()
}

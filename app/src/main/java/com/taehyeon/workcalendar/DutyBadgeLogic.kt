package com.taehyeon.workcalendar

/**
 * v1.0.3: 월간 달력 날짜 칸의 `Duty` 배지 표시 조건 · 라벨 · 자리 선택 순수 로직 (JVM 단위 테스트 대상).
 *
 * - `DayInfo.duties`(엑셀 하단 직책 표에서 읽은 내 당일 직책)가 있는 근무일에만 배지를 표시합니다.
 * - `OFF` · 빈 날짜(저장된 근무 정보 없음 · 구분 없음) · `duties`가 비어 있는 날에는 표시하지 않습니다.
 * - 날짜 줄(날짜 숫자 오른쪽)에 `Duty` 가 들어갈 자리가 없으면 한 글자 소형 칩(`D`),
 *   그래도 안 되면 아래 공휴일 줄 오른쪽, 그것도 안 되면 작은 점으로 겹치지 않게 줄여 그립니다.
 */
object DutyBadgeLogic {

    const val FULL_LABEL = "Duty"
    const val COMPACT_LABEL = "D"

    /** 날짜 숫자와 같은 줄(오른쪽) */
    const val ROW_DATE = 0

    /** 날짜 줄 아래 공휴일 이름 옆 줄(오른쪽) */
    const val ROW_SECOND = 1

    /** 글자까지 들어가지 않을 때 대신 그리는 점 지름(dp) */
    const val DOT_DIAMETER_DP = 5f

    /** 배지 그리기 결과. dotOnly = true면 글자 없이 작은 점만 그립니다. */
    data class Placement(
        val label: String,
        val row: Int,
        val dotOnly: Boolean = false
    )

    /**
     * 이 날짜 칸에 Duty 배지를 표시할지.
     *  - 빈 날짜(null) · duties 없음 · OFF · 구분(type)이 비어 있는 날은 표시하지 않습니다.
     */
    fun shouldShow(day: DayInfo?): Boolean {
        if (day == null) return false
        if (day.duties.isEmpty()) return false
        val type = day.type.trim()
        if (type.isEmpty()) return false
        if (type.equals("OFF", ignoreCase = true)) return false
        return true
    }

    /** 칸에 표시할 배지 라벨. 표시하지 않는 날은 null. */
    fun labelFor(day: DayInfo?): String? = if (shouldShow(day)) FULL_LABEL else null

    /**
     * 남은 자리에 맞는 배지 모양·위치를 고릅니다.
     *
     * @param dateRowSpacePx 날짜 줄에서 날짜 숫자(오늘 배지 포함)와 부분 연차·연장 마커를 뺀 남은 폭(px)
     * @param secondRowSpacePx 아래 줄에서 공휴일 이름을 뺀 남은 폭(px)
     * @param fullBadgeWidthPx `Duty` 배지 전체 폭(글자 + 좌우 여백, px)
     * @param compactBadgeWidthPx `D` 소형 칩 전체 폭(px)
     * @param dotDiameterPx 글자까지 들어가지 않을 때 대신 그릴 점 지름(px)
     */
    fun choose(
        dateRowSpacePx: Float,
        secondRowSpacePx: Float,
        fullBadgeWidthPx: Float,
        compactBadgeWidthPx: Float,
        dotDiameterPx: Float
    ): Placement? {
        if (fullBadgeWidthPx <= dateRowSpacePx) return Placement(FULL_LABEL, ROW_DATE)
        if (compactBadgeWidthPx <= dateRowSpacePx) return Placement(COMPACT_LABEL, ROW_DATE)
        if (fullBadgeWidthPx <= secondRowSpacePx) return Placement(FULL_LABEL, ROW_SECOND)
        if (compactBadgeWidthPx <= secondRowSpacePx) return Placement(COMPACT_LABEL, ROW_SECOND)
        if (dotDiameterPx <= dateRowSpacePx) return Placement("", ROW_DATE, dotOnly = true)
        if (dotDiameterPx <= secondRowSpacePx) return Placement("", ROW_SECOND, dotOnly = true)
        return null
    }
}

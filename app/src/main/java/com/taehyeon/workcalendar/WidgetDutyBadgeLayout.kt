package com.taehyeon.workcalendar

import kotlin.math.abs

/**
 * v1.0.5: 월간 위젯(`WidgetCalendarRenderer`)의 직책 배지 배치 — Android 의존 없는 순수 Kotlin(JVM 단위 테스트 대상).
 *
 * 앱 안 달력(`CalendarGridView`)과 같은 `DutyBadgeLogic` · 같은 순서를 그대로 씁니다:
 *  날짜 줄 full(대표 라벨+`+N` → 대표 라벨) → 글자를 살짝 줄인 full(최소 4.5sp)
 *  → 날짜 줄 소형 칩(`D` · `B` · `R` · `RT`) → 아래 공휴일 줄 full → 아래 줄 소형 칩
 *  → 날짜 줄 점 → 아래 줄 점 → 생략
 *
 * 겹침 방지: 날짜 숫자 · 오늘 배지 · `오늘` 필 · 부분 연차/연장 마커 · 공휴일 이름이 끝나는 x 를
 * 입력으로 받아 그 오른쪽 남은 폭에만 배지를 놓습니다.
 */
object WidgetDutyBadgeLayout {

    /** 위젯 배지 기본 글자 크기 상한(sp) — 앱 안 달력과 같은 8sp 에서 시작해 칸 폭에 맞춰 줄입니다. */
    const val BASE_TEXT_SP = 8f

    /** 글자를 살짝 줄여서라도 대표 라벨 전체를 보여 줄 최소 글자 크기(sp) — 4.5sp */
    const val MIN_FULL_TEXT_SP = 4.5f

    /** 배지 좌우 여백(dp) */
    const val BADGE_PAD_X_DP = 2.2f

    /** 배지 위아래 여백(dp) — 배지 높이 = min(줄 높이, 글자 크기 + 2 × 이 값) */
    const val BADGE_PAD_Y_DP = 1.7f

    /**
     * 월간 위젯 달력 격자 치수 — 렌더러와 테스트·시뮬레이션이 같은 계산을 쓰도록 한 곳에 모읍니다.
     * 모든 값은 렌더러가 만든 Bitmap 의 실제 픽셀 기준입니다.
     */
    data class Geometry(val widthPx: Int, val heightPx: Int, val density: Float) {
        val wf: Float = widthPx.toFloat()
        val hf: Float = heightPx.toFloat()
        val pad: Float = wf * 0.018f
        val headerH: Float = maxOf(wf * 0.095f, density * 28f)
        val weekdayH: Float = wf * 0.056f
        val gridTop: Float = pad + headerH + weekdayH
        val gridH: Float = hf - gridTop - pad
        val rowH: Float = gridH / 6f
        val colW: Float = (wf - pad * 2f) / 7f
        val gap: Float = wf * 0.006f
        val cellPad: Float = colW * 0.065f
        val dateRowH: Float = minOf(rowH * 0.22f, colW * 0.36f)
        val dateSize: Float = minOf(colW * 0.25f, rowH * 0.24f)
        val holidayRowH: Float = minOf(rowH * 0.15f, colW * 0.22f)
        val holidaySize: Float = minOf(colW * 0.18f, holidayRowH * 0.85f)

        /** 위젯 배지 기본 글자 크기(px) — 칸 폭의 0.185배, 최대 8sp */
        val badgeBaseTextSize: Float = minOf(colW * 0.185f, density * BASE_TEXT_SP)
        val badgePadX: Float = density * BADGE_PAD_X_DP
        val badgePadY: Float = density * BADGE_PAD_Y_DP
        val badgeMinTextSize: Float = density * MIN_FULL_TEXT_SP
        val dotDiameter: Float = density * DutyBadgeLogic.DOT_DIAMETER_DP

        /** 배지 · 마커가 칸 테두리에 닿지 않도록 오른쪽에서 살짝 안쪽으로 들어온 폭 */
        val contentRightInset: Float = cellPad * 0.3f

        fun cellLeft(col: Int): Float = pad + col * colW + gap / 2f
        fun cellRight(col: Int): Float = pad + (col + 1) * colW - gap / 2f
        fun cellTop(row: Int): Float = gridTop + row * rowH + gap / 2f
        fun cellBottom(row: Int): Float = gridTop + (row + 1) * rowH - gap / 2f
        fun dateCy(row: Int): Float = cellTop(row) + cellPad + dateRowH * 0.42f
        fun holidayCy(row: Int): Float = cellTop(row) + cellPad + dateRowH + holidayRowH / 2f
        fun contentRight(col: Int): Float = cellRight(col) - contentRightInset
    }

    /** 오늘 칸의 노랑 `오늘` 필 한 개. 자리가 모자라면 null. */
    data class TodayPill(
        val leftX: Float,
        val rightX: Float,
        val heightPx: Float,
        val textSizePx: Float
    )

    /** 날짜 줄 왼쪽 요소(날짜 숫자 · 오늘 파란 배지 · `오늘` 필)의 가로 위치 계산 결과. */
    data class DateHeader(
        val numW: Float,
        /** 오늘 파란 배지의 왼쪽/오른쪽/높이 (오늘이 아니면 숫자를 감싸는 위치와 0 높이) */
        val badgeLeft: Float,
        val badgeRight: Float,
        val badgeHeight: Float,
        val pill: TodayPill?,
        /** 날짜 숫자 · 오늘 배지 · `오늘` 필까지 끝나는 x — 마커와 직책 배지는 이 오른쪽에만 놓습니다. */
        val dateRowEndX: Float
    )

    fun layoutDateHeader(
        geo: Geometry,
        left: Float,
        cellRight: Float,
        dayNum: String,
        isToday: Boolean,
        measureText: (text: String, textSizePx: Float) -> Float
    ): DateHeader {
        val numW = measureText(dayNum, geo.dateSize)
        if (!isToday) {
            return DateHeader(
                numW = numW,
                badgeLeft = left + geo.cellPad,
                badgeRight = left + geo.cellPad + numW,
                badgeHeight = 0f,
                pill = null,
                dateRowEndX = left + geo.cellPad + numW + geo.cellPad * 0.4f
            )
        }
        val badgePadX = geo.cellPad * 0.45f
        val badgeLeft = left + geo.cellPad
        val badgeRight = badgeLeft + numW + badgePadX * 2f
        val badgeHeight = minOf(geo.dateRowH, geo.dateSize * 1.5f)
        var dateRowEndX = badgeRight + geo.cellPad * 0.4f

        // "오늘" 배지: 노랑 필 + 파랑 글자 (자리가 모자라면 글자를 줄이고 그래도 안 되면 생략)
        var pill: TodayPill? = null
        val pillText = "오늘"
        var pillSize = geo.dateSize * 0.62f
        val minPill = geo.dateSize * 0.42f
        while (pillSize >= minPill) {
            val tw = measureText(pillText, pillSize)
            val pw = tw + geo.cellPad * 0.5f
            val ph = pillSize * 1.4f
            val px = badgeRight + geo.cellPad * 0.3f
            if (px + pw <= cellRight - geo.cellPad * 0.3f) {
                pill = TodayPill(px, px + pw, ph, pillSize)
                dateRowEndX = px + pw + geo.cellPad * 0.4f
                break
            }
            pillSize *= 0.9f
        }
        return DateHeader(numW, badgeLeft, badgeRight, badgeHeight, pill, dateRowEndX)
    }

    /** 날짜 줄 부분 연차(`연3h`) · 연장근무(`+2h`) 마커 한 건. */
    data class MarkerSpec(val text: String, val color: Int)

    /** 실제로 그릴 마커 한 개의 가로 위치. */
    data class MarkerRun(val text: String, val color: Int, val leftX: Float, val rightX: Float)

    data class MarkerLayout(val runs: List<MarkerRun>, val leftX: Float?, val textSizePx: Float)

    /** 날짜 줄 오른쪽부터 왼쪽으로 마커를 채웁니다. 날짜 숫자·오늘 배지 왼쪽으로는 넘어가지 않습니다. */
    fun layoutMarkers(
        geo: Geometry,
        cellRight: Float,
        dateRowEndX: Float,
        markers: List<MarkerSpec>,
        measureText: (text: String, textSizePx: Float) -> Float
    ): MarkerLayout {
        val markerSize = minOf(geo.colW * 0.17f, geo.density * 8f)
        var mx = cellRight - geo.cellPad * 0.6f
        val minX = dateRowEndX
        val runs = ArrayList<MarkerRun>()
        for (m in markers.reversed()) {
            val mw = measureText(m.text, markerSize)
            val x = mx - mw
            if (x >= minX) {
                runs.add(0, MarkerRun(m.text, m.color, x, x + mw))
                mx = x - geo.cellPad * 0.25f
            }
        }
        return MarkerLayout(runs, runs.firstOrNull()?.leftX, markerSize)
    }

    /** 공휴일 줄의 글자 크기(자동 축소 포함)와 글자가 끝나는 x. 공휴일이 없으면 빈 줄의 왼쪽 기준만 돌려줍니다. */
    data class HolidayRow(val textEndX: Float, val textSizePx: Float)

    fun layoutHolidayRow(
        geo: Geometry,
        left: Float,
        cellRight: Float,
        holiday: String?,
        measureText: (text: String, textSizePx: Float) -> Float
    ): HolidayRow {
        if (holiday.isNullOrBlank()) return HolidayRow(left + geo.cellPad, 0f)
        val maxW = (cellRight - left) - geo.cellPad * 2f
        val size = fitSize(holiday, geo.holidaySize, geo.density * 4.5f, maxW, measureText)
        return HolidayRow(left + geo.cellPad + measureText(holiday, size), size)
    }

    /** 글자가 maxWidth 안에 들어오도록 startPx 에서 최소 minPx 까지 비례 축소한 글자 크기. */
    fun fitSize(
        text: String,
        startPx: Float,
        minPx: Float,
        maxWidth: Float,
        measureText: (text: String, textSizePx: Float) -> Float
    ): Float {
        if (startPx <= 0f || maxWidth <= 0f) return minPx
        val w = measureText(text, startPx)
        if (w <= maxWidth || w <= 0f) return startPx
        return maxOf(minPx, startPx * maxWidth / w)
    }

    /**
     * 직책 배지 그리기 결과.
     *  - [row]: [DutyBadgeLogic.ROW_DATE] 또는 [DutyBadgeLogic.ROW_SECOND]
     *  - [dotOnly]: 글자 없이 [dotDiameter] 크기의 점만 그림
     *  - [textSizePx] · [badgeWidthPx] · [badgeHeightPx]: 실제로 그릴 배지 크기(px)
     */
    data class Plan(
        val label: String,
        val row: Int,
        val dotOnly: Boolean,
        val textSizePx: Float,
        val badgeWidthPx: Float,
        val badgeHeightPx: Float
    )

    private data class Variant(val label: String, val textSizePx: Float, val widthPx: Float)

    /**
     * 남은 자리에 맞는 직책 배지 모양·줄·크기를 고릅니다.
     *
     * @param dateRowSpacePx 날짜 줄에서 날짜 숫자(오늘 배지·`오늘` 필·마커 포함)를 뺀 남은 폭(px)
     * @param secondRowSpacePx 아래 공휴일 줄에서 공휴일 이름을 뺀 남은 폭(px)
     */
    fun plan(
        geo: Geometry,
        badge: DutyBadgeLogic.Badge,
        extra: Int,
        dateRowSpacePx: Float,
        secondRowSpacePx: Float,
        measureText: (text: String, textSizePx: Float) -> Float
    ): Plan? {
        val base = geo.badgeBaseTextSize
        val padX = geo.badgePadX
        val minText = geo.badgeMinTextSize
        val primaryTextW = measureText(badge.label, base).coerceAtLeast(1f)
        val compactBadgeW = measureText(badge.compact, base) + padX

        // 전체(full) 라벨 후보: 대표 라벨+개수(넓음) → 대표 라벨 → (자리가 모자라면) 글자를 살짝 줄인 대표 라벨
        val variants = ArrayList<Variant>()
        val candidates = ArrayList<String>()
        val withExtra = DutyBadgeLogic.labelWithExtra(badge, extra)
        if (withExtra != badge.label) candidates.add(withExtra)
        candidates.add(badge.label)
        val maxSpace = maxOf(dateRowSpacePx, secondRowSpacePx)
        for (cand in candidates) {
            val w = measureText(cand, base) + padX
            if (w <= maxSpace) variants.add(Variant(cand, base, w))
        }
        // 글자를 살짝 줄여서라도(최소 4.5sp) 대표 라벨 전체를 넣을 수 있으면 소형 칩보다 그쪽을 먼저 그립니다.
        val eps = geo.density * 0.05f
        for (space in floatArrayOf(dateRowSpacePx, secondRowSpacePx)) {
            val availTextW = space - padX - geo.density * 0.5f
            if (availTextW <= 0f) continue
            val fitted = (base * availTextW / primaryTextW).coerceAtMost(base)
            if (fitted < minText || fitted >= base - eps) continue
            if (variants.any { it.label == badge.label && abs(it.textSizePx - fitted) < eps }) continue
            variants.add(Variant(badge.label, fitted, primaryTextW * fitted / base + padX))
        }

        val place = DutyBadgeLogic.chooseFrom(
            dateRowSpacePx = dateRowSpacePx,
            secondRowSpacePx = secondRowSpacePx,
            fullVariants = variants.map { DutyBadgeLogic.Variant(it.label, it.widthPx) },
            compactLabel = badge.compact,
            compactBadgeWidthPx = compactBadgeW,
            dotDiameterPx = geo.dotDiameter
        ) ?: return null

        if (place.dotOnly) {
            return Plan("", place.row, dotOnly = true, geo.badgeBaseTextSize, geo.dotDiameter, geo.dotDiameter)
        }
        // ★ 같은 라벨의 full 후보가 기본 크기 · 줄인 크기로 둘 다 있을 수 있으므로
        //   chooseFrom 이 실제로 고른 줄의 남은 폭 안에 들어가는 첫 후보(목록 순서 그대로)를 찾습니다.
        //   (라벨만으로 찾으면 기본 크기를 골라 칸 밖으로 넘칠 수 있습니다.)
        val rowSpace = if (place.row == DutyBadgeLogic.ROW_DATE) dateRowSpacePx else secondRowSpacePx
        val variant = if (place.label == badge.compact && place.label != badge.label) {
            null
        } else {
            variants.firstOrNull { it.label == place.label && it.widthPx <= rowSpace + 0.01f }
                ?: variants.firstOrNull { it.label == place.label }
        }
        val textSize = variant?.textSizePx ?: base
        val bw = variant?.widthPx ?: compactBadgeW
        val rowH = if (place.row == DutyBadgeLogic.ROW_DATE) geo.dateRowH else geo.holidayRowH
        val bh = minOf(rowH, textSize + geo.badgePadY * 2f)
        return Plan(place.label, place.row, dotOnly = false, textSize, bw, bh)
    }

    /**
     * 한 날짜 칸의 직책 배지 배치를 계산합니다 — 렌더러와 단위 테스트·시뮬레이션이 함께 쓰는 진입점.
     *  - [dayInfo]가 null · OFF · 직책 없음이면 null
     *  - [holiday]는 공휴일 이름(없으면 null/빈 문자열), [isToday]면 오늘 배지·`오늘` 필·마커까지 반영
     *  - [markers]에 부분 연차·연장 마커가 있으면 날짜 줄 오른쪽에서 그 왼쪽으로 배지 자리를 비켜 줍니다
     */
    fun planForCell(
        geo: Geometry,
        col: Int,
        dayNum: String,
        isToday: Boolean,
        holiday: String?,
        dayInfo: DayInfo?,
        markers: List<MarkerSpec>,
        measureText: (text: String, textSizePx: Float) -> Float
    ): Plan? {
        val badge = DutyBadgeLogic.primaryBadge(dayInfo) ?: return null
        val left = geo.cellLeft(col)
        val right = geo.cellRight(col)
        val header = layoutDateHeader(geo, left, right, dayNum, isToday, measureText)
        val markerLayout = if (markers.isEmpty()) {
            MarkerLayout(emptyList(), null, 0f)
        } else {
            layoutMarkers(geo, right, header.dateRowEndX, markers, measureText)
        }
        val holidayRow = layoutHolidayRow(geo, left, right, holiday, measureText)
        val rowRight = if (markerLayout.leftX != null) markerLayout.leftX - geo.cellPad * 0.5f
        else right - geo.contentRightInset
        val dateRowSpace = rowRight - header.dateRowEndX - geo.cellPad * 0.5f
        val secondRowSpace = (right - geo.contentRightInset) - holidayRow.textEndX - geo.cellPad * 0.35f
        return plan(
            geo = geo,
            badge = badge,
            extra = DutyBadgeLogic.extraCount(dayInfo),
            dateRowSpacePx = dateRowSpace,
            secondRowSpacePx = secondRowSpace,
            measureText = measureText
        )
    }
}

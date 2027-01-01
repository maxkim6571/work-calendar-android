package com.taehyeon.workcalendar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * 한 달 달력 격자(7열, 5~6주)를 Canvas로 직접 그리는 View.
 * RemoteViews 중첩 제한 없이 휴일·연한 색 블록·두 줄 시간·오늘 테두리를
 * Muse 스크린샷과 같은 모양으로 그립니다.
 */
class CalendarGridView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onDateClick: ((String) -> Unit)? = null

    private var year: Int = 2026
    private var month: Int = 12
    private var today: LocalDate = LocalDate.now()
    private var days: Map<String, DayInfo> = emptyMap()
    private var holidays: Map<String, String> = emptyMap()

    private val density = resources.displayMetrics.density
    private val gapPx = dp(3f)
    private val cellPad = dp(5f)
    private var cellHeightPx = dp(88f)
    private var rows = 5
    // v1.3.1: MainActivity가 화면(뷰포트)에서 달력 격자에 쓸 수 있는 실제 높이(px)를 넘겨줍니다.
    // 0이면 예전처럼 화면 높이에서 대략 치수를 빼는 방식으로 계산합니다.
    private var availableHeightPx: Int = 0
    private val cellRects = ArrayList<RectF>()
    private val cellDates = ArrayList<String>()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // ── 가로 스와이프 / 세로 스크롤 제스처 판정 (v1.2.1) ──
    // 가로로 넘기려는데 손가락이 미세하게 위아래로 흔들릴 때 바깥 ScrollView가
    // 세로 스크롤로 가로채는 현상을 막기 위해, 가로 의도가 판정되면
    // requestDisallowInterceptTouchEvent(true)로 조상 ScrollView의 가로채기를 차단합니다.
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var gestureDecided = false
    private var isHorizontalSwipe = false
    private var movedBeyondSlop = false
    private val boldTypeface = Typeface.create("sans-serif", Typeface.BOLD)
    private val normalTypeface = Typeface.create("sans-serif", Typeface.NORMAL)

    // v1.2.7: 달력 배경 설정 — "pattern"(기본 달력 워터마크) / "none"(순백) / "photo"(내 사진) + 투명도 5~40%
    private var bgMode: String = BackgroundSettings.MODE_PATTERN
    private var bgOpacity: Int = BackgroundSettings.DEFAULT_OPACITY
    private var bgPhoto: Bitmap? = null

    /** 설정 시트에서 배경을 바꾸면 즉시 달력에 반영합니다. */
    fun setBackgroundConfig(mode: String, opacity: Int, photo: Bitmap?) {
        bgMode = BackgroundSettings.normalizeMode(mode)
        bgOpacity = BackgroundSettings.clampOpacity(opacity)
        bgPhoto = photo
        invalidate()
    }

    init {
        isClickable = true
        isFocusable = true
    }

    /**
     * v1.3.1~v1.3.2: 한 화면 핏(fit-to-screen) — 화면 안에서 달력 격자에 쓸 수 있는 높이를 알려 줍니다.
     * 주 수(4·5·6주)에 맞춰 셀 높이를 다시 계산해 화면 밖으로 잘리지 않게 합니다.
     */
    fun setAvailableHeight(px: Int) {
        if (px <= 0) return
        if (Math.abs(px - availableHeightPx) <= 1) return
        availableHeightPx = px
        val before = cellHeightPx
        computeGeometry()
        if (width > 0) buildCells(width)
        // v1.3.2: 클램프로 셀 높이가 그대로면 requestLayout 을 하지 않아 레이아웃 루프를 막습니다.
        if (cellHeightPx != before) requestLayout()
        invalidate()
    }

    fun setData(
        year: Int,
        month: Int,
        today: LocalDate,
        days: Map<String, DayInfo>,
        holidays: Map<String, String>
    ) {
        this.year = year
        this.month = month
        this.today = today
        this.days = days
        this.holidays = holidays
        computeGeometry()
        if (width > 0) buildCells(width)
        requestLayout()
        invalidate()
    }

    private fun dp(v: Float): Float = v * density

    private fun computeGeometry() {
        val first = LocalDate.of(year, month, 1)
        val startDow = first.dayOfWeek.value % 7
        val len = first.lengthOfMonth()
        rows = ceil((startDow + len) / 7.0).toInt()
        val minPx = dp(MIN_CELL_HEIGHT_DP)
        val maxPx = dp(MAX_CELL_HEIGHT_DP)
        cellHeightPx = if (availableHeightPx > 0) {
            // v1.3.1: 실제 뷰포트 높이 기준 — 5주/6주 모두 월 헤더 + 달력 한 달이 한 화면에 들어오게
            CalendarEntryLogic.fitCellHeightPx(availableHeightPx, rows, gapPx, minPx.toInt(), maxPx.toInt()).toFloat()
        } else {
            val screenHdp = resources.displayMetrics.heightPixels / density
            val ideal = (screenHdp - 250f) / rows
            dp(ideal.coerceIn(MIN_CELL_HEIGHT_DP, MAX_CELL_HEIGHT_DP))
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val totalH = (cellHeightPx * rows + gapPx * (rows - 1)).toInt() + 1
        setMeasuredDimension(width, resolveSize(totalH, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        buildCells(w)
    }

    private fun buildCells(width: Int) {
        cellRects.clear()
        cellDates.clear()
        if (width <= 0) return
        val colW = (width - gapPx * 6f) / 7f
        val first = LocalDate.of(year, month, 1)
        val startDow = first.dayOfWeek.value % 7
        val startDate = first.minusDays(startDow.toLong())
        val total = rows * 7
        for (i in 0 until total) {
            val r = i / 7
            val c = i % 7
            val left = c * (colW + gapPx)
            val top = r * (cellHeightPx + gapPx)
            cellRects.add(RectF(left, top, left + colW, top + cellHeightPx))
            cellDates.add(startDate.plusDays(i.toLong()).toString())
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (cellRects.isEmpty() || cellRects.size != rows * 7) buildCells(width)
        // v1.2.2~v1.3.6: 날짜·근무 블록 뒤에 달력 워터마크 / 순백 / 내 사진 배경
        drawBackdrop(canvas)
        for (i in cellRects.indices) {
            drawCell(canvas, cellRects[i], cellDates[i])
        }
    }

    /**
     * 달력 격자 뒤 배경 (v1.2.7):
     *  - "pattern" : 달력 모양 워터마크 (기본, 투명도 10% 기준)
     *  - "none" : 순백 (아무것도 그리지 않음)
     *  - "photo": 내 사진을 centerCrop + 선택한 투명도(5~40%)로 깔아 줍니다.
     */
    private fun drawBackdrop(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val area = RectF(0f, 0f, width.toFloat(), height.toFloat())
        CalendarBackgrounds.drawBackdrop(canvas, area, bgMode, bgOpacity, bgPhoto, paint, dp(230f))
    }

    private fun drawCell(canvas: Canvas, rect: RectF, ds: String) {
        val date = WorkCalendarLogic.parseDate(ds)
        val inMonth = date != null && date.year == year && date.monthValue == month
        val dayInfo = days[ds]
        val holiday = holidays[ds]
        val isToday = ds == today.toString()
        val alpha = if (inMonth) 255 else (255 * 0.38f).toInt()
        val radius = dp(12f)

        // 오늘: 연한 파란 배경 + v1.3.1 파랑(#0058AB) 2.5dp 굵은 테두리
        //  → 사진·워터마크·커스텀 색 배경 위에서도 "오늘"이 한눈에 띄게 합니다.
        if (isToday) {
            paint.style = Paint.Style.FILL
            paint.color = WcColors.TODAY_BG
            canvas.drawRoundRect(rect, radius, radius, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(2.5f)
            paint.color = WcColors.ACCENT_BLUE
            val inner = RectF(rect)
            inner.inset(dp(1.25f), dp(1.25f))
            canvas.drawRoundRect(inner, radius, radius, paint)
        } else {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f)
            paint.color = withAlpha(WcColors.BORDER, alpha)
            val box = RectF(rect)
            box.inset(dp(0.5f), dp(0.5f))
            canvas.drawRoundRect(box, radius, radius, paint)
        }

        val left = rect.left + cellPad
        val right = rect.right - cellPad
        // v1.3.1~v1.3.2: 6주/작은 화면에서도 셀이 한 화면에 들어오도록 셀이 낮으면 날짜·공휴일 줄을 줄입니다.
        //  - compact (< 98dp): 날짜 줄 19dp · 공휴일 줄 13dp
        //  - mini    (< 84dp): 날짜 줄 17dp · 공휴일 줄 11dp · 글자 한 단계 더 작게 (6주 달력 75dp 안팎)
        val compact = cellHeightPx < dp(98f)
        val mini = cellHeightPx < dp(84f)
        val dateTop = rect.top + dp(when { mini -> 2f; compact -> 3f; else -> 4f })
        val dateRowH = dp(when { mini -> 17f; compact -> 19f; else -> 20f })
        val dow = if (date != null) WorkCalendarLogic.dowIndex(date) else 0

        // 날짜 숫자
        val numColor = when {
            holiday != null || dow == 0 -> WcColors.SUN
            dow == 6 -> WcColors.SAT
            else -> WcColors.TEXT
        }
        val dayNum = date?.dayOfMonth?.toString() ?: ""
        val dateCy = dateTop + dateRowH / 2f
        textPaint.typeface = boldTypeface
        textPaint.textSize = dp(if (mini) 14f else 15f)
        val numW = textPaint.measureText(dayNum)
        var dateRowEndX = left + numW

        if (isToday) {
            // v1.3.1: 오늘 숫자는 파랑 둥근 배지 위에 흰색 반전 숫자로 표시합니다.
            val badgePadX = dp(1.2f)
            val badgeRect = RectF(
                left,
                dateCy - dateRowH / 2f,
                left + numW + badgePadX * 2f,
                dateCy + dateRowH / 2f
            )
            paint.style = Paint.Style.FILL
            paint.color = WcColors.ACCENT_BLUE
            canvas.drawRoundRect(badgeRect, dp(6f), dp(6f), paint)
            textPaint.color = Color.WHITE
            drawCenteredIn(canvas, dayNum, badgeRect.centerX(), dateCy, textPaint)
            dateRowEndX = badgeRect.right

            // "오늘" 배지: 노랑 필 + 파랑 글자. 자리가 모자라면 글자를 줄이고 그래도 안 되면 생략.
            val pillText = "오늘"
            val pillMin = dp(if (mini) 6f else 7f)
            var pillSize = dp(if (mini) 8f else 9f)
            while (pillSize >= pillMin) {
                textPaint.textSize = pillSize
                val tw = textPaint.measureText(pillText)
                val pw = tw + dp(3.2f)
                val ph = min(dateRowH, pillSize + dp(4f))
                val pillLeft = badgeRect.right + dp(1f)
                if (pillLeft + pw <= right + dp(0.5f)) {
                    val pillRect = RectF(pillLeft, dateCy - ph / 2f, pillLeft + pw, dateCy + ph / 2f)
                    paint.style = Paint.Style.FILL
                    paint.color = WcColors.ACCENT_YELLOW
                    canvas.drawRoundRect(pillRect, ph / 2f, ph / 2f, paint)
                    textPaint.color = WcColors.ACCENT_BLUE
                    drawCenteredIn(canvas, pillText, pillRect.centerX(), pillRect.centerY(), textPaint)
                    dateRowEndX = pillRect.right
                    break
                }
                pillSize -= dp(0.5f)
            }
        } else {
            textPaint.color = withAlpha(numColor, alpha)
            drawCenteredIn(canvas, dayNum, left + numW / 2f, dateCy, textPaint)
        }

        // v1.2.6: 날짜 줄 오른쪽에 부분 연차(연3h) · 연장근무(+2h) 작은 마커
        // v1.0.3~v1.0.4: 마커가 그려진 왼쪽 끝을 기억해 두었다가 그 왼쪽에 직책 배지를 놓습니다(겹침 방지).
        var markerLeftX = Float.NaN
        if (dayInfo != null) {
            val markers = ArrayList<Pair<String, Int>>()
            if (dayInfo.type != "연차" && WorkCalendarLogic.hasLeave(dayInfo)) {
                markers.add("연${WorkCalendarLogic.formatHoursCompact(WorkCalendarLogic.leaveHoursOf(dayInfo))}" to WcColors.LEAVE.text)
            }
            if (dayInfo.type == "연장근무" || WorkCalendarLogic.hasOvertime(dayInfo)) {
                val ot = WorkCalendarLogic.overtimeHoursOf(dayInfo)
                if (ot > 0.0) markers.add("+${WorkCalendarLogic.formatHoursCompact(ot)}" to WcColors.kind("연장근무").text)
            }
            if (markers.isNotEmpty()) {
                var mx = right - dp(1f)
                val minX = dateRowEndX + dp(2f)
                for ((mText, mColor) in markers.reversed()) {
                    textPaint.typeface = boldTypeface
                    textPaint.color = withAlpha(mColor, alpha)
                    textPaint.textSize = dp(8f)
                    val mw = textPaint.measureText(mText)
                    val x = mx - mw
                    if (x >= minX) {
                        drawCenteredIn(canvas, mText, x + mw / 2f, dateCy, textPaint)
                        mx = x - dp(2f)
                        markerLeftX = x
                    }
                }
            }
        }

        // 공휴일 이름(빨강)
        val holTop = dateTop + dateRowH
        val holRowH = dp(when { mini -> 11f; compact -> 13f; else -> 15f })
        var holTextEndX = left
        if (!holiday.isNullOrBlank()) {
            textPaint.typeface = boldTypeface
            textPaint.color = withAlpha(WcColors.SUN, alpha)
            textPaint.textSize = fitSize(holiday, dp(when { mini -> 8f; compact -> 9f; else -> 10f }), dp(if (mini) 6f else 7f), right - left)
            holTextEndX = left + textPaint.measureText(holiday)
            drawCenteredIn(canvas, holiday, left + (holTextEndX - left) / 2f, holTop + holRowH / 2f, textPaint)
        }

        // v1.0.4: 당일 내 직책(duties)이 있는 날 — 직책별 짧은 배지(TPR Duty→Duty, Backroom Duty→BR,
        //  Roll-call notetaker→R-Call, Return→Ret, 그 외 역할→약칭)를 날짜 칸 오른쪽에 작은 배지로 그립니다.
        //  날짜 줄에 자리가 없으면 소형 칩(`D` · `B` · `R` …) → 아래 공휴일 줄 오른쪽 → 작은 점 순서로
        //  기존 날짜 숫자 · `오늘` 배지 · 부분 연차/연장 마커 · 공휴일 이름과 겹치지 않게 줄여 그립니다.
        //  자리가 아슬아슬하면 글자를 MIN_FULL_TEXT_SP까지 살짝 줄여 소형 칩보다 전체 라벨(`R-Call`)을 먼저 보여 줍니다.
        val badge = DutyBadgeLogic.primaryBadge(dayInfo)
        if (badge != null) {
            val extra = DutyBadgeLogic.extraCount(dayInfo)
            val baseTextSize = dp(if (mini) 7f else 8f)
            val minTextSize = dp(DutyBadgeLogic.MIN_FULL_TEXT_SP)
            val badgePadX = dp(3.4f)
            val dotD = dp(DutyBadgeLogic.DOT_DIAMETER_DP)
            val rowRight = if (markerLeftX.isNaN()) right else markerLeftX - dp(2f)
            val dateRowSpace = rowRight - dateRowEndX - dp(2f)
            val secondRowSpace = right - holTextEndX - dp(1.5f)

            textPaint.typeface = boldTypeface
            textPaint.textSize = baseTextSize
            val primaryTextW = textPaint.measureText(badge.label).coerceAtLeast(dp(1f))
            val compactBadgeW = textPaint.measureText(badge.compact) + badgePadX

            // 전체(full) 라벨 후보: 대표 라벨+개수(넓음) → 대표 라벨 → (자리가 모자라면) 글자를 살짝 줄인 대표 라벨
            //  각 항목은 (문구, 글자 크기, 배지 전체 폭)
            val variants = ArrayList<Triple<String, Float, Float>>()
            val fullCandidates = ArrayList<String>()
            val withExtra = DutyBadgeLogic.labelWithExtra(badge, extra)
            if (withExtra != badge.label) fullCandidates.add(withExtra)
            fullCandidates.add(badge.label)
            for (cand in fullCandidates) {
                textPaint.textSize = baseTextSize
                val w = textPaint.measureText(cand) + badgePadX
                if (w <= max(dateRowSpace, secondRowSpace)) variants.add(Triple(cand, baseTextSize, w))
            }
            // 글자를 살짝 줄여서라도(최소 MIN_FULL_TEXT_SP) 대표 라벨 전체를 넣을 수 있으면 소형 칩보다 그쪽을 먼저 그립니다.
            for (space in floatArrayOf(dateRowSpace, secondRowSpace)) {
                val availTextW = space - badgePadX - dp(0.5f)
                if (availTextW <= 0f) continue
                val fitted = (baseTextSize * availTextW / primaryTextW).coerceAtMost(baseTextSize)
                if (fitted < minTextSize || fitted >= baseTextSize - dp(0.05f)) continue
                if (variants.any { it.first == badge.label && abs(it.second - fitted) < dp(0.05f) }) continue
                variants.add(Triple(badge.label, fitted, primaryTextW * fitted / baseTextSize + badgePadX))
            }

            val place = DutyBadgeLogic.chooseFrom(
                dateRowSpacePx = dateRowSpace,
                secondRowSpacePx = secondRowSpace,
                fullVariants = variants.map { DutyBadgeLogic.Variant(it.first, it.third) },
                compactLabel = badge.compact,
                compactBadgeWidthPx = compactBadgeW,
                dotDiameterPx = dotD
            )
            if (place != null) {
                val onDateRow = place.row == DutyBadgeLogic.ROW_DATE
                val cy = if (onDateRow) dateCy else holTop + holRowH / 2f
                val edge = if (onDateRow) rowRight else right
                if (place.dotOnly) {
                    paint.style = Paint.Style.FILL
                    paint.color = withAlpha(badge.color, alpha)
                    canvas.drawCircle(edge - dotD / 2f, cy, dotD / 2f, paint)
                } else {
                    // v1.0.5: 같은 라벨의 full 후보가 기본 크기 · 줄인 크기로 둘 다 있을 수 있으므로
                    //  chooseFrom 이 고른 줄의 남은 폭 안에 들어가는 첫 후보(목록 순서)를 그립니다.
                    //  라벨만으로 찾으면 줄인 전체 라벨(R-Call 등) 대신 기본 크기를 골라 칸 밖으로 넘칠 수 있습니다.
                    val rowSpace = if (onDateRow) dateRowSpace else secondRowSpace
                    val variant = if (place.label == badge.compact && place.label != badge.label) {
                        null
                    } else {
                        variants.firstOrNull { it.first == place.label && it.third <= rowSpace + dp(0.01f) }
                            ?: variants.firstOrNull { it.first == place.label }
                    }
                    val textSize = variant?.second ?: baseTextSize
                    val bw = variant?.third ?: compactBadgeW
                    val rowH = if (onDateRow) dateRowH else holRowH
                    val bh = min(rowH, textSize + dp(3.4f))
                    val badgeRect = RectF(edge - bw, cy - bh / 2f, edge, cy + bh / 2f)
                    paint.style = Paint.Style.FILL
                    paint.color = withAlpha(badge.color, alpha)
                    canvas.drawRoundRect(badgeRect, bh / 2f, bh / 2f, paint)
                    textPaint.color = withAlpha(Color.WHITE, alpha)
                    textPaint.textSize = textSize
                    drawCenteredIn(canvas, place.label, badgeRect.centerX(), badgeRect.centerY(), textPaint)
                }
            }
        }

        // 구분 블록
        val blockTop = holTop + holRowH + dp(if (mini) 0.5f else 1f)
        val blockBottom = rect.bottom - dp(if (mini) 3f else 4f)
        if (dayInfo != null && dayInfo.type.isNotBlank() && blockBottom > blockTop) {
            val block = RectF(left, blockTop, right, blockBottom)
            val kc = WcColors.kind(dayInfo.type)
            val typeLabel = WorkStyle.displayLabel(dayInfo.type)
            paint.style = Paint.Style.FILL
            paint.color = withAlpha(kc.bg, alpha)
            val br = dp(8f)
            canvas.drawRoundRect(block, br, br, paint)

            textPaint.typeface = boldTypeface
            textPaint.color = withAlpha(kc.text, alpha)
            val availH = block.height()
            val innerW = block.width() - dp(2f)
            val isWork = WorkCalendarLogic.isWork(dayInfo.type)
            val parts = WorkCalendarLogic.rangeParts(dayInfo.time)
            val hasTime = isWork && parts.size >= 2 && dayInfo.time != "하루종일"
            val isLeave = dayInfo.type == "연차" || dayInfo.type == "병가"

            if (hasTime) {
                // v1.3.1~v1.3.2: 셀 높이가 낮아져도 세 줄(구분 · 시작 · 종료)이 겹치거나 잘리지 않도록
                //          줄 높이를 더한 뒤 남는 만큼만 간격으로 나눠 블록 가운데에 배치합니다.
                val endText = "~" + parts[1]
                val labelPx = min(dp(if (mini) 10.5f else 11.5f), availH * 0.30f).coerceAtLeast(dp(5.5f))
                val timePx = min(dp(if (mini) 9.5f else 10f), availH * 0.24f).coerceAtLeast(dp(4.5f))
                val labelSize = fitSize(typeLabel, labelPx, dp(5f), innerW)
                val startSize = fitSize(parts[0], timePx, dp(4.5f), innerW)
                val endSize = fitSize(endText, timePx, dp(4.5f), innerW)
                val lineH = labelSize + startSize + endSize
                val gap = ((availH - lineH) / 3f).coerceIn(dp(0.2f), dp(if (mini) 3.5f else 5f))
                var y = block.centerY() - (lineH + gap * 2f) / 2f
                textPaint.textSize = labelSize
                drawCenteredIn(canvas, typeLabel, block.centerX(), y + labelSize / 2f, textPaint)
                y += labelSize + gap
                textPaint.textSize = startSize
                drawCenteredIn(canvas, parts[0], block.centerX(), y + startSize / 2f, textPaint)
                y += startSize + gap
                textPaint.textSize = endSize
                drawCenteredIn(canvas, endText, block.centerX(), y + endSize / 2f, textPaint)
            } else if (isLeave) {
                // v1.2.6: 연차 + leaveHours < 8이면 "하루종일" 대신 "4h"처럼 작고 또렷하게 표시
                val lh = WorkCalendarLogic.leaveHoursOf(dayInfo)
                val subLabel = if (dayInfo.type == "연차" && lh < WorkCalendarLogic.LEAVE_HOURS_PER_DAY - 0.001) {
                    WorkCalendarLogic.formatHoursCompact(lh)
                } else "하루종일"
                val labelSize = min(dp(11.5f), availH * 0.38f)
                textPaint.textSize = fitSize(typeLabel, labelSize, dp(6.5f), innerW)
                drawCenteredIn(canvas, typeLabel, block.centerX(), block.top + availH * 0.34f, textPaint)
                textPaint.textSize = fitSize(subLabel, min(dp(9.5f), availH * 0.25f), dp(6f), innerW)
                drawCenteredIn(canvas, subLabel, block.centerX(), block.top + availH * 0.70f, textPaint)
            } else if (dayInfo.type == "연장근무") {
                val ot = WorkCalendarLogic.overtimeHoursOf(dayInfo)
                if (ot > 0.0) {
                    val subLabel = WorkCalendarLogic.formatHoursCompact(ot)
                    val labelSize = min(dp(11.5f), availH * 0.38f)
                    textPaint.textSize = fitSize(typeLabel, labelSize, dp(6.5f), innerW)
                    drawCenteredIn(canvas, typeLabel, block.centerX(), block.top + availH * 0.34f, textPaint)
                    textPaint.textSize = fitSize(subLabel, min(dp(9.5f), availH * 0.25f), dp(6f), innerW)
                    drawCenteredIn(canvas, subLabel, block.centerX(), block.top + availH * 0.70f, textPaint)
                } else {
                    val labelSize = min(dp(11.5f), availH * 0.46f)
                    textPaint.textSize = fitSize(typeLabel, labelSize, dp(6.5f), innerW)
                    drawCenteredIn(canvas, typeLabel, block.centerX(), block.centerY(), textPaint)
                }
            } else {
                val labelSize = min(dp(11.5f), availH * 0.46f)
                textPaint.textSize = fitSize(typeLabel, labelSize, dp(6.5f), innerW)
                drawCenteredIn(canvas, typeLabel, block.centerX(), block.centerY(), textPaint)
            }
        } else if (blockBottom > blockTop) {
            textPaint.typeface = normalTypeface
            textPaint.color = withAlpha(WcColors.DIM, alpha)
            textPaint.textSize = dp(11f)
            drawCenteredIn(canvas, "·", rect.centerX(), (blockTop + blockBottom) / 2f, textPaint)
        }

        // 시간대별 업무가 있는 날 표시 점 (오른쪽 아래 네이비 점)
        if (dayInfo != null && dayInfo.tasks.isNotEmpty()) {
            paint.style = Paint.Style.FILL
            paint.color = withAlpha(WcColors.NAVY, alpha)
            canvas.drawCircle(rect.right - dp(7f), rect.bottom - dp(7f), dp(3f), paint)
        }

        // v1.2.7: 메모가 있는 날 표시 — 왼쪽 아래 작은 주황 점
        if (dayInfo != null && !dayInfo.memo.isNullOrBlank()) {
            paint.style = Paint.Style.FILL
            paint.color = withAlpha(MEMO_DOT_COLOR, alpha)
            canvas.drawCircle(rect.left + dp(7f), rect.bottom - dp(7f), dp(2.8f), paint)
        }
    }

    private fun drawCenteredIn(canvas: Canvas, text: String, cx: Float, cy: Float, p: Paint) {
        val fm = p.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, cx - p.measureText(text) / 2f, baseline, p)
    }

    private fun fitSize(text: String, startPx: Float, minPx: Float, maxWidth: Float): Float {
        if (startPx <= 0f || maxWidth <= 0f) return minPx
        textPaint.textSize = startPx
        val w = textPaint.measureText(text)
        if (w <= maxWidth || w <= 0f) return startPx
        return max(minPx, startPx * maxWidth / w)
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        val a = (Color.alpha(color) * alpha / 255f).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    companion object {
        /** v1.2.7 메모 마커 색 (주황) */
        const val MEMO_DOT_COLOR: Int = 0xFFF59E0B.toInt()

        /** v1.3.1 한 화면 핏 셀 높이 범위(dp) — v1.3.2: 하한을 76→64dp 로 낮춰 6주·짧은 화면에서도 한 화면에 들어오게 함 */
        const val MIN_CELL_HEIGHT_DP: Float = 64f
        const val MAX_CELL_HEIGHT_DP: Float = 112f
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                gestureDecided = false
                isHorizontalSwipe = false
                movedBeyondSlop = false
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(event.x - downX)
                val dy = abs(event.y - downY)
                if (!gestureDecided && (dx > touchSlop || dy > touchSlop)) {
                    movedBeyondSlop = true
                    if (dx >= dy * 0.9f) {
                        // 약간 대각선이어도 가로 의도가 있으면 가로 스와이프로 판정하고
                        // 바깥 ScrollView의 세로 스크롤 가로채기를 완전히 차단합니다.
                        isHorizontalSwipe = true
                        gestureDecided = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    } else if (dy > touchSlop * 1.3f && dy > dx * 1.2f) {
                        // 뚜렷한 세로 드래그는 세로 스크롤로 넘깁니다.
                        isHorizontalSwipe = false
                        gestureDecided = true
                        parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                if (isHorizontalSwipe) {
                    // 손가락이 흔들려도 위아래 스크롤이 절대 움직이지 않도록 잠금 유지
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val totalDx = event.x - downX
                val totalDy = event.y - downY
                parent?.requestDisallowInterceptTouchEvent(false)
                // touchSlop 미만으로만 움직인 탭만 날짜 선택으로 처리합니다.
                val isTap = !movedBeyondSlop &&
                    abs(totalDx) < touchSlop && abs(totalDy) < touchSlop &&
                    !isHorizontalSwipe
                if (isTap) {
                    val idx = findCell(event.x, event.y)
                    if (idx in cellDates.indices) {
                        performClick()
                        onDateClick?.invoke(cellDates[idx])
                    }
                }
                resetGesture()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                resetGesture()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun resetGesture() {
        gestureDecided = false
        isHorizontalSwipe = false
        movedBeyondSlop = false
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun findCell(x: Float, y: Float): Int {
        for (i in cellRects.indices) {
            if (cellRects[i].contains(x, y)) return i
        }
        return -1
    }
}

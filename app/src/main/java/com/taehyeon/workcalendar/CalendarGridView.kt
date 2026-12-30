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
import androidx.core.graphics.PathParser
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

    // v1.2.2: 달력 배경 이케아 간판 워터마크 패스 (공식 ikea.svg 100x40 좌표계, IkeaSign과 동일)
    private val ikeaOvalPath: Path by lazy { PathParser.createPathFromPathData(IkeaSign.OVAL_PATH) }
    private val ikeaLettersPath: Path by lazy { PathParser.createPathFromPathData(IkeaSign.LETTERS_PATH) }

    // v1.2.7: 달력 배경 설정 — "ikea"(기본) / "none"(순백) / "photo"(내 사진) + 투명도 5~40%
    private var bgMode: String = BackgroundSettings.MODE_IKEA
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
        val screenHdp = resources.displayMetrics.heightPixels / density
        val ideal = (screenHdp - 170f) / rows
        cellHeightPx = dp(ideal.coerceIn(84f, 112f))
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
        // v1.2.2~v1.2.7: 날짜·근무 블록 뒤에 IKEA 워터마크 / 순백 / 내 사진 배경
        drawBackdrop(canvas)
        for (i in cellRects.indices) {
            drawCell(canvas, cellRects[i], cellDates[i])
        }
    }

    /**
     * 달력 격자 뒤 배경 (v1.2.7):
     *  - "ikea" : IKEA 간판 워터마크 (기본, 투명도 10% = v1.2.2 모양)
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

        // 오늘: 연한 파란 배경 + 진한 네이비 테두리(+옅은 바깥 링)
        if (isToday) {
            paint.style = Paint.Style.FILL
            paint.color = WcColors.TODAY_BG
            canvas.drawRoundRect(rect, radius, radius, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(3f)
            paint.color = Color.argb(56, 18, 58, 109)
            val outer = RectF(rect)
            outer.inset(-dp(1.5f), -dp(1.5f))
            canvas.drawRoundRect(outer, radius + dp(1.5f), radius + dp(1.5f), paint)

            paint.strokeWidth = dp(3.5f)
            paint.color = WcColors.NAVY
            val inner = RectF(rect)
            inner.inset(dp(1.75f), dp(1.75f))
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
        val dateTop = rect.top + dp(4f)
        val dateRowH = dp(20f)
        val dow = if (date != null) WorkCalendarLogic.dowIndex(date) else 0

        // 날짜 숫자
        val numColor = when {
            holiday != null || dow == 0 -> WcColors.SUN
            dow == 6 -> WcColors.SAT
            else -> WcColors.TEXT
        }
        textPaint.typeface = boldTypeface
        textPaint.color = withAlpha(numColor, alpha)
        textPaint.textSize = dp(15f)
        val dayNum = date?.dayOfMonth?.toString() ?: ""
        val dateCy = dateTop + dateRowH / 2f
        drawCenteredIn(canvas, dayNum, left + textPaint.measureText(dayNum) / 2f, dateCy, textPaint)
        val numW = textPaint.measureText(dayNum)

        if (isToday) {
            val pillText = "오늘"
            textPaint.textSize = dp(9f)
            val tw = textPaint.measureText(pillText)
            val pw = tw + dp(4f)
            val ph = dp(12f)
            val pillLeft = left + numW + dp(2f)
            val pillRect = RectF(
                pillLeft,
                dateTop + (dateRowH - ph) / 2f,
                pillLeft + pw,
                dateTop + (dateRowH + ph) / 2f
            )
            paint.style = Paint.Style.FILL
            paint.color = WcColors.NAVY
            canvas.drawRoundRect(pillRect, ph / 2f, ph / 2f, paint)
            textPaint.color = Color.WHITE
            drawCenteredIn(canvas, pillText, pillRect.centerX(), pillRect.centerY(), textPaint)
        }

        // v1.2.6: 날짜 줄 오른쪽에 부분 연차(연3h) · 연장근무(+2h) 작은 마커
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
                val minX = left + numW + dp(2f) + if (isToday) dp(18f) else 0f
                for ((mText, mColor) in markers.reversed()) {
                    textPaint.typeface = boldTypeface
                    textPaint.color = withAlpha(mColor, alpha)
                    textPaint.textSize = dp(8f)
                    val mw = textPaint.measureText(mText)
                    val x = mx - mw
                    if (x >= minX) {
                        drawCenteredIn(canvas, mText, x + mw / 2f, dateCy, textPaint)
                        mx = x - dp(2f)
                    }
                }
            }
        }

        // 공휴일 이름(빨강)
        val holTop = dateTop + dateRowH
        val holRowH = dp(15f)
        if (!holiday.isNullOrBlank()) {
            textPaint.typeface = boldTypeface
            textPaint.color = withAlpha(WcColors.SUN, alpha)
            textPaint.textSize = fitSize(holiday, dp(10f), dp(7f), right - left)
            drawCenteredIn(canvas, holiday, left + textPaint.measureText(holiday) / 2f, holTop + holRowH / 2f, textPaint)
        }

        // 구분 블록
        val blockTop = holTop + holRowH + dp(1f)
        val blockBottom = rect.bottom - dp(4f)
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
                val endText = "~" + parts[1]
                val labelSize = min(dp(11.5f), availH * 0.30f)
                textPaint.textSize = fitSize(typeLabel, labelSize, dp(6.5f), innerW)
                drawCenteredIn(canvas, typeLabel, block.centerX(), block.top + availH * 0.32f, textPaint)
                val timeSize = min(dp(10f), availH * 0.24f)
                textPaint.textSize = fitSize(endText, timeSize, dp(6f), innerW)
                drawCenteredIn(canvas, parts[0], block.centerX(), block.top + availH * 0.61f, textPaint)
                drawCenteredIn(canvas, endText, block.centerX(), block.top + availH * 0.84f, textPaint)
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

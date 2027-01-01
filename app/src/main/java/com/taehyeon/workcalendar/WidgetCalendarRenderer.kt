package com.taehyeon.workcalendar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.time.LocalDate

/**
 * 홈 화면 위젯용 달력 Bitmap 렌더러.
 * 7열 × 6주 한 화면 달력 + 연한 색 블록 + 두 줄 시간 + 빨간 공휴일 + 오늘 강조를
 * RemoteViews 제약 없이 Canvas로 선명하게 그립니다.
 *
 * v1.2.5: 위젯을 세로·가로로 리사이즈해도 글자가 찌그러지지 않도록
 *  - Bitmap은 실제 위젯 픽셀 크기(가로·세로 비율 그대로)로 만들고(ImageView는 fitCenter),
 *  - 헤더 · 요일 행 · 글자 크기 · 모서리 반경 · 뱃지 · 테두리는 모두 '가로 폭' 기준으로 계산합니다.
 *  → 세로로 길게 늘리면 달력 칸(행 높이)만 넓어지고 글자 모양은 1:1 원래 비율을 유지합니다.
 */
object WidgetCalendarRenderer {

    fun render(context: Context, repo: WorkDataRepository, widthPx: Int, heightPx: Int): Bitmap {
        // v1.2.3: 앱에서 바꾼 구분 색상·표시 이름을 위젯에도 반영합니다.
        WorkStyle.load(UserPrefs.get(context))
        // 상한은 WidgetSizing 에서 이미 적용했고, 여기서는 최소한의 방어만 합니다.
        val w = widthPx.coerceIn(1, WidgetSizing.MAX_WIDTH_PX)
        val h = heightPx.coerceIn(1, WidgetSizing.MAX_HEIGHT_PX)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val density = context.resources.displayMetrics.density
        val today = LocalDate.now()
        val year = today.year
        val month = today.monthValue
        val days = repo.daysSnapshot()
        val holidays = repo.holidaysSnapshot()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val bold = Typeface.create("sans-serif", Typeface.BOLD)
        val normal = Typeface.create("sans-serif", Typeface.NORMAL)

        val wf = w.toFloat()
        val hf = h.toFloat()
        // v1.0.5: 격자 치수는 WidgetDutyBadgeLayout.Geometry 한 곳에서 계산해 직책 배지 배치 테스트·시뮬레이션과 공유합니다.
        val geo = WidgetDutyBadgeLayout.Geometry(w, h, density)
        val pad = geo.pad
        val cardRadius = wf * 0.045f

        // 카드 배경
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        val cardRect = RectF(0f, 0f, wf, hf)
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, paint)
        // v1.2.7: 설정한 달력 배경(달력 워터마크 · 순백 · 내 사진 + 투명도 5~40%)을 월간 위젯에도 반영
        val prefs = UserPrefs.get(context)
        val bgMode = prefs.bgMode
        val bgOpacity = prefs.bgOpacity
        val bgPhoto = if (bgMode == BackgroundSettings.MODE_PHOTO) CalendarBackgrounds.loadPhoto(context) else null
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(cardRect, cardRadius, cardRadius, Path.Direction.CW) })
        CalendarBackgrounds.drawBackdrop(canvas, cardRect, bgMode, bgOpacity, bgPhoto, paint, wf * 0.5f)
        canvas.restore()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * 1f
        paint.color = WcColors.BORDER
        val cardStroke = RectF(pad * 0.5f, pad * 0.5f, wf - pad * 0.5f, hf - pad * 0.5f)
        canvas.drawRoundRect(cardStroke, cardRadius, cardRadius, paint)

        // 상단: 월 제목 + 오늘 요약(오른쪽은 ↻ 버튼 자리로 비워 둠)
        // v1.2.5: 헤더·요일 행 높이는 '가로 폭' 기준 → 세로로 길게 늘려도 헤더가 커지지 않고
        //         늘어난 높이는 달력 행(셀 공간)으로 전부 들어갑니다.
        val headerH = geo.headerH
        val titleSize = minOf(wf * 0.052f, density * 20f)
        textPaint.typeface = bold
        textPaint.color = WcColors.NAVY
        textPaint.textSize = titleSize
        val title = "${year}년 ${month}월"
        val titleCy = pad + headerH * 0.55f
        drawCenteredY(canvas, title, pad + wf * 0.018f, titleCy, textPaint, false)

        val rightReserve = density * 32f
        val todayInfo = days[today.toString()]
        val summary = if (todayInfo != null && WorkCalendarLogic.isWork(todayInfo.type) && WorkCalendarLogic.hasLeave(todayInfo)) {
            "${WorkCalendarLogic.shiftText(todayInfo.type, todayInfo.time)} · 연${WorkCalendarLogic.formatHoursCompact(WorkCalendarLogic.leaveHoursOf(todayInfo))}"
        } else {
            WorkCalendarLogic.daySubText(todayInfo)
        }
        val summaryStart = minOf(wf * 0.033f, density * 12f)
        val summaryMaxW = wf - pad * 2 - rightReserve - (pad + wf * 0.018f + titleSize * 6)
        textPaint.color = WcColors.DIM
        textPaint.textSize = fitText(summary, textPaint, summaryMaxW, summaryStart, density * 6.5f)
        val summaryX = wf - pad - rightReserve - textPaint.measureText(summary)
        drawCenteredY(canvas, summary, summaryX, titleCy, textPaint, false)

        // 요일 행
        val weekdayTop = pad + headerH
        val weekdayH = geo.weekdayH
        val colW = geo.colW
        textPaint.typeface = bold
        val dowSize = minOf(wf * 0.034f, density * 13f)
        textPaint.textSize = dowSize
        for (c in 0..6) {
            textPaint.color = when (c) {
                0 -> WcColors.SUN
                6 -> WcColors.SAT
                else -> WcColors.DIM
            }
            val label = WorkCalendarLogic.DOW_KR[c]
            drawCenteredY(canvas, label, pad + colW * c + colW / 2f, weekdayTop + weekdayH / 2f, textPaint, true)
        }

        // 6주 격자 — 남는 세로 공간은 전부 행 높이로
        val gridTop = geo.gridTop
        val rowH = geo.rowH
        val gap = geo.gap
        val first = LocalDate.of(year, month, 1)
        val startDow = first.dayOfWeek.value % 7
        val startDate = first.minusDays(startDow.toLong())

        for (i in 0 until 42) {
            val r = i / 7
            val c = i % 7
            val d = startDate.plusDays(i.toLong())
            val ds = d.toString()
            val inMonth = d.year == year && d.monthValue == month
            val holiday = holidays[ds]
            val dayInfo = days[ds]
            val isToday = ds == today.toString()
            val alpha = if (inMonth) 255 else (255 * 0.38f).toInt()

            val left = pad + c * colW + gap / 2f
            val right = pad + (c + 1) * colW - gap / 2f
            val top = gridTop + r * rowH + gap / 2f
            val bottom = gridTop + (r + 1) * rowH - gap / 2f
            val rect = RectF(left, top, right, bottom)
            val cellRadius = colW * 0.16f

            if (isToday) {
                // v1.3.1: 앱 달력과 같은 톤 — 연한 파란 배경 + 파랑(#0058AB) 굵은 테두리
                paint.style = Paint.Style.FILL
                paint.color = WcColors.TODAY_BG
                canvas.drawRoundRect(rect, cellRadius, cellRadius, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = density * 2.4f
                paint.color = WcColors.ACCENT_BLUE
                val inner = RectF(rect)
                inner.inset(paint.strokeWidth / 2f, paint.strokeWidth / 2f)
                canvas.drawRoundRect(inner, cellRadius, cellRadius, paint)
            } else {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = density * 1f
                paint.color = withAlpha(WcColors.BORDER, alpha)
                canvas.drawRoundRect(rect, cellRadius, cellRadius, paint)
            }

            val cellPad = geo.cellPad
            // 날짜 줄 높이도 가로 폭 기준 상한을 두어, 세로로 긴 칸에서 날짜가 아래로 떠내려가지 않게 합니다.
            val dateRowH = geo.dateRowH
            val dow = WorkCalendarLogic.dowIndex(d)
            val numColor = when {
                holiday != null || dow == 0 -> WcColors.SUN
                dow == 6 -> WcColors.SAT
                else -> WcColors.TEXT
            }
            val dateSize = geo.dateSize
            val dateCy = geo.dateCy(r)
            val dayStr = d.dayOfMonth.toString()

            // v1.3.1: 날짜 줄에서 "오늘" 배지까지 쓴 오른쪽 끝 — 오른쪽 부분 연차·연장 마커의 시작 위치
            // v1.0.5: 같은 계산을 WidgetDutyBadgeLayout 으로 옮겨 위젯 배치 테스트·시뮬레이션과 공유합니다.
            val dateHeader = WidgetDutyBadgeLayout.layoutDateHeader(geo, left, right, dayStr, isToday) { t, sz ->
                textPaint.typeface = bold
                textPaint.textSize = sz
                textPaint.measureText(t)
            }
            val dateRowEndX = dateHeader.dateRowEndX
            var markerLeftX = Float.NaN

            if (isToday) {
                // v1.3.1: 오늘 숫자는 파랑 둥근 배지 위 흰색 반전 숫자로 표시
                val badgeRect = RectF(
                    dateHeader.badgeLeft,
                    dateCy - dateHeader.badgeHeight / 2f,
                    dateHeader.badgeRight,
                    dateCy + dateHeader.badgeHeight / 2f
                )
                paint.style = Paint.Style.FILL
                paint.color = WcColors.ACCENT_BLUE
                canvas.drawRoundRect(badgeRect, dateHeader.badgeHeight * 0.32f, dateHeader.badgeHeight * 0.32f, paint)
                textPaint.typeface = bold
                textPaint.textSize = dateSize
                textPaint.color = Color.WHITE
                drawCenteredY(canvas, dayStr, badgeRect.centerX(), dateCy, textPaint, true)

                // "오늘" 배지: 노랑 필 + 파랑 글자 (자리가 모자라면 글자를 줄이고 그래도 안 되면 생략)
                val pill = dateHeader.pill
                if (pill != null) {
                    val pr = RectF(pill.leftX, dateCy - pill.heightPx / 2f, pill.rightX, dateCy + pill.heightPx / 2f)
                    paint.style = Paint.Style.FILL
                    paint.color = WcColors.ACCENT_YELLOW
                    canvas.drawRoundRect(pr, pill.heightPx / 2f, pill.heightPx / 2f, paint)
                    textPaint.color = WcColors.ACCENT_BLUE
                    textPaint.textSize = pill.textSizePx
                    drawCenteredY(canvas, "오늘", pr.centerX(), pr.centerY(), textPaint, true)
                }
            } else {
                textPaint.typeface = bold
                textPaint.textSize = dateSize
                textPaint.color = withAlpha(numColor, alpha)
                drawCenteredY(canvas, dayStr, left + cellPad, dateCy, textPaint, false)
            }

            // v1.2.6: 날짜 줄 오른쪽에 부분 연차(연3h) · 연장근무(+2h) 작은 마커
            val markerSpecs = ArrayList<WidgetDutyBadgeLayout.MarkerSpec>()
            if (dayInfo != null) {
                if (dayInfo.type != "연차" && WorkCalendarLogic.hasLeave(dayInfo)) {
                    markerSpecs.add(
                        WidgetDutyBadgeLayout.MarkerSpec(
                            "연${WorkCalendarLogic.formatHoursCompact(WorkCalendarLogic.leaveHoursOf(dayInfo))}",
                            WcColors.LEAVE.text
                        )
                    )
                }
                if (dayInfo.type == "연장근무" || WorkCalendarLogic.hasOvertime(dayInfo)) {
                    val ot = WorkCalendarLogic.overtimeHoursOf(dayInfo)
                    if (ot > 0.0) {
                        markerSpecs.add(
                            WidgetDutyBadgeLayout.MarkerSpec(
                                "+${WorkCalendarLogic.formatHoursCompact(ot)}",
                                WcColors.kind("연장근무").text
                            )
                        )
                    }
                }
                if (markerSpecs.isNotEmpty()) {
                    val markerLayout = WidgetDutyBadgeLayout.layoutMarkers(geo, right, dateRowEndX, markerSpecs) { t, sz ->
                        textPaint.typeface = bold
                        textPaint.textSize = sz
                        textPaint.measureText(t)
                    }
                    for (run in markerLayout.runs) {
                        textPaint.typeface = bold
                        textPaint.color = withAlpha(run.color, alpha)
                        textPaint.textSize = markerLayout.textSizePx
                        drawCenteredY(canvas, run.text, (run.leftX + run.rightX) / 2f, dateCy, textPaint, true)
                    }
                    if (markerLayout.leftX != null) markerLeftX = markerLayout.leftX!!
                }
            }

            var cursorY = top + cellPad + dateRowH
            val holH = geo.holidayRowH
            if (!holiday.isNullOrBlank()) {
                val holRow = WidgetDutyBadgeLayout.layoutHolidayRow(geo, left, right, holiday) { t, sz ->
                    textPaint.typeface = bold
                    textPaint.textSize = sz
                    textPaint.measureText(t)
                }
                textPaint.typeface = bold
                textPaint.color = withAlpha(WcColors.SUN, alpha)
                textPaint.textSize = holRow.textSizePx
                drawCenteredY(canvas, holiday, left + cellPad, cursorY + holH / 2f, textPaint, false)
                cursorY += holH
            } else {
                cursorY += rowH * 0.03f
            }

            // v1.0.5: 월간 위젯에도 앱 안 달력(CalendarGridView)과 똑같은 직책별 짧은 색 배지
            //  (Duty 파랑 · BR 청록 · R-Call 보라 · Ret 호박 · 기타 슬레이트)를 표시합니다.
            //  날짜 줄 full → 살짝 축소 full(최소 4.5sp) → 소형 칩(D/B/R/RT) → 아래 공휴일 줄 → 점 순서로
            //  날짜 숫자 · 오늘 배지 · 오늘 필 · 부분 연차/연장 마커 · 공휴일 이름과 겹치지 않게 줄여 그립니다.
            val dutyBadge = DutyBadgeLogic.primaryBadge(dayInfo)
            if (dutyBadge != null) {
                val dutyPlan = WidgetDutyBadgeLayout.planForCell(
                    geo = geo,
                    col = c,
                    dayNum = dayStr,
                    isToday = isToday,
                    holiday = holiday,
                    dayInfo = dayInfo,
                    markers = markerSpecs,
                    measureText = { t, sz ->
                        textPaint.typeface = bold
                        textPaint.textSize = sz
                        textPaint.measureText(t)
                    }
                )
                if (dutyPlan != null) {
                    val onDateRow = dutyPlan.row == DutyBadgeLogic.ROW_DATE
                    val cy = if (onDateRow) dateCy else geo.holidayCy(r)
                    val edge = if (onDateRow && !markerLeftX.isNaN()) {
                        markerLeftX - cellPad * 0.5f
                    } else {
                        right - geo.contentRightInset
                    }
                    if (dutyPlan.dotOnly) {
                        paint.style = Paint.Style.FILL
                        paint.color = withAlpha(dutyBadge.color, alpha)
                        canvas.drawCircle(edge - geo.dotDiameter / 2f, cy, geo.dotDiameter / 2f, paint)
                    } else {
                        val badgeRect = RectF(
                            edge - dutyPlan.badgeWidthPx,
                            cy - dutyPlan.badgeHeightPx / 2f,
                            edge,
                            cy + dutyPlan.badgeHeightPx / 2f
                        )
                        paint.style = Paint.Style.FILL
                        paint.color = withAlpha(dutyBadge.color, alpha)
                        canvas.drawRoundRect(badgeRect, dutyPlan.badgeHeightPx / 2f, dutyPlan.badgeHeightPx / 2f, paint)
                        textPaint.typeface = bold
                        textPaint.color = withAlpha(Color.WHITE, alpha)
                        textPaint.textSize = dutyPlan.textSizePx
                        drawCenteredY(canvas, dutyPlan.label, badgeRect.centerX(), badgeRect.centerY(), textPaint, true)
                    }
                }
            }

            val blockTop = cursorY
            val blockBottom = bottom - cellPad * 0.6f
            if (dayInfo != null && dayInfo.type.isNotBlank() && blockBottom > blockTop + density * 4f) {
                val block = RectF(left + cellPad * 0.35f, blockTop, right - cellPad * 0.35f, blockBottom)
                val kc = WcColors.kind(dayInfo.type)
                val typeLabel = WorkStyle.displayLabel(dayInfo.type)
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(kc.bg, alpha)
                val br = colW * 0.13f
                canvas.drawRoundRect(block, br, br, paint)

                textPaint.typeface = bold
                textPaint.color = withAlpha(kc.text, alpha)
                val availH = block.height()
                val innerW = block.width() - cellPad * 0.4f
                val isWork = WorkCalendarLogic.isWork(dayInfo.type)
                val parts = WorkCalendarLogic.rangeParts(dayInfo.time)
                val hasTime = isWork && parts.size >= 2 && dayInfo.time != "하루종일"
                val isLeave = dayInfo.type == "연차" || dayInfo.type == "병가"
                if (hasTime) {
                    // v1.2.5: 글자 크기는 가로 폭(colW)·블록 높이 중 작은 쪽 기준 → 세로로 긴 칸에서도 글자는 그대로,
                    //         블록 안에서 세 줄(구분 · 시작 · 종료)을 가운데 정렬해 균형 있게 배치합니다.
                    val endStr = "~" + parts[1]
                    val labelStart = minOf(colW * 0.22f, availH * 0.30f)
                    val timeStart = minOf(colW * 0.20f, availH * 0.22f)
                    var labelSize = fitText(typeLabel, textPaint, innerW, labelStart, density * 4.5f)
                    var startSize = fitText(parts[0], textPaint, innerW, timeStart, density * 4f)
                    var endSize = fitText(endStr, textPaint, innerW, timeStart, density * 4f)
                    var spacing = maxOf(density * 0.8f, availH * 0.06f)
                    var total = labelSize + startSize + endSize + spacing * 2f
                    if (total > availH) {
                        val k = availH / total
                        labelSize = maxOf(density * 4.5f, labelSize * k)
                        startSize = maxOf(density * 4f, startSize * k)
                        endSize = maxOf(density * 4f, endSize * k)
                        spacing = maxOf(density * 0.4f, spacing * k)
                        total = labelSize + startSize + endSize + spacing * 2f
                    }
                    var y = block.centerY() - total / 2f
                    textPaint.textSize = labelSize
                    drawCenteredY(canvas, typeLabel, block.centerX(), y + labelSize / 2f, textPaint, true)
                    y += labelSize + spacing
                    textPaint.textSize = startSize
                    drawCenteredY(canvas, parts[0], block.centerX(), y + startSize / 2f, textPaint, true)
                    y += startSize + spacing
                    textPaint.textSize = endSize
                    drawCenteredY(canvas, endStr, block.centerX(), y + endSize / 2f, textPaint, true)
                } else if (isLeave) {
                    // v1.2.6: 연차 + leaveHours < 8이면 "하루종일" 대신 "4h"처럼 표시
                    val lh = WorkCalendarLogic.leaveHoursOf(dayInfo)
                    val subLabel = if (dayInfo.type == "연차" && lh < WorkCalendarLogic.LEAVE_HOURS_PER_DAY - 0.001) {
                        WorkCalendarLogic.formatHoursCompact(lh)
                    } else "하루종일"
                    val labelStart = minOf(colW * 0.20f, availH * 0.40f)
                    val subStart = minOf(colW * 0.16f, availH * 0.26f)
                    var labelSize = fitText(typeLabel, textPaint, innerW, labelStart, density * 4.5f)
                    var subSize = fitText(subLabel, textPaint, innerW, subStart, density * 4f)
                    var spacing = maxOf(density * 0.8f, availH * 0.08f)
                    var total = labelSize + subSize + spacing
                    if (total > availH) {
                        val k = availH / total
                        labelSize = maxOf(density * 4.5f, labelSize * k)
                        subSize = maxOf(density * 4f, subSize * k)
                        spacing = maxOf(density * 0.4f, spacing * k)
                        total = labelSize + subSize + spacing
                    }
                    var y = block.centerY() - total / 2f
                    textPaint.textSize = labelSize
                    drawCenteredY(canvas, typeLabel, block.centerX(), y + labelSize / 2f, textPaint, true)
                    y += labelSize + spacing
                    textPaint.textSize = subSize
                    drawCenteredY(canvas, subLabel, block.centerX(), y + subSize / 2f, textPaint, true)
                } else if (dayInfo.type == "연장근무") {
                    val ot = WorkCalendarLogic.overtimeHoursOf(dayInfo)
                    if (ot > 0.0) {
                        val subLabel = WorkCalendarLogic.formatHoursCompact(ot)
                        val labelStart = minOf(colW * 0.20f, availH * 0.40f)
                        val subStart = minOf(colW * 0.16f, availH * 0.26f)
                        var labelSize = fitText(typeLabel, textPaint, innerW, labelStart, density * 4.5f)
                        var subSize = fitText(subLabel, textPaint, innerW, subStart, density * 4f)
                        var spacing = maxOf(density * 0.8f, availH * 0.08f)
                        var total = labelSize + subSize + spacing
                        if (total > availH) {
                            val k = availH / total
                            labelSize = maxOf(density * 4.5f, labelSize * k)
                            subSize = maxOf(density * 4f, subSize * k)
                            spacing = maxOf(density * 0.4f, spacing * k)
                            total = labelSize + subSize + spacing
                        }
                        var y = block.centerY() - total / 2f
                        textPaint.textSize = labelSize
                        drawCenteredY(canvas, typeLabel, block.centerX(), y + labelSize / 2f, textPaint, true)
                        y += labelSize + spacing
                        textPaint.textSize = subSize
                        drawCenteredY(canvas, subLabel, block.centerX(), y + subSize / 2f, textPaint, true)
                    } else {
                        val labelSize = minOf(colW * 0.21f, availH * 0.48f)
                        textPaint.textSize = fitText(typeLabel, textPaint, innerW, labelSize, density * 4.5f)
                        drawCenteredY(canvas, typeLabel, block.centerX(), block.centerY(), textPaint, true)
                    }
                } else {
                    val labelSize = minOf(colW * 0.21f, availH * 0.48f)
                    textPaint.textSize = fitText(typeLabel, textPaint, innerW, labelSize, density * 4.5f)
                    drawCenteredY(canvas, typeLabel, block.centerX(), block.centerY(), textPaint, true)
                }
            } else if (dayInfo == null || dayInfo.type.isBlank()) {
                textPaint.typeface = normal
                textPaint.color = withAlpha(WcColors.DIM, alpha)
                textPaint.textSize = minOf(colW * 0.24f, rowH * 0.3f)
                drawCenteredY(canvas, "·", (left + right) / 2f, (blockTop + blockBottom) / 2f, textPaint, true)
            }

            if (dayInfo != null && dayInfo.tasks.isNotEmpty()) {
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(WcColors.NAVY, alpha)
                val dotR = maxOf(density * 1.4f, colW * 0.045f)
                canvas.drawCircle(right - cellPad * 0.9f, bottom - cellPad * 0.9f, dotR, paint)
            }

            // v1.2.7: 메모가 있는 날 표시 — 왼쪽 아래 작은 주황 점
            if (dayInfo != null && !dayInfo.memo.isNullOrBlank()) {
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(0xFFF59E0B.toInt(), alpha)
                val memoR = maxOf(density * 1.3f, colW * 0.042f)
                canvas.drawCircle(left + cellPad * 0.9f, bottom - cellPad * 0.9f, memoR, paint)
            }
        }
        return bmp
    }

    private fun drawCenteredY(canvas: Canvas, text: String, x: Float, cy: Float, p: Paint, centerX: Boolean) {
        val fm = p.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        val drawX = if (centerX) x - p.measureText(text) / 2f else x
        canvas.drawText(text, drawX, baseline, p)
    }

    private fun fitText(text: String, paint: Paint, maxWidth: Float, startPx: Float, minPx: Float): Float {
        if (startPx <= 0f || maxWidth <= 0f) return minPx
        paint.textSize = startPx
        val w = paint.measureText(text)
        if (w <= maxWidth || w <= 0f) return startPx
        return maxOf(minPx, startPx * maxWidth / w)
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        val a = (Color.alpha(color) * alpha / 255f).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }
}

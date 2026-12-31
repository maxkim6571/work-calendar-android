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
        val pad = wf * 0.018f
        val cardRadius = wf * 0.045f

        // 카드 배경
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        val cardRect = RectF(0f, 0f, wf, hf)
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, paint)
        // v1.2.7: 설정한 달력 배경(IKEA 워터마크 · 순백 · 내 사진 + 투명도 5~40%)을 월간 위젯에도 반영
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
        val headerH = maxOf(wf * 0.095f, density * 28f)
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
        val weekdayH = wf * 0.056f
        val colW = (wf - pad * 2) / 7f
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
        val gridTop = weekdayTop + weekdayH
        val gridH = hf - gridTop - pad
        val rowH = gridH / 6f
        val gap = wf * 0.006f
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
                // v1.3.1: 앱 달력과 같은 톤 — 연한 파란 배경 + IKEA 블루(#0058AB) 굵은 테두리
                paint.style = Paint.Style.FILL
                paint.color = WcColors.TODAY_BG
                canvas.drawRoundRect(rect, cellRadius, cellRadius, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = density * 2.4f
                paint.color = WcColors.IKEA_BLUE
                val inner = RectF(rect)
                inner.inset(paint.strokeWidth / 2f, paint.strokeWidth / 2f)
                canvas.drawRoundRect(inner, cellRadius, cellRadius, paint)
            } else {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = density * 1f
                paint.color = withAlpha(WcColors.BORDER, alpha)
                canvas.drawRoundRect(rect, cellRadius, cellRadius, paint)
            }

            val cellPad = colW * 0.065f
            // 날짜 줄 높이도 가로 폭 기준 상한을 두어, 세로로 긴 칸에서 날짜가 아래로 떠내려가지 않게 합니다.
            val dateRowH = minOf(rowH * 0.22f, colW * 0.36f)
            val dow = WorkCalendarLogic.dowIndex(d)
            val numColor = when {
                holiday != null || dow == 0 -> WcColors.SUN
                dow == 6 -> WcColors.SAT
                else -> WcColors.TEXT
            }
            val dateSize = minOf(colW * 0.25f, rowH * 0.24f)
            textPaint.typeface = bold
            textPaint.textSize = dateSize
            val dateCy = top + cellPad + dateRowH * 0.42f
            val dayStr = d.dayOfMonth.toString()
            val numW = textPaint.measureText(dayStr)
            // v1.3.1: 날짜 줄에서 "오늘" 배지까지 쓴 오른쪽 끝 — 오른쪽 부분 연차·연장 마커의 시작 위치
            var dateRowEndX = left + cellPad + numW + cellPad * 0.4f

            if (isToday) {
                // v1.3.1: 오늘 숫자는 IKEA 블루 둥근 배지 위 흰색 반전 숫자로 표시
                val badgePadX = cellPad * 0.45f
                val badgeH = minOf(dateRowH, dateSize * 1.5f)
                val badgeRect = RectF(
                    left + cellPad,
                    dateCy - badgeH / 2f,
                    left + cellPad + numW + badgePadX * 2f,
                    dateCy + badgeH / 2f
                )
                paint.style = Paint.Style.FILL
                paint.color = WcColors.IKEA_BLUE
                canvas.drawRoundRect(badgeRect, badgeH * 0.32f, badgeH * 0.32f, paint)
                textPaint.color = Color.WHITE
                drawCenteredY(canvas, dayStr, badgeRect.centerX(), dateCy, textPaint, true)
                dateRowEndX = badgeRect.right + cellPad * 0.4f

                // "오늘" 배지: IKEA 옐로 필 + IKEA 블루 글자 (자리가 모자라면 글자를 줄이고 그래도 안 되면 생략)
                val pillText = "오늘"
                var pillSize = dateSize * 0.62f
                val minPill = dateSize * 0.42f
                while (pillSize >= minPill) {
                    textPaint.textSize = pillSize
                    val tw = textPaint.measureText(pillText)
                    val pw = tw + cellPad * 0.5f
                    val ph = pillSize * 1.4f
                    val px = badgeRect.right + cellPad * 0.3f
                    if (px + pw <= right - cellPad * 0.3f) {
                        val pr = RectF(px, dateCy - ph / 2f, px + pw, dateCy + ph / 2f)
                        paint.style = Paint.Style.FILL
                        paint.color = WcColors.IKEA_YELLOW
                        canvas.drawRoundRect(pr, ph / 2f, ph / 2f, paint)
                        textPaint.color = WcColors.IKEA_BLUE
                        drawCenteredY(canvas, pillText, pr.centerX(), pr.centerY(), textPaint, true)
                        dateRowEndX = pr.right + cellPad * 0.4f
                        break
                    }
                    pillSize *= 0.9f
                }
            } else {
                textPaint.color = withAlpha(numColor, alpha)
                drawCenteredY(canvas, dayStr, left + cellPad, dateCy, textPaint, false)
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
                    var mx = right - cellPad * 0.6f
                    val minX = dateRowEndX
                    val markerSize = minOf(colW * 0.17f, density * 8f)
                    for ((mText, mColor) in markers.reversed()) {
                        textPaint.typeface = bold
                        textPaint.color = withAlpha(mColor, alpha)
                        textPaint.textSize = markerSize
                        val mw = textPaint.measureText(mText)
                        val x = mx - mw
                        if (x >= minX) {
                            drawCenteredY(canvas, mText, x + mw / 2f, dateCy, textPaint, true)
                            mx = x - cellPad * 0.25f
                        }
                    }
                }
            }

            var cursorY = top + cellPad + dateRowH
            if (!holiday.isNullOrBlank()) {
                val holH = minOf(rowH * 0.15f, colW * 0.22f)
                val holSize = minOf(colW * 0.18f, holH * 0.85f)
                textPaint.typeface = bold
                textPaint.color = withAlpha(WcColors.SUN, alpha)
                textPaint.textSize = fitText(holiday, textPaint, (right - left) - cellPad * 2f, holSize, density * 4.5f)
                drawCenteredY(canvas, holiday, left + cellPad, cursorY + holH / 2f, textPaint, false)
                cursorY += holH
            } else {
                cursorY += rowH * 0.03f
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

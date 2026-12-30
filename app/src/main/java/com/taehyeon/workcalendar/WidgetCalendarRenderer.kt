package com.taehyeon.workcalendar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.time.LocalDate

/**
 * 홈 화면 위젯용 달력 Bitmap 렌더러.
 * 7열 × 6주 한 화면 달력 + 연한 색 블록 + 두 줄 시간 + 빨간 공휴일 + 오늘 강조를
 * RemoteViews 제약 없이 Canvas로 선명하게 그립니다.
 */
object WidgetCalendarRenderer {

    fun render(context: Context, repo: WorkDataRepository, widthPx: Int, heightPx: Int): Bitmap {
        // v1.2.3: 앱에서 바꾼 구분 색상·표시 이름을 위젯에도 반영합니다.
        WorkStyle.load(UserPrefs.get(context))
        val w = widthPx.coerceIn(300, 1200)
        val h = heightPx.coerceIn(300, 1200)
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
        canvas.drawRoundRect(RectF(0f, 0f, wf, hf), cardRadius, cardRadius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * 1f
        paint.color = WcColors.BORDER
        val cardStroke = RectF(pad * 0.5f, pad * 0.5f, wf - pad * 0.5f, hf - pad * 0.5f)
        canvas.drawRoundRect(cardStroke, cardRadius, cardRadius, paint)

        // 상단: 월 제목 + 오늘 요약(오른쪽은 ↻ 버튼 자리로 비워 둠)
        val headerH = maxOf(hf * 0.085f, density * 30f)
        val titleSize = minOf(wf * 0.052f, density * 19f)
        textPaint.typeface = bold
        textPaint.color = WcColors.NAVY
        textPaint.textSize = titleSize
        val title = "${year}년 ${month}월"
        val titleCy = pad + headerH * 0.55f
        drawCenteredY(canvas, title, pad + wf * 0.018f, titleCy, textPaint, false)

        val rightReserve = density * 32f
        val todayInfo = days[today.toString()]
        val summary = WorkCalendarLogic.shiftText(todayInfo?.type, todayInfo?.time)
        val summaryStart = minOf(wf * 0.033f, density * 12f)
        val summaryMaxW = wf - pad * 2 - rightReserve - (pad + wf * 0.018f + titleSize * 6)
        textPaint.color = WcColors.DIM
        textPaint.textSize = fitText(summary, textPaint, summaryMaxW, summaryStart, density * 6.5f)
        val summaryX = wf - pad - rightReserve - textPaint.measureText(summary)
        drawCenteredY(canvas, summary, summaryX, titleCy, textPaint, false)

        // 요일 행
        val weekdayTop = pad + headerH
        val weekdayH = hf * 0.05f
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

        // 6주 격자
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
                paint.style = Paint.Style.FILL
                paint.color = WcColors.TODAY_BG
                canvas.drawRoundRect(rect, cellRadius, cellRadius, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = density * 2.2f
                paint.color = WcColors.NAVY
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
            val dateRowH = rowH * 0.22f
            val dow = WorkCalendarLogic.dowIndex(d)
            val numColor = when {
                holiday != null || dow == 0 -> WcColors.SUN
                dow == 6 -> WcColors.SAT
                else -> WcColors.TEXT
            }
            val dateSize = minOf(colW * 0.25f, rowH * 0.24f)
            textPaint.typeface = bold
            textPaint.color = withAlpha(numColor, alpha)
            textPaint.textSize = dateSize
            val dateCy = top + cellPad + dateRowH * 0.42f
            val dayStr = d.dayOfMonth.toString()
            drawCenteredY(canvas, dayStr, left + cellPad, dateCy, textPaint, false)
            val numW = textPaint.measureText(dayStr)

            if (isToday) {
                val pillSize = dateSize * 0.62f
                textPaint.textSize = pillSize
                val pillText = "오늘"
                val tw = textPaint.measureText(pillText)
                val pw = tw + cellPad * 0.5f
                val ph = pillSize * 1.4f
                val px = left + cellPad + numW + cellPad * 0.35f
                if (px + pw <= right - cellPad) {
                    val pr = RectF(px, dateCy - ph / 2f, px + pw, dateCy + ph / 2f)
                    paint.style = Paint.Style.FILL
                    paint.color = WcColors.NAVY
                    canvas.drawRoundRect(pr, ph / 2f, ph / 2f, paint)
                    textPaint.color = Color.WHITE
                    drawCenteredY(canvas, pillText, pr.centerX(), pr.centerY(), textPaint, true)
                }
            }

            var cursorY = top + cellPad + dateRowH
            if (!holiday.isNullOrBlank()) {
                val holH = rowH * 0.15f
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
                    val endStr = "~" + parts[1]
                    val labelSize = minOf(colW * 0.22f, availH * 0.32f)
                    textPaint.textSize = fitText(typeLabel, textPaint, innerW, labelSize, density * 4.5f)
                    drawCenteredY(canvas, typeLabel, block.centerX(), block.top + availH * 0.30f, textPaint, true)
                    val timeSize = minOf(colW * 0.20f, availH * 0.24f)
                    textPaint.textSize = fitText(endStr, textPaint, innerW, timeSize, density * 4f)
                    drawCenteredY(canvas, parts[0], block.centerX(), block.top + availH * 0.60f, textPaint, true)
                    drawCenteredY(canvas, endStr, block.centerX(), block.top + availH * 0.86f, textPaint, true)
                } else if (isLeave) {
                    val labelSize = minOf(colW * 0.20f, availH * 0.44f)
                    textPaint.textSize = fitText(typeLabel, textPaint, innerW, labelSize, density * 4.5f)
                    drawCenteredY(canvas, typeLabel, block.centerX(), block.top + availH * 0.35f, textPaint, true)
                    val subSize = minOf(colW * 0.16f, availH * 0.26f)
                    textPaint.textSize = fitText("하루종일", textPaint, innerW, subSize, density * 4f)
                    drawCenteredY(canvas, "하루종일", block.centerX(), block.top + availH * 0.72f, textPaint, true)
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

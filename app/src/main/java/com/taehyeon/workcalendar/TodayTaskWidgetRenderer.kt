package com.taehyeon.workcalendar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import java.time.LocalDate

/**
 * v1.2.7 홈 화면 위젯 「근무 달력 · 오늘 태스크」 Bitmap 렌더러.
 *
 * - 오늘 날짜(12/30 수) + 근무 구분/시간 배지(TPR근무 11:30~20:30 · OFF · 연차 …)
 * - 시간대별 내 업무 타임라인 (현재 시각에 걸린 업무는 블루 하이라이트)
 * - 하단에 당일 메모 1줄 (있을 때)
 * - 글자 크기·여백은 모두 '가로 폭' 기준 → 리사이즈해도 1:1 비율 유지 (ImageView fitCenter)
 */
object TodayTaskWidgetRenderer {

    private const val MAX_ROWS = 8

    fun render(context: Context, repo: WorkDataRepository, widthPx: Int, heightPx: Int): Bitmap {
        WorkStyle.load(UserPrefs.get(context))
        val w = widthPx.coerceIn(1, WidgetSizing.MAX_WIDTH_PX)
        val h = heightPx.coerceIn(1, WidgetSizing.MAX_HEIGHT_PX)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val density = context.resources.displayMetrics.density
        val today = LocalDate.now()
        val prefs = UserPrefs.get(context)
        val mode = prefs.bgMode
        val opacity = prefs.bgOpacity
        val photo = if (mode == BackgroundSettings.MODE_PHOTO) CalendarBackgrounds.loadPhoto(context) else null
        val data = WidgetData.buildTodayTask(today, repo.getDay(today.toString()), WorkCalendarLogic.nowHM())

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
        val bold = Typeface.create("sans-serif", Typeface.BOLD)
        val normal = Typeface.create("sans-serif", Typeface.NORMAL)

        val wf = w.toFloat()
        val hf = h.toFloat()
        val pad = wf * 0.022f
        val radius = wf * 0.048f
        val card = RectF(0f, 0f, wf, hf)
        val cardPath = Path().apply { addRoundRect(card, radius, radius, Path.Direction.CW) }

        // 카드 배경(흰색) + 배경 설정
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawRoundRect(card, radius, radius, paint)
        canvas.save()
        canvas.clipPath(cardPath)
        CalendarBackgrounds.drawBackdrop(canvas, card, mode, opacity, photo, paint, wf * 0.5f)
        canvas.restore()

        // 테두리
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * 1f
        paint.color = WcColors.BORDER
        val stroke = RectF(pad * 0.5f, pad * 0.5f, wf - pad * 0.5f, hf - pad * 0.5f)
        canvas.drawRoundRect(stroke, radius, radius, paint)

        val contentLeft = pad + wf * 0.022f
        val contentRight = wf - pad - wf * 0.022f
        val rightReserve = density * 34f

        // ── 헤더: 날짜 + 근무 배지 ──
        val dateSize = minOf(wf * 0.052f, density * 20f)
        text.typeface = bold
        text.color = WcColors.NAVY
        text.textSize = dateSize
        val dateCy = pad + dateSize * 1.05f
        drawCenteredY(canvas, data.dateShort, contentLeft, dateCy, text, false)

        val pillTop = dateCy + dateSize * 0.55f
        val pillH = maxOf(wf * 0.075f, density * 22f)
        val pillMaxW = contentRight - contentLeft - rightReserve * 0.2f
        val kc = if (data.kindType.isBlank()) WcColors.OFF else WcColors.kind(data.kindType)
        val pillTextColor = if (data.kindType.isBlank()) WcColors.DIM else kc.text
        val pillBg = if (data.kindType.isBlank()) WcColors.PANEL else kc.bg
        val pillTextSize = minOf(wf * 0.044f, density * 16f, pillH * 0.62f)
        text.textSize = pillTextSize
        val pillTextW = text.measureText(data.shiftText)
        val pillW = minOf(pillMaxW, pillTextW + pillH * 0.8f)
        val pillRect = RectF(contentLeft, pillTop, contentLeft + pillW, pillTop + pillH)
        paint.style = Paint.Style.FILL
        paint.color = pillBg
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, paint)
        text.typeface = bold
        text.color = pillTextColor
        val fittedSize = fitText(data.shiftText, text, pillW - pillH * 0.6f, pillTextSize, density * 5f)
        text.textSize = fittedSize
        drawCenteredY(canvas, ellipsize(data.shiftText, text, pillW - pillH * 0.6f), pillRect.centerX(), pillRect.centerY(), text, true)

        // ── 하단: 개인 직책 1줄 · 메모 1줄 ──
        val memoH = if (data.memoLine != null) maxOf(wf * 0.075f, density * 20f) else 0f
        val dutyH = if (data.dutyLine != null) maxOf(wf * 0.075f, density * 20f) else 0f
        val timelineTop = pillTop + pillH + maxOf(wf * 0.025f, density * 6f)
        val timelineBottom = hf - pad - wf * 0.02f - memoH - dutyH

        // ── 타임라인 ──
        val rows = data.timeline.take(MAX_ROWS)
        if (rows.isEmpty()) {
            text.typeface = normal
            text.color = WcColors.DIM
            text.textSize = minOf(wf * 0.042f, density * 15f)
            val msg = if (data.kindType.isBlank()) "오늘은 일정이 없어요" else "오늘은 시간대별 업무가 없어요"
            drawCenteredY(canvas, ellipsize(msg, text, contentRight - contentLeft), (contentLeft + contentRight) / 2f, (timelineTop + timelineBottom) / 2f, text, true)
        } else {
            val availH = timelineBottom - timelineTop
            val rowH = availH / rows.size
            val gap = minOf(rowH * 0.14f, density * 3f)
            val timeSizeStart = minOf(wf * 0.036f, rowH * 0.40f)
            val nameSizeStart = minOf(wf * 0.044f, rowH * 0.48f)
            val rowRadius = rowH * 0.24f
            for ((i, row) in rows.withIndex()) {
                val top = timelineTop + i * rowH + gap / 2f
                val bottom = timelineTop + (i + 1) * rowH - gap / 2f
                val rect = RectF(contentLeft, top, contentRight, bottom)
                paint.style = Paint.Style.FILL
                paint.color = if (row.current) WcColors.ACCENT_BLUE else WcColors.PANEL
                canvas.drawRoundRect(rect, rowRadius, rowRadius, paint)

                val fg = if (row.current) Color.WHITE else WcColors.TEXT
                val timeColor = if (row.current) Color.WHITE else WcColors.NAVY
                val innerPad = (bottom - top) * 0.12f + wf * 0.012f
                text.typeface = bold
                text.color = timeColor
                val timeSize = fitText(row.time, text, rect.width() * 0.40f, timeSizeStart, density * 4.5f)
                text.textSize = timeSize
                drawCenteredY(canvas, row.time, rect.left + innerPad, rect.centerY(), text, false)
                val timeW = text.measureText(row.time)

                val nameLeft = rect.left + innerPad + timeW + wf * 0.025f
                val nameMaxW = rect.right - innerPad - nameLeft
                if (nameMaxW > density * 8f) {
                    text.color = fg
                    val nameSize = fitText(row.name, text, nameMaxW, nameSizeStart, density * 5f)
                    text.textSize = nameSize
                    drawCenteredY(canvas, ellipsize(row.name, text, nameMaxW), nameLeft, rect.centerY(), text, false)
                }
            }
        }

        // ── 당일 내 직책 1줄 (v1.0.2) ──
        if (data.dutyLine != null) {
            val dutyCy = hf - pad - wf * 0.02f - memoH - dutyH / 2f
            val chipH = dutyH * 0.82f
            val chipRect = RectF(contentLeft, dutyCy - chipH / 2f, contentRight, dutyCy + chipH / 2f)
            paint.style = Paint.Style.FILL
            paint.color = WcColors.TPR.bg
            canvas.drawRoundRect(chipRect, chipH * 0.28f, chipH * 0.28f, paint)
            text.typeface = bold
            text.color = WcColors.TPR.text
            val dutySize = minOf(wf * 0.036f, density * 13f, chipH * 0.62f)
            text.textSize = dutySize
            val dutyText = "직책 " + data.dutyLine
            val dutyLeft = contentLeft + chipH * 0.32f
            val dutyMaxW = contentRight - chipH * 0.32f - dutyLeft
            if (dutyMaxW > density * 8f) {
                drawCenteredY(canvas, ellipsize(dutyText, text, dutyMaxW), dutyLeft, dutyCy, text, false)
            }
        }

        // ── 메모 1줄 ──
        if (data.memoLine != null) {
            val memoCy = hf - pad - wf * 0.02f - memoH / 2f
            val dotR = maxOf(density * 1.8f, wf * 0.010f)
            paint.style = Paint.Style.FILL
            paint.color = 0xFFF59E0B.toInt()
            canvas.drawCircle(contentLeft + dotR, memoCy, dotR, paint)
            text.typeface = normal
            text.color = WcColors.DIM
            val memoSize = minOf(wf * 0.036f, density * 13f, memoH * 0.7f)
            text.textSize = memoSize
            val memoLeft = contentLeft + dotR * 2f + wf * 0.014f
            val memoMaxW = contentRight - rightReserve - memoLeft
            if (memoMaxW > density * 8f) {
                drawCenteredY(canvas, ellipsize(data.memoLine, text, memoMaxW), memoLeft, memoCy, text, false)
            }
        }
        return bmp
    }

    private fun drawCenteredY(canvas: Canvas, s: String, x: Float, cy: Float, p: TextPaint, centerX: Boolean) {
        val fm = p.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        val drawX = if (centerX) x - p.measureText(s) / 2f else x
        canvas.drawText(s, drawX, baseline, p)
    }

    private fun fitText(s: String, paint: TextPaint, maxWidth: Float, startPx: Float, minPx: Float): Float {
        if (startPx <= 0f || maxWidth <= 0f) return minPx
        paint.textSize = startPx
        val tw = paint.measureText(s)
        if (tw <= maxWidth || tw <= 0f) return startPx
        return maxOf(minPx, startPx * maxWidth / tw)
    }

    private fun ellipsize(s: String, paint: TextPaint, maxWidth: Float): String {
        if (maxWidth <= 0f) return s
        return try {
            TextUtils.ellipsize(s, paint, maxWidth, TextUtils.TruncateAt.END).toString()
        } catch (e: Exception) {
            s
        }
    }
}

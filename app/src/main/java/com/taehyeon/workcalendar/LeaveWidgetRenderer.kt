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
 * v1.2.7 홈 화면 위젯 「근무 달력 · 연차·병가」 Bitmap 렌더러.
 *
 * - 2칸 요약 카드: 연차 잔여(formatLeaveBalance: "19일 5시간" / "0일") · 병가 잔여("10일")
 *   + 발생/사용 작은 보조 텍스트
 * - 아래 1줄: 오늘 근무 + 이번 달 연장근무 합계 (예: "오늘 TPR근무 11:30~20:30 · 연장 3h")
 * - 글자 크기·여백은 '가로 폭' 기준 → 리사이즈해도 1:1 비율 유지 (ImageView fitCenter)
 */
object LeaveWidgetRenderer {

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
        val data = WidgetData.buildLeave(repo.getLeave(), repo.daysSnapshot(), today)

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

        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawRoundRect(card, radius, radius, paint)
        canvas.save()
        canvas.clipPath(cardPath)
        CalendarBackgrounds.drawBackdrop(canvas, card, mode, opacity, photo, paint, wf * 0.5f)
        canvas.restore()

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * 1f
        paint.color = WcColors.BORDER
        val stroke = RectF(pad * 0.5f, pad * 0.5f, wf - pad * 0.5f, hf - pad * 0.5f)
        canvas.drawRoundRect(stroke, radius, radius, paint)

        val innerPad = pad + wf * 0.022f
        val rightReserve = density * 34f
        val bottomLineH = maxOf(wf * 0.085f, density * 22f)
        val gap = wf * 0.025f
        val cardsTop = pad + wf * 0.022f
        val cardsBottom = hf - pad - bottomLineH - wf * 0.01f
        val cardW = (wf - innerPad * 2 - gap) / 2f
        val cardH = (cardsBottom - cardsTop).coerceAtLeast(density * 24f)

        // ── 왼쪽: 연차 잔여 ──
        val annualRect = RectF(innerPad, cardsTop, innerPad + cardW, cardsTop + cardH)
        drawSummaryCard(
            canvas, paint, text, bold, normal,
            annualRect,
            caption = WorkStyle.displayLabel("연차") + " 잔여",
            captionColor = WcColors.LEAVE.text,
            bgColor = WcColors.LEAVE.bg,
            value = data.annualRemaining,
            valueColor = if (data.annualRemainingNegative) WcColors.SUN else 0xFF15803D.toInt(),
            sub = data.annualSub,
            subColor = WcColors.LEAVE.text,
            density = density
        )

        // ── 오른쪽: 병가 잔여 ──
        val sickRect = RectF(innerPad + cardW + gap, cardsTop, innerPad + cardW * 2 + gap, cardsTop + cardH)
        val sickValue = if (data.sickRemaining < 0) "-${-data.sickRemaining}일" else "${data.sickRemaining}일"
        drawSummaryCard(
            canvas, paint, text, bold, normal,
            sickRect,
            caption = WorkStyle.displayLabel("병가") + " 잔여",
            captionColor = WcColors.SICK.text,
            bgColor = WcColors.SICK.bg,
            value = sickValue,
            valueColor = if (data.sickRemainingNegative) WcColors.SUN else 0xFFBE123C.toInt(),
            sub = data.sickSub,
            subColor = WcColors.SICK.text,
            density = density
        )

        // ── 아래 1줄: 오늘 근무 + 이번 달 연장근무 합계 ──
        val bottomCy = hf - pad - bottomLineH / 2f
        val bottomText = "${data.todayLine} · ${data.monthOvertime}"
        text.typeface = bold
        text.color = WcColors.NAVY
        val bottomSize = minOf(wf * 0.040f, density * 14f)
        text.textSize = bottomSize
        val bottomMaxW = wf - innerPad - rightReserve - innerPad
        val fitted = fitText(bottomText, text, bottomMaxW, bottomSize, density * 5f)
        text.textSize = fitted
        drawCenteredY(canvas, ellipsize(bottomText, text, bottomMaxW), innerPad, bottomCy, text, false)

        return bmp
    }

    private fun drawSummaryCard(
        canvas: Canvas,
        paint: Paint,
        text: TextPaint,
        bold: Typeface,
        normal: Typeface,
        rect: RectF,
        caption: String,
        captionColor: Int,
        bgColor: Int,
        value: String,
        valueColor: Int,
        sub: String,
        subColor: Int,
        density: Float
    ) {
        val r = rect.width() * 0.14f
        paint.style = Paint.Style.FILL
        paint.color = bgColor
        canvas.drawRoundRect(rect, r, r, paint)

        val innerX = rect.left + rect.width() * 0.08f
        val innerMaxW = rect.width() * 0.84f

        val capSize = minOf(rect.width() * 0.105f, rect.height() * 0.15f, density * 14f).coerceAtLeast(density * 5f)
        text.typeface = bold
        text.color = captionColor
        text.textSize = fitText(caption, text, innerMaxW, capSize, density * 4.5f)
        drawCenteredY(canvas, caption, innerX, rect.top + rect.height() * 0.20f, text, false)

        val valueStart = minOf(rect.width() * 0.22f, rect.height() * 0.34f)
        text.color = valueColor
        text.textSize = fitText(value, text, innerMaxW, valueStart, density * 7f)
        drawCenteredY(canvas, value, innerX, rect.top + rect.height() * 0.52f, text, false)

        val subSize = minOf(rect.width() * 0.082f, rect.height() * 0.115f, density * 11f).coerceAtLeast(density * 4.2f)
        text.typeface = normal
        text.color = subColor
        text.textSize = fitText(sub, text, innerMaxW, subSize, density * 4f)
        drawCenteredY(canvas, ellipsize(sub, text, innerMaxW), innerX, rect.top + rect.height() * 0.82f, text, false)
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

package com.taehyeon.workcalendar

import kotlin.math.roundToInt

/**
 * 위젯 리사이즈 크기 계산 (v1.2.5).
 *
 * Android AppWidget 옵션 규약상 이름과 실제 방향이 엇갈려 있습니다.
 *  - 세로(portrait)  : 가로 = OPTION_APPWIDGET_MIN_WIDTH,  세로 = OPTION_APPWIDGET_MAX_HEIGHT
 *  - 가로(landscape) : 가로 = OPTION_APPWIDGET_MAX_WIDTH,  세로 = OPTION_APPWIDGET_MIN_HEIGHT
 * (세로일 때 폭은 더 좁고 높이는 더 크기 때문에 'min'이 폭, 'max'가 높이에 대응합니다.)
 *
 * 이 파일에는 Android 프레임워크에 의존하지 않는 순수 함수만 두어 JVM 단위 테스트로 검증합니다.
 */
object WidgetSizing {

    /** 과도한 메모리를 막기 위한 Bitmap 최대 픽셀 상한(비율은 유지한 채 축소). */
    const val MAX_WIDTH_PX = 1400
    const val MAX_HEIGHT_PX = 1800

    /** 런처가 아직 크기를 알려 주지 않았을 때 쓰는 기본 크기(dp). */
    const val DEFAULT_WIDTH_DP = 250f
    const val DEFAULT_HEIGHT_DP = 250f

    /** 이보다 작은 옵션 값은 비정상 · 미초기화 값으로 보고 무시합니다. */
    const val MIN_DP = 100

    data class SizeDp(val width: Float, val height: Float)
    data class SizePx(val width: Int, val height: Int)

    /**
     * AppWidget 옵션 4값(dp)과 화면 방향으로 이 위젯의 실제 dp 크기를 고릅니다.
     * 값이 비어 있거나 비정상이면 반대쪽 방향 값 → 기본값 순으로 보정합니다.
     */
    fun resolveDp(
        minWidthDp: Int,
        maxWidthDp: Int,
        minHeightDp: Int,
        maxHeightDp: Int,
        portrait: Boolean
    ): SizeDp {
        var w = if (portrait) minWidthDp else maxWidthDp
        var h = if (portrait) maxHeightDp else minHeightDp
        if (w < MIN_DP) w = if (portrait) maxWidthDp else minWidthDp
        if (h < MIN_DP) h = if (portrait) minHeightDp else maxHeightDp
        if (w < MIN_DP) w = DEFAULT_WIDTH_DP.toInt()
        if (h < MIN_DP) h = DEFAULT_HEIGHT_DP.toInt()
        return SizeDp(w.toFloat(), h.toFloat())
    }

    /**
     * dp 크기 → 실제 화면 픽셀 비율 그대로의 Bitmap 크기.
     * 상한(MAX_WIDTH_PX × MAX_HEIGHT_PX)을 넘으면 비율을 유지한 채 함께 축소합니다.
     */
    fun toPixels(
        widthDp: Float,
        heightDp: Float,
        density: Float,
        maxWidthPx: Int = MAX_WIDTH_PX,
        maxHeightPx: Int = MAX_HEIGHT_PX
    ): SizePx {
        val d = if (density > 0f) density else 1f
        var w = (widthDp * d).roundToInt().coerceAtLeast(1)
        var h = (heightDp * d).roundToInt().coerceAtLeast(1)
        val scale = minOf(1f, maxWidthPx.toFloat() / w, maxHeightPx.toFloat() / h)
        if (scale < 1f) {
            w = (w * scale).roundToInt().coerceAtLeast(1)
            h = (h * scale).roundToInt().coerceAtLeast(1)
        }
        return SizePx(w, h)
    }
}

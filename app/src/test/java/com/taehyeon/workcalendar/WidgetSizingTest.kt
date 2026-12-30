package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.2.5 위젯 리사이즈 크기 계산 JVM 단위 테스트.
 *  - Android AppWidget 옵션 규약(세로: MIN_WIDTH × MAX_HEIGHT, 가로: MAX_WIDTH × MIN_HEIGHT)
 *  - 값이 비어 있거나 비정상일 때 보정 · 기본값
 *  - dp → 실제 픽셀(비율 유지) · 최대 픽셀 상한(비율 유지 축소)
 */
class WidgetSizingTest {

    @Test
    fun portrait_usesMinWidthAndMaxHeight() {
        val s = WidgetSizing.resolveDp(
            minWidthDp = 320, maxWidthDp = 420, minHeightDp = 300, maxHeightDp = 458, portrait = true
        )
        assertEquals(320f, s.width, 0.001f)
        assertEquals(458f, s.height, 0.001f)
    }

    @Test
    fun landscape_usesMaxWidthAndMinHeight() {
        val s = WidgetSizing.resolveDp(
            minWidthDp = 320, maxWidthDp = 420, minHeightDp = 300, maxHeightDp = 458, portrait = false
        )
        assertEquals(420f, s.width, 0.001f)
        assertEquals(300f, s.height, 0.001f)
    }

    @Test
    fun tallerWidget_keepsWidthAndGrowsHeight() {
        val base = WidgetSizing.resolveDp(320, 420, 300, 358, true)
        val tall = WidgetSizing.resolveDp(320, 420, 300, 458, true)
        assertEquals(base.width, tall.width, 0.001f)
        assertTrue(tall.height > base.height)
        // 세로 비율이 실제 위젯 비율과 같아야 합니다.
        val basePx = WidgetSizing.toPixels(base.width, base.height, 2.75f)
        val tallPx = WidgetSizing.toPixels(tall.width, tall.height, 2.75f)
        assertEquals(880, basePx.width)
        assertEquals(985, basePx.height)
        assertEquals(880, tallPx.width)
        assertEquals(1260, tallPx.height)
        assertEquals(basePx.width.toFloat() / basePx.height, base.width / base.height, 0.002f)
        assertEquals(tallPx.width.toFloat() / tallPx.height, tall.width / tall.height, 0.002f)
    }

    @Test
    fun invalidValues_fallBackToOppositeOrientationThenDefault() {
        // 세로인데 MAX_HEIGHT 가 비어 있으면 → MIN_HEIGHT 사용
        val h = WidgetSizing.resolveDp(320, 0, 300, 0, true)
        assertEquals(320f, h.width, 0.001f)
        assertEquals(300f, h.height, 0.001f)

        // 모두 비어 있으면 기본값(250 × 250 dp)
        val d = WidgetSizing.resolveDp(0, 0, 0, 0, true)
        assertEquals(250f, d.width, 0.001f)
        assertEquals(250f, d.height, 0.001f)

        // 비정상적으로 작은 값(런처 미초기화)도 무시
        val tiny = WidgetSizing.resolveDp(10, 0, 10, 458, true)
        assertEquals(250f, tiny.width, 0.001f)
        assertEquals(458f, tiny.height, 0.001f)
    }

    @Test
    fun toPixels_matchesDensityExactlyUnderCap() {
        val px = WidgetSizing.toPixels(320f, 458f, 2.625f)
        assertEquals(840, px.width)
        assertEquals(1202, px.height) // 458 * 2.625 = 1202.25 → 반올림
    }

    @Test
    fun toPixels_capsLargeWidgetsWhileKeepingAspectRatio() {
        // 500dp × 800dp @2.75 = 1375 × 2200 px → 높이 상한 1800 에 맞춰 비율 유지 축소
        val px = WidgetSizing.toPixels(500f, 800f, 2.75f)
        assertTrue(px.width <= WidgetSizing.MAX_WIDTH_PX)
        assertTrue(px.height <= WidgetSizing.MAX_HEIGHT_PX)
        assertEquals(WidgetSizing.MAX_HEIGHT_PX, px.height)
        assertEquals(500f / 800f, px.width.toFloat() / px.height, 0.002f)

        // 가로가 상한을 넘는 경우
        val wide = WidgetSizing.toPixels(600f, 400f, 2.75f)
        assertTrue(wide.width <= WidgetSizing.MAX_WIDTH_PX)
        assertEquals(WidgetSizing.MAX_WIDTH_PX, wide.width)
        assertEquals(600f / 400f, wide.width.toFloat() / wide.height, 0.002f)
    }

    @Test
    fun toPixels_handlesZeroDensityAndTinySizesSafely() {
        val px = WidgetSizing.toPixels(200f, 150f, 0f)
        assertEquals(200, px.width)
        assertEquals(150, px.height)
        val tiny = WidgetSizing.toPixels(0.1f, 0.1f, 1f)
        assertTrue(tiny.width >= 1)
        assertTrue(tiny.height >= 1)
    }
}

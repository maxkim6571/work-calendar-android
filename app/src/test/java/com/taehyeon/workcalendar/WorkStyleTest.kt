package com.taehyeon.workcalendar

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.2.3 구분별 색상 프리셋 24종 · 표시 이름 변경 JVM 단위 테스트.
 * 내부 타입 키("TPR근무" 등)는 그대로 두고, 화면 표시용 이름·색만 바뀌는지 확인합니다.
 */
class WorkStyleTest {

    @After
    fun tearDown() {
        WorkStyle.resetForTest()
    }

    @Test
    fun colorPresets_24Unique_AndDefaultsMatchOriginalColors() {
        val presets = WcColors.COLOR_PRESETS
        assertEquals(24, presets.size)
        assertEquals(presets.size, presets.map { it.id }.toSet().size)
        assertEquals(presets.size, presets.map { it.label }.toSet().size)
        for (kind in WorkCalendarLogic.KINDS) {
            val id = WcColors.DEFAULT_PRESET_ID[kind]
            assertNotNull("기본 프리셋이 없습니다: $kind", id)
            val preset = WcColors.preset(id)
            assertNotNull(preset)
            // 기존 기본색(KIND_MAP)과 프리셋 색이 정확히 같아야 "기본색" 복원이 원래 색으로 돌아갑니다.
            assertEquals(WcColors.defaultKind(kind), preset!!.colors)
        }
    }

    @Test
    fun pastelPresets_haveBrightBackgroundAndDarkerText() {
        for (p in WcColors.COLOR_PRESETS) {
            val bgLum = luminance(p.colors.bg)
            val textLum = luminance(p.colors.text)
            assertTrue("${p.label}: 글자색이 배경보다 어두워야 합니다", textLum < bgLum)
            assertTrue("${p.label}: 배경은 밝은 파스텔이어야 합니다 (${bgLum})", bgLum >= 0.80)
            assertTrue("${p.label}: 글자색 대비가 충분해야 합니다", bgLum - textLum >= 0.35)
        }
    }

    @Test
    fun displayLabel_defaultIsTypeKey() {
        assertEquals("TPR근무", WorkStyle.displayLabel("TPR근무"))
        assertEquals("1층근무", WorkStyle.displayLabel("1층근무"))
        assertEquals("백룸근무", WorkStyle.displayLabel("백룸근무"))
        assertEquals("", WorkStyle.displayLabel(""))
        assertEquals("미정", WorkCalendarLogic.shiftText(null, null))
        assertEquals("TPR근무(11:30~20:30)", WorkCalendarLogic.shiftText("TPR근무", "11:30~20:30"))
        assertEquals("연차(하루종일)", WorkCalendarLogic.shiftText("연차", "하루종일"))
    }

    @Test
    fun displayLabel_overrideAppliesToShiftTextAndGroupBadge() {
        WorkStyle.setLabelsForTest(mapOf("TPR근무" to "오픈", "1층근무" to "매장"))
        assertEquals("오픈", WorkStyle.displayLabel("TPR근무"))
        assertEquals("오픈(11:30~20:30)", WorkCalendarLogic.shiftText("TPR근무", "11:30~20:30"))
        assertEquals("매장", WorkCalendarLogic.groupLabel("1층"))
        assertEquals("오픈", WorkCalendarLogic.groupLabel("TPR"))
        // 바꾸지 않은 구분은 그대로
        assertEquals("백룸근무", WorkStyle.displayLabel("백룸근무"))
        assertEquals("백룸근무", WorkCalendarLogic.groupLabel("백룸"))
        assertEquals("얼리팀", WorkCalendarLogic.groupLabel("얼리팀"))
    }

    @Test
    fun kindColors_customOverrideFallsBackToDefault() {
        val mint = WcColors.preset("mint")!!.colors
        WcColors.setCustomKindColors(mapOf("TPR근무" to mint))
        assertEquals(mint, WcColors.kind("TPR근무"))
        assertEquals(WcColors.defaultKind("1층근무"), WcColors.kind("1층근무"))
        assertEquals(WcColors.OFF, WcColors.kind(null))
        assertEquals(WcColors.OFF, WcColors.kind("없는구분"))
    }

    @Test
    fun presetLookup_unknownReturnsNull() {
        assertEquals(null, WcColors.preset(null))
        assertEquals(null, WcColors.preset(""))
        assertEquals(null, WcColors.preset("no-such-preset"))
        assertEquals("mint", WcColors.preset("mint")?.id)
    }

    private fun luminance(color: Int): Double {
        val r = (color shr 16 and 0xFF) / 255.0
        val g = (color shr 8 and 0xFF) / 255.0
        val b = (color and 0xFF) / 255.0
        return 0.299 * r + 0.587 * g + 0.114 * b
    }
}

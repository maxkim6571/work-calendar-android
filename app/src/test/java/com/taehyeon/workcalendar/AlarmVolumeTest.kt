package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.0.0 인앱 알람 소리 크기 슬라이더 — 시스템 알람 볼륨 단계(index) ↔ % 변환 순수 로직 JVM 단위 테스트.
 *
 *  - 슬라이더 단계는 폰의 시스템 알람 볼륨 최대 단계(AudioManager.getStreamMaxVolume(STREAM_ALARM), 보통 7)와 1:1
 *  - 단계 → % (반올림) · % → 단계 (반올림) · 범위 클램프 · 0% 라벨 · 안내 문구 · 볼륨 버튼 판별
 */
class AlarmVolumeTest {

    // ── 1. 최대 단계 · 클램프 ──

    @Test
    fun sanitizeMax_negativeBecomesZero() {
        assertEquals(0, AlarmVolumeLogic.sanitizeMax(-1))
        assertEquals(0, AlarmVolumeLogic.sanitizeMax(0))
        assertEquals(7, AlarmVolumeLogic.sanitizeMax(7))
    }

    @Test
    fun clampIndex_keepsIndexWithinRange() {
        assertEquals(0, AlarmVolumeLogic.clampIndex(-5, 7))
        assertEquals(0, AlarmVolumeLogic.clampIndex(0, 7))
        assertEquals(5, AlarmVolumeLogic.clampIndex(5, 7))
        assertEquals(7, AlarmVolumeLogic.clampIndex(7, 7))
        assertEquals(7, AlarmVolumeLogic.clampIndex(99, 7))
    }

    @Test
    fun clampIndex_returnsZeroWhenNoVolumeSteps() {
        assertEquals(0, AlarmVolumeLogic.clampIndex(4, 0))
        assertEquals(0, AlarmVolumeLogic.clampIndex(4, -2))
    }

    // ── 2. 단계 → % ──

    @Test
    fun percentOf_mapsZeroAndMaxToZeroAndFullPercent() {
        assertEquals(0, AlarmVolumeLogic.percentOf(0, 7))
        assertEquals(100, AlarmVolumeLogic.percentOf(7, 7))
    }

    @Test
    fun percentOf_roundsEachStepOfSevenStepSystemVolume() {
        // 삼성 등 일반 알람 볼륨 최대 단계 7 기준 (0·14·29·43·57·71·86·100)
        assertEquals(14, AlarmVolumeLogic.percentOf(1, 7))
        assertEquals(29, AlarmVolumeLogic.percentOf(2, 7))
        assertEquals(43, AlarmVolumeLogic.percentOf(3, 7))
        assertEquals(57, AlarmVolumeLogic.percentOf(4, 7))
        assertEquals(71, AlarmVolumeLogic.percentOf(5, 7))
        assertEquals(86, AlarmVolumeLogic.percentOf(6, 7))
        assertEquals(100, AlarmVolumeLogic.percentOf(7, 7))
    }

    @Test
    fun percentOf_handlesOtherMaxSteps() {
        assertEquals(33, AlarmVolumeLogic.percentOf(1, 3))
        assertEquals(67, AlarmVolumeLogic.percentOf(2, 3))
        assertEquals(20, AlarmVolumeLogic.percentOf(1, 5))
        assertEquals(13, AlarmVolumeLogic.percentOf(1, 8))
        assertEquals(38, AlarmVolumeLogic.percentOf(3, 8))
        assertEquals(63, AlarmVolumeLogic.percentOf(5, 8))
    }

    @Test
    fun percentOf_clampsOutOfRangeIndexAndZeroMax() {
        assertEquals(0, AlarmVolumeLogic.percentOf(-3, 7))
        assertEquals(100, AlarmVolumeLogic.percentOf(20, 7))
        assertEquals(0, AlarmVolumeLogic.percentOf(3, 0))
        assertEquals(0, AlarmVolumeLogic.percentOf(3, -1))
    }

    // ── 3. % → 단계 ──

    @Test
    fun indexForPercent_mapsEndpointsAndRounds() {
        assertEquals(0, AlarmVolumeLogic.indexForPercent(0, 7))
        assertEquals(7, AlarmVolumeLogic.indexForPercent(100, 7))
        assertEquals(1, AlarmVolumeLogic.indexForPercent(14, 7))
        assertEquals(2, AlarmVolumeLogic.indexForPercent(29, 7))
        assertEquals(3, AlarmVolumeLogic.indexForPercent(43, 7))
        assertEquals(4, AlarmVolumeLogic.indexForPercent(50, 7)) // 3.5 → 반올림 4
        assertEquals(4, AlarmVolumeLogic.indexForPercent(57, 7))
        assertEquals(5, AlarmVolumeLogic.indexForPercent(71, 7))
        assertEquals(6, AlarmVolumeLogic.indexForPercent(86, 7))
    }

    @Test
    fun indexForPercent_clampsPercentAndZeroMax() {
        assertEquals(0, AlarmVolumeLogic.indexForPercent(-20, 7))
        assertEquals(7, AlarmVolumeLogic.indexForPercent(150, 7))
        assertEquals(0, AlarmVolumeLogic.indexForPercent(50, 0))
        assertEquals(0, AlarmVolumeLogic.indexForPercent(80, -3))
    }

    @Test
    fun percentAndIndex_roundTripForEveryStep() {
        for (max in intArrayOf(3, 5, 7, 8, 13, 15)) {
            for (index in 0..max) {
                val percent = AlarmVolumeLogic.percentOf(index, max)
                assertEquals("max=$max index=$index", index, AlarmVolumeLogic.indexForPercent(percent, max))
            }
        }
    }

    // ── 4. % 라벨 ──

    @Test
    fun percentLabel_showsSilentAtZeroOtherwisePercent() {
        assertEquals("무음 (0%)", AlarmVolumeLogic.percentLabel(0))
        assertEquals("무음 (0%)", AlarmVolumeLogic.percentLabel(-10))
        assertEquals("14%", AlarmVolumeLogic.percentLabel(14))
        assertEquals("70%", AlarmVolumeLogic.percentLabel(70))
        assertEquals("100%", AlarmVolumeLogic.percentLabel(100))
        assertEquals("100%", AlarmVolumeLogic.percentLabel(140))
    }

    @Test
    fun labelFor_indexGivesReadablePercent() {
        assertEquals("무음 (0%)", AlarmVolumeLogic.labelFor(0, 7))
        assertEquals("71%", AlarmVolumeLogic.labelFor(5, 7))
        assertEquals("100%", AlarmVolumeLogic.labelFor(7, 7))
        assertEquals("무음 (0%)", AlarmVolumeLogic.labelFor(3, 0))
    }

    // ── 5. 소리 없음 판별 · 안내 문구 ──

    @Test
    fun isEffectivelySilent_onlyAtZeroPercent() {
        assertTrue(AlarmVolumeLogic.isEffectivelySilent(0, 7))
        assertTrue(AlarmVolumeLogic.isEffectivelySilent(-1, 7))
        assertFalse(AlarmVolumeLogic.isEffectivelySilent(1, 7))
        assertFalse(AlarmVolumeLogic.isEffectivelySilent(7, 7))
        assertTrue(AlarmVolumeLogic.isEffectivelySilent(0, 0))
    }

    @Test
    fun hintText_warnsWhenSilentModeSelectedEvenWithVolume() {
        val hint = AlarmVolumeLogic.hintText(5, 7, silentModeSelected = true)
        assertTrue(hint.contains("무음 (진동만)"))
        assertTrue(hint.contains("소리는 나지 않아요"))
        // 0%여도 '무음 (진동만)' 안내가 우선합니다.
        val hintZero = AlarmVolumeLogic.hintText(0, 7, silentModeSelected = true)
        assertEquals(hint, hintZero)
    }

    @Test
    fun hintText_warnsWhenAlarmVolumeIsZero() {
        val hint = AlarmVolumeLogic.hintText(0, 7, silentModeSelected = false)
        assertTrue(hint.contains("0%"))
        assertTrue(hint.contains("진동만"))
        assertTrue(hint.contains("슬라이더를 올리면"))
    }

    @Test
    fun hintText_isEmptyWhenSoundCanPlay() {
        assertEquals("", AlarmVolumeLogic.hintText(1, 7, silentModeSelected = false))
        assertEquals("", AlarmVolumeLogic.hintText(7, 7, silentModeSelected = false))
    }

    // ── 6. 하드웨어 볼륨 버튼 판별 ──

    @Test
    fun volumeKeyStep_readsUpAndDownOnly() {
        assertEquals(1, AlarmVolumeLogic.volumeKeyStep(android.view.KeyEvent.KEYCODE_VOLUME_UP))
        assertEquals(-1, AlarmVolumeLogic.volumeKeyStep(android.view.KeyEvent.KEYCODE_VOLUME_DOWN))
        assertEquals(0, AlarmVolumeLogic.volumeKeyStep(android.view.KeyEvent.KEYCODE_VOLUME_MUTE))
        assertEquals(0, AlarmVolumeLogic.volumeKeyStep(android.view.KeyEvent.KEYCODE_BACK))
        assertEquals(0, AlarmVolumeLogic.volumeKeyStep(android.view.KeyEvent.KEYCODE_POWER))
    }

    @Test
    fun isVolumeKey_trueOnlyForUpAndDown() {
        assertTrue(AlarmVolumeLogic.isVolumeKey(android.view.KeyEvent.KEYCODE_VOLUME_UP))
        assertTrue(AlarmVolumeLogic.isVolumeKey(android.view.KeyEvent.KEYCODE_VOLUME_DOWN))
        assertFalse(AlarmVolumeLogic.isVolumeKey(android.view.KeyEvent.KEYCODE_VOLUME_MUTE))
        assertFalse(AlarmVolumeLogic.isVolumeKey(android.view.KeyEvent.KEYCODE_HOME))
    }
}

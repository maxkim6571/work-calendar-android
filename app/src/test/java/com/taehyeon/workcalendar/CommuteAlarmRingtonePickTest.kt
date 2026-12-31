package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.3.9 시스템 알람음·벨소리 선택 결과 처리 JVM 단위 테스트.
 *
 *  - 시스템 선택창(ACTION_RINGTONE_PICKER)이 돌려주는 값을 구분합니다:
 *      · 기본 벨소리 상징 URI (content://settings/system/ringtone)
 *      · 기본 알람음 상징 URI (content://settings/system/alarm_alert)
 *      · 기본 알림음 상징 URI (content://settings/system/notification_sound)
 *      · 일반 벨소리·음악 URI
 *      · null (무음 또는 선택창 취소)
 *  - 표시 라벨이 즉시 바뀌는지(예전 "Hangouts Call" → "기본 벨소리 (負けないで 벨소리)") 확인합니다.
 */
class CommuteAlarmRingtonePickTest {

    private val oldCustom = CommuteAlarmSettings(
        soundMode = CommuteAlarmSoundPolicy.MODE_CUSTOM,
        soundUri = "content://media/external/audio/media/77",
        soundTitle = "Hangouts Call"
    )

    private val actualRingtoneTitle = "負けないで 벨소리"

    // ── 1. 기본 소리 URI 판별 ──

    @Test
    fun defaultSoundKind_recognizesAllThreeSettingsUris() {
        assertEquals(CommuteAlarmSoundPolicy.DefaultSoundKind.RINGTONE, CommuteAlarmSoundPolicy.defaultSoundKind(CommuteAlarmSoundPolicy.DEFAULT_RINGTONE_URI))
        assertEquals(CommuteAlarmSoundPolicy.DefaultSoundKind.ALARM, CommuteAlarmSoundPolicy.defaultSoundKind(CommuteAlarmSoundPolicy.DEFAULT_ALARM_URI))
        assertEquals(CommuteAlarmSoundPolicy.DefaultSoundKind.NOTIFICATION, CommuteAlarmSoundPolicy.defaultSoundKind(CommuteAlarmSoundPolicy.DEFAULT_NOTIFICATION_URI))
        assertTrue(CommuteAlarmSoundPolicy.isDefaultSoundUri("content://settings/system/ringtone"))
        assertTrue(CommuteAlarmSoundPolicy.isDefaultSoundUri("content://settings/system/alarm_alert"))
        assertTrue(CommuteAlarmSoundPolicy.isDefaultSoundUri("content://settings/system/notification_sound"))
    }

    @Test
    fun defaultSoundKind_handlesUserIdPrefixAndWhitespace() {
        assertEquals("content://settings/system/ringtone", CommuteAlarmSoundPolicy.canonicalUri("content://0@settings/system/ringtone"))
        assertEquals(CommuteAlarmSoundPolicy.DefaultSoundKind.RINGTONE, CommuteAlarmSoundPolicy.defaultSoundKind("content://0@settings/system/ringtone"))
        assertEquals(CommuteAlarmSoundPolicy.DefaultSoundKind.ALARM, CommuteAlarmSoundPolicy.defaultSoundKind("  content://10@settings/system/alarm_alert  "))
        assertEquals(CommuteAlarmSoundPolicy.DefaultSoundKind.NOTIFICATION, CommuteAlarmSoundPolicy.defaultSoundKind("content://settings/system/notification_sound"))
    }

    @Test
    fun defaultSoundKind_returnsNullForTrackAndBlank() {
        assertNull(CommuteAlarmSoundPolicy.defaultSoundKind("content://media/external/audio/media/77"))
        assertNull(CommuteAlarmSoundPolicy.defaultSoundKind("content://com.android.providers.media.documents/document/audio%3A123"))
        assertNull(CommuteAlarmSoundPolicy.defaultSoundKind(""))
        assertNull(CommuteAlarmSoundPolicy.defaultSoundKind("   "))
        assertNull(CommuteAlarmSoundPolicy.defaultSoundKind(null))
        assertFalse(CommuteAlarmSoundPolicy.isDefaultSoundUri("content://media/internal/audio/media/1"))
    }

    // ── 2. 표시 이름 ──

    @Test
    fun defaultSoundTitle_combinesBaseWithActualTitle() {
        assertEquals("기본 벨소리", CommuteAlarmSoundPolicy.DEFAULT_RINGTONE_TITLE)
        assertEquals("기본 벨소리 (負けないで 벨소리)", CommuteAlarmSoundPolicy.defaultSoundTitle(CommuteAlarmSoundPolicy.DefaultSoundKind.RINGTONE, actualRingtoneTitle))
        assertEquals("기본 알림음 (카톡)", CommuteAlarmSoundPolicy.defaultSoundTitle(CommuteAlarmSoundPolicy.DefaultSoundKind.NOTIFICATION, "카톡"))
        assertEquals("기본 알람음", CommuteAlarmSoundPolicy.defaultSoundTitle(CommuteAlarmSoundPolicy.DefaultSoundKind.ALARM, null))
    }

    @Test
    fun defaultSoundTitle_fallsBackToBaseWhenNoActualTitleOrAlreadyFormatted() {
        assertEquals("기본 벨소리", CommuteAlarmSoundPolicy.defaultSoundTitle(CommuteAlarmSoundPolicy.DefaultSoundKind.RINGTONE, null))
        assertEquals("기본 벨소리", CommuteAlarmSoundPolicy.defaultSoundTitle(CommuteAlarmSoundPolicy.DefaultSoundKind.RINGTONE, "   "))
        assertEquals("기본 벨소리", CommuteAlarmSoundPolicy.defaultSoundTitle(CommuteAlarmSoundPolicy.DefaultSoundKind.RINGTONE, "기본 벨소리"))
        // 이미 "기본 벨소리 (...)" 형태면 두 번 감싸지 않습니다.
        assertEquals("기본 벨소리 (負けないで 벨소리)", CommuteAlarmSoundPolicy.defaultSoundTitle(CommuteAlarmSoundPolicy.DefaultSoundKind.RINGTONE, "기본 벨소리 (負けないで 벨소리)"))
    }

    // ── 3. 선택 결과 반영 (버그 재현 → 수정) ──

    @Test
    fun applyPickedUri_defaultRingtone_changesLabelFromOldCustomToDefaultRingtone() {
        val updated = CommuteAlarmSoundPolicy.applyPickedUri(
            settings = oldCustom,
            pickedUri = CommuteAlarmSoundPolicy.DEFAULT_RINGTONE_URI,
            actualTitleOf = { actualRingtoneTitle }
        )
        assertEquals(CommuteAlarmSoundPolicy.MODE_CUSTOM, updated.soundMode)
        assertEquals("content://settings/system/ringtone", updated.soundUri)
        assertEquals("기본 벨소리 (負けないで 벨소리)", updated.soundTitle)
        assertEquals("기본 벨소리 (負けないで 벨소리)", CommuteAlarmSoundPolicy.displayTitle(updated))
        assertEquals("기본 벨소리 (負けないで 벨소리)", CommuteAlarmSoundPolicy.soundSummary(updated))
        // 예전 값("Hangouts Call")이 그대로 남지 않아야 합니다.
        assertTrue(CommuteAlarmSoundPolicy.displayTitle(updated) != "Hangouts Call")
    }

    @Test
    fun applyPickedUri_defaultRingtoneWithoutActualTitle_usesCleanBaseLabel() {
        val updated = CommuteAlarmSoundPolicy.applyPickedUri(
            settings = oldCustom,
            pickedUri = CommuteAlarmSoundPolicy.DEFAULT_RINGTONE_URI,
            actualTitleOf = { null }
        )
        assertEquals("content://settings/system/ringtone", updated.soundUri)
        assertEquals("기본 벨소리", updated.soundTitle)
        assertEquals("기본 벨소리", CommuteAlarmSoundPolicy.displayTitle(updated))
    }

    @Test
    fun applyPickedUri_defaultRingtone_actualTitleLookupFailureStillApplies() {
        val updated = CommuteAlarmSoundPolicy.applyPickedUri(
            settings = oldCustom,
            pickedUri = CommuteAlarmSoundPolicy.DEFAULT_RINGTONE_URI,
            actualTitleOf = { throw IllegalStateException("no access") }
        )
        assertEquals("기본 벨소리", updated.soundTitle)
        assertEquals("content://settings/system/ringtone", updated.soundUri)
    }

    @Test
    fun applyPickedUri_defaultRingtoneWithUserIdPrefix_storesCanonicalUri() {
        val updated = CommuteAlarmSoundPolicy.applyPickedUri(
            settings = oldCustom,
            pickedUri = "content://0@settings/system/ringtone",
            actualTitleOf = { actualRingtoneTitle }
        )
        assertEquals("content://settings/system/ringtone", updated.soundUri)
        assertEquals("기본 벨소리 (負けないで 벨소리)", updated.soundTitle)
    }

    @Test
    fun applyPickedUri_defaultAlarmSwitchesToDefaultMode() {
        val updated = CommuteAlarmSoundPolicy.applyPickedUri(
            settings = oldCustom,
            pickedUri = CommuteAlarmSoundPolicy.DEFAULT_ALARM_URI,
            actualTitleOf = { "알람 소리" }
        )
        assertEquals(CommuteAlarmSoundPolicy.MODE_DEFAULT, updated.soundMode)
        assertEquals("", updated.soundUri)
        assertEquals("기본 알람음", updated.soundTitle)
        assertEquals("기본 알람음", CommuteAlarmSoundPolicy.displayTitle(updated))
    }

    @Test
    fun applyPickedUri_defaultNotification_storesSymbolicUriWithTitle() {
        val updated = CommuteAlarmSoundPolicy.applyPickedUri(
            settings = oldCustom,
            pickedUri = CommuteAlarmSoundPolicy.DEFAULT_NOTIFICATION_URI,
            actualTitleOf = { "카톡" }
        )
        assertEquals(CommuteAlarmSoundPolicy.MODE_CUSTOM, updated.soundMode)
        assertEquals("content://settings/system/notification_sound", updated.soundUri)
        assertEquals("기본 알림음 (카톡)", updated.soundTitle)
    }

    @Test
    fun applyPickedUri_normalTrackUri_usesResolvedTitle() {
        val updated = CommuteAlarmSoundPolicy.applyPickedUri(
            settings = oldCustom,
            pickedUri = "content://media/internal/audio/media/25",
            trackTitleOf = { "Hangouts Call" }
        )
        assertEquals(CommuteAlarmSoundPolicy.MODE_CUSTOM, updated.soundMode)
        assertEquals("content://media/internal/audio/media/25", updated.soundUri)
        assertEquals("Hangouts Call", updated.soundTitle)
        assertEquals("Hangouts Call", CommuteAlarmSoundPolicy.displayTitle(updated))
    }

    @Test
    fun applyPickedUri_normalTrackUriWithoutTitle_fallsBackToLastSegment() {
        val updated = CommuteAlarmSoundPolicy.applyPickedUri(
            settings = oldCustom,
            pickedUri = "content://media/external/audio/media/99",
            trackTitleOf = { null }
        )
        assertEquals("99", updated.soundTitle)
        assertEquals("content://media/external/audio/media/99", updated.soundUri)
    }

    @Test
    fun applyPickedUri_normalTrackUri_titleLookupFailureFallsBackToLastSegment() {
        val updated = CommuteAlarmSoundPolicy.applyPickedUri(
            settings = oldCustom,
            pickedUri = "content://media/external/audio/media/99",
            trackTitleOf = { throw SecurityException("denied") }
        )
        assertEquals("99", updated.soundTitle)
    }

    @Test
    fun applyPickedUri_nullOrBlankTreatedAsDefaultAlarm() {
        val fromNull = CommuteAlarmSoundPolicy.applyPickedUri(settings = oldCustom, pickedUri = null)
        assertEquals(CommuteAlarmSoundPolicy.MODE_DEFAULT, fromNull.soundMode)
        assertEquals("", fromNull.soundUri)
        assertEquals("기본 알람음", fromNull.soundTitle)

        val fromBlank = CommuteAlarmSoundPolicy.applyPickedUri(settings = oldCustom, pickedUri = "   ")
        assertEquals(CommuteAlarmSoundPolicy.MODE_DEFAULT, fromBlank.soundMode)
        assertEquals("기본 알람음", fromBlank.soundTitle)
    }

    @Test
    fun applyPickedUri_keepsOtherSettingsIntact() {
        val base = oldCustom.copy(
            enabled = true,
            vibrate = false,
            skipThroughMillis = 123456789L
        )
        val updated = CommuteAlarmSoundPolicy.applyPickedUri(
            settings = base,
            pickedUri = CommuteAlarmSoundPolicy.DEFAULT_RINGTONE_URI,
            actualTitleOf = { actualRingtoneTitle }
        )
        assertEquals(base.enabled, updated.enabled)
        assertEquals(base.vibrate, updated.vibrate)
        assertEquals(base.skipThroughMillis, updated.skipThroughMillis)
        assertEquals(base.times1130, updated.times1130)
    }

    // ── 4. 재생 후보 · 보조 함수 ──

    @Test
    fun buildCandidates_symbolicDefaultRingtoneIsChosenFirst() {
        val symbolic = CommuteAlarmSettings(
            soundMode = CommuteAlarmSoundPolicy.MODE_CUSTOM,
            soundUri = CommuteAlarmSoundPolicy.DEFAULT_RINGTONE_URI,
            soundTitle = "기본 벨소리 (負けないで 벨소리)"
        )
        val c = CommuteAlarmSoundPolicy.buildCandidates(
            settings = symbolic,
            actualAlarmUri = "content://media/internal/audio/media/101",
            defaultAlarmUri = CommuteAlarmSoundPolicy.DEFAULT_ALARM_URI,
            actualRingtoneUri = "content://media/internal/audio/media/202",
            actualNotificationUri = "content://media/internal/audio/media/303",
            bundledRawUri = "android.resource://com.taehyeon.workcalendar/raw/default_commute_alarm"
        )
        assertEquals(CommuteAlarmSoundPolicy.STAGE_CHOSEN, c.first().stage)
        assertEquals(CommuteAlarmSoundPolicy.DEFAULT_RINGTONE_URI, c.first().uri)
    }

    @Test
    fun silenceModeStillHasNoCandidates() {
        val silent = CommuteAlarmSettings(
            soundMode = CommuteAlarmSoundPolicy.MODE_SILENT,
            soundUri = "",
            soundTitle = CommuteAlarmSoundPolicy.SILENT_TITLE
        )
        val c = CommuteAlarmSoundPolicy.buildCandidates(silent, null, CommuteAlarmSoundPolicy.DEFAULT_ALARM_URI, null, null, null)
        assertTrue(c.isEmpty())
        assertTrue(CommuteAlarmSoundPolicy.isSilent(silent))
    }

    @Test
    fun mediaUriFromDocumentUri_mapsSafAudioDocumentToMediaStoreUri() {
        assertEquals(
            "content://media/external/audio/media/123",
            CommuteAlarmSoundPolicy.mediaUriFromDocumentUri("content://com.android.providers.media.documents/document/audio%3A123")
        )
        assertEquals(
            "content://media/external/audio/media/456",
            CommuteAlarmSoundPolicy.mediaUriFromDocumentUri("content://com.android.providers.media.documents/document/audio:456")
        )
        assertNull(CommuteAlarmSoundPolicy.mediaUriFromDocumentUri("content://com.android.providers.media.documents/document/video%3A123"))
        assertNull(CommuteAlarmSoundPolicy.mediaUriFromDocumentUri("content://media/external/audio/media/123"))
        assertNull(CommuteAlarmSoundPolicy.mediaUriFromDocumentUri(null))
    }
}

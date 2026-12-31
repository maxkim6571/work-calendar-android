package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * v1.2.9 다단계 알람음 재생 폴백 단위 테스트.
 *
 *  - 후보 순서: chosen → actualAlarm → defaultAlarm → ringtone → notification → bundledRaw
 *  - 각 단계 실패(IOException · SecurityException 등) 시 다음 단계로 넘어가고,
 *    마지막 앱 내장 알람음(bundledRaw)까지 실패하면 SILENT(진동만)로 폴백합니다.
 */
class CommuteAlarmSoundFallbackTest {

    private val custom = CommuteAlarmSettings(
        soundMode = CommuteAlarmSoundPolicy.MODE_CUSTOM,
        soundUri = "content://music/picked",
        soundTitle = "내 음악"
    )

    private val actualAlarm = "content://media/internal/audio/media/101"
    private val settingsAlarm = "content://settings/system/alarm_alert"
    private val ringtone = "content://media/internal/audio/media/202"
    private val notification = "content://media/internal/audio/media/303"
    private val bundled = "android.resource://com.taehyeon.workcalendar/raw/default_commute_alarm"

    private fun candidatesFor(settings: CommuteAlarmSettings) = CommuteAlarmSoundPolicy.buildCandidates(
        settings = settings,
        actualAlarmUri = actualAlarm,
        defaultAlarmUri = settingsAlarm,
        actualRingtoneUri = ringtone,
        actualNotificationUri = notification,
        bundledRawUri = bundled
    )

    // ── 1. 후보 순서 ──

    @Test
    fun buildCandidates_customMode_ordersChosenThenSystemThenBundled() {
        val c = candidatesFor(custom)
        assertEquals(
            listOf(
                CommuteAlarmSoundPolicy.STAGE_CHOSEN,
                CommuteAlarmSoundPolicy.STAGE_ACTUAL_ALARM,
                CommuteAlarmSoundPolicy.STAGE_DEFAULT_ALARM,
                CommuteAlarmSoundPolicy.STAGE_RINGTONE,
                CommuteAlarmSoundPolicy.STAGE_NOTIFICATION,
                CommuteAlarmSoundPolicy.STAGE_BUNDLED_RAW
            ),
            c.map { it.stage }
        )
        assertEquals(
            listOf("content://music/picked", actualAlarm, settingsAlarm, ringtone, notification, bundled),
            c.map { it.uri }
        )
    }

    @Test
    fun buildCandidates_defaultMode_skipsChosen() {
        val c = candidatesFor(CommuteAlarmSettings())
        assertEquals(
            listOf(
                CommuteAlarmSoundPolicy.STAGE_ACTUAL_ALARM,
                CommuteAlarmSoundPolicy.STAGE_DEFAULT_ALARM,
                CommuteAlarmSoundPolicy.STAGE_RINGTONE,
                CommuteAlarmSoundPolicy.STAGE_NOTIFICATION,
                CommuteAlarmSoundPolicy.STAGE_BUNDLED_RAW
            ),
            c.map { it.stage }
        )
    }

    @Test
    fun buildCandidates_deduplicatesSameUriKeepingFirstStage() {
        val c = CommuteAlarmSoundPolicy.buildCandidates(
            settings = custom,
            actualAlarmUri = "content://music/picked",   // chosen 과 같은 URI → 건너뜀
            defaultAlarmUri = settingsAlarm,
            actualRingtoneUri = settingsAlarm,          // defaultAlarm 과 같은 URI → 건너뜀
            actualNotificationUri = notification,
            bundledRawUri = bundled
        )
        assertEquals(
            listOf(
                CommuteAlarmSoundPolicy.STAGE_CHOSEN,
                CommuteAlarmSoundPolicy.STAGE_DEFAULT_ALARM,
                CommuteAlarmSoundPolicy.STAGE_NOTIFICATION,
                CommuteAlarmSoundPolicy.STAGE_BUNDLED_RAW
            ),
            c.map { it.stage }
        )
    }

    @Test
    fun buildCandidates_skipsBlankAndNullUris() {
        val c = CommuteAlarmSoundPolicy.buildCandidates(
            settings = CommuteAlarmSettings(),
            actualAlarmUri = null,
            defaultAlarmUri = "   ",
            actualRingtoneUri = null,
            actualNotificationUri = "",
            bundledRawUri = bundled
        )
        assertEquals(listOf(CommuteAlarmSoundPolicy.Candidate(CommuteAlarmSoundPolicy.STAGE_BUNDLED_RAW, bundled)), c)
    }

    @Test
    fun buildCandidates_silentMode_returnsEmpty() {
        val silent = CommuteAlarmSettings(soundMode = CommuteAlarmSoundPolicy.MODE_SILENT)
        assertTrue(candidatesFor(silent).isEmpty())
    }

    // ── 2. 다단계 재생 순서 ──

    @Test
    fun play_customFails_actualAlarmSucceeds() {
        val tried = ArrayList<String>()
        val out = CommuteAlarmSoundPolicy.playWithCandidates(custom, candidatesFor(custom)) { uri ->
            tried.add(uri)
            if (uri != actualAlarm) throw IOException("열 수 없음")
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.DEFAULT, out.source)
        assertEquals(CommuteAlarmSoundPolicy.STAGE_ACTUAL_ALARM, out.stage)
        assertEquals(actualAlarm, out.uri)
        assertTrue(out.fallbackUsed)
        assertEquals(listOf("content://music/picked", actualAlarm), tried)
        assertEquals(listOf("custom:IOException"), out.errors)
    }

    @Test
    fun play_defaultMode_actualAlarmSucceeds_notFallback() {
        val s = CommuteAlarmSettings()
        val out = CommuteAlarmSoundPolicy.playWithCandidates(s, candidatesFor(s)) { uri ->
            if (uri != actualAlarm) throw IOException("x")
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.DEFAULT, out.source)
        assertEquals(CommuteAlarmSoundPolicy.STAGE_ACTUAL_ALARM, out.stage)
        assertFalse(out.fallbackUsed)
        assertTrue(out.errors.isEmpty())
    }

    @Test
    fun play_defaultMode_actualAlarmNull_fallsThroughToDefaultAlarm() {
        val s = CommuteAlarmSettings()
        val c = CommuteAlarmSoundPolicy.buildCandidates(s, null, settingsAlarm, ringtone, notification, bundled)
        val tried = ArrayList<String>()
        val out = CommuteAlarmSoundPolicy.playWithCandidates(s, c) { uri ->
            tried.add(uri)
            if (uri != settingsAlarm) throw IOException("x")
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.DEFAULT, out.source)
        assertEquals(CommuteAlarmSoundPolicy.STAGE_DEFAULT_ALARM, out.stage)
        assertEquals(settingsAlarm, out.uri)
        assertFalse(out.fallbackUsed)
        assertEquals(listOf(settingsAlarm), tried)
    }

    @Test
    fun play_defaultMode_alarmStagesFail_ringtoneSucceedsIsFallback() {
        val s = CommuteAlarmSettings()
        val tried = ArrayList<String>()
        val out = CommuteAlarmSoundPolicy.playWithCandidates(s, candidatesFor(s)) { uri ->
            tried.add(uri)
            if (uri != ringtone) throw SecurityException("막힘")
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.DEFAULT, out.source)
        assertEquals(CommuteAlarmSoundPolicy.STAGE_RINGTONE, out.stage)
        assertEquals(ringtone, out.uri)
        assertTrue(out.fallbackUsed)
        assertEquals(listOf(actualAlarm, settingsAlarm, ringtone), tried)
        assertEquals(listOf("actualAlarm:SecurityException", "default:SecurityException"), out.errors)
    }

    @Test
    fun play_usesNotificationStageBeforeBundled() {
        val s = CommuteAlarmSettings()
        val tried = ArrayList<String>()
        val out = CommuteAlarmSoundPolicy.playWithCandidates(s, candidatesFor(s)) { uri ->
            tried.add(uri)
            if (uri != notification && uri != bundled) throw IOException("x")
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.DEFAULT, out.source)
        assertEquals(CommuteAlarmSoundPolicy.STAGE_NOTIFICATION, out.stage)
        assertEquals(notification, out.uri)
        assertTrue(out.fallbackUsed)
        assertEquals(listOf(actualAlarm, settingsAlarm, ringtone, notification), tried)
    }

    @Test
    fun play_allSystemStagesFail_bundledRawSucceeds() {
        val s = CommuteAlarmSettings()
        val tried = ArrayList<String>()
        val out = CommuteAlarmSoundPolicy.playWithCandidates(s, candidatesFor(s)) { uri ->
            tried.add(uri)
            if (uri != bundled) throw IOException("열 수 없음")
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.BUNDLED, out.source)
        assertEquals(CommuteAlarmSoundPolicy.STAGE_BUNDLED_RAW, out.stage)
        assertEquals(bundled, out.uri)
        assertTrue(out.fallbackUsed)
        assertEquals(listOf(actualAlarm, settingsAlarm, ringtone, notification, bundled), tried)
        assertEquals(
            listOf(
                "actualAlarm:IOException",
                "default:IOException",
                "ringtone:IOException",
                "notification:IOException"
            ),
            out.errors
        )
    }

    @Test
    fun play_customAndAllStagesFail_bundledRawSucceeds() {
        val tried = ArrayList<String>()
        val out = CommuteAlarmSoundPolicy.playWithCandidates(custom, candidatesFor(custom)) { uri ->
            tried.add(uri)
            if (uri != bundled) throw IOException("fail")
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.BUNDLED, out.source)
        assertEquals(CommuteAlarmSoundPolicy.STAGE_BUNDLED_RAW, out.stage)
        assertTrue(out.fallbackUsed)
        assertEquals(6, tried.size)
        assertEquals(
            listOf("custom", "actualAlarm", "default", "ringtone", "notification"),
            out.errors.map { it.substringBefore(':') }
        )
    }

    @Test
    fun play_allStagesIncludingBundledFail_fallsBackToSilent() {
        val s = CommuteAlarmSettings()
        val out = CommuteAlarmSoundPolicy.playWithCandidates(s, candidatesFor(s)) { throw IOException("fail") }
        assertEquals(CommuteAlarmSoundPolicy.Source.SILENT, out.source)
        assertNull(out.uri)
        assertNull(out.stage)
        assertTrue(out.fallbackUsed)
        assertEquals(5, out.errors.size)
        assertEquals("bundledRaw:IOException", out.errors.last())
    }

    @Test
    fun play_silentMode_neverCallsPlay() {
        val silent = CommuteAlarmSettings(soundMode = CommuteAlarmSoundPolicy.MODE_SILENT)
        val called = AtomicBoolean(false)
        val out = CommuteAlarmSoundPolicy.playWithCandidates(silent, listOf(
            CommuteAlarmSoundPolicy.Candidate(CommuteAlarmSoundPolicy.STAGE_BUNDLED_RAW, bundled)
        )) {
            called.set(true)
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.SILENT, out.source)
        assertFalse(out.fallbackUsed)
        assertFalse(called.get())
        assertTrue(out.errors.isEmpty())
    }

    // ── 3. 사용자 안내 메시지 ──

    @Test
    fun fallbackNotice_tellsWhichSoundReplacedIt() {
        // 기본 모드에서 앱 내장 알람음으로 재생
        val bundledOut = CommuteAlarmSoundPolicy.Outcome<Unit>(
            CommuteAlarmSoundPolicy.Source.BUNDLED, bundled, Unit, true,
            listOf("actualAlarm:IOException"), CommuteAlarmSoundPolicy.STAGE_BUNDLED_RAW
        )
        assertEquals(
            "기본 알람음 대신 앱 내장 알람음으로 재생했어요.",
            CommuteAlarmSoundPolicy.fallbackNotice(CommuteAlarmSettings(), bundledOut)
        )
        // 선택 음악 실패 → 앱 내장 알람음
        assertEquals(
            "선택한 소리를 재생하지 못해 앱 내장 알람음으로 대신 재생했어요.",
            CommuteAlarmSoundPolicy.fallbackNotice(custom, bundledOut)
        )
        // 선택 음악 실패 → 기본 알람음
        val alarmOut = CommuteAlarmSoundPolicy.Outcome<Unit>(
            CommuteAlarmSoundPolicy.Source.DEFAULT, actualAlarm, Unit, true,
            listOf("custom:IOException"), CommuteAlarmSoundPolicy.STAGE_ACTUAL_ALARM
        )
        assertEquals(
            "선택한 소리를 재생하지 못해 기본 알람음으로 대신 재생했어요.",
            CommuteAlarmSoundPolicy.fallbackNotice(custom, alarmOut)
        )
        // 기본 모드에서 기본 벨소리로 재생
        val ringOut = CommuteAlarmSoundPolicy.Outcome<Unit>(
            CommuteAlarmSoundPolicy.Source.DEFAULT, ringtone, Unit, true,
            listOf("actualAlarm:IOException"), CommuteAlarmSoundPolicy.STAGE_RINGTONE
        )
        assertEquals(
            "기본 알람음 대신 기본 벨소리로 재생했어요.",
            CommuteAlarmSoundPolicy.fallbackNotice(CommuteAlarmSettings(), ringOut)
        )
        // 모두 실패 → 진동 안내
        val silentOut = CommuteAlarmSoundPolicy.Outcome<Unit>(
            CommuteAlarmSoundPolicy.Source.SILENT, null, null, true,
            listOf("bundledRaw:IOException"), null
        )
        assertEquals(
            "소리를 재생하지 못했어요. 진동으로 대신 울려요.",
            CommuteAlarmSoundPolicy.fallbackNotice(CommuteAlarmSettings(), silentOut)
        )
        // 정상 재생 → 안내 없음
        val okOut = CommuteAlarmSoundPolicy.Outcome<Unit>(
            CommuteAlarmSoundPolicy.Source.DEFAULT, actualAlarm, Unit, false, emptyList(),
            CommuteAlarmSoundPolicy.STAGE_ACTUAL_ALARM
        )
        assertNull(CommuteAlarmSoundPolicy.fallbackNotice(CommuteAlarmSettings(), okOut))
        // 무음 모드 → 안내 없음
        val silentMode = CommuteAlarmSettings(soundMode = CommuteAlarmSoundPolicy.MODE_SILENT)
        assertNull(CommuteAlarmSoundPolicy.fallbackNotice(silentMode, silentOut))
    }

    // ── 4. 버전 · 변경 이력 ──

    @Test
    fun changelog_v129MentionsMultiStageFallbackAndBundledSound() {
        val entry = AppChangelog.ENTRIES.first()
        assertEquals("1.2.9", entry.version)
        assertEquals("2026-12-31", entry.date)
        val text = entry.items.joinToString("\n")
        assertTrue(text.contains("다단계 폴백"))
        assertTrue(text.contains("앱 내장 알람음"))
        assertTrue(text.contains("getActualDefaultRingtoneUri"))
        assertTrue(text.contains("default_commute_alarm.wav"))
    }
}

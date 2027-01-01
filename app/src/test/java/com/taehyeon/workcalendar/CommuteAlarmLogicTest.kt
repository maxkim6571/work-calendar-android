package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * v1.2.8 인앱 자동 출근 알람 JVM 단위 테스트:
 *  - 11:30 / 12:30 기본 알람 시각 · OFF · 전일 연차 · 전일 병가 · 부분 연차
 *  - 지난 시각 스킵 · 다음날(다음 출근일) 넘어감 · 정확한 경계 시각
 *  - 커스텀 목록 파싱 · 중복 제거 · 정렬 · 검증
 *  - 개별 ON/OFF · 추가 · 삭제 · 기본값 · 다음 알람 건너뛰기
 *  - 알람음 URI/제목 저장 · 표시 정규화와 재생 실패 시 기본 알람음 자동 폴백 정책
 */
class CommuteAlarmLogicTest {

    private val zone: ZoneId = ZoneId.of("Asia/Seoul")
    private val on = CommuteAlarmSettings(enabled = true)

    @Before
    fun setUp() {
        WorkStyle.resetForTest()
    }

    private fun work1130() = DayInfo(type = "TPR근무", time = "11:30~20:30")

    private fun work1230() = DayInfo(type = "1층근무", time = "12:30~21:30")

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    private val default1130 = listOf("09:00", "09:30", "10:00", "10:20")
    private val default1230 = listOf("09:00", "09:30", "10:00", "11:00", "11:20")

    // ── 1. 기본 규칙 ──

    @Test
    fun alarmTimes_1130Shift_usesDefaultTimes() {
        assertEquals(default1130, CommuteAlarmLogic.alarmTimesForDay(work1130(), on))
        assertEquals(CommuteAlarmLogic.DEFAULT_TIMES_1130, default1130)
    }

    @Test
    fun alarmTimes_1230Shift_usesDefaultTimes() {
        assertEquals(default1230, CommuteAlarmLogic.alarmTimesForDay(work1230(), on))
        assertEquals(CommuteAlarmLogic.DEFAULT_TIMES_1230, default1230)
    }

    @Test
    fun alarmTimes_offAndNull_haveNoAlarm() {
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(DayInfo(type = "OFF", time = "하루종일"), on).isEmpty())
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(DayInfo(type = "연장근무", time = "하루종일"), on).isEmpty())
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(DayInfo(type = "", time = ""), on).isEmpty())
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(null, on).isEmpty())
    }

    @Test
    fun alarmTimes_fullDayAnnualLeave_hasNoAlarm() {
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(DayInfo(type = "연차", time = "하루종일"), on).isEmpty())
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(DayInfo(type = "연차", time = "하루종일", leaveHours = 8.0), on).isEmpty())
        assertTrue(
            CommuteAlarmLogic.alarmTimesForDay(
                DayInfo(type = "연차", time = "하루종일", leaveStart = "11:30", leaveEnd = "20:30"),
                on
            ).isEmpty()
        )
    }

    @Test
    fun alarmTimes_fullDaySickLeave_hasNoAlarm() {
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(DayInfo(type = "병가", time = "하루종일"), on).isEmpty())
    }

    // ── 2. 부분 연차 ──

    @Test
    fun alarmTimes_partialLeave_afterShiftStart_keepsNormalAlarm() {
        // 근무일 부분 연차 17:30~20:30 (출근 뒤 시간대) → 정상 출근 알람 유지
        val day = DayInfo(type = "TPR근무", time = "11:30~20:30", leaveHours = 3.0, leaveStart = "17:30", leaveEnd = "20:30")
        assertEquals(default1130, CommuteAlarmLogic.alarmTimesForDay(day, on))
    }

    @Test
    fun alarmTimes_partialLeaveWithoutRange_keepsNormalAlarm() {
        // 시간만 적은 부분 연차(4시간 반차) → 정상 출근 기준
        val day = DayInfo(type = "TPR근무", time = "11:30~20:30", leaveHours = 4.0)
        assertEquals(default1130, CommuteAlarmLogic.alarmTimesForDay(day, on))
        val day1230 = DayInfo(type = "백룸근무", time = "12:30~21:30", leaveHours = 4.0)
        assertEquals(default1230, CommuteAlarmLogic.alarmTimesForDay(day1230, on))
    }

    @Test
    fun alarmTimes_partialLeave_startingAtOrBeforeShift_skipsAlarm() {
        // 연차 시작이 출근 시작과 같거나 더 이르면 출근하지 않는 것으로 판단 → 알람 생략
        val startsAtShift = DayInfo(type = "TPR근무", time = "11:30~20:30", leaveHours = 4.0, leaveStart = "11:30", leaveEnd = "15:30")
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(startsAtShift, on).isEmpty())
        val startsBeforeShift = DayInfo(type = "TPR근무", time = "11:30~20:30", leaveHours = 4.0, leaveStart = "09:00", leaveEnd = "13:00")
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(startsBeforeShift, on).isEmpty())
        val lateShift = DayInfo(type = "1층근무", time = "12:30~21:30", leaveHours = 3.0, leaveStart = "12:30", leaveEnd = "15:30")
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(lateShift, on).isEmpty())
        val lateShiftLateLeave = DayInfo(type = "1층근무", time = "12:30~21:30", leaveHours = 3.0, leaveStart = "18:30", leaveEnd = "21:30")
        assertEquals(default1230, CommuteAlarmLogic.alarmTimesForDay(lateShiftLateLeave, on))
    }

    @Test
    fun alarmTimes_partialLeaveType_usesOriginalShift() {
        // '연차' 구분이지만 하루(8시간)를 다 쓰지 않은 부분 연차 → 원래 스케줄의 근무 시작 시각 기준
        val partial = DayInfo(
            type = "연차", time = "하루종일", leaveHours = 3.0, leaveStart = "17:30", leaveEnd = "20:30",
            original = DayRef("TPR근무", "12:30~21:30")
        )
        assertEquals(default1230, CommuteAlarmLogic.alarmTimesForDay(partial, on))
        // 연차 시작이 원래 출근 시각과 같으면 생략
        val fromStart = partial.copy(leaveStart = "12:30", leaveEnd = "15:30")
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(fromStart, on).isEmpty())
        // 시간대 없는 부분 연차 + 원래 스케줄 11:30 → 11:30 기준
        val noRange = DayInfo(type = "연차", time = "하루종일", leaveHours = 4.0, original = DayRef("TPR근무", "11:30~20:30"))
        assertEquals(default1130, CommuteAlarmLogic.alarmTimesForDay(noRange, on))
        // 원래 스케줄이 없으면 11:30 기준
        val noOriginal = DayInfo(type = "연차", time = "하루종일", leaveHours = 4.0)
        assertEquals(default1130, CommuteAlarmLogic.alarmTimesForDay(noOriginal, on))
    }

    // ── 3. 개별 ON/OFF · 커스텀 목록 ──

    @Test
    fun alarmTimes_respectsPerAlarmEnabledToggle() {
        val list = CommuteAlarmLogic.toggleAlarm(CommuteAlarmLogic.DEFAULT_ALARMS_1130, "09:30", false)
        val custom = on.copy(times1130 = list)
        assertEquals(listOf("09:00", "10:00", "10:20"), CommuteAlarmLogic.alarmTimesForDay(work1130(), custom))
        // 모두 끄면 알람 없음
        val allOff = list.map { it.copy(enabled = false) }
        assertTrue(CommuteAlarmLogic.alarmTimesForDay(work1130(), on.copy(times1130 = allOff)).isEmpty())
        // 다시 켜기
        val backOn = CommuteAlarmLogic.toggleAlarm(list, "09:30", true)
        assertEquals(default1130, CommuteAlarmLogic.alarmTimesForDay(work1130(), on.copy(times1130 = backOn)))
    }

    @Test
    fun alarmTimes_customList_normalizesAndFiltersAfterShiftStart() {
        val custom = on.copy(
            times1130 = listOf(
                CommuteAlarmTime("10:15"),
                CommuteAlarmTime("9:00"),
                CommuteAlarmTime("11:30"),
                CommuteAlarmTime("09:00"),
                CommuteAlarmTime("12:00")
            )
        )
        // 정렬 · 중복 제거 · 출근 시작(11:30)보다 이른 시각만
        assertEquals(listOf("09:00", "10:15"), CommuteAlarmLogic.alarmTimesForDay(work1130(), custom))
    }

    @Test
    fun parseAlarmTimes_dedupesSortsAndValidates() {
        val raw = "10:20, 9:00, 9:00, 10:00, 25:00, abc, 09:30, 9:05, 24:00"
        assertEquals(listOf("09:00", "09:05", "09:30", "10:00", "10:20"), CommuteAlarmLogic.parseAlarmTimes(raw))
        assertEquals(listOf("25:00", "abc", "24:00"), CommuteAlarmLogic.invalidAlarmTokens(raw))
        assertEquals("09:00, 09:30, 10:00", CommuteAlarmLogic.formatAlarmTimes(listOf("10:00", "9:30", "09:00", "09:00")))
        assertEquals("09:05", CommuteAlarmLogic.normalizeTimeToken("9:5"))
        assertNull(CommuteAlarmLogic.normalizeTimeToken("24:00"))
        assertNull(CommuteAlarmLogic.normalizeTimeToken(""))
        assertTrue(CommuteAlarmLogic.isValidTimeToken("23:59"))
        assertFalse(CommuteAlarmLogic.isValidTimeToken("12:60"))
    }

    @Test
    fun parseAlarms_supportsEnabledFlagsAndEncoding() {
        val alarms = CommuteAlarmLogic.parseAlarms("10:00=1, 09:00=off, 09:30, 10:00=1, 08:00=0")
        assertEquals(
            listOf(
                CommuteAlarmTime("08:00", false),
                CommuteAlarmTime("09:00", false),
                CommuteAlarmTime("09:30", true),
                CommuteAlarmTime("10:00", true)
            ),
            alarms
        )
        val encoded = CommuteAlarmLogic.encodeAlarms(alarms)
        assertEquals("08:00=0, 09:00=0, 09:30=1, 10:00=1", encoded)
        assertEquals(alarms, CommuteAlarmLogic.parseAlarms(encoded))
        // 쉼표만 있는 기본 문자열 → 모두 ON
        assertEquals(CommuteAlarmLogic.DEFAULT_ALARMS_1130, CommuteAlarmLogic.parseAlarms(CommuteAlarmLogic.DEFAULT_TIMES_1130_TEXT))
        assertEquals(
            listOf(CommuteAlarmTime("09:00", false), CommuteAlarmTime("10:00", true)),
            CommuteAlarmLogic.parseAlarms("10:00, 9:00=0, 10:00=1")
        )
    }

    @Test
    fun addToggleRemoveAndSuggest_nextAlarmTime() {
        val base = CommuteAlarmLogic.DEFAULT_ALARMS_1130
        assertNull(CommuteAlarmLogic.addAlarm(base, "09:00"))
        assertNull(CommuteAlarmLogic.addAlarm(base, "99:99"))
        val added = CommuteAlarmLogic.addAlarm(base, "8:15")!!
        assertEquals(CommuteAlarmTime("08:15", true), added.first())
        assertEquals(5, added.size)
        val removed = CommuteAlarmLogic.removeAlarm(added, "09:30")
        assertFalse(removed.any { it.time == "09:30" })
        assertEquals(4, removed.size)
        val toggled = CommuteAlarmLogic.toggleAlarm(removed, "10:00", false)
        assertFalse(toggled.first { it.time == "10:00" }.enabled)
        assertEquals("10:50", CommuteAlarmLogic.suggestNextAlarmTime(base))
        assertEquals("09:00", CommuteAlarmLogic.suggestNextAlarmTime(emptyList()))
        // 없는 시각 토글은 그대로
        assertEquals(removed, CommuteAlarmLogic.toggleAlarm(removed, "07:00", false))
    }

    // ── 4. 다음 알람 1건 · 지난 시각 스킵 · 다음날 넘어감 ──

    @Test
    fun nextAlarm_skipsPastTimes() {
        val days = mapOf("2026-12-31" to work1130())
        val next = CommuteAlarmLogic.nextAlarmTrigger(days, on, at(2026, 12, 31, 9, 45), zone)!!
        assertEquals(LocalDate.of(2026, 12, 31), next.date)
        assertEquals("10:00", next.time)
        assertEquals("11:30", next.shiftStart)
        assertEquals("11:30 출근", next.label)
        assertEquals("TPR근무", next.shiftType)
        assertEquals(at(2026, 12, 31, 10, 0), next.triggerAtMillis)
    }

    @Test
    fun nextAlarm_atExactTriggerTime_isSkipped() {
        val days = mapOf("2026-12-31" to work1130())
        val next = CommuteAlarmLogic.nextAlarmTrigger(days, on, at(2026, 12, 31, 10, 0), zone)!!
        assertEquals("10:20", next.time)
        // 그날 마지막 알람(10:20) 직후에는 다음 날로 넘어감
        val day2 = mapOf("2026-12-31" to work1130(), "2027-01-01" to work1230())
        val next2 = CommuteAlarmLogic.nextAlarmTrigger(day2, on, at(2026, 12, 31, 10, 20), zone)!!
        assertEquals(LocalDate.of(2027, 1, 1), next2.date)
        assertEquals("09:00", next2.time)
    }

    @Test
    fun nextAlarm_rollsOverToNextWorkday_skippingOff() {
        val days = mapOf(
            "2026-12-31" to work1130(),
            "2027-01-01" to DayInfo(type = "OFF", time = "하루종일"),
            "2027-01-02" to work1230()
        )
        val next = CommuteAlarmLogic.nextAlarmTrigger(days, on, at(2026, 12, 31, 10, 30), zone)!!
        assertEquals(LocalDate.of(2027, 1, 2), next.date)
        assertEquals("09:00", next.time)
        assertEquals("12:30", next.shiftStart)
        assertEquals("2027-01-02(토) 09:00 · 12:30 출근", CommuteAlarmLogic.formatNextAlarm(next))
        assertEquals(at(2027, 1, 2, 9, 0), next.triggerAtMillis)
    }

    @Test
    fun nextAlarm_disabledOrNoSchedule_returnsNull() {
        val days = mapOf("2026-12-31" to work1130())
        assertNull(CommuteAlarmLogic.nextAlarmTrigger(days, on.copy(enabled = false), at(2026, 12, 31, 8, 0), zone))
        assertNull(CommuteAlarmLogic.nextAlarmTrigger(emptyMap(), on, at(2026, 12, 31, 8, 0), zone))
        assertNull(
            CommuteAlarmLogic.nextAlarmTrigger(
                mapOf("2026-12-31" to DayInfo(type = "OFF", time = "하루종일")), on, at(2026, 12, 31, 8, 0), zone
            )
        )
        // 알람 시간이 모두 개별 OFF면 null
        val allOff = on.copy(times1130 = CommuteAlarmLogic.DEFAULT_ALARMS_1130.map { it.copy(enabled = false) })
        assertNull(CommuteAlarmLogic.nextAlarmTrigger(days, allOff, at(2026, 12, 31, 8, 0), zone))
        // 과거 날짜만 있으면 null
        assertNull(CommuteAlarmLogic.nextAlarmTrigger(days, on, at(2027, 1, 1, 8, 0), zone))
    }

    @Test
    fun nextAlarm_usesCustomTimesAndTimeZone() {
        val days = mapOf("2026-12-31" to work1130())
        val custom = on.copy(times1130 = listOf(CommuteAlarmTime("08:00"), CommuteAlarmTime("10:40")))
        val next = CommuteAlarmLogic.nextAlarmTrigger(days, custom, at(2026, 12, 31, 8, 30), zone)!!
        assertEquals("10:40", next.time)
        // 같은 epoch · 같은 알람 시각 문자열이라도 시간대(zoneId) 기준으로 해석됨
        val utc = ZoneId.of("UTC")
        val nowUtc = at(2026, 12, 30, 23, 30) // KST 12/31 08:30 = UTC 12/30 23:30
        val nextUtc = CommuteAlarmLogic.nextAlarmTrigger(days, on, nowUtc, utc)!!
        assertEquals(LocalDate.of(2026, 12, 31), nextUtc.date)
        assertEquals("09:00", nextUtc.time)
        assertEquals(
            LocalDateTime.of(2026, 12, 31, 9, 0).atZone(utc).toInstant().toEpochMilli(),
            nextUtc.triggerAtMillis
        )
    }

    // ── 5. 다음 알람 건너뛰기 ──

    @Test
    fun nextAlarm_skipThroughSkipsThatDayAndResumesNextWorkday() {
        val days = mapOf(
            "2026-12-31" to work1130(),
            "2027-01-01" to work1230()
        )
        val now = at(2026, 12, 31, 8, 0)
        val first = CommuteAlarmLogic.nextAlarmTrigger(days, on, now, zone)!!
        val skipThrough = CommuteAlarmLogic.skipThroughForNextAlarm(first, zone)
        val skipped = on.copy(skipThroughMillis = skipThrough)
        assertTrue(CommuteAlarmLogic.isSkipActive(skipped, now))
        assertEquals("2026-12-31(목)", CommuteAlarmLogic.formatSkipDate(skipThrough, zone))
        // 12/31 하루(남은 알람 전부)를 건너뛰고 다음 출근일 2027-01-01 로 넘어감
        val next = CommuteAlarmLogic.nextAlarmTrigger(days, skipped, now, zone)!!
        assertEquals(LocalDate.of(2027, 1, 1), next.date)
        assertEquals("09:00", next.time)
        assertEquals("12:30", next.shiftStart)
        // 하루가 지나면 건너뛰기는 자동으로 끝남
        assertFalse(CommuteAlarmLogic.isSkipActive(skipped, skipThrough + 1))
        assertEquals(LocalDate.of(2027, 1, 1), CommuteAlarmLogic.nextAlarmTrigger(days, skipped, skipThrough + 1, zone)!!.date)
        // 건너뛰기 취소(0)면 다시 12/31 알람부터
        val cleared = on.copy(skipThroughMillis = 0L)
        assertFalse(CommuteAlarmLogic.isSkipActive(cleared, now))
        assertEquals("09:00", CommuteAlarmLogic.nextAlarmTrigger(days, cleared, now, zone)!!.time)
        assertEquals(LocalDate.of(2026, 12, 31), CommuteAlarmLogic.nextAlarmTrigger(days, cleared, now, zone)!!.date)
    }

    @Test
    fun statusText_formatsNextSkipAndExactWarning() {
        val next = CommuteAlarmLogic.nextAlarmTrigger(mapOf("2027-01-01" to work1230()), on, at(2026, 12, 31, 12, 0), zone)!!
        assertEquals("2027-01-01(금) 09:00 · 12:30 출근", CommuteAlarmLogic.formatNextAlarm(next))
        assertEquals("다음 알람: 2027-01-01(금) 09:00 · 12:30 출근", CommuteAlarmLogic.nextAlarmStatusText(next, true, true))
        assertTrue(CommuteAlarmLogic.nextAlarmStatusText(next, true, false).contains("정확한 알람 권한"))
        val withSkip = CommuteAlarmLogic.nextAlarmStatusText(next, true, true, "2026-12-31(목)")
        assertTrue(withSkip.startsWith("⏭ 2026-12-31(목)"))
        assertTrue(withSkip.contains("다음 알람: 2027-01-01(금) 09:00"))
        assertEquals("출근 알람이 꺼져 있어요.", CommuteAlarmLogic.nextAlarmStatusText(next, false, true))
        assertTrue(CommuteAlarmLogic.nextAlarmStatusText(null, true, true).contains("예약할 다음 출근 알람이 없어요"))
    }

    // ── 6. 알람음 · 음악 선택 · 폴백 정책 ──

    @Test
    fun sound_defaultsAndNormalization() {
        val s = CommuteAlarmSettings()
        assertEquals("default", s.soundMode)
        assertEquals("기본 알람음", CommuteAlarmSoundPolicy.displayTitle(s))
        assertEquals("기본 알람음", CommuteAlarmSoundPolicy.soundSummary(s))
        assertEquals("default", CommuteAlarmSoundPolicy.normalizeMode("unknown"))
        assertEquals("silent", CommuteAlarmSoundPolicy.normalizeMode(" SILENT "))
        assertEquals("custom", CommuteAlarmSoundPolicy.normalizeMode("Custom"))

        val custom = CommuteAlarmSoundPolicy.withSound(s, "custom", "content://media/external/audio/media/42", "")
        assertEquals("custom", custom.soundMode)
        assertEquals("content://media/external/audio/media/42", custom.soundUri)
        assertEquals("42", custom.soundTitle)
        assertEquals("42", CommuteAlarmSoundPolicy.displayTitle(custom))

        // custom인데 URI가 비면 default로 되돌림
        val fallback = CommuteAlarmSoundPolicy.withSound(s, "custom", "  ", "이름")
        assertEquals("default", fallback.soundMode)
        assertEquals("", fallback.soundUri)
        assertEquals("기본 알람음", fallback.soundTitle)

        val silent = CommuteAlarmSoundPolicy.withSound(s, "silent", "content://x/1", "x")
        assertEquals("silent", silent.soundMode)
        assertEquals("", silent.soundUri)
        assertEquals("무음 (진동만)", CommuteAlarmSoundPolicy.displayTitle(silent))
        assertTrue(CommuteAlarmSoundPolicy.isSilent(silent))
        assertEquals("music:123", CommuteAlarmSoundPolicy.titleFromUri("content://media/external/audio/media/music%3A123"))
    }

    @Test
    fun sound_customUriAndTitleRoundTrip() {
        val base = CommuteAlarmSettings(enabled = true)
        val picked = CommuteAlarmSoundPolicy.withSound(
            base, "custom",
            "content://com.android.providers.media.documents/document/audio%3A777",
            "출근 음악.mp3"
        )
        // 설정 저장 → 복원과 동일한 copy round-trip
        val restored = picked.copy()
        assertEquals("custom", CommuteAlarmSoundPolicy.effectiveMode(restored))
        assertEquals("content://com.android.providers.media.documents/document/audio%3A777", restored.soundUri)
        assertEquals("출근 음악.mp3", restored.soundTitle)
        assertEquals("출근 음악.mp3", CommuteAlarmSoundPolicy.displayTitle(restored))
        assertEquals("출근 음악.mp3", CommuteAlarmSoundPolicy.soundSummary(restored))
        // 저장 후 URI가 비어 버린 경우 → effectiveMode 가 default 로 방어
        val broken = restored.copy(soundUri = "")
        assertEquals("default", CommuteAlarmSoundPolicy.effectiveMode(broken))
        assertEquals("기본 알람음", CommuteAlarmSoundPolicy.displayTitle(broken))
    }

    @Test
    fun soundPlayback_customSuccess_playsSelectedUri() {
        val s = CommuteAlarmSettings(soundMode = "custom", soundUri = "content://music/1", soundTitle = "내 음악")
        val played = ArrayList<String>()
        val out = CommuteAlarmSoundPolicy.playWithFallback(s, "content://default/alarm") { uri ->
            played.add(uri)
            Unit
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.CUSTOM, out.source)
        assertEquals("content://music/1", out.uri)
        assertEquals(listOf("content://music/1"), played)
        assertFalse(out.fallbackUsed)
        assertTrue(out.errors.isEmpty())
    }

    @Test
    fun soundPlayback_customFails_fallsBackToDefaultAlarm() {
        val s = CommuteAlarmSettings(soundMode = "custom", soundUri = "content://deleted/1", soundTitle = "삭제된 음악")
        val played = ArrayList<String>()
        val out = CommuteAlarmSoundPolicy.playWithFallback(s, "content://default/alarm") { uri ->
            played.add(uri)
            if (uri != "content://default/alarm") throw IOException("파일 없음")
            Unit
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.DEFAULT, out.source)
        assertEquals("content://default/alarm", out.uri)
        assertTrue(out.fallbackUsed)
        assertEquals(listOf("content://deleted/1", "content://default/alarm"), played)
        assertEquals(listOf("custom:IOException"), out.errors)
    }

    @Test
    fun soundPlayback_securityExceptionAlsoFallsBack() {
        val s = CommuteAlarmSettings(soundMode = "custom", soundUri = "content://private/1")
        val out = CommuteAlarmSoundPolicy.playWithFallback(s, "content://default/alarm") { uri ->
            if (uri != "content://default/alarm") throw SecurityException("권한 만료")
            Unit
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.DEFAULT, out.source)
        assertTrue(out.fallbackUsed)
        assertEquals(listOf("custom:SecurityException"), out.errors)
    }

    @Test
    fun soundPlayback_bothFail_fallsBackToSilent() {
        val s = CommuteAlarmSettings(soundMode = "custom", soundUri = "content://gone/1")
        val out = CommuteAlarmSoundPolicy.playWithFallback(s, "content://default/alarm") { throw IOException("fail") }
        assertEquals(CommuteAlarmSoundPolicy.Source.SILENT, out.source)
        assertNull(out.uri)
        assertTrue(out.fallbackUsed)
        assertEquals(listOf("custom:IOException", "default:IOException"), out.errors)
    }

    @Test
    fun soundPlayback_defaultFails_fallsBackToSilent() {
        val out = CommuteAlarmSoundPolicy.playWithFallback(CommuteAlarmSettings(), "content://default/alarm") {
            throw IOException("x")
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.SILENT, out.source)
        assertTrue(out.fallbackUsed)
    }

    @Test
    fun soundPlayback_silentMode_doesNotPlaySound() {
        val s = CommuteAlarmSettings(soundMode = "silent")
        var called = false
        val out = CommuteAlarmSoundPolicy.playWithFallback(s, "content://default/alarm") {
            called = true
            Unit
        }
        assertEquals(CommuteAlarmSoundPolicy.Source.SILENT, out.source)
        assertFalse(called)
        assertFalse(out.fallbackUsed)
        assertTrue(out.errors.isEmpty())
    }

    @Test
    fun changelog_firstReleaseMentionsCommuteAlarmFeatures() {
        // 기능 전체 소개는 v1.0.0 첫 출시 항목에 있습니다. (v1.0.1 은 화면 켜짐 알람 수정 안내)
        val entry = AppChangelog.ENTRIES.first { it.version == "1.0.0" }
        assertEquals("1.0.0", entry.version)
        val text = entry.items.joinToString("\n")
        assertTrue(text.contains("출근 알람"))
        assertTrue(text.contains("시간 추가"))
        assertTrue(text.contains("알람음"))
        assertTrue(text.contains("건너뛰기"))
        assertTrue(text.contains("모든 출근 알람 끄기"))
        assertTrue(text.contains("개별 ON/OFF"))
    }
}

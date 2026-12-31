package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * v1.3.8 별도 알람(반복 · 1회성) 순수 로직 JVM 단위 테스트:
 *  - 정규화 · 검증(시각 · 유형 · 날짜 · 요일 · 라벨)
 *  - 다음 울림 시각 계산(1회성 미래/과거, 반복 오늘/다음 요일/주간 넘김/연도 경계/평일·주말)
 *  - 예약 대상 목록 · 가장 가까운 알람 · 동시각 우선순위
 *  - 울린 뒤 1회성 자동 끄기 · 반복 유지
 *  - 추가 · 수정 · 삭제 · 개별 ON/OFF · id 중복/누락 보정 · 시각 정렬
 *  - JSON 저장/해석 왕복과 깨진 저장값 방어
 *  - 요약 문구(매일 · 평일 · 주말 · 요일 나열)
 */
class CustomAlarmLogicTest {

    private val zone: ZoneId = ZoneId.of("Asia/Seoul")

    // 2026-12-31 은 목요일 (4), 2027-01-01 금요일 (5), 01-02 토 (6), 01-03 일 (7), 01-04 월 (1), 01-07 목 (4)
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, sec: Int = 0): Long =
        LocalDateTime.of(y, mo, d, h, mi, sec).atZone(zone).toInstant().toEpochMilli()

    private fun oneshot(
        y: Int, mo: Int, d: Int, h: Int, mi: Int,
        id: Int = 1, enabled: Boolean = true, label: String = ""
    ) = CustomAlarm(
        id = id, enabled = enabled, label = label, hour = h, minute = mi,
        mode = CustomAlarmLogic.MODE_ONCE,
        dateIso = String.format("%04d-%02d-%02d", y, mo, d)
    )

    private fun repeat(
        h: Int, mi: Int, days: Set<Int>,
        id: Int = 1, enabled: Boolean = true, label: String = ""
    ) = CustomAlarm(
        id = id, enabled = enabled, label = label, hour = h, minute = mi,
        mode = CustomAlarmLogic.MODE_REPEAT, repeatDays = days
    )

    // ── 1. 정규화 · 검증 ──

    @Test
    fun normalize_oneshot_keepsFieldsAndClearsRepeatDays() {
        val raw = CustomAlarm(
            id = 7, enabled = true, label = "  오일 교환  ", hour = 9, minute = 5,
            mode = " once ", dateIso = "2027-01-05", repeatDays = setOf(1, 3)
        )
        val n = CustomAlarmLogic.normalize(raw)
        assertNotNull(n)
        assertEquals(7, n!!.id)
        assertEquals("오일 교환", n.label)
        assertEquals(CustomAlarmLogic.MODE_ONCE, n.mode)
        assertEquals("2027-01-05", n.dateIso)
        assertTrue(n.repeatDays.isEmpty())
    }

    @Test
    fun normalize_repeat_filtersDaysAndClearsDate() {
        val raw = CustomAlarm(
            id = 3, label = "약", hour = 8, minute = 0,
            mode = "repeat", dateIso = "2027-01-05", repeatDays = setOf(0, 1, 4, 7, 9, 4)
        )
        val n = CustomAlarmLogic.normalize(raw)
        assertNotNull(n)
        assertEquals(CustomAlarmLogic.MODE_REPEAT, n!!.mode)
        assertEquals(setOf(1, 4, 7), n.repeatDays)
        assertEquals("", n.dateIso)
    }

    @Test
    fun normalize_invalidValues_returnNull() {
        assertNull(CustomAlarmLogic.normalize(oneshot(2027, 1, 5, 24, 0)))
        assertNull(CustomAlarmLogic.normalize(oneshot(2027, 1, 5, -1, 0)))
        assertNull(CustomAlarmLogic.normalize(oneshot(2027, 1, 5, 9, 60)))
        assertNull(CustomAlarmLogic.normalize(oneshot(2027, 1, 5, 9, -1)))
        assertNull(CustomAlarmLogic.normalize(CustomAlarm(hour = 9, minute = 0, mode = "WEEKLY", repeatDays = setOf(1))))
        assertNull(CustomAlarmLogic.normalize(CustomAlarm(hour = 9, minute = 0, mode = "ONCE", dateIso = "2027-13-40")))
        assertNull(CustomAlarmLogic.normalize(CustomAlarm(hour = 9, minute = 0, mode = "ONCE", dateIso = "20270105")))
        assertNull(CustomAlarmLogic.normalize(CustomAlarm(hour = 9, minute = 0, mode = "ONCE", dateIso = "")))
        assertNull(CustomAlarmLogic.normalize(repeat(9, 0, emptySet())))
        assertNull(CustomAlarmLogic.normalize(repeat(9, 0, setOf(0, 8))))
    }

    @Test
    fun normalize_labelTrimmedAndLimited() {
        val long = "가".repeat(60)
        val n = CustomAlarmLogic.normalize(oneshot(2027, 1, 5, 9, 0, label = "  $long  "))
        assertEquals(CustomAlarmLogic.MAX_LABEL_LENGTH, n!!.label.length)
    }

    // ── 2. 다음 울림 시각 — 1회성 ──

    @Test
    fun nextTrigger_oneshotInFuture_returnsExactMillis() {
        val now = at(2026, 12, 31, 8, 0)
        val expected = at(2026, 12, 31, 9, 30)
        assertEquals(expected, CustomAlarmLogic.nextTriggerMillis(oneshot(2026, 12, 31, 9, 30), now, zone))
    }

    @Test
    fun nextTrigger_oneshotPastOrEqual_returnsNull() {
        val now = at(2026, 12, 31, 9, 30)
        assertNull(CustomAlarmLogic.nextTriggerMillis(oneshot(2026, 12, 31, 9, 30), now, zone))
        assertNull(CustomAlarmLogic.nextTriggerMillis(oneshot(2026, 12, 31, 9, 29), now, zone))
        assertNull(CustomAlarmLogic.nextTriggerMillis(oneshot(2026, 12, 30, 23, 0), now, zone))
    }

    @Test
    fun nextTrigger_disabledAlarm_returnsNull() {
        val now = at(2026, 12, 31, 8, 0)
        assertNull(CustomAlarmLogic.nextTriggerMillis(oneshot(2026, 12, 31, 9, 0, enabled = false), now, zone))
        assertNull(CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, CustomAlarmLogic.ALL_DAYS, enabled = false), now, zone))
    }

    @Test
    fun nextTrigger_oneshotMidnightNextDay_acrossYearBoundary() {
        val now = at(2026, 12, 31, 23, 30)
        val expected = at(2027, 1, 1, 0, 0)
        assertEquals(expected, CustomAlarmLogic.nextTriggerMillis(oneshot(2027, 1, 1, 0, 0), now, zone))
    }

    // ── 3. 다음 울림 시각 — 반복 ──

    @Test
    fun nextTrigger_repeatLaterToday_returnsToday() {
        val now = at(2026, 12, 31, 7, 0) // 목
        val expected = at(2026, 12, 31, 9, 0)
        assertEquals(expected, CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, setOf(4)), now, zone))
        assertEquals(expected, CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, CustomAlarmLogic.ALL_DAYS), now, zone))
    }

    @Test
    fun nextTrigger_repeatEarlierToday_returnsNextSelectedDay() {
        val now = at(2026, 12, 31, 12, 0) // 목 12:00
        // 월·수·금 10:00 → 다음은 금요일 10:00
        assertEquals(at(2027, 1, 1, 10, 0), CustomAlarmLogic.nextTriggerMillis(repeat(10, 0, setOf(1, 3, 5)), now, zone))
        // 월요일만 09:00 → 다음 월요일 2027-01-04
        assertEquals(at(2027, 1, 4, 9, 0), CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, setOf(1)), now, zone))
        // 주말만 09:00 → 토요일 2027-01-02
        assertEquals(at(2027, 1, 2, 9, 0), CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, CustomAlarmLogic.WEEKEND), now, zone))
    }

    @Test
    fun nextTrigger_repeatSameDayButTimePassed_wrapsOneWeek() {
        val now = at(2026, 12, 31, 10, 0) // 목 10:00
        assertEquals(at(2027, 1, 7, 9, 0), CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, setOf(4)), now, zone))
    }

    @Test
    fun nextTrigger_repeatExactEqualNow_skipsToNextOccurrence() {
        val now = at(2026, 12, 31, 9, 0)
        assertEquals(at(2027, 1, 1, 9, 0), CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, CustomAlarmLogic.ALL_DAYS), now, zone))
    }

    @Test
    fun nextTrigger_repeatWeekdayFridayAfterTime_goesToMonday() {
        val now = at(2027, 1, 1, 10, 0) // 금 10:00
        assertEquals(at(2027, 1, 4, 9, 0), CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, CustomAlarmLogic.WEEKDAYS), now, zone))
    }

    @Test
    fun nextTrigger_repeatAcrossYearBoundary() {
        val now = at(2026, 12, 31, 23, 0)
        assertEquals(at(2027, 1, 1, 9, 0), CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, CustomAlarmLogic.ALL_DAYS), now, zone))
        assertEquals(at(2027, 1, 2, 9, 0), CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, CustomAlarmLogic.WEEKEND), now, zone))
    }

    @Test
    fun nextTrigger_repeatLeapDay_usesCalendarDate() {
        // 2028-02-29 화요일 전날(02-28 월) 23:00 → 다음 반복(매일 09:00)은 02-29 09:00
        val now = at(2028, 2, 28, 23, 0)
        assertEquals(at(2028, 2, 29, 9, 0), CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, CustomAlarmLogic.ALL_DAYS), now, zone))
    }

    @Test
    fun nextTrigger_respectsGivenZoneId() {
        val utc = ZoneId.of("UTC")
        val nowUtc = LocalDateTime.of(2026, 12, 31, 7, 0).atZone(utc).toInstant().toEpochMilli()
        val expectedUtc = LocalDateTime.of(2026, 12, 31, 9, 0).atZone(utc).toInstant().toEpochMilli()
        assertEquals(expectedUtc, CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, setOf(4)), nowUtc, utc))
        // 같은 순간이라도 서울(16:00 목) 기준이면 목 09:00 은 지나 다음 주 목요일
        assertEquals(
            LocalDateTime.of(2027, 1, 7, 9, 0).atZone(zone).toInstant().toEpochMilli(),
            CustomAlarmLogic.nextTriggerMillis(repeat(9, 0, setOf(4)), nowUtc, zone)
        )
    }

    // ── 4. 예약 대상 목록 · 가장 가까운 알람 ──

    @Test
    fun upcoming_sortedByTrigger_skipsDisabledAndPast() {
        val now = at(2026, 12, 31, 12, 0) // 목 12:00
        val list = listOf(
            oneshot(2026, 12, 31, 9, 0, id = 1), // 지난 1회성 → 제외
            oneshot(2026, 12, 31, 18, 0, id = 2, enabled = false), // 꺼짐 → 제외
            oneshot(2027, 1, 5, 7, 0, id = 3), // 1/5 07:00
            repeat(9, 0, setOf(4), id = 4), // 다음 주 목 09:00
            repeat(13, 0, CustomAlarmLogic.ALL_DAYS, id = 5), // 오늘 13:00
            oneshot(2027, 1, 1, 0, 0, id = 6) // 1/1 00:00
        )
        val up = CustomAlarmLogic.upcoming(list, now, zone)
        assertEquals(listOf(5, 6, 3, 4), up.map { it.alarm.id })
        assertEquals(at(2026, 12, 31, 13, 0), up[0].triggerAtMillis)
        assertEquals(at(2027, 1, 1, 0, 0), up[1].triggerAtMillis)
        assertEquals(5, CustomAlarmLogic.nextAlarm(list, now, zone)!!.alarm.id)
    }

    @Test
    fun nextAlarm_tie_breaksByLowerId() {
        val now = at(2026, 12, 31, 8, 0)
        val list = listOf(
            repeat(9, 0, CustomAlarmLogic.ALL_DAYS, id = 9),
            repeat(9, 0, CustomAlarmLogic.ALL_DAYS, id = 4),
            oneshot(2026, 12, 31, 9, 0, id = 6)
        )
        val next = CustomAlarmLogic.nextAlarm(list, now, zone)
        assertEquals(4, next!!.alarm.id)
        assertEquals(3, CustomAlarmLogic.upcoming(list, now, zone).size)
    }

    @Test
    fun nextAlarm_emptyOrAllDisabled_returnsNull() {
        val now = at(2026, 12, 31, 8, 0)
        assertNull(CustomAlarmLogic.nextAlarm(emptyList(), now, zone))
        assertNull(CustomAlarmLogic.nextAlarm(null, now, zone))
        assertNull(
            CustomAlarmLogic.nextAlarm(
                listOf(oneshot(2026, 12, 30, 9, 0), repeat(9, 0, setOf(4), enabled = false)),
                now, zone
            )
        )
    }

    // ── 5. 울린 뒤 처리 ──

    @Test
    fun markFired_oneshot_disablesOnlyThatAlarm() {
        val list = listOf(
            oneshot(2026, 12, 31, 9, 0, id = 1, enabled = true),
            oneshot(2027, 1, 1, 9, 0, id = 2, enabled = true),
            repeat(9, 0, setOf(4), id = 3, enabled = true)
        )
        val after = CustomAlarmLogic.markFired(list, 1)
        assertFalse(after.first { it.id == 1 }.enabled)
        assertTrue(after.first { it.id == 2 }.enabled)
        assertTrue(after.first { it.id == 3 }.enabled)
    }

    @Test
    fun markFired_repeat_staysEnabled_forNextOccurrence() {
        val now = at(2026, 12, 31, 9, 0)
        val list = listOf(repeat(9, 0, setOf(4), id = 3, enabled = true))
        val after = CustomAlarmLogic.markFired(list, 3)
        assertTrue(after.first().enabled)
        // 울린 시각(+1초) 기준으로 다음 회차는 다음 주 목요일
        val anchor = now + 1000L
        assertEquals(at(2027, 1, 7, 9, 0), CustomAlarmLogic.nextTriggerMillis(after.first(), anchor, zone))
    }

    @Test
    fun markFired_unknownId_keepsList() {
        val list = listOf(oneshot(2027, 1, 1, 9, 0, id = 2))
        val after = CustomAlarmLogic.markFired(list, 99)
        assertEquals(list, after)
    }

    // ── 6. 목록 편집 ──

    @Test
    fun addAlarm_assignsIncrementingIds() {
        var list = CustomAlarmLogic.addAlarm(emptyList(), oneshot(2027, 1, 1, 9, 0, id = 0))
        assertEquals(1, list.single().id)
        list = CustomAlarmLogic.addAlarm(list, repeat(10, 0, setOf(1), id = 0))
        assertEquals(listOf(1, 2), list.map { it.id })
        assertEquals(3, CustomAlarmLogic.nextId(list))
    }

    @Test
    fun addAlarm_invalidAlarm_returnsUnchanged() {
        val base = listOf(oneshot(2027, 1, 1, 9, 0, id = 1))
        assertEquals(base, CustomAlarmLogic.addAlarm(base, CustomAlarm(hour = 25, minute = 0, mode = "ONCE", dateIso = "2027-01-01")))
    }

    @Test
    fun addAlarm_sortsByTime() {
        var list = CustomAlarmLogic.addAlarm(emptyList(), oneshot(2027, 1, 1, 18, 0, id = 0, label = "저녁"))
        list = CustomAlarmLogic.addAlarm(list, oneshot(2027, 1, 1, 7, 30, id = 0, label = "아침"))
        list = CustomAlarmLogic.addAlarm(list, oneshot(2027, 1, 1, 9, 0, id = 0, label = "출근"))
        assertEquals(listOf("아침", "출근", "저녁"), list.map { it.label })
    }

    @Test
    fun updateAlarm_replacesByIdAndKeepsOthers() {
        val base = listOf(
            oneshot(2027, 1, 1, 9, 0, id = 1, label = "A"),
            oneshot(2027, 1, 2, 9, 0, id = 2, label = "B")
        )
        val edited = oneshot(2027, 1, 3, 10, 30, id = 2, label = "B2")
        val after = CustomAlarmLogic.updateAlarm(base, edited)
        assertEquals(2, after.size)
        assertEquals("A", after.first { it.id == 1 }.label)
        assertEquals("B2", after.first { it.id == 2 }.label)
        assertEquals("10:30", CustomAlarmLogic.timeText(after.first { it.id == 2 }))
        assertEquals("2027-01-03", after.first { it.id == 2 }.dateIso)
    }

    @Test
    fun updateAlarm_missingId_appendsAsNew() {
        val base = listOf(oneshot(2027, 1, 1, 9, 0, id = 1))
        val after = CustomAlarmLogic.updateAlarm(base, repeat(8, 0, setOf(1, 2), id = 5))
        assertEquals(2, after.size)
        assertEquals(setOf(1, 5), after.map { it.id }.toSet())
    }

    @Test
    fun removeAndToggleAlarm_workById() {
        val base = listOf(
            oneshot(2027, 1, 1, 9, 0, id = 1),
            repeat(8, 0, setOf(1), id = 2, enabled = true)
        )
        val toggled = CustomAlarmLogic.toggleAlarm(base, 2, false)
        assertFalse(toggled.first { it.id == 2 }.enabled)
        assertTrue(toggled.first { it.id == 1 }.enabled)
        val removed = CustomAlarmLogic.removeAlarm(base, 1)
        assertEquals(listOf(2), removed.map { it.id })
        assertEquals(CustomAlarmLogic.parseList(base), CustomAlarmLogic.toggleAlarm(base, 999, false))
        assertEquals(CustomAlarmLogic.parseList(base), CustomAlarmLogic.removeAlarm(base, 999))
    }

    @Test
    fun parseList_fixesMissingAndDuplicateIds() {
        val raw = listOf(
            oneshot(2027, 1, 1, 9, 0, id = 0),
            oneshot(2027, 1, 1, 10, 0, id = 0),
            repeat(8, 0, setOf(1), id = 2),
            repeat(7, 0, setOf(2), id = 2),
            CustomAlarm(hour = 30, minute = 0, mode = "ONCE", dateIso = "2027-01-01")
        )
        val list = CustomAlarmLogic.parseList(raw)
        assertEquals(4, list.size)
        assertEquals(4, list.map { it.id }.toSet().size)
        assertEquals(listOf(7 * 60, 8 * 60, 9 * 60, 10 * 60), list.map { it.hour * 60 + it.minute })
        assertTrue(list.all { it.id in 1..CustomAlarmLogic.MAX_ID })
    }

    // ── 7. JSON 저장 · 방어 파싱 ──

    @Test
    fun jsonRoundTrip_preservesAllFields() {
        val list = listOf(
            oneshot(2027, 1, 5, 9, 5, id = 1, enabled = true, label = "오일 교환"),
            repeat(7, 30, setOf(1, 3, 5), id = 2, enabled = false, label = "약"),
            repeat(22, 0, CustomAlarmLogic.ALL_DAYS, id = 3, enabled = true, label = "")
        )
        val json = CustomAlarmLogic.encodeJson(list)
        val back = CustomAlarmLogic.parseJson(json)
        // 저장 · 해석 모두 시각 오름차순으로 정리됩니다
        assertEquals(CustomAlarmLogic.parseList(list), back)
    }

    @Test
    fun parseJson_brokenOrEmpty_returnsEmptyWithoutThrowing() {
        assertTrue(CustomAlarmLogic.parseJson(null).isEmpty())
        assertTrue(CustomAlarmLogic.parseJson("").isEmpty())
        assertTrue(CustomAlarmLogic.parseJson("   ").isEmpty())
        assertTrue(CustomAlarmLogic.parseJson("not json").isEmpty())
        assertTrue(CustomAlarmLogic.parseJson("[{").isEmpty())
        assertTrue(CustomAlarmLogic.parseJson("{}").isEmpty())
        assertTrue(CustomAlarmLogic.parseJson("{\"alarms\":\"nope\"}").isEmpty())
        assertTrue(CustomAlarmLogic.parseJson("[1, \"x\", null]").isEmpty())
    }

    @Test
    fun parseJson_skipsInvalidEntries_keepsValid() {
        val json = """
            [
              {"id":1,"enabled":true,"label":"정상","hour":9,"minute":0,"mode":"ONCE","dateIso":"2027-01-05","repeatDays":[]},
              {"id":2,"enabled":true,"label":"시각이상","hour":99,"minute":0,"mode":"ONCE","dateIso":"2027-01-05"},
              {"id":3,"enabled":true,"label":"날짜이상","hour":9,"minute":0,"mode":"ONCE","dateIso":"2027-99-99"},
              {"id":4,"enabled":true,"label":"요일없음","hour":9,"minute":0,"mode":"REPEAT","repeatDays":[]},
              {"id":5,"enabled":false,"label":"반복정상","hour":7,"minute":30,"mode":"REPEAT","repeatDays":[1,3,5,99,-1]},
              {"id":6,"enabled":true,"label":"유형이상","hour":9,"minute":0,"mode":"???","dateIso":"2027-01-05"}
            ]
        """.trimIndent()
        val list = CustomAlarmLogic.parseJson(json)
        assertEquals(listOf(5, 1), list.map { it.id })
        assertEquals(setOf(1, 3, 5), list.first { it.id == 5 }.repeatDays)
        assertFalse(list.first { it.id == 5 }.enabled)
    }

    @Test
    fun parseJson_acceptsWrappedObjectAndDefaultEnabled() {
        val json = """{"alarms":[{"id":1,"label":"x","hour":9,"minute":0,"mode":"ONCE","dateIso":"2027-01-05"}]}"""
        val list = CustomAlarmLogic.parseJson(json)
        assertEquals(1, list.size)
        assertTrue(list.single().enabled)
        assertEquals("2027-01-05", list.single().dateIso)
    }

    @Test
    fun parseJson_stringNumbersAndBooleans_areCoercedOrDroppedSafely() {
        val json = """[{"id":"2","enabled":"false","label":123,"hour":"9","minute":"15","mode":"ONCE","dateIso":"2027-01-05"}]"""
        val list = CustomAlarmLogic.parseJson(json)
        assertEquals(1, list.size)
        assertEquals(2, list.single().id)
        assertEquals(9, list.single().hour)
        assertEquals(15, list.single().minute)
        assertFalse(list.single().enabled)
        assertEquals("123", list.single().label)
    }

    // ── 8. 지난 1회성 ──

    @Test
    fun isPastOneshot_and_isExpired() {
        val now = at(2026, 12, 31, 12, 0)
        val pastOn = oneshot(2026, 12, 31, 9, 0, enabled = true)
        val pastOff = oneshot(2026, 12, 31, 9, 0, enabled = false)
        val future = oneshot(2027, 1, 1, 9, 0, enabled = true)
        val rep = repeat(9, 0, setOf(4), enabled = true)

        assertTrue(CustomAlarmLogic.isPastOneshot(pastOn, now, zone))
        assertTrue(CustomAlarmLogic.isPastOneshot(pastOff, now, zone))
        assertFalse(CustomAlarmLogic.isPastOneshot(future, now, zone))
        assertFalse(CustomAlarmLogic.isPastOneshot(rep, now, zone))

        assertTrue(CustomAlarmLogic.isExpired(pastOn, now, zone))
        assertFalse(CustomAlarmLogic.isExpired(pastOff, now, zone))
        assertFalse(CustomAlarmLogic.isExpired(future, now, zone))
        assertFalse(CustomAlarmLogic.isExpired(rep, now, zone))
    }

    @Test
    fun disableExpiredOneshot_onlyTurnsOffPastOneshots() {
        val now = at(2026, 12, 31, 12, 0)
        val list = listOf(
            oneshot(2026, 12, 31, 9, 0, id = 1, enabled = true), // 지남 → 끔
            oneshot(2027, 1, 1, 9, 0, id = 2, enabled = true), // 미래 → 유지
            repeat(9, 0, setOf(4), id = 3, enabled = true), // 반복 → 유지
            repeat(8, 0, setOf(4), id = 4, enabled = false) // 이미 꺼짐 → 유지
        )
        val cleaned = CustomAlarmLogic.disableExpiredOneshot(list, now, zone)
        assertFalse(cleaned.first { it.id == 1 }.enabled)
        assertTrue(cleaned.first { it.id == 2 }.enabled)
        assertTrue(cleaned.first { it.id == 3 }.enabled)
        assertFalse(cleaned.first { it.id == 4 }.enabled)
    }

    // ── 9. 표시 문구 ──

    @Test
    fun timeText_zeroPads() {
        assertEquals("09:05", CustomAlarmLogic.timeText(oneshot(2027, 1, 1, 9, 5)))
        assertEquals("00:00", CustomAlarmLogic.timeText(repeat(0, 0, setOf(1))))
        assertEquals("23:59", CustomAlarmLogic.timeText(repeat(23, 59, setOf(1))))
    }

    @Test
    fun displayLabel_blankFallsBackToDefault() {
        assertEquals("알람", CustomAlarmLogic.displayLabel(oneshot(2027, 1, 1, 9, 0, label = "   ")))
        assertEquals("오일 교환", CustomAlarmLogic.displayLabel(oneshot(2027, 1, 1, 9, 0, label = " 오일 교환 ")))
    }

    @Test
    fun repeatSummary_recognizesQuickPresetsAndListsOthers() {
        assertEquals("매일", CustomAlarmLogic.repeatSummary(CustomAlarmLogic.ALL_DAYS))
        assertEquals("평일 (월~금)", CustomAlarmLogic.repeatSummary(CustomAlarmLogic.WEEKDAYS))
        assertEquals("주말 (토·일)", CustomAlarmLogic.repeatSummary(CustomAlarmLogic.WEEKEND))
        assertEquals("월·수·금", CustomAlarmLogic.repeatSummary(setOf(5, 1, 3, 3)))
        assertEquals("일", CustomAlarmLogic.repeatSummary(setOf(7)))
        assertEquals("", CustomAlarmLogic.repeatSummary(emptySet()))
        assertEquals("", CustomAlarmLogic.repeatSummary(null))
    }

    @Test
    fun scheduleSummary_and_rowSubtitle() {
        val one = oneshot(2027, 1, 5, 9, 0, label = "오일 교환") // 2027-01-05 화요일
        assertEquals("2027-01-05(화) · 1회성", CustomAlarmLogic.scheduleSummary(one))
        assertEquals("2027-01-05(화) · 1회성 · 오일 교환", CustomAlarmLogic.rowSubtitle(one))

        val rep = repeat(7, 30, CustomAlarmLogic.WEEKDAYS)
        assertEquals("평일 (월~금) · 반복", CustomAlarmLogic.scheduleSummary(rep))
        assertEquals("평일 (월~금) · 반복 · 알람", CustomAlarmLogic.rowSubtitle(rep))

        assertEquals("매일 · 반복", CustomAlarmLogic.scheduleSummary(repeat(22, 0, CustomAlarmLogic.ALL_DAYS)))
        // 형식이 깨진 저장값도 예외 없이 기본 문구
        assertEquals("1회성", CustomAlarmLogic.scheduleSummary(CustomAlarm(hour = 9, minute = 0, mode = "ONCE", dateIso = "")))
        assertEquals("반복", CustomAlarmLogic.scheduleSummary(CustomAlarm(hour = 9, minute = 0, mode = "REPEAT", repeatDays = emptySet())))
    }

    @Test
    fun dateText_includesKoreanDayOfWeek() {
        assertEquals("2026-12-31(목)", CustomAlarmLogic.dateText(LocalDate.of(2026, 12, 31)))
        assertEquals("2027-01-01(금)", CustomAlarmLogic.dateText(LocalDate.of(2027, 1, 1)))
        assertEquals("2027-01-04(월)", CustomAlarmLogic.dateText(LocalDate.of(2027, 1, 4)))
    }
}

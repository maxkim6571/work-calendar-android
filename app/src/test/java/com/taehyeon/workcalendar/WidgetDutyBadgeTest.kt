package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * v1.0.5 JVM 단위 테스트 — 월간 위젯(`WidgetCalendarRenderer`) 직책 배지 배치.
 *
 * 실제 위젯은 Android Canvas 로 Bitmap 을 그리지만, 격자 치수(`WidgetDutyBadgeLayout.Geometry`)와
 * 날짜 줄 · 공휴일 줄 · 마커 · 배지 배치 계산은 모두 순수 Kotlin 이라 JVM 에서 그대로 검증합니다.
 * 글자 폭은 Liberation Sans Bold(Android Roboto Bold 보다 약간 넓어 보수적)의 실제 자형 폭(em)과
 * 한글 1.0em 을 사용해 사용자 폰(density 2.76)의 위젯 크기별로 시뮬레이션합니다.
 */
class WidgetDutyBadgeTest {

    private val density = 2.76f

    // ── 실제 글꼴 폭 시뮬레이션 (Liberation Sans Bold 기준 em 폭) ──

    private val charEm: Map<Char, Float> = mapOf(
        'A' to 0.722f, 'B' to 0.722f, 'C' to 0.722f, 'D' to 0.722f, 'E' to 0.667f,
        'F' to 0.611f, 'G' to 0.778f, 'H' to 0.722f, 'I' to 0.278f, 'J' to 0.556f,
        'K' to 0.722f, 'L' to 0.611f, 'M' to 0.833f, 'N' to 0.722f, 'O' to 0.778f,
        'P' to 0.667f, 'Q' to 0.778f, 'R' to 0.722f, 'S' to 0.667f, 'T' to 0.611f,
        'U' to 0.722f, 'V' to 0.667f, 'W' to 0.944f, 'X' to 0.667f, 'Y' to 0.667f,
        'Z' to 0.611f,
        'a' to 0.556f, 'b' to 0.611f, 'c' to 0.556f, 'd' to 0.611f, 'e' to 0.556f,
        'f' to 0.333f, 'g' to 0.611f, 'h' to 0.611f, 'i' to 0.278f, 'j' to 0.278f,
        'k' to 0.556f, 'l' to 0.278f, 'm' to 0.889f, 'n' to 0.611f, 'o' to 0.611f,
        'p' to 0.611f, 'q' to 0.611f, 'r' to 0.389f, 's' to 0.556f, 't' to 0.333f,
        'u' to 0.611f, 'v' to 0.556f, 'w' to 0.778f, 'x' to 0.556f, 'y' to 0.556f,
        'z' to 0.500f,
        '0' to 0.556f, '1' to 0.556f, '2' to 0.556f, '3' to 0.556f, '4' to 0.556f,
        '5' to 0.556f, '6' to 0.556f, '7' to 0.556f, '8' to 0.556f, '9' to 0.556f,
        '-' to 0.333f, '+' to 0.584f, '?' to 0.611f, '.' to 0.278f
    )

    private fun measureText(text: String, textSizePx: Float): Float {
        var em = 0f
        for (ch in text) {
            em += if (ch.code > 0x2E80) 1.0f else (charEm[ch] ?: 0.6f)
        }
        return em * textSizePx
    }

    private fun geo(widthDp: Float, heightDp: Float): WidgetDutyBadgeLayout.Geometry {
        val w = (widthDp * density).roundToInt()
        val h = (heightDp * density).roundToInt()
        return WidgetDutyBadgeLayout.Geometry(w, h, density)
    }

    private fun day(vararg roles: String, type: String = "TPR근무", time: String = "11:30~20:30"): DayInfo =
        DayInfo(
            type = type,
            time = time,
            duties = roles.map { PersonalDuty(role = it, time = "13-19", section = "Transport Room") }
        )

    private fun plan(
        geo: WidgetDutyBadgeLayout.Geometry,
        col: Int,
        dayNum: String,
        dayInfo: DayInfo?,
        isToday: Boolean = false,
        holiday: String? = null,
        markers: List<WidgetDutyBadgeLayout.MarkerSpec> = emptyList()
    ): WidgetDutyBadgeLayout.Plan? = WidgetDutyBadgeLayout.planForCell(
        geo = geo,
        col = col,
        dayNum = dayNum,
        isToday = isToday,
        holiday = holiday,
        dayInfo = dayInfo,
        markers = markers,
        measureText = ::measureText
    )

    // ── 1. 위젯 격자 치수 ──

    @Test
    fun geometry_sevenColumnsFillWidgetWidth() {
        for ((wDp, hDp) in listOf(180f to 180f, 250f to 250f, 320f to 358f, 380f to 400f)) {
            val g = geo(wDp, hDp)
            assertEquals("7열 + 좌우 여백 = 위젯 폭", g.wf, g.colW * 7f + g.pad * 2f, 0.05f)
            assertTrue("rowH > 0: ${wDp}x$hDp", g.rowH > 0f)
            assertTrue("dateRowH > 0", g.dateRowH > 0f)
            assertTrue("cellRight > cellLeft", g.cellRight(0) > g.cellLeft(0))
            assertEquals(
                "cellRight(6) 은 오른쪽 여백 안쪽",
                g.wf - g.pad - g.gap / 2f,
                g.cellRight(6),
                0.05f
            )
        }
    }

    @Test
    fun geometry_badgeBaseTextSizeScalesWithCellWidthAndCapsAt8sp() {
        val small = geo(180f, 180f)
        val standard = geo(320f, 358f)
        val wide = geo(420f, 450f)
        // 칸이 좁으면 글자도 작아지고, 넉넉하면 8sp 상한
        assertTrue(small.badgeBaseTextSize < standard.badgeBaseTextSize)
        assertEquals(density * WidgetDutyBadgeLayout.BASE_TEXT_SP, standard.badgeBaseTextSize, 0.001f)
        assertEquals(density * WidgetDutyBadgeLayout.BASE_TEXT_SP, wide.badgeBaseTextSize, 0.001f)
        // 최소 축소 한도는 4.5sp — 180dp 위젯에서도 기본 크기가 이보다 작아지지 않습니다.
        assertTrue(small.badgeBaseTextSize >= small.badgeMinTextSize - 0.001f)
        assertEquals(density * WidgetDutyBadgeLayout.MIN_FULL_TEXT_SP, small.badgeMinTextSize, 0.001f)
        assertEquals(density * DutyBadgeLogic.DOT_DIAMETER_DP, standard.dotDiameter, 0.001f)
    }

    @Test
    fun geometry_holidayRowFitsInsideCellBelowDateRow() {
        val g = geo(320f, 358f)
        val row = 2
        val top = g.cellTop(row)
        val bottom = g.cellBottom(row)
        val holidayCy = g.holidayCy(row)
        assertTrue("date cy in cell", g.dateCy(row) > top)
        assertTrue("holiday cy below date", holidayCy > g.dateCy(row))
        assertTrue("holiday cy above block area end", holidayCy < bottom)
    }

    // ── 2. 실제 엑셀에서 확인한 2027년 1월 날짜 (1/1 · 1/4 · 1/9) ──

    @Test
    fun jan01_todayHoliday_withDuty_showsBadgeWithoutOverlap() {
        // 2027-01-01 금요일(일요일 시작 0 → 금요일 = 5열), 오늘 · 신정 · TPR Duty
        val dutyDay = day("TPR Duty", time = "12:30~21:30")
        for ((wDp, hDp) in listOf(180f to 180f, 250f to 250f, 320f to 358f, 380f to 400f, 420f to 450f)) {
            val g = geo(wDp, hDp)
            val p = plan(g, col = 5, dayNum = "1", dayInfo = dutyDay, isToday = true, holiday = "신정")
            assertNotNull("${wDp}dp 위젯에서 1/1 배지가 있어야 합니다", p)
            assertEquals("${wDp}dp", DutyBadgeLogic.ROW_DATE, p!!.row)
            assertFalse(p.dotOnly)
            assertTrue("라벨은 비어 있지 않음", p.label.isNotBlank())
            // 좁은 위젯(180~320dp)은 오늘 배지 + '오늘' 필 + 신정이 날짜 줄을 채워 소형 칩 D,
            // 넓은 위젯(380dp 이상)은 글자를 살짝 줄인 전체 라벨 Duty — 어느 쪽이든 겹치지 않습니다.
            if (wDp <= 320f) {
                assertEquals("${wDp}dp", "D", p.label)
            } else {
                assertEquals("${wDp}dp", "Duty", p.label)
                assertTrue("축소해도 최소 4.5sp 이상", p.textSizePx >= g.badgeMinTextSize - 0.001f)
            }
        }
    }

    @Test
    fun jan04_rCallSingleDigit_showsFullPurpleBadgeOnDateRow() {
        // 2027-01-04 월요일(1열), Roll-call notetaker → R-Call(보라 #7C3AED)
        val dutyDay = day("Roll-call notetaker")
        assertEquals(DutyBadgeLogic.COLOR_ROLL_CALL, DutyBadgeLogic.primaryBadge(dutyDay)!!.color)
        assertEquals(0xFF7C3AED.toInt(), DutyBadgeLogic.primaryBadge(dutyDay)!!.color)

        for ((wDp, hDp) in listOf(180f to 180f, 250f to 250f, 320f to 358f, 380f to 400f)) {
            val g = geo(wDp, hDp)
            val p = plan(g, col = 1, dayNum = "4", dayInfo = dutyDay)
            assertNotNull(p)
            assertEquals("${wDp}dp: 전체 라벨 R-Call", "R-Call", p!!.label)
            assertEquals(DutyBadgeLogic.ROW_DATE, p.row)
            assertFalse(p.dotOnly)
            assertTrue("글자 크기 >= 최소 4.5sp", p.textSizePx >= g.badgeMinTextSize - 0.001f)
            assertTrue("글자 크기 <= 기본 8sp", p.textSizePx <= g.badgeBaseTextSize + 0.001f)
        }
    }

    @Test
    fun jan09_dutyTwoDigit_showsFullBlueBadgeOnDateRow() {
        // 2027-01-09 토요일(6열), TPR Duty → Duty(파랑 #2563EB)
        val dutyDay = day("TPR Duty", time = "12:30~21:30")
        assertEquals(0xFF2563EB.toInt(), DutyBadgeLogic.primaryBadge(dutyDay)!!.color)

        for ((wDp, hDp) in listOf(180f to 180f, 250f to 250f, 320f to 358f, 380f to 400f)) {
            val g = geo(wDp, hDp)
            val p = plan(g, col = 6, dayNum = "9", dayInfo = dutyDay)
            assertNotNull(p)
            assertEquals("${wDp}dp: 전체 라벨 Duty", "Duty", p!!.label)
            assertEquals(DutyBadgeLogic.ROW_DATE, p.row)
            assertFalse(p.dotOnly)
            assertEquals("기본 크기 그대로", g.badgeBaseTextSize, p.textSizePx, 0.001f)
        }
    }

    @Test
    fun jan07_dutySingleDigit_alsoShowsFullDuty() {
        val g = geo(320f, 358f)
        val p = plan(g, col = 4, dayNum = "7", dayInfo = day("TPR Duty"))
        assertEquals("Duty", p!!.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, p.row)
        assertEquals(g.badgeBaseTextSize, p.textSizePx, 0.001f)
    }

    // ── 3. 폭별 시뮬레이션 — 두 자리 날짜 R-Call · 최소 크기 위젯 ──

    @Test
    fun rCall_twoDigitDate_shrinksFullLabelOnStandardWidget_compactOnlyOnTinyWidget() {
        val dutyDay = day("Roll-call notetaker")

        // 320×358dp(일반 5×5 위젯): 두 자리 날짜에서도 글자를 살짝 줄여 전체 라벨 R-Call
        val standard = geo(320f, 358f)
        val pStd = plan(standard, col = 4, dayNum = "14", dayInfo = dutyDay)!!
        assertEquals("R-Call", pStd.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, pStd.row)
        assertFalse(pStd.dotOnly)
        assertTrue("살짝 줄인 크기", pStd.textSizePx < standard.badgeBaseTextSize - 0.01f)
        assertTrue("최소 4.5sp 이상", pStd.textSizePx >= standard.badgeMinTextSize - 0.001f)

        // 250×250dp(기본 위젯): 여전히 전체 라벨 R-Call 을 날짜 줄에
        val compact250 = geo(250f, 250f)
        val p250 = plan(compact250, col = 4, dayNum = "14", dayInfo = dutyDay)!!
        assertEquals("R-Call", p250.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, p250.row)

        // 180×180dp(최소 리사이즈): 글자를 더 줄이면 4.5sp 미만이라 소형 칩 R 로 내려감
        val tiny = geo(180f, 180f)
        val pTiny = plan(tiny, col = 4, dayNum = "14", dayInfo = dutyDay)!!
        assertEquals("R", pTiny.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, pTiny.row)
        assertFalse(pTiny.dotOnly)
    }

    @Test
    fun rCall_twoDigitDate_fullLabelAppearsAtStandardWidthNotCompact() {
        val g = geo(320f, 358f)
        val p = plan(g, col = 4, dayNum = "24", dayInfo = day("Roll-call notetaker"))!!
        assertEquals("R-Call", p.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, p.row)
        assertFalse("compact R 이 아니라 전체 라벨", p.label == DutyBadgeLogic.ROLL_CALL.compact)
    }

    @Test
    fun otherBadges_brRetAndOtherRoles_useTheirOwnShortLabelsAndColors() {
        val g = geo(320f, 358f)
        val cases = listOf(
            Triple("Backroom Duty", "BR", 0xFF0F766E.toInt()),
            Triple("Return", "Ret", 0xFFB45309.toInt()),
            Triple("Checking/Packing", "Pack", 0xFF475569.toInt()),
            Triple("SSFA safety modify", "SSFA", 0xFF475569.toInt()),
            Triple("Mystery Task", "Role", 0xFF475569.toInt())
        )
        for ((role, label, color) in cases) {
            val d = day(role)
            val badge = DutyBadgeLogic.primaryBadge(d)!!
            assertEquals("role=$role", label, badge.label)
            assertEquals("role=$role color", color, badge.color)
            val p = plan(g, col = 4, dayNum = "14", dayInfo = d)!!
            assertEquals("role=$role label", label, p.label)
            assertEquals(DutyBadgeLogic.ROW_DATE, p.row)
        }
    }

    // ── 4. 다중 직책 — 대표 1개 (+자리가 남으면 +N) ──

    @Test
    fun multipleDuties_primaryDutyWinsAndExtraSuffixOnlyWhenItFits() {
        val multi = day("Roll-call notetaker", "TPR Duty")
        val g320 = geo(320f, 358f)
        val g250 = geo(250f, 250f)
        // 한 자리 날짜(4): 320dp 위젯은 Duty+1 전체가 들어감
        val p320 = plan(g320, col = 1, dayNum = "4", dayInfo = multi)!!
        assertEquals("Duty+1", p320.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, p320.row)
        // 250dp 기본 위젯은 +1 까지는 좁아 대표 라벨 Duty 만
        val p250 = plan(g250, col = 1, dayNum = "4", dayInfo = multi)!!
        assertEquals("Duty", p250.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, p250.row)
        // 두 자리 날짜(14): 320dp 위젯은 모든 칸의 대표 라벨 +1 이 안 들어가 Duty 만
        val pTwo = plan(g320, col = 4, dayNum = "14", dayInfo = multi)!!
        assertEquals("Duty", pTwo.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, pTwo.row)
        assertFalse(pTwo.label.contains("+"))
        // 우선순위: Backroom Duty + TPR Duty → Duty, Roll-call + Return → R-Call
        assertEquals("Duty", plan(g320, col = 4, dayNum = "14", dayInfo = day("Backroom Duty", "TPR Duty"))!!.label)
        assertEquals("R-Call", plan(g320, col = 4, dayNum = "14", dayInfo = day("Return", "Roll-call notetaker"))!!.label)
    }

    // ── 5. 겹침 방지 — 날짜 · 오늘 · 마커 · 공휴일 ──

    @Test
    fun markers_takeDateRowSpaceAndBadgeMovesToSecondRowWithoutOverlap() {
        val g = geo(320f, 358f)
        val dutyDay = day("TPR Duty")
        val markers = listOf(WidgetDutyBadgeLayout.MarkerSpec("연3h", WcColors.LEAVE.text))
        val p = plan(g, col = 4, dayNum = "14", dayInfo = dutyDay, holiday = "신정", markers = markers)!!
        assertEquals(DutyBadgeLogic.ROW_SECOND, p.row)
        assertEquals("Duty", p.label)
        assertFalse(p.dotOnly)

        // 실제로 그려지는 자리 계산: 날짜 줄 마커가 끝나는 왼쪽 x 보다 배지가 오른쪽으로 넘어오지 않는다.
        val left = g.cellLeft(4)
        val right = g.cellRight(4)
        val header = WidgetDutyBadgeLayout.layoutDateHeader(g, left, right, "14", false, ::measureText)
        val markerLayout = WidgetDutyBadgeLayout.layoutMarkers(g, right, header.dateRowEndX, markers, ::measureText)
        assertNotNull("연3h 마커가 날짜 줄에 그려져야 합니다", markerLayout.leftX)
        val holidayRow = WidgetDutyBadgeLayout.layoutHolidayRow(g, left, right, "신정", ::measureText)
        // 아래 줄(공휴일 줄) 오른쪽 남은 폭 안에 배지가 들어감 → 공휴일 이름 '신정'과 겹치지 않음
        val secondRowSpace = (right - g.contentRightInset) - holidayRow.textEndX - g.cellPad * 0.35f
        assertTrue("공휴일 이름과 겹치지 않음", p.badgeWidthPx <= secondRowSpace + 0.001f)
        assertTrue(
            "배지 왼쪽이 공휴일 글자 오른쪽보다 오른쪽",
            (right - g.contentRightInset) - p.badgeWidthPx >= holidayRow.textEndX - 0.001f
        )
    }

    @Test
    fun markerLayout_neverCrossesDateNumberAndSkipsMarkersThatDoNotFit() {
        val g = geo(250f, 250f)
        val left = g.cellLeft(6)
        val right = g.cellRight(6)
        val header = WidgetDutyBadgeLayout.layoutDateHeader(g, left, right, "24", false, ::measureText)

        val one = WidgetDutyBadgeLayout.layoutMarkers(
            g, right, header.dateRowEndX,
            listOf(WidgetDutyBadgeLayout.MarkerSpec("연3h", WcColors.LEAVE.text)),
            ::measureText
        )
        assertEquals(1, one.runs.size)
        assertTrue("마커 왼쪽 >= 날짜 끝", one.runs[0].leftX >= header.dateRowEndX)
        assertTrue("마커 오른쪽 <= 칸 안쪽", one.runs[0].rightX <= right)

        // 마커 두 개(연3h · +2h)가 날짜 줄에 다 안 들어가면 뒤쪽(오른쪽) 하나만 그리고 왼쪽 마커는 건너뜁니다.
        val two = WidgetDutyBadgeLayout.layoutMarkers(
            g, right, header.dateRowEndX,
            listOf(
                WidgetDutyBadgeLayout.MarkerSpec("연3h", WcColors.LEAVE.text),
                WidgetDutyBadgeLayout.MarkerSpec("+2h", WcColors.kind("연장근무").text)
            ),
            ::measureText
        )
        assertTrue(two.runs.size <= 2)
        for (r in two.runs) assertTrue(r.leftX >= header.dateRowEndX)
        // 자리가 전혀 없으면 아무 마커도 그리지 않고 leftX = null
        val none = WidgetDutyBadgeLayout.layoutMarkers(
            g, right, right + 50f,
            listOf(WidgetDutyBadgeLayout.MarkerSpec("연3h", WcColors.LEAVE.text)),
            ::measureText
        )
        assertTrue(none.runs.isEmpty())
        assertNull(none.leftX)
    }

    @Test
    fun todayBadgeAndPill_leaveRoomForBadgeOnDateRowOrSecondRow() {
        for ((wDp, hDp) in listOf(180f to 180f, 250f to 250f, 320f to 358f, 380f to 400f, 420f to 450f)) {
            val g = geo(wDp, hDp)
            val left = g.cellLeft(5)
            val right = g.cellRight(5)
            val header = WidgetDutyBadgeLayout.layoutDateHeader(g, left, right, "1", true, ::measureText)
            // 오늘 파란 배지와 '오늘' 노랑 필이 서로 겹치지 않음
            assertTrue(header.badgeRight > header.badgeLeft)
            val pill = header.pill
            assertNotNull("${wDp}dp: 오늘 필", pill)
            assertTrue("오늘 필은 파란 배지 오른쪽", pill!!.leftX >= header.badgeRight)
            assertTrue("오늘 필은 칸 안쪽", pill.rightX <= right)
            assertTrue("날짜 줄 끝은 오늘 필 오른쪽", header.dateRowEndX >= pill.rightX)

            val p = plan(g, col = 5, dayNum = "1", dayInfo = day("TPR Duty"), isToday = true, holiday = "신정")!!
            val holidayRow = WidgetDutyBadgeLayout.layoutHolidayRow(g, left, right, "신정", ::measureText)
            if (p.row == DutyBadgeLogic.ROW_DATE) {
                val dateSpace = (right - g.contentRightInset) - header.dateRowEndX - g.cellPad * 0.5f
                assertTrue("${wDp}dp: 날짜 줄 배지가 오늘 필·날짜와 겹치지 않음", p.badgeWidthPx <= dateSpace + 0.001f)
            } else {
                val secondSpace = (right - g.contentRightInset) - holidayRow.textEndX - g.cellPad * 0.35f
                assertTrue("${wDp}dp: 공휴일 줄 배지가 신정과 겹치지 않음", p.badgeWidthPx <= secondSpace + 0.001f)
            }
        }
    }

    @Test
    fun holidayNameBlocksSecondRowSpace_butSecondRowStillUsedWhenDateRowIsFull() {
        val g = geo(320f, 358f)
        val left = g.cellLeft(4)
        val right = g.cellRight(4)
        val withHoliday = WidgetDutyBadgeLayout.layoutHolidayRow(g, left, right, "신정", ::measureText)
        val noHoliday = WidgetDutyBadgeLayout.layoutHolidayRow(g, left, right, null, ::measureText)
        assertTrue("공휴일 글자가 오른쪽으로 더 나감", withHoliday.textEndX > noHoliday.textEndX)
        assertTrue("공휴일 글자 크기는 4.5sp 이상", withHoliday.textSizePx >= g.density * 4.5f - 0.001f)
        // 아주 긴 공휴일 이름도 칸 폭 안으로 축소
        val longName = WidgetDutyBadgeLayout.layoutHolidayRow(g, left, right, "설날연휴첫째날", ::measureText)
        assertTrue(longName.textEndX <= right - g.cellPad + 0.5f)
    }

    // ── 6. 점 · 생략 폴백 ──

    @Test
    fun fallbackOrder_dotThenOmit_keepsDutyBadgeLogicOrder() {
        val g = geo(320f, 358f)
        val dot = g.dotDiameter
        val compactW = measureText(DutyBadgeLogic.ROLL_CALL.compact, g.badgeBaseTextSize) + g.badgePadX
        assertTrue(compactW > dot)

        // 소형 칩보다 좁고 점보다 넓은 자리 → 점만
        val pDot = WidgetDutyBadgeLayout.plan(
            g, DutyBadgeLogic.ROLL_CALL, 0,
            dateRowSpacePx = dot * 1.2f,
            secondRowSpacePx = dot * 1.2f,
            measureText = ::measureText
        )!!
        assertTrue(pDot.dotOnly)
        assertEquals("", pDot.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, pDot.row)
        assertEquals(dot, pDot.badgeWidthPx, 0.001f)

        // 날짜 줄엔 점도 안 들어가고 아래 줄엔 들어가면 아래 줄 점
        val pSecondDot = WidgetDutyBadgeLayout.plan(
            g, DutyBadgeLogic.ROLL_CALL, 0,
            dateRowSpacePx = dot * 0.5f,
            secondRowSpacePx = dot * 1.2f,
            measureText = ::measureText
        )!!
        assertTrue(pSecondDot.dotOnly)
        assertEquals(DutyBadgeLogic.ROW_SECOND, pSecondDot.row)

        // 양쪽 다 점보다 좁으면 생략
        assertNull(
            WidgetDutyBadgeLayout.plan(
                g, DutyBadgeLogic.ROLL_CALL, 0,
                dateRowSpacePx = dot * 0.5f,
                secondRowSpacePx = dot * 0.5f,
                measureText = ::measureText
            )
        )
    }

    @Test
    fun tinyCell_fallsBackToCompactOrDotNeverOverlaps() {
        // 180dp 최소 위젯 + 마커 + 공휴일 + 두 자리 날짜 → 자리가 아주 좁아도 겹치지 않는 결과만 냅니다.
        val g = geo(180f, 180f)
        val dutyDay = day("Roll-call notetaker")
        val markers = listOf(WidgetDutyBadgeLayout.MarkerSpec("연3h", WcColors.LEAVE.text))
        val p = plan(g, col = 4, dayNum = "24", dayInfo = dutyDay, holiday = "신정", markers = markers)
        if (p != null) {
            val left = g.cellLeft(4)
            val right = g.cellRight(4)
            val header = WidgetDutyBadgeLayout.layoutDateHeader(g, left, right, "24", false, ::measureText)
            val markerLayout = WidgetDutyBadgeLayout.layoutMarkers(g, right, header.dateRowEndX, markers, ::measureText)
            val holidayRow = WidgetDutyBadgeLayout.layoutHolidayRow(g, left, right, "신정", ::measureText)
            val dateSpace = (if (markerLayout.leftX != null) markerLayout.leftX - g.cellPad * 0.5f else right - g.contentRightInset) -
                header.dateRowEndX - g.cellPad * 0.5f
            val secondSpace = (right - g.contentRightInset) - holidayRow.textEndX - g.cellPad * 0.35f
            val space = if (p.row == DutyBadgeLogic.ROW_DATE) dateSpace else secondSpace
            val drawn = if (p.dotOnly) g.dotDiameter else p.badgeWidthPx
            assertTrue("그려지는 배지가 남은 폭 안에", drawn <= space + 0.001f)
        }
    }

    // ── 7. 표시 조건 (OFF · 빈 날짜 · 직책 없음) ──

    @Test
    fun offDayAndEmptyDay_showNoWidgetBadge() {
        val g = geo(320f, 358f)
        assertNull(plan(g, 4, "14", day("TPR Duty", type = "OFF")))
        assertNull(plan(g, 4, "14", day("TPR Duty", type = " off ")))
        assertNull(plan(g, 4, "14", day("TPR Duty", type = "")))
        assertNull(plan(g, 4, "14", DayInfo(type = "TPR근무", time = "11:30~20:30")))
        assertNull(plan(g, 4, "14", null))
        // 근무일 + 직책 → 표시
        assertNotNull(plan(g, 4, "14", day("TPR Duty")))
    }

    // ── 8. 전체 폭·역할·날짜 조합 불변식 ──

    @Test
    fun allWidthsAndRoles_placementNeverOverlapsAndNeverExceedsAvailableSpace() {
        val roles = listOf(
            "TPR Duty", "Backroom Duty", "Roll-call notetaker", "Return",
            "Checking/Packing", "SSFA safety modify", "Mystery Task"
        )
        val dayNums = listOf("1", "4", "9", "14", "24", "31")
        val holidays = listOf(null, "신정")
        var checked = 0
        for (wDp in 180..420 step 20) {
            val g = geo(wDp.toFloat(), (wDp + 38).toFloat())
            for (col in 0..6) {
                for (dayNum in dayNums) {
                    for (holiday in holidays) {
                        for (role in roles) {
                            for (isToday in listOf(false, true)) {
                                val d = day(role)
                                val p = plan(g, col, dayNum, d, isToday = isToday, holiday = holiday) ?: continue
                                checked++
                                val left = g.cellLeft(col)
                                val right = g.cellRight(col)
                                val header = WidgetDutyBadgeLayout.layoutDateHeader(g, left, right, dayNum, isToday, ::measureText)
                                val holidayRow = WidgetDutyBadgeLayout.layoutHolidayRow(g, left, right, holiday, ::measureText)
                                val edge = right - g.contentRightInset
                                val space = if (p.row == DutyBadgeLogic.ROW_DATE) {
                                    edge - header.dateRowEndX - g.cellPad * 0.5f
                                } else {
                                    edge - holidayRow.textEndX - g.cellPad * 0.35f
                                }
                                val drawn = if (p.dotOnly) g.dotDiameter else p.badgeWidthPx
                                assertTrue(
                                    "w=${wDp}dp col=$col day=$dayNum hol=$holiday role=$role today=$isToday: " +
                                        "drawn=${drawn / density}dp > space=${space / density}dp",
                                    drawn <= space + 0.002f
                                )
                                assertTrue("배지 왼쪽 >= 왼쪽 칸 경계", (edge - drawn) >= left)
                                if (!p.dotOnly) {
                                    assertTrue("라벨 비어 있지 않음", p.label.isNotBlank())
                                    assertTrue("배지 높이 > 0", p.badgeHeightPx > 0f)
                                    assertTrue("글자 크기 > 0", p.textSizePx > 0f)
                                    assertTrue("글자 크기 <= 기본 크기", p.textSizePx <= g.badgeBaseTextSize + 0.001f)
                                }
                            }
                        }
                    }
                }
            }
        }
        assertTrue("표시되는 조합이 충분히 검증됨: $checked", checked > 1000)
    }

    @Test
    fun fullLabelsNeverDropBelowMinSize_fittedTextOnlyBetweenMinAndBase() {
        val g = geo(320f, 358f)
        for (role in listOf("TPR Duty", "Backroom Duty", "Roll-call notetaker", "Return")) {
            val badge = DutyBadgeLogic.badgeFor(role)
            for (space in 1..80) {
                val p = WidgetDutyBadgeLayout.plan(
                    g, badge, 0,
                    dateRowSpacePx = space * 2f,
                    secondRowSpacePx = space * 2f,
                    measureText = ::measureText
                ) ?: continue
                if (p.dotOnly) continue
                if (p.label == badge.compact) continue
                assertTrue(
                    "role=$role space=${space * 2f}px size=${p.textSizePx}: 최소 4.5sp 미만",
                    p.textSizePx >= g.badgeMinTextSize - 0.001f
                )
                assertTrue(p.textSizePx <= g.badgeBaseTextSize + 0.001f)
                // 글자를 줄인 경우(축소 full)에는 라벨이 대표 라벨 그대로 (+N 없음)
                if (abs(p.textSizePx - g.badgeBaseTextSize) > 0.01f) {
                    assertEquals(badge.label, p.label)
                }
            }
        }
    }

    @Test
    fun widgetColors_useDutyBadgePaletteExactly() {
        assertEquals(0xFF2563EB.toInt(), DutyBadgeLogic.DUTY.color)
        assertEquals(0xFF0F766E.toInt(), DutyBadgeLogic.BACKROOM.color)
        assertEquals(0xFF7C3AED.toInt(), DutyBadgeLogic.ROLL_CALL.color)
        assertEquals(0xFFB45309.toInt(), DutyBadgeLogic.RETURN.color)
        assertEquals(0xFF475569.toInt(), DutyBadgeLogic.PACK.color)
        // 위젯은 primaryBadge 의 Badge.color 를 그대로 사용합니다(흰 글씨).
        assertEquals(DutyBadgeLogic.COLOR_ROLL_CALL, DutyBadgeLogic.primaryBadge(day("Roll-call notetaker"))!!.color)
    }

    @Test
    fun todayTaskWidgetDutyLine_unchanged() {
        // 브리프: TodayTaskWidgetRenderer 의 기존 `직책 ...` 하단 1줄 칩은 그대로 유지 → 데이터 경로도 그대로.
        val data = WidgetData.buildTodayTask(
            today = java.time.LocalDate.of(2027, 1, 4),
            day = day("Roll-call notetaker"),
            nowHM = "12:00"
        )
        assertNotNull(data.dutyLine)
        assertTrue(data.dutyLine!!.contains("Roll-call notetaker"))
    }
}

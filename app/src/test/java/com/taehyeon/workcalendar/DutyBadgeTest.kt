package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.0.3 ~ v1.0.4 JVM 단위 테스트 — 월간 달력 날짜 칸 직책 배지.
 *  - 표시 조건(shouldShow) · 자리 선택(choose)
 *  - v1.0.4: 직책별 짧은 배지 매핑(`Roll-call notetaker` → `R-Call` 등) · 우선순위 · `+1` · 색 대비 · 줄인 전체 라벨
 *
 * 직책 문구는 실제 엑셀 역할 이름(영문)과 익명 예시만 사용하며 실명은 넣지 않습니다.
 */
class DutyBadgeTest {

    private fun duty(role: String = "TPR Duty", time: String = "13-19") =
        PersonalDuty(role = role, time = time, section = "Transport Room")

    private fun workDay(vararg duties: PersonalDuty) = DayInfo(
        type = "TPR근무",
        time = "13:00~21:30",
        duties = duties.toList()
    )

    // ── 1. 표시 조건 ──

    @Test
    fun shouldShow_falseForEmptyDate() {
        assertFalse(DutyBadgeLogic.shouldShow(null))
    }

    @Test
    fun shouldShow_falseWhenNoDuties() {
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = "TPR근무", time = "13:00~21:30")))
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = "1층근무", time = "11:30~20:30", duties = emptyList())))
    }

    @Test
    fun shouldShow_falseForOffDayEvenIfDutiesExist() {
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = "OFF", duties = listOf(duty()))))
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = " off ", duties = listOf(duty()))))
    }

    @Test
    fun shouldShow_falseForBlankTypeEvenIfDutiesExist() {
        // 구분이 비어 있는 날은 "빈 날짜"로 보고 표시하지 않습니다.
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = "", duties = listOf(duty()))))
        assertFalse(DutyBadgeLogic.shouldShow(DayInfo(type = "   ", duties = listOf(duty()))))
    }

    @Test
    fun shouldShow_trueForWorkDayWithDuties() {
        assertTrue(DutyBadgeLogic.shouldShow(workDay(duty())))
        assertTrue(DutyBadgeLogic.shouldShow(DayInfo(type = "1층근무", duties = listOf(duty()))))
        assertTrue(DutyBadgeLogic.shouldShow(DayInfo(type = "백룸근무", duties = listOf(duty(role = "Backroom Duty", time = "14-20")))))
        assertTrue(DutyBadgeLogic.shouldShow(DayInfo(type = "근무", duties = listOf(duty()))))
        assertTrue(DutyBadgeLogic.shouldShow(DayInfo(type = "특근", duties = listOf(duty()))))
    }

    @Test
    fun shouldShow_trueWithMultipleDuties() {
        val day = workDay(duty(), duty(role = "Roll-call notetaker", time = ""))
        assertTrue(DutyBadgeLogic.shouldShow(day))
    }

    @Test
    fun shouldShow_trueEvenWhenDutyHasNoTime() {
        assertTrue(DutyBadgeLogic.shouldShow(workDay(duty(role = "Roll-call notetaker", time = ""))))
    }

    // ── 2. 라벨 ──

    @Test
    fun labelFor_returnsDutyOnlyWhenShown() {
        assertEquals("Duty", DutyBadgeLogic.labelFor(workDay(duty())))
        assertEquals("Duty", DutyBadgeLogic.FULL_LABEL)
        assertNull(DutyBadgeLogic.labelFor(null))
        assertNull(DutyBadgeLogic.labelFor(DayInfo(type = "TPR근무")))
        assertNull(DutyBadgeLogic.labelFor(DayInfo(type = "OFF", duties = listOf(duty()))))
        assertNull(DutyBadgeLogic.labelFor(DayInfo(type = "", duties = listOf(duty()))))
    }

    // ── 3. 자리 선택 ──

    // 사용자 폰 기준: full = 62px, compact = 28px, dot = 14px 정도로 가정
    private val full = 62f
    private val compact = 28f
    private val dot = 14f

    @Test
    fun choose_fullBadgeOnDateRowWhenSpaceIsEnough() {
        val p = DutyBadgeLogic.choose(
            dateRowSpacePx = 80f,
            secondRowSpacePx = 120f,
            fullBadgeWidthPx = full,
            compactBadgeWidthPx = compact,
            dotDiameterPx = dot
        )
        assertNotNull(p)
        assertEquals("Duty", p!!.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, p.row)
        assertFalse(p.dotOnly)
    }

    @Test
    fun choose_exactFitCountsAsFitting() {
        val p = DutyBadgeLogic.choose(full, full, full, compact, dot)
        assertEquals(DutyBadgeLogic.Placement("Duty", DutyBadgeLogic.ROW_DATE), p)
        val c = DutyBadgeLogic.choose(compact, compact, full, compact, dot)
        assertEquals(DutyBadgeLogic.Placement("D", DutyBadgeLogic.ROW_DATE), c)
    }

    @Test
    fun choose_compactChipOnDateRowWhenFullLabelDoesNotFit() {
        // 2자리 날짜 · 좁은 폰: 날짜 줄 남은 폭 40px → `Duty`(62px)는 안 들어가고 `D`(28px)는 들어감
        val p = DutyBadgeLogic.choose(40f, 120f, full, compact, dot)
        assertEquals("D", p!!.label)
        assertEquals(DutyBadgeLogic.ROW_DATE, p.row)
        assertFalse(p.dotOnly)
        assertEquals("D", DutyBadgeLogic.COMPACT_LABEL)
    }

    @Test
    fun choose_fullBadgeMovesToSecondRowWhenDateRowIsFull() {
        // 오늘 칸(날짜 배지 + `오늘` 필)처럼 날짜 줄이 꽉 찬 경우 → 아래 줄 오른쪽에 `Duty`
        val p = DutyBadgeLogic.choose(3f, 120f, full, compact, dot)
        assertEquals("Duty", p!!.label)
        assertEquals(DutyBadgeLogic.ROW_SECOND, p.row)
        assertFalse(p.dotOnly)
    }

    @Test
    fun choose_compactChipOnSecondRowWhenHolidayTakesSpace() {
        // 아래 줄에 공휴일 이름이 있어 남은 폭 40px → 소형 칩 `D`
        val p = DutyBadgeLogic.choose(0f, 40f, full, compact, dot)
        assertEquals("D", p!!.label)
        assertEquals(DutyBadgeLogic.ROW_SECOND, p.row)
        assertFalse(p.dotOnly)
    }

    @Test
    fun choose_dotFallbackWhenNoRoomForText() {
        // 날짜 줄 0px · 아래 줄 20px(공휴일 이름이 넓음) → 글자 칩은 안 들어가고 점(14px)만 아래 줄에
        val p = DutyBadgeLogic.choose(0f, 20f, full, compact, dot)
        assertNotNull(p)
        assertTrue(p!!.dotOnly)
        assertEquals(DutyBadgeLogic.ROW_SECOND, p.row)
        assertEquals("", p.label)

        // 점은 날짜 줄에 들어가면 날짜 줄을 먼저 씁니다.
        val d = DutyBadgeLogic.choose(16f, 0f, full, compact, dot)
        assertNotNull(d)
        assertTrue(d!!.dotOnly)
        assertEquals(DutyBadgeLogic.ROW_DATE, d!!.row)
    }

    @Test
    fun choose_returnsNullWhenEvenDotDoesNotFit() {
        assertNull(DutyBadgeLogic.choose(0f, 0f, full, compact, dot))
        assertNull(DutyBadgeLogic.choose(dot - 1f, dot - 1f, full, compact, dot))
    }

    @Test
    fun choose_prefersDateRowFullOverSecondRowFull() {
        val p = DutyBadgeLogic.choose(80f, 120f, full, compact, dot)
        assertEquals(DutyBadgeLogic.ROW_DATE, p!!.row)
        assertEquals("Duty", p.label)
    }

    @Test
    fun choose_prefersCompactOnDateRowOverFullOnSecondRow() {
        val p = DutyBadgeLogic.choose(40f, 120f, full, compact, dot)
        assertEquals(DutyBadgeLogic.ROW_DATE, p!!.row)
        assertEquals("D", p.label)
    }

    // ── 4. v1.0.4 직책별 짧은 배지 매핑 ──

    @Test
    fun badgeFor_rollCallNotetaker_isRCallWithCapitalC() {
        // 대소문자 · 공백 · 하이픈을 무시하고 같은 `R-Call` 배지로 맞춥니다.
        for (role in listOf(
            "Roll-call notetaker", "Roll Call Notetaker", "ROLL-CALL NOTETAKER",
            "rollcall notetaker", "Roll-call", "Roll call", "ROLL-CALL", " Roll - Call  notetaker "
        )) {
            val b = DutyBadgeLogic.badgeFor(role)
            assertEquals("role=$role", "R-Call", b.label)
            assertEquals("R", b.compact)
            assertEquals(DutyBadgeLogic.COLOR_ROLL_CALL, b.color)
            assertEquals(DutyBadgeLogic.PRIORITY_ROLL_CALL, b.priority)
        }
        // 라벨은 정확히 `R-Call` (대문자 C) — 소문자 c(`R-call`)가 아닙니다.
        assertEquals("R-Call", DutyBadgeLogic.ROLL_CALL.label)
        assertFalse(DutyBadgeLogic.ROLL_CALL.label.contains("R-call"))
    }

    @Test
    fun badgeFor_coreRoles_matchShortLabels() {
        assertEquals("Duty", DutyBadgeLogic.badgeFor("TPR Duty").label)
        assertEquals("D", DutyBadgeLogic.badgeFor("TPR Duty").compact)
        assertEquals("Duty", DutyBadgeLogic.badgeFor("tpr duty").label)
        assertEquals("Duty", DutyBadgeLogic.badgeFor(" TPR-Duty ").label)
        assertEquals("Duty", DutyBadgeLogic.badgeFor("TPR  DUTY").label)

        assertEquals("BR", DutyBadgeLogic.badgeFor("Backroom Duty").label)
        assertEquals("B", DutyBadgeLogic.badgeFor("Backroom Duty").compact)
        assertEquals("BR", DutyBadgeLogic.badgeFor("backroom-duty").label)
        assertEquals("BR", DutyBadgeLogic.badgeFor("BACKROOM  DUTY").label)

        assertEquals("Ret", DutyBadgeLogic.badgeFor("Return").label)
        assertEquals("RT", DutyBadgeLogic.badgeFor("Return").compact)
        assertEquals("Ret", DutyBadgeLogic.badgeFor(" RETURN ").label)
        assertEquals("Ret", DutyBadgeLogic.badgeFor("return").label)
        // `Return` 의 시간 칸 표기(DD / NDD)만 들어와도 같은 `Ret` 배지
        assertEquals("Ret", DutyBadgeLogic.badgeFor("DD").label)
        assertEquals("Ret", DutyBadgeLogic.badgeFor("ndd").label)
    }

    @Test
    fun badgeFor_otherRealRoles_mapToShortReadableLabels() {
        // 실제 데일리태스크 엑셀 하단 직책 표에서 나오는 역할 문구 기준
        val cases = mapOf(
            "Checking/Packing" to "Pack",
            "Air Pick" to "Air",
            "Stock & P-tag / Rack66" to "P-tag",
            "Stock & P-tag / Rack 13,14" to "P-tag",
            "17:00 Hybrid check & W29" to "Hyb",
            "SLM (Alerts & Prepare SL)" to "SLM",
            "TSP Return BTS" to "TSP",
            "Local Local Shortage+추가오더" to "Short",
            "JIT Hunter" to "JIT",
            "SSFA empty buffer + safety" to "SSFA",
            "SSFA safety modify" to "SSFA",
            "FS empty buffer + safety" to "FS",
            "FS safety modify" to "FS",
            "TT handover (오전) 13시 00분" to "TT",
            "TT handover (오후) 19시 30분" to "TT",
            "Backflow" to "BF",
            "CASY" to "CASY",
            "Unconfirmed check" to "Unc",
            "Internal order Realese" to "IO",
            "Backroom" to "BR"
        )
        for ((role, label) in cases) assertEquals("role=$role", label, DutyBadgeLogic.badgeFor(role).label)
        // `TSP Return BTS` 는 `Ret` 가 아니라 `TSP` — `Return` 보다 먼저 맞춥니다.
        assertNotEquals("Ret", DutyBadgeLogic.badgeFor("TSP Return BTS").label)
        // `Unconfirmed check` · `Hybrid check` 는 `Checking/Packing` 과 섞이지 않습니다.
        assertEquals("Unc", DutyBadgeLogic.badgeFor("Unconfirmed check").label)
        assertEquals("Hyb", DutyBadgeLogic.badgeFor("17:00 Hybrid check & W29").label)
    }

    @Test
    fun badgeFor_unknownAndBlankRoles_fallBackToRole() {
        for (role in listOf("SAFETY CHECK", "Mystery Task", "", "   ", "!!!")) {
            val b = DutyBadgeLogic.badgeFor(role)
            assertEquals("role=$role", "Role", b.label)
            assertEquals("?", b.compact)
            assertEquals(DutyBadgeLogic.PRIORITY_UNKNOWN, b.priority)
        }
        assertEquals("Role", DutyBadgeLogic.badgeFor(null).label)
    }

    @Test
    fun normalize_ignoresCaseSpaceHyphenAndPunctuation() {
        assertEquals("rollcallnotetaker", DutyBadgeLogic.normalize("Roll-call notetaker"))
        assertEquals("tprduty", DutyBadgeLogic.normalize(" TPR-Duty "))
        assertEquals("stockptagrack66", DutyBadgeLogic.normalize("Stock & P-tag / Rack66"))
        assertEquals("", DutyBadgeLogic.normalize(null))
        assertEquals("", DutyBadgeLogic.normalize(" - "))
    }

    @Test
    fun allBadges_haveReadableCompactAndOpaqueColors() {
        for (b in DutyBadgeLogic.ALL_BADGES) {
            assertTrue("label too long: ${b.label}", b.label.isNotBlank() && b.label.length <= 6)
            assertTrue("compact empty: ${b.label}", b.compact.isNotBlank())
            assertNotEquals("full/compact must differ: ${b.label}", b.label, b.compact)
            assertEquals("opaque color: ${b.label}", 0xFF, (b.color ushr 24) and 0xFF)
        }
    }

    @Test
    fun colors_matchPaletteAndStandOutOnTodayCell() {
        assertEquals(WcColors.TPR.solid, DutyBadgeLogic.COLOR_DUTY)
        assertEquals(WcColors.BACKROOM.solid, DutyBadgeLogic.COLOR_BACKROOM)
        val roleColors = setOf(
            DutyBadgeLogic.COLOR_DUTY, DutyBadgeLogic.COLOR_BACKROOM,
            DutyBadgeLogic.COLOR_ROLL_CALL, DutyBadgeLogic.COLOR_RETURN,
            DutyBadgeLogic.COLOR_OTHER
        )
        // Duty(파랑) · BR(청록) · R-Call(보라) · Ret(호박) · 기타(슬레이트)는 서로 다른 색
        assertEquals(5, roleColors.size)
        for (c in roleColors) {
            assertNotEquals(WcColors.TODAY_BG, c)
            // 흰 글씨 대비 4.5:1 이상 (WCAG AA)
            val whiteContrast = 1.05 / (relativeLuminance(c) + 0.05)
            assertTrue("white text contrast too low: ${Integer.toHexString(c)} = $whiteContrast", whiteContrast >= 4.5)
            // 오늘 칸 배경(#DBE7F7) 위에서도 3:1 이상
            val todayLum = relativeLuminance(WcColors.TODAY_BG)
            val bgContrast = (todayLum + 0.05) / (relativeLuminance(c) + 0.05)
            assertTrue("badge vs today bg contrast too low: ${Integer.toHexString(c)} = $bgContrast", bgContrast >= 3.0)
        }
    }

    private fun relativeLuminance(color: Int): Double {
        fun channel(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel((color shr 16) and 0xFF) +
            0.7152 * channel((color shr 8) and 0xFF) +
            0.0722 * channel(color and 0xFF)
    }

    // ── 5. v1.0.4 우선순위 · 대표 배지 · +1 ──

    @Test
    fun primaryBadge_priority_dutyOverBrOverRCallOverRetOverOther() {
        assertEquals(
            "Duty",
            DutyBadgeLogic.primaryBadge(
                workDay(duty("Roll-call notetaker"), duty("Return"), duty("Backroom Duty"), duty("TPR Duty"), duty("JIT Hunter"))
            )!!.label
        )
        assertEquals(
            "BR",
            DutyBadgeLogic.primaryBadge(workDay(duty("Roll-call notetaker"), duty("Return"), duty("Backroom Duty")))!!.label
        )
        assertEquals(
            "R-Call",
            DutyBadgeLogic.primaryBadge(workDay(duty("Return"), duty("JIT Hunter"), duty("Roll-call notetaker")))!!.label
        )
        assertEquals("Ret", DutyBadgeLogic.primaryBadge(workDay(duty("SSFA safety modify"), duty("Return")))!!.label)
        // 기타끼리는 직책 표에 먼저 나온 쪽
        assertEquals("JIT", DutyBadgeLogic.primaryBadge(workDay(duty("JIT Hunter"), duty("SSFA safety modify")))!!.label)
        assertEquals("SSFA", DutyBadgeLogic.primaryBadge(workDay(duty("SSFA safety modify"), duty("JIT Hunter")))!!.label)
    }

    @Test
    fun primaryBadge_prefersKnownRoleOverUnknown() {
        assertEquals("JIT", DutyBadgeLogic.primaryBadge(workDay(duty("SAFETY CHECK"), duty("JIT Hunter")))!!.label)
        assertEquals("Role", DutyBadgeLogic.primaryBadge(workDay(duty("Mystery Task")))!!.label)
    }

    @Test
    fun primaryBadge_keepsFirstDutyWhenPriorityIsEqual() {
        assertEquals("FS", DutyBadgeLogic.primaryBadge(workDay(duty("FS safety modify"), duty("SSFA safety modify")))!!.label)
        assertEquals("SSFA", DutyBadgeLogic.primaryBadge(workDay(duty("SSFA safety modify"), duty("FS safety modify")))!!.label)
    }

    @Test
    fun primaryBadge_nullWhenNotShown() {
        assertNull(DutyBadgeLogic.primaryBadge(null))
        assertNull(DutyBadgeLogic.primaryBadge(DayInfo(type = "TPR근무")))
        assertNull(DutyBadgeLogic.primaryBadge(DayInfo(type = "OFF", duties = listOf(duty("Roll-call notetaker")))))
        assertNull(DutyBadgeLogic.primaryBadge(DayInfo(type = "", duties = listOf(duty()))))
    }

    @Test
    fun labelFor_followsRoleMapping() {
        assertEquals("R-Call", DutyBadgeLogic.labelFor(workDay(duty("Roll-call notetaker", time = ""))))
        assertEquals("BR", DutyBadgeLogic.labelFor(workDay(duty("Backroom Duty", time = "09-14"))))
        assertEquals("Ret", DutyBadgeLogic.labelFor(workDay(duty("Return", time = "DD"))))
        assertEquals("Duty", DutyBadgeLogic.labelFor(workDay(duty("TPR Duty"), duty("Roll-call notetaker"))))
    }

    @Test
    fun extraCount_countsOtherDistinctBadgesOnly() {
        assertEquals(0, DutyBadgeLogic.extraCount(workDay(duty("Roll-call notetaker"))))
        assertEquals(1, DutyBadgeLogic.extraCount(workDay(duty("TPR Duty"), duty("Roll-call notetaker"))))
        assertEquals(2, DutyBadgeLogic.extraCount(workDay(duty("TPR Duty"), duty("Roll-call notetaker"), duty("Return"))))
        // 같은 배지로 합쳐지는 직책(SSFA 두 건)은 더 있는 배지로 세지 않습니다.
        assertEquals(0, DutyBadgeLogic.extraCount(workDay(duty("SSFA safety modify"), duty("SSFA empty buffer + safety"))))
        // 표시하지 않는 날 · 직책 없음은 0
        assertEquals(0, DutyBadgeLogic.extraCount(DayInfo(type = "OFF", duties = listOf(duty(), duty("Return")))))
        assertEquals(0, DutyBadgeLogic.extraCount(DayInfo(type = "TPR근무")))
        assertEquals(0, DutyBadgeLogic.extraCount(null))
    }

    @Test
    fun labelWithExtra_appendsCountOnlyWhenThereIsAnotherBadge() {
        assertEquals("Duty", DutyBadgeLogic.labelWithExtra(DutyBadgeLogic.DUTY, 0))
        assertEquals("Duty+1", DutyBadgeLogic.labelWithExtra(DutyBadgeLogic.DUTY, 1))
        assertEquals("R-Call", DutyBadgeLogic.labelWithExtra(DutyBadgeLogic.ROLL_CALL, 0))
        assertEquals("R-Call+2", DutyBadgeLogic.labelWithExtra(DutyBadgeLogic.ROLL_CALL, 2))
    }

    // ── 6. v1.0.4 자리 선택 (여러 full 후보 · 직책별 라벨 · 겹침 방지 순서 유지) ──

    @Test
    fun chooseFrom_prefersLabelWithExtraWhenItFitsDateRow() {
        // 사용자 폰 한 자리 날짜 칸: 날짜 줄 남은 폭 32.9dp → `Duty+1`(30.5dp)이 들어감
        val variants = listOf(DutyBadgeLogic.Variant("Duty+1", 30.5f), DutyBadgeLogic.Variant("Duty", 21.3f))
        val p = DutyBadgeLogic.chooseFrom(32.9f, 43.3f, variants, "D", 9.2f, 5f)
        assertEquals(DutyBadgeLogic.Placement("Duty+1", DutyBadgeLogic.ROW_DATE), p)
    }

    @Test
    fun chooseFrom_dropsExtraSuffixWhenItDoesNotFitDateRow() {
        // 두 자리 날짜 칸: 날짜 줄 24.5dp → `Duty+1`(30.5dp)은 안 들어가고 `Duty`(21.3dp)만 들어감
        val variants = listOf(DutyBadgeLogic.Variant("Duty+1", 30.5f), DutyBadgeLogic.Variant("Duty", 21.3f))
        val p = DutyBadgeLogic.chooseFrom(24.5f, 43.3f, variants, "D", 9.2f, 5f)
        assertEquals(DutyBadgeLogic.Placement("Duty", DutyBadgeLogic.ROW_DATE), p)
    }

    @Test
    fun chooseFrom_rCallOnSingleDigitDate_showsFullRCall() {
        // 1/4 처럼 한 자리 날짜 칸(날짜 줄 32.9dp)에는 `R-Call`(26.6dp) 전체가 날짜 줄에 들어갑니다.
        val variants = listOf(DutyBadgeLogic.Variant("R-Call", 26.6f))
        val p = DutyBadgeLogic.chooseFrom(32.9f, 43.3f, variants, "R", 9.2f, 5f)
        assertEquals(DutyBadgeLogic.Placement("R-Call", DutyBadgeLogic.ROW_DATE), p)
    }

    @Test
    fun chooseFrom_fittedRCallWinsOverCompactChipOnTwoDigitDate() {
        // 두 자리 날짜 칸(날짜 줄 24.5dp): 8sp `R-Call`(26.6dp)은 안 들어가지만
        // 글자를 조금 줄인 `R-Call`(24.0dp)이면 들어가므로 소형 칩 `R`(9.2dp)보다 전체 라벨을 먼저 고릅니다.
        val variants = listOf(
            DutyBadgeLogic.Variant("R-Call", 26.6f),
            DutyBadgeLogic.Variant("R-Call", 24.0f)
        )
        val p = DutyBadgeLogic.chooseFrom(24.5f, 43.3f, variants, "R", 9.2f, 5f)
        assertEquals(DutyBadgeLogic.Placement("R-Call", DutyBadgeLogic.ROW_DATE), p)
    }

    @Test
    fun chooseFrom_compactChipOnDateRowWhenNoFullVariantFits() {
        // 줄인 전체 라벨도 없고 날짜 줄 20dp에 `R-Call`(26.6dp)은 안 들어가지만 소형 칩 `R`(9.2dp)은 들어감
        val variants = listOf(DutyBadgeLogic.Variant("R-Call", 26.6f))
        val p = DutyBadgeLogic.chooseFrom(20f, 43.3f, variants, "R", 9.2f, 5f)
        assertEquals(DutyBadgeLogic.Placement("R", DutyBadgeLogic.ROW_DATE), p)
    }

    @Test
    fun chooseFrom_dateRowFull_movesFullBadgeToSecondRow() {
        // 오늘 칸처럼 날짜 줄이 꽉 찬 경우: 소형 칩도 날짜 줄엔 안 들어가고 → 아래 줄에 전체 라벨
        val variants = listOf(DutyBadgeLogic.Variant("R-Call", 26.6f))
        val p = DutyBadgeLogic.chooseFrom(3f, 43.3f, variants, "R", 9.2f, 5f)
        assertEquals(DutyBadgeLogic.Placement("R-Call", DutyBadgeLogic.ROW_SECOND), p)
    }

    @Test
    fun chooseFrom_secondRowCompactChipWhenHolidayTakesSpace() {
        // 날짜 줄 3dp · 아래 줄 20dp(공휴일 이름이 넓음) → 아래 줄 소형 칩 `R`
        val variants = listOf(DutyBadgeLogic.Variant("R-Call", 26.6f))
        val p = DutyBadgeLogic.chooseFrom(3f, 20f, variants, "R", 9.2f, 5f)
        assertEquals(DutyBadgeLogic.Placement("R", DutyBadgeLogic.ROW_SECOND), p)
    }

    @Test
    fun chooseFrom_dotFallbackKeepsSameOrder() {
        val variants = listOf(DutyBadgeLogic.Variant("R-Call", 26.6f))
        // 날짜 줄 3dp · 아래 줄 4dp → 글자(소형 칩 9.2dp)도 점(5dp)도 안 들어감 → 생략
        assertNull(DutyBadgeLogic.chooseFrom(3f, 4f, variants, "R", 9.2f, 5f))
        // 날짜 줄 3dp · 아래 줄 6dp → 소형 칩(9.2dp)은 안 들어가고 점(5dp)만 아래 줄에
        val p = DutyBadgeLogic.chooseFrom(3f, 6f, variants, "R", 9.2f, 5f)
        assertNotNull(p)
        assertTrue(p!!.dotOnly)
        assertEquals(DutyBadgeLogic.ROW_SECOND, p.row)
        assertEquals("", p.label)
        // 날짜 줄 6dp · 아래 줄 0dp → 점은 날짜 줄에
        val d = DutyBadgeLogic.chooseFrom(6f, 0f, variants, "R", 9.2f, 5f)
        assertNotNull(d)
        assertTrue(d!!.dotOnly)
        assertEquals(DutyBadgeLogic.ROW_DATE, d.row)
    }

    @Test
    fun choose_explicitLabels_workWithRoleBadges() {
        val p = DutyBadgeLogic.choose(80f, 120f, full, compact, dot, fullLabel = "R-Call", compactLabel = "R")
        assertEquals(DutyBadgeLogic.Placement("R-Call", DutyBadgeLogic.ROW_DATE), p)
        val c = DutyBadgeLogic.choose(24.5f, 43.3f, 26.6f, 9.2f, 5f, fullLabel = "R-Call", compactLabel = "R")
        assertEquals(DutyBadgeLogic.Placement("R", DutyBadgeLogic.ROW_DATE), c)
        val br = DutyBadgeLogic.choose(80f, 120f, 15f, 9.2f, dot, fullLabel = DutyBadgeLogic.BACKROOM.label, compactLabel = DutyBadgeLogic.BACKROOM.compact)
        assertEquals(DutyBadgeLogic.Placement("BR", DutyBadgeLogic.ROW_DATE), br)
    }
}

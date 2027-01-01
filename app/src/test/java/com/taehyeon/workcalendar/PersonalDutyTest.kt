package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * v1.0.2 JVM 단위 테스트 — 데일리태스크 엑셀 하단 직책 표 파싱 · 이름 매칭 · 얼리 제외 · 저장/병합 호환.
 *
 * 실제 근무표와 **같은 구조**(병합 셀 · 섹션 열 범위 · 세로 배치 라벨 · 오른쪽 참고 표)를
 * **익명 샘플 데이터**로 재현합니다(실명 · 실제 일정 없음).
 */
class PersonalDutyTest {

    // ── 익명 샘플 .xlsx 만들기 ──

    private data class CellSpec(val row: Int, val col: Int, val text: String, val numeric: Double? = null)
    private data class MergeSpec(val r1: Int, val c1: Int, val r2: Int, val c2: Int)

    private class Buf {
        val shared = ArrayList<String>()
        private val idx = HashMap<String, Int>()
        fun s(t: String): Int = idx.getOrPut(t) { shared.add(t); shared.size - 1 }
    }

    private fun colName(c: Int): String {
        var n = c
        val sb = StringBuilder()
        while (n > 0) {
            sb.insert(0, ('A' + ((n - 1) % 26)))
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun ref(r: Int, c: Int): String = "${colName(c)}$r"

    private fun buildWorkbook(sheetName: String, cells: List<CellSpec>, merges: List<MergeSpec>): ByteArray {
        val buf = Buf()
        val byRow = cells.groupBy { it.row }.toSortedMap()
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
        for ((r, list) in byRow) {
            sb.append("<row r=\"$r\">")
            for (c in list.sortedBy { it.col }) {
                val refName = ref(c.row, c.col)
                if (c.numeric != null) {
                    sb.append("<c r=\"$refName\"><v>${c.numeric}</v></c>")
                } else {
                    sb.append("<c r=\"$refName\" t=\"s\"><v>${buf.s(c.text)}</v></c>")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData>")
        if (merges.isNotEmpty()) {
            sb.append("<mergeCells count=\"${merges.size}\">")
            for (m in merges) sb.append("<mergeCell ref=\"${ref(m.r1, m.c1)}:${ref(m.r2, m.c2)}\"/>")
            sb.append("</mergeCells>")
        }
        sb.append("</worksheet>")
        val sheetXml = sb.toString()

        val wb = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>" +
            "<sheet name=\"Master Form1\" sheetId=\"1\" r:id=\"rId1\"/>" +
            "<sheet name=\"$sheetName\" sheetId=\"2\" r:id=\"rId2\"/>" +
            "</sheets></workbook>"
        val rels = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
            "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet2.xml\"/>" +
            "</Relationships>"
        val ss = StringBuilder()
        ss.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?><sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" count=\"${buf.shared.size}\" uniqueCount=\"${buf.shared.size}\">")
        for (t in buf.shared) {
            val esc = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            ss.append("<si><t>$esc</t></si>")
        }
        ss.append("</sst>")
        val master = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData/></worksheet>"

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put("xl/workbook.xml", wb)
            put("xl/_rels/workbook.xml.rels", rels)
            put("xl/sharedStrings.xml", ss.toString())
            put("xl/worksheets/sheet1.xml", master)
            put("xl/worksheets/sheet2.xml", sheetXml)
        }
        return out.toByteArray()
    }

    /**
     * 27-01-09 한 장짜리 익명 워크북.
     *  - 시간대별 업무 표: 얼리하나(E) · 가나(M1, 업무가 리치라 분류는 얼리팀) · 김철수(M2) · 홍길동(길동)(L, 내 행)
     *    · 강다솜(L) · 새벽마바(근무 구분 없음, 05:00 출근) · SO 자리표시자
     *  - 하단 직책 표(45행 섹션 제목, 54행 NOTIFICATION): 병합 셀 · 세로 배치 라벨 · 소제목(Backroom, SAFETY CHECK)
     *    · `#VALUE!` · `E` · 빈 담당자 · 오른쪽 참고 표(AL · AQ열)까지 실제 구조 그대로
     */
    private fun sampleDutyWorkbook(): ByteArray {
        val cells = ArrayList<CellSpec>()
        val merges = ArrayList<MergeSpec>()

        // 공통 헤더(3행): Shift(A) · Name(B) · 시간(C) · 30분 슬롯 숫자 헤더(D=05:00 부터 두 칸마다 1시간)
        cells.add(CellSpec(2, 1, "Scheduled"))
        cells.add(CellSpec(3, 1, "Shift"))
        cells.add(CellSpec(3, 2, "Name"))
        var c = 4
        var hour = 5
        while (c <= 36) {
            cells.add(CellSpec(3, c, "", hour / 24.0))
            c += 2
            hour += 1
        }

        fun person(row: Int, shift: String, name: String, time: String, tasks: Map<Int, String>) {
            cells.add(CellSpec(row, 1, shift))
            cells.add(CellSpec(row, 2, name))
            cells.add(CellSpec(row, 3, time))
            for ((col, label) in tasks) cells.add(CellSpec(row, col, label))
        }
        // 슬롯 열: 4 + k = 05:00 + 30분*k
        // 얼리하나(E): 05:00~14:00, 리치 10칸(05:00~10:00)
        person(4, "E", "얼리하나", "5:00-14:00", (4..13).associateWith { "리치" })
        // 가나(M1): 07:00~16:00, 리치 10칸 + 피킹 8칸 → 업무 분류는 얼리팀이지만 M1 근무자는 명단에 남아야 함
        person(5, "M1", "가나", "7:00-16:00", (8..17).associateWith { "리치" } + (18..25).associateWith { "피킹" })
        // 김철수(M2): 10:00~19:00, 피킹
        person(6, "M2", "김철수", "10:00-19:00", (14..31).associateWith { "피킹" })
        // 홍길동(길동)(L): 12:30~21:30 → 엘베 · 팔타 · 미팅 · 팔타 · 휴게 · 팔타 · DD
        person(
            7, "L", "홍길동(길동)", "12:30-21:30",
            mapOf(
                19 to "엘베", 20 to "엘베",
                21 to "팔타", 22 to "팔타", 23 to "팔타", 24 to "팔타",
                25 to "미팅", 26 to "팔타",
                29 to "팔타", 30 to "팔타", 31 to "팔타", 32 to "팔타",
                33 to "DD", 34 to "DD", 35 to "DD", 36 to "DD"
            )
        )
        // 강다솜(L): 12:30~21:30
        person(
            8, "L", "강다솜", "12:30-21:30",
            (19..21).associateWith { "엘베" } + (22..28).associateWith { "팔타" } + (29..36).associateWith { "피킹" }
        )
        // 새벽마바: 근무 구분이 비어 있지만 05:00 출근 + 리치 → 얼리로 제외
        person(9, "", "새벽마바", "5:00-14:00", (4..13).associateWith { "리치" })
        person(10, "", "SO", "", mapOf(19 to "피킹"))

        // ── 하단 직책 표 (45행 섹션 제목 ~ 53행, 54행 NOTIFICATION) ──
        fun put(r: Int, col: Int, text: String) {
            cells.add(CellSpec(r, col, text))
        }
        fun merge(r1: Int, c1: Int, r2: Int, c2: Int, text: String) {
            merges.add(MergeSpec(r1, c1, r2, c2))
            put(r1, c1, text)
        }
        // 45행: 섹션 제목
        merge(45, 1, 45, 5, "Inbound")
        merge(45, 6, 45, 15, "Transport Room")
        merge(45, 16, 45, 29, "Sales location Management")
        merge(45, 30, 45, 36, "Picking")

        // Inbound(A:C 라벨 · D:E 담당자)
        merge(46, 1, 46, 3, "Internal order Realese"); merge(46, 4, 46, 5, "#VALUE!")
        merge(47, 1, 47, 3, "CASY"); merge(47, 4, 47, 5, "E")
        merge(48, 1, 48, 3, "TT handover (오전) 13시 00분"); merge(48, 4, 48, 5, "철수")
        merge(49, 1, 49, 3, "TT handover (오후) 19시 30분"); merge(49, 4, 49, 5, "민수")
        merge(50, 1, 50, 3, "Backflow"); merge(50, 4, 50, 5, "E")
        merge(51, 1, 51, 3, "Unconfirmed check"); merge(51, 4, 51, 5, "#VALUE!")

        // Transport Room(F:O): 라벨 F:G, 시간/구분 H:I, 담당자 J:K
        merge(46, 6, 47, 7, "TPR Duty"); merge(46, 8, 46, 9, "07-13"); merge(46, 10, 46, 11, "가나")
        merge(47, 8, 47, 9, "13-19"); merge(47, 10, 47, 11, "길동")
        merge(48, 6, 49, 7, "Return"); merge(48, 8, 48, 9, "DD"); merge(48, 10, 48, 11, "영희/민수")
        merge(49, 8, 49, 9, "NDD"); merge(49, 10, 49, 11, "E")
        // 세로 배치(제목 아래 칸에 담당자): Roll-call notetaker
        merge(50, 12, 50, 15, "Roll-call notetaker")
        merge(51, 12, 51, 15, "길동")

        // Sales location Management(P:AC): 라벨 P:T · 담당자 U:V, 라벨 W:AA · 담당자 AB:AC
        merge(46, 16, 46, 20, "Stock & P-tag / Rack1-2"); merge(46, 21, 46, 22, "가나")
        merge(46, 23, 46, 27, "TSP Return BTS"); merge(46, 28, 46, 29, "철수")
        merge(47, 16, 47, 20, "17:00 Hybrid check & W29"); merge(47, 21, 47, 22, "길동")
        merge(47, 23, 47, 27, "Local Local Shortage+추가오더") // 담당자 빈 칸
        merge(48, 16, 48, 20, "SLM (Alerts & Prepare SL)"); merge(48, 21, 48, 22, "다솜")
        merge(48, 23, 48, 27, "Air Pick"); merge(48, 28, 48, 29, "민수")
        // 소제목(섹션 전체 너비) + Backroom Duty / Checking/Packing
        merge(49, 16, 49, 29, "Backroom")
        merge(50, 16, 51, 18, " Backroom Duty"); merge(50, 19, 50, 20, "09-14"); merge(50, 21, 50, 22, "가나/다솜")
        merge(51, 19, 51, 20, "14-20"); merge(51, 21, 51, 22, "가나(길동)")
        merge(50, 23, 52, 25, "Checking/Packing")
        merge(50, 26, 50, 27, "10:00-12:30"); merge(50, 28, 50, 29, "가나")
        merge(51, 26, 51, 27, "12-15"); merge(51, 28, 51, 29, "민수")
        merge(52, 26, 52, 27, "16:00-19:00"); merge(52, 28, 52, 29, "E")

        // Picking(AD:AJ=30..36): 라벨 AD:AH, 담당자 AI:AJ
        merge(48, 30, 48, 36, "SAFETY CHECK")
        merge(49, 30, 49, 34, "SSFA empty buffer + safety "); merge(49, 35, 49, 36, "E")
        merge(50, 30, 50, 34, "SSFA safety modify"); merge(50, 35, 50, 36, "길동")
        merge(51, 30, 51, 34, "FS safety modify"); merge(51, 35, 51, 36, "민수")
        merge(52, 30, 52, 34, "FS empty buffer + safety") // 담당자 빈 칸

        // 오른쪽 참고 표(섹션 열 범위 바깥): 돈터치 범례(AL=38) · 참고 표(AQ=43)
        put(48, 38, "***돈터치")
        put(49, 38, "E")
        put(50, 38, "M1")
        put(51, 38, "L")
        put(46, 43, "길동")
        put(47, 43, "비고")

        // 54행: NOTIFICATION(아래 메모에 사람 이름이 있어도 직책으로 읽지 않음)
        merge(54, 1, 54, 7, "NOTIFICATION")
        merge(54, 8, 54, 36, "12월 안전교육 / 길동 인수인계")

        return buildWorkbook("27-01-09", cells, merges)
    }

    private fun parse(myName: String = "홍길동(길동)"): XlsxTaskParser.WorkbookParse =
        XlsxTaskParser.parseWorkbook(ByteArrayInputStream(sampleDutyWorkbook()), myName)

    // ── 1. 하단 직책 표 파싱 ──

    @Test
    fun dutyBox_parsesAllSections_withMergedCells() {
        val out = parse("홍길동(길동)")
        assertEquals("홍길동(길동)", out.matchedName)
        val d = out.days["2027-01-09"]!!
        // 내 직책: Transport Room(TPR Duty 13-19 · Roll-call notetaker)
        //          Sales(17:00 Hybrid check & W29 · Backroom Duty 14-20) · Picking(SSFA safety modify)
        val summary = d.duties.map { "${it.role}|${it.time}|${it.section}|${it.group}" }
        assertEquals(
            listOf(
                "TPR Duty|13-19|Transport Room|",
                "Roll-call notetaker||Transport Room|",
                "17:00 Hybrid check & W29||Sales location Management|",
                "Backroom Duty|14-20|Sales location Management|Backroom",
                "SSFA safety modify||Picking|SAFETY CHECK"
            ),
            summary
        )
    }

    @Test
    fun dutyBox_slashCommaAndSuffixMatching() {
        // 김철수 ← '철수'(끝부분 매칭) · '철수' 단독
        val chulsoo = parse("김철수").days["2027-01-09"]!!
        val cs = chulsoo.duties.map { it.role to it.time }
        assertTrue(cs.contains("TT handover (오전) 13시 00분" to ""))
        assertTrue(cs.contains("TSP Return BTS" to ""))
        assertFalse(cs.any { it.first.contains("Backroom Duty") })

        // 민수 ← '영희/민수' · '민수' · '가나(길동)' 아님
        val minsu = parse("민수").days["2027-01-09"]!!
        val ms = minsu.duties.map { it.role to it.time }
        assertTrue(ms.contains("Return" to "DD"))
        assertTrue(ms.contains("TT handover (오후) 19시 30분" to ""))
        assertTrue(ms.contains("Air Pick" to ""))
        assertTrue(ms.contains("Checking/Packing" to "12-15"))
        assertTrue(ms.contains("FS safety modify" to ""))
        assertFalse(ms.contains("TPR Duty" to "13-19"))

        // 영희 ← '영희/민수' 슬래시 구분
        val younghee = parse("영희").days["2027-01-09"]!!
        assertEquals(listOf("Return" to "DD"), younghee.duties.map { it.role to it.time })

        // 강다솜 ← '다솜'(끝부분) · '가나/다솜'(슬래시) — Checking/Packing 16:00-19:00 은 E 라 안 붙음
        val bareun = parse("강다솜").days["2027-01-09"]!!
        val br = bareun.duties.map { it.role to it.time }
        assertTrue(br.contains("SLM (Alerts & Prepare SL)" to ""))
        assertTrue(br.contains("Backroom Duty" to "09-14"))
        assertFalse(br.contains("Checking/Packing" to "16:00-19:00"))
    }

    @Test
    fun dutyBox_ignoresNoise_notesBelowNotification_andRightSideTables() {
        // 홍길동(길동) 직책에는 #VALUE! · E · 빈 칸 · NOTIFICATION 메모 · 오른쪽 참고 표(AQ '길동')가 절대 섞이지 않음
        val facts = parse("홍길동(길동)").days["2027-01-09"]!!
        for (d in facts.duties) {
            assertFalse("오른쪽 표가 섞이면 안 됩니다: $d", d.role.contains("돈터치") || d.section.isBlank())
            assertFalse("NOTIFICATION 메모가 섞이면 안 됩니다: $d", d.role.contains("NOTIFICATION") || d.role.contains("12월"))
        }
        assertEquals(5, facts.duties.size)
        // E · #VALUE! · 1글자 토큰은 어떤 이름으로도 매칭되지 않음
        for (who in listOf("E", "TL", "#VALUE!", "SO", "없는사람")) {
            val d = parse(who).days["2027-01-09"]!!
            assertTrue("'$who' 는 아무 직책에도 매칭되면 안 됩니다: ${d.duties}", d.duties.isEmpty())
        }
        // 빈 담당자 칸(17:00 Hybrid 의 다른 날 · Local Local Shortage+추가오더 · FS empty buffer + safety)은 직책이 생기지 않음
        val allRolesWithEmpty = parse("가나").days["2027-01-09"]!!.duties.map { it.role }
        assertFalse(allRolesWithEmpty.contains("Local Local Shortage+추가오더"))
        assertFalse(allRolesWithEmpty.contains("FS empty buffer + safety"))
    }

    // ── 2. 이름 매칭 (DutyMatcher) ──

    @Test
    fun matcher_exactAliasSlashSuffix() {
        // 정확히 같은 이름 / 괄호 별칭
        assertTrue(DutyMatcher.matches("길동", "길동"))
        assertTrue(DutyMatcher.matches("홍길동(길동)", "길동"))
        assertTrue(DutyMatcher.matches("홍길동(길동)", "가나(길동)"))
        assertTrue(DutyMatcher.matches("하늘", "다솜(하늘)"))
        assertTrue(DutyMatcher.matches("다솜(하늘)", "다솜"))
        // 슬래시 · 쉼표 · > · & 로 여러 명이 적힌 칸
        assertTrue(DutyMatcher.matches("민수", "영희/민수"))
        assertTrue(DutyMatcher.matches("민수", "철수>민수"))
        assertTrue(DutyMatcher.matches("민수", "민수&영희"))
        assertTrue(DutyMatcher.matches("민수", "철수, 민수"))
        assertTrue(DutyMatcher.matches("하늘", "민수,영희(하늘)"))
        // 한글 이름 끝부분 매칭 (짧은 쪽 2글자 이상)
        assertTrue(DutyMatcher.matches("김철수", "철수"))
        assertTrue(DutyMatcher.matches("강다솜", "다솜"))
        assertTrue(DutyMatcher.matches("박민수", "민수"))
        assertTrue(DutyMatcher.matches("최영희", "영희"))
        assertTrue(DutyMatcher.matches("홍길동", "길동"))
        assertTrue(DutyMatcher.matches("다솜", "강다솜"))
    }

    @Test
    fun matcher_neverMatchesOneCharNoiseOrOthers() {
        // 1글자 토큰 · E · TL · 오류값 · 빈 값
        assertFalse(DutyMatcher.matches("홍길동", "E"))
        assertFalse(DutyMatcher.matches("홍길동", "TL"))
        assertFalse(DutyMatcher.matches("홍길동", "#VALUE!"))
        assertFalse(DutyMatcher.matches("홍길동", " "))
        assertFalse(DutyMatcher.matches("E", "E"))
        assertFalse(DutyMatcher.matches("가", "가나"))
        assertFalse(DutyMatcher.matches("나", "가나"))
        assertFalse(DutyMatcher.matches("", "가나"))
        assertFalse(DutyMatcher.matches("가나", ""))
        // 다른 사람
        assertFalse(DutyMatcher.matches("홍길동", "민수"))
        assertFalse(DutyMatcher.matches("김철수", "강다솜"))
        // 1글자 차이·중간 일치는 끝부분이 아니면 매칭하지 않음
        assertFalse(DutyMatcher.matches("철", "철수"))
        assertFalse(DutyMatcher.matches("길동", "홍길동님"))
    }

    @Test
    fun formatTime_andSummary() {
        assertEquals("07:00~13:00", DutyMatcher.formatTime("07-13"))
        assertEquals("13:00~19:00", DutyMatcher.formatTime("13-19"))
        assertEquals("10:00~12:30", DutyMatcher.formatTime("10:00-12:30"))
        assertEquals("16:00~19:00", DutyMatcher.formatTime("16:00-19:00"))
        assertEquals("DD", DutyMatcher.formatTime("DD"))
        assertEquals("NDD", DutyMatcher.formatTime("NDD"))
        assertEquals("", DutyMatcher.formatTime(""))
        val duties = listOf(
            PersonalDuty(role = "TPR Duty", time = "13-19", section = "Transport Room"),
            PersonalDuty(role = "Roll-call notetaker", time = "", section = "Transport Room")
        )
        assertEquals("TPR Duty 13:00~19:00 · Roll-call notetaker", DutyMatcher.summary(duties))
        assertEquals("", DutyMatcher.summary(emptyList()))
        assertEquals("TPR Duty 13:00~19:00", DutyMatcher.line(duties[0]))
    }

    // ── 3. 얼리(E) 제외 ──

    @Test
    fun candidateNames_excludeAllEarlyShiftWorkers() {
        val out = parse("")
        // E 근무(얼리하나)와 근무 구분이 비어 있지만 05:00 출근한 새벽마바는 빠짐
        assertEquals(listOf("새벽마바", "얼리하나"), out.earlyNames)
        // M1 가나는 업무가 리치라 분류가 얼리팀이어도 근무 구분이 M1 이라 남고, SO 자리표시자는 빠짐
        assertEquals(listOf("가나", "강다솜", "김철수", "홍길동(길동)"), out.candidateNames)
        for (early in out.earlyNames) {
            assertFalse("얼리 근무자가 명단에 남으면 안 됩니다: $early", out.candidateNames.contains(early))
        }
    }

    @Test
    fun candidateNames_earlyShiftExcludedEvenWhenRequestedNameMatchesSomeone() {
        // 이름을 찾은 경우에도 후보 명단에는 얼리 근무자가 없어야 합니다.
        val out = parse("홍길동")
        assertFalse(out.candidateNames.contains("얼리하나"))
        assertFalse(out.candidateNames.contains("새벽마바"))
        assertTrue(out.candidateNames.contains("홍길동(길동)"))
        assertEquals(listOf("새벽마바", "얼리하나"), out.earlyNames)
    }

    // ── 4. 저장 · 병합 호환 ──

    @Test
    fun dayInfo_defaultDutiesIsEmpty_forBackwardCompatibility() {
        val old = DayInfo(type = "TPR근무", time = "11:30~20:30")
        assertTrue(old.duties.isEmpty())
        assertEquals(old.copy(memo = "메모").duties, emptyList<PersonalDuty>())
    }

    @Test
    fun merge_carriesDuties_andClearsWhenIncomingHasNone() {
        val duty = PersonalDuty(role = "TPR Duty", time = "13-19", section = "Transport Room")
        // 예전 저장 데이터(직책 없음)에 엑셀 직책이 들어옴
        val existing = mapOf(
            "2027-01-09" to DayInfo(type = "TPR근무", time = "12:30~21:30", memo = "인수인계")
        )
        val incoming = mapOf(
            "2027-01-09" to DayInfo(
                type = "TPR근무", time = "12:30~21:30",
                tasks = listOf(TaskItem("19:00~21:00", "DD")),
                coworkers = listOf(Coworker("가나", "M1", "07:00~16:00", "1층", emptyList())),
                duties = listOf(duty)
            )
        )
        val merged = ExcelImportMerge.merge(existing, incoming).days["2027-01-09"]!!
        assertEquals(listOf(duty), merged.duties)
        assertEquals("인수인계", merged.memo)

        // 사용자가 직접 수정한 날(userEdited)도 구분·시간·메모는 보존하되 당일 직책은 엑셀 내용을 따름
        val edited = mapOf(
            "2027-01-09" to DayInfo(
                type = "특근", time = "10:00~19:00", userEdited = true, memo = "메모",
                duties = listOf(PersonalDuty(role = "옛 직책", section = "Picking"))
            )
        )
        val m2 = ExcelImportMerge.merge(edited, incoming).days["2027-01-09"]!!
        assertEquals("특근", m2.type)
        assertEquals("10:00~19:00", m2.time)
        assertEquals("메모", m2.memo)
        assertEquals(listOf(duty), m2.duties)

        // 새 엑셀에 내 직책이 없으면 옛 직책은 지움
        val noDuty = mapOf("2027-01-09" to DayInfo(type = "TPR근무", time = "12:30~21:30", duties = emptyList()))
        assertTrue(ExcelImportMerge.merge(edited, noDuty).days["2027-01-09"]!!.duties.isEmpty())

        // 이번 엑셀에 없는 날짜의 직책은 그대로 유지
        val kept = ExcelImportMerge.merge(
            mapOf("2027-01-05" to DayInfo(type = "OFF", duties = listOf(duty))),
            mapOf("2027-01-09" to DayInfo(type = "TPR근무", time = "12:30~21:30"))
        ).days["2027-01-05"]!!
        assertEquals(listOf(duty), kept.duties)
    }

    @Test
    fun nameRoster_sanitizeAndJsonRoundTrip() {
        val names = listOf("나", "가나", " 얼리하나 ", "가나", "SO", "E", "TL", "#VALUE!", "홍길동(길동)", "")
        val cleaned = NameRoster.sanitize(names, earlyNames = listOf("얼리하나"))
        assertEquals(listOf("가나", "홍길동(길동)"), cleaned)
        val json = NameRoster.encode(cleaned)
        assertEquals(cleaned, NameRoster.decode(json))
        assertEquals(emptyList<String>(), NameRoster.decode(null))
        assertEquals(emptyList<String>(), NameRoster.decode("not-json"))
        assertEquals(emptyList<String>(), NameRoster.decode(""))
        assertEquals(emptyList<String>(), NameRoster.sanitize(emptyList(), emptyList()))
    }

    // ── 5. 위젯 데이터 ──

    @Test
    fun widget_buildTodayTask_showsDutyLineOnlyWhenPresent() {
        val duties = listOf(
            PersonalDuty(role = "TPR Duty", time = "13-19", section = "Transport Room"),
            PersonalDuty(role = "Roll-call notetaker", time = "", section = "Transport Room")
        )
        val day = DayInfo(
            type = "TPR근무", time = "12:30~21:30",
            tasks = listOf(TaskItem("12:30~14:30", "엘베")),
            duties = duties
        )
        val data = WidgetData.buildTodayTask(java.time.LocalDate.of(2027, 1, 9), day, "13:30")
        assertEquals("TPR Duty 13:00~19:00 · Roll-call notetaker", data.dutyLine)
        assertTrue(data.hasTasks)

        val noDuty = WidgetData.buildTodayTask(
            java.time.LocalDate.of(2027, 1, 9),
            DayInfo(type = "TPR근무", time = "12:30~21:30"),
            "13:30"
        )
        assertNull(noDuty.dutyLine)
        assertNull(WidgetData.buildTodayTask(java.time.LocalDate.of(2027, 1, 9), null, "13:30").dutyLine)
    }
}

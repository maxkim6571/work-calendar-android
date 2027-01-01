package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * v1.3.4 JVM 단위 테스트 — 데일리태스크 엑셀(.xlsx) 파서 · 병합 회귀 검증.
 *
 * 실제 근무표와 **같은 구조**를 **익명 샘플 데이터**로 재현합니다(실명 · 실제 일정 없음).
 *  - 시트 이름 `YY-MM-DD`(27-01-04 …) + `Master Form1`/`master form` 스킵 + 비연속 r:id 매핑
 *  - Row 3 `Shift`/`Name` + 숫자 시각 헤더(D3=05:00, 두 칸마다 1시간 → 열 하나가 30분 슬롯)
 *  - 업무 라벨 `엘베·팔타·미팅·DD`(30분 슬롯) → TPR근무 판정 · 시간대별 업무 · 빈 칸 `휴게`
 *  - 내 이름 매칭 4단계(정확 · 괄호 닉네임 무시 · 괄호 안 닉네임 · 포함)와 빈 이름의 `나` 행
 *  - ExcelImportMerge 보존 규칙(기존 근무 → TPR근무 + original · OFF 유지 · userEdited/특근/연차 보호 · 메모 보존)
 */
class ExcelImportTest {

    // ── 익명 샘플 .xlsx 만들기 ──

    private class DateSheet(val name: String, val people: List<Person>) {
        data class Person(val shift: String, val name: String, val time: String, val tasks: Map<Int, String>)
    }

    private class Buf {
        val shared = ArrayList<String>()
        private val idx = HashMap<String, Int>()
        fun s(t: String): Int = idx.getOrPut(t) { shared.add(t); shared.size - 1 }
        fun sc(ref: String, t: String) = "<c r=\"$ref\" t=\"s\"><v>${s(t)}</v></c>"
        fun nc(ref: String, v: Double) = "<c r=\"$ref\"><v>$v</v></c>"
    }

    /** 1=A, 26=Z, 27=AA … */
    private fun colName(c: Int): String {
        var n = c
        val sb = StringBuilder()
        while (n > 0) {
            sb.insert(0, ('A' + ((n - 1) % 26)))
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun dateSheetXml(buf: Buf, sheet: DateSheet): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
        sb.append("<row r=\"2\">").append(buf.sc("A2", "Scheduled")).append("</row>")
        sb.append("<row r=\"3\">")
        sb.append(buf.sc("A3", "Shift")).append(buf.sc("B3", "Name")).append("<c r=\"C3\"/>")
        var c = 4
        var hour = 5
        while (c <= 36) {
            sb.append(buf.nc("${colName(c)}3", hour / 24.0))
            sb.append("<c r=\"${colName(c + 1)}3\"/>")
            c += 2
            hour += 1
        }
        sb.append("</row>")
        var r = 4
        for (p in sheet.people) {
            sb.append("<row r=\"$r\">")
            sb.append(buf.sc("A$r", p.shift)).append(buf.sc("B$r", p.name)).append(buf.sc("C$r", p.time))
            for ((col, label) in p.tasks.toSortedMap()) {
                sb.append(buf.sc("${colName(col)}$r", label))
            }
            sb.append("</row>")
            r++
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    /**
     * 실제 파일처럼 r:id 가 비연속(①Master Form1=rId1, 날짜 시트=rId2.., 숨은 master form=마지막)이고
     * `xl/worksheets/_rels` 같은 다른 XML 도 섞여 있는 워크북을 메모리에서 만듭니다.
     */
    private fun buildWorkbook(sheets: List<DateSheet>): ByteArray {
        val buf = Buf()
        val dateXml = LinkedHashMap<String, String>()
        for (sh in sheets) dateXml[sh.name] = dateSheetXml(buf, sh)
        val master1 = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
            "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>" +
            "<row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t>master</t></is></c></row></sheetData></worksheet>"

        val rels = StringBuilder()
        rels.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        rels.append("<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>")
        rels.append("<Relationship Id=\"rId12\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings\" Target=\"sharedStrings.xml\"/>")

        val wb = StringBuilder()
        wb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>")
        wb.append("<sheet name=\"Master Form1\" sheetId=\"49\" r:id=\"rId1\"/>")
        val sheetFiles = LinkedHashMap<String, String>()
        var rid = 2
        for (sh in sheets) {
            val id = "rId$rid"
            val file = "worksheets/sheet${rid + 5}.xml"
            sheetFiles["xl/$file"] = dateXml[sh.name]!!
            rels.append("<Relationship Id=\"$id\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"$file\"/>")
            wb.append("<sheet name=\"${sh.name}\" sheetId=\"$rid\" r:id=\"$id\"/>")
            rid++
        }
        val hiddenId = "rId$rid"
        val hiddenFile = "worksheets/sheet${rid + 5}.xml"
        sheetFiles["xl/$hiddenFile"] = master1
        rels.append("<Relationship Id=\"$hiddenId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"$hiddenFile\"/>")
        wb.append("<sheet name=\"master form\" sheetId=\"1\" state=\"hidden\" r:id=\"$hiddenId\"/>")
        wb.append("</sheets></workbook>")
        rels.append("</Relationships>")

        val ss = StringBuilder()
        ss.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?><sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" count=\"${buf.shared.size}\" uniqueCount=\"${buf.shared.size}\">")
        for (t in buf.shared) {
            if (t == "Scheduled") {
                // 실제 파일처럼 발음 표기(rPh)가 섞인 공유 문자열 — 본문 t 만 읽어야 함
                ss.append("<si><t>$t</t><rPh sb=\"0\" eb=\"1\"><t>발음</t></rPh></si>")
            } else {
                ss.append("<si><t>$t</t></si>")
            }
        }
        ss.append("</sst>")

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put("xl/workbook.xml", wb.toString())
            put("xl/_rels/workbook.xml.rels", rels.toString())
            put("xl/sharedStrings.xml", ss.toString())
            put("xl/worksheets/sheet1.xml", master1)
            put("xl/worksheets/_rels/sheet1.xml.rels", "<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"/>")
            for ((path, xml) in sheetFiles) put(path, xml)
        }
        return out.toByteArray()
    }

    /**
     * 열 번호 ↔ 시각: 4(D)=05:00, 17(Q)=11:30, 25(Y)=15:30, 33(AG)=19:30, 36(AJ)=21:00 (30분 슬롯)
     * 27-01-04: 엘베 11:30~13:30 → 팔타 13:30~15:30 → 미팅 15:30~16:00 → 팔타 16:00~16:30
     *           → 빈 칸 2개(16:30~17:30, 휴게로 채움) → 팔타 17:30~19:30 → DD 19:30~20:30
     */
    private fun sampleSheets(targetName: String = "홍길동(테스트)"): List<DateSheet> {
        val me = DateSheet.Person(
            "L", targetName, "11:30-20:30",
            mapOf(
                17 to "엘베", 18 to "엘베", 19 to "엘베", 20 to "엘베",
                21 to "팔타", 22 to "팔타", 23 to "팔타", 24 to "팔타",
                25 to "미팅",
                26 to "팔타",
                29 to "팔타", 30 to "팔타", 31 to "팔타", 32 to "팔타",
                33 to "DD", 34 to "DD"
            )
        )
        val mateL = DateSheet.Person(
            "L", "동료가나", "11:30-20:30",
            mapOf(17 to "엘베", 18 to "엘베", 25 to "미팅", 33 to "DD", 34 to "DD")
        )
        val mateE = DateSheet.Person(
            "E", "동료다라", "05:00-14:00",
            mapOf(4 to "리치", 5 to "리치", 6 to "리치")
        )
        val placeholder = DateSheet.Person("", "SO", "", mapOf(17 to "피킹"))
        val day9 = DateSheet.Person(
            "L", targetName, "12:30-21:30",
            mapOf(
                19 to "엘베", 20 to "엘베", 21 to "엘베", 22 to "엘베",
                23 to "팔타", 24 to "팔타",
                25 to "미팅",
                26 to "팔타",
                29 to "팔타", 30 to "팔타", 31 to "팔타", 32 to "팔타",
                33 to "DD", 34 to "DD", 35 to "DD", 36 to "DD"
            )
        )
        return listOf(
            DateSheet("27-01-04", listOf(mateE, mateL, me, placeholder)),
            DateSheet("27-01-03", listOf(mateL, mateE, placeholder)), // 내 행이 없는 날
            DateSheet("27-01-09", listOf(mateL, day9))
        )
    }

    // ── 1. 파서: 내 행 찾기 · TPR근무 판정 · 시간대별 업무 ──

    @Test
    fun parseWorkbook_readsTprShiftWithTasks_forNewLayout() {
        val out = XlsxTaskParser.parseWorkbook(ByteArrayInputStream(buildWorkbook(sampleSheets())), "홍길동")
        assertEquals("홍길동(테스트)", out.matchedName)
        assertEquals("홍길동", out.requestedName)
        // 날짜 시트(YY-MM-DD → 20YY-MM-DD)만, Master Form1 / master form 은 제외
        assertEquals(listOf("2027-01-04", "2027-01-03", "2027-01-09"), out.days.keys.toList())

        val d4 = out.days["2027-01-04"]!!
        assertEquals("TPR근무", d4.type)
        assertEquals("11:30~20:30", d4.time)
        assertEquals(
            listOf(
                "11:30~13:30 엘베",
                "13:30~15:30 팔타",
                "15:30~16:00 미팅",
                "16:00~16:30 팔타",
                "16:30~17:30 휴게",
                "17:30~19:30 팔타",
                "19:30~20:30 DD"
            ),
            d4.tasks.map { "${it.time} ${it.name}" }
        )
        // 내 행도 같이 근무 목록에 들어가고(화면에서 (나)로 표시), SO 자리표시자 행은 빠짐
        assertEquals(listOf("동료다라", "동료가나", "홍길동(테스트)"), d4.coworkers.map { it.name })
        assertEquals(d4.tasks, d4.coworkers.first { it.name == "홍길동(테스트)" }.tasks)

        // 27-01-09: 12:30~21:30 → TPR근무
        val d9 = out.days["2027-01-09"]!!
        assertEquals("TPR근무", d9.type)
        assertEquals("12:30~21:30", d9.time)
        assertEquals("12:30~14:30 엘베", "${d9.tasks.first().time} ${d9.tasks.first().name}")
        assertEquals("DD", d9.tasks.last().name)

        // 27-01-03: 내 행이 없는 날 → 구분·시간·업무 빈 값 (병합 시 기존 OFF 를 건드리지 않음)
        val d3 = out.days["2027-01-03"]!!
        assertEquals("", d3.type)
        assertEquals("", d3.time)
        assertTrue(d3.tasks.isEmpty())
        assertTrue(d3.coworkers.isNotEmpty())
    }

    @Test
    fun parseWorkbook_candidateNames_areDistinctSortedAndSkipPlaceholder() {
        // v1.0.2: 이름 선택 후보에서 얼리(E) 근무자(동료다라)는 빠집니다.
        val out = XlsxTaskParser.parseWorkbook(ByteArrayInputStream(buildWorkbook(sampleSheets())), "")
        assertEquals(listOf("동료가나", "홍길동(테스트)"), out.candidateNames)
        assertEquals(listOf("동료다라"), out.earlyNames)
    }

    @Test
    fun parseWorkbook_blankMyName_findsNoRow_soNothingIsApplied() {
        // v1.3.4 이전 '반영이 안 되네' 재현: 설정의 내 이름이 비면 내 행을 못 찾아 모든 날이 빈 구분·업무
        val out = XlsxTaskParser.parseWorkbook(ByteArrayInputStream(buildWorkbook(sampleSheets())), "")
        assertNull(out.matchedName)
        assertEquals("", out.requestedName)
        for (d in out.days.values) {
            assertEquals("", d.type)
            assertTrue(d.tasks.isEmpty())
        }
        // 그대로 병합하면 기존 '근무'가 유지되고 업무 점도 안 생긴다 (반영 안 됨 증상)
        val existing = mapOf("2027-01-04" to DayInfo(type = "근무", time = "11:30~20:30"))
        val merged = ExcelImportMerge.merge(existing, out.days)
        val d4 = merged.days["2027-01-04"]!!
        assertEquals("근무", d4.type)
        assertTrue(d4.tasks.isEmpty())
        assertEquals(0, merged.updatedShifts)
    }

    @Test
    fun parseWorkbook_nameMatching_tiers() {
        val bytes = buildWorkbook(sampleSheets())
        fun matched(key: String) = XlsxTaskParser.parseWorkbook(ByteArrayInputStream(bytes), key).matchedName
        // 정확히 같은 이름
        assertEquals("홍길동(테스트)", matched("홍길동(테스트)"))
        // 공백·대소문자 무시
        assertEquals("홍길동(테스트)", matched(" 홍길동 ( 테스트 ) "))
        // 괄호 닉네임을 뺀 이름 (설정 '홍길동' ↔ 엑셀 '홍길동(테스트)')
        assertEquals("홍길동(테스트)", matched("홍길동"))
        // 괄호 안 닉네임
        assertEquals("홍길동(테스트)", matched("테스트"))
        // 이름 포함
        assertEquals("홍길동(테스트)", matched("길동"))
        // 명단에 없는 이름 → 못 찾음 (명단 후보는 그대로 돌려줌)
        val none = XlsxTaskParser.parseWorkbook(ByteArrayInputStream(bytes), "없는사람")
        assertNull(none.matchedName)
        assertEquals(listOf("동료가나", "홍길동(테스트)"), none.candidateNames)
    }

    @Test
    fun parseWorkbook_blankMyName_fallsBackToRowNamedNa() {
        val sheets = listOf(
            DateSheet(
                "27-01-05",
                listOf(
                    DateSheet.Person("L", "동료가나", "11:30-20:30", mapOf(17 to "엘베")),
                    DateSheet.Person(
                        "L", "나", "11:30-20:30",
                        mapOf(17 to "엘베", 18 to "엘베", 19 to "팔타", 20 to "팔타")
                    )
                )
            )
        )
        val out = XlsxTaskParser.parseWorkbook(ByteArrayInputStream(buildWorkbook(sheets)), "")
        assertEquals("나", out.matchedName)
        val d = out.days["2027-01-05"]!!
        assertEquals("TPR근무", d.type) // 엘베 60분 + 팔타 60분 vs 기타 0분
        assertEquals("11:30~20:30", d.time)
        assertEquals("11:30~12:30 엘베", "${d.tasks[0].time} ${d.tasks[0].name}")
        assertEquals("12:30~13:30 팔타", "${d.tasks[1].time} ${d.tasks[1].name}")
        assertEquals("휴게", d.tasks.last().name) // 근무 시간 안 빈 칸은 휴게로 채움
    }

    @Test
    fun parse_legacyApi_returnsDaysOnly() {
        val days = XlsxTaskParser.parse(ByteArrayInputStream(buildWorkbook(sampleSheets())), "홍길동")
        assertEquals(3, days.size)
        assertEquals("TPR근무", days["2027-01-04"]!!.type)
        assertNotNull(days["2027-01-09"])
    }

    // ── 2. 병합 규칙 (ExcelImportMerge) ──

    @Test
    fun merge_existingPlainWork_becomesTprShift_andRecordsOriginalBaseline() {
        val existing = mapOf(
            "2027-01-04" to DayInfo(type = "근무", time = "11:30~20:30"),
            "2027-01-03" to DayInfo(type = "OFF", time = "하루종일"),
            "2026-12-31" to DayInfo(type = "TPR근무", time = "11:30~20:30")
        )
        val incoming = mapOf(
            "2027-01-04" to DayInfo(
                type = "TPR근무",
                time = "11:30~20:30",
                tasks = listOf(TaskItem("11:30~13:30", "엘베"), TaskItem("13:30~15:30", "팔타")),
                coworkers = listOf(Coworker("동료가나", "L", "11:30~20:30", "TPR", listOf(TaskItem("11:30~13:30", "엘베"))))
            ),
            "2027-01-03" to DayInfo(
                type = "",
                time = "",
                tasks = emptyList(),
                coworkers = listOf(Coworker("동료다라", "E", "05:00~14:00", "얼리팀", listOf(TaskItem("05:00~06:00", "리치"))))
            )
        )
        val res = ExcelImportMerge.merge(existing, incoming)

        // 1) 기존 '근무' → 'TPR근무'로 바뀌고 업무·동료 저장, original 은 바뀌기 전 '근무'
        val d4 = res.days["2027-01-04"]!!
        assertEquals("TPR근무", d4.type)
        assertEquals("11:30~20:30", d4.time)
        assertEquals(2, d4.tasks.size)
        assertEquals("근무", d4.original?.type)
        assertEquals("11:30~20:30", d4.original?.time)
        assertEquals(1, d4.coworkers.size)
        assertEquals(1, res.updatedShifts)

        // 2) 엑셀에 내 행이 없는 날(1/3)은 기존 OFF·시간 그대로, 동료만 갱신
        val d3 = res.days["2027-01-03"]!!
        assertEquals("OFF", d3.type)
        assertEquals("하루종일", d3.time)
        assertEquals(1, d3.coworkers.size)

        // 3) 파일에 없는 날짜(12/31)는 그대로 · 원본 맵은 변하지 않음
        assertEquals(existing["2026-12-31"], res.days["2026-12-31"])
        assertEquals("근무", existing["2027-01-04"]!!.type)
        assertEquals(2, res.taskCount)
        assertEquals(2, res.coworkerCount)
    }

    @Test
    fun merge_protectsUserEditedAndProtectedKinds_butUpdatesTasks() {
        val existing = mapOf(
            "2027-01-05" to DayInfo(type = "근무", time = "12:00~21:00", userEdited = true, memo = "인수인계 메모"),
            "2027-01-06" to DayInfo(type = "특근", time = "10:00~19:00"),
            "2027-01-07" to DayInfo(type = "연차", time = "하루종일", leaveHours = 8.0)
        )
        val incoming = listOf("2027-01-05", "2027-01-06", "2027-01-07").associateWith {
            DayInfo(
                type = "TPR근무",
                time = "11:30~20:30",
                tasks = listOf(TaskItem("11:30~13:30", "팔타")),
                coworkers = listOf(Coworker("동료가나", "L", "11:30~20:30", "TPR", emptyList()))
            )
        }
        val res = ExcelImportMerge.merge(existing, incoming)

        val d5 = res.days["2027-01-05"]!!
        assertEquals("근무", d5.type) // userEdited → 구분·시간 보존
        assertEquals("12:00~21:00", d5.time)
        assertTrue(d5.userEdited)
        assertEquals("인수인계 메모", d5.memo)
        assertEquals(1, d5.tasks.size) // 업무는 엑셀 값으로 갱신

        assertEquals("특근", res.days["2027-01-06"]!!.type)
        assertEquals(1, res.days["2027-01-06"]!!.tasks.size)

        val d7 = res.days["2027-01-07"]!!
        assertEquals("연차", d7.type)
        assertEquals(8.0, d7.leaveHours)
        assertEquals(1, d7.tasks.size)

        assertEquals(3, res.preservedProtected)
        assertEquals(0, res.updatedShifts)
    }

    @Test
    fun merge_newOrExistingDay_keepsMemoAndExistingOriginal() {
        val existing = mapOf(
            "2027-01-09" to DayInfo(
                type = "근무", time = "12:30~21:30", memo = "메모",
                original = DayRef("근무", "11:30~20:30")
            )
        )
        val incoming = mapOf(
            "2027-01-09" to DayInfo(
                type = "TPR근무", time = "12:30~21:30",
                tasks = listOf(TaskItem("19:00~21:00", "DD")), coworkers = emptyList()
            )
        )
        val res = ExcelImportMerge.merge(existing, incoming)
        val d = res.days["2027-01-09"]!!
        assertEquals("TPR근무", d.type)
        // 이미 original 이 있으면 그대로 유지(처음 기록된 원래 스케줄)
        assertEquals("근무", d.original?.type)
        assertEquals("11:30~20:30", d.original?.time)
        assertEquals("메모", d.memo)
        assertEquals(1, res.updatedShifts)

        // 저장에 없던 날이면 original 은 엑셀 값으로 시작
        val fresh = ExcelImportMerge.merge(emptyMap(), incoming).days["2027-01-09"]!!
        assertEquals("TPR근무", fresh.type)
        assertEquals("TPR근무", fresh.original?.type)
        assertEquals("12:30~21:30", fresh.original?.time)
    }
}

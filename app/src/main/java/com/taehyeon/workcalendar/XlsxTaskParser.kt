package com.taehyeon.workcalendar

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/**
 * 순수 Kotlin 경량 `.xlsx`(데일리태스크) 파서.
 *
 * 외부 라이브러리(Apache POI 등) 없이 Android 기본 내장 `java.util.zip.ZipInputStream`과
 * `org.xmlpull.v1.XmlPullParser`만으로 `.xlsx` 내부를 읽습니다.
 *
 *  - `xl/workbook.xml` + `xl/_rels/workbook.xml.rels` → 날짜 시트(`YY-MM-DD`) 이름과 시트 파일 경로
 *  - `xl/sharedStrings.xml` → 공유 문자열 표
 *  - `xl/worksheets/sheetN.xml` → 각 행(Shift / Name / 업무시간 / 30분 슬롯) 읽기
 *
 * 파싱 규칙(실제 근무표 워크북 구조 기준):
 *  - 앞쪽 구형 시트(26-12-01 ~ 26-12-12): Shift=4열, Name=5열, 슬롯 6열~, 업무시간은 A/B열 이름·시간 표에서 조회
 *  - 뒤쪽 신형 시트(26-12-13 ~):       Shift=1열, Name=2열, 업무시간=3열, 슬롯 4열~
 *  - 슬롯은 05:00부터 30분 간격 34칸(05:00~21:30)만 읽고, 오른쪽 메모/범례 열은 무시합니다.
 *  - 시트명 `YY-MM-DD` → `20YY-MM-DD`.
 *  - `targetName`(설정의 '내 이름')과 이름이 일치하는 행의 30분 슬롯을 연속 구간으로 병합하고,
 *    근무 시간 안 빈 칸은 `휴게`로 채웁니다. (targetName이 비어 있으면 이름이 '나'인 행을 찾습니다.)
 *    v1.3.4: 이름은 공백·대소문자·괄호 닉네임을 무시하고 단계적으로 맞춥니다.
 *    (정확히 같음 → 괄호 앞 이름 같음 `김철수` ↔ `김철수(닉)` → 괄호 안 닉네임 같음 → 이름 포함)
 *    그래도 내 행을 못 찾으면 [parseWorkbook]의 `matchedName`이 null로 돌아오고,
 *    화면에서 엑셀 명단(`candidateNames`) 중 본인 이름을 골라 설정에 저장할 수 있습니다.
 *  - 업무 구분(TPR근무/1층근무)은 내 업무 시간 중 TPR 바닥업무(팔타·엘베·롤테·DD·상하차·리턴·TPR)가
 *    더 많으면 TPR근무, 아니면(동률 포함) 1층근무.
 *  - 다른 직원 행은 선언된 근무 시간 범위(30분 경계로 반올림) 안 빈 칸을 `휴게`로 채워 `coworkers`로 만들고,
 *    조/업무 비중으로 그룹(`백룸`·`TPR`·`얼리팀`·`1층`)을 정합니다. (`SO` 자리표시자 행은 제외)
 */
object XlsxTaskParser {

    private val DATE_SHEET = Regex("^\\d{2}-\\d{2}-\\d{2}$")
    private val WHITESPACE = Regex("\\s+")
    private val PAREN = Regex("\\(([^)]+)\\)")
    private val TIME_TEXT = Regex("^\\s*(\\d{1,2}):(\\d{2})\\s*[-~]\\s*(\\d{1,2}):(\\d{2})")
    private val SKIP_NAMES = setOf("SO")
    private const val MAX_ENTRY_BYTES = 24 * 1024 * 1024
    private const val MAX_ROW = 110
    private const val MAX_COL = 80

    private val TPR_OPS = listOf("팔타", "엘베", "롤테", "상하차", "리턴", "TPR")
    private val SHIP_OPS = listOf("리치", "리플", "트랜스", "카발", "엘베")

    // v1.0.2: 하단 직책 표(개인 직책 박스) 파싱용 상수
    private val DUTY_SECTIONS = setOf("inbound", "transport room", "sales location management", "picking")
    private val TIME_MID = Regex("^\\d{1,2}(:\\d{2})?\\s*[-~]\\s*\\d{1,2}(:\\d{2})?$")
    private val DUTY_MID_CODES = setOf("DD", "NDD")
    private val HANGUL = Regex("[가-힣]")

    private data class Cell(val text: String, val numeric: Double?)
    private data class MergeRange(val r1: Int, val c1: Int, val r2: Int, val c2: Int)
    private class Sheet(val rows: Map<Int, Map<Int, Cell>>, val merges: List<MergeRange>)
    private data class Region(val r1: Int, val c1: Int, val r2: Int, val c2: Int, val text: String)
    private data class DutyAssignment(
        val role: String,
        val mid: String,
        val assignee: String,
        val section: String,
        val group: String
    )
    private data class OpenLabel(val role: String, val c1: Int, val c2: Int, val row: Int)
    private data class Run(var start: Int, var end: Int, val label: String)
    private class Person(
        val name: String,
        val shift: String,
        val timeText: String,
        val declared: IntArray?,
        val runs: List<Run>,
        var group: String? = null
    )

    /**
     * [parseWorkbook] 결과.
     * @param days `yyyy-MM-dd` → 하루치 근무 정보
     * @param requestedName 설정에서 받은 '내 이름'(trim, 빈 값일 수 있음)
     * @param matchedName 엑셀에서 실제로 찾은 내 행의 이름(못 찾으면 null)
     * @param candidateNames 날짜 시트 Name 열에 나온 이름 후보(중복 제거, 가나다순). 내 이름을 못 찾았을 때 고르는 용도
     */
    data class WorkbookParse(
        val days: Map<String, DayInfo>,
        val requestedName: String,
        val matchedName: String?,
        /** 내 이름을 못 찾았을 때 고르는 이름 후보(얼리 E 근무자 제외, 중복 제거, 가나다순). */
        val candidateNames: List<String>,
        /** v1.0.2: 이 워크북에서 얼리(E) 근무로 판별돼 명단에서 뺀 이름들(선택 팝업 안전 필터용). */
        val earlyNames: List<String> = emptyList()
    )

    /**
     * 워크북 전체를 읽어 `yyyy-MM-dd` → [DayInfo] 맵으로 돌려줍니다.
     * @param targetName 내 행을 찾을 이름(설정의 '내 이름'). 비어 있으면 이름이 '나'인 행을 찾습니다.
     */
    fun parse(input: InputStream, targetName: String = ""): Map<String, DayInfo> =
        parseWorkbook(input, targetName).days

    /**
     * 워크북 전체를 읽고, 내 행을 찾았는지(`matchedName`)와 명단 후보(`candidateNames`)까지 함께 돌려줍니다.
     * @param targetName 내 행을 찾을 이름(설정의 '내 이름'). 비어 있으면 이름이 '나'인 행을 찾습니다.
     */
    fun parseWorkbook(input: InputStream, targetName: String = ""): WorkbookParse {
        val entries = readEntries(input)
        val shared = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val wb = entries["xl/workbook.xml"]
            ?: throw IllegalArgumentException("엑셀(.xlsx) 파일 안에 workbook.xml이 없어요.")
        val rels = entries["xl/_rels/workbook.xml.rels"]?.let { parseRels(it) } ?: emptyMap()
        val sheets = parseWorkbookSheets(wb)
        val out = LinkedHashMap<String, DayInfo>()
        val candidates = HashSet<String>()
        val early = HashSet<String>()
        var matched: String? = null
        for ((sheetName, rid) in sheets) {
            if (!DATE_SHEET.matches(sheetName)) continue
            val path = rels[rid]?.let { resolveTarget(it) } ?: continue
            val bytes = entries[path] ?: continue
            val sheet = parseDateSheet(bytes, shared, targetName, candidates, early) ?: continue
            out["20$sheetName"] = sheet.day
            if (matched == null && sheet.matchedName != null) matched = sheet.matchedName
        }
        val ordered = candidates.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it })
        val orderedEarly = early.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it })
        return WorkbookParse(
            days = out,
            requestedName = targetName.trim(),
            matchedName = matched,
            candidateNames = ordered,
            earlyNames = orderedEarly
        )
    }

    /** ZIP 매직바이트(`PK`)인지 확인 — .xlsx / .zip 판별용 */
    fun looksLikeZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    // ── ZIP 읽기 ──

    private fun readEntries(input: InputStream): Map<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name.replace('\\', '/').trimStart('/')
                if (e.isDirectory) continue
                val wanted = name == "xl/workbook.xml" ||
                    name == "xl/_rels/workbook.xml.rels" ||
                    name == "xl/sharedStrings.xml" ||
                    (name.startsWith("xl/worksheets/") && name.endsWith(".xml") && !name.contains("_rels"))
                if (!wanted) continue
                val buf = ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = zip.read(chunk)
                    if (n < 0) break
                    total += n
                    if (total > MAX_ENTRY_BYTES) {
                        throw IllegalStateException("엑셀 내부 파일이 너무 커요.")
                    }
                    buf.write(chunk, 0, n)
                }
                out[name] = buf.toByteArray()
            }
        }
        return out
    }

    private fun newParser(bytes: ByteArray): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val p = factory.newPullParser()
        p.setInput(ByteArrayInputStream(bytes), "UTF-8")
        return p
    }

    private fun attr(p: XmlPullParser, name: String): String? {
        for (i in 0 until p.attributeCount) {
            val n = p.getAttributeName(i)
            if (n == name || n.endsWith(":$name")) return p.getAttributeValue(i)
        }
        return null
    }

    private fun parseWorkbookSheets(bytes: ByteArray): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val p = newParser(bytes)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && p.name == "sheet") {
                val name = attr(p, "name")
                val rid = attr(p, "id")
                if (name != null && rid != null) out.add(name to rid)
            }
            ev = p.next()
        }
        return out
    }

    private fun parseRels(bytes: ByteArray): Map<String, String> {
        val out = HashMap<String, String>()
        val p = newParser(bytes)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && p.name == "Relationship") {
                val id = attr(p, "Id")
                val target = attr(p, "Target")
                if (id != null && target != null) out[id] = target
            }
            ev = p.next()
        }
        return out
    }

    private fun resolveTarget(t: String): String {
        val s = t.replace('\\', '/')
        if (s.startsWith("/")) return s.trimStart('/')
        if (s.startsWith("xl/")) return s
        return "xl/$s"
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val out = ArrayList<String>()
        val p = newParser(bytes)
        var sb = StringBuilder()
        var inSi = false
        var rphDepth = 0
        var readingT = false
        var tBuf = StringBuilder()
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "si" -> {
                        sb = StringBuilder()
                        inSi = true
                    }
                    "rPh" -> rphDepth++
                    "t" -> if (inSi && rphDepth == 0) {
                        readingT = true
                        tBuf = StringBuilder()
                    }
                }
                XmlPullParser.TEXT -> if (readingT) tBuf.append(p.text ?: "")
                XmlPullParser.END_TAG -> when (p.name) {
                    "t" -> if (readingT) {
                        readingT = false
                        sb.append(tBuf)
                    }
                    "rPh" -> if (rphDepth > 0) rphDepth--
                    "si" -> if (inSi) {
                        out.add(sb.toString())
                        inSi = false
                    }
                }
            }
            ev = p.next()
        }
        return out
    }

    // ── 시트 셀 읽기 ──

    private fun colIndexOf(ref: String): Int {
        var n = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') n = n * 26 + (ch - 'A' + 1)
            else if (ch in 'a'..'z') n = n * 26 + (ch - 'a' + 1)
            else break
        }
        return n
    }

    private fun numToText(d: Double): String {
        if (d == Math.floor(d) && !d.isInfinite() && Math.abs(d) < 1e15) return d.toLong().toString()
        return d.toString()
    }

    private fun refToRowCol(ref: String): Pair<Int, Int>? {
        var c = 0
        var i = 0
        while (i < ref.length && (ref[i] in 'A'..'Z' || ref[i] in 'a'..'z')) {
            val ch = ref[i].uppercaseChar()
            c = c * 26 + (ch - 'A' + 1)
            i++
        }
        if (c <= 0 || i >= ref.length) return null
        val r = ref.substring(i).toIntOrNull() ?: return null
        return r to c
    }

    private fun parseMergeRef(ref: String?): MergeRange? {
        if (ref.isNullOrBlank()) return null
        val parts = ref.split(':')
        val a = refToRowCol(parts[0]) ?: return null
        val b = if (parts.size >= 2) refToRowCol(parts[1]) ?: return null else a
        val r1 = minOf(a.first, b.first)
        val r2 = minOf(maxOf(a.first, b.first), MAX_ROW)
        val c1 = minOf(a.second, b.second)
        val c2 = minOf(maxOf(a.second, b.second), MAX_COL)
        if (r1 < 1 || c1 < 1 || r1 > r2 || c1 > c2) return null
        return MergeRange(r1, c1, r2, c2)
    }

    private fun parseSheet(bytes: ByteArray, shared: List<String>): Sheet {
        val rows = HashMap<Int, HashMap<Int, Cell>>()
        val merges = ArrayList<MergeRange>()
        val p = newParser(bytes)
        var curRow = -1
        var curRowMap: HashMap<Int, Cell>? = null
        var curCol = -1
        var curType = "n"
        var vText: StringBuilder? = null
        var inline: StringBuilder? = null
        var readingV = false
        var readingT = false
        var tBuf: StringBuilder? = null
        var inIs = false
        var rphDepth = 0
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "mergeCell" -> parseMergeRef(attr(p, "ref"))?.let { merges.add(it) }
                    "row" -> {
                        val r = attr(p, "r")?.toIntOrNull() ?: (curRow + 1)
                        curRow = r
                        curRowMap = if (r in 1..MAX_ROW) rows.getOrPut(r) { HashMap() } else null
                    }
                    "c" -> {
                        val ref = attr(p, "r")
                        curCol = if (ref != null) colIndexOf(ref) else curCol + 1
                        curType = attr(p, "t") ?: "n"
                        vText = null
                        inline = if (curType == "inlineStr") StringBuilder() else null
                    }
                    "v" -> {
                        readingV = true
                        vText = StringBuilder()
                    }
                    "is" -> inIs = true
                    "rPh" -> rphDepth++
                    "t" -> if (inIs && rphDepth == 0) {
                        readingT = true
                        tBuf = StringBuilder()
                    }
                }
                XmlPullParser.TEXT -> {
                    if (readingV) vText?.append(p.text ?: "")
                    else if (readingT) tBuf?.append(p.text ?: "")
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "v" -> readingV = false
                    "t" -> if (readingT) {
                        readingT = false
                        inline?.append(tBuf ?: "")
                    }
                    "rPh" -> if (rphDepth > 0) rphDepth--
                    "is" -> inIs = false
                    "c" -> {
                        val rowMap = curRowMap
                        if (rowMap != null && curCol in 1..MAX_COL) {
                            val raw = vText?.toString()
                            var text = ""
                            var numeric: Double? = null
                            when (curType) {
                                "s" -> {
                                    val idx = raw?.trim()?.toIntOrNull()
                                    text = if (idx != null && idx in shared.indices) shared[idx] else ""
                                }
                                "inlineStr" -> text = inline?.toString() ?: ""
                                "str" -> text = raw ?: ""
                                "b" -> text = if (raw == "1") "TRUE" else "FALSE"
                                "e" -> text = raw ?: ""
                                else -> {
                                    if (raw != null) {
                                        val d = raw.trim().toDoubleOrNull()
                                        if (d != null) {
                                            numeric = d
                                            text = numToText(d)
                                        } else {
                                            text = raw
                                        }
                                    }
                                }
                            }
                            if (text.isNotEmpty() || numeric != null) rowMap[curCol] = Cell(text, numeric)
                        }
                    }
                }
            }
            ev = p.next()
        }
        return Sheet(rows, merges)
    }

    // ── 날짜 시트 파싱 ──

    private class SheetResult(val day: DayInfo, val matchedName: String?)

    private fun parseDateSheet(
        bytes: ByteArray,
        shared: List<String>,
        targetName: String = "",
        candidateNames: MutableSet<String>? = null,
        earlyNames: MutableSet<String>? = null
    ): SheetResult? {
        val sheet = parseSheet(bytes, shared)
        val rows = sheet.rows

        // 레이아웃 찾기: 1~7행에서 Shift / Name 열 위치
        var hr = -1
        var shiftCol = -1
        var nameCol = -1
        for (r in 1..7) {
            val row = rows[r] ?: continue
            var sc = -1
            var nc = -1
            for ((c, cell) in row) {
                val t = cell.text.trim()
                if (t == "Shift") sc = c
                if (t == "Name") nc = c
            }
            if (sc > 0 && nc > 0) {
                hr = r
                shiftCol = sc
                nameCol = nc
                break
            }
        }
        if (hr < 0) return null

        val hdr = rows[hr] ?: emptyMap()
        val nextCell = hdr[nameCol + 1]
        val nextIsTime = nextCell?.numeric != null && nextCell.numeric >= 0.0 && nextCell.numeric < 1.0
        val newLayout = !nextIsTime
        val slotStart = if (newLayout) nameCol + 2 else nameCol + 1

        val colStart = java.util.TreeMap<Int, Int>()
        for (c in slotStart until slotStart + 80) {
            val v = hdr[c]?.numeric ?: continue
            if (v < 0.0 || v >= 1.0) continue
            val m = Math.round(v * 1440.0).toInt()
            colStart[c] = m
            colStart[c + 1] = m + 30
        }
        val slots = ArrayList<Pair<Int, Int>>()
        for ((c, m) in colStart) {
            if (slots.size >= 34) break
            slots.add(c to m)
        }

        // 구형 시트: A/B열의 이름·시간 표
        val timeTable = HashMap<String, String>()
        if (!newLayout) {
            for (r in 3..99) {
                val row = rows[r] ?: continue
                val a = row[1]?.text?.trim().orEmpty()
                val b = row[2]?.text?.trim().orEmpty()
                if (a.isNotEmpty() && b.isNotEmpty()) timeTable[a] = b
            }
        }

        val people = ArrayList<Person>()
        for (r in (hr + 1) until (hr + 60)) {
            val row = rows[r] ?: continue
            val name = row[nameCol]?.text?.trim().orEmpty()
            if (name.isEmpty()) continue
            val shift = row[shiftCol]?.text?.trim().orEmpty()
            val timeText: String = if (newLayout) {
                row[nameCol + 1]?.text?.trim().orEmpty()
            } else {
                timeTable[name] ?: run {
                    val cands = timeTable.keys.filter { name.isNotEmpty() && (name.contains(it) || it.contains(name)) }
                    if (cands.size == 1) timeTable[cands[0]] ?: "" else ""
                }
            }
            val declared = parseTimeText(timeText)
            val runs = ArrayList<Run>()
            for ((c, st) in slots) {
                val label = row[c]?.text?.trim().orEmpty()
                if (label.isEmpty()) continue
                val last = runs.lastOrNull()
                if (last != null && last.label == label && last.end == st) {
                    last.end = st + 30
                } else {
                    runs.add(Run(st, st + 30, label))
                }
            }
            people.add(Person(name, shift, timeText, declared, runs))
        }

        val target = findTarget(people, targetName)
        var tasks: List<TaskItem> = emptyList()
        var dayType = ""
        var dayTime = ""

        if (target != null && target.runs.isNotEmpty()) {
            val gridStart = target.runs.first().start
            val gridEnd = target.runs.last().end
            val dec = target.declared
            val spanStart: Int
            val spanEnd: Int
            if (dec != null && (gridStart < dec[0] || gridEnd > dec[1])) {
                spanStart = gridStart
                spanEnd = gridEnd
            } else if (dec != null) {
                spanStart = dec[0]
                spanEnd = dec[1]
            } else {
                spanStart = gridStart
                spanEnd = gridEnd
            }
            val s0 = spanStart / 30 * 30
            val e0 = ((spanEnd + 29) / 30) * 30
            val timeline = fillWindow(target.runs, s0, e0)
            tasks = timeline.map { TaskItem(fmtRange(it.start, it.end), it.label) }
            dayTime = "${fmtMin(spanStart)}~${fmtMin(spanEnd)}"
            dayType = deriveShiftType(tasks)
        }

        val coworkers = ArrayList<Coworker>()
        for (p in people) {
            if (p.runs.isEmpty()) continue
            if (SKIP_NAMES.contains(p.name)) continue
            val cwTasks: List<TaskItem>
            val cwTime: String
            if (p === target && tasks.isNotEmpty()) {
                cwTasks = tasks
                val tm = p.declared ?: intArrayOf(p.runs.first().start, p.runs.last().end)
                cwTime = "${fmtMin(tm[0])}~${fmtMin(tm[1])}"
            } else {
                val dec = p.declared
                val tm: IntArray
                val ws: Int
                val we: Int
                if (dec != null) {
                    tm = dec
                    ws = dec[0] / 30 * 30
                    we = ((dec[1] + 29) / 30) * 30
                } else {
                    tm = intArrayOf(p.runs.first().start, p.runs.last().end)
                    ws = p.runs.first().start / 30 * 30
                    we = ((p.runs.last().end + 29) / 30) * 30
                }
                val tl = fillWindow(p.runs, ws, we)
                cwTasks = tl.map { TaskItem(fmtRange(it.start, it.end), it.label) }
                cwTime = "${fmtMin(tm[0])}~${fmtMin(tm[1])}"
            }
            val group = classifyCoworker(p.shift, cwTasks)
            p.group = group
            coworkers.add(Coworker(p.name, p.shift, cwTime, group, cwTasks))
        }

        // v1.0.2: 이름 선택 후보에서 얼리(E) 근무자를 모두 뺍니다. (구형·신형 레이아웃 공통)
        if (candidateNames != null || earlyNames != null) {
            for (p in people) {
                val nm = p.name.trim()
                if (nm.isEmpty() || SKIP_NAMES.contains(nm)) continue
                if (isEarlyShiftWorker(p.shift, p.group, p.declared)) {
                    earlyNames?.add(nm)
                } else {
                    candidateNames?.add(nm)
                }
            }
        }

        // v1.0.2: 하단 개인 직책 표에서 내 당일 직책을 뽑습니다.
        val myKeys = ArrayList<String>()
        if (targetName.isNotBlank()) myKeys.add(targetName.trim())
        if (target != null && target.name.isNotBlank()) myKeys.add(target.name.trim())
        val duties: List<PersonalDuty> = if (myKeys.isEmpty()) emptyList() else {
            parseDutyAssignments(sheet, hr)
                .filter { a -> myKeys.any { k -> DutyMatcher.matches(k, a.assignee) } }
                .map { a -> PersonalDuty(role = a.role, time = a.mid, section = a.section, group = a.group) }
                .distinct()
        }

        return SheetResult(
            day = DayInfo(type = dayType, time = dayTime, tasks = tasks, coworkers = coworkers, duties = duties),
            matchedName = target?.name
        )
    }

    // ── v1.0.2: 하단 개인 직책 표(직책 박스) 파싱 ──

    /**
     * 시트의 셀과 병합 영역(`<mergeCells>`)을 합쳐 "보이는 사각형" 목록으로 만듭니다.
     * 병합 영역은 왼쪽 위 앵커의 글자를 영역 전체가 공유하는 것으로 보고, 빈 병합 영역은 버립니다.
     */
    private fun buildRegions(sheet: Sheet): List<Region> {
        val rows = sheet.rows
        val out = ArrayList<Region>()
        val anchors = HashSet<Long>()
        val covered = HashSet<Long>()
        fun key(r: Int, c: Int): Long = r.toLong() * 1000L + c
        for (m in sheet.merges) {
            anchors.add(key(m.r1, m.c1))
            for (r in m.r1..m.r2) for (c in m.c1..m.c2) if (r != m.r1 || c != m.c1) covered.add(key(r, c))
            val t = rows[m.r1]?.get(m.c1)?.text?.trim().orEmpty()
            if (t.isNotEmpty()) out.add(Region(m.r1, m.c1, m.r2, m.c2, t))
        }
        for ((r, cols) in rows) {
            for ((c, cell) in cols) {
                val k = key(r, c)
                if (k in anchors || k in covered) continue
                val t = cell.text.trim()
                if (t.isNotEmpty()) out.add(Region(r, c, r, c, t))
            }
        }
        out.sortWith(compareBy({ it.r1 }, { it.c1 }, { it.r2 }, { it.c2 }))
        return out
    }

    private fun isMidToken(text: String): Boolean {
        val t = text.trim().uppercase(java.util.Locale.US)
        if (t in DUTY_MID_CODES) return true
        return TIME_MID.matches(t)
    }

    /** 사람 이름으로 볼 수 있는 값인지(세로 병합 라벨 아래에 따로 놓인 담당자 이름 판별용) */
    private fun isValueLikeToken(text: String): Boolean {
        val s = text.trim()
        if (s.isEmpty()) return false
        if (s == "E" || s.uppercase() == "TL") return true
        if (s.startsWith("#")) return true
        if (HANGUL.containsMatchIn(s)) return !s.contains(' ') && s.length <= 14
        return false
    }

    /**
     * 날짜 시트 아래쪽 직책 표에서 `역할 · 시간/구분 · 담당자` 짝을 모두 읽어 돌려줍니다.
     *
     * 구조(실제 데일리태스크 워크북):
     *  - 시각별 업무 표 아래, `NOTIFICATION` 행 위에 섹션 제목 행(`Inbound`, `Transport Room`,
     *    `Sales location Management`, `Picking`)이 있고, 그 아래 섹션 열 범위 안에
     *    `역할 [시간] 담당자` 블록들이 줄맞춤돼 있습니다.
     *  - 셀은 병합되어 있어 `<mergeCells>` 범위를 채운 뒤 읽습니다.
     *  - 섹션 전체 너비를 차지하는 병합 셀(`Backroom`, `SAFETY CHECK`)은 소제목으로 보고 소속만 기억합니다.
     *  - `#VALUE!`, `E`, `TL`, 빈 칸, `NOTIFICATION` 아래 메모, 오른쪽 참고 표(섹션 열 범위 바깥)는 담당자로 쓰지 않습니다.
     *  - `Roll-call notetaker`처럼 제목 아래 칸에 담당자 이름이 따로 있는 경우도 읽습니다.
     */
    private fun parseDutyAssignments(sheet: Sheet, hr: Int): List<DutyAssignment> {
        val regions = buildRegions(sheet)
        val notifRow = regions.asSequence()
            .filter { it.r1 > hr && it.text.trim().equals("NOTIFICATION", ignoreCase = true) }
            .map { it.r1 }
            .minOrNull() ?: return emptyList()

        var headerRow = -1
        for (r in (hr + 1) until notifRow) {
            if (regions.any { it.r1 == r && it.text.trim().lowercase(java.util.Locale.US) in DUTY_SECTIONS }) {
                headerRow = r
                break
            }
        }
        if (headerRow < 0) return emptyList()

        val sections = regions
            .filter { it.r1 == headerRow && it.text.trim().lowercase(java.util.Locale.US) in DUTY_SECTIONS }
            .map { Triple(it.c1, it.c2, it.text.trim()) }
            .sortedBy { it.first }
        if (sections.isEmpty()) return emptyList()

        val out = ArrayList<DutyAssignment>()
        for ((sc1, sc2, sectionName) in sections) {
            val sectionWidth = sc2 - sc1 + 1
            val sregs = regions.filter { it.r1 > headerRow && it.r1 < notifRow && it.c1 in sc1..sc2 }
            var subgroup = ""
            var openLabels = ArrayList<OpenLabel>()
            for (r in (headerRow + 1) until notifRow) {
                val active = sregs.filter { it.r1 <= r && r <= it.r2 }.sortedBy { it.c1 }
                var state = 0 // 0 = 역할 기다림, 1 = 역할 읽음, 2 = 시간/구분 읽음
                var curRole = ""
                var curMid = ""
                val rowOpen = ArrayList<OpenLabel>()
                for (reg in active) {
                    val text = reg.text.trim()
                    if (text.isEmpty()) continue
                    // 섹션 전체 너비 병합 = 소제목(Backroom / SAFETY CHECK ...)
                    if (reg.c1 == sc1 && (reg.c2 - reg.c1 + 1) >= sectionWidth * 0.9 && reg.r1 == r) {
                        subgroup = text
                        state = 0
                        continue
                    }
                    when (state) {
                        0 -> {
                            val open = openLabels.firstOrNull { it.c1 <= reg.c2 && reg.c1 <= it.c2 && it.row < r }
                            if (open != null && isValueLikeToken(text)) {
                                openLabels.remove(open)
                                out.add(DutyAssignment(open.role, "", text, sectionName, subgroup))
                                continue
                            }
                            curRole = text
                            curMid = ""
                            rowOpen.add(OpenLabel(curRole, reg.c1, reg.c2, r))
                            state = 1
                        }
                        1 -> {
                            if (isMidToken(text)) {
                                curMid = text
                                state = 2
                            } else {
                                if (reg.r1 != r) {
                                    // 위 행에서 세로로 걸쳐 내려온 담당자 칸(이미 그 행에서 읽음)
                                    state = 0
                                    continue
                                }
                                out.add(DutyAssignment(curRole, curMid, text, sectionName, subgroup))
                                rowOpen.removeAll { it.role == curRole && it.row == r }
                                state = 0
                            }
                        }
                        else -> {
                            if (reg.r1 != r) {
                                state = 0
                                continue
                            }
                            out.add(DutyAssignment(curRole, curMid, text, sectionName, subgroup))
                            rowOpen.removeAll { it.role == curRole && it.row == r }
                            state = 0
                        }
                    }
                }
                // 답 없는 역할은 바로 다음 행의 세로 배치 담당자 이름과만 짝지을 수 있게 남깁니다.
                openLabels = ArrayList(openLabels.filter { it.row >= r - 1 })
                openLabels.addAll(rowOpen)
            }
        }
        return out
    }

    /**
     * 얼리(E) 근무자인지 판별합니다.
     *  - 근무 구분이 `E`(또는 `E1` · `Early` …, `얼리`)이면 얼리
     *  - 근무 구분이 비어 있는 행은 업무 구성이 `얼리팀`이거나 출근 시각이 07:00 전이면 얼리
     *    (M1 · M2 · L 근무자는 업무가 리치 등으로 치우쳐 분류가 얼리팀이 돼도 제외하지 않습니다.)
     */
    private fun isEarlyShiftWorker(shift: String, group: String?, declared: IntArray?): Boolean {
        val s = shift.trim()
        if (s.isNotEmpty()) {
            val up = s.uppercase(java.util.Locale.US)
            if (up == "E" || up.startsWith("E") || s.contains("얼리")) return true
            return false
        }
        if (group == "얼리팀") return true
        if (declared != null && declared[0] < 7 * 60) return true
        return false
    }

    /** 공백·대소문자를 무시한 이름 비교용 문자열 */
    private fun normName(s: String): String = s.replace(WHITESPACE, "").lowercase(java.util.Locale.US)

    /** 괄호 닉네임을 뺀 이름 (`김철수(닉)` → `김철수`) */
    private fun baseName(s: String): String {
        val n = normName(s)
        val i = n.indexOf('(')
        return if (i > 0) n.substring(0, i) else n
    }

    /** 괄호 안 닉네임들 (`김철수(닉)` → [`닉`]) */
    private fun aliasNames(s: String): List<String> =
        PAREN.findAll(s).map { normName(it.groupValues[1]) }.filter { it.isNotEmpty() }.toList()

    /**
     * 엑셀 명단에서 '내 행'을 찾습니다.
     *  1) 정확히 같은 이름 (공백·대소문자 무시)
     *  2) 괄호 닉네임을 뺀 이름이 같음 (설정 `김철수` ↔ 엑셀 `김철수(닉)`)
     *  3) 괄호 안 닉네임과 같음 (설정 `닉` ↔ 엑셀 `김철수(닉)`)
     *  4) 이름에 포함 (가장 짧은 이름 우선)
     * targetName이 비어 있으면 이름이 `나` / `(나)`인 행을 찾습니다.
     */
    private fun findTarget(people: List<Person>, targetName: String): Person? {
        val key = normName(targetName)
        if (key.isEmpty()) {
            return people.firstOrNull { val n = normName(it.name); n == "나" || n == "(나)" }
        }
        people.firstOrNull { normName(it.name) == key }?.let { return it }
        people.firstOrNull { baseName(it.name) == key }?.let { return it }
        people.firstOrNull { aliasNames(it.name).any { a -> a == key } }?.let { return it }
        return people.filter { normName(it.name).contains(key) }
            .minByOrNull { normName(it.name).length }
    }

    private fun parseTimeText(t: String): IntArray? {
        if (t.isBlank()) return null
        val m = TIME_TEXT.find(t.trim()) ?: return null
        val g = m.groupValues
        val s = g[1].toInt() * 60 + g[2].toInt()
        val e = g[3].toInt() * 60 + g[4].toInt()
        return intArrayOf(s, e)
    }

    private fun fillWindow(runs: List<Run>, start: Int, end: Int): List<Run> {
        val bySlot = HashMap<Int, String>()
        for (run in runs) {
            var m = run.start
            while (m < run.end) {
                bySlot[m] = run.label
                m += 30
            }
        }
        val out = ArrayList<Run>()
        var m = start
        while (m < end) {
            val label = bySlot[m] ?: "휴게"
            val last = out.lastOrNull()
            if (last != null && last.label == label && last.end == m) {
                last.end = m + 30
            } else {
                out.add(Run(m, m + 30, label))
            }
            m += 30
        }
        return out
    }

    private fun fmtMin(v: Int): String = String.format(java.util.Locale.US, "%02d:%02d", v / 60, v % 60)

    private fun fmtRange(s: Int, e: Int): String = "${fmtMin(s)}~${fmtMin(e)}"

    private fun rangeOf(time: String): IntArray? {
        val parts = time.split('~')
        if (parts.size < 2) return null
        val s = toMin(parts[0].trim()) ?: return null
        val e = toMin(parts[1].trim()) ?: return null
        return intArrayOf(s, e)
    }

    private fun toMin(hhmm: String): Int? {
        val p = hhmm.split(':')
        if (p.size < 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    private fun taskMinutes(tasks: List<TaskItem>, pred: (String) -> Boolean): Int {
        var total = 0
        for (t in tasks) {
            if (!pred(t.name)) continue
            val r = rangeOf(t.time) ?: continue
            total += r[1] - r[0]
        }
        return total
    }

    private fun isTprOp(name: String): Boolean {
        val up = name.uppercase(java.util.Locale.US)
        for (kw in TPR_OPS) {
            if (kw == "DD") {
                if (up.contains("DD")) return true
            } else if (name.contains(kw)) {
                return true
            }
        }
        return false
    }

    private fun deriveShiftType(tasks: List<TaskItem>): String {
        val tprMin = taskMinutes(tasks) { isTprOp(it) }
        var other = 0
        for (t in tasks) {
            if (t.name.contains("휴게") || t.name.contains("미팅")) continue
            val r = rangeOf(t.time) ?: continue
            if (!isTprOp(t.name)) other += r[1] - r[0]
        }
        return if (tprMin > other) "TPR근무" else "1층근무"
    }

    /**
     * 동료 그룹 분류 — shift `E`는 얼리팀, 그 외는 업무 비중으로 백룸 / TPR / 얼리팀 / 1층.
     * (우선순위: 백룸 > TPR > 얼리팀 > 1층)
     */
    private fun classifyCoworker(shift: String, tasks: List<TaskItem>): String {
        val backroom = taskMinutes(tasks) { it.contains("백룸") }
        val tpr = taskMinutes(tasks) { isTprOp(it) }
        val ship = taskMinutes(tasks) { n -> SHIP_OPS.any { n.contains(it) } }
        var work = 0
        for (t in tasks) {
            if (t.name.contains("휴게") || t.name.contains("미팅")) continue
            val r = rangeOf(t.time) ?: continue
            work += r[1] - r[0]
        }
        val rest = maxOf(0, work - backroom - tpr - ship)
        val isE = shift.trim().equals("E", ignoreCase = true)
        val order: List<String>
        val scores: Map<String, Int>
        if (isE) {
            order = listOf("백룸", "TPR", "얼리팀")
            scores = mapOf("백룸" to backroom, "TPR" to tpr, "얼리팀" to ship + rest)
        } else {
            order = listOf("백룸", "TPR", "얼리팀", "1층")
            scores = mapOf("백룸" to backroom, "TPR" to tpr, "얼리팀" to ship, "1층" to rest)
        }
        var best = order[0]
        var bestScore = scores[best] ?: 0
        for (g in order) {
            val s = scores[g] ?: 0
            if (s > bestScore) {
                best = g
                bestScore = s
            }
        }
        if (bestScore <= 0) return if (isE) "얼리팀" else "1층"
        return best
    }
}

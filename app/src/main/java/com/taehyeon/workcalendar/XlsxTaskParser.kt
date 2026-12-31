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

    private data class Cell(val text: String, val numeric: Double?)
    private data class Run(var start: Int, var end: Int, val label: String)
    private class Person(
        val name: String,
        val shift: String,
        val timeText: String,
        val declared: IntArray?,
        val runs: List<Run>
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
        val candidateNames: List<String>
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
        var matched: String? = null
        for ((sheetName, rid) in sheets) {
            if (!DATE_SHEET.matches(sheetName)) continue
            val path = rels[rid]?.let { resolveTarget(it) } ?: continue
            val bytes = entries[path] ?: continue
            val sheet = parseDateSheet(bytes, shared, targetName, candidates) ?: continue
            out["20$sheetName"] = sheet.day
            if (matched == null && sheet.matchedName != null) matched = sheet.matchedName
        }
        val ordered = candidates.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it })
        return WorkbookParse(
            days = out,
            requestedName = targetName.trim(),
            matchedName = matched,
            candidateNames = ordered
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

    private fun parseRows(bytes: ByteArray, shared: List<String>): Map<Int, Map<Int, Cell>> {
        val rows = HashMap<Int, HashMap<Int, Cell>>()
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
        return rows
    }

    // ── 날짜 시트 파싱 ──

    private class SheetResult(val day: DayInfo, val matchedName: String?)

    private fun parseDateSheet(
        bytes: ByteArray,
        shared: List<String>,
        targetName: String = "",
        candidateNames: MutableSet<String>? = null
    ): SheetResult? {
        val rows = parseRows(bytes, shared)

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

        if (candidateNames != null) {
            for (p in people) {
                if (p.name.isNotBlank() && !SKIP_NAMES.contains(p.name)) candidateNames.add(p.name)
            }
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
            coworkers.add(Coworker(p.name, p.shift, cwTime, group, cwTasks))
        }

        return SheetResult(
            day = DayInfo(type = dayType, time = dayTime, tasks = tasks, coworkers = coworkers),
            matchedName = target?.name
        )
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

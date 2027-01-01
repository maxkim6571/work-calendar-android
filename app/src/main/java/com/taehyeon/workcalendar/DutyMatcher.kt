package com.taehyeon.workcalendar

import java.util.Locale

/**
 * v1.0.2: 데일리태스크 엑셀 하단 직책 표의 담당자 칸 ↔ 내 이름 매칭 (순수 Kotlin · JVM 단위 테스트 대상).
 *
 * 담당자 칸 표기 예:
 *  - 한 명: `다솜`, `하늘`, `가나(하늘)` (괄호는 별칭)
 *  - 여러 명: `민수/영희`, `가나/다솜`, `철수,영희`, `민수>영희`, `철수&영희`
 *  - 이름과 별칭이 섞인 칸: `민수,영희(하늘)`
 *
 * 매칭 규칙:
 *  1) 공백을 지우고 대소문자를 무시한 토큰이 정확히 같으면 매칭
 *  2) 한글 토큰끼리는 한쪽이 다른 쪽의 끝부분(성 + 이름)이면 매칭 — 짧은 쪽이 2글자 이상일 때만
 *     (예: `강다솜` ↔ `다솜`, `박민수` ↔ `민수`, `최영희` ↔ `영희`)
 *  3) 1글자 토큰 · `E` · `TL` · `#VALUE!` 같은 오류/자리표시자는 절대 매칭하지 않습니다.
 */
object DutyMatcher {

    private val WHITESPACE = Regex("\\s+")
    private val PAREN = Regex("\\(([^)]*)\\)")
    private val HANGUL_ONLY = Regex("^[가-힣]+$")
    private val DELIMS = charArrayOf('/', ',', '>', '&')
    private val IGNORED_TOKENS = setOf("e", "tl", "so")
    private val BARE_RANGE = Regex("^(\\d{1,2})\\s*[-~]\\s*(\\d{1,2})$")
    private val COLON_RANGE = Regex("^(\\d{1,2}):(\\d{2})\\s*[-~]\\s*(\\d{1,2}):(\\d{2})$")

    private fun norm(s: String): String = WHITESPACE.replace(s, "").lowercase(Locale.ROOT)

    /** 괄호 밖 구분자(`/ , > &` 와 공백)로 나눕니다. 괄호 안은 나누지 않습니다. */
    private fun splitTopLevel(s: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var depth = 0
        for (ch in s) {
            when {
                ch == '(' -> {
                    depth++
                    cur.append(ch)
                }
                ch == ')' -> {
                    if (depth > 0) depth--
                    cur.append(ch)
                }
                depth == 0 && (ch in DELIMS || ch.isWhitespace()) -> {
                    if (cur.isNotEmpty()) {
                        out.add(cur.toString())
                        cur.setLength(0)
                    }
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    private fun addToken(set: LinkedHashSet<String>, raw: String) {
        val t = norm(raw)
        // 1글자 토큰·오류값·자리표시자는 매칭 대상에서 뺍니다.
        if (t.length < 2) return
        if (t.startsWith("#")) return
        if (t in IGNORED_TOKENS) return
        set.add(t)
    }

    /** 이름 칸 하나에서 비교용 토큰(전체 · 괄호 앞 이름 · 괄호 안 별칭 · 구분자로 나눈 각각)을 뽑습니다. */
    fun tokens(raw: String): List<String> {
        val out = LinkedHashSet<String>()
        for (part in splitTopLevel(raw.trim())) {
            val p = norm(part)
            if (p.isEmpty()) continue
            addToken(out, p)
            val base = p.substringBefore('(')
            if (base != p) addToken(out, base)
            for (m in PAREN.findAll(p)) {
                for (a in splitTopLevel(m.groupValues[1])) addToken(out, a)
            }
        }
        return out.toList()
    }

    private fun isHangulOnly(t: String): Boolean = HANGUL_ONLY.matches(t)

    /** [myName]과 담당자 칸 [assignee]가 같은 사람을 가리키는지 판단합니다. */
    fun matches(myName: String, assignee: String): Boolean {
        if (myName.isBlank() || assignee.isBlank()) return false
        val mine = tokens(myName)
        if (mine.isEmpty()) return false
        val theirs = tokens(assignee)
        if (theirs.isEmpty()) return false
        for (a in mine) {
            for (b in theirs) {
                if (a == b) return true
                if (isHangulOnly(a) && isHangulOnly(b)) {
                    // 짧은 쪽이 2글자 이상일 때만 이름 끝부분 매칭 (성 + 이름 ↔ 별칭)
                    if (a.length > b.length && a.endsWith(b)) return true
                    if (b.length > a.length && b.endsWith(a)) return true
                }
            }
        }
        return false
    }

    /** 직책 표의 시간 칸(`07-13`, `10:00-12:30`)을 보기 좋게 `07:00~13:00`, `10:00~12:30`으로 바꿉니다. 그 외(`DD`, `NDD`)는 그대로. */
    fun formatTime(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        BARE_RANGE.matchEntire(t)?.let { m ->
            val h1 = m.groupValues[1].toIntOrNull()
            val h2 = m.groupValues[2].toIntOrNull()
            if (h1 != null && h2 != null) {
                return String.format(Locale.US, "%02d:00~%02d:00", h1, h2)
            }
        }
        COLON_RANGE.matchEntire(t)?.let { m ->
            val h1 = m.groupValues[1].toIntOrNull()
            val h2 = m.groupValues[3].toIntOrNull()
            if (h1 != null && h2 != null) {
                return String.format(Locale.US, "%02d:%s~%02d:%s", h1, m.groupValues[2], h2, m.groupValues[4])
            }
        }
        return t
    }

    /** 직책 한 건을 한 줄로: `TPR Duty 13:00~19:00` (시간·역할이 비면 있는 것만). */
    fun line(duty: PersonalDuty): String {
        val parts = ArrayList<String>()
        if (duty.role.isNotBlank()) parts.add(duty.role.trim())
        val time = formatTime(duty.time)
        if (time.isNotBlank()) parts.add(time)
        return parts.joinToString(" ")
    }

    /** 오늘 태스크 위젯·요약용 한 줄 (여러 직책은 ` · `로 연결). */
    fun summary(duties: List<PersonalDuty>): String {
        if (duties.isEmpty()) return ""
        return duties.map { line(it) }.filter { it.isNotBlank() }.joinToString(" · ")
    }
}

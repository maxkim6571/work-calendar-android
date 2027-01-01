package com.taehyeon.workcalendar

import org.json.JSONArray

/**
 * v1.0.2: 엑셀에서 읽은 이름 명단(내 이름 선택 팝업용) 정리 · 저장 형식 (순수 Kotlin · JVM 테스트 대상).
 *
 *  - 자리표시자(`SO` · `E` · `TL` · `나` · `(나)`)와 오류값(`#...`)은 명단에서 뺍니다.
 *  - 얼리(`E`) 근무자 이름은 따로 받은 [earlyNames]로 한 번 더 걸러 냅니다(안전장치).
 *  - 공백 정리 · 중복 제거 · 가나다순(대소문자 무시).
 */
object NameRoster {

    private val PLACEHOLDERS = setOf("SO", "E", "TL", "나", "(나)")

    fun sanitize(names: List<String>, earlyNames: List<String> = emptyList()): List<String> {
        val early = earlyNames.map { it.trim() }.filter { it.isNotEmpty() }.toHashSet()
        return names.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { it.uppercase() !in PLACEHOLDERS }
            .filter { !it.startsWith("#") }
            .filter { it !in early }
            .distinct()
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it })
            .toList()
    }

    fun encode(names: List<String>): String {
        val arr = JSONArray()
        for (n in names) arr.put(n)
        return arr.toString()
    }

    fun decode(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val v = arr.optString(i, "").trim()
                if (v.isNotEmpty()) out.add(v)
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }
}

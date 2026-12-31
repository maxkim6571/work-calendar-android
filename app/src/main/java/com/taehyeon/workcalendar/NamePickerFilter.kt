package com.taehyeon.workcalendar

import java.util.Locale

/**
 * v1.3.5: 내 이름 선택 팝업의 실시간 검색 필터 (순수 함수 · 단위 테스트 대상).
 *  - 공백은 무시하고 대소문자도 무시한 부분 일치로 걸러냅니다. (예: "홍길" → "홍길동", "Kim  Choi" → "kimchoi")
 *  - 검색어가 비어 있으면(공백만 입력 포함) 원래 명단을 그대로 돌려줍니다.
 *  - 원래 순서는 유지합니다.
 */
object NamePickerFilter {

    private val WHITESPACE = Regex("\\s+")

    fun normalize(text: String): String =
        text.lowercase(Locale.ROOT).replace(WHITESPACE, "")

    fun filter(names: List<String>, query: String): List<String> {
        val needle = normalize(query)
        if (needle.isEmpty()) return names
        return names.filter { normalize(it).contains(needle) }
    }
}

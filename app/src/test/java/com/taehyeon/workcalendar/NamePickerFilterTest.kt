package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * v1.3.5 내 이름 선택 팝업의 실시간 검색 필터 JVM 단위 테스트.
 *  - 공백 · 대소문자 무시 부분 일치, 빈 검색어는 전체 반환, 순서 유지.
 *  - 테스트에는 익명 예시 이름만 사용합니다.
 */
class NamePickerFilterTest {

    private val sample = listOf("홍길동(닉)", "김철수", "Kim Chul", "이영희", "박민수")

    @Test
    fun emptyQuery_returnsAllNamesInOrder() {
        assertEquals(sample, NamePickerFilter.filter(sample, ""))
        assertEquals(sample, NamePickerFilter.filter(sample, "   "))
    }

    @Test
    fun partialKoreanMatch_returnsContainingNames() {
        assertEquals(listOf("홍길동(닉)"), NamePickerFilter.filter(sample, "홍길"))
        assertEquals(listOf("홍길동(닉)"), NamePickerFilter.filter(sample, "길동"))
        assertEquals(listOf("김철수"), NamePickerFilter.filter(sample, "철수"))
    }

    @Test
    fun ignoresWhitespaceInQueryAndName() {
        assertEquals(listOf("Kim Chul"), NamePickerFilter.filter(sample, "kimchul"))
        assertEquals(listOf("Kim Chul"), NamePickerFilter.filter(sample, " kim  chul "))
        assertEquals(listOf("Kim Chul"), NamePickerFilter.filter(sample, "CHUL"))
    }

    @Test
    fun ignoresCaseForLatinNames() {
        assertEquals(listOf("Kim Chul"), NamePickerFilter.filter(sample, "kim"))
        assertEquals(listOf("Kim Chul"), NamePickerFilter.filter(sample, "KIM"))
    }

    @Test
    fun noMatch_returnsEmptyList() {
        assertEquals(emptyList<String>(), NamePickerFilter.filter(sample, "없는이름"))
    }

    @Test
    fun emptyCandidateList_returnsEmptyList() {
        assertEquals(emptyList<String>(), NamePickerFilter.filter(emptyList(), ""))
        assertEquals(emptyList<String>(), NamePickerFilter.filter(emptyList(), "홍"))
    }

    @Test
    fun multipleMatches_preserveOriginalOrder() {
        val names = listOf("이철수", "김철수", "박철수")
        assertEquals(names, NamePickerFilter.filter(names, "철수"))
    }

    @Test
    fun normalize_removesAllWhitespaceAndLowercases() {
        assertEquals("kimchul", NamePickerFilter.normalize("  Kim \t Chul "))
        assertEquals("홍길동(닉)", NamePickerFilter.normalize("홍길동(닉)"))
    }
}

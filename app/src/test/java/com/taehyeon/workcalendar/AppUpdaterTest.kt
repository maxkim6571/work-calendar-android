package com.taehyeon.workcalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.2.4 인앱 자동 업데이트 · 버전 · 업데이트 내역 JVM 단위 테스트.
 *  - 태그/버전 문자열 정규화와 시맨틱 버전 비교
 *  - GitHub published_at(UTC) → 한국 날짜 변환
 *  - releases/latest JSON 파싱
 *  - 내장 업데이트 내역(AppChangelog)의 현재 버전 포함 여부
 */
class AppUpdaterTest {

    @Test
    fun normalizeVersion_stripsVendorPrefix() {
        assertEquals("1.2.4", AppUpdater.normalizeVersion("v1.2.4"))
        assertEquals("1.2.4", AppUpdater.normalizeVersion("V1.2.4"))
        assertEquals("1.2.4", AppUpdater.normalizeVersion("  1.2.4 "))
        assertEquals("", AppUpdater.normalizeVersion(null))
    }

    @Test
    fun compareVersions_ordersSemanticVersions() {
        assertTrue(AppUpdater.compareVersions("1.2.4", "1.2.3") > 0)
        assertTrue(AppUpdater.compareVersions("v1.2.4", "1.2.3") > 0)
        assertTrue(AppUpdater.compareVersions("1.3.0", "1.2.9") > 0)
        assertTrue(AppUpdater.compareVersions("2.0", "1.9.9") > 0)
        assertTrue(AppUpdater.compareVersions("1.2.11", "1.2.9") > 0)
        assertTrue(AppUpdater.compareVersions("1.2.3", "1.2.4") < 0)
        assertEquals(0, AppUpdater.compareVersions("1.2.4", "v1.2.4"))
        assertEquals(0, AppUpdater.compareVersions("1.3", "1.3.0"))
        assertEquals(0, AppUpdater.compareVersions("1.2.4", "1.2.4-beta"))
    }

    @Test
    fun isNewerVersion_onlyTrueForGreaterVersion() {
        assertTrue(AppUpdater.isNewerVersion("1.2.5", "1.2.4"))
        assertTrue(AppUpdater.isNewerVersion("v1.3.0", "1.2.4"))
        assertFalse(AppUpdater.isNewerVersion("1.2.4", "1.2.4"))
        assertFalse(AppUpdater.isNewerVersion("1.2.3", "1.2.4"))
        assertFalse(AppUpdater.isNewerVersion("", "1.2.4"))
    }

    @Test
    fun formatPublishedDate_convertsUtcToKoreanDate() {
        assertEquals("2026-12-30", AppUpdater.formatPublishedDate("2026-12-30T03:30:00Z"))
        // UTC 16:30 = 한국 시간 다음 날 01:30
        assertEquals("2026-12-31", AppUpdater.formatPublishedDate("2026-12-30T16:30:00Z"))
        assertEquals("2026-12-30", AppUpdater.formatPublishedDate("2026-12-30T12:00:00+09:00"))
        assertEquals("", AppUpdater.formatPublishedDate(""))
        assertEquals("2026-12-30", AppUpdater.formatPublishedDate("2026-12-30"))
    }

    @Test
    fun parseReleaseJson_readsFieldsAndApkAsset() {
        val json = """
            {
              "tag_name": "v1.2.4",
              "name": "근무 달력 v1.2.4",
              "body": "- GitHub 인앱 자동 업데이트\n- 버전 · 업데이트 내역",
              "published_at": "2026-12-30T03:30:00Z",
              "assets": [
                {"name": "notes.txt", "size": 10, "browser_download_url": "https://example.com/notes.txt"},
                {"name": "work-calendar-debug-v1.2.4.apk", "size": 6100000, "browser_download_url": "https://example.com/work-calendar-debug-v1.2.4.apk"}
              ]
            }
        """.trimIndent()
        val rel = AppUpdater.parseReleaseJson(json)
        assertNotNull(rel)
        rel!!
        assertEquals("v1.2.4", rel.tagName)
        assertEquals("1.2.4", rel.version)
        assertEquals("근무 달력 v1.2.4", rel.title)
        assertTrue(rel.notes.contains("인앱 자동 업데이트"))
        assertEquals("2026-12-30", rel.publishedDate)
        assertEquals("https://example.com/work-calendar-debug-v1.2.4.apk", rel.apkUrl)
        assertEquals("work-calendar-debug-v1.2.4.apk", rel.apkName)
        assertEquals(6100000L, rel.apkSize)
    }

    @Test
    fun parseReleaseJson_returnsNullWithoutTag() {
        assertNull(AppUpdater.parseReleaseJson("{\"name\":\"no tag\"}"))
    }

    @Test
    fun changelog_listsCurrentAndFirstRelease() {
        // v1.0.5 월간 위젯 직책 배지 · v1.0.4 직책별 짧은 배지 · v1.0.3 달력 칸 Duty 배지 · v1.0.2 당일 직책 · 이름 선택 · v1.0.1 화면 켜짐 알람 수정 · v1.0.0 첫 공식 출시만 담습니다. (지난 1.2.x · 1.3.x 내역 없음)
        val versions = AppChangelog.ENTRIES.map { it.version }
        assertEquals(listOf("1.0.5", "1.0.4", "1.0.3", "1.0.2", "1.0.1", "1.0.0"), versions)
        assertEquals(AppChangelog.currentVersion, versions.first())
        val entry = AppChangelog.ENTRIES.first()
        assertEquals("2027-01-01", entry.date)
        assertTrue(entry.title.isNotBlank())
        assertTrue("항목이 비어 있으면 안 됩니다", entry.items.isNotEmpty())
        // 지난 버전 표기 · 내역 · 숫자 10 이 남아 있지 않아야 합니다.
        for (e in AppChangelog.ENTRIES) {
            for (text in listOf(e.version, e.date, e.title) + e.items) {
                for (old in listOf("1.1", "1.2", "1.3")) {
                    assertFalse("업데이트 내역에 지난 버전 표기가 남아 있으면 안 됩니다: $text", text.contains(old))
                }
                assertFalse("업데이트 내역에 숫자 10 이 남아 있으면 안 됩니다: $text", text.contains("10"))
            }
        }
        assertEquals("2027-01-01", AppChangelog.buildDate)
        assertEquals("맥스 (Max)", AppChangelog.DEVELOPER)
        assertTrue(AppChangelog.USAGE_NOTICE.contains("비상업적"))
    }
}

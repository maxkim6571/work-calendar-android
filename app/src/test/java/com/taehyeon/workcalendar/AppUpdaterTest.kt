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
        assertTrue(AppUpdater.compareVersions("1.2.10", "1.2.9") > 0)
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
    fun changelog_listsCurrentThroughFirstVersion() {
        val versions = AppChangelog.ENTRIES.map { it.version }
        assertEquals(AppChangelog.currentVersion, versions.first())
        assertEquals("1.3.9", versions.first())
        assertEquals("1.0.0", versions.last())
        assertEquals(
            listOf("1.3.9", "1.3.8", "1.3.7", "1.3.6", "1.3.5", "1.3.4", "1.3.3", "1.3.2", "1.3.1", "1.3.0", "1.2.9", "1.2.8", "1.2.7", "1.2.6", "1.2.5", "1.2.4", "1.2.3", "1.2.2", "1.2.1", "1.2.0", "1.1.1", "1.1.0", "1.0.0"),
            versions
        )
        for (entry in AppChangelog.ENTRIES) {
            val expectedDate = if (entry.version == "1.3.9") "2027-01-01" else if (entry.version == "1.3.8" || entry.version == "1.3.7" || entry.version == "1.3.6" || entry.version == "1.3.5" || entry.version == "1.3.4" || entry.version == "1.3.3" || entry.version == "1.3.2" || entry.version == "1.3.1" || entry.version == "1.3.0" || entry.version == "1.2.9" || entry.version == "1.2.8") "2026-12-31" else "2026-12-30"
            assertEquals(expectedDate, entry.date)
            assertTrue("${entry.version}: 항목이 비어 있으면 안 됩니다", entry.items.isNotEmpty())
        }
        assertEquals("2027-01-01", AppChangelog.buildDate)
        assertEquals("맥스 (Max)", AppChangelog.DEVELOPER)
        assertTrue(AppChangelog.USAGE_NOTICE.contains("비상업적"))
    }
}

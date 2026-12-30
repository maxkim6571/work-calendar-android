package com.taehyeon.workcalendar

import java.net.URLEncoder

/**
 * v1.2.7 무료 · 무서버 피드백 · 개선 건의 (순수 Kotlin — JVM 단위 테스트 대상).
 *
 * - GitHub 계정이 있으면 GitHub Issues(new) 페이지를 브라우저로 열어 바로 작성합니다.
 * - 계정이 없으면 카톡용 문구로 복사해 맥스님께 붙여넣어 보낼 수 있습니다.
 * - 절대 토큰을 넣지 않고, 사용자의 개인 일정 · 동료 실명 · 메모 내용은 자동 첨부하지 않습니다.
 *   (본문에는 사용자가 직접 쓴 내용 + 앱 버전 + 기기/OS 정보만 들어갑니다.)
 */
object FeedbackHelper {

    const val GITHUB_OWNER = "maxkim6571"
    const val GITHUB_REPO = "work-calendar-android"
    const val ISSUE_NEW_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/issues/new"

    const val CATEGORY_BUG = "버그 신고"
    const val CATEGORY_IDEA = "개선 아이디어"
    const val CATEGORY_OTHER = "기타"
    val CATEGORIES = listOf(CATEGORY_BUG, CATEGORY_IDEA, CATEGORY_OTHER)

    const val MAX_CONTENT_LENGTH = 2000

    data class Payload(
        val category: String,
        val title: String,
        val body: String,
        val gitHubUrl: String,
        val clipboardText: String
    )

    /** 내용이 비어 있으면 null. */
    fun build(category: String, content: String, version: String, deviceInfo: String): Payload? {
        val clean = content.trim().take(MAX_CONTENT_LENGTH)
        if (clean.isEmpty()) return null
        val cat = if (CATEGORIES.contains(category)) category else CATEGORY_IDEA
        val ver = if (version.startsWith("v")) version else "v$version"

        val firstLine = clean.lineSequence().firstOrNull()?.trim().orEmpty().take(50)
        val title = "[$cat] $firstLine"

        val body = buildString {
            append(clean)
            append("\n\n---\n")
            append("- 앱 버전: $ver\n")
            append("- 기기/OS: ${deviceInfo.trim().ifBlank { "알 수 없음" }}\n")
            append("- 카테고리: $cat")
        }
        val url = "$ISSUE_NEW_URL?title=${encode(title)}&body=${encode(body)}"
        val clip = "[근무 달력 $ver 피드백 · $cat]\n$clean"
        return Payload(cat, title, body, url, clip)
    }

    /** URL 쿼리용 인코딩 (+는 공백 %20으로). */
    fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}

package com.taehyeon.workcalendar

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** 링크 가져오기에서 사용자에게 그대로 보여 줄 한국어 안내를 담은 예외 */
class ImportLinkException(message: String) : Exception(message)

/**
 * 붙여넣은 링크를 다운로드용 URL로 정리합니다.
 *  - 일반 http/https 링크는 그대로 사용
 *  - 구글 시트 공유 링크(`/spreadsheets/d/{ID}/...`)는 `/export?format=xlsx`로 자동 변환
 *  - 스킴이 없는 링크(`docs.google.com/...`)는 `https://`를 붙임
 */
object ImportLinkResolver {
    const val RESTRICTED_LINK_MESSAGE =
        "회사 로그인이나 다운로드 제한이 걸린 링크라 직접 받을 수 없어요.\n엑셀에서 [공유 → 복사본 보내기 → 근무 달력]을 이용해 주세요!"

    private val GOOGLE_SHEETS =
        Regex("^https?://docs\\.google\\.com/spreadsheets/d/([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)

    fun resolve(raw: String): String? {
        var s = raw.trim()
        if (s.isEmpty()) return null
        if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) {
            if (s.contains("://")) return null
            if (!s.contains(".") || s.contains(" ")) return null
            s = "https://$s"
        }
        val gs = GOOGLE_SHEETS.find(s)
        if (gs != null) {
            val id = gs.groupValues[1]
            if (s.contains("/export", true) || s.contains("/gviz/", true)) return s
            return "https://docs.google.com/spreadsheets/d/$id/export?format=xlsx"
        }
        return s
    }
}

/** 링크에서 파일(엑셀 .xlsx / JSON)을 내려받습니다. Android 내장 HttpURLConnection만 사용합니다. */
object ImportDownloader {
    private const val MAX_BYTES = 30 * 1024 * 1024
    private const val MAX_REDIRECTS = 6

    class Payload(val bytes: ByteArray, val contentType: String, val finalUrl: String)

    fun looksLikeZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    fun looksLikeJson(bytes: ByteArray): Boolean {
        for (b in bytes) {
            val c = b.toInt().toChar()
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '\uFEFF') continue
            return c == '{' || c == '['
        }
        return false
    }

    fun looksLikeHtml(bytes: ByteArray): Boolean {
        val head = String(bytes, 0, minOf(bytes.size, 2048), Charsets.UTF_8).trim().lowercase(Locale.US)
        if (head.startsWith("<!doctype html") || head.startsWith("<html")) return true
        return head.contains("login.microsoftonline.com")
    }

    fun download(rawUrl: String): Payload {
        var current = rawUrl
        var redirects = 0
        while (true) {
            val conn: HttpURLConnection = try {
                URL(current).openConnection() as HttpURLConnection
            } catch (e: Exception) {
                throw ImportLinkException("링크 주소를 열 수 없어요. 주소가 올바른지 확인해 주세요.\n($current)")
            }
            try {
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.instanceFollowRedirects = false
                conn.requestMethod = "GET"
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) WorkCalendar/1.3.8")
                conn.setRequestProperty(
                    "Accept",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet, application/json, */*"
                )
                val code = conn.responseCode
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    val loc = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (loc.isNullOrBlank()) throw ImportLinkException("링크가 다른 곳으로 이동했는데 주소를 알 수 없어요.")
                    if (redirects >= MAX_REDIRECTS) throw ImportLinkException("링크가 너무 여러 번 이동해 멈췄어요.")
                    redirects++
                    current = if (loc.startsWith("http://", true) || loc.startsWith("https://", true)) {
                        loc
                    } else {
                        URL(URL(current), loc).toString()
                    }
                    continue
                }
                if (code == 401 || code == 403) {
                    conn.disconnect()
                    throw ImportLinkException(ImportLinkResolver.RESTRICTED_LINK_MESSAGE)
                }
                if (code < 200 || code >= 300) {
                    conn.disconnect()
                    throw ImportLinkException(
                        "링크에서 파일을 받지 못했어요 (HTTP $code).\n" +
                            "링크가 누구나 열 수 있게 공유되어 있는지 확인해 주세요."
                    )
                }
                val contentType = conn.contentType.orEmpty()
                val bytes = conn.inputStream.use { readLimited(it, MAX_BYTES) }
                val finalUrl = current
                conn.disconnect()
                if (looksLikeHtml(bytes) || contentType.lowercase(Locale.US).contains("text/html")) {
                    throw ImportLinkException(ImportLinkResolver.RESTRICTED_LINK_MESSAGE)
                }
                if (bytes.isEmpty()) throw ImportLinkException("링크에서 받은 파일이 비어 있어요.")
                return Payload(bytes, contentType, finalUrl)
            } catch (e: ImportLinkException) {
                throw e
            } catch (e: IOException) {
                try {
                    conn.disconnect()
                } catch (_: Exception) {
                }
                throw ImportLinkException(
                    "링크에서 파일을 받지 못했어요. 인터넷 연결을 확인해 주세요.\n(${e.message ?: e.javaClass.simpleName})"
                )
            }
        }
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw ImportLinkException("파일이 너무 커요 (최대 30MB).")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

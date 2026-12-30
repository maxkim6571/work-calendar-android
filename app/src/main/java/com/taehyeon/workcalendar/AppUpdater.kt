package com.taehyeon.workcalendar

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * GitHub Releases 기반 인앱 자동 업데이트 (v1.2.4).
 *
 *  1. `releases/latest` API로 최신 릴리즈 정보(tag_name · name · body · published_at · .apk 에셋)를 읽습니다.
 *  2. tag_name(v1.2.4 → 1.2.4)을 [BuildConfig.VERSION_NAME]과 시맨틱 버전 비교합니다.
 *  3. 새 버전이 있으면 .apk 에셋을 `cacheDir/updates/work-calendar-latest.apk`로 스트리밍 다운로드합니다.
 *  4. 안드로이드 8.0+(API 26+)에서 '알 수 없는 앱 설치' 권한을 확인하고,
 *     허용돼 있으면 FileProvider URI + ACTION_VIEW 로 시스템 설치 창을 띄웁니다.
 *
 * 네트워크/설치 동작은 호출하는 쪽(MainActivity)에서 백그라운드 스레드로 실행합니다.
 */
object AppUpdater {

    const val GITHUB_OWNER = "maxkim6571"
    const val GITHUB_REPO = "work-calendar-android"
    const val RELEASES_PAGE = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val APK_MIME = "application/vnd.android.package-archive"

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val UPDATE_DIR = "updates"
    private const val UPDATE_FILE = "work-calendar-latest.apk"

    /** GitHub Releases `releases/latest` 응답에서 뽑은 정보. */
    data class ReleaseInfo(
        val tagName: String,
        val version: String,
        val title: String,
        val notes: String,
        val publishedAt: String,
        val publishedDate: String,
        val apkUrl: String?,
        val apkName: String?,
        val apkSize: Long
    )

    /** "v1.2.4" → "1.2.4" 처럼 앞의 v/V 와 공백을 떼어 냅니다. */
    fun normalizeVersion(raw: String?): String {
        val t = (raw ?: "").trim()
        return if (t.startsWith("v", ignoreCase = true)) t.substring(1).trim() else t
    }

    private fun versionParts(raw: String?): List<Int> =
        normalizeVersion(raw)
            .substringBefore('-')
            .substringBefore('+')
            .trim()
            .split('.')
            .map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

    /**
     * 시맨틱 버전 비교.
     *  - a > b 이면 양수, a == b 이면 0, a < b 이면 음수.
     *  - 앞의 v 유무, 자리 수 차이(1.3 == 1.3.0), -beta 같은 접미사는 무시합니다.
     */
    fun compareVersions(a: String?, b: String?): Int {
        val pa = versionParts(a)
        val pb = versionParts(b)
        val n = maxOf(pa.size, pb.size, 1)
        for (i in 0 until n) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return if (x > y) 1 else -1
        }
        return 0
    }

    /** latest 가 current 보다 새 버전인지. */
    fun isNewerVersion(latest: String?, current: String?): Boolean =
        compareVersions(latest, current) > 0

    /** GitHub의 published_at(UTC ISO-8601)을 한국 시간(Asia/Seoul) 기준 날짜 yyyy-MM-dd 로 바꿉니다. */
    fun formatPublishedDate(iso: String?): String {
        val raw = (iso ?: "").trim()
        if (raw.isEmpty()) return ""
        return try {
            OffsetDateTime.parse(raw)
                .atZoneSameInstant(ZoneId.of("Asia/Seoul"))
                .toLocalDate()
                .toString()
        } catch (e: Exception) {
            if (raw.length >= 10) raw.substring(0, 10) else raw
        }
    }

    /** `releases/latest` JSON 문자열을 [ReleaseInfo]로 파싱합니다. tag_name이 없으면 null. */
    fun parseReleaseJson(json: String): ReleaseInfo? {
        val o = JSONObject(json)
        val tag = o.optString("tag_name", "").trim()
        if (tag.isEmpty()) return null
        val assets = o.optJSONArray("assets")
        var apkUrl: String? = null
        var apkName: String? = null
        var apkSize = 0L
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name", "")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    val url = a.optString("browser_download_url", "").trim()
                    apkName = name
                    apkSize = a.optLong("size", 0L)
                    if (url.isNotEmpty()) {
                        apkUrl = url
                        break
                    }
                }
            }
        }
        val publishedAt = o.optString("published_at", "").trim()
        return ReleaseInfo(
            tagName = tag,
            version = normalizeVersion(tag),
            title = o.optString("name", "").trim().ifBlank { tag },
            notes = o.optString("body", "").trim(),
            publishedAt = publishedAt,
            publishedDate = formatPublishedDate(publishedAt),
            apkUrl = apkUrl,
            apkName = apkName,
            apkSize = apkSize
        )
    }

    /** GitHub Releases `releases/latest` API 호출. 실패 시 IOException. */
    @Throws(IOException::class)
    fun fetchLatestRelease(): ReleaseInfo {
        val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "WorkCalendar/${BuildConfig.VERSION_NAME}")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("GitHub Releases 응답 오류 (HTTP $code)")
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseReleaseJson(text) ?: throw IOException("릴리즈 정보를 읽을 수 없어요.")
        } finally {
            conn.disconnect()
        }
    }

    /**
     * APK를 `cacheDir/updates/work-calendar-latest.apk` 로 스트리밍 다운로드합니다.
     * 진행률(0~100)은 [onProgress] 콜백으로 알려 줍니다. (호출 스레드에서 실행)
     */
    @Throws(IOException::class)
    fun downloadApk(context: Context, apkUrl: String, onProgress: (Int) -> Unit): File {
        val dir = File(context.cacheDir, UPDATE_DIR)
        if (!dir.exists()) dir.mkdirs()
        val dest = File(dir, UPDATE_FILE)
        val tmp = File(dir, "$UPDATE_FILE.part")
        val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/octet-stream")
            setRequestProperty("User-Agent", "WorkCalendar/${BuildConfig.VERSION_NAME}")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("APK 다운로드 실패 (HTTP $code)")
            val total = conn.contentLengthLong
            var done = 0L
            var lastPct = -1
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = ((done * 100) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
            if (tmp.length() <= 0L) throw IOException("내려받은 파일이 비어 있어요.")
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            onProgress(100)
            return dest
        } finally {
            conn.disconnect()
        }
    }

    /** 안드로이드 8.0(API 26)+ 에서 '알 수 없는 앱 설치' 권한이 허용됐는지. */
    fun canInstallPackages(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** 이 앱 전용 '알 수 없는 앱 설치' 설정 화면으로 이동합니다. */
    fun openInstallPermissionSettings(context: Context) {
        val pkgUri = Uri.parse("package:${context.packageName}")
        val intents = listOf(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
        )
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (e: Exception) {
                // 다음 대체 화면을 시도합니다.
            }
        }
    }

    /** FileProvider URI로 시스템 설치 창(ACTION_VIEW)을 실행합니다. */
    @Throws(Exception::class)
    fun installApk(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / 1024.0 / 1024.0
        return String.format(Locale.US, "%.1f MB", mb)
    }

    /** 새 버전 다이얼로그 본문 — 버전 · 배포 날짜 · 용량 · 릴리즈 노트. */
    fun buildUpdateMessage(rel: ReleaseInfo): String {
        val sb = StringBuilder()
        sb.append("새 버전 v${rel.version}이 나왔어요!\n")
        sb.append("현재 버전: v${BuildConfig.VERSION_NAME}")
        if (rel.publishedDate.isNotBlank()) sb.append("\n배포 날짜: ${rel.publishedDate}")
        val size = formatSize(rel.apkSize)
        if (size.isNotBlank()) sb.append("\n용량: $size")
        if (rel.notes.isNotBlank()) {
            sb.append("\n\n[업데이트 내용]\n")
            sb.append(rel.notes.take(2000))
        }
        if (rel.apkUrl == null) sb.append("\n\n이 릴리즈에는 설치할 APK 파일이 없어요.")
        return sb.toString()
    }

    fun buildUpToDateMessage(current: String = BuildConfig.VERSION_NAME): String =
        "최신 버전이에요! (v$current)"
}

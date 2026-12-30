package com.taehyeon.workcalendar

import android.content.Context

/**
 * 앱 설정(SharedPreferences) — 구글 캘린더 연동 설정만 보관합니다.
 *
 * - calendarIds: 구글 캘린더 연동에서 동기화할 캘린더 ID 집합.
 * - overwriteEdited: 캘린더 동기화가 앱에서 직접 수정한 날도 덮어쓸지 여부(기본 false = 보존).
 * - seedCleared: "빈 달력으로 시작"을 눌러 내장 시드를 비운 상태인지(새로고침 ↻이 시드를 다시 채우지 않게).
 * - lastCalendarSync / lastCalendarSyncNote: 마지막 동기화 시각과 결과 요약.
 */
class UserPrefs private constructor(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    /** 엑셀(.xlsx)에서 내 행을 찾을 이름 · 동료 목록의 '(나)' 표시에 쓰는 이름 (기본 빈 값). */
    var myName: String
        get() = prefs.getString(KEY_MY_NAME, "")?.trim().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_MY_NAME, value.trim()).apply()
        }

    var overwriteEdited: Boolean
        get() = prefs.getBoolean(KEY_OVERWRITE_EDITED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_OVERWRITE_EDITED, value).apply()
        }

    var seedCleared: Boolean
        get() = prefs.getBoolean(KEY_SEED_CLEARED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SEED_CLEARED, value).apply()
        }

    var lastExcelUrl: String
        get() = prefs.getString(KEY_LAST_EXCEL_URL, "")?.orEmpty().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_LAST_EXCEL_URL, value).apply()
        }

    var lastCalendarSync: String
        get() = prefs.getString(KEY_LAST_SYNC, "")?.orEmpty().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_LAST_SYNC, value).apply()
        }

    var lastCalendarSyncNote: String
        get() = prefs.getString(KEY_LAST_SYNC_NOTE, "")?.orEmpty().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_LAST_SYNC_NOTE, value).apply()
        }

    // ── v1.2.7 달력 배경 설정 ──
    /** "ikea"(기본 IKEA 워터마크) / "none"(순백) / "photo"(내 사진) */
    var bgMode: String
        get() = BackgroundSettings.normalizeMode(prefs.getString(KEY_BG_MODE, BackgroundSettings.MODE_IKEA))
        set(value) {
            prefs.edit().putString(KEY_BG_MODE, BackgroundSettings.normalizeMode(value)).apply()
        }

    /** 투명도(정수 %, 5~40). 기본 10, 내 사진 선택 시 15. */
    var bgOpacity: Int
        get() = BackgroundSettings.clampOpacity(prefs.getInt(KEY_BG_OPACITY, BackgroundSettings.DEFAULT_OPACITY))
        set(value) {
            prefs.edit().putInt(KEY_BG_OPACITY, BackgroundSettings.clampOpacity(value)).apply()
        }

    fun calendarIds(): Set<Long> {
        val raw = prefs.getStringSet(KEY_CALENDAR_IDS, emptySet()) ?: emptySet()
        return raw.mapNotNull { it.toLongOrNull() }.toSet()
    }

    fun setCalendarIds(ids: Set<Long>) {
        prefs.edit()
            .putStringSet(KEY_CALENDAR_IDS, ids.map { it.toString() }.toSet())
            .apply()
    }

    // ── v1.2.3 구분별 색상 프리셋 · 표시 이름 설정 ──
    /** 선택한 색상 프리셋 id(없으면 null = 기본색). 키는 내부 타입("TPR근무" 등) 그대로. */
    fun customKindPreset(type: String): String? =
        prefs.getString(KEY_CUSTOM_COLOR_PREFIX + type, null)

    fun setCustomKindPreset(type: String, presetId: String?) {
        val e = prefs.edit()
        if (presetId.isNullOrBlank()) {
            e.remove(KEY_CUSTOM_COLOR_PREFIX + type)
        } else {
            e.putString(KEY_CUSTOM_COLOR_PREFIX + type, presetId)
        }
        e.apply()
    }

    /** 사용자가 바꾼 표시 이름(없으면 null = 기본 타입 키 그대로). */
    fun customKindLabel(type: String): String? =
        prefs.getString(KEY_CUSTOM_LABEL_PREFIX + type, null)

    fun setCustomKindLabel(type: String, label: String?) {
        val cleaned = label?.trim().orEmpty()
        val e = prefs.edit()
        if (cleaned.isEmpty() || cleaned == type) {
            e.remove(KEY_CUSTOM_LABEL_PREFIX + type)
        } else {
            e.putString(KEY_CUSTOM_LABEL_PREFIX + type, cleaned.take(MAX_LABEL_LENGTH))
        }
        e.apply()
    }

    fun calendarSyncStatusText(): String {
        val stamp = lastCalendarSync
        val note = lastCalendarSyncNote
        if (stamp.isBlank() && note.isBlank()) return ""
        return if (stamp.isNotBlank()) {
            if (note.isNotBlank()) "마지막 캘린더 동기화 $stamp · $note" else "마지막 캘린더 동기화 $stamp"
        } else note
    }

    companion object {
        const val PREF_NAME = "work_calendar_prefs"
        private const val KEY_CALENDAR_IDS = "calendarIds"
        private const val KEY_MY_NAME = "myName"
        private const val KEY_SEED_CLEARED = "seedCleared"
        private const val KEY_OVERWRITE_EDITED = "overwriteEdited"
        private const val KEY_LAST_SYNC = "lastCalendarSync"
        private const val KEY_LAST_SYNC_NOTE = "lastCalendarSyncNote"
        private const val KEY_LAST_EXCEL_URL = "lastExcelUrl"
        private const val KEY_BG_MODE = "bgMode"
        private const val KEY_BG_OPACITY = "bgOpacity"
        private const val KEY_CUSTOM_COLOR_PREFIX = "customColor_"
        private const val KEY_CUSTOM_LABEL_PREFIX = "customLabel_"
        const val MAX_LABEL_LENGTH = 12

        @Volatile
        private var instance: UserPrefs? = null

        fun get(context: Context): UserPrefs {
            return instance ?: synchronized(this) {
                instance ?: UserPrefs(context.applicationContext).also { instance = it }
            }
        }
    }
}

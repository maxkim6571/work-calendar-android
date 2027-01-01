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

    // ── v1.0.2: 마지막으로 가져온 엑셀의 이름 명단(내 이름 선택 팝업용) ──
    /** 마지막으로 가져온 엑셀의 얼리(E) 제외 이름 목록. 직접 입력 없이 이 목록에서만 고를 수 있습니다. */
    var knownNames: List<String>
        get() = NameRoster.decode(prefs.getString(KEY_KNOWN_NAMES, ""))
        set(value) {
            prefs.edit().putString(KEY_KNOWN_NAMES, NameRoster.encode(value)).apply()
        }

    /** 마지막으로 가져온 엑셀에서 얼리(E) 근무로 판별된 이름들 — 선택 목록 안전 필터용. */
    var earlyNames: List<String>
        get() = NameRoster.decode(prefs.getString(KEY_EARLY_NAMES, ""))
        set(value) {
            prefs.edit().putString(KEY_EARLY_NAMES, NameRoster.encode(value)).apply()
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
    /** "pattern"(기본 달력 워터마크) / "none"(순백) / "photo"(내 사진) */
    var bgMode: String
        get() = BackgroundSettings.normalizeMode(prefs.getString(KEY_BG_MODE, BackgroundSettings.MODE_PATTERN))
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

    // ── v1.2.8 인앱 자동 출근 알람 ──
    /** 출근 알람 ON/OFF (기본 OFF — 켜기 전까지는 알람이 울리지 않습니다). */
    var commuteAlarmEnabled: Boolean
        get() = prefs.getBoolean(KEY_COMMUTE_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_COMMUTE_ENABLED, value).apply()
        }

    /** 11:30 출근 알람 목록 (각 알람마다 개별 ON/OFF). 저장 시 "HH:mm=1/0" 형식으로 정규화합니다. */
    var commuteAlarms1130: List<CommuteAlarmTime>
        get() = CommuteAlarmLogic.parseAlarms(
            prefs.getString(KEY_COMMUTE_TIMES_1130, CommuteAlarmLogic.DEFAULT_TIMES_1130_TEXT)
        )
        set(value) {
            prefs.edit().putString(KEY_COMMUTE_TIMES_1130, CommuteAlarmLogic.encodeAlarms(value)).apply()
        }

    /** 12:30 출근 알람 목록 (각 알람마다 개별 ON/OFF). */
    var commuteAlarms1230: List<CommuteAlarmTime>
        get() = CommuteAlarmLogic.parseAlarms(
            prefs.getString(KEY_COMMUTE_TIMES_1230, CommuteAlarmLogic.DEFAULT_TIMES_1230_TEXT)
        )
        set(value) {
            prefs.edit().putString(KEY_COMMUTE_TIMES_1230, CommuteAlarmLogic.encodeAlarms(value)).apply()
        }

    /** 다음 알람 건너뛰기 기준 시각(epoch millis). 이 시각 이하의 알람을 건너뜁니다. 0이면 없음. */
    var commuteAlarmSkipThroughMillis: Long
        get() = prefs.getLong(KEY_COMMUTE_SKIP_THROUGH, 0L)
        set(value) {
            prefs.edit().putLong(KEY_COMMUTE_SKIP_THROUGH, value).apply()
        }

    /** 선택한 알람음 모드: default / custom / silent */
    var commuteAlarmSoundMode: String
        get() = CommuteAlarmSoundPolicy.normalizeMode(prefs.getString(KEY_COMMUTE_SOUND_MODE, CommuteAlarmSoundPolicy.MODE_DEFAULT))
        set(value) {
            prefs.edit().putString(KEY_COMMUTE_SOUND_MODE, CommuteAlarmSoundPolicy.normalizeMode(value)).apply()
        }

    var commuteAlarmSoundUri: String
        get() = prefs.getString(KEY_COMMUTE_SOUND_URI, "")?.trim().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_COMMUTE_SOUND_URI, value.trim()).apply()
        }

    var commuteAlarmSoundTitle: String
        get() = prefs.getString(KEY_COMMUTE_SOUND_TITLE, CommuteAlarmSoundPolicy.DEFAULT_TITLE)?.trim().orEmpty()
            .ifEmpty { CommuteAlarmSoundPolicy.DEFAULT_TITLE }
        set(value) {
            prefs.edit().putString(KEY_COMMUTE_SOUND_TITLE, value.trim()).apply()
        }

    /** 진동 ON/OFF (기본 ON). */
    var commuteAlarmVibrate: Boolean
        get() = prefs.getBoolean(KEY_COMMUTE_VIBRATE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_COMMUTE_VIBRATE, value).apply()
        }

    /** 마지막으로 예약한 다음 알람 상태 (설정 화면 · 디버그 확인용). */
    var commuteNextAtMillis: Long
        get() = prefs.getLong(KEY_COMMUTE_NEXT_AT, 0L)
        set(value) {
            prefs.edit().putLong(KEY_COMMUTE_NEXT_AT, value).apply()
        }

    var commuteNextDate: String
        get() = prefs.getString(KEY_COMMUTE_NEXT_DATE, "")?.orEmpty().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_COMMUTE_NEXT_DATE, value).apply()
        }

    var commuteNextTime: String
        get() = prefs.getString(KEY_COMMUTE_NEXT_TIME, "")?.orEmpty().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_COMMUTE_NEXT_TIME, value).apply()
        }

    var commuteNextLabel: String
        get() = prefs.getString(KEY_COMMUTE_NEXT_LABEL, "")?.orEmpty().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_COMMUTE_NEXT_LABEL, value).apply()
        }

    var commuteNextExact: Boolean
        get() = prefs.getBoolean(KEY_COMMUTE_NEXT_EXACT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_COMMUTE_NEXT_EXACT, value).apply()
        }

    // ── v1.3.8 별도 알람(반복 · 1회성) — 기본값은 빈 목록(자동으로 울리는 별도 알람 없음) ──

    /** 별도 알람 목록. 저장은 JSON 문자열, 읽을 때 형식이 깨져 있어도 예외 없이 유효 항목만 돌려줍니다. */
    var customAlarms: List<CustomAlarm>
        get() = CustomAlarmLogic.parseJson(prefs.getString(KEY_CUSTOM_ALARMS, ""))
        set(value) {
            prefs.edit().putString(KEY_CUSTOM_ALARMS, CustomAlarmLogic.encodeJson(value)).apply()
        }

    /** 현재 알람 매니저에 예약해 둔 별도 알람 id 목록 (취소 · 재예약용). */
    var customAlarmScheduledIds: Set<Int>
        get() = prefs.getString(KEY_CUSTOM_SCHEDULED_IDS, "")
            .orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        set(value) {
            prefs.edit().putString(KEY_CUSTOM_SCHEDULED_IDS, value.sorted().joinToString(",")).apply()
        }

    /** 저장된 출근 알람 설정을 정리된 [CommuteAlarmSettings]로 읽어 옵니다. */
    fun commuteAlarmSettings(): CommuteAlarmSettings {
        val base = CommuteAlarmSettings(
            enabled = commuteAlarmEnabled,
            times1130 = commuteAlarms1130,
            times1230 = commuteAlarms1230,
            soundMode = commuteAlarmSoundMode,
            soundUri = commuteAlarmSoundUri,
            soundTitle = commuteAlarmSoundTitle,
            vibrate = commuteAlarmVibrate,
            skipThroughMillis = commuteAlarmSkipThroughMillis
        )
        return CommuteAlarmSoundPolicy.withSound(base, base.soundMode, base.soundUri, base.soundTitle)
    }

    /** 출근 알람 설정을 저장합니다. 알람음 URI · 제목도 함께 저장됩니다. */
    fun saveCommuteAlarmSettings(settings: CommuteAlarmSettings) {
        val clean = CommuteAlarmSoundPolicy.withSound(settings, settings.soundMode, settings.soundUri, settings.soundTitle)
        prefs.edit()
            .putBoolean(KEY_COMMUTE_ENABLED, clean.enabled)
            .putString(KEY_COMMUTE_TIMES_1130, CommuteAlarmLogic.encodeAlarms(clean.times1130))
            .putString(KEY_COMMUTE_TIMES_1230, CommuteAlarmLogic.encodeAlarms(clean.times1230))
            .putString(KEY_COMMUTE_SOUND_MODE, clean.soundMode)
            .putString(KEY_COMMUTE_SOUND_URI, clean.soundUri)
            .putString(KEY_COMMUTE_SOUND_TITLE, clean.soundTitle)
            .putBoolean(KEY_COMMUTE_VIBRATE, clean.vibrate)
            .putLong(KEY_COMMUTE_SKIP_THROUGH, clean.skipThroughMillis)
            .apply()
    }

    /** 마지막으로 예약한 다음 알람 상태를 저장합니다. null 이면 예약 없음으로 지웁니다. */
    fun saveCommuteNextAlarm(next: NextCommuteAlarm?, exact: Boolean) {
        val e = prefs.edit().putBoolean(KEY_COMMUTE_NEXT_EXACT, exact)
        if (next == null) {
            e.putLong(KEY_COMMUTE_NEXT_AT, 0L)
                .putString(KEY_COMMUTE_NEXT_DATE, "")
                .putString(KEY_COMMUTE_NEXT_TIME, "")
                .putString(KEY_COMMUTE_NEXT_LABEL, "")
        } else {
            e.putLong(KEY_COMMUTE_NEXT_AT, next.triggerAtMillis)
                .putString(KEY_COMMUTE_NEXT_DATE, next.date.toString())
                .putString(KEY_COMMUTE_NEXT_TIME, next.time)
                .putString(KEY_COMMUTE_NEXT_LABEL, next.label)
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
        private const val KEY_KNOWN_NAMES = "knownNamesJson"
        private const val KEY_EARLY_NAMES = "earlyNamesJson"
        private const val KEY_SEED_CLEARED = "seedCleared"
        private const val KEY_OVERWRITE_EDITED = "overwriteEdited"
        private const val KEY_LAST_SYNC = "lastCalendarSync"
        private const val KEY_LAST_SYNC_NOTE = "lastCalendarSyncNote"
        private const val KEY_LAST_EXCEL_URL = "lastExcelUrl"
        private const val KEY_BG_MODE = "bgMode"
        private const val KEY_BG_OPACITY = "bgOpacity"
        private const val KEY_CUSTOM_COLOR_PREFIX = "customColor_"
        private const val KEY_CUSTOM_LABEL_PREFIX = "customLabel_"
        // v1.2.8 출근 알람 설정
        private const val KEY_COMMUTE_ENABLED = "commuteAlarmEnabled"
        private const val KEY_COMMUTE_TIMES_1130 = "commuteAlarmTimes1130"
        private const val KEY_COMMUTE_TIMES_1230 = "commuteAlarmTimes1230"
        private const val KEY_COMMUTE_SOUND_MODE = "commuteAlarmSoundMode"
        private const val KEY_COMMUTE_SOUND_URI = "commuteAlarmSoundUri"
        private const val KEY_COMMUTE_SOUND_TITLE = "commuteAlarmSoundTitle"
        private const val KEY_COMMUTE_VIBRATE = "commuteAlarmVibrate"
        private const val KEY_COMMUTE_NEXT_AT = "commuteNextAtMillis"
        private const val KEY_COMMUTE_NEXT_DATE = "commuteNextDate"
        private const val KEY_COMMUTE_NEXT_TIME = "commuteNextTime"
        private const val KEY_COMMUTE_NEXT_LABEL = "commuteNextLabel"
        private const val KEY_COMMUTE_NEXT_EXACT = "commuteNextExact"
        private const val KEY_COMMUTE_SKIP_THROUGH = "commuteAlarmSkipThroughMillis"
        // v1.3.8 별도 알람
        private const val KEY_CUSTOM_ALARMS = "customAlarmsJson"
        private const val KEY_CUSTOM_SCHEDULED_IDS = "customAlarmScheduledIds"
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

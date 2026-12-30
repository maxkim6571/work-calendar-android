package com.taehyeon.workcalendar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * 새로고침 시 근무·OFF 일정을 외부 소스에서 읽어오는 확장 지점.
 */
interface CalendarSyncSource {
    val sourceName: String

    @Throws(Exception::class)
    fun fetchShifts(context: Context, from: LocalDate, to: LocalDate): Map<String, DayInfo>
}

/** 기기에 등록된 캘린더 한 개 (설정 시트 목록 표시용) */
data class DeviceCalendar(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val color: Int,
    val visible: Boolean,
    val accessLevel: Int
) {
    val isGoogle: Boolean
        get() = accountType.contains("google", ignoreCase = true) ||
            accountName.contains("gmail.com", ignoreCase = true)
}

/**
 * 제목 파싱 규칙 (순수 함수 — Android 의존 없음).
 *
 * 근무·휴무 관련 키워드가 들어간 일정만 인식하고, 치과·생일·저녁 약속 같은
 * 개인 일정은 null을 돌려줍니다.
 *
 *  - 병가                         → 병가
 *  - 연차 / 휴가                   → 연차
 *  - 특근                         → 특근
 *  - TPR                          → TPR근무
 *  - 1층 / FLOOR1                 → 1층근무
 *  - 백룸 / BACKROOM              → 백룸근무
 *  - OFF(영어 단어) / 휴무         → OFF
 *  - 근무 / 스케줄 / Co-worker / SCHEDULE → 근무
 *    (예: "FO Out Co-worker 스케줄", "FO Co-worker 스케줄", "근무")
 */
object CalendarShiftParser {

    private val OFF_WORD = Regex("(?i)(?<![A-Za-z])OFF(?![A-Za-z])")

    /** 같은 날 여러 일정이 있을 때 채택 우선순위(높을수록 우선) */
    val PRIORITY: Map<String, Int> = mapOf(
        "병가" to 90,
        "연차" to 80,
        "특근" to 70,
        "TPR근무" to 60,
        "1층근무" to 55,
        "백룸근무" to 50,
        "근무" to 40,
        "OFF" to 30
    )

    fun classify(title: String?): String? {
        val t = (title ?: "").trim()
        if (t.isEmpty()) return null
        val up = t.uppercase(Locale.KOREA)
        if (t.contains("병가")) return "병가"
        if (t.contains("연차") || t.contains("휴가")) return "연차"
        if (t.contains("특근")) return "특근"
        if (up.contains("TPR")) return "TPR근무"
        if (t.contains("1층") || up.contains("FLOOR1") || up.contains("FLOOR 1")) return "1층근무"
        if (t.contains("백룸") || up.contains("BACKROOM")) return "백룸근무"
        if (OFF_WORD.containsMatchIn(t) || t.contains("휴무")) return "OFF"
        if (t.contains("근무") || t.contains("스케줄") ||
            up.contains("CO-WORKER") || up.contains("COWORKER") || up.contains("SCHEDULE")
        ) return "근무"
        return null
    }

    /** 근무 구분의 표시 시간: 종일 일정이면 "하루종일", 아니면 "HH:mm~HH:mm" */
    fun timeText(kind: String, allDay: Boolean, startMin: Int?, endMin: Int?): String {
        if (kind == "OFF" || kind == "연차" || kind == "병가") return "하루종일"
        if (allDay || startMin == null || endMin == null) return "하루종일"
        return "${fmt(startMin)}~${fmt(endMin)}"
    }

    fun fmt(minutesOfDay: Int): String {
        val m = ((minutesOfDay % 1440) + 1440) % 1440
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60)
    }
}

/** 기기 캘린더(CalendarContract) 읽기 — 별도 OAuth/API 키 없이 폰에 동기화된 캘린더를 읽습니다. */
object CalendarStore {

    private const val TAG = "CalendarStore"

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context.applicationContext, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    /** 기기에 등록된 읽기 가능한 캘린더 목록 */
    fun listCalendars(context: Context): List<DeviceCalendar> {
        if (!hasPermission(context)) return emptyList()
        val out = ArrayList<DeviceCalendar>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        try {
            context.applicationContext.contentResolver
                .query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)
                ?.use { c ->
                    val iId = c.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
                    val iName = c.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                    val iAcc = c.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
                    val iType = c.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_TYPE)
                    val iColor = c.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_COLOR)
                    val iVis = c.getColumnIndexOrThrow(CalendarContract.Calendars.VISIBLE)
                    val iAccLv = c.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
                    while (c.moveToNext()) {
                        val access = c.getInt(iAccLv)
                        if (access < CalendarContract.Calendars.CAL_ACCESS_READ) continue
                        out.add(
                            DeviceCalendar(
                                id = c.getLong(iId),
                                displayName = c.getString(iName)?.trim().orEmpty().ifBlank { "(이름 없는 캘린더)" },
                                accountName = c.getString(iAcc)?.trim().orEmpty(),
                                accountType = c.getString(iType)?.trim().orEmpty(),
                                color = c.getInt(iColor),
                                visible = c.getInt(iVis) != 0,
                                accessLevel = access
                            )
                        )
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "캘린더 목록 조회 실패", e)
        }
        return out.sortedWith(
            compareByDescending<DeviceCalendar> { it.visible }
                .thenByDescending { it.isGoogle }
                .thenBy { it.accountName }
                .thenBy { it.displayName }
        )
    }

    /**
     * 선택한 캘린더들의 [from, to] 기간 일정을 읽어 날짜별 DayInfo로 변환합니다.
     * 근무·휴무 키워드가 없는 개인 일정은 건너뜁니다.
     */
    fun fetchShifts(
        context: Context,
        calendarIds: Set<Long>,
        from: LocalDate,
        to: LocalDate
    ): Map<String, DayInfo> {
        if (!hasPermission(context) || calendarIds.isEmpty()) return emptyMap()
        val zone = ZoneId.systemDefault()
        val beginMs = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(beginMs.toString())
            .appendPath(endMs.toString())
            .build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.START_DAY,
            CalendarContract.Instances.END_DAY
        )
        val selection = CalendarContract.Instances.CALENDAR_ID + " IN (" +
            calendarIds.joinToString(",") { it.toString() } + ")"
        val sort = CalendarContract.Instances.BEGIN + " ASC"

        val chosen = LinkedHashMap<String, Pair<String, String>>() // date -> (kind, time)
        val chosenRank = HashMap<String, Int>()

        try {
            context.applicationContext.contentResolver
                .query(uri, projection, selection, null, sort)?.use { c ->
                    val iCal = c.getColumnIndexOrThrow(CalendarContract.Instances.CALENDAR_ID)
                    val iTitle = c.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
                    val iBegin = c.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
                    val iEnd = c.getColumnIndexOrThrow(CalendarContract.Instances.END)
                    val iAllDay = c.getColumnIndexOrThrow(CalendarContract.Instances.ALL_DAY)
                    val iStartDay = c.getColumnIndexOrThrow(CalendarContract.Instances.START_DAY)
                    val iEndDay = c.getColumnIndexOrThrow(CalendarContract.Instances.END_DAY)
                    while (c.moveToNext()) {
                        if (calendarIds.contains(c.getLong(iCal)).not()) continue
                        val title = c.getString(iTitle)
                        val kind = CalendarShiftParser.classify(title) ?: continue
                        val allDay = c.getInt(iAllDay) != 0
                        val begin = c.getLong(iBegin)
                        val end = c.getLong(iEnd)

                        if (allDay) {
                            // 종일 일정은 START_DAY/END_DAY(율리우스 일)로 날짜 계산 — 시간대 영향 없음
                            val sJulian = c.getInt(iStartDay)
                            val eJulian = c.getInt(iEndDay)
                            val startDate = julianToLocalDate(sJulian)
                            var endDate = julianToLocalDate(eJulian) // exclusive
                            if (!endDate.isAfter(startDate)) endDate = startDate.plusDays(1)
                            var d = startDate
                            while (d.isBefore(endDate) && !d.isAfter(to)) {
                                if (!d.isBefore(from)) {
                                    offer(chosen, chosenRank, d.toString(), kind, CalendarShiftParser.timeText(kind, true, null, null))
                                }
                                d = d.plusDays(1)
                            }
                        } else {
                            val sLdt = Instant.ofEpochMilli(begin).atZone(zone).toLocalDateTime()
                            val eLdt = Instant.ofEpochMilli(end).atZone(zone).toLocalDateTime()
                            val startDate = sLdt.toLocalDate()
                            val endDate = eLdt.toLocalDate()
                            if (startDate.isBefore(from) || startDate.isAfter(to)) continue
                            val startMin = sLdt.hour * 60 + sLdt.minute
                            var endMin = eLdt.hour * 60 + eLdt.minute
                            if (endDate.isAfter(startDate) && endMin == 0) endMin = 24 * 60
                            val time = CalendarShiftParser.timeText(kind, false, startMin, endMin)
                            offer(chosen, chosenRank, startDate.toString(), kind, time)
                            // 휴무·연차류가 종일이 아닌 여러 날 일정으로 잡힌 경우도 각 날짜에 반영
                            if (endDate.isAfter(startDate) &&
                                (kind == "OFF" || kind == "연차" || kind == "병가")
                            ) {
                                var d = startDate.plusDays(1)
                                while (d.isBefore(endDate) && !d.isAfter(to)) {
                                    if (!d.isBefore(from)) offer(chosen, chosenRank, d.toString(), kind, "하루종일")
                                    d = d.plusDays(1)
                                }
                            }
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "인스턴스 조회 실패", e)
        }

        val out = LinkedHashMap<String, DayInfo>()
        for ((ds, pair) in chosen) {
            out[ds] = DayInfo(type = pair.first, time = pair.second)
        }
        return out
    }

    private fun offer(
        chosen: MutableMap<String, Pair<String, String>>,
        chosenRank: MutableMap<String, Int>,
        ds: String,
        kind: String,
        time: String
    ) {
        val priority = CalendarShiftParser.PRIORITY[kind] ?: 0
        // 같은 우선순위면 시간이 명시된(하루종일이 아닌) 일정을 선호
        val rank = priority * 2 + if (time != "하루종일") 1 else 0
        val prev = chosenRank[ds] ?: -1
        if (rank > prev) {
            chosenRank[ds] = rank
            chosen[ds] = kind to time
        }
    }

    /** CalendarContract.START_DAY/END_DAY는 1970-01-01(율리우스일 2440588) 기준 일수 */
    private fun julianToLocalDate(julianDay: Int): LocalDate =
        LocalDate.ofEpochDay(julianDay.toLong() - 2440588L)

    /** 기기 캘린더를 CalendarSyncSource 인터페이스로 노출 */
    fun source(calendarIds: Set<Long>): CalendarSyncSource = object : CalendarSyncSource {
        override val sourceName: String = "기기 캘린더(CalendarContract)"

        override fun fetchShifts(context: Context, from: LocalDate, to: LocalDate): Map<String, DayInfo> =
            CalendarStore.fetchShifts(context, calendarIds, from, to)
    }
}

/**
 * Android 기기 캘린더(CalendarContract) 연동 구현.
 * 예전 뼈대 클래스를 실제 구현으로 교체했습니다. (선택 캘린더 없이 호출하면 빈 결과)
 */
class DeviceCalendarSyncSource(
    private val calendarIds: Set<Long> = emptySet()
) : CalendarSyncSource {
    override val sourceName: String = "기기 캘린더(CalendarContract)"

    override fun fetchShifts(context: Context, from: LocalDate, to: LocalDate): Map<String, DayInfo> =
        CalendarStore.fetchShifts(context, calendarIds, from, to)
}

/** 캘린더 동기화 기간: 지난달 1일 ~ 3개월 뒤 말일 */
object CalendarSyncRange {
    fun from(today: LocalDate): LocalDate = today.withDayOfMonth(1).minusMonths(1)
    fun to(today: LocalDate): LocalDate {
        val end = today.plusMonths(3)
        return end.withDayOfMonth(end.lengthOfMonth())
    }
}

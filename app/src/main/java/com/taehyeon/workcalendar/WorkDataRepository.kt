package com.taehyeon.workcalendar

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 일정 저장소.
 *
 * - 최초 실행 시 assets/schedule.json(내장 90일치, 2026-12-01 ~ 2027-02-28)을
 *   filesDir/schedule_user.json 으로 복사합니다.
 * - 사용자가 수정한 내용은 schedule_user.json에 저장되며, 앱을 다시 열거나 업데이트해도
 *   이전 근무 기록은 그대로 유지됩니다.
 * - 앱을 열 때 자동으로 초기 데이터로 덮어쓰지 않습니다. 새로고침 버튼을 눌렀을 때만
 *   refreshFromSeed()가 "파일에 없는 날짜"만 보충합니다(기존 기록은 절대 덮어쓰지 않음).
 */
class WorkDataRepository private constructor(context: Context) {

    data class RefreshResult(val addedDays: Int, val addedHolidays: Int, val stamp: String)
    data class ImportResult(val updatedDays: Int, val source: String)
    data class ExcelImportResult(
        val days: Int,
        val taskCount: Int,
        val coworkerCount: Int,
        val updatedShifts: Int,
        val preservedProtected: Int
    )
    data class CalendarSyncResult(
        val added: Int,
        val updated: Int,
        val skippedProtected: Int,
        val skippedSame: Int,
        val skippedKeptDetail: Int
    ) {
        val skipped: Int get() = skippedProtected + skippedSame + skippedKeptDetail
        fun summary(): String = "추가 ${added}일 · 갱신 ${updated}일 · 건너뜀 ${skipped}일"
    }

    private val appContext = context.applicationContext
    private val userFile = File(appContext.filesDir, "schedule_user.json")

    private val days = LinkedHashMap<String, DayInfo>()
    private val holidays = LinkedHashMap<String, String>()
    private var firstWorkDate: String = DEFAULT_FIRST_WORK_DATE
    private var manualAccrued: Int? = null
    private var sickAllowance: Int = 10
    private var lastRefresh: String = ""
    private var refreshNote: String = ""
    private var loaded = false

    @Synchronized
    fun ensureLoaded() {
        if (loaded) return
        if (!userFile.exists()) {
            copySeedToUserFile()
        }
        loadFromDisk()
        loaded = true
    }

    private fun readAsset(): JSONObject {
        val text = appContext.assets.open("schedule.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return JSONObject(text)
    }

    private fun copySeedToUserFile() {
        try {
            val seed = readAsset()
            val meta = seed.optJSONObject("meta")
            val out = JSONObject()
            out.put("version", 1)
            out.put(
                "firstWorkDate",
                meta?.optString("firstWorkDate", DEFAULT_FIRST_WORK_DATE)?.ifBlank { DEFAULT_FIRST_WORK_DATE }
                    ?: DEFAULT_FIRST_WORK_DATE
            )
            if (meta != null && meta.has("manualAccrued") && !meta.isNull("manualAccrued")) {
                out.put("manualAccrued", meta.optInt("manualAccrued"))
            }
            out.put("sickAllowance", meta?.optInt("sickAllowance", 10) ?: 10)
            out.put("lastRefresh", meta?.optString("lastRefresh", "") ?: "")
            out.put("refreshNote", meta?.optString("refreshNote", "") ?: "")
            out.put("holidays", seed.optJSONObject("holidays") ?: JSONObject())
            out.put("days", seed.optJSONObject("days") ?: JSONObject())
            userFile.parentFile?.mkdirs()
            userFile.writeText(out.toString(), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "초기 schedule.json 복사 실패", e)
        }
    }

    private fun loadFromDisk() {
        days.clear()
        holidays.clear()
        try {
            val root = JSONObject(userFile.readText(Charsets.UTF_8))
            firstWorkDate = root.optString("firstWorkDate", DEFAULT_FIRST_WORK_DATE).ifBlank { DEFAULT_FIRST_WORK_DATE }
            manualAccrued = if (root.has("manualAccrued") && !root.isNull("manualAccrued")) root.optInt("manualAccrued") else null
            sickAllowance = root.optInt("sickAllowance", 10)
            lastRefresh = root.optString("lastRefresh", "")
            refreshNote = root.optString("refreshNote", "")
            root.optJSONObject("holidays")?.let { parseHolidays(it) }
            root.optJSONObject("days")?.let { obj ->
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val parsed = parseDay(obj.optJSONObject(k))
                    if (parsed != null) days[k] = parsed
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "schedule_user.json 읽기 실패", e)
        }
        if (holidays.isEmpty()) {
            try {
                readAsset().optJSONObject("holidays")?.let { parseHolidays(it) }
            } catch (e: Exception) {
                Log.e(TAG, "schedule.json holidays 읽기 실패", e)
            }
        }
    }

    private fun parseHolidays(obj: JSONObject) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            holidays[k] = obj.optString(k, "")
        }
    }

    private fun parseDay(obj: JSONObject?): DayInfo? {
        if (obj == null) return null
        val tasks = parseTasks(obj.optJSONArray("tasks"))
        val coworkers = ArrayList<Coworker>()
        val arr = obj.optJSONArray("coworkers")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                coworkers.add(
                    Coworker(
                        name = c.optString("name", ""),
                        shift = c.optString("shift", ""),
                        time = c.optString("time", ""),
                        group = c.optString("group", ""),
                        tasks = parseTasks(c.optJSONArray("tasks"))
                    )
                )
            }
        }
        val original = obj.optJSONObject("original")?.let {
            DayRef(type = it.optString("type", ""), time = it.optString("time", ""))
        }
        return DayInfo(
            type = obj.optString("type", ""),
            time = obj.optString("time", ""),
            tasks = tasks,
            coworkers = coworkers,
            original = original,
            userEdited = obj.optBoolean("userEdited", false),
            leaveHours = optDoubleOrNull(obj, "leaveHours"),
            leaveStart = optStringOrNull(obj, "leaveStart"),
            leaveEnd = optStringOrNull(obj, "leaveEnd"),
            overtimeHours = optDoubleOrNull(obj, "overtimeHours"),
            memo = MemoJson.readMemo(obj)
        )
    }

    private fun optDoubleOrNull(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val v = obj.optDouble(key, Double.NaN)
        return if (v.isNaN() || v.isInfinite()) null else v
    }

    private fun optStringOrNull(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val v = obj.optString(key, "").trim()
        return v.ifBlank { null }
    }

    private fun parseTasks(arr: JSONArray?): List<TaskItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<TaskItem>()
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            out.add(TaskItem(time = t.optString("time", ""), name = t.optString("name", "")))
        }
        return out
    }

    private fun tasksToJson(list: List<TaskItem>): JSONArray {
        val arr = JSONArray()
        for (t in list) {
            val o = JSONObject()
            o.put("time", t.time)
            o.put("name", t.name)
            arr.put(o)
        }
        return arr
    }

    private fun dayToJson(d: DayInfo): JSONObject {
        val o = JSONObject()
        o.put("type", d.type)
        o.put("time", d.time)
        o.put("tasks", tasksToJson(d.tasks))
        val arr = JSONArray()
        for (c in d.coworkers) {
            val co = JSONObject()
            co.put("name", c.name)
            co.put("shift", c.shift)
            co.put("time", c.time)
            co.put("group", c.group)
            co.put("tasks", tasksToJson(c.tasks))
            arr.put(co)
        }
        o.put("coworkers", arr)
        val orig = d.original
        if (orig != null) {
            val oo = JSONObject()
            oo.put("type", orig.type)
            oo.put("time", orig.time)
            o.put("original", oo)
        }
        if (d.userEdited) o.put("userEdited", true)
        // v1.2.6: 옵셔널 필드는 값이 있을 때만 저장 → 기존 schedule_user.json과 완전 호환
        d.leaveHours?.let { if (it > 0.0) o.put("leaveHours", it) }
        d.leaveStart?.let { if (it.isNotBlank()) o.put("leaveStart", it) }
        d.leaveEnd?.let { if (it.isNotBlank()) o.put("leaveEnd", it) }
        d.overtimeHours?.let { if (it > 0.0) o.put("overtimeHours", it) }
        // v1.2.7: 메모도 값이 있을 때만 저장 → 기존 schedule_user.json과 완전 호환
        MemoJson.putMemo(o, d.memo)
        return o
    }

    @Synchronized
    private fun save() {
        try {
            userFile.parentFile?.mkdirs()
            val root = JSONObject()
            root.put("version", 1)
            root.put("firstWorkDate", firstWorkDate)
            val manual = manualAccrued
            if (manual != null) root.put("manualAccrued", manual) else root.put("manualAccrued", JSONObject.NULL)
            root.put("sickAllowance", sickAllowance)
            root.put("lastRefresh", lastRefresh)
            root.put("refreshNote", refreshNote)

            val hObj = JSONObject()
            for ((k, v) in holidays) hObj.put(k, v)
            root.put("holidays", hObj)

            val dObj = JSONObject()
            for ((k, v) in days) dObj.put(k, dayToJson(v))
            root.put("days", dObj)

            val text = root.toString()
            val tmp = File(userFile.parentFile, "schedule_user.json.tmp")
            tmp.writeText(text, Charsets.UTF_8)
            if (!tmp.renameTo(userFile)) {
                userFile.writeText(text, Charsets.UTF_8)
                tmp.delete()
            }
        } catch (e: Exception) {
            Log.e(TAG, "schedule_user.json 저장 실패", e)
        }
    }

    // ── 조회 ──

    @Synchronized
    fun getDay(ds: String): DayInfo? {
        ensureLoaded()
        return days[ds]
    }

    @Synchronized
    fun allDates(): List<String> {
        ensureLoaded()
        return days.keys.sorted()
    }

    @Synchronized
    fun daysSnapshot(): Map<String, DayInfo> {
        ensureLoaded()
        return LinkedHashMap(days)
    }

    @Synchronized
    fun holidaysSnapshot(): Map<String, String> {
        ensureLoaded()
        return LinkedHashMap(holidays)
    }

    @Synchronized
    fun getHoliday(ds: String): String? {
        ensureLoaded()
        return holidays[ds]
    }

    @Synchronized
    fun getLeave(): LeaveSettings {
        ensureLoaded()
        return LeaveSettings(firstWorkDate, manualAccrued, sickAllowance)
    }

    @Synchronized
    fun getLastRefresh(): String {
        ensureLoaded()
        return lastRefresh
    }

    @Synchronized
    fun getRefreshNote(): String {
        ensureLoaded()
        return refreshNote
    }

    @Synchronized
    fun getRefreshStatusText(): String {
        ensureLoaded()
        val lr = lastRefresh
        val note = refreshNote
        if (lr.isBlank() && note.isBlank()) return ""
        return if (lr.isNotBlank()) {
            if (note.isNotBlank()) "마지막 새로고침 $lr · $note" else "마지막 새로고침 $lr"
        } else note
    }

    // ── 수정 ──

    @Synchronized
    fun upsertDay(ds: String, day: DayInfo) {
        ensureLoaded()
        days[ds] = day
        save()
    }

    @Synchronized
    fun deleteDay(ds: String) {
        ensureLoaded()
        days.remove(ds)
        save()
    }

    @Synchronized
    fun updateLeave(firstWorkDateValue: String, manualAccruedValue: Int?, sickAllowanceValue: Int) {
        ensureLoaded()
        firstWorkDate = firstWorkDateValue
        manualAccrued = manualAccruedValue
        sickAllowance = sickAllowanceValue
        save()
    }

    @Synchronized
    fun setRefreshStatus(stamp: String, note: String) {
        ensureLoaded()
        lastRefresh = stamp
        refreshNote = note
        save()
    }

    /**
     * 내장 초기 데이터에서 파일에 없는 날짜/공휴일만 보충합니다.
     * 사용자가 수정했거나 이미 저장된 날짜는 절대 덮어쓰지 않습니다.
     */
    @Synchronized
    fun refreshFromSeed(): RefreshResult {
        ensureLoaded()
        var addedDays = 0
        var addedHolidays = 0
        try {
            val seed = readAsset()
            val seedDays = seed.optJSONObject("days")
            if (seedDays != null) {
                val keys = seedDays.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (!days.containsKey(k)) {
                        val parsed = parseDay(seedDays.optJSONObject(k))
                        if (parsed != null) {
                            days[k] = parsed
                            addedDays++
                        }
                    }
                }
            }
            val seedHol = seed.optJSONObject("holidays")
            if (seedHol != null) {
                val keys = seedHol.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (!holidays.containsKey(k)) {
                        holidays[k] = seedHol.optString(k, "")
                        addedHolidays++
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "초기 데이터 새로고침 실패", e)
        }
        val stamp = nowStamp()
        lastRefresh = stamp
        refreshNote = if (addedDays > 0) "${addedDays}일 추가" else "변경 없음"
        save()
        return RefreshResult(addedDays, addedHolidays, stamp)
    }

    /**
     * 가져온(JSON) 날짜들을 병합합니다. 파일에 있는 날짜는 새 내용으로 덮어쓰고,
     * 파일에 없는 날짜는 그대로 둡니다.
     */
    @Synchronized
    fun importDays(updates: Map<String, DayInfo>): ImportResult {
        ensureLoaded()
        for ((ds, incoming) in updates) {
            val existing = days[ds]
            val baseline: DayRef? = incoming.original
                ?: existing?.let { ex -> ex.original ?: if (ex.type.isNotBlank()) DayRef(ex.type, ex.time) else null }
                ?: if (incoming.type.isNotBlank()) DayRef(incoming.type, incoming.time) else null
            // v1.2.7: 새 데이터에 메모가 없으면 기존 날짜 메모를 보존합니다.
            val memo = MemoJson.mergeMemo(incoming.memo, existing?.memo)
            days[ds] = incoming.copy(original = baseline, memo = memo)
        }
        save()
        return ImportResult(updates.size, "json")
    }

    /**
     * 데일리태스크 엑셀(.xlsx)에서 읽은 날짜들을 안전하게 병합합니다.
     *
     * 보존 규칙:
     *  - 앱에서 직접 수정한 날(userEdited)과 특근·연차·병가인 날은 구분(type)·시간(time)·원래 스케줄(original)을
     *    덮어쓰지 않고 그대로 보존합니다. (tasks/coworkers만 엑셀 내용으로 갱신)
     *  - 그 밖의 날짜는 엑셀에 내 업무가 있는 경우에만 구분(TPR근무/1층근무)·시간을 엑셀 값으로 맞춥니다.
     *    이 때 original(되돌리기 기준)은 기존 값이 있으면 그대로 두고, 없으면 변경 전 값을 기록합니다.
     *  - 엑셀에 내 행이 없는 날(OFF 등)은 기존 구분·시간을 그대로 두고 coworkers만 갱신합니다.
     *  - 파일에 없는 날짜(다른 월 데이터 포함)는 건드리지 않습니다.
     */
    @Synchronized
    fun importExcelDays(updates: Map<String, DayInfo>): ExcelImportResult {
        ensureLoaded()
        val protectedKinds = setOf("특근", "연차", "병가")
        var taskCount = 0
        var coworkerCount = 0
        var updatedShifts = 0
        var preservedProtected = 0
        for ((ds, incoming) in updates) {
            taskCount += incoming.tasks.size
            coworkerCount += incoming.coworkers.size
            val existing = days[ds]
            val hasShift = incoming.type.isNotBlank()
            val isProtected = existing != null && (existing.userEdited || existing.type in protectedKinds)
            if (existing != null && isProtected) {
                if (hasShift) preservedProtected++
                // v1.2.7: existing.copy(...) 는 메모(memo)를 그대로 보존합니다.
                days[ds] = existing.copy(
                    tasks = if (incoming.tasks.isNotEmpty() || hasShift) incoming.tasks else existing.tasks,
                    coworkers = if (incoming.coworkers.isNotEmpty()) incoming.coworkers else existing.coworkers
                )
                continue
            }
            if (hasShift) {
                val baseline: DayRef = existing?.original
                    ?: existing?.takeIf { it.type.isNotBlank() }?.let { DayRef(it.type, it.time) }
                    ?: DayRef(incoming.type, incoming.time)
                days[ds] = DayInfo(
                    type = incoming.type,
                    time = incoming.time,
                    tasks = incoming.tasks,
                    coworkers = if (incoming.coworkers.isNotEmpty()) incoming.coworkers else (existing?.coworkers ?: emptyList()),
                    original = baseline,
                    userEdited = false,
                    // v1.2.7: 엑셀 업로드가 날짜 메모를 덮어쓰지 않도록 기존 메모를 보존
                    memo = MemoJson.mergeMemo(incoming.memo, existing?.memo)
                )
                if (existing == null || existing.type != incoming.type || existing.time != incoming.time) updatedShifts++
            } else {
                if (existing != null) {
                    days[ds] = existing.copy(
                        tasks = existing.tasks,
                        coworkers = if (incoming.coworkers.isNotEmpty()) incoming.coworkers else existing.coworkers
                    )
                } else {
                    days[ds] = DayInfo(
                        type = "",
                        time = "",
                        tasks = emptyList(),
                        coworkers = incoming.coworkers,
                        original = null,
                        userEdited = false,
                        memo = MemoJson.mergeMemo(incoming.memo, null)
                    )
                }
            }
        }
        save()
        return ExcelImportResult(
            days = updates.size,
            taskCount = taskCount,
            coworkerCount = coworkerCount,
            updatedShifts = updatedShifts,
            preservedProtected = preservedProtected
        )
    }

    /**
     * 구글 캘린더에서 읽은 날짜별 근무를 저장합니다.
     *
     * 보존 규칙:
     *  - 앱에서 직접 수정한 날(userEdited)과 특근·연차·병가인 날은 기본으로 보존(건너뜀).
     *    overwriteEdited=true면 userEdited인 날도 덮어씁니다.
     *  - 들어온 구분이 일반 "근무"이고 기존이 TPR근무·1층근무·백룸근무이면
     *    세부 구분을 유지합니다(시간이 같으면 그대로 두고, 다르면 시간만 갱신).
     *  - 갱신할 때도 그 날의 시간대별 업무·동료 명단과 원래 스케줄(original)은 유지합니다.
     *  - 캘린더에 없는 날은 지우지 않습니다.
     */
    @Synchronized
    fun applyCalendarSync(updates: Map<String, DayInfo>, overwriteEdited: Boolean): CalendarSyncResult {
        ensureLoaded()
        var added = 0
        var updated = 0
        var skippedProtected = 0
        var skippedSame = 0
        var skippedKeptDetail = 0
        val specifics = setOf("TPR근무", "1층근무", "백룸근무")
        val protectedKinds = setOf("특근", "연차", "병가")

        for ((ds, incoming) in updates) {
            if (incoming.type.isBlank()) continue
            val existing = days[ds]
            if (existing == null) {
                days[ds] = incoming.copy(
                    original = DayRef(incoming.type, incoming.time),
                    userEdited = false
                )
                added++
                continue
            }
            val sameType = existing.type == incoming.type
            val sameTime = existing.time == incoming.time
            if (sameType && sameTime) {
                skippedSame++
                continue
            }
            // 사용자가 앱에서 직접 바꾼 날 / 특근·연차·병가로 바꾼 날은 보존
            if (!overwriteEdited && (existing.userEdited || (existing.type in protectedKinds && !sameType))) {
                skippedProtected++
                continue
            }
            // v1.2.7: 캘린더 동기화는 existing.copy(...)로 메모(memo)를 절대 덮어쓰지 않고 보존합니다.
            // 일반 "근무"가 세부 구분(TPR·1층·백룸)을 덮어쓰지 않게
            if (incoming.type == "근무" && existing.type in specifics) {
                if (sameTime) {
                    skippedKeptDetail++
                    continue
                }
                days[ds] = existing.copy(time = incoming.time, userEdited = false)
                updated++
                continue
            }
            val baseline = existing.original
                ?: if (existing.type.isNotBlank()) DayRef(existing.type, existing.time) else null
            days[ds] = existing.copy(
                type = incoming.type,
                time = incoming.time,
                original = baseline,
                userEdited = false
            )
            updated++
        }
        save()
        return CalendarSyncResult(added, updated, skippedProtected, skippedSame, skippedKeptDetail)
    }

    /**
     * 시드 데이터 초기화 — 저장된 모든 날짜 일정을 비우고 빈 달력으로 시작합니다.
     * 공휴일과 연차 설정(첫 근무일·병가 일수)은 유지합니다.
     */
    @Synchronized
    fun clearAllDays(): Int {
        ensureLoaded()
        val removed = days.size
        days.clear()
        save()
        return removed
    }

    /** 내장 schedule.json의 날짜 수 (설정 시트 안내용) */
    @Synchronized
    fun seedDayCount(): Int {
        return try {
            readAsset().optJSONObject("days")?.length() ?: 0
        } catch (e: Exception) {
            0
        }
    }

    companion object {
        private const val TAG = "WorkDataRepository"
        const val DEFAULT_FIRST_WORK_DATE = "2026-12-01"

        @Volatile
        private var instance: WorkDataRepository? = null

        fun getInstance(context: Context): WorkDataRepository {
            return instance ?: synchronized(this) {
                instance ?: WorkDataRepository(context.applicationContext).also { instance = it }
            }
        }

        fun nowStamp(): String = SimpleDateFormat("MM/dd HH:mm", Locale.KOREA).format(Date())
    }
}

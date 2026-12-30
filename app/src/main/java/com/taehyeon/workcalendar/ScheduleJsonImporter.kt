package com.taehyeon.workcalendar

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * 앱의 JSON 업로드용 파서.
 *
 * 아래 형식을 모두 받아서 Map<날짜, DayInfo>로 바꿉니다.
 *  1) 앱 내장 schedule.json 형식: { "days": { "2026-12-01": {type,time,tasks,coworkers,original} } }
 *  2) Muse 공유 링크 listShifts 스냅샷: { "shifts": [...], "tasks": [...], "coworkers": [...], "coworkerTasks": [...] }
 *     ("data" 객체로 한 번 감싼 응답도 허용)
 *  3) 날짜별 객체 배열: [ { "date": "...", "type"|"kind": "...", ... } ]
 *  4) 날짜를 키로 하는 객체: { "2026-12-01": {type,time,...}, ... }
 */
object ScheduleJsonImporter {

    private val DATE_KEY = Regex("\\d{4}-\\d{2}-\\d{2}")

    fun parse(text: String): Map<String, DayInfo> {
        val trimmed = text.trim()
        if (trimmed.startsWith("[")) {
            return parseArray(JSONArray(trimmed))
        }
        var root = JSONObject(trimmed)
        val wrapped = root.optJSONObject("data")
        if (wrapped != null && !root.has("days") && !root.has("shifts")) {
            root = wrapped
        }
        val out = LinkedHashMap<String, DayInfo>()

        val daysObj = root.optJSONObject("days")
        if (daysObj != null) {
            val keys = daysObj.keys()
            while (keys.hasNext()) {
                val ds = keys.next()
                if (!DATE_KEY.matches(ds)) continue
                val d = parseDayObject(daysObj.optJSONObject(ds))
                if (d != null) out[ds] = d
            }
            if (out.isNotEmpty()) return out
        }

        val shiftsArr = root.optJSONArray("shifts")
        if (shiftsArr != null) {
            out.putAll(parseMuseSnapshot(root, shiftsArr))
            if (out.isNotEmpty()) return out
        }

        // 날짜를 키로 하는 객체
        val keys = root.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (!DATE_KEY.matches(k)) continue
            val d = parseDayObject(root.optJSONObject(k))
            if (d != null) out[k] = d
        }
        return out
    }

    private fun parseArray(arr: JSONArray): Map<String, DayInfo> {
        val out = LinkedHashMap<String, DayInfo>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val ds = o.optString("date", "").trim()
            if (!DATE_KEY.matches(ds)) continue
            val day = parseDayObject(o) ?: continue
            out[ds] = day
        }
        return out
    }

    private fun parseMuseSnapshot(root: JSONObject, shifts: JSONArray): Map<String, DayInfo> {
        val tasksByDate = LinkedHashMap<String, MutableList<TaskItem>>()
        val tasksArr = root.optJSONArray("tasks")
        if (tasksArr != null) {
            for (i in 0 until tasksArr.length()) {
                val t = tasksArr.optJSONObject(i) ?: continue
                val ds = t.optString("date", "")
                val st = t.optString("startTime", "")
                val et = t.optString("endTime", "")
                val title = t.optString("title", "").ifBlank { t.optString("name", "") }
                if (ds.isBlank() || title.isBlank()) continue
                tasksByDate.getOrPut(ds) { mutableListOf() }.add(TaskItem("$st~$et", title))
            }
        }
        val cowsByDate = LinkedHashMap<String, MutableList<Coworker>>()
        val cowsArr = root.optJSONArray("coworkers")
        if (cowsArr != null) {
            for (i in 0 until cowsArr.length()) {
                val c = cowsArr.optJSONObject(i) ?: continue
                val ds = c.optString("date", "")
                val name = c.optString("name", "")
                if (ds.isBlank() || name.isBlank()) continue
                val st = c.optString("startTime", "")
                val et = c.optString("endTime", "")
                val group = mapGroup(c.optString("duty", c.optString("group", "")))
                cowsByDate.getOrPut(ds) { mutableListOf() }.add(
                    Coworker(
                        name = name,
                        shift = c.optString("crew", c.optString("shift", "")),
                        time = if (st.isNotBlank() && et.isNotBlank()) "$st~$et" else c.optString("time", ""),
                        group = group,
                        tasks = emptyList()
                    )
                )
            }
        }
        val ctasksByDateName = LinkedHashMap<String, MutableList<TaskItem>>()
        val ctArr = root.optJSONArray("coworkerTasks")
        if (ctArr != null) {
            for (i in 0 until ctArr.length()) {
                val t = ctArr.optJSONObject(i) ?: continue
                val ds = t.optString("date", "")
                val name = t.optString("name", "")
                val st = t.optString("startTime", "")
                val et = t.optString("endTime", "")
                if (ds.isBlank() || name.isBlank()) continue
                // title이 비어 있으면(공백 업무) name과 같은 값이 title로 들어오므로 걸러 냅니다.
                val taskTitle = t.optString("title", "")
                if (taskTitle.isBlank()) continue
                ctasksByDateName.getOrPut("$ds|$name") { mutableListOf() }.add(TaskItem("$st~$et", taskTitle))
            }
        }

        val out = LinkedHashMap<String, DayInfo>()
        for (i in 0 until shifts.length()) {
            val s = shifts.optJSONObject(i) ?: continue
            val ds = s.optString("date", "").trim()
            if (!DATE_KEY.matches(ds)) continue
            val kind = mapKind(s.optString("kind", s.optString("type", "")))
            if (kind.isBlank()) continue
            val time = shiftTime(kind, s.optString("startTime", ""), s.optString("endTime", ""), s.optString("time", ""))
            val tasks = (tasksByDate[ds] ?: emptyList())
                .sortedBy { WorkCalendarLogic.toMin(WorkCalendarLogic.rangeParts(it.time).getOrNull(0)) ?: 9999 }
            val coworkers = (cowsByDate[ds] ?: emptyList()).map { c ->
                val cts = (ctasksByDateName["$ds|${c.name}"] ?: emptyList())
                    .sortedBy { WorkCalendarLogic.toMin(WorkCalendarLogic.rangeParts(it.time).getOrNull(0)) ?: 9999 }
                c.copy(tasks = cts)
            }
            val origKindRaw = s.optString("origKind", "")
            val original = if (origKindRaw.isNotBlank()) {
                val ok = mapKind(origKindRaw)
                DayRef(
                    type = ok,
                    time = shiftTime(ok, s.optString("origStartTime", ""), s.optString("origEndTime", ""), "")
                )
            } else null
            out[ds] = DayInfo(type = kind, time = time, tasks = tasks, coworkers = coworkers, original = original)
        }
        return out
    }

    private fun parseDayObject(o: JSONObject?): DayInfo? {
        if (o == null) return null
        val rawType = o.optString("type", "").ifBlank { o.optString("kind", "") }
        val type = if (rawType.isBlank()) "" else mapKind(rawType)
        val time = shiftTime(type, o.optString("startTime", ""), o.optString("endTime", ""), o.optString("time", ""))
        val tasks = parseTaskArray(o.optJSONArray("tasks"))
        val coworkers = parseCoworkerArray(o.optJSONArray("coworkers"))
        val original = o.optJSONObject("original")?.let { orig ->
            val ot = mapKind(orig.optString("type", orig.optString("kind", "")))
            if (ot.isBlank()) null
            else DayRef(ot, shiftTime(ot, orig.optString("startTime", ""), orig.optString("endTime", ""), orig.optString("time", "")))
        } ?: parseOrigFields(o)
        if (type.isBlank() && tasks.isEmpty() && coworkers.isEmpty()) return null
        return DayInfo(type = type, time = time, tasks = tasks, coworkers = coworkers, original = original)
    }

    private fun parseOrigFields(o: JSONObject): DayRef? {
        val ok = o.optString("origKind", "")
        if (ok.isBlank()) return null
        val mapped = mapKind(ok)
        return DayRef(mapped, shiftTime(mapped, o.optString("origStartTime", ""), o.optString("origEndTime", ""), ""))
    }

    private fun parseTaskArray(arr: JSONArray?): List<TaskItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<TaskItem>()
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val name = t.optString("name", "").ifBlank { t.optString("title", "") }.trim()
            var time = t.optString("time", "").trim()
            if (time.isBlank()) {
                val st = t.optString("startTime", "")
                val et = t.optString("endTime", "")
                if (st.isNotBlank() && et.isNotBlank()) time = "$st~$et"
            }
            if (name.isBlank() && time.isBlank()) continue
            out.add(TaskItem(time, name))
        }
        return out
    }

    private fun parseCoworkerArray(arr: JSONArray?): List<Coworker> {
        if (arr == null) return emptyList()
        val out = ArrayList<Coworker>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val name = c.optString("name", "").trim()
            if (name.isBlank()) continue
            val st = c.optString("startTime", "")
            val et = c.optString("endTime", "")
            var time = c.optString("time", "").trim()
            if (time.isBlank() && st.isNotBlank() && et.isNotBlank()) time = "$st~$et"
            out.add(
                Coworker(
                    name = name,
                    shift = c.optString("shift", c.optString("crew", "")),
                    time = time,
                    group = mapGroup(c.optString("group", c.optString("duty", ""))),
                    tasks = parseTaskArray(c.optJSONArray("tasks"))
                )
            )
        }
        return out
    }

    private fun shiftTime(type: String, startTime: String, endTime: String, explicitTime: String): String {
        if (explicitTime.isNotBlank()) return explicitTime.trim()
        if (WorkCalendarLogic.isWork(type) && startTime.isNotBlank() && endTime.isNotBlank()) {
            return "$startTime~$endTime"
        }
        return "하루종일"
    }

    fun mapKind(raw: String): String {
        val t = raw.trim()
        val key = t.uppercase(Locale.US)
        return when (key) {
            "P2", "TPR" -> "TPR근무"
            "FLOOR1" -> "1층근무"
            "BACKROOM" -> "백룸근무"
            "WORK" -> "근무"
            "SPECIAL" -> "특근"
            "OFF" -> "OFF"
            "LEAVE" -> "연차"
            "SICK" -> "병가"
            else -> t
        }
    }

    fun mapGroup(raw: String): String {
        val g = raw.trim()
        return when (g) {
            "P2", "TPR" -> "TPR"
            "1층" -> "1층"
            "백룸" -> "백룸"
            "얼리팀" -> "얼리팀"
            "FLOOR1" -> "1층"
            "BACKROOM" -> "백룸"
            else -> g
        }
    }
}

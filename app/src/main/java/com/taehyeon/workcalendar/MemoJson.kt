package com.taehyeon.workcalendar

import org.json.JSONObject

/**
 * v1.2.7 날짜별 메모(memo) JSON 직렬화·병합 도우미 (순수 Kotlin · org.json).
 *
 * - 값이 있을 때만 JSON에 "memo" 키를 저장합니다 → 기존 schedule_user.json 100% 하위 호환.
 * - 캘린더 동기화 · 엑셀 업로드 · JSON 가져오기에서 기존 메모를 절대 잃지 않도록 합니다.
 */
object MemoJson {

    const val KEY_MEMO = "memo"
    /** 카드·위젯 1줄 요약 기본 최대 길이(글자 수). */
    const val SUMMARY_MAX_LEN = 60

    /** 메모를 JSONObject에 기록합니다. 비어 있으면 키를 쓰지 않습니다. */
    fun putMemo(obj: JSONObject, memo: String?) {
        val clean = memo?.trim().orEmpty()
        if (clean.isNotEmpty()) obj.put(KEY_MEMO, clean)
    }

    /** JSONObject에서 메모를 읽습니다. 없거나 비어 있으면 null. */
    fun readMemo(obj: JSONObject): String? {
        if (!obj.has(KEY_MEMO) || obj.isNull(KEY_MEMO)) return null
        val v = obj.optString(KEY_MEMO, "").trim()
        return v.ifBlank { null }
    }

    /**
     * 병합 시 메모 보존 규칙:
     *  - 새 데이터에 메모가 있으면 새 메모
     *  - 없으면 기존 메모를 그대로 보존
     */
    fun mergeMemo(incoming: String?, existing: String?): String? {
        val inc = incoming?.trim().orEmpty()
        if (inc.isNotEmpty()) return inc
        val ex = existing?.trim().orEmpty()
        return ex.ifBlank { null }
    }

    /**
     * 카드·위젯 1줄 요약용: 줄바꿈/연속 공백을 한 칸으로 합치고 maxLen을 넘으면 말줄임(…).
     */
    fun oneLine(memo: String?, maxLen: Int = SUMMARY_MAX_LEN): String? {
        val clean = memo?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        if (clean.isEmpty()) return null
        val limit = maxLen.coerceAtLeast(1)
        return if (clean.length <= limit) clean else clean.take(limit - 1).trimEnd() + "…"
    }
}

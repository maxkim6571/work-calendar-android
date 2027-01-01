package com.taehyeon.workcalendar

/**
 * 데일리태스크 엑셀(.xlsx) 가져오기 병합 규칙 (v1.3.4 — 순수 Kotlin, JVM 단위 테스트용).
 *
 * `WorkDataRepository.importExcelDays()`가 그대로 이 규칙을 사용합니다.
 *
 * 보존 규칙:
 *  - 앱에서 직접 수정한 날(userEdited)과 특근·연차·병가인 날은 구분(type)·시간(time)·원래 스케줄(original)을
 *    덮어쓰지 않고 그대로 보존합니다. (tasks/coworkers만 엑셀 내용으로 갱신, 메모 보존)
 *  - 그 밖의 날짜는 엑셀에 내 업무가 있는 경우(hasShift = type이 비어 있지 않음)에만 구분(TPR근무/1층근무)·시간을
 *    엑셀 값으로 맞춥니다. 이 때 original(되돌리기 기준)은 기존 값이 있으면 그대로 두고, 없으면 변경 전 값을 기록합니다.
 *  - 엑셀에 내 행이 없는 날(OFF 등, type이 빈 값)은 기존 구분·시간·업무를 그대로 두고 coworkers만 갱신합니다.
 *    (v1.3.4: 예전에는 '업무 0건'이면 반영된 게 아무것도 보이지 않았는데, 이 경로 때문에
 *     '내 이름'을 못 찾은 날은 조용히 지나갔습니다 → 이제 화면에서 내 이름을 고르게 안내합니다.)
 *  - 파일에 없는 날짜(다른 월 데이터 포함)는 건드리지 않습니다.
 */
object ExcelImportMerge {

    /** 구분·시간을 함부로 바꾸지 않는 보호 대상 구분 */
    val PROTECTED_KINDS: Set<String> = setOf("특근", "연차", "병가")

    data class Result(
        val days: Map<String, DayInfo>,
        val updatedShifts: Int,
        val preservedProtected: Int,
        val taskCount: Int,
        val coworkerCount: Int
    )

    /**
     * @param existing 현재 저장된 모든 날짜
     * @param updates  엑셀에서 읽은 날짜들 (`updates`에 있는 날짜만 바뀜)
     */
    fun merge(
        existing: Map<String, DayInfo>,
        updates: Map<String, DayInfo>,
        protectedKinds: Set<String> = PROTECTED_KINDS
    ): Result {
        val out = LinkedHashMap(existing)
        var taskCount = 0
        var coworkerCount = 0
        var updatedShifts = 0
        var preservedProtected = 0
        for ((ds, incoming) in updates) {
            taskCount += incoming.tasks.size
            coworkerCount += incoming.coworkers.size
            val ex = existing[ds]
            val hasShift = incoming.type.isNotBlank()
            val isProtected = ex != null && (ex.userEdited || ex.type in protectedKinds)
            if (ex != null && isProtected) {
                if (hasShift) preservedProtected++
                // existing.copy(...) 는 메모(memo)를 그대로 보존합니다.
                out[ds] = ex.copy(
                    tasks = if (incoming.tasks.isNotEmpty() || hasShift) incoming.tasks else ex.tasks,
                    coworkers = if (incoming.coworkers.isNotEmpty()) incoming.coworkers else ex.coworkers,
                    // v1.0.2: 당일 개인 직책은 엑셀 내용을 그대로 따릅니다(없으면 목록 비움).
                    duties = incoming.duties
                )
                continue
            }
            if (hasShift) {
                val baseline: DayRef = ex?.original
                    ?: ex?.takeIf { it.type.isNotBlank() }?.let { DayRef(it.type, it.time) }
                    ?: DayRef(incoming.type, incoming.time)
                out[ds] = DayInfo(
                    type = incoming.type,
                    time = incoming.time,
                    tasks = incoming.tasks,
                    coworkers = if (incoming.coworkers.isNotEmpty()) incoming.coworkers else (ex?.coworkers ?: emptyList()),
                    original = baseline,
                    userEdited = false,
                    memo = MemoJson.mergeMemo(incoming.memo, ex?.memo),
                    duties = incoming.duties
                )
                if (ex == null || ex.type != incoming.type || ex.time != incoming.time) updatedShifts++
            } else {
                if (ex != null) {
                    out[ds] = ex.copy(
                        tasks = ex.tasks,
                        coworkers = if (incoming.coworkers.isNotEmpty()) incoming.coworkers else ex.coworkers,
                        duties = incoming.duties
                    )
                } else {
                    out[ds] = DayInfo(
                        type = "",
                        time = "",
                        tasks = emptyList(),
                        coworkers = incoming.coworkers,
                        original = null,
                        userEdited = false,
                        memo = MemoJson.mergeMemo(incoming.memo, null),
                        duties = incoming.duties
                    )
                }
            }
        }
        return Result(out, updatedShifts, preservedProtected, taskCount, coworkerCount)
    }
}

package com.taehyeon.workcalendar

/**
 * v1.2.3 구분(TPR근무·1층근무·백룸근무·근무·특근·OFF·연차·병가) 표시 스타일 도우미.
 *
 * - 내부 타입 키("TPR근무" 등)는 절대 바꾸지 않습니다.
 *   (schedule.json, 날짜 오버라이드, 캘린더 동기화, .xlsx 파서, 연차·병가 집계는 그대로 동작)
 * - 사용자가 바꾼 **표시 이름**과 **색상 프리셋**만 UserPrefs 에 저장하고,
 *   화면에 그릴 때 [displayLabel] · [WcColors.kind] 로 입혀 줍니다.
 */
object WorkStyle {

    @Volatile
    private var customLabels: Map<String, String> = emptyMap()

    /** UserPrefs 에 저장된 구분별 표시 이름·색상을 메모리(WcColors 포함)에 반영합니다. */
    fun load(prefs: UserPrefs) {
        val labels = HashMap<String, String>()
        val colors = HashMap<String, WcColors.KindColors>()
        for (kind in WorkCalendarLogic.STYLE_KINDS) {
            val label = prefs.customKindLabel(kind)?.trim()
            if (!label.isNullOrEmpty() && label != kind) labels[kind] = label
            val preset = WcColors.preset(prefs.customKindPreset(kind))
            if (preset != null) colors[kind] = preset.colors
        }
        customLabels = labels
        WcColors.setCustomKindColors(colors)
    }

    /** 색상 프리셋 선택(빈 id = 기본색). 저장 후 즉시 메모리에 반영합니다. */
    fun selectColor(prefs: UserPrefs, kind: String, presetId: String?) {
        prefs.setCustomKindPreset(kind, presetId)
        load(prefs)
    }

    /** 표시 이름 저장(빈 값/기본 키와 같으면 기본값으로 되돌림). */
    fun setLabel(prefs: UserPrefs, kind: String, label: String?) {
        prefs.setCustomKindLabel(kind, label)
        load(prefs)
    }

    /** 화면에 보여 줄 구분 이름. 사용자가 바꾼 이름이 없으면 기본 타입 키 그대로. */
    fun displayLabel(type: String?): String {
        if (type.isNullOrBlank()) return ""
        return customLabels[type] ?: type
    }

    /** 지금 적용 중인 표시 이름(테스트용, 빈 맵이면 전부 기본 키). */
    fun customLabelMap(): Map<String, String> = customLabels

    /** 테스트에서 메모리 상태를 초기화합니다. */
    fun resetForTest() {
        customLabels = emptyMap()
        WcColors.setCustomKindColors(emptyMap())
    }

    fun setLabelsForTest(map: Map<String, String>) {
        customLabels = map
    }
}

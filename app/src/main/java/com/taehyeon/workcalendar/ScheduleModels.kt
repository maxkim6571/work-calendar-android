package com.taehyeon.workcalendar

/** 시간대별 업무 한 줄 (예: time = "11:30~13:30", name = "팔타") */
data class TaskItem(
    val time: String = "",
    val name: String = ""
)

/** 같이 근무하는 동료 한 명 */
data class Coworker(
    val name: String = "",
    val shift: String = "",
    val time: String = "",
    val group: String = "",
    val tasks: List<TaskItem> = emptyList()
)

/** v1.0.2: 당일 하단 직책 표에서 읽은 내 개인 직책 한 건 (예: role="TPR Duty", time="13-19", section="Transport Room") */
data class PersonalDuty(
    val role: String = "",
    val time: String = "",
    val section: String = "",
    /** 직책 표 안의 소제목(예: "Backroom", "SAFETY CHECK"). 없으면 빈 값. */
    val group: String = ""
)

/** 원래 스케줄(되돌리기 기준) */
data class DayRef(
    val type: String = "",
    val time: String = ""
)

/** 하루치 근무 정보 */
data class DayInfo(
    val type: String = "",
    val time: String = "",
    val tasks: List<TaskItem> = emptyList(),
    val coworkers: List<Coworker> = emptyList(),
    val original: DayRef? = null,
    /** 앱에서 사용자가 직접 바꾼 날(특근·연차·병가·시간 수정 등). 캘린더 동기화가 기본으로 보존합니다. */
    val userEdited: Boolean = false,
    /** v1.2.6: 연차 사용 시간(시간 단위, 1일 = 8시간). null이면 연차는 8시간(1일)로 취급합니다. */
    val leaveHours: Double? = null,
    /** v1.2.6: 연차 사용 시간대(예: "17:30" ~ "20:30"). 선택 사항이며, 있으면 근무일의 부분 연차로도 씁니다. */
    val leaveStart: String? = null,
    val leaveEnd: String? = null,
    /** v1.2.6: 연장근무 시간(시간 단위, 예: 2.0 = 2시간). 근무일 추가 근무나 단독 연장근무에 씁니다. */
    val overtimeHours: Double? = null,
    /** v1.2.7: 날짜별 메모(당일 이슈 · 특이사항 · 인수인계). null/빈 값이면 저장하지 않습니다. */
    val memo: String? = null,
    /** v1.0.2: 데일리태스크 엑셀 하단 직책 표에서 읽은 내 당일 직책(없으면 빈 목록). 예전 저장 데이터와 호환됩니다. */
    val duties: List<PersonalDuty> = emptyList()
)

/** 업무별 같이 하는 동료 (Muse의 kd 로직과 동일) */
data class TaskMate(
    val name: String,
    val range: String?,
    val ranges: List<String>
)

data class TimeRange(val start: String, val end: String)

data class LeaveSettings(
    val firstWorkDate: String = "2026-12-01",
    val manualAccrued: Int? = null,
    val sickAllowance: Int = 10
)

/** 앱 전체 색상 팔레트 (Muse 공유 앱의 CSS 변수와 동일) */
object WcColors {
    val WHITE = 0xFFFFFFFF.toInt()
    val PANEL = 0xFFEEF2F7.toInt()
    val BORDER = 0xFFD8E0EC.toInt()
    val TEXT = 0xFF16233A.toInt()
    val DIM = 0xFF5B6B82.toInt()
    val NAVY = 0xFF123A6D.toInt()
    val NAVY_DEEP = 0xFF0C2A52.toInt()
    val SUN = 0xFFDC2626.toInt()
    val SAT = 0xFF2563EB.toInt()
    val TODAY_BG = 0xFFDBE7F7.toInt()

    // v1.2.2 파랑·노랑 포인트 색 (런처 아이콘·달력 화면 포인트) — v1.3.6부터 브랜드 이름 없이 사용
    val ACCENT_BLUE = 0xFF0058AB.toInt()
    val ACCENT_YELLOW = 0xFFFBD914.toInt()
    val ACCENT_BLUE_TEXT = 0xFF0058A3.toInt()

    data class KindColors(val bg: Int, val text: Int, val solid: Int)

    val TPR = KindColors(0xFFDBEAFE.toInt(), 0xFF1D4ED8.toInt(), 0xFF2563EB.toInt())
    val FLOOR1 = KindColors(0xFFFEF3C7.toInt(), 0xFFB45309.toInt(), 0xFFD97706.toInt())
    val BACKROOM = KindColors(0xFFCCFBF1.toInt(), 0xFF0F766E.toInt(), 0xFF0F766E.toInt())
    val WORK = KindColors(0xFFEDE9FE.toInt(), 0xFF6D28D9.toInt(), 0xFF7C3AED.toInt())
    // v1.2.6 하단 배지 「근무」 자리를 대신하는 「연장근무」 (라벤더·인디고 계열)
    val OVERTIME = KindColors(0xFFE0E7FF.toInt(), 0xFF4338CA.toInt(), 0xFF4F46E5.toInt())
    val SPECIAL = KindColors(0xFFFAE8FF.toInt(), 0xFFA21CAF.toInt(), 0xFFC026D3.toInt())
    val OFF = KindColors(0xFFE8EDF3.toInt(), 0xFF64748B.toInt(), 0xFF64748B.toInt())
    val LEAVE = KindColors(0xFFDCFCE7.toInt(), 0xFF15803D.toInt(), 0xFF16A34A.toInt())
    val SICK = KindColors(0xFFFFE4E6.toInt(), 0xFFBE123C.toInt(), 0xFFE11D48.toInt())

    val KIND_MAP: Map<String, KindColors> = mapOf(
        "TPR근무" to TPR,
        "1층근무" to FLOOR1,
        "백룸근무" to BACKROOM,
        "연장근무" to OVERTIME,
        // 캘린더 동기화에서 들어오는 일반 "근무"도 색은 그대로 유지합니다.
        "근무" to WORK,
        "특근" to SPECIAL,
        "OFF" to OFF,
        "연차" to LEAVE,
        "병가" to SICK
    )

    // ── v1.2.3 구분별 색상 프리셋 (24종 파스텔 배경 + 진한 글자색) ──
    // ── v1.2.6 비비드·진한 색 16종 추가 (총 40종) ──
    data class KindPreset(
        val id: String,
        val label: String,
        val colors: KindColors,
        /** true면 파스텔이 아닌 비비드/딥 컬러 (팔레트에서 별도 소제목으로 보여 줍니다). */
        val vivid: Boolean = false
    )

    private fun preset(
        id: String,
        label: String,
        bg: Long,
        text: Long,
        solid: Long,
        vivid: Boolean = false
    ): KindPreset =
        KindPreset(id, label, KindColors(bg.toInt(), text.toInt(), solid.toInt()), vivid)

    val COLOR_PRESETS: List<KindPreset> = listOf(
        // 파랑·하늘 계열
        preset("soft-blue", "소프트 블루", 0xFFDBEAFE, 0xFF1D4ED8, 0xFF2563EB),
        preset("sky", "스카이 블루", 0xFFE0F2FE, 0xFF0369A1, 0xFF0284C7),
        preset("ice", "아이스 블루", 0xFFE3F4FB, 0xFF0B6BA8, 0xFF3B9FD8),
        preset("indigo", "인디고", 0xFFE0E7FF, 0xFF4338CA, 0xFF4F46E5),
        // 청록·민트·초록 계열
        preset("aqua", "아쿠아", 0xFFCFFAFE, 0xFF0E7490, 0xFF06B6D4),
        preset("mint", "민트", 0xFFD1FAE5, 0xFF047857, 0xFF10B981),
        preset("teal", "티얼", 0xFFCCFBF1, 0xFF0F766E, 0xFF0F766E),
        preset("emerald", "에메랄드", 0xFFDCFCE7, 0xFF15803D, 0xFF16A34A),
        preset("sage", "세이지 그린", 0xFFE2EFE3, 0xFF3F6B4F, 0xFF6B9E78),
        preset("green", "연두 그린", 0xFFECFCCB, 0xFF4D7C0F, 0xFF84CC16),
        preset("lime", "라임", 0xFFF7FCC4, 0xFF65850A, 0xFFA3D900),
        // 노랑·오렌지 계열
        preset("butter", "버터 옐로", 0xFFFEF9C3, 0xFFA16207, 0xFFEAB308),
        preset("mustard", "머스타드", 0xFFF5E6B8, 0xFF7C5A0A, 0xFFC99A1E),
        preset("apricot", "살구", 0xFFFEF3C7, 0xFFB45309, 0xFFD97706),
        preset("orange", "오렌지", 0xFFFFE0C2, 0xFFB23C00, 0xFFEA580C),
        // 분홍·빨강 계열
        preset("coral", "코랄", 0xFFFFE1DC, 0xFFC2413B, 0xFFF87171),
        preset("pink", "핑크", 0xFFFFE4EC, 0xFFBE185D, 0xFFEC4899),
        preset("hotpink", "핫핑크", 0xFFFAE8FF, 0xFFA21CAF, 0xFFC026D3),
        preset("rose", "로즈", 0xFFFFE4E6, 0xFFBE123C, 0xFFE11D48),
        // 보라·무채색·브라운 계열
        preset("lavender", "라벤더", 0xFFEDE9FE, 0xFF6D28D9, 0xFF7C3AED),
        preset("violet", "바이올렛", 0xFFE9DDFF, 0xFF5B21B6, 0xFF8B5CF6),
        preset("coolgray", "쿨그레이", 0xFFE8EDF3, 0xFF64748B, 0xFF64748B),
        preset("beige", "베이지", 0xFFF5EBDC, 0xFF8A6A3E, 0xFFB08968),
        preset("mocha", "모카", 0xFFEADBCE, 0xFF6B4226, 0xFF8B5E3C),

        // ── v1.2.6 비비드 · 진한 색 16종 (흰 글자 또는 어두운 글자로 대비 확보) ──
        preset("v-navy", "네이비", 0xFF1E3A8A, 0xFFFFFFFF, 0xFF172E6E, true),
        preset("v-deep-blue", "딥 블루", 0xFF0058AB, 0xFFFFFFFF, 0xFF004A91, true),
        preset("v-royal-blue", "로얄 블루", 0xFF2563EB, 0xFFFFFFFF, 0xFF1D4ED8, true),
        preset("v-sky", "비비드 스카이", 0xFF0284C7, 0xFFFFFFFF, 0xFF0369A1, true),
        preset("v-teal", "딥 티얼", 0xFF0F766E, 0xFFFFFFFF, 0xFF115E59, true),
        preset("v-emerald", "딥 에메랄드", 0xFF047857, 0xFFFFFFFF, 0xFF065F46, true),
        preset("v-forest", "포레스트 그린", 0xFF15803D, 0xFFFFFFFF, 0xFF166534, true),
        preset("v-bright-yellow", "브라이트 옐로", 0xFFFBD914, 0xFF111827, 0xFFA16207, true),
        preset("v-orange", "선명한 오렌지", 0xFFC2410C, 0xFFFFFFFF, 0xFF9A3412, true),
        preset("v-crimson", "크림슨 레드", 0xFFDC2626, 0xFFFFFFFF, 0xFFB91C1C, true),
        preset("v-magenta", "핫마젠타", 0xFFDB2777, 0xFFFFFFFF, 0xFFBE185D, true),
        preset("v-purple", "딥 퍼플", 0xFF7C3AED, 0xFFFFFFFF, 0xFF6D28D9, true),
        preset("v-wine", "와인", 0xFF881337, 0xFFFFFFFF, 0xFF6B102B, true),
        preset("v-espresso", "에스프레소", 0xFF78350F, 0xFFFFFFFF, 0xFF5C280B, true),
        preset("v-slate", "슬레이트 다크", 0xFF334155, 0xFFFFFFFF, 0xFF1E293B, true),
        preset("v-charcoal", "차콜 블랙", 0xFF111827, 0xFFFFFFFF, 0xFF0B1220, true)
    )

    fun preset(id: String?): KindPreset? =
        if (id.isNullOrBlank()) null else COLOR_PRESETS.firstOrNull { it.id == id }

    /** 구분별 기본 프리셋(프리셋 목록에 있음). "기본색"으로 되돌리면 이 색이 됩니다. */
    val DEFAULT_PRESET_ID: Map<String, String> = mapOf(
        "TPR근무" to "soft-blue",
        "1층근무" to "apricot",
        "백룸근무" to "teal",
        "연장근무" to "indigo",
        "근무" to "lavender",
        "특근" to "hotpink",
        "OFF" to "coolgray",
        "연차" to "emerald",
        "병가" to "rose"
    )

    @Volatile
    private var customKindColors: Map<String, KindColors> = emptyMap()

    /** 사용자가 고른 구분별 색상 프리셋을 반영합니다(WorkStyle.load 가 UserPrefs 에서 읽어 호출). */
    fun setCustomKindColors(map: Map<String, KindColors>) {
        customKindColors = map
    }

    /** 화면 표시용 구분 색상 — 사용자가 바꾼 색이 있으면 그 색을 우선합니다. */
    fun kind(type: String?): KindColors = type?.let { customKindColors[it] } ?: KIND_MAP[type] ?: OFF

    fun defaultKind(type: String?): KindColors = KIND_MAP[type] ?: OFF

    // 업무 이름별 타임라인 점 색 (Muse의 Ri 와 동일)
    val TASK_COLORS: Map<String, Int> = mapOf(
        "엘베" to 0xFF2563EB.toInt(),
        "팔타" to 0xFF0F766E.toInt(),
        "피킹" to 0xFFD97706.toInt(),
        "체킹" to 0xFF0F766E.toInt(),
        "패킹" to 0xFF14B8A6.toInt(),
        "미팅" to 0xFFB45309.toInt(),
        "휴게" to 0xFF94A3B8.toInt(),
        "DD" to 0xFF7C3AED.toInt(),
        "롤테" to 0xFFDB2777.toInt(),
        "상하차" to 0xFF475569.toInt()
    )

    fun taskColor(title: String): Int = TASK_COLORS[title] ?: NAVY

    // 동료 그룹 배지 색 (Muse의 Pv 와 동일)
    val GROUP_COLORS: Map<String, Int> = mapOf(
        "백룸" to 0xFF0F766E.toInt(),
        "1층" to 0xFFD97706.toInt(),
        "TPR" to 0xFF2563EB.toInt(),
        "얼리팀" to 0xFFDB2777.toInt()
    )

    fun groupColor(group: String?): Int = GROUP_COLORS[group] ?: 0xFF64748B.toInt()


    val TASK_CATEGORY: Map<String, String> = mapOf(
        "체킹" to "백룸근무",
        "패킹" to "백룸근무",
        "체패킹" to "백룸근무",
        "피킹" to "1층근무",
        "엘베" to "TPR근무",
        "팔타" to "TPR근무",
        "DD" to "TPR근무",
        "롤테" to "TPR근무",
        "상하차" to "TPR근무"
    )

    fun taskCategory(title: String): String? {
        val trimmed = title.trim()
        return TASK_CATEGORY[trimmed] ?: TASK_CATEGORY[trimmed.uppercase()]
    }
}

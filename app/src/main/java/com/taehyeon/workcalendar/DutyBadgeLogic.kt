package com.taehyeon.workcalendar

import java.util.Locale

/**
 * v1.0.4: 월간 달력 날짜 칸의 직책 배지 — 표시 조건 · 직책별 짧은 배지 매핑 · 대표 배지 선택 · 자리 선택 순수 로직
 * (JVM 단위 테스트 대상).
 *
 * - `DayInfo.duties`(엑셀 하단 직책 표에서 읽은 내 당일 직책)가 있는 근무일에만 배지를 표시합니다.
 * - `OFF` · 빈 날짜(저장된 근무 정보 없음 · 구분 없음) · `duties`가 비어 있는 날에는 표시하지 않습니다.
 * - 직책(`PersonalDuty.role`)마다 짧은 영문 배지와 색을 정해 그립니다.
 *   (`Roll-call notetaker` → `R-Call`, `TPR Duty` → `Duty`, `Backroom Duty` → `BR`, `Return` → `Ret` …)
 * - 하루에 직책이 2건 이상이면 우선순위(`Duty` > `BR` > `R-Call` > `Ret` > 기타 > 알 수 없음)대로
 *   대표 배지 하나를 고르고, 자리가 남을 때만 라벨 뒤에 `+1`처럼 나머지 배지 수를 붙입니다.
 * - 날짜 줄(날짜 숫자 오른쪽)에 전체 라벨이 들어갈 자리가 없으면 소형 칩(`D` · `B` · `R` …),
 *   그래도 안 되면 아래 공휴일 줄 오른쪽, 그것도 안 되면 작은 점으로 겹치지 않게 줄여 그립니다.
 */
object DutyBadgeLogic {

    // ── v1.0.3 호환 상수 (기본 TPR Duty 라벨 · 위치 · 점) ──
    const val FULL_LABEL = "Duty"
    const val COMPACT_LABEL = "D"

    /** 날짜 숫자와 같은 줄(오른쪽) */
    const val ROW_DATE = 0

    /** 날짜 줄 아래 공휴일 이름 옆 줄(오른쪽) */
    const val ROW_SECOND = 1

    /** 글자까지 들어가지 않을 때 대신 그리는 점 지름(dp) */
    const val DOT_DIAMETER_DP = 5f

    /** 전체 라벨을 자리에 맞춰 살짝 줄일 때의 최소 글자 크기(sp) */
    const val MIN_FULL_TEXT_SP = 6f

    // ── v1.0.4 배지 색 (흰 글씨와 대비가 충분한 진한 단색 — 오늘 칸 배경 #DBE7F7 위에서도 선명) ──
    /** `TPR Duty` — v1.0.3의 Duty 배지와 같은 파랑 (WcColors.TPR.solid) */
    const val COLOR_DUTY = 0xFF2563EB.toInt()

    /** `Backroom Duty` — 차분한 진한 청록 (WcColors.BACKROOM.solid) */
    const val COLOR_BACKROOM = 0xFF0F766E.toInt()

    /** `Roll-call notetaker` — 보라 (Duty 파랑 · BR 청록과 또렷이 구분) */
    const val COLOR_ROLL_CALL = 0xFF7C3AED.toInt()

    /** `Return`(DD/NDD) — 진한 호박색 */
    const val COLOR_RETURN = 0xFFB45309.toInt()

    /** 그 외 하단 직책 · 알 수 없는 직책 — 슬레이트 */
    const val COLOR_OTHER = 0xFF475569.toInt()

    // ── 대표 배지 우선순위 (작을수록 우선): Duty > BR > R-Call > Ret > 기타 > 알 수 없음 ──
    const val PRIORITY_DUTY = 0
    const val PRIORITY_BACKROOM = 1
    const val PRIORITY_ROLL_CALL = 2
    const val PRIORITY_RETURN = 3
    const val PRIORITY_OTHER = 4
    const val PRIORITY_UNKNOWN = 5

    /** 직책 하나에 대응하는 짧은 배지. [compact]는 자리가 아주 좁을 때 쓰는 소형 칩 문구. */
    data class Badge(
        val label: String,
        val compact: String,
        val color: Int,
        val priority: Int
    )

    val DUTY = Badge(FULL_LABEL, COMPACT_LABEL, COLOR_DUTY, PRIORITY_DUTY)
    val BACKROOM = Badge("BR", "B", COLOR_BACKROOM, PRIORITY_BACKROOM)
    val ROLL_CALL = Badge("R-Call", "R", COLOR_ROLL_CALL, PRIORITY_ROLL_CALL)
    val RETURN = Badge("Ret", "RT", COLOR_RETURN, PRIORITY_RETURN)

    // ── 그 외 실제 데일리태스크 엑셀 하단 직책 표의 역할들 → 짧은 영문 약칭 ──
    val PACK = Badge("Pack", "PK", COLOR_OTHER, PRIORITY_OTHER)
    val HYBRID = Badge("Hyb", "H", COLOR_OTHER, PRIORITY_OTHER)
    val AIR = Badge("Air", "A", COLOR_OTHER, PRIORITY_OTHER)
    val PTAG = Badge("P-tag", "PT", COLOR_OTHER, PRIORITY_OTHER)
    val SLM = Badge("SLM", "S", COLOR_OTHER, PRIORITY_OTHER)
    val TSP = Badge("TSP", "T", COLOR_OTHER, PRIORITY_OTHER)
    val SHORT = Badge("Short", "Sh", COLOR_OTHER, PRIORITY_OTHER)
    val JIT = Badge("JIT", "J", COLOR_OTHER, PRIORITY_OTHER)
    val SSFA = Badge("SSFA", "SS", COLOR_OTHER, PRIORITY_OTHER)
    val FS = Badge("FS", "F", COLOR_OTHER, PRIORITY_OTHER)
    val TT = Badge("TT", "T", COLOR_OTHER, PRIORITY_OTHER)
    val BACKFLOW = Badge("BF", "B", COLOR_OTHER, PRIORITY_OTHER)
    val CASY = Badge("CASY", "CA", COLOR_OTHER, PRIORITY_OTHER)
    val UNCONFIRMED = Badge("Unc", "U", COLOR_OTHER, PRIORITY_OTHER)
    val INTERNAL_ORDER = Badge("IO", "I", COLOR_OTHER, PRIORITY_OTHER)

    /** 어떤 역할에도 맞지 않는 직책(빈 역할 포함) — 가장 낮은 우선순위 */
    val UNKNOWN = Badge("Role", "?", COLOR_OTHER, PRIORITY_UNKNOWN)

    /** 알려진 모든 배지 (매핑표 · 테스트용) */
    val ALL_BADGES: List<Badge> = listOf(
        DUTY, BACKROOM, ROLL_CALL, RETURN,
        PACK, HYBRID, AIR, PTAG, SLM, TSP, SHORT, JIT, SSFA, FS, TT, BACKFLOW, CASY, UNCONFIRMED, INTERNAL_ORDER,
        UNKNOWN
    )

    /**
     * 직책 문자열 비교용 정규화 — 대소문자 · 공백 · 하이픈 · 구두점을 무시하고 글자 · 숫자(한글 포함)만 남깁니다.
     *  예: `Roll-call notetaker` → `rollcallnotetaker`, `TPR  Duty` → `tprduty`, `Stock & P-tag / Rack66` → `stockptagrack66`
     */
    fun normalize(role: String?): String {
        if (role == null) return ""
        val lower = role.lowercase(Locale.ROOT)
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            if (ch.isLetterOrDigit()) sb.append(ch)
        }
        return sb.toString()
    }

    /**
     * 직책(`PersonalDuty.role`) 하나를 짧은 배지로 바꿉니다.
     *  - `Roll-call notetaker` (대소문자 · 공백 · 하이픈 무시) → `R-Call`
     *  - `TPR Duty` → `Duty`, `Backroom Duty` → `BR`, `Return`(DD/NDD) → `Ret`
     *  - 그 외 실제 엑셀 역할 → 짧은 영문 약칭, 모르는 역할 · 빈 역할 → `Role`
     */
    fun badgeFor(role: String?): Badge {
        val n = normalize(role)
        if (n.isEmpty()) return UNKNOWN
        return when {
            // ── 우선순위 배지 4종 ──
            n.contains("rollcall") -> ROLL_CALL
            n.contains("backroomduty") -> BACKROOM
            n.contains("duty") -> DUTY
            n.contains("tsp") && n.contains("return") -> TSP
            n.contains("return") -> RETURN
            n == "dd" || n == "ndd" -> RETURN
            // ── 그 외 하단 직책 (실제 엑셀 역할 기준) ──
            n.contains("hybrid") -> HYBRID
            n.contains("slm") -> SLM
            n.contains("shortage") || n.contains("추가오더") -> SHORT
            n.contains("jit") -> JIT
            n.contains("ssfa") -> SSFA
            n.startsWith("fs") -> FS
            n.contains("tthandover") || n.startsWith("tt") -> TT
            n.contains("backflow") -> BACKFLOW
            n.contains("casy") -> CASY
            n.contains("unconfirmed") -> UNCONFIRMED
            n.contains("internalorder") -> INTERNAL_ORDER
            n.contains("checkingpacking") || n.contains("checking") || n.contains("packing") -> PACK
            n.contains("ptag") || n.contains("stock") -> PTAG
            n.contains("airpick") -> AIR
            n == "backroom" -> BACKROOM
            else -> UNKNOWN
        }
    }

    /**
     * 이 날짜 칸에 직책 배지를 표시할지 (v1.0.3과 동일).
     *  - 빈 날짜(null) · duties 없음 · OFF · 구분(type)이 비어 있는 날은 표시하지 않습니다.
     */
    fun shouldShow(day: DayInfo?): Boolean {
        if (day == null) return false
        if (day.duties.isEmpty()) return false
        val type = day.type.trim()
        if (type.isEmpty()) return false
        if (type.equals("OFF", ignoreCase = true)) return false
        return true
    }

    /** 그날의 모든 직책을 배지로 바꾼 목록 (표시하지 않는 날은 빈 목록). */
    fun badgesFor(day: DayInfo?): List<Badge> {
        if (day == null || !shouldShow(day)) return emptyList()
        return day.duties.map { badgeFor(it.role) }
    }

    /**
     * 그날 대표 배지 — 우선순위 `Duty` > `BR` > `R-Call` > `Ret` > 기타 > 알 수 없음.
     * 같은 우선순위면 직책 표에 먼저 나온 쪽을 고릅니다. 표시하지 않는 날은 null.
     */
    fun primaryBadge(day: DayInfo?): Badge? {
        var best: Badge? = null
        for (b in badgesFor(day)) {
            if (best == null || b.priority < best.priority) best = b
        }
        return best
    }

    /**
     * 대표 배지 말고 더 있는 다른 배지 수 (`+1` 표시용).
     * 같은 배지로 합쳐지는 직책(예: `SSFA safety modify` · `SSFA empty buffer`)은 세지 않습니다.
     */
    fun extraCount(day: DayInfo?): Int {
        val primary = primaryBadge(day) ?: return 0
        return badgesFor(day).map { it.label }.distinct().count { it != primary.label }
    }

    /** 대표 배지 라벨 (표시하지 않는 날은 null). v1.0.3 호환. */
    fun labelFor(day: DayInfo?): String? = primaryBadge(day)?.label

    /** 자리가 남을 때 대표 배지 뒤에 붙일 라벨 (예: `Duty+1`, 남는 배지가 없으면 `Duty`). */
    fun labelWithExtra(badge: Badge, extra: Int): String =
        if (extra > 0) "${badge.label}+$extra" else badge.label

    /** 배지 그리기 결과. dotOnly = true면 글자 없이 작은 점만 그립니다. */
    data class Placement(
        val label: String,
        val row: Int,
        val dotOnly: Boolean = false
    )

    /** 전체(full) 배지 후보 한 가지 — 문구와 그 문구를 그릴 때의 배지 전체 폭(글자 + 좌우 여백, px). */
    data class Variant(val label: String, val widthPx: Float)

    /**
     * 남은 자리에 맞는 배지 모양·위치를 고릅니다 (v1.0.3과 같은 순서).
     *  날짜 줄 full → 날짜 줄 소형 칩 → 아래 줄 full → 아래 줄 소형 칩 → 날짜 줄 점 → 아래 줄 점 → 생략
     *
     * @param dateRowSpacePx 날짜 줄에서 날짜 숫자(오늘 배지 포함)와 부분 연차·연장 마커를 뺀 남은 폭(px)
     * @param secondRowSpacePx 아래 줄에서 공휴일 이름을 뺀 남은 폭(px)
     * @param fullBadgeWidthPx 전체 배지 폭(글자 + 좌우 여백, px)
     * @param compactBadgeWidthPx 소형 칩 전체 폭(px)
     * @param dotDiameterPx 글자까지 들어가지 않을 때 대신 그릴 점 지름(px)
     */
    fun choose(
        dateRowSpacePx: Float,
        secondRowSpacePx: Float,
        fullBadgeWidthPx: Float,
        compactBadgeWidthPx: Float,
        dotDiameterPx: Float,
        fullLabel: String = FULL_LABEL,
        compactLabel: String = COMPACT_LABEL
    ): Placement? = chooseFrom(
        dateRowSpacePx = dateRowSpacePx,
        secondRowSpacePx = secondRowSpacePx,
        fullVariants = listOf(Variant(fullLabel, fullBadgeWidthPx)),
        compactLabel = compactLabel,
        compactBadgeWidthPx = compactBadgeWidthPx,
        dotDiameterPx = dotDiameterPx
    )

    /**
     * 여러 전체(full) 후보(예: `Duty+1` → `Duty` → 글자를 살짝 줄인 `R-Call`)를 우선 순서대로 받아
     * `choose`와 같은 순서(날짜 줄 full → 날짜 줄 소형 칩 → 아래 줄 full → 아래 줄 소형 칩 → 점)로 고릅니다.
     */
    fun chooseFrom(
        dateRowSpacePx: Float,
        secondRowSpacePx: Float,
        fullVariants: List<Variant>,
        compactLabel: String,
        compactBadgeWidthPx: Float,
        dotDiameterPx: Float
    ): Placement? {
        for (v in fullVariants) if (v.widthPx <= dateRowSpacePx) return Placement(v.label, ROW_DATE)
        if (compactBadgeWidthPx <= dateRowSpacePx) return Placement(compactLabel, ROW_DATE)
        for (v in fullVariants) if (v.widthPx <= secondRowSpacePx) return Placement(v.label, ROW_SECOND)
        if (compactBadgeWidthPx <= secondRowSpacePx) return Placement(compactLabel, ROW_SECOND)
        if (dotDiameterPx <= dateRowSpacePx) return Placement("", ROW_DATE, dotOnly = true)
        if (dotDiameterPx <= secondRowSpacePx) return Placement("", ROW_SECOND, dotOnly = true)
        return null
    }
}

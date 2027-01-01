package com.taehyeon.workcalendar

/** 업데이트 내역 한 버전. */
data class ChangelogEntry(
    val version: String,
    val date: String,
    val title: String,
    val items: List<String>
)

/**
 * 앱에 내장된 버전 · 업데이트 내역.
 *  - 설정 · 연동 시트의 '📋 버전 · 업데이트 내역' 섹션에서 사용합니다.
 *  - 개인정보(실명 · 연락처 · 이메일)는 넣지 않습니다. 개발자 표기는 닉네임만 사용합니다.
 */
object AppChangelog {

    const val DEVELOPER = "맥스 (Max)"
    const val USAGE_NOTICE = "비상업적 · 내부 직원 전용 (상업적 이용 · 판매 · 무단 재배포 금지)"

    /** 현재 앱 버전 (build.gradle.kts 의 versionName). */
    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /** 이 버전의 배포 날짜 (build.gradle.kts 의 BUILD_DATE). */
    val buildDate: String get() = BuildConfig.BUILD_DATE

    /** v1.0.5 월간 위젯 직책 배지 + v1.0.4 직책별 짧은 배지 + v1.0.3 달력 칸 Duty 배지 + v1.0.2 당일 내 직책 · 이름 선택 · 얼리 제외 + v1.0.1 화면 켜짐 알람 수정 + v1.0.0 첫 공식 출시 안내만 담습니다. */
    val ENTRIES: List<ChangelogEntry> = listOf(
        ChangelogEntry(
            version = "1.0.5",
            date = "2027-01-01",
            title = "월간 위젯에도 직책별 짧은 배지",
            items = listOf(
                "🏷️ 홈 화면 월간 위젯에서도 앱 달력과 똑같이 직책별 짧은 색 배지를 보여 줘요 — `TPR Duty` → `Duty`(파랑) · `Backroom Duty` → `BR`(청록) · `Roll-call notetaker` → `R-Call`(보라) · `Return` → `Ret`(호박) · 그 외는 슬레이트",
                "📐 위젯 칸도 날짜 줄 전체 라벨 → 글자를 살짝 줄인 전체 라벨(최소 4.5sp) → 소형 칩(`D` · `B` · `R` · `RT`) → 아래 공휴일 줄 → 작은 점 순서로 줄여 날짜 · 오늘 배지 · 부분 연차/연장 마커 · 공휴일과 겹치지 않아요",
                "2️⃣ 직책이 여러 개면 우선순위(Duty > BR > R-Call > Ret > 기타)대로 대표 배지 하나를 고르고 자리가 남으면 `+1`을 붙여요",
                "🚫 OFF · 빈 날짜 · 직책이 없는 날에는 표시하지 않고, 오늘 태스크 위젯의 `직책 ...` 줄은 그대로예요"
            )
        ),
        ChangelogEntry(
            version = "1.0.4",
            date = "2027-01-01",
            title = "달력 칸 직책별 짧은 배지",
            items = listOf(
                "🏷️ 달력 칸 배지가 직책마다 다르게 보여요 — TPR Duty → `Duty`, Backroom Duty → `BR`, Roll-call notetaker → `R-Call`, Return → `Ret`",
                "🔤 그 외 직책도 읽기 쉬운 짧은 약칭으로 보여 줘요 — Checking/Packing → `Pack`, Air Pick → `Air`, Stock & P-tag → `P-tag`, Hybrid check → `Hyb`, SLM → `SLM`, TSP Return → `TSP`, JIT Hunter → `JIT`, SSFA → `SSFA`, FS → `FS`, TT handover → `TT`, CASY → `CASY` 등",
                "🎨 직책마다 색을 달리했어요 — 파랑(`Duty`) · 청록(`BR`) · 보라(`R-Call`) · 호박(`Ret`) · 슬레이트(그 외)",
                "2️⃣ 하루에 직책이 2건 이상이면 우선순위(Duty > BR > R-Call > Ret > 기타)대로 대표 배지 하나를 고르고, 자리가 남으면 `+1`을 붙여요",
                "📐 자리가 모자라면 글자를 살짝 줄이거나 소형 칩(`D` · `B` · `R`) → 아래 공휴일 줄 오른쪽 → 작은 점 순서로 줄여 날짜 · 공휴일과 겹치지 않게 표시하고, OFF · 빈 날짜 · 직책이 없는 날에는 표시하지 않아요"
            )
        ),
        ChangelogEntry(
            version = "1.0.3",
            date = "2027-01-01",
            title = "달력 칸에 Duty 배지 표시",
            items = listOf(
                "🏷️ 월간 달력 날짜 칸에 작은 `Duty` 배지를 보여 줘요 — 그날 내 개인 직책(TPR Duty · Backroom Duty 등)이 있는 날만 표시",
                "📐 자리가 모자라면 한 글자 소형 칩(`D`) → 아래 줄 오른쪽 → 작은 점 순서로 줄여 날짜 · 근무 시간 · 공휴일과 겹치지 않게 표시",
                "🚫 OFF · 빈 날짜 · 직책이 없는 날에는 표시하지 않아요",
                "🗂️ 날짜를 누르면 열리는 상세 화면의 `오늘 내 직책` · `이 날 내 직책` 카드는 그대로예요"
            )
        ),
        ChangelogEntry(
            version = "1.0.2",
            date = "2027-01-01",
            title = "당일 내 직책 표시 · 이름 선택 · 얼리 제외",
            items = listOf(
                "🧑‍💼 엑셀 아래 직책 표에서 그날 내 직책(역할 · 시간)을 읽어 '시간대별 업무' 맨 위에 카드로 보여 줘요 — TPR Duty · Return · Backroom Duty · Checking/Packing · Roll-call notetaker 등",
                "🧩 오늘 태스크 위젯에도 내 직책을 한 줄로 보여 줘요",
                "👤 내 이름은 직접 적지 않고 엑셀 명단에서 선택해요 — 실시간 검색과 스크롤 목록, 얼리(E) 근무자는 모두 제외",
                "📋 마지막으로 가져온 엑셀의 이름 명단을 기억해 설정의 '내 이름'에서 언제든 다시 고를 수 있어요",
                "💾 날짜별로 저장되는 일정에 당일 직책도 함께 저장돼요"
            )
        ),
        ChangelogEntry(
            version = "1.0.1",
            date = "2027-01-01",
            title = "화면이 켜진 상태에서도 알람이 바로 울려요",
            items = listOf(
                "🔔 화면이 켜져 있을 때(홈 화면 · 다른 앱 사용 중)에도 알람 소리 · 진동이 즉시 울려요 — 포그라운드 알람 서비스가 알람 볼륨으로 바로 재생",
                "⏰ 상단 알림에서 바로 끄기 · 5분 뒤 다시 울림을 누를 수 있어요",
                "📳 알람이 울리는 동안은 화면이 꺼지지 않고, 끄면 소리 · 진동 · 알림이 한 번에 정리돼요",
                "⏱️ 아무도 끄지 않아도 15분이 지나면 안전하게 자동으로 멈춰요"
            )
        ),
        ChangelogEntry(
            version = "1.0.0",
            date = "2027-01-01",
            title = "근무 달력 첫 출시",
            items = listOf(
                "📅 한 화면 월 달력: 근무(TPR근무 · 1층근무 · 백룸근무 · 근무 · 특근 · OFF · 연차 · 병가) · 한글 공휴일 · 오늘 강조. 날짜를 누르면 시간대별 업무 · 같이 근무하는 동료 · 구분·시간 수정 · 메모, 좌우 스와이프로 전날·다음날 이동",
                "🕒 시간단위 연차(1일 = 8시간) · 부분 연차 · 연장근무, 연차 규정에 맞춘 잔여 연차 계산(1년차 연 20일, 2년마다 +1일, 최대 25일)",
                "📥 구글 캘린더 연동 · 엑셀(.xlsx) 공유·링크 가져오기 · JSON 내보내기/가져오기",
                "🧩 홈 화면 위젯 3종(월간 달력 · 오늘 태스크 · 연차·병가) · 달력 배경(워터마크 · 순백 · 내 사진) · 날짜별 메모",
                "⏰ 출근 알람: 11:30 · 12:30 근무에 맞춰 울리는 여러 알람(개별 ON/OFF · 시간 추가 · 삭제 · 기본값 복원), 모든 출근 알람 끄기 · 다음 알람 건너뛰기, 별도 알람(반복 · 1회성), 알람 울림 화면(끄기 · 5분 뒤 다시 울림)",
                "🔔 알람음: 기본 알람음 · 기본 벨소리 · 시스템 알람음·벨소리 · 폰의 음악 파일 · 무음(진동만), 미리듣기, 진동 함께 울리기",
                "🔊 알람 소리 크기 슬라이더: 설정 → 알람음 · 음악에서 폰의 알람 볼륨을 0%부터 최대 단계까지 바로 조절하고, 옆면 볼륨 버튼을 눌러도 알람 볼륨이 조절돼요. 미리듣기 중에도 크기가 바로 바뀌어요",
                "🔄 앱 업데이트 확인(GitHub Releases) · 피드백 보내기 · 비상업적 내부 직원 전용"
            )
        )
    )
}

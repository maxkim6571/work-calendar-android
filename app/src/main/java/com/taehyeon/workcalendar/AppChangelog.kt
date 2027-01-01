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

    /** v1.0.1 화면 켜짐 알람 수정 + v1.0.0 첫 공식 출시 안내만 담습니다. */
    val ENTRIES: List<ChangelogEntry> = listOf(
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

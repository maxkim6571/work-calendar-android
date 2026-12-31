package com.taehyeon.workcalendar

/** 업데이트 내역 한 버전. */
data class ChangelogEntry(
    val version: String,
    val date: String,
    val title: String,
    val items: List<String>
)

/**
 * 앱에 내장된 버전 · 업데이트 내역 (v1.3.1).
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

    val ENTRIES: List<ChangelogEntry> = listOf(
        ChangelogEntry(
            version = "1.3.1",
            date = "2026-12-31",
            title = "오늘 날짜 포커스 강화 · 위젯 진입 시 오늘 달력 맨 위로 · 한 화면 핏",
            items = listOf(
                "🎯 오늘 날짜 강조 강화: IKEA 블루(#0058AB) 2.5dp 테두리 + IKEA 블루 둥근 배지 위 흰색 반전 숫자 + IKEA 옐로 '오늘' 배지(사진·워터마크·커스텀 배경 위에서도 선명)",
                "📅 월간 위젯도 같은 톤으로 오늘 날짜 강조(굵은 IKEA 블루 테두리 · 파란 숫자 배지 · 노란 '오늘' 배지)",
                "👆 위젯 3종(월간 달력 · 오늘 태스크 · 연차·병가)을 누르면 열려 있던 시트/다이얼로그를 닫고 오늘 월 · 오늘 날짜 포커스 · 스크롤 맨 위로 열림",
                "🖥 한 화면 핏: 화면 높이와 주 수(5주/6주)에 맞춰 달력 셀 높이를 자동 계산 → 월 헤더부터 마지막 주까지 위·아래 잘림 없이 한 화면에 표시",
                "🌙 자정이 지나 앱으로 돌아오면 오늘 포커스를 실제 오늘로 자동 갱신",
                "🚀 GitHub 자동 Release 배포 (v1.3.1)"
            )
        ),
        ChangelogEntry(
            version = "1.3.0",
            date = "2026-12-31",
            title = "출근 알람 하단 설명 박스 제거(설정 화면 간소화)",
            items = listOf(
                "🧹 ⚙ 설정 → ⏰ 출근 알람 제목 아래의 긴 회색 설명 박스 제거(설정 화면 간소화)",
                "🚀 GitHub 자동 Release 배포 (v1.3.0)"
            )
        ),
        ChangelogEntry(
            version = "1.2.9",
            date = "2026-12-31",
            title = "기본 알람음 재생 오류 수정 · 다단계 폴백 · 앱 내장 알람음",
            items = listOf(
                "🔧 기본 알람음 미리듣기·실제 알람 재생 오류 수정: 가상 설정 URI(content://settings/system/alarm_alert)를 MediaPlayer 가 열지 못하던 문제 → 실제 오디오 URI(getActualDefaultRingtoneUri)를 먼저 시도",
                "🔁 다단계 폴백: 선택한 알람음·음악 → 기본 알람음(실제 URI → 설정 URI) → 기본 벨소리 → 기본 알림음 순서로 MediaPlayer·Ringtone 양쪽 재생 시도",
                "🎵 앱 내장 알람음(res/raw/default_commute_alarm.wav) 추가 — 폰의 기본 알람음이 없거나 막혀 있어도 재생되며, 최후에는 ToneGenerator 비프음으로 울림",
                "💬 미리듣기·알람 화면 안내 개선: 기본 알람음 대신 어떤 소리(기본 벨소리 / 앱 내장 알람음)로 재생했는지 알려 줌",
                "🎚 알람 ON/OFF 스위치 색 대비 개선: 켜짐(남색 트랙·흰 손잡이) / 꺼짐(연회색 트랙·회청색 손잡이)",
                "🚀 GitHub 자동 Release 배포 (v1.2.9)"
            )
        ),
        ChangelogEntry(
            version = "1.2.8",
            date = "2026-12-31",
            title = "인앱 자동 출근 알람 · 여러 알람 관리 · 알람음/음악 선택 · 끄기/건너뛰기",
            items = listOf(
                "⏰ 인앱 자동 출근 알람: 11:30 출근 → 기본 09:00·09:30·10:00·10:20, 12:30 출근 → 기본 09:00·09:30·10:00·11:00·11:20 (OFF·전일 연차·전일 병가 자동 패스, 부분 연차는 출근 시작 전부터면 생략)",
                "📱 시계 앱에 알람이 쌓이지 않고 앱 안에 다음 알람 1건만 예약(AlarmManager.setAlarmClock) — 울리거나 끄면 그다음 알람 자동 재예약 · 재부팅 후 자동 복원",
                "➕ 여러 알람 직접 관리: 11:30 / 12:30 그룹별로 「+ 시간 추가」(시간 선택) · 알람마다 개별 ON/OFF 스위치 · 삭제(✕) · 기본값 복원",
                "⏹ 알람 끄기: 전체 ON/OFF 스위치 + 「모든 출근 알람 끄기」(예약 취소 · 울리는 알람 즉시 정지) + 「다음 알람 건너뛰기」(그날 하루 건너뛰고 다음 출근일부터 자동 재개)",
                "🔔 알람 울림 화면: 기본 알람음 + 진동 + 큰 「끄기」 · 「5분 뒤 다시 울림」(잠금화면 위 표시) + 알림 상단 「끄기」 액션",
                "🎵 알람음·음악 선택: 기본 알람음 · 시스템 알람음·벨소리 · 폰의 음악 파일(영구 읽기 권한) · 무음(진동만) + 미리듣기/중지 + 재생 실패 시 기본 알람음 자동 폴백",
                "⚙ 설정 → ⏰ 출근 알람: 다음 알람 표시 · 빠진 권한 안내 배너(알림 · 정확한 알람 · 전체 화면 알림 · 배터리 최적화) · 「🔔 5초 뒤 테스트 알람」",
                "🚀 GitHub 자동 Release 배포 (v1.2.8)"
            )
        ),
        ChangelogEntry(
            version = "1.2.7",
            date = "2026-12-30",
            title = "사용 방법 접기 · 달력 배경 · 날짜별 메모 · 위젯 3종 · 피드백",
            items = listOf(
                "📖 사용 방법 기본 접힘: 얇은 1줄 「사용 방법 보기 ▾」 토글로 펼치기 / 접기",
                "🖼 달력 배경 직접 설정: IKEA 워터마크 · 없음(순백) · 내 사진 선택 + 투명도 5~40% (실시간 반영 · 위젯에도 적용)",
                "📝 날짜별 메모장: 날짜 상세 4번째 「메모」 탭에서 당일 이슈·인수인계·특이사항 저장 — 달력 주황 점, 오늘/다가오는 근무 카드 1줄 요약, 캘린더 동기화·엑셀 업로드에서도 보존",
                "🧩 홈 화면 위젯 3종: 「근무 달력 (월간)」 · 「근무 달력 (오늘 태스크)」 · 「근무 달력 (연차·병가)」 — 리사이즈해도 1:1 비율 유지(fitCenter) + ↻ 새로고침",
                "💬 피드백 · 개선 건의 기능 추가 (GitHub Issues 연동 + 카톡용 복사) — 버그 신고 / 개선 아이디어 / 기타",
                "🚀 GitHub 자동 Release 배포 (v1.2.7)"
            )
        ),
        ChangelogEntry(
            version = "1.2.6",
            date = "2026-12-30",
            title = "시간단위 연차 · 부분 연차 · 연장근무",
            items = listOf(
                "🕒 시간단위 연차 (1일 = 8시간): 1~8시간 선택(4시간 반차 · 8시간 전일), 잔여는 '19일 4시간'처럼 정확하게 표시",
                "⏰ 근무일 부분 연차: 몇 시부터 몇 시까지 연차 썼는지(예: 17:30~20:30 → 3시간) 자동 계산·기록",
                "🔄 하단 배지 「근무」 → 「연장근무」로 교체: 0.5~4시간 선택·직접 입력, 월 합계 시간 표시 (달력·위젯에 +2h)",
                "🎨 색상 40종 확장: 파스텔 24 + 비비드·진한 색 16 (네이비 · 이케아 딥 블루 · 에메랄드 · 와인 등)",
                "🚀 GitHub 자동 Release 배포 (v1.2.6)"
            )
        ),
        ChangelogEntry(
            version = "1.2.5",
            date = "2026-12-30",
            title = "위젯 크기 조절 시 글자 비율 1:1 유지",
            items = listOf(
                "🪟 위젯을 세로·가로로 늘려도 글자가 찌그러지지 않고 1:1 비율 유지 (동적 리사이즈 렌더링 · fitCenter)",
                "🪟 세로로 길게 늘리면 달력 칸(행 높이)이 넓어지고 글자 크기 · 모서리 · 뱃지 · 테두리는 원래 비율 유지",
                "🪟 위젯 크기 변경(onAppWidgetOptionsChanged) · 새로고침 · 앱 수정 시 실제 위젯 크기에 딱 맞는 선명한 비트맵으로 다시 그리기",
                "🚀 GitHub 자동 Release 배포 적용"
            )
        ),
        ChangelogEntry(
            version = "1.2.4",
            date = "2026-12-30",
            title = "GitHub 인앱 자동 업데이트 · 버전 · 업데이트 내역",
            items = listOf(
                "🔄 앱 업데이트 확인: GitHub Releases 최신 버전 확인 → 새 버전 다운로드 → 시스템 설치창 자동 실행",
                "📋 설정 · 연동에 현재 버전(v1.2.4) · 업데이트 날짜(2026-12-30) · 개발자(맥스 (Max)) 표시",
                "📋 버전별 업데이트 내역(v1.2.4 ~ v1.0.0) 보기 추가",
                "🌐 GitHub 공개 저장소(maxkim6571/work-calendar-android) Release 배포 — 공휴일만 내장된 클린 버전",
                "📄 비상업적 · 내부 직원 전용 이용 안내 · LICENSE 추가"
            )
        ),
        ChangelogEntry(
            version = "1.2.3",
            date = "2026-12-30",
            title = "바텀시트 스크롤 닫힘 수정 · 색상 24종 · 표시 이름 변경",
            items = listOf(
                "바텀시트를 스크롤하다 실수로 닫히던 버그 수정 (NestedScrollView · 드래그 잠금)",
                "'원래 스케줄' 텍스트 잘림 해결 (2줄 배치)",
                "🎨 구분별 색상 24종 프리셋 + 기본색 복원",
                "🏷 8개 구분(TPR근무·1층근무·백룸근무·근무·특근·OFF·연차·병가) 표시 이름 변경"
            )
        ),
        ChangelogEntry(
            version = "1.2.2",
            date = "2026-12-30",
            title = "이케아 공식 연차 규정 · IKEA 간판 아이콘 · 달력 워터마크",
            items = listOf(
                "이케아코리아 공식 연차 규정 (1년 미만 월차 최대 11일 · 1년차 연 20일 · 매 2년마다 +1일 · 최대 25일)",
                "이케아 블루·노랑 런처 아이콘 + 공식 IKEA 간판",
                "월 헤더 미니 간판 배지 · 달력 배경 워터마크"
            )
        ),
        ChangelogEntry(
            version = "1.2.1",
            date = "2026-12-30",
            title = "달력 가로 스와이프 세로 흔들림 수정",
            items = listOf(
                "달력을 좌우로 넘길 때 화면이 위아래로 흔들리던 문제 수정"
            )
        ),
        ChangelogEntry(
            version = "1.2.0",
            date = "2026-12-30",
            title = "공유 시트 수신 · 순수 Kotlin .xlsx 파서 · 링크 가져오기",
            items = listOf(
                "순수 Kotlin 경량 .xlsx 파서 (외부 라이브러리 없음)",
                "공유 시트(ACTION_SEND · ACTION_VIEW)로 엑셀 · JSON 받기",
                "링크 붙여넣기로 가져오기 (구글 시트 자동 변환 · 회사 로그인 링크 안내)"
            )
        ),
        ChangelogEntry(
            version = "1.1.1",
            date = "2026-12-30",
            title = "하단 버튼 2줄 배치 · 고정 서명 키",
            items = listOf(
                "하단 연차·병가 잔여 알약 + 원형 버튼 4개를 2줄 레이아웃으로 수정",
                "업데이트마다 같은 고정 디버그 서명 키 적용 (덮어쓰기 설치 가능)"
            )
        ),
        ChangelogEntry(
            version = "1.1.0",
            date = "2026-12-30",
            title = "구글 캘린더 연동",
            items = listOf(
                "기기 CalendarContract에서 근무 · OFF 일정 읽기 (읽기 전용)",
                "동기화할 캘린더 여러 개 선택 · 덮어쓰기 보호 규칙"
            )
        ),
        ChangelogEntry(
            version = "1.0.0",
            date = "2026-12-30",
            title = "근무 달력 첫 출시",
            items = listOf(
                "월 달력 · 날짜별 시간대 업무 · 같이 근무 동료 · 연차/병가",
                "홈 화면 5×5 위젯 · 구분별 8색 배지 · 다가오는 근무"
            )
        )
    )
}

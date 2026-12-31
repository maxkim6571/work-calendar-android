# 📅 근무 달력 (Work Calendar) — Android 앱 + 홈 화면 위젯

회사 근무 일정을 한눈에 보고, 시간대별 업무와 같이 근무하는 동료를 확인하는 **네이티브 Kotlin + XML 안드로이드 앱**과 **홈 화면 위젯 3종**입니다.

- **현재 버전**: `v1.3.9` (versionCode 23)
- **업데이트 날짜**: `2027-01-01`
- **개발자**: 맥스 (Max)
- **이용 범위**: **비상업적 · 내부 직원 전용 (상업적 이용 · 판매 · 무단 재배포 금지)** — 자세한 내용은 [`LICENSE`](LICENSE) 참고
- **패키지명**: `com.taehyeon.workcalendar`
- **지원**: Android 8.0(API 26) 이상 / 대상 Android 15(API 35)

> ⚠️ 이 저장소와 Release APK에는 **개인 일정 · 실명 · 동료 명단 · 회사 내부 문서 · 서명 키가 들어 있지 않습니다.** 내장 `schedule.json`은 공휴일만 들어 있는 빈 달력 시드입니다. 개인 근무 데이터는 사용자의 폰 안(`filesDir/schedule_user.json`)에만 저장됩니다.

---

## ✨ 주요 기능

- **월 달력 한 화면**: 오늘 강조 · 오늘로 열기 · 좌우 스와이프로 달 이동 · 한글 공휴일 빨간 날짜 (v1.3.1: 화면 높이·주 수에 맞춘 한 화면 핏 · 위젯 탭 시 오늘 달력 맨 위로 / v1.3.2: 상태바·내비게이션 바 인셋 반영해 위·아래 잘림 없이 한 화면에 / v1.3.3: 상단 동료·다음 근무 줄 숨김으로 달력 확대)
- **근무 블록 8종**: `TPR근무` · `1층근무` · `백룸근무` · `연장근무` · `특근` · `OFF` · `연차` · `병가` (v1.2.6에서 `근무` 배지 자리를 `연장근무`로 교체 · 구글 캘린더 동기화의 내부 `근무`는 그대로 동작)
  - 구분별 **색상 40종 프리셋** — `파스텔 (24)` + `비비드 · 진한 색 (16)` (네이비 · 딥 블루 · 딥 에메랄드 · 와인 · 차콜 블랙 등)과 **기본색 복원**
  - 구분별 **표시 이름 변경**(8종 전체, 내부 타입 키는 그대로 유지)
- **날짜를 누르면 4단 탭**: `시간대별 업무` 타임라인 · `같이 근무` 동료(그룹별 칩, `미팅`·`휴게` 제외) · `구분·시간 수정`(특근으로 바꾸기 · ↩ 되돌리기) · **`메모`**(v1.2.7 — 당일 이슈 · 특이사항 · 인수인계 저장/지우기) — **v1.3.7: 상세 화면을 왼쪽으로 밀면 다음날, 오른쪽으로 밀면 전날**(활성 탭 유지 · 스크롤 맨 위 · 월 경계 달력 동기화 · 미저장 입력 보호, 웹앱 동일)
- **날짜별 메모장 (v1.2.7)**: 메모가 있는 날은 달력 칸 왼쪽 아래 작은 주황 점, 오늘 근무 · 다가오는 근무 카드에 1줄 요약, `오늘 태스크` 위젯 하단에 1줄 표시. 구글 캘린더 동기화 · 엑셀 업로드에서도 메모를 **절대 덮어쓰지 않고 보존**
- **달력 배경 직접 설정 (v1.2.7)**: `⚙ 설정 · 연동 → 🖼 달력 배경`에서 `달력 워터마크`(v1.3.6: 브랜드 표시 없는 달력 모양) · `없음 (순백)` · `내 사진 선택` + **투명도 5~40%** 슬라이더(실시간 반영, 위젯에도 적용). 내 사진은 최대 1280px로 축소·EXIF 회전 보정 후 `filesDir/calendar_bg.jpg`에 저장(추가 권한 불필요)
- **사용 방법 기본 접힘 (v1.2.7)**: 화면 아래 긴 안내 문단은 기본으로 접혀 있고, 얇은 1줄 **`사용 방법 보기 ▾`** 토글을 누르면 펼쳐집니다(`사용 방법 접기 ▴`)
- **연차 · 병가**: 첫 근무일 기준 자동 발생, 공식 연차 규정(1년 미만 월차 최대 11일 · 1년차 연 20일 · 매 2년마다 +1일 · 최대 25일), 연차/병가 사용 내역
- **시간단위 연차 (v1.2.6 · 1일 = 8시간)**: `1~8시간` 선택(`4시간 반차` · `8시간 전일`), 잔여는 `19일 4시간`처럼 정확하게 표시. **근무일 부분 연차**는 `17:30~20:30 → 3시간`처럼 시간대를 고르면 자동 계산되며 기존 근무는 그대로 유지
- **연장근무 (v1.2.6)**: `0.5h ~ 4h` 선택 또는 직접 입력(근무일에 추가 기록 / 단독 `연장근무` 모두 가능), 하단 배지에 월 합계 시간 표시, 달력·위젯에 `+2h` 표시
- **다가오는 근무** · **하단 8개 배지** (탭하면 해당 구분 날짜 목록 · `연차`는 사용 일·시간, `연장근무`는 월 합계 시간)
- **구글 캘린더 연동**: 기기 `CalendarContract`에서 근무 · OFF 일정 읽기(읽기 전용). 동기화할 캘린더 여러 개 선택, 앱에서 직접 수정한 날은 기본 보존
- **엑셀(.xlsx) · JSON 가져오기**:
  - **순수 Kotlin 경량 `.xlsx` 파서**(외부 라이브러리 없음) — 날짜 시트(`YY-MM-DD`)의 30분 슬롯 · 동료별 업무 · 그룹(`백룸`·`TPR`·`얼리팀`·`1층`) 계산
  - **공유 시트 수신**(`ACTION_SEND` / `ACTION_VIEW`) — 쉐어포인트 · 카카오톡 · 내 파일에서 '근무 달력'으로 공유
  - **링크 붙여넣기 가져오기** — 공개 `.xlsx` · `.json` 링크, 구글 시트 링크 자동 변환
  - 가져오기는 날짜별 **안전 병합**: 앱에서 직접 수정한 날(`userEdited`)과 `특근` · `연차` · `병가`인 날의 구분 · 시간 · 원래 스케줄은 보존
- **홈 화면 위젯 3종 (v1.2.7 · 크기 조절 시 1:1 비율 유지 · fitCenter + ↻ 새로고침)**:
  1. **근무 달력 (월간)** — 한 달 근무 달력(기존 5×5 위젯)
  2. **근무 달력 (오늘 태스크)** — 오늘 날짜 · 근무 구분/시간 배지 · 시간대별 내 업무 타임라인(현재 업무 블루 강조) · 당일 메모 1줄
  3. **근무 달력 (연차·병가)** — 연차 잔여(`19일 5시간` 등) · 병가 잔여 2칸 요약 카드 + 오늘 근무 · 이번 달 연장근무 합계
- **피드백 · 개선 건의 (v1.2.7 · 무료 · 무서버)**: `⚙ 설정 · 연동` 하단/버전 · 업데이트 내역의 **`💬 피드백 · 개선 건의`** 버튼 → `버그 신고` / `개선 아이디어` / `기타` 선택 후 내용 작성 → **`GitHub로 보내기`**(GitHub Issues 새 글, 앱 버전 · 기기/OS 자동 첨부) 또는 **`카톡용 복사`**(`[근무 달력 v1.2.7 피드백 · 개선 아이디어]` 형식으로 클립보드 복사). 개인 일정 · 동료 이름 · 메모 내용은 절대 자동 첨부하지 않습니다
- **⏰ 인앱 자동 출근 알람 (v1.2.8)**: `⚙ 설정 · 연동 → ⏰ 출근 알람`에서 켜면 근무표에 맞춰 앱이 직접 출근 알람을 울립니다(시계 앱에 알람이 쌓이지 않음 · 앱 안에 다음 알람 1건만 예약 후 울리면 자동 재예약)
  - 기본값(시작용): `11:30 출근` → `09:00 · 09:30 · 10:00 · 10:20` / `12:30 출근` → `09:00 · 09:30 · 10:00 · 11:00 · 11:20` · `OFF · 전일 연차 · 전일 병가`는 자동 패스(부분 연차는 출근 시작 시각과 같거나 더 이르면 생략)
  - **직접 관리**: `+ 시간 추가`(시간 선택) · 알람마다 개별 `ON/OFF` 스위치 · 삭제(`✕`) · `기본값 복원` (11:30 / 12:30 그룹 각각)
  - **끄기**: 전체 ON/OFF 스위치 · `모든 출근 알람 끄기`(예약 취소 + 울리는 알람 즉시 정지) · `다음 알람 건너뛰기`(그날 하루 건너뛰고 다음 출근일부터 자동 재개) · 울릴 때 큰 `끄기` / `5분 뒤 다시 울림` + 알림 상단 `끄기` 액션
  - **알람음 · 음악 (v1.2.9 다단계 폴백)**: 기본 알람음 · 시스템 알람음/벨소리 · 폰의 음악 파일(영구 읽기 권한) · 무음(진동만) + `▶ 미리듣기` / `■ 중지` · 재생 실패 시 선택한 소리 → 기본 알람음(실제 URI → 설정 URI) → 기본 벨소리 → 기본 알림음 → 앱 내장 알람음 순서로 자동 대체 재생 · 진동 ON/OFF
  - `🔔 5초 뒤 테스트 알람` · 빠진 권한 안내 배너(알림 · 정확한 알람 · 전체 화면 알림 · 배터리 최적화)
  - **⏰ 별도 알람 (v1.3.8 · 반복 + 1회성)**: 출근 알람과 완전히 별개로 `+ 별도 알람 추가` — 유형(`1회성` / `반복`) · 시각(`TimePickerDialog`) · `1회성` 날짜(`DatePickerDialog`) · `반복` 요일 칩(월~일 다중 선택 + `매일` · `평일` · `주말` 빠른 선택) · 라벨(선택, 예: `오일 교환`, `보험 만기`). 목록 행마다 시각 · 날짜/요일 요약 · 라벨 · 개별 `ON/OFF` 스위치 · 탭해서 수정 · `✕` 삭제. **OFF · 연차 · 병가인 날에도 울리고 `모든 출근 알람 끄기` · 출근 알람 전체 스위치의 영향을 받지 않음** (기본값은 빈 목록이라 새로 설치하면 저절로 울리는 별도 알람 없음). 1회성은 울린 뒤 자동으로 꺼지고, 지난 시각은 안내하고 꺼 둔 상태로 저장합니다. 울릴 때는 출근 알람과 같은 알람 화면 · 알림 · 알람음 · 진동을 쓰며 `끄기` · `5분 뒤 다시 울림` · 재부팅 후 재예약도 함께 동작합니다
- **내 이름 설정**: 설정 → 데이터 → **내 이름**에 이름을 저장하면 엑셀에서 내 행을 찾고, 동료 목록에 `(나)`로 표시합니다. (이름은 저장소 · APK에 들어 있지 않습니다.) v1.3.4부터는 공백·괄호 닉네임을 무시하고 단계적으로 찾으며(예: `홍길동` ↔ `홍길동(닉)`), 못 찾으면 엑셀 명단에서 본인 이름을 한 번 고르는 창이 떠 저장 후 바로 반영됩니다. v1.3.5부터 그 창에 실시간 검색창과 스크롤 명단이 보이고, 명단이 비면 이름 직접 입력도 됩니다.
- **인앱 자동 업데이트 (v1.2.4)**: 설정 → **🔄 앱 업데이트 확인**으로 GitHub Releases의 최신 버전을 확인하고 새 버전을 내려받아 설치

---

## 🆕 v1.3.9 (2027-01-01) — 시스템 알람음·벨소리 선택 수정 (기본 벨소리 · 기본 알람음)

- **🐞 증상**: 시스템 선택창에서 `기본 벨소리 (예: 負けないで 벨소리)`를 골라도 앱의 `현재 알람음`에 예전 알람음(`Hangouts Call`)이 그대로 남았습니다.
- **원인**:
  1. 선택창에 `TYPE_ALARM or TYPE_RINGTONE` 으로 열어 화면의 "기본" 항목이 **기본 벨소리**인데, `EXTRA_RINGTONE_DEFAULT_URI` 는 기본 알람음 URI(`content://settings/system/alarm_alert`)를 보내 라벨과 값이 어긋났습니다.
  2. 결과 처리(`onRingtonePicked`)는 `기본 알람음` URI 하나만 "기본"으로 보고, 삼성 등이 돌려주는 **기본 벨소리 URI(`content://settings/system/ringtone`)** 는 일반 곡으로 저장하려 했습니다.
  3. 현재 고른 소리를 `EXTRA_RINGTONE_EXISTING_URI` 로 넘길 때 `폰의 음악 파일`(SAF 문서 URI)은 선택창 목록이 알아보지 못해 체크가 어긋났고, 선택창이 이미 "기본"으로 표시한 항목을 다시 누르면 결과가 오지 않아 아무 변화가 없었습니다.
- **수정**:
  - 기본 벨소리 · 기본 알람음 · 기본 알림음 · 일반 벨소리·음악 URI · null(무음)을 각각 구분해 저장하고, 표시 이름을 `기본 벨소리 (실제 곡명)` / `기본 벨소리` / `기본 알람음` / `기본 알림음 (실제 곡명)`으로 깔끔하게 보여 줍니다.
  - 기본 벨소리 · 기본 알림음은 상징 URI를 저장하되 재생할 때 실제 기본음 URI(`getActualDefaultRingtoneUri`)로 먼저 재생을 시도해 미리듣기 · 실제 알람에서도 그 소리가 울립니다.
  - 선택창 기본 URI를 화면 라벨과 같은 `content://settings/system/ringtone` 으로 보내고, 현재 선택(SAF 문서 URI → MediaStore 오디오 URI 변환 포함)이 체크되도록 했습니다. 선택 결과가 `RESULT_CANCELED` 로 와도 `EXTRA_RINGTONE_PICKED_URI` 가 들어 있으면 반영합니다.
  - 시스템 선택창 없이도 폰의 기본 벨소리를 바로 고르는 **`🎵 기본 벨소리로 설정`** 버튼 추가. (기존 `기본 알람음으로 복원` · `폰의 음악 파일` · `무음 (진동만)` 동작 유지)
  - 별도 알람도 같은 알람음 설정을 재사용하므로 함께 적용됩니다.
- **버전 · 검증**: `versionCode 23` / `versionName "1.3.9"` / `BUILD_DATE "2027-01-01"`, `AppChangelog` 맨 위 `v1.3.9`, `ImportSource` UA `WorkCalendar/1.3.9`
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.3.9`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.3.9) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.3.8 (2026-12-31) — 별도 알람 추가 (반복 · 1회성)

- **⏰ 별도 알람 섹션**: `⚙ 설정 · 연동 → ⏰ 출근 알람` 아래에 `⏰ 별도 알람` 섹션을 추가했습니다. 출근 알람 · 근무표와 완전히 별개로 원하는 알람을 만들 수 있고, 기본값은 빈 목록(새로 설치한 사람에게 저절로 울리는 별도 알람 없음)입니다.
- **추가/수정 다이얼로그**: 유형 `1회성` / `반복` · 시각(`TimePickerDialog`) · `1회성` 날짜(`DatePickerDialog`) · `반복` 요일 칩(월~일 다중 토글 + `매일` · `평일` · `주말` 빠른 선택) · 라벨(`EditText`, 선택 사항 — 예: `오일 교환`, `보험 만기`).
- **목록 행**: 시각(크게) · 날짜/요일 요약 · 라벨 · 개별 `ON/OFF` 스위치 · 탭해서 수정 · `✕` 삭제. 시각이 지난 1회성 알람은 `지난 시각(울리지 않음)`으로 표시하고 꺼 둡니다.
- **독립 동작**: OFF · 연차 · 병가인 날에도 울리고, `모든 출근 알람 끄기` · 출근 알람 전체 ON/OFF · `다음 알람 건너뛰기`의 영향을 받지 않습니다.
- **울림 · 재부팅**: 울릴 때는 출근 알람과 같은 `AlarmRingActivity` · `CommuteAlarmNotifier` · `CommuteAlarmSoundPlayer`를 재사용해 **라벨**과 날짜/요일 요약을 보여 주고 `끄기` · `5분 뒤 다시 울림`이 동작합니다. 1회성은 울린 뒤 자동으로 꺼지고, 반복은 그 알람의 다음 회차만 다시 예약합니다. 출근 알람과 action · requestCode가 달라 같은 시각이어도 둘 다 울리고, `BootReceiver`가 재부팅 · 앱 업데이트 후 활성 별도 알람을 다시 등록합니다.
- **순수 로직 · 테스트**: `CustomAlarmLogic`(정규화 · 다음 울림 시각 · 1회성 자동 끄기 · 목록 편집 · JSON 저장/방어 파싱 · 요약 문구) + `CustomAlarmLogicTest` 추가.
- **버전 · 검증**: `versionCode 22` / `versionName "1.3.8"` / `BUILD_DATE "2026-12-31"`, `AppChangelog` 맨 위 `v1.3.8`, `ImportSource` UA `WorkCalendar/1.3.8`
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.3.8`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.3.8) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.3.7 (2026-12-31) — 일별 상세 화면 좌우 스와이프 (전날 · 다음날)

- **👈👉 좌우 스와이프 이동**: 날짜 상세 바텀시트에서 왼쪽으로 밀면 **다음날(+1일)**, 오른쪽으로 밀면 **전날(-1일)**로 이동합니다. 시트를 닫았다 다시 여는 깜빡임 없이 내용만 짧은 슬라이드·페이드(180ms)로 바뀝니다.
- **🗂 활성 탭 유지 · 스크롤 초기화**: `시간대별 업무` / `같이 근무` / `구분·시간 수정` / `메모` 중 보고 있던 탭을 그대로 유지하고, 날짜를 넘길 때마다 스크롤은 맨 위로 돌아갑니다.
- **📅 월 경계 동기화**: 12월 31일 ↔ 1월 1일처럼 달을 넘어가면 뒤쪽 달력의 표시 월(`viewYear`/`viewMonth`)도 함께 넘어갑니다.
- **🛡 충돌 방지 · 미저장 보호**: `|dx| > touchSlop*2` 이고 `|dx| > |dy|*1.5` 일 때만 가로 제스처로 확정하고(`DaySwipeLogic`), 최소 이동거리 64dp 또는 빠른 튕김(24dp·600dp/s 이상)일 때만 이동합니다. 세로 스크롤·버튼 탭·`EditText`(메모) 조작은 가로채지 않으며, 저장하지 않은 메모·편집 초안이 있으면 토스트로 안내하고 날짜를 넘기지 않습니다.
- **🧪 테스트**: 순수 판정 로직(`DaySwipeLogic`)과 JVM 단위 테스트(`DaySwipeLogicTest`) 추가 — 날짜 이동(월·해·윤년 경계), 수평/수직 의도 판정, 최소 거리·속도 임계값, 탭 유지.
- **🌐 PWA (`gh-pages`)**: 같은 기준의 터치 스와이프를 날짜 상세 모달에 반영(`v1.3.7 Web`).
- **버전 · 검증**: `versionCode 21` / `versionName "1.3.7"` / `BUILD_DATE "2026-12-31"`, `AppChangelog` 맨 위 `v1.3.7`, `ImportSource` UA `WorkCalendar/1.3.7`
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.3.7`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.3.7) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.3.6 (2026-12-31) — 브랜드 마크 · 로고 · 문구 전체 제거 (파랑·노랑 배색 유지)

- **🧹 전수 제거**: 앱 · 위젯 · 아이콘 · 리소스 · 문서 · PWA(`gh-pages`) 전체에서 상표 로고·타원형 워드마크·브랜드 글자를 모두 찾아 제거했습니다 · 저장소 전체 브랜드 이름(영문·한글) 잔존 0건.
  - **월 헤더 (`activity_main.xml`)**: 월 제목 옆 미니 간판 `ImageView` 제거 → 월 제목과 `오늘` 버튼만 깔끔하게 유지
  - **런처 아이콘 (`ic_launcher_foreground.xml`)**: 공식 간판 벡터 → **범용 달력 아이콘**(파란 배경 `#0058AB` + 흰 달력 카드 + 노랑 머리띠 + 고리 2개 + 파랑 체크). 글자·타원 마크 0
  - **달력 배경 워터마크 (`CalendarBackgrounds.kt`)**: 간판 워터마크 → **달력 모양 워터마크**(둥근 달력 테두리 · 노랑 머리띠 · 고리 · 체크). 간판 벡터 파일(코드·드로어블) 삭제, 배경 모드 이름 `pattern` (예전 저장값은 자동으로 새 기본값으로 이어짐)
  - **위젯 3종 (`WidgetCalendarRenderer.kt` · `TodayTaskWidgetRenderer.kt` · `LeaveWidgetRenderer.kt`)**: 파랑·노랑 색 강조는 그대로 두고, 브랜드 이름이 들어간 주석·색상 상수(`ACCENT_BLUE` · `ACCENT_YELLOW` 등)·배경 워터마크를 모두 정리
  - **문구 · 색상 프리셋**: 설정 칩 `달력 워터마크`, 안내 문구 · 연차 안내 · 업데이트 내역 · README 정리, 프리셋 이름 `소프트 블루` · `딥 블루` · `브라이트 옐로`
  - **PWA (`gh-pages`)**: 헤더 간판 SVG·그리드 워터마크 SVG 제거(달력 모양 워터마크로 교체), 아이콘 3종(`icon-180/192/512.png`)을 같은 범용 달력 아이콘으로 교체, `v1.3.6 Web`
- **버전 · 검증**: `versionCode 20` / `versionName "1.3.6"` / `BUILD_DATE "2026-12-31"`, `AppChangelog` 맨 위 `v1.3.6`, `ImportSource` UA `WorkCalendar/1.3.6`, JVM 단위 테스트 145건 전부 통과
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.3.6`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.3.6) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.3.5 (2026-12-31) — 내 이름 선택 팝업에 명단이 안 보이던 버그 수정

- **🐞 원인**: `MainActivity.showMyNamePicker()` 가 `AlertDialog.Builder` 에 `setMessage(...)` 와 `setItems(...)` 를 **동시에** 넘겼습니다. Android 프레임워크는 둘을 함께 주면 `items` 목록을 그리지 않고 메시지와 `취소` 버튼만 표시합니다 → 실기기에서 53명 명단이 전혀 보이지 않았습니다.
- **🛠 수정**: `setMessage` + `setItems` 조합을 없애고 `setView(...)` 커스텀 레이아웃(`LinearLayout`, vertical)으로 교체했습니다 — ① 상단 2줄 안내 `TextView` ② 실시간 검색 `EditText`(공백·대소문자 무시 부분 일치, `NamePickerFilter`) ③ 고정 높이 `ListView`(화면 높이의 45%, 최대 320dp, `ArrayAdapter`) ④ 검색 결과가 없거나 명단이 비면 이름 직접 입력 `EditText` + `저장하고 반영` 버튼. `취소` 버튼 유지. 항목을 누르면 `dialog.dismiss()` → `UserPrefs.myName` 저장 → 곧바로 재파싱·병합 → `엑셀 반영 완료` 토스트. 명단에 없는 이름을 직접 입력하면 다시 선택하도록 안내합니다.
- **🔎 점검**: 저장소 전체에서 `setItems`/`setSingleChoiceItems`/`setMultiChoiceItems` 사용처를 `grep`으로 확인 — 다른 곳에는 `setMessage`+`setItems` 조합이 없습니다(수정 전 유일한 사용처가 이 팝업).
- **🧪 회귀 테스트 (`NamePickerFilterTest`)**: 공백·대소문자 무시 부분 일치 · 빈 검색어는 전체 반환 · 순서 유지 · 결과 없음 · 빈 명단 등 8건.
- **버전 · 검증**: `versionCode 19` / `versionName "1.3.5"` / `BUILD_DATE "2026-12-31"`, `AppChangelog` 맨 위 `v1.3.5`, `ImportSource` UA `WorkCalendar/1.3.5`, JVM 단위 테스트 전부 통과
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.3.5`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.3.5) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.3.4 (2026-12-31) — 엑셀(.xlsx) '반영 안 됨' 수정 (내 이름 찾기 + 명단에서 고르기)

- **🐞 원인**: `daily task` 엑셀은 Name 칸 내 행 이름(`예: 홍길동(닉)`)이 설정의 **내 이름**과 달라야 찾을 수 있는데, v1.2.4에서 이름을 코드에서 뺀 뒤 설정의 '내 이름'이 비어 있으면 `XlsxTaskParser.parseDateSheet()`가 이름이 `나`인 행만 찾아 **내 행을 못 찾았습니다**. 그러면 모든 날짜의 `type`·`tasks`가 빈 값으로 돌아오고, `importExcelDays()`(지금은 `ExcelImportMerge.merge()`)는 '엑셀에 내 업무가 없는 날(OFF 등)'로 보고 기존 `근무`를 그대로 둔 채 동료만 갱신해 **화면에는 아무것도 안 바뀌었습니다**(토스트 `업무 0건`).
- **🔎 내 이름 찾기 강화 (`XlsxTaskParser.findTarget`)**: ① 공백·대소문자 무시 정확히 같음 → ② 괄호 닉네임 뺀 이름 같음(`홍길동` ↔ `홍길동(닉)`) → ③ 괄호 안 닉네임 같음 → ④ 이름 포함(짧은 이름 우선).
- **👤 명단에서 한 번 고르기 (`MainActivity.showMyNamePicker`)**: 엑셀에서 내 행을 못 찾으면(`WorkbookParse.matchedName == null`) 날짜 시트 Name 열의 명단(`candidateNames`, 익명 · 가나다순)을 보여 주고, 본인 이름을 누르면 설정에 저장한 뒤 **곧바로 다시 파싱해 반영**합니다. 파일 선택 · 링크 가져오기 · 공유 시트(ACTION_SEND/VIEW) 세 경로 모두 공통(`handleExcelOutcome`).
- **🧪 회귀 테스트 (`ExcelImportTest`)**: 익명 샘플 `.xlsx`(27-01-04 시트, Row 3 `Shift`/`Name` + 숫자 시각 헤더, `팔타·엘베·DD·미팅`)를 테스트에서 직접 만들어 파싱(TPR근무 판정 · 업무 시간대 · `휴게` 채움 · 이름 매칭 4단계 · `나` 행)과 `ExcelImportMerge` 보존 규칙(기존 `근무`→`TPR근무`+`original` 기록 · OFF 유지 · `userEdited`/`특근` 보호 · 메모 보존)을 검증합니다. (테스트 전용 `net.sf.kxml:kxml2:2.3.0` 추가 — Android 내장 XmlPullParser와 같은 계열)
- **버전 · 검증**: `versionCode 18` / `versionName "1.3.4"` / `BUILD_DATE "2026-12-31"`, `AppChangelog` 맨 위 `v1.3.4`, `ImportSource` UA `WorkCalendar/1.3.4`, JVM 단위 테스트 전부 통과
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.3.4`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.3.4) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.3.3 (2026-12-31) — 상단 동료·다음 근무 줄 숨김

- **🧹 상단 요약 정리 (`activity_main.xml` · `MainActivity.kt`)**: 메인 화면 맨 위 오늘 요약에서 **`지금 같이 팔타 …`(동료 줄)** 와 **`다음 근무 …`(다음 근무 안내 줄)** 두 줄을 `View.GONE` 으로 숨겼습니다. 공간을 차지하지 않아 그만큼 달력 셀이 커집니다.
- **상단에 남는 것**: `오늘 · 12월 31일 목요일` · `오늘 상세 보기 >` · `TPR근무(11:30~20:30)`(또는 휴무/연차 등) · `지금 팔타 (11:30~13:30) · 다음 엘베 13:30~15:30 · 그다음 미팅 15:30~16:00` 타임라인 줄 · 오늘 메모 1줄.
- **그대로 유지**: 날짜를 눌러 여는 `오늘 상세 보기`(4단 탭)의 동료·시간대별 업무, `다가오는 근무` 카드, 위젯 3종(월간·오늘 태스크·연차·병가), v1.3.2 의 Android 15 인셋 보정·자동 재계산·64dp 하한·미니 컴팩트 모드, v1.2.9~v1.3.1 의 알람음 폴백·블루/옐로 오늘 배지.
- **계산 검증 (사용자 폰 실측 조건: 보이는 뷰포트 2043px≈740dp, 밀도 2.76px/dp, 격자 윗면 700px→숨김 후 529px, 안전 여유 39px)**: 5주(2026-12) 셀 288px≈104dp → 격자 아랫면 ≈2003px / 6주(2027-01) 셀 238px≈86dp → ≈1999px. 둘 다 2043px 안에 넉넉히 들어옵니다.
- **버전 · 검증**: `versionCode 17` / `versionName "1.3.3"` / `BUILD_DATE "2026-12-31"`, `AppChangelog` 맨 위 `v1.3.3`, `ImportSource` UA `WorkCalendar/1.3.3`, JVM 단위 테스트 128건 전부 통과
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.3.3`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.3.3) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.3.2 (2026-12-31) — 한 화면 핏 완벽 수정 (상태바·내비게이션 바 인셋 반영 · 상단 요약 줄 제한)

- **📐 원인 (실기기 캡처 실측)**: Android 15(API 35)+ 에서는 `targetSdk 35` 앱에 **edge-to-edge 가 강제**되어 루트 `ScrollView` 가 상태바(≈44dp)·내비게이션 바(≈42dp) 밑까지 차지합니다. v1.3.1 의 `fitCalendarToScreen()` 은 `scroll.height`(전체 창 높이 2280px)를 그대로 뷰포트로 쓰고 `getLocationInWindow()` 좌표(창 기준)를 그대로 썼기 때문에, (1) 맨 위 `오늘 · 12월 31일 · 목요일` 제목과 `TPR근무` 윗부분이 상태바에 가리고, (2) 가용 높이가 내비게이션 바만큼(≈116px) 커서 달력 셀이 106dp로 계산되어 마지막 주 `27~31 오늘` 하단이 화면 밖으로 77px 넘쳤습니다.
- **🛠 수정 (`MainActivity.kt` · `CalendarEntryLogic.kt`)**: `ViewCompat.setOnApplyWindowInsetsListener` 로 **상태바·내비게이션 바·컷아웃 인셋을 `ScrollView` 패딩으로** 넣어(Android 15+ 에서만) 내용이 항상 시스템 바 아래에서 시작하게 하고, 보이는 뷰포트는 `scroll.height − paddingTop − paddingBottom`, 격자 윗면은 `(gridTopInWindow − scrollTopInWindow) − paddingTop + scrollY` 로 계산합니다. `OnGlobalLayoutListener` 로 **레이아웃이 끝날 때마다 자동 재계산**하므로 근무 시작 후 `지금 같이 팔타` 줄이 늘어나도 셀 높이가 즉시 줄어듭니다. 안전 여유 10→14dp.
- **✂️ 상단 요약 줄 제한 · 슬림화 (`activity_main.xml`)**: `지금 팔타`·`지금 같이 팔타` 최대 2줄(+`ellipsize=end`), `다음 근무`·오늘 근무 제목 1줄로 제한하고 상단 여백을 조금 더 줄였습니다.
- **📏 셀 하한 76→64dp · 미니 컴팩트 모드 (`CalendarGridView.kt`)**: 셀 < 84dp(6주 달력 ≈75dp)일 때 날짜 줄 17dp · 공휴일 11dp · 글자 한 단계 작게, 근무 블록 세 줄(`TPR근무 / 11:30 / ~20:30`)은 남는 높이에 맞춰 간격·글자를 줄여 겹침 없이 배치합니다. 가용 높이가 그대로면 `requestLayout()` 을 하지 않아 재계산 루프를 막습니다.
- **🔄 스크롤 보강**: 위젯 진입·앱 시작·달 이동 후 핏으로 달력 높이가 바뀌어 다시 레이아웃된 뒤에도 `scrollY = 0` 을 유지합니다.
- **계산 검증 (사용자 폰 실측 조건: 보이는 뷰포트 2043px≈740dp, 격자 윗면 723px≈262dp, 안전 여유 39px)**: 5주(2026-12) 셀 249px≈90dp → 격자 아랫면 2000px ≤ 2043px / 6주(2027-01) 셀 206px≈75dp → 1999px ≤ 2043px. 둘 다 한 화면에 완전히 들어옵니다.
- **버전 · 검증**: `versionCode 16` / `versionName "1.3.2"` / `BUILD_DATE "2026-12-31"`, `AppChangelog` 맨 위 `v1.3.2`, `ImportSource` UA `WorkCalendar/1.3.2`, JVM 단위 테스트 전부 통과
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.3.2`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.3.2) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.3.1 (2026-12-31) — 오늘 날짜 포커스 강화 · 위젯 진입 시 오늘 달력 맨 위로 · 한 화면 핏

- **🎯 오늘 날짜 강조 강화 (`CalendarGridView.kt`)**: 오늘 셀을 **파랑(`#0058AB`) 2.5dp 굵은 테두리**로 두르고, 날짜 숫자를 **파랑 둥근 배지 위 흰색 반전 숫자**로, 옆에 **노랑 필 + 블루 글자 `오늘` 배지**로 표시합니다. 사진 · 워터마크 · 커스텀 색 배경 위에서도 오늘이 한눈에 띕니다.
- **🧩 월간 위젯도 같은 톤 (`WidgetCalendarRenderer.kt`)**: 오늘 셀 굵은 파랑 테두리 · 파란 숫자 배지(흰 숫자) · 노란 `오늘` 배지.
- **👆 위젯 3종 → 앱 진입 (`WorkCalendarWidgetProvider` · `TodayTaskWidgetProvider` · `LeaveWidgetProvider` · `MainActivity.kt`)**: 위젯 클릭 `PendingIntent`에 `EXTRA_OPEN_TODAY_CALENDAR = true` + `FLAG_ACTIVITY_NEW_TASK | CLEAR_TOP | SINGLE_TOP`을 실어, `onCreate` · `onNewIntent`에서 열려 있던 바텀시트(설정 · 상세 · 피드백 · 메모)와 다이얼로그를 닫고 **오늘 월(`YearMonth.now()`) · 오늘 포커스(`LocalDate.now()`) · 스크롤 맨 위(`scrollY = 0`)**로 엽니다.
- **🖥 한 화면 핏 (`CalendarGridView.kt` · `activity_main.xml`)**: 화면(뷰포트) 높이와 달력 위 영역(오늘 요약 + 월 이동 + 요일 헤더)을 실제로 재서 **5주/6주 셀 높이를 자동 계산**(76~112dp) → 월 헤더부터 마지막 주까지 위·아래 잘림 없이 한 화면에 들어옵니다. 셀이 낮을 때는 날짜·공휴일 줄을 살짝 줄이고, 근무 블록 세 줄(`TPR근무 / 11:30 / ~20:30`)은 겹치지 않게 다시 배치합니다. 상단 여백도 16dp 정도 정돈했습니다.
- **🌙 자정 경계 (`CalendarEntryLogic.refreshOnDateBoundary`)**: 앱이 백그라운드에 있는 동안 자정이 지나 `onResume`으로 돌아오면 전날 캐시를 실제 오늘로 자동 갱신하고 오늘 월 · 스크롤 맨 위로 되돌립니다. 일반 앱 진입(런처)도 맨 위에서 시작합니다.
- **버전 · 검증**: `versionCode 15` / `versionName "1.3.1"` / `BUILD_DATE "2026-12-31"`, `AppChangelog` 맨 위 `v1.3.1`, `ImportSource` UA `WorkCalendar/1.3.1`, 신규 `CalendarEntryLogicTest` 포함 JVM 단위 테스트 전부 통과
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.3.1`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.3.1) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.3.0 (2026-12-31) — 출근 알람 하단 설명 박스 제거(설정 화면 간소화)

- **🧹 설정 화면 간소화**: `⚙ 설정 · 연동 → ⏰ 출근 알람` 제목 바로 아래에 있던 긴 회색 설명 박스를 삭제했습니다. 이제 제목 아래에 `출근 알람 켜기 (전체)` 스위치가 바로 이어집니다.
- **그대로 유지**: `출근 알람 켜기 (전체)` 스위치 · `다음 알람` 배지 · `모든 출근 알람 끄기` · `다음 알람 건너뛰기` · 시간 추가/개별 ON·OFF/삭제/기본값 복원 · `알람음 · 음악` · v1.2.9의 다단계 알람음 폴백과 스위치 색상 개선 · `달력 배경` 등 다른 기능과 레이아웃은 변경 없습니다.
- **버전 · 검증**: `versionCode 14` / `versionName "1.3.0"` / `BUILD_DATE "2026-12-31"`, `AppChangelog` 맨 위 `v1.3.0`, `ImportSource` UA `WorkCalendar/1.3.0`, JVM 단위 테스트 107건 통과
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.3.0`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.3.0) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.2.9 (2026-12-31) — 기본 알람음 재생 오류 수정 · 다단계 폴백 · 앱 내장 알람음

- **🐞 원인**: `CommuteAlarmSoundPlayer.defaultAlarmUri()` 가 `RingtoneManager.getDefaultUri(TYPE_ALARM)` 만 사용해, 삼성 One UI 등에서 돌려주는 가상 설정 URI(`content://settings/system/alarm_alert`)를 `MediaPlayer.setDataSource()` 가 열지 못해(IOException/SecurityException) 미리듣기·실제 알람이 "소리를 재생하지 못했어요"로 실패했습니다. `getActualDefaultRingtoneUri(TYPE_ALARM)`(실제 `content://media/...` URI)을 사용하지 않았고, 다른 기본음·앱 내장음 폴백도 없었습니다.
- **🔁 다단계 재생 파이프라인** (`CommuteAlarmSoundPolicy.kt` · `CommuteAlarmSoundPlayer.kt`)
  1. `chosen` — 사용자가 직접 고른 알람음·음악 파일 URI (custom 모드)
  2. `actualAlarm` — `RingtoneManager.getActualDefaultRingtoneUri(TYPE_ALARM)` (실제 오디오 URI)
  3. `defaultAlarm` — `RingtoneManager.getDefaultUri(TYPE_ALARM)` (가상 설정 URI 포함)
  4. `ringtone` — `getActualDefaultRingtoneUri(TYPE_RINGTONE)` (벨소리 기본음)
  5. `notification` — `getActualDefaultRingtoneUri(TYPE_NOTIFICATION)` (알림 기본음)
  6. `bundledRaw` — 앱 내장 알람음 `res/raw/default_commute_alarm.wav` (1.8초 차임 멜로디, 79KB, 루프)
  - 후보 URI 는 `MediaPlayer`(`USAGE_ALARM` · `isLooping = true`) → `RingtoneManager.getRingtone()`(`USAGE_ALARM` · API 28+ `isLooping = true`) 양쪽으로 시도하고, 같은 URI 는 한 번만 시도합니다. 마지막 앱 내장음도 실패하면 `ToneGenerator` 비프음 루프로 최후까지 소리를 냅니다.
  - 미리듣기·알람 울림 화면 안내(`fallbackNotice`)로 실제로 대신 재생된 소리(기본 벨소리 / 앱 내장 알람음)를 알려 줍니다.
- **🎚 스위치 색 대비**: 알람 ON/OFF 스위치가 켜짐(남색 트랙 · 흰 손잡이) / 꺼짐(연회색 트랙 · 회청색 손잡이)로 확실히 구분되도록 상태별 `ColorStateList` 적용.
- **버전 · 검증**: `versionCode 13` / `versionName "1.2.9"` / `BUILD_DATE "2026-12-31"`, `AppChangelog` 맨 위 `v1.2.9`, `ImportSource` UA `WorkCalendar/1.2.9`, JVM 단위 테스트 `CommuteAlarmSoundFallbackTest` 16건 추가 (전체 107건 통과)
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.2.9`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.2.9) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.2.8 (2026-12-31) — 인앱 자동 출근 알람 · 여러 알람 관리 · 알람음/음악 선택 · 끄기/건너뛰기

- **⏰ 인앱 자동 출근 알람** (`CommuteAlarmLogic.kt` · `CommuteAlarmScheduler.kt` · `CommuteAlarmReceiver.kt` · `CommuteAlarmNotifier.kt` · `AlarmRingActivity.kt` · `CommuteAlarmSoundPlayer.kt` · `CommuteAlarmSoundPolicy.kt` · `BootReceiver.kt`)
  - 순수 Kotlin `CommuteAlarmLogic`: `alarmTimesForDay(day, prefs)` · `nextAlarmTrigger(days, prefs, nowMillis, zoneId)` · 시간 목록 파싱/정규화/검증 · 개별 ON/OFF/추가/삭제 · 건너뛰기
  - `AlarmManager.setAlarmClock(...)`(정확한 알람 · 도즈 모드 통과 · 상태바 알람 아이콘) 우선, `SCHEDULE_EXACT_ALARM` 미허용 시 `setAndAllowWhileIdle` 로 안전 폴백 + 설정 배너 안내
  - **시계 앱 목록에 쌓이지 않고** 앱 안에 다음 알람 1건만 예약, 울리거나 끄면 그다음 1건 자동 재예약 · 재부팅(`BOOT_COMPLETED`)·앱 업데이트·앱 시작·근무 데이터/설정 변경 시마다 재계산
  - 울림 화면(`AlarmRingActivity`): 잠금화면 위 표시(`showWhenLocked` · `turnScreenOn`) · 기본 알람음 + 진동 + 현재 시각 · 오늘 근무 안내 · 큰 `끄기` · `5분 뒤 다시 울림` · high-priority/full-screen 알림 + 알림 `끄기` 액션
  - 설정 UI `⏰ 출근 알람`: 전체 ON/OFF(기본 OFF) · 다음 알람 상태 · `모든 출근 알람 끄기` · `다음 알람 건너뛰기`/`건너뛰기 취소` · 11:30/12:30 그룹별 알람 행(개별 ON/OFF 스위치 · `✕` 삭제 · `+ 시간 추가` TimePickerDialog) · `기본값 복원` · 권한 안내 배너(알림/정확한 알람/전체 화면 알림/배터리 최적화) · `🔔 5초 뒤 테스트 알람`
- **🎵 알람음 · 음악 선택**
  - `기본 알람음`(`RingtoneManager.getDefaultUri(TYPE_ALARM)`) · `시스템 알람음·벨소리`(`ACTION_RINGTONE_PICKER`) · `폰의 음악 파일`(`OpenDocument audio/*` + `takePersistableUriPermission`) · `무음 (진동만)` · `기본 알람음으로 복원` · `▶ 미리듣기`/`■ 중지` · 진동 스위치
  - `soundUri` · `soundTitle` SharedPreferences 저장, `MediaPlayer`(`AudioAttributes.USAGE_ALARM`, `isLooping = true`, `setWakeMode`) 재생. 재생 실패(`IOException` · `SecurityException` 등) 시 **즉시 기본 알람음으로 자동 폴백**, 기본 알람음도 실패하면 진동만으로 폴백
- **권한**: `POST_NOTIFICATIONS` · `RECEIVE_BOOT_COMPLETED` · `VIBRATE` · `USE_FULL_SCREEN_INTENT` · `SCHEDULE_EXACT_ALARM` · `WAKE_LOCK`
- **버전 · 검증**: `versionCode 12` / `versionName "1.2.8"` / `BUILD_DATE "2026-12-31"`, `AppChangelog` 맨 위 `v1.2.8`, `ImportSource` UA `WorkCalendar/1.2.8`, JVM 단위 테스트 `CommuteAlarmLogicTest` 30건 추가 (전체 91건 통과)
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.2.8`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.2.8) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치). 아이폰/웹 PWA(`gh-pages`)는 백그라운드 알람을 지원하지 않아 이번 버전은 Android 앱 전용입니다.

---

## 🆕 v1.2.7 (2026-12-30) — 사용 방법 접기 · 달력 배경 · 날짜별 메모 · 위젯 3종 · 피드백

- **📖 사용 방법 기본 접힘 1줄 토글** (`activity_main.xml` + `MainActivity.kt`)
  - 화면 아래 긴 안내 문단을 기본 접힘(`GONE`)으로 두고, 얇은 1줄 카드 **`사용 방법 보기 ▾`** → 탭하면 `사용 방법 접기 ▴` + 안내 텍스트가 펼쳐집니다
- **🖼 달력 배경 커스텀** (`BackgroundSettings.kt` · `CalendarBackgrounds.kt` · `CalendarGridView.kt` · `UserPrefs.kt` · `MainActivity.kt`)
  - `⚙ 설정 · 연동 → 🖼 달력 배경`: 3개 칩 **`달력 워터마크`**(기본) · **`없음 (순백)`** · **`내 사진 선택`**(+ `사진 삭제`), **투명도 `SeekBar` 5~40%** + 현재 퍼센트 표시 → 달력에 즉시 실시간 반영
  - `bgMode`(`pattern`/`none`/`photo`) · `bgOpacity`(5~40, 기본 10 · 내 사진 선택 시 15) 영구 저장
  - 내 사진: `ActivityResultContracts.OpenDocument("image/*")` → 최대 `1280px` 축소 · EXIF 회전 보정 후 `filesDir/calendar_bg.jpg` 저장 (추가 권한 불필요). 달력은 `centerCrop + alpha`로 렌더링, 위젯 3종에도 반영
- **📝 날짜별 메모장 (당일 이슈 · 특이사항)** (`ScheduleModels.kt` · `MemoJson.kt` · `WorkDataRepository.kt` · `MainActivity.kt`)
  - `DayInfo`에 옵셔널 **`memo: String? = null`** 추가 (값이 있을 때만 JSON 저장 → 기존 `schedule_user.json` 100% 하위 호환)
  - `날짜 상세`에 4번째 탭 **`메모`**: 여러 줄 `EditText`(`예: 당일 이슈, 인수인계, 특이사항 입력…`) + **`저장`** / **`지우기`** 버튼
  - 구글 캘린더 동기화 · daily_task 엑셀 업로드 · JSON 가져오기에서 **메모를 절대 덮어쓰지 않고 보존**
  - 표시: 달력 셀(왼쪽 아래 주황 점) · 월간 위젯 셀(주황 점) · 오늘 근무/다가오는 근무 카드 1줄 요약(`📝`, 말줄임) · `오늘 태스크` 위젯 하단 1줄
- **🧩 홈 화면 위젯 3종** (`TodayTaskWidgetProvider.kt` · `LeaveWidgetProvider.kt` · `TodayTaskWidgetRenderer.kt` · `LeaveWidgetRenderer.kt` · `WidgetData.kt`)
  - **`근무 달력 (월간)`** (`WorkCalendarWidgetProvider` — `android:label="근무 달력 (월간)"`, 기존 배치 유지)
  - **`근무 달력 (오늘 태스크)`**: 오늘 날짜 · 근무 구분/시간 배지(`12/31 목 · TPR근무 11:30~20:30` / `OFF` / `연차 17:30~20:30 (3시간)`) · 시간대별 업무 타임라인(현재 업무 블루 강조) · 당일 메모 1줄 · ↻ · 탭하면 앱 열기
  - **`근무 달력 (연차·병가)`**: 연차 잔여(`formatLeaveBalance`, `19일 5시간` / `0일`) · 병가 잔여 2칸 요약 카드(발생/사용 보조 텍스트) + `오늘 근무` · `이번 달 연장 3h` 1줄 · ↻ · 탭하면 앱 열기
  - 세 위젯 모두 `WidgetSizing`으로 실제 픽셀 비율대로 그려 `fitCenter` + `1:1` 글자 비율 유지, 앱 데이터 · 메모 · 배경 변경 시 `updateAllWidgets()`가 3종 모두 즉시 갱신
- **💬 피드백 · 개선 건의** (`FeedbackHelper.kt` + 설정 시트 · 피드백 시트)
  - 카테고리 칩 `버그 신고` / `개선 아이디어` / `기타`, 여러 줄 입력, **`GitHub로 보내기`**(`https://github.com/maxkim6571/work-calendar-android/issues/new?title=…&body=…` — 앱 버전 · 기기/OS만 자동 첨부) · **`카톡용 복사`**
  - APK/PWA 안에 토큰 없음 · 서버 없음 · 개인 일정/동료 실명/메모 자동 첨부 없음
- **버전 · 검증**: `versionCode 11` / `versionName "1.2.7"` / `BUILD_DATE "2026-12-30"`, `AppChangelog` 맨 위 `v1.2.7`, `ImportSource` UA `WorkCalendar/1.2.7`, JVM 단위 테스트 `V127FeaturesTest` 추가 (메모 JSON 직렬화 · 병합 보존 · 배경 기본값/범위 5~40% · 위젯 데이터 계산 · 피드백 링크/복사)
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.2.7`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.2.7) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치)

---

## 🆕 v1.2.6 (2026-12-30) — 시간단위 연차 · 부분 연차(시간대) · 연장근무 · 색상 40종

- **🕒 시간단위 연차 (1일 = 8시간)** (`ScheduleModels.kt` + `WorkCalendarLogic.kt` + `WorkDataRepository.kt` + `MainActivity.kt`)
  - `DayInfo`에 옵셔널 `leaveHours: Double?`, `leaveStart: String?`, `leaveEnd: String?`, `overtimeHours: Double?` 추가 — 값이 있을 때만 저장해 기존 `schedule_user.json`과 **100% 하위 호환**
  - `type == "연차"`인데 `leaveHours`가 없으면 기존처럼 **8시간(1일)**로 취급
  - `날짜 상세 → 구분·시간 수정`에서 `연차` 선택 시 **사용 시간 칩 `1시간 ~ 8시간`** (`4시간 반차` · `8시간 전일`) 표시, 바로 선택·저장
  - `usedLeaveDays()` / `remainingLeaveDays()`를 `Double`(소수 시간 기반)로 업그레이드, `formatLeaveBalance()`가 `0일` · `20일` · `19일 4시간` · `19일 6시간`처럼 정확히 표시
  - 연차 잔여 알약 · 연차 모달 요약 · 연차 배지 · 사용 내역(`8시간(1일)` / `4시간(반차)` / `17:30~20:30 (3시간)`)에 모두 반영
  - 달력 셀·위젯: `연차` + 8시간 미만이면 `연차 / 4h`처럼 표시
- **⏰ 근무일 부분 연차 (몇 시부터 몇 시까지)**
  - `구분·시간 수정`에서 `연차 시간대 (선택)` 시작·종료(TimePicker)를 고르면 `(end − start) / 60`으로 `leaveHours` 자동 계산 (1~8시간 범위 검사, 예: `17:30~20:30 → 3시간`)
  - 근무일(`TPR근무` · `1층근무` · `백룸근무` · `특근`)에도 **`부분 연차 (선택)`** 칩·시간대로 기존 근무를 지우지 않고 함께 저장 (`leaveHours` + `leaveStart`~`leaveEnd` 보존, 캘린더 동기화 보호 규칙 그대로)
  - 날짜 상세 상단: `TPR근무(11:30~20:30) · 연차 17:30~20:30 (3시간)` / `연차 17:30~20:30 (3시간)`, 달력·위젯 날짜 줄에 작게 **`연3h`** 마커
- **🔄 하단 배지 「근무」 → 「연장근무」 교체 + 시간 기록**
  - `WcColors.KIND_MAP` · `DEFAULT_PRESET_ID`에 `연장근무`(인디고 계열) 추가, `KINDS`에서 `근무`를 `연장근무`로 교체 — 기존 **표시 이름 변경 · 색상 변경** 그대로 동작
  - `구분·시간 수정`에서 `연장근무` 시간 칩(`0.5h` · `1h` · `1.5h` · `2h` · `2.5h` · `3h` · `4h` · `직접 입력`) 제공, 근무일에는 **`추가 근무 시간 (연장근무 · 선택)`**으로 덧붙여 기록 가능
  - `연장근무` 배지는 월 합계 시간(`연장근무 3시간 30분`, 없으면 `연장근무 0h`), 모달에 총 연장근무 시간 합계 표시, 달력·위젯에 **`+2h`** 마커
  - 구글 캘린더 동기화에서 들어오는 일반 `type == "근무"` 분류·표시·동기화 규칙은 **그대로 유지**
- **🎨 색상 40종 확장**
  - 기존 **파스텔 24종** 유지 + **비비드·진한 색 16종** 추가 (네이비 · 딥 블루 · 로얄 블루 · 비비드 스카이 · 딥 티얼 · 딥 에메랄드 · 포레스트 그린 · 브라이트 옐로 · 선명한 오렌지 · 크림슨 레드 · 핫마젠타 · 딥 퍼플 · 와인 · 에스프레소 · 슬레이트 다크 · 차콜 블랙)
  - 색상 변경 팔레트를 **`파스텔 (24)`** / **`비비드 · 진한 색 (16)`** 소제목으로 구분
- **버전 · 검증**: `build.gradle.kts` `versionCode 10` / `versionName "1.2.6"` / `BUILD_DATE "2026-12-30"`; `AppChangelog` 맨 위 `v1.2.6` 항목; `ImportSource` UA `WorkCalendar/1.2.6`; JVM 단위 테스트 `LeaveOvertimeTest` 12건 추가 (시간단위 연차 포맷 · 기존 null=8h · `17:30~20:30 → 3.0시간` · 근무일 부분 연차 보존 · 연장근무 합계 · 캘린더 동기화 호환 · 비비드 대비비)
- **🚀 GitHub 자동 배포**: `main` push + Release [`v1.2.6`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.2.6) APK 업로드 (같은 고정 서명 키 → 덮어쓰기 설치 · 인앱 **🔄 앱 업데이트 확인**)

---

## 🆕 v1.2.5 (2026-12-30) — 위젯 비율 유지 (동적 리사이즈 렌더링 · fitCenter)

- **🪟 위젯을 늘려도 글자가 찌그러지지 않음** (`WidgetCalendarRenderer.kt` + `WorkCalendarWidgetProvider.kt` + `WidgetSizing.kt`)
  - `res/layout/widget_work_calendar.xml`: `ImageView` `scaleType`을 `fitXY` → **`fitCenter`**로 변경 (비율이 어긋나도 늘여서 찌그러뜨리지 않음)
  - `WidgetSizing.kt` (신규 · 순수 Kotlin): AppWidget 옵션 규약에 맞게 실제 위젯 dp 크기를 읽음
    - 세로(portrait): 가로 = `OPTION_APPWIDGET_MIN_WIDTH`, 세로 = `OPTION_APPWIDGET_MAX_HEIGHT`
    - 가로(landscape): 가로 = `OPTION_APPWIDGET_MAX_WIDTH`, 세로 = `OPTION_APPWIDGET_MIN_HEIGHT`
    - 값이 비어 있거나 비정상이면 반대 방향 값 → 기본값(250 × 250dp) 순으로 보정
    - `density` 기준으로 **실제 픽셀 가로·세로 비율에 딱 맞는 Bitmap** 크기를 계산하고, 최대 픽셀 상한(**1400 × 1800px**)을 넘으면 비율을 유지한 채 함께 축소
  - `WorkCalendarWidgetProvider.kt`:
    - `onAppWidgetOptionsChanged(...)`에서 받은 `newOptions`로 **리사이즈 직후 즉시 다시 렌더링**
    - `onUpdate` · `ACTION_WIDGET_REFRESH` · 앱 내 `updateAllWidgets()` 모두 각 `appWidgetId`의 현재 `getAppWidgetOptions(id)` 크기를 읽어 그 크기에 딱 맞게 렌더링
  - `WidgetCalendarRenderer.kt`:
    - 헤더 · 요일 행 높이 · 글자 크기 · 모서리 반경 · 뱃지 · 테두리를 모두 **가로 폭 기준**으로 계산 → 세로로 길게 늘리면 **달력 행(셀 공간)만 여유 있게 늘어나고 글자는 원래 비율 그대로**
    - 블록 안 세 줄(구분 · 시작 · 종료)과 연차/병가 두 줄은 블록 안에 **가운데 정렬**해 어떤 크기에서도 균형 있게 보임
  - `build.gradle.kts`: `versionCode = 9`, `versionName = "1.2.5"`, `BUILD_DATE = "2026-12-30"`
  - `ImportSource.kt` User-Agent → `WorkCalendar/1.2.5` (`AppUpdater.kt`는 `BuildConfig.VERSION_NAME` 사용 → 자동으로 `WorkCalendar/1.2.5`)
  - `AppChangelog.kt`: 맨 위에 `v1.2.5 (2026-12-30)` 항목 추가
  - **JVM 단위 테스트** `WidgetSizingTest` 7건 추가 — 세로/가로 옵션 선택 · 비정상 값 보정 · dp→px 비율 · 최대 상한 비율 유지 축소 · 0 밀도 방어
- **🚀 GitHub 자동 Release 배포**: 클린 소스 `main` push + Release [`v1.2.5`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.2.5) APK 업로드 (같은 고정 서명 키 → `v1.2.4` 위에 삭제 없이 덮어쓰기 설치, 인앱 **🔄 앱 업데이트 확인**으로 바로 업데이트 가능)

---

## 📜 v1.2.4 (2026-12-30) — 인앱 자동 업데이트 · 버전 · 업데이트 내역

- **🔄 인앱 자동 업데이트** (`AppUpdater.kt` + `MainActivity.kt` + `AndroidManifest.xml`)
  - `https://api.github.com/repos/maxkim6571/work-calendar-android/releases/latest` 호출
    (`Accept: application/vnd.github+json`, `User-Agent: WorkCalendar/1.2.4`, 연결 15초 · 읽기 30초 타임아웃)
  - `tag_name`(`v1.2.4` → `1.2.4`)을 `BuildConfig.VERSION_NAME`과 **시맨틱 버전 비교**합니다.
  - 최신이면 **"최신 버전이에요! (v1.2.4)"** 안내. 새 버전이 있으면 **버전명 · 배포 날짜(`published_at` 한국 날짜 변환) · 용량 · 업데이트 내용(`body`)** 다이얼로그를 띄우고 **`지금 업데이트`** 버튼을 제공합니다.
  - `.apk` 에셋을 `cacheDir/updates/work-calendar-latest.apk`로 **스트리밍 다운로드**(진행률 다이얼로그 0~100%)
  - Android 8.0+에서 **'알 수 없는 앱 설치'** 권한(`canRequestPackageInstalls`)을 확인하고, 허용돼 있으면 `FileProvider` URI + `ACTION_VIEW`(`application/vnd.android.package-archive`)로 **시스템 설치 창을 자동 실행**합니다. 권한이 없으면 안내 다이얼로그 → 설정(`ACTION_MANAGE_UNKNOWN_APP_SOURCES`)으로 이동하며, 허용 후 앱으로 돌아오면 설치 창이 자동으로 이어집니다.
  - `AndroidManifest.xml`: `REQUEST_INSTALL_PACKAGES` 권한, `androidx.core.content.FileProvider`(`${applicationId}.fileprovider`), `res/xml/file_paths.xml`(`cache-path updates/`) 추가
  - `build.gradle.kts`: `buildFeatures { buildConfig = true }`, `versionCode = 8`, `versionName = "1.2.4"`, `BUILD_DATE = "2026-12-30"`
- **📋 버전 · 업데이트 내역** (`AppChangelog.kt` — 설정 · 연동 시트 최상단)
  - **현재 버전** `v1.2.4` · **업데이트 날짜** `2026-12-30` · **개발자** `맥스 (Max)` · **비상업적 · 내부 직원 전용 (상업적 이용 · 판매 · 무단 재배포 금지)**
  - **`📋 업데이트 내역 보기`** 접기/펼치기 — `v1.2.4`부터 `v1.0.0`까지 버전별 날짜 · 제목 · 핵심 변경 사항 카드(현재 버전은 파란 테두리 + `현재 버전` 배지)
- **🌐 공개 저장소 · 클린 배포판**
  - GitHub 공개 저장소 [`maxkim6571/work-calendar-android`](https://github.com/maxkim6571/work-calendar-android) + Release [`v1.2.4`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.2.4)
  - 내장 `assets/schedule.json`은 **공휴일만 들어 있는 클린 시드**(`days: {}`) — 개인 일정 · 동료 명단 0건
  - 코드에 실명을 넣지 않고 **설정의 '내 이름'**으로 처리
  - **덮어쓰기 설치 호환**: 같은 고정 서명 키로 서명해 기존 `v1.2.3` 위에 삭제 없이 덮어 설치할 수 있고, 폰에 저장된 `filesDir/schedule_user.json`(일정 · 업무 · 동료 · 색상 · 표시 이름)은 그대로 유지됩니다.
- **JVM 단위 테스트** `AppUpdaterTest` 7건 추가 — 버전 정규화 · 시맨틱 비교 · 최신 여부 · UTC→한국 날짜 변환 · 릴리즈 JSON 파싱 · 업데이트 내역 순서/현재 버전 포함

### 버전별 업데이트 내역

| 버전 | 날짜 | 핵심 변경 사항 |
|---|---|---|
| **v1.3.8** | 2026-12-31 | 별도 알람 추가(반복 · 1회성) · 라벨 · 개별 ON/OFF · 삭제 · 출근 알람과 독립 · 재부팅 재예약 |
| v1.3.7 | 2026-12-31 | 일별 상세 화면 좌우 스와이프(전날·다음날) · 활성 탭 유지 · 월 경계 달력 동기화 · 미저장 입력 보호 · PWA 반영 |
| v1.3.6 | 2026-12-31 | 브랜드 마크·로고·문구 전체 제거 · 범용 달력 런처 아이콘 · 달력 모양 배경 워터마크 · PWA 반영 |
| v1.2.7 | 2026-12-30 | 사용 방법 접기 · 달력 배경 커스텀 · 날짜별 메모장 · 홈 화면 위젯 3종(월간·오늘 태스크·연차·병가) · 피드백/개선 건의 |
| v1.2.6 | 2026-12-30 | 시간단위 연차(1일=8시간) · 근무일 부분 연차(시간대) · 「근무」→「연장근무」 교체 · 색상 40종(파스텔 24 + 비비드 16) |
| v1.2.5 | 2026-12-30 | 위젯 크기 조절 시 글자 비율 1:1 유지(동적 리사이즈 렌더링 · fitCenter) · GitHub 자동 Release 배포 |
| v1.2.4 | 2026-12-30 | GitHub 인앱 자동 업데이트 · 버전/날짜/업데이트 내역 화면 · 개발자/이용 범위 표시 · 공휴일 기반 클린 공개 배포판 |
| v1.2.3 | 2026-12-30 | 바텀시트 스크롤 닫힘 버그 수정 · 원래 스케줄 잘림 해결 · 색상 24종 · 표시 이름 변경(8종) |
| v1.2.2 | 2026-12-30 | 공식 연차 규정(1~2년차 20일 · 최대 25일) · 파랑·노랑 런처 아이콘 · 달력 워터마크 |
| v1.2.1 | 2026-12-30 | 달력 가로 스와이프 세로 흔들림 방지 |
| v1.2.0 | 2026-12-30 | 공유 시트 수신 · 순수 Kotlin `.xlsx` 파서 · 링크 붙여넣기 가져오기 |
| v1.1.1 | 2026-12-30 | 하단 버튼 2줄 배치 · 고정 디버그 서명 키 적용 |
| v1.1.0 | 2026-12-30 | 구글 캘린더(`CalendarContract`) 연동 |
| v1.0.0 | 2026-12-30 | 근무 달력 첫 출시 · 5×5 홈 화면 위젯 |

---

## 🔐 권한 안내

| 권한 | 용도 |
|---|---|
| `READ_CALENDAR` | 폰에 동기화된 캘린더의 근무/OFF 일정 **읽기 전용** (앱은 캘린더를 수정하지 않음) |
| `INTERNET` | 사용자가 붙여넣은 공개 엑셀/JSON 링크 다운로드 · GitHub Releases 업데이트 확인/APK 다운로드 |
| `REQUEST_INSTALL_PACKAGES` | 인앱 업데이트로 내려받은 APK를 시스템 설치 창으로 띄우기 위함 (설치 승인은 사용자가 직접) |

앱은 사용자가 요청하지 않은 곳으로 개인 일정을 보내지 않습니다.

---

## 📦 설치 · 업데이트 방법

1. GitHub Release [`v1.2.7`](https://github.com/maxkim6571/work-calendar-android/releases/tag/v1.2.7)에서 `work-calendar-debug-v1.2.7.apk`를 내려받아 설치합니다.
2. 앱을 연 뒤 **⚙ 설정 · 연동 → 🔄 앱 업데이트 확인**을 누르면 다음 업데이트부터 앱 안에서 바로 내려받아 설치할 수 있습니다.
3. 처음 '알 수 없는 앱 설치' 권한을 물으면 **설정 열기 → 이 앱 허용** 후 앱으로 돌아오면 설치 창이 자동으로 뜹니다.
4. 기존 `v1.2.5` 이하 사용자는 같은 서명 키로 서명되어 있어 **삭제 없이 덮어쓰기 설치**가 되며, 저장된 일정 · 색상 · 표시 이름은 그대로 남습니다.
5. 업데이트 후 엑셀(.xlsx) 가져오기와 동료 목록의 `(나)` 표시를 그대로 쓰려면 **⚙ 설정 · 연동 → 내 이름**에 본인 이름을 한 번 저장해 주세요.

---

## 🛠 직접 빌드하기 (Android Studio / Gradle)

- 요구 사항: JDK 17 · Android SDK Platform 35 · Build-Tools 35.0.0 · Gradle 8.9(Wrapper 포함) · AGP 8.7.3 · Kotlin 2.0.21
- 의존성: `androidx.core:core-ktx`, `androidx.appcompat:appcompat`, `com.google.android.material:material`, `androidx.activity:activity-ktx` / JSON은 Android 내장 `org.json`

```bash
# 1) JVM 단위 테스트
./gradlew --no-daemon testDebugUnitTest

# 2) 디버그 APK 빌드 (고정 서명 키를 쓰려면 -PWC_DEBUG_KEYSTORE=... 지정)
./gradlew --no-daemon -PWC_DEBUG_KEYSTORE=/path/to/debug.keystore clean assembleDebug
# 결과: app/build/outputs/apk/debug/app-debug.apk
```

> `-PWC_DEBUG_KEYSTORE`를 지정하지 않으면 Android Studio/AGP 기본 디버그 키스토어(`~/.android/debug.keystore`)를 사용합니다. 이 저장소에는 키스토어 파일이 포함되어 있지 않습니다.

### 프로젝트 구조

```
app/src/main/
├── AndroidManifest.xml
├── assets/schedule.json              # 공휴일만 들어 있는 클린 시드 (days: {})
├── java/com/taehyeon/workcalendar/
│   ├── MainActivity.kt               # 메인 화면 · 바텀시트 · 설정/업데이트 UI
│   ├── AppUpdater.kt                 # v1.2.4 GitHub Releases 인앱 자동 업데이트
│   ├── AppChangelog.kt               # v1.2.7 버전 · 업데이트 내역 (v1.2.7 ~ v1.0.0)
│   ├── WorkCalendarLogic.kt          # 시간 · 업무 동료 · 연차 계산 로직
│   ├── WorkDataRepository.kt         # 일정 저장소 (filesDir/schedule_user.json · 메모 보존)
│   ├── MemoJson.kt                   # v1.2.7 날짜 메모 JSON 직렬화 · 병합 보존 · 1줄 요약
│   ├── BackgroundSettings.kt         # v1.2.7 달력 배경 모드 · 투명도(5~40%) · 알파/크롭 계산
│   ├── CalendarBackgrounds.kt        # v1.2.7 배경 그리기 · 내 사진 저장(1280px · EXIF 회전)
│   ├── FeedbackHelper.kt             # v1.2.7 피드백 GitHub Issues 링크 · 카톡용 복사 문구
│   ├── WidgetData.kt                 # v1.2.7 오늘 태스크 · 연차·병가 위젯 데이터 계산
│   ├── UserPrefs.kt                  # SharedPreferences 설정 (내 이름 · 색상 · 표시 이름 · 배경)
│   ├── WorkStyle.kt                  # 색상 프리셋 · 표시 이름 헬퍼
│   ├── CalendarGridView.kt           # 월 달력 커스텀 뷰 (배경 설정 · 메모 점)
│   ├── CalendarSyncSource.kt         # 구글 캘린더(CalendarContract) 읽기
│   ├── XlsxTaskParser.kt             # 순수 Kotlin 경량 .xlsx 파서
│   ├── ExcelTaskImporter.kt          # .xlsx 가져오기 인터페이스
│   ├── ScheduleJsonImporter.kt       # JSON 일정 가져오기
│   ├── ScheduleModels.kt             # 모델 · 색상 팔레트
│   ├── WidgetCalendarRenderer.kt     # 월간 위젯 렌더러 (가로 폭 기준 비율 유지 · 메모 점)
│   ├── TodayTaskWidgetRenderer.kt    # v1.2.7 오늘 태스크 위젯 렌더러
│   ├── LeaveWidgetRenderer.kt        # v1.2.7 연차·병가 위젯 렌더러
│   ├── WidgetSizing.kt               # v1.2.5 위젯 리사이즈 크기 계산 (세로/가로 옵션 · 픽셀 상한)
│   ├── WorkCalendarWidgetProvider.kt # 월간 위젯 (리사이즈 · 새로고침 · 위젯 3종 일괄 갱신)
│   ├── TodayTaskWidgetProvider.kt    # v1.2.7 오늘 태스크 위젯
│   └── LeaveWidgetProvider.kt        # v1.2.7 연차·병가 위젯
├── res/xml/file_paths.xml            # FileProvider 경로 (cacheDir/updates/)
├── res/layout/ · res/drawable/ · res/values/ · res/mipmap-anydpi-v26/
app/src/test/java/com/taehyeon/workcalendar/
├── WorkCalendarLogicTest.kt          # 연차 계산 로직 테스트
├── WorkStyleTest.kt                  # 색상 프리셋 · 표시 이름 테스트
├── AppUpdaterTest.kt                 # 버전 비교 · 릴리즈 파싱 · 업데이트 내역 테스트
├── WidgetSizingTest.kt               # v1.2.5 위젯 리사이즈 크기 계산 테스트
├── LeaveOvertimeTest.kt              # v1.2.6 시간단위 연차 · 부분 연차 · 연장근무 · 비비드 색상 테스트
└── V127FeaturesTest.kt               # v1.2.7 메모 JSON · 배경 설정 · 위젯 데이터 · 피드백 테스트
```

---

## 🔒 개인정보 · 데이터 보관 원칙

- 이 저장소와 Release APK에는 **개인 일정 · 실명 · 동료 명단 · 회사 내부 엑셀 · 서명 키가 0건**입니다.
- 내장 `assets/schedule.json`에는 **한국 공휴일**(`2026-12-25 크리스마스`, `2027-01-01 신정`, `2027-02-06 ~ 02-09 설날 연휴`, `2027-03-01 삼일절`)과 기본 설정(`firstWorkDate: 2026-12-01`, `sickAllowance: 10`)만 들어 있습니다.
- 사용자가 가져온 일정 · 업무 · 동료 · 색상 · 표시 이름은 **폰 안**(`filesDir/schedule_user.json`, `SharedPreferences`)에만 저장되며 밖으로 전송하지 않습니다.
- `debug.keystore`, `local.properties`, `attachments/`, `downloads/` 원본 등은 저장소에 커밋하지 않습니다(`.gitignore`).

---

## 📄 라이선스

이 프로젝트는 **비상업적 · 내부 직원 전용** 소프트웨어입니다. 상업적 이용 · 판매 · 무단 재배포 · 2차 배포를 금지합니다. 자세한 내용은 [`LICENSE`](LICENSE)를 참고하세요.

**개발자: 맥스 (Max)** · Copyright (c) 2026 Max (맥스). All rights reserved.

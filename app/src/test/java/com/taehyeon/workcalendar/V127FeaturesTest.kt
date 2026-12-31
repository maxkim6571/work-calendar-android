package com.taehyeon.workcalendar

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/**
 * v1.2.7 JVM 단위 테스트:
 *  - 날짜별 메모 JSON 직렬화 / 역직렬화 / 병합 보존
 *  - 달력 배경 설정 기본값 · 범위(5~40%) · 알파/크롭 계산
 *  - 오늘 태스크 / 연차·병가 위젯 데이터 계산
 *  - 피드백 · 개선 건의 링크/복사 문구 생성
 */
class V127FeaturesTest {

    @Before
    fun setUp() {
        WorkStyle.resetForTest()
    }

    // ── 1. 메모 JSON ──

    @Test
    fun memoJson_putAndRead_roundTrip() {
        val o = JSONObject()
        MemoJson.putMemo(o, "  인수인계: 박스 3개 남음\n야간 확인  ")
        assertTrue(o.has("memo"))
        assertEquals("인수인계: 박스 3개 남음\n야간 확인", MemoJson.readMemo(o))
        assertEquals("인수인계: 박스 3개 남음\n야간 확인", o.getString("memo"))
    }

    @Test
    fun memoJson_blankOrNull_writesNoKey() {
        val o = JSONObject()
        MemoJson.putMemo(o, null)
        MemoJson.putMemo(o, "   \n ")
        assertFalse(o.has("memo"))
        assertNull(MemoJson.readMemo(o))
    }

    @Test
    fun memoJson_readMissingOrNull_returnsNull() {
        assertNull(MemoJson.readMemo(JSONObject()))
        assertNull(MemoJson.readMemo(JSONObject().put("memo", JSONObject.NULL)))
        assertNull(MemoJson.readMemo(JSONObject().put("memo", "  ")))
        assertEquals("메모", MemoJson.readMemo(JSONObject().put("memo", " 메모 ")))
    }

    @Test
    fun memoJson_mergePreservesExistingWhenIncomingMissing() {
        assertEquals("기존 메모", MemoJson.mergeMemo(null, "기존 메모"))
        assertEquals("기존 메모", MemoJson.mergeMemo("   ", "기존 메모"))
        assertEquals("새 메모", MemoJson.mergeMemo("새 메모", "기존 메모"))
        assertNull(MemoJson.mergeMemo(null, null))
    }

    @Test
    fun memoJson_oneLine_collapsesAndTruncates() {
        assertNull(MemoJson.oneLine(null))
        assertNull(MemoJson.oneLine("  \n\t "))
        assertEquals("첫 줄 둘째 줄", MemoJson.oneLine("첫 줄\n  둘째   줄"))
        val long = "가".repeat(80)
        val one = MemoJson.oneLine(long, 20)!!
        assertEquals(20, one.length)
        assertTrue(one.endsWith("…"))
    }

    @Test
    fun dayInfo_memoDefaultsNull_andCopyPreservesMemo() {
        val base = DayInfo(type = "TPR근무", time = "11:30~20:30")
        assertNull(base.memo)
        val withMemo = base.copy(memo = "당일 이슈")
        assertEquals("당일 이슈", withMemo.copy(type = "특근").memo)
        // 기존 데이터(메모 없음)는 memo = null 로 그대로 읽힘
        val legacy = DayInfo(type = "OFF", time = "하루종일", userEdited = true, leaveHours = null)
        assertNull(legacy.memo)
    }

    // ── 2. 달력 배경 설정 ──

    @Test
    fun backgroundMode_normalizeDefaultsToPattern() {
        assertEquals("pattern", BackgroundSettings.normalizeMode(null))
        assertEquals("pattern", BackgroundSettings.normalizeMode(""))
        assertEquals("pattern", BackgroundSettings.normalizeMode("unknown"))
        assertEquals("pattern", BackgroundSettings.normalizeMode(" Pattern "))
        assertEquals("none", BackgroundSettings.normalizeMode(" NONE "))
        assertEquals("photo", BackgroundSettings.normalizeMode("Photo"))
        // v1.3.6: 예전 버전이 저장해 둔 알 수 없는 값도 새 기본값(달력 워터마크)으로 이어집니다
        assertEquals("pattern", BackgroundSettings.normalizeMode("legacy-value"))
    }

    @Test
    fun backgroundOpacity_defaultsAndRange5To40() {
        assertEquals(5, BackgroundSettings.MIN_OPACITY)
        assertEquals(40, BackgroundSettings.MAX_OPACITY)
        assertEquals(10, BackgroundSettings.DEFAULT_OPACITY)
        assertEquals(15, BackgroundSettings.PHOTO_DEFAULT_OPACITY)
        assertEquals(10, BackgroundSettings.clampOpacity(null))
        assertEquals(5, BackgroundSettings.clampOpacity(0))
        assertEquals(5, BackgroundSettings.clampOpacity(-7))
        assertEquals(40, BackgroundSettings.clampOpacity(99))
        assertEquals(27, BackgroundSettings.clampOpacity(27))
        assertEquals(15, BackgroundSettings.defaultOpacityFor("photo"))
        assertEquals(10, BackgroundSettings.defaultOpacityFor("pattern"))
        assertEquals(10, BackgroundSettings.defaultOpacityFor("none"))
    }

    @Test
    fun backgroundWatermarkAlpha_scalesFromBaseline10() {
        assertEquals(15, BackgroundSettings.watermarkAlpha(BackgroundSettings.BASE_ALPHA_PLATE, 10))
        assertEquals(30, BackgroundSettings.watermarkAlpha(BackgroundSettings.BASE_ALPHA_OVAL, 10))
        assertEquals(22, BackgroundSettings.watermarkAlpha(BackgroundSettings.BASE_ALPHA_TEXT, 10))
        assertEquals(7, BackgroundSettings.watermarkAlpha(BackgroundSettings.BASE_ALPHA_PLATE, 5))
        assertEquals(60, BackgroundSettings.watermarkAlpha(BackgroundSettings.BASE_ALPHA_PLATE, 40))
        assertEquals(255, BackgroundSettings.watermarkAlpha(200, 40))
    }

    @Test
    fun backgroundPhotoAlpha_5To40Percent() {
        assertEquals(13, BackgroundSettings.photoAlpha(5))    // 12.75 → 13
        assertEquals(38, BackgroundSettings.photoAlpha(15))
        assertEquals(102, BackgroundSettings.photoAlpha(40))
        assertEquals(102, BackgroundSettings.photoAlpha(99))  // 40% 로 보정
    }

    @Test
    fun backgroundPhotoScale_andSampleSize() {
        assertEquals(1f, BackgroundSettings.photoScale(800, 600), 0.0001f)
        assertEquals(1280f / 2560f, BackgroundSettings.photoScale(2560, 1440), 0.0001f)
        // 4000px → sample 2 (디코딩 2000px) 후 1280px 로 축소
        assertEquals(2, BackgroundSettings.sampleSizeFor(4000, 3000))
        assertEquals(1, BackgroundSettings.sampleSizeFor(2000, 1000))
        assertEquals(1, BackgroundSettings.sampleSizeFor(1280, 720))
    }

    @Test
    fun backgroundCenterCrop_fillsTargetWithCenterCrop() {
        // 가로로 긴 사진(1000×500)을 정사각형(200×200)에 → 좌우 크롭, 가운데 500×500
        val wide = BackgroundSettings.centerCrop(1000, 500, 200, 200)
        assertEquals(250, wide.left)
        assertEquals(750, wide.right)
        assertEquals(0, wide.top)
        assertEquals(500, wide.bottom)
        assertEquals(500, wide.width)
        assertEquals(500, wide.height)
        // 세로로 긴 사진(500×1000)을 정사각형에 → 위아래 크롭
        val tall = BackgroundSettings.centerCrop(500, 1000, 200, 200)
        assertEquals(0, tall.left)
        assertEquals(500, tall.right)
        assertEquals(250, tall.top)
        assertEquals(750, tall.bottom)
        // 이미 같은 비율이면 전체 사용
        val same = BackgroundSettings.centerCrop(400, 200, 200, 100)
        assertEquals(BackgroundSettings.Crop(0, 0, 400, 200), same)
    }

    // ── 3. 위젯 데이터 ──

    @Test
    fun todayTaskWidget_timelineHighlightsCurrentAndShowsMemo() {
        val day = DayInfo(
            type = "TPR근무",
            time = "11:30~20:30",
            tasks = listOf(
                TaskItem("13:00~14:00", "엘베"),
                TaskItem("11:30~12:30", "롤테"),
                TaskItem("14:00~15:00", "팔타")
            ),
            memo = "당일 이슈: 재고 확인\n추가 메모"
        )
        val data = WidgetData.buildTodayTask(LocalDate.of(2026, 12, 31), day, "13:20")
        assertEquals("12/31 목", data.dateShort)
        assertEquals("TPR근무 11:30~20:30", data.shiftText)
        assertEquals("TPR근무", data.kindType)
        assertTrue(data.hasTasks)
        assertEquals(listOf("11:30~12:30", "13:00~14:00", "14:00~15:00"), data.timeline.map { it.time })
        assertEquals(listOf("롤테", "엘베", "팔타"), data.timeline.map { it.name })
        assertEquals(listOf(false, true, false), data.timeline.map { it.current })
        assertEquals("당일 이슈: 재고 확인 추가 메모", data.memoLine)
    }

    @Test
    fun todayTaskWidget_offDayAndPartialLeaveLabels() {
        val off = WidgetData.buildTodayTask(LocalDate.of(2026, 12, 30), DayInfo(type = "OFF", time = "하루종일"), "09:00")
        assertEquals("12/30 수", off.dateShort)
        assertEquals("OFF", off.shiftText)
        assertEquals("OFF", off.kindType)
        assertFalse(off.hasTasks)
        assertNull(off.memoLine)

        val leave = WidgetData.buildTodayTask(
            LocalDate.of(2026, 12, 31),
            DayInfo(type = "연차", time = "하루종일", leaveHours = 3.0, leaveStart = "17:30", leaveEnd = "20:30"),
            "09:00"
        )
        assertEquals("연차 17:30~20:30 (3시간)", leave.shiftText)

        val empty = WidgetData.buildTodayTask(LocalDate.of(2026, 12, 30), null, "09:00")
        assertEquals("미정", empty.shiftText)
        assertFalse(empty.hasTasks)
    }

    @Test
    fun leaveWidget_calculatesBalancesAndMonthOvertime() {
        val leave = LeaveSettings(firstWorkDate = "2025-12-01", manualAccrued = null, sickAllowance = 10)
        val days = mapOf(
            "2026-12-04" to DayInfo(type = "연차", time = "하루종일", leaveHours = 8.0),
            "2026-12-05" to DayInfo(type = "연차", time = "하루종일", leaveHours = 4.0),
            "2026-12-06" to DayInfo(type = "병가", time = "하루종일"),
            "2026-12-07" to DayInfo(
                type = "TPR근무", time = "11:30~20:30",
                leaveHours = 3.0, leaveStart = "17:30", leaveEnd = "20:30", overtimeHours = 2.0
            ),
            "2026-12-15" to DayInfo(type = "TPR근무", time = "12:30~21:30", overtimeHours = 1.0),
            "2027-01-02" to DayInfo(type = "연차", time = "하루종일", leaveHours = 8.0),
            "2027-01-03" to DayInfo(type = "TPR근무", time = "11:30~20:30", overtimeHours = 4.0)
        )
        val data = WidgetData.buildLeave(leave, days, LocalDate.of(2026, 12, 7))
        // 1년 이상 → 20일 발생. 12월 사용: 1 + 0.5 + 0.375 = 1.875일 → 잔여 18.125일 = 18일 1시간
        assertEquals("18일 1시간", data.annualRemaining)
        assertFalse(data.annualRemainingNegative)
        assertEquals("발생 20일 · 사용 1일 7시간", data.annualSub)
        assertEquals(9, data.sickRemaining)
        assertFalse(data.sickRemainingNegative)
        assertEquals("사용 1일 · 연 10일", data.sickSub)
        assertEquals("연장 3h", data.monthOvertime)
        assertEquals(3.0, data.monthOvertimeHours, 0.0001)
        assertTrue(data.todayLine.startsWith("오늘 TPR근무 11:30~20:30"))
        assertTrue(data.todayLine.contains("연차 17:30~20:30 (3시간)"))
    }

    @Test
    fun leaveWidget_zeroAndNegativeRemaining() {
        val leave = LeaveSettings(firstWorkDate = "2025-12-01", manualAccrued = 0, sickAllowance = 1)
        val days = mapOf(
            "2026-12-06" to DayInfo(type = "병가", time = "하루종일"),
            "2026-12-07" to DayInfo(type = "병가", time = "하루종일")
        )
        val data = WidgetData.buildLeave(leave, days, LocalDate.of(2026, 12, 30))
        assertEquals("0일", data.annualRemaining)
        assertEquals(-1, data.sickRemaining)
        assertTrue(data.sickRemainingNegative)
        assertEquals("연장 0h", data.monthOvertime)
        assertTrue(data.todayLine.startsWith("오늘 미정"))
    }

    // ── 4. 피드백 · 개선 건의 ──

    @Test
    fun feedback_buildsGitHubIssueUrlAndKakaoText() {
        val payload = FeedbackHelper.build(
            FeedbackHelper.CATEGORY_IDEA,
            "달력에 메모 검색이 있으면 좋겠어요\n두 번째 줄",
            "v1.2.7",
            "Android 14 (SDK 34)"
        )
        assertNotNull(payload)
        payload!!
        assertEquals("개선 아이디어", payload.category)
        assertTrue(payload.title.startsWith("[개선 아이디어] 달력에 메모 검색이 있으면 좋겠어요"))
        assertTrue(payload.body.contains("달력에 메모 검색이 있으면 좋겠어요\n두 번째 줄"))
        assertTrue(payload.body.contains("- 앱 버전: v1.2.7"))
        assertTrue(payload.body.contains("- 기기/OS: Android 14 (SDK 34)"))
        assertTrue(payload.gitHubUrl.startsWith("https://github.com/maxkim6571/work-calendar-android/issues/new?title="))
        assertTrue(payload.gitHubUrl.contains("&body="))
        assertFalse("URL 공백은 +가 아니라 %20", payload.gitHubUrl.contains("+"))
        assertTrue(payload.gitHubUrl.contains("%EA%B0%9C%EC%84%A0")) // "개선" UTF-8 인코딩
        assertEquals("[근무 달력 v1.2.7 피드백 · 개선 아이디어]\n달력에 메모 검색이 있으면 좋겠어요\n두 번째 줄", payload.clipboardText)
        // 개인정보성 문자열을 임의로 넣지 않는다 (내용 + 버전 + 기기 정보만)
        assertFalse(payload.body.contains("일정 목록"))
    }

    @Test
    fun feedback_blankContentReturnsNull_andInvalidCategoryFallsBack() {
        assertNull(FeedbackHelper.build("버그 신고", "   \n ", "v1.2.7", "Android"))
        val p = FeedbackHelper.build("알수없음", "버그가 있어요", "1.2.7", "")
        assertNotNull(p)
        assertEquals("개선 아이디어", p!!.category)
        assertTrue(p.title.startsWith("[개선 아이디어] 버그가 있어요"))
        assertTrue(p.body.contains("- 앱 버전: v1.2.7"))
        assertTrue(p.body.contains("- 기기/OS: 알 수 없음"))
        assertEquals("[근무 달력 v1.2.7 피드백 · 개선 아이디어]\n버그가 있어요", p.clipboardText)
    }

    @Test
    fun feedback_truncatesLongContent() {
        val long = "가".repeat(FeedbackHelper.MAX_CONTENT_LENGTH + 50)
        val p = FeedbackHelper.build(FeedbackHelper.CATEGORY_BUG, long, "v1.2.7", "Android")!!
        assertTrue(p.body.startsWith("가".repeat(FeedbackHelper.MAX_CONTENT_LENGTH) + "\n\n---"))
    }

    @Test
    fun changelog_v127MentionsAllFourFeaturesAndFeedback() {
        val entry = AppChangelog.ENTRIES.first { it.version == "1.2.7" }
        assertEquals("1.2.7", entry.version)
        val text = entry.items.joinToString("\n")
        assertTrue(text.contains("사용 방법"))
        assertTrue(text.contains("달력 배경"))
        assertTrue(text.contains("메모"))
        assertTrue(text.contains("위젯 3종"))
        assertTrue(text.contains("피드백"))
        assertTrue(text.contains("GitHub Issues"))
    }
}

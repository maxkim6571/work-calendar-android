package com.taehyeon.workcalendar

import android.Manifest
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.Spanned
import android.text.SpannableStringBuilder
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

/**
 * 근무 달력 메인 화면.
 * Muse 공유 앱(최신 스크린샷)의 구성과 동작을 네이티브 Kotlin + XML로 옮겼습니다.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var repo: WorkDataRepository
    private var today: LocalDate = LocalDate.now()
    private var viewYear: Int = 2026
    private var viewMonth: Int = 12
    private var dataUpdatedAt: LocalTime = LocalTime.now()
    private var currentSheet: BottomSheetDialog? = null
    // v1.3.7: 일별 상세 시트 좌우 스와이프 상태 (현재 날짜 · 활성 탭 · 미저장 입력 감지)
    private var dayDetail: DayDetailState? = null
    private var dayEditDraft: DayEditDraft? = null
    private var dayMemoDirty: Boolean = false
    private val excelImporter: ExcelTaskImporter = XlsxTaskImporter()
    private var shareHandledKey: String? = null
    // v1.2.4: 버전 · 업데이트 내역 펼침 상태 / 인앱 자동 업데이트 상태
    private var settingsChangelogExpanded = false
    private var updateCheckInProgress = false
    private var pendingInstallApk: File? = null
    // v1.2.7: 사용 방법 접힘(기본 접힘) · 피드백 작성 상태
    private var helpExpanded = false
    private var feedbackCategory: String = FeedbackHelper.CATEGORY_IDEA
    private var feedbackDraft: String = ""
    // v1.2.8: 출근 알람 미리듣기 · 권한 설정 화면을 다녀오면 설정 시트 다시 그리기
    private var commutePreviewPlayer: CommuteAlarmSoundPlayer? = null
    private var commutePreviewing = false
    private var pendingCommutePermissionReturn = false
    // v1.0.0: 인앱 알람 소리 크기 슬라이더 — 시스템 알람 볼륨(STREAM_ALARM)과 양방향 실시간 연동
    private val alarmVolumeController: AlarmVolumeController by lazy { AlarmVolumeController(this) }
    private var alarmVolumeSeek: SeekBar? = null
    private var alarmVolumeValue: TextView? = null
    private var alarmVolumeHint: TextView? = null
    private var alarmVolumeApplyFailed = false
    private val alarmVolumeHandler = Handler(Looper.getMainLooper())
    private val alarmVolumeSyncOnce = Runnable { syncAlarmVolumeUi() }
    private val alarmVolumeSyncTicker = object : Runnable {
        override fun run() {
            val d = settingsDialogRef
            if (d == null || !d.isShowing || alarmVolumeSeek == null) return
            syncAlarmVolumeUi()
            alarmVolumeHandler.postDelayed(this, ALARM_VOLUME_TICK_MS)
        }
    }
    // v1.3.1: 위젯 탭으로 앱에 진입할 때 열려 있던 AlertDialog 도 함께 닫기 위해 마지막 다이얼로그를 기억합니다.
    private var activeAlertDialog: AlertDialog? = null

    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchTracking = false
    private var touchGestureDecided = false
    private var touchHorizontalLock = false
    private val touchSlopPx: Int by lazy { ViewConfiguration.get(this).scaledTouchSlop }

    private var rootScroll: ScrollView? = null
    private lateinit var calendarGrid: CalendarGridView
    private lateinit var todayHeader: LinearLayout
    private lateinit var todayCap: TextView
    private lateinit var settingsBtn: ImageView
    private lateinit var todayBig: TextView
    private lateinit var todayTaskLine: TextView
    private lateinit var todayMateLine: TextView
    private lateinit var nextWorkLine: TextView
    private lateinit var prevMonthBtn: TextView
    private lateinit var nextMonthBtn: TextView
    private lateinit var monthTitle: TextView
    private lateinit var todayJumpBtn: TextView
    private lateinit var badgesContainer: LinearLayout
    private lateinit var badgesUpdated: TextView
    private lateinit var leaveAnnualPill: TextView
    private lateinit var leaveSickPill: TextView
    private lateinit var leaveSettingsBtn: ImageView
    private lateinit var refreshBtn: ImageView
    private lateinit var uploadBtn: ImageView
    private lateinit var refreshStatus: TextView
    private lateinit var upcomingCard: LinearLayout
    private lateinit var upcomingEmpty: TextView
    private lateinit var helpToggle: LinearLayout
    private lateinit var helpToggleText: TextView
    private lateinit var helpText: TextView
    private lateinit var todayMemoLine: TextView

    private val filePicker: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            handlePickedFile(uri)
        }

    // v1.2.7: 달력 배경 "내 사진 선택" — 갤러리에서 이미지를 골라 filesDir/calendar_bg.jpg 로 저장 (추가 권한 불필요)
    private val bgPhotoPicker: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) onBackgroundPhotoPicked(uri)
        }

    // v1.2.8: 출근 알람 — 알림 권한(POST_NOTIFICATIONS) · 시스템 알람음 선택 · 폰 음악 파일 선택
    private val commuteNotifPermLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            toast(if (granted) "알림 권한이 허용됐어요." else "알림 권한이 없으면 잠금화면에 알람 화면이 뜨지 않을 수 있어요.")
            CommuteAlarmScheduler.rescheduleAll(this)
            rerenderSettings()
        }

    private val ringtonePickerLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                onRingtonePicked(result.data)
            } else if (result.data?.extras?.containsKey(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) == true) {
                // v1.3.9: 일부 제조사 선택창이 RESULT_CANCELED 로 돌려줘도 선택 URI 가 들어 있으면 반영합니다.
                onRingtonePicked(result.data)
            }
        }

    private val alarmMusicPicker: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) onAlarmMusicPicked(uri)
        }

    private val calendarPermissionLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) toast("캘린더 권한이 허용됐어요.") else toast("캘린더 권한이 없으면 구글 캘린더를 불러올 수 없어요.")
            val d = settingsDialogRef
            val r = settingsRootRef
            if (d != null && r != null && d.isShowing) {
                renderSettingsContent(d, r)
            } else if (granted) {
                showSettingsSheet()
            }
        }

    private var settingsDialogRef: BottomSheetDialog? = null
    private var settingsRootRef: LinearLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) shareHandledKey = savedInstanceState.getString(KEY_SHARE_KEY)
        repo = WorkDataRepository.getInstance(this)
        repo.ensureLoaded()
        // v1.2.3: 사용자가 바꾼 구분별 색상·표시 이름을 먼저 반영합니다.
        WorkStyle.load(prefs())
        today = LocalDate.now()
        viewYear = today.year
        viewMonth = today.monthValue
        dataUpdatedAt = LocalTime.now()

        setContentView(R.layout.activity_main)
        // v1.0.0: 앱 안에서 옆면 볼륨 버튼을 누르면 미디어가 아니라 알람 볼륨이 조절되게 합니다.
        // (설정 시트 등 다이얼로그 창은 newSheet() 에서 같은 값으로 맞춥니다.)
        volumeControlStream = AudioManager.STREAM_ALARM
        bindViews()
        setupListeners()
        setupSystemBarInsets()
        installAutoFitListener()
        renderAll()
        handleShareIntent(intent)
        // v1.3.1: 위젯(월간 달력 · 오늘 태스크 · 연차·병가)을 눌러 들어오면 오늘 월·오늘 포커스·스크롤 맨 위로 엽니다.
        // (새로 시작한 액티비티가 아니면 이미 있던 intent 의 extra 로 다시 초기화하지 않도록 소비합니다.)
        val openToday = CalendarEntryLogic.isOpenTodayCalendarRequest(
            intent?.getBooleanExtra(CalendarEntryLogic.EXTRA_OPEN_TODAY_CALENDAR, false)
        )
        intent?.removeExtra(CalendarEntryLogic.EXTRA_OPEN_TODAY_CALENDAR)
        if (openToday) {
            resetToTodayCalendar()
        } else if (savedInstanceState == null) {
            // 일반 앱 진입(런처 · 최근 앱)도 어중간하게 스크롤된 상태가 아니라 맨 위에서 시작합니다.
            resetScrollToTop()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // v1.3.1: 위젯 탭 → 이미 열려 있던 앱으로 들어오면 시트를 닫고 오늘 월·오늘 날짜·맨 위로 초기화합니다.
        val openToday = CalendarEntryLogic.isOpenTodayCalendarRequest(
            intent.getBooleanExtra(CalendarEntryLogic.EXTRA_OPEN_TODAY_CALENDAR, false)
        )
        intent.removeExtra(CalendarEntryLogic.EXTRA_OPEN_TODAY_CALENDAR)
        if (openToday) resetToTodayCalendar()
        handleShareIntent(intent)
    }

    /**
     * v1.3.1: 위젯 진입 · 오늘로 열기 — 열려 있던 시트/다이얼로그를 닫고
     * 현재 월을 실제 오늘의 달로, 오늘 포커스를 실제 오늘로 맞춘 뒤 스크롤을 맨 위로 되돌립니다.
     */
    private fun resetToTodayCalendar() {
        dismissOpenSheets()
        val state = CalendarEntryLogic.todayState(LocalDate.now())
        today = state.today
        viewYear = state.viewYear
        viewMonth = state.viewMonth
        renderAll()
        resetScrollToTop()
    }

    /** v1.3.1: 열려 있는 바텀시트(설정 · 상세 · 피드백 · 메모 · 가져오기 등)와 다이얼로그를 모두 닫습니다. */
    private fun dismissOpenSheets() {
        try {
            currentSheet?.dismiss()
        } catch (_: Exception) {
        }
        try {
            settingsDialogRef?.dismiss()
        } catch (_: Exception) {
        }
        try {
            activeAlertDialog?.dismiss()
        } catch (_: Exception) {
        }
        currentSheet = null
        settingsDialogRef = null
        settingsRootRef = null
        activeAlertDialog = null
    }

    /** v1.3.1~v1.3.2: 바깥 ScrollView 를 맨 위(달력 헤더부터)로 되돌립니다. 레이아웃 직후에도 여러 번 보정합니다. */
    private fun resetScrollToTop() {
        val scroll = rootScroll ?: return
        scroll.scrollTo(0, 0)
        scroll.post {
            scroll.scrollTo(0, 0)
            // v1.3.2: 한 화면 핏으로 달력 높이가 바뀌어 다시 레이아웃된 뒤에도 scrollY = 0 유지
            scroll.post { scroll.scrollTo(0, 0) }
        }
    }

    // ── v1.3.2: Android 15 edge-to-edge 시스템 바 인셋 ──

    /**
     * v1.3.2: Android 15(API 35)+ 에서는 edge-to-edge 가 강제되어 루트 ScrollView 가 상태바·내비게이션 바
     * 밑까지 차지합니다. 그대로 두면 (1) 맨 위 제목(오늘 · 날짜 · 요일)이 상태바에 가리고,
     * (2) 핏 계산이 전체 창 높이를 뷰포트로 써서 마지막 주가 내비게이션 바에 가립니다.
     * 인셋을 ScrollView 패딩으로 넣어 실제로 보이는 영역을 정확히 맞춥니다.
     * Android 14 이하에서는 시스템이 이미 창을 인셋 안에 배치하므로 아무것도 하지 않습니다(이중 여백 방지).
     */
    private fun setupSystemBarInsets() {
        val scroll = rootScroll ?: return
        if (!CalendarEntryLogic.needsManualSystemBarInsets(Build.VERSION.SDK_INT)) return
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            applyScrollInsets(v, bars.left, bars.top, bars.right, bars.bottom)
            scheduleCalendarFit()
            insets
        }
        ViewCompat.requestApplyInsets(scroll)
    }

    /** v1.3.2: ScrollView 패딩을 시스템 바 인셋으로 맞춥니다. 값이 바뀌었으면 true. */
    private fun applyScrollInsets(v: View, left: Int, top: Int, right: Int, bottom: Int): Boolean {
        if (v.paddingLeft == left && v.paddingTop == top && v.paddingRight == right && v.paddingBottom == bottom) {
            return false
        }
        v.setPadding(left, top, right, bottom)
        return true
    }

    /** v1.3.2: 루트 창 인셋으로 ScrollView 패딩을 보정합니다(리스너가 소비된 경우의 안전망). 값이 바뀌었으면 true. */
    private fun applySystemBarPaddingFromRoot(): Boolean {
        if (!CalendarEntryLogic.needsManualSystemBarInsets(Build.VERSION.SDK_INT)) return false
        val scroll = rootScroll ?: return false
        val root = ViewCompat.getRootWindowInsets(scroll) ?: return false
        val bars = root.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        return applyScrollInsets(scroll, bars.left, bars.top, bars.right, bars.bottom)
    }

    /**
     * v1.3.2: 레이아웃이 끝난 뒤(그리고 상단 요약 줄이 늘거나 줄어든 뒤) 항상 달력 셀 높이를 다시 계산합니다.
     *  - 근무 시작(11:30) 후 '지금 같이 팔타' 줄이 나타나거나 줄 수가 바뀌어도 셀 높이가 즉시 따라 줄어듭니다.
     *  - CalendarGridView.setAvailableHeight 는 가용 높이가 그대로면 requestLayout 을 하지 않아 루프가 생기지 않습니다.
     */
    private fun installAutoFitListener() {
        val scroll = rootScroll ?: return
        scroll.viewTreeObserver.addOnGlobalLayoutListener { fitCalendarToScreen() }
    }

    /**
     * v1.3.1~v1.3.2: 한 화면 핏 — '실제로 보이는' 뷰포트 높이(ScrollView 높이 − 상태바·내비게이션 바 인셋)와
     * 달력 격자 위쪽(오늘 요약 + 월 이동 + 요일 헤더) 높이를 재서 달력 격자에 쓸 수 있는 높이를 알려 줍니다.
     */
    private fun scheduleCalendarFit() {
        val scroll = rootScroll ?: return
        scroll.post { fitCalendarToScreen() }
    }

    private fun fitCalendarToScreen() {
        val scroll = rootScroll ?: return
        // v1.3.2: 인셋 패딩이 방금 바뀌었으면 레이아웃은 아직 옛 상태 → 다음 레이아웃 패스(전역 레이아웃 리스너)에서 계산합니다.
        if (applySystemBarPaddingFromRoot()) return
        if (!::calendarGrid.isInitialized) return
        // v1.3.2: 전체 창 높이가 아니라 실제로 보이는 높이(상태바·내비게이션 바 인셋 제외)
        val viewport = CalendarEntryLogic.visibleViewportHeightPx(scroll.height, scroll.paddingTop, scroll.paddingBottom)
        if (viewport <= 0) return
        val locScroll = IntArray(2)
        val locGrid = IntArray(2)
        scroll.getLocationInWindow(locScroll)
        calendarGrid.getLocationInWindow(locGrid)
        // 스크롤 위치와 무관한 '내용 좌표'에서의 달력 격자 윗면 위치 (ScrollView 위 패딩 보정 포함)
        val gridTopInContent = CalendarEntryLogic.gridTopInContentPx(
            locGrid[1], locScroll[1], scroll.paddingTop, scroll.scrollY
        )
        // 달력 카드 아래 보일 여유(14dp)를 남기고 나머지를 달력 높이로
        val available = CalendarEntryLogic.availableGridHeightPx(viewport, gridTopInContent, dp(14))
        if (available > 0) calendarGrid.setAvailableHeight(available)
    }

    /** v1.3.1: AlertDialog.Builder 로 띄운 다이얼로그도 기억해 위젯 진입 시 닫을 수 있게 합니다. */
    private fun AlertDialog.Builder.showTracked(): AlertDialog {
        val dlg = create()
        trackAlertDialog(dlg)
        dlg.show()
        return dlg
    }

    private fun trackAlertDialog(dlg: AlertDialog): AlertDialog {
        activeAlertDialog = dlg
        dlg.setOnDismissListener { if (activeAlertDialog === dlg) activeAlertDialog = null }
        return dlg
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SHARE_KEY, shareHandledKey)
    }

    override fun onResume() {
        super.onResume()
        val now = LocalDate.now()
        // v1.3.1: 자정 경계 — 들고 있던 today 캐시가 실제 오늘과 다르면 오늘 월·오늘 포커스로 다시 맞추고
        //          (백그라운드에 있는 동안 날짜가 바뀌어 오늘 강조가 전날에 머무는 문제 방지) 맨 위로 되돌립니다.
        val boundary = CalendarEntryLogic.refreshOnDateBoundary(today, now)
        if (boundary != null) {
            today = boundary.today
            viewYear = boundary.viewYear
            viewMonth = boundary.viewMonth
            renderAll()
            resetScrollToTop()
        } else {
            renderRefreshStatus()
        }
        // v1.2.4: '알 수 없는 앱 설치' 권한을 허용하고 돌아오면 내려받아 둔 APK 설치 창을 이어서 띄웁니다.
        val pending = pendingInstallApk
        if (pending != null && AppUpdater.canInstallPackages(this)) {
            pendingInstallApk = null
            installDownloadedApk(pending)
        }
        // v1.2.8: 앱 시작 · 복귀 시마다 다음 출근 알람 1건을 재계산 · 재예약
        // v1.3.8: 별도 알람(반복 · 1회성)도 함께 다시 예약
        try {
            CommuteAlarmScheduler.rescheduleAll(this)
        } catch (_: Exception) {
        }
        if (pendingCommutePermissionReturn) {
            pendingCommutePermissionReturn = false
            if (settingsDialogRef?.isShowing == true) rerenderSettings()
        }
        // v1.0.0: 앱으로 돌아오면 슬라이더를 실제 알람 볼륨에 맞춥니다.
        syncAlarmVolumeUi()
    }

    override fun onStop() {
        stopCommutePreview()
        stopAlarmVolumeSyncTicker()
        super.onStop()
    }

    /** v1.0.0: 옆면 볼륨 버튼으로 시스템 알람 볼륨이 바뀐 뒤 슬라이더 · % 표시를 맞춥니다. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (AlarmVolumeLogic.isVolumeKey(keyCode)) scheduleAlarmVolumeSync()
        return super.onKeyDown(keyCode, event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) syncAlarmVolumeUi()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = ev.x
                touchDownY = ev.y
                touchTracking = true
                touchGestureDecided = false
                touchHorizontalLock = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (touchTracking) {
                    val adx = Math.abs(ev.x - touchDownX)
                    val ady = Math.abs(ev.y - touchDownY)
                    if (!touchGestureDecided && (adx > touchSlopPx || ady > touchSlopPx)) {
                        if (adx >= ady * 0.9f) {
                            // 가로 스와이프 의도 → 바깥 ScrollView의 세로 스크롤 가로채기 차단
                            touchHorizontalLock = true
                            touchGestureDecided = true
                            rootScroll?.requestDisallowInterceptTouchEvent(true)
                        } else if (ady > touchSlopPx * 1.3f && ady > adx * 1.2f) {
                            touchHorizontalLock = false
                            touchGestureDecided = true
                            rootScroll?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    if (touchHorizontalLock) {
                        // 손가락이 흔들려도 위아래로 흔들리지 않도록 잠금 유지
                        rootScroll?.requestDisallowInterceptTouchEvent(true)
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                rootScroll?.requestDisallowInterceptTouchEvent(false)
                if (touchTracking) {
                    val dx = ev.x - touchDownX
                    val dy = ev.y - touchDownY
                    // 가로 이동이 세로 이동보다 크고 임계값을 넘을 때만 달을 넘깁니다.
                    if (Math.abs(dx) > dp(90) && Math.abs(dx) > Math.abs(dy)) {
                        changeMonth(if (dx < 0) 1 else -1)
                    }
                }
                touchTracking = false
                touchHorizontalLock = false
                touchGestureDecided = false
            }
            MotionEvent.ACTION_CANCEL -> {
                rootScroll?.requestDisallowInterceptTouchEvent(false)
                touchTracking = false
                touchHorizontalLock = false
                touchGestureDecided = false
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun bindViews() {
        rootScroll = findViewById(R.id.rootScroll)
        calendarGrid = findViewById(R.id.calendarGrid)
        todayHeader = findViewById(R.id.todayHeader)
        todayCap = findViewById(R.id.todayCap)
        settingsBtn = findViewById(R.id.settingsBtn)
        todayBig = findViewById(R.id.todayBig)
        todayTaskLine = findViewById(R.id.todayTaskLine)
        todayMateLine = findViewById(R.id.todayMateLine)
        nextWorkLine = findViewById(R.id.nextWorkLine)
        prevMonthBtn = findViewById(R.id.prevMonth)
        nextMonthBtn = findViewById(R.id.nextMonth)
        monthTitle = findViewById(R.id.monthTitle)
        todayJumpBtn = findViewById(R.id.todayJump)
        badgesContainer = findViewById(R.id.badgesContainer)
        badgesUpdated = findViewById(R.id.badgesUpdated)
        leaveAnnualPill = findViewById(R.id.leaveAnnualPill)
        leaveSickPill = findViewById(R.id.leaveSickPill)
        leaveSettingsBtn = findViewById(R.id.leaveSettingsBtn)
        refreshBtn = findViewById(R.id.refreshBtn)
        uploadBtn = findViewById(R.id.uploadBtn)
        refreshStatus = findViewById(R.id.refreshStatus)
        upcomingCard = findViewById(R.id.upcomingCard)
        upcomingEmpty = findViewById(R.id.upcomingEmpty)
        helpToggle = findViewById(R.id.helpToggle)
        helpToggleText = findViewById(R.id.helpToggleText)
        helpText = findViewById(R.id.helpText)
        todayMemoLine = findViewById(R.id.todayMemoLine)
    }

    private fun setupListeners() {
        todayHeader.setOnClickListener { showDayDetail(today.toString()) }
        prevMonthBtn.setOnClickListener { changeMonth(-1) }
        nextMonthBtn.setOnClickListener { changeMonth(1) }
        todayJumpBtn.setOnClickListener { goToToday() }
        leaveAnnualPill.setOnClickListener { showLeaveModal() }
        leaveSickPill.setOnClickListener { showLeaveModal() }
        leaveSettingsBtn.setOnClickListener { showLeaveModal() }
        refreshBtn.setOnClickListener { onRefreshClicked() }
        uploadBtn.setOnClickListener { showImportSheet() }
        settingsBtn.setOnClickListener { showSettingsSheet() }
        calendarGrid.onDateClick = { ds -> showDayDetail(ds) }
        helpToggle.setOnClickListener { toggleHelp() }
    }

    /** v1.2.7: 사용 방법 기본 접힘 — 1줄 토글로 펼치기/접기 */
    private fun toggleHelp() {
        helpExpanded = !helpExpanded
        helpText.visibility = if (helpExpanded) View.VISIBLE else View.GONE
        helpToggleText.setText(if (helpExpanded) R.string.help_toggle_hide else R.string.help_toggle_show)
    }

    // ── 사용자 설정 헬퍼 ──

    private fun prefs(): UserPrefs = UserPrefs.get(this)

    // ── 단위/공통 UI 헬퍼 ──

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun dpF(v: Float): Float = v * resources.displayMetrics.density

    private fun bgRounded(
        color: Int,
        radiusDp: Float,
        strokeColor: Int? = null,
        strokeDp: Float = 0f
    ): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dpF(radiusDp)
        d.setColor(color)
        if (strokeColor != null && strokeDp > 0f) {
            d.setStroke(dpF(strokeDp).toInt().coerceAtLeast(1), strokeColor)
        }
        return d
    }

    private fun makeText(text: CharSequence, sizeSp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        t.setTextColor(color)
        t.includeFontPadding = false
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        return t
    }

    private fun lpMatch(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun lpWrap(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    /** 받침 유무에 따라 "으로/로"를 붙입니다(특근→특근으로, 오픈→오픈로, 코랄→코랄로). */
    private fun euroRo(word: String): String {
        val last = word.lastOrNull() ?: return word
        val isHangul = last.code in 0xAC00..0xD7A3
        val jong = if (isHangul) (last.code - 0xAC00) % 28 else 0
        return word + if (jong != 0 && jong != 8) "으로" else "로"
    }

    private fun makePill(text: String, textColor: Int, bgColor: Int, marginStartPx: Int = 0): TextView {
        val p = makeText(text, 10.5f, textColor, true)
        p.setPadding(dp(7), dp(2), dp(7), dp(2))
        p.background = bgRounded(bgColor, 999f)
        p.isSingleLine = true
        val lp = lpWrap()
        lp.marginStart = marginStartPx
        p.layoutParams = lp
        return p
    }

    private fun makePanelText(text: String, topMarginPx: Int): TextView {
        val t = makeText(text, 14f, WcColors.DIM, true)
        t.setPadding(dp(16), dp(12), dp(16), dp(12))
        t.background = bgRounded(WcColors.PANEL, 16f)
        t.setLineSpacing(0f, 1.25f)
        t.layoutParams = lpMatch().apply { topMargin = topMarginPx }
        return t
    }

    private fun makeLabeledField(label: String, field: View): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(makeText(label, 14f, WcColors.DIM, true))
        val lp = lpMatch()
        lp.topMargin = dp(4)
        col.addView(field, lp)
        return col
    }

    private fun makeTimeField(label: String, value: String, onChange: (String) -> Unit): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(makeText(label, 14f, WcColors.DIM, true))
        val field = makeText(value, 18f, WcColors.TEXT, true)
        field.gravity = Gravity.CENTER_VERTICAL
        field.setPadding(dp(12), dp(12), dp(12), dp(12))
        field.background = bgRounded(WcColors.PANEL, 16f, WcColors.BORDER, 1f)
        field.isClickable = true
        field.setOnClickListener {
            val cur = WorkCalendarLogic.toMin(value) ?: (11 * 60 + 30)
            TimePickerDialog(this, { _, hour, minute ->
                onChange(String.format(Locale.US, "%02d:%02d", hour, minute))
            }, cur / 60, cur % 60, true).show()
        }
        col.addView(field, lpMatch().apply { topMargin = dp(4) })
        return col
    }

    // ── 메인 화면 렌더 ──

    private fun renderAll() {
        renderHeader()
        renderMonthHeader()
        applyCalendarBackground()
        renderCalendar()
        renderBadges()
        renderLeaveSection()
        renderUpcoming()
        renderRefreshStatus()
        // v1.3.1~v1.3.2: 헤더·월 이동·요일 헤더 높이를 잰 뒤 달력 셀 높이를 한 화면에 맞춥니다.
        scheduleCalendarFit()
    }

    /** v1.2.7: 저장된 달력 배경 설정(모드 · 투명도 · 내 사진)을 달력 격자에 반영합니다. */
    private fun applyCalendarBackground() {
        if (!::calendarGrid.isInitialized) return
        val p = prefs()
        val mode = p.bgMode
        val photo = if (mode == BackgroundSettings.MODE_PHOTO) CalendarBackgrounds.loadPhoto(this) else null
        calendarGrid.setBackgroundConfig(mode, p.bgOpacity, photo)
    }

    private fun renderHeader() {
        todayCap.text = "오늘 · ${WorkCalendarLogic.dateTitle(today)}"
        val day = repo.getDay(today.toString())
        if (day == null || day.type.isBlank()) {
            todayBig.text = "미정"
            todayBig.setTextColor(WcColors.TEXT)
        } else {
            todayBig.text = if (WorkCalendarLogic.isWork(day.type)) {
                WorkCalendarLogic.shiftText(day.type, day.time)
            } else {
                WorkCalendarLogic.daySubText(day)
            }
            todayBig.setTextColor(WcColors.kind(day.type).text)
        }

        val tasks = day?.tasks ?: emptyList()
        val nowHM = WorkCalendarLogic.nowHM()
        val status = WorkCalendarLogic.taskStatus(tasks, nowHM)
        val cur = status.current
        val nxt = status.next
        val nnext = status.nextNext
        val workToday = day != null && WorkCalendarLogic.isWork(day.type)

        if (workToday && day != null) {
            val line = StringBuilder()
            if (cur != null) {
                line.append("지금 ${cur.name} (${cur.time})")
                if (nxt != null) line.append(" · 다음 ${nxt.name} ${nxt.time}")
                if (nnext != null) line.append(" · 그다음 ${nnext.name} ${nnext.time}")
            } else if (nxt != null) {
                line.append("다음 업무 ${nxt.name} ${nxt.time}")
                if (nnext != null) line.append(" · 그다음 ${nnext.name} ${nnext.time}")
            }
            if (line.isNotEmpty()) {
                todayTaskLine.text = line.toString()
                todayTaskLine.visibility = View.VISIBLE
            } else {
                todayTaskLine.visibility = View.GONE
            }
        } else {
            todayTaskLine.visibility = View.GONE
        }

        // v1.3.3: 메인 상단 요약에서 '지금 같이 팔타 …'(동료 줄)와 '다음 근무 …' 두 줄을 숨깁니다.
        //  - View.GONE 이라 공간을 차지하지 않아 그만큼 달력 셀을 더 크게 쓸 수 있습니다.
        //  - 동료 · 다음 근무 정보는 날짜 클릭 상세 시트('오늘 상세 보기') · '다가오는 근무' 카드 · 위젯 3종에 그대로 유지됩니다.
        todayMateLine.visibility = View.GONE
        nextWorkLine.visibility = View.GONE

        // v1.2.7: 오늘 메모가 있으면 1줄 요약으로 표시
        val memoLine = MemoJson.oneLine(day?.memo)
        if (memoLine != null) {
            todayMemoLine.text = "📝 $memoLine"
            todayMemoLine.visibility = View.VISIBLE
        } else {
            todayMemoLine.visibility = View.GONE
        }
    }

    private fun renderMonthHeader() {
        monthTitle.text = "${viewYear}년 ${viewMonth}월"
        todayJumpBtn.visibility = if (viewYear == today.year && viewMonth == today.monthValue) View.GONE else View.VISIBLE
    }

    private fun renderCalendar() {
        calendarGrid.setData(viewYear, viewMonth, today, repo.daysSnapshot(), repo.holidaysSnapshot())
    }

    private fun renderBadges() {
        badgesContainer.removeAllViews()
        val counts = LinkedHashMap<String, MutableList<DayInfo>>()
        for (k in WorkCalendarLogic.KINDS) counts[k] = mutableListOf()
        val prefix = WorkCalendarLogic.monthPrefix(viewYear, viewMonth)
        for (ds in repo.allDates()) {
            if (!ds.startsWith(prefix)) continue
            val d = repo.getDay(ds) ?: continue
            // v1.2.6: 「연차」 배지는 시간단위 연차·근무일 부분 연차를 모두 포함,
            //        「연장근무」 배지는 단독 연장근무와 근무일 추가 근무 시간을 모두 집계합니다.
            if (WorkCalendarLogic.hasLeave(d)) counts["연차"]?.add(d)
            if (WorkCalendarLogic.hasOvertime(d) || WorkCalendarLogic.isOvertime(d.type)) counts["연장근무"]?.add(d)
            if (d.type != "연차" && d.type != "연장근무") counts[d.type]?.add(d)
        }
        WorkCalendarLogic.KINDS.chunked(4).forEachIndexed { rowIndex, chunk ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.layoutParams = lpMatch().apply { topMargin = if (rowIndex == 0) 0 else dp(6) }
            for ((colIndex, kind) in chunk.withIndex()) {
                val kc = WcColors.kind(kind)
                val list = counts[kind].orEmpty()
                val label = WorkStyle.displayLabel(kind)
                val chipText = when (kind) {
                    "연차" -> "$label ${WorkCalendarLogic.formatLeaveBalance(WorkCalendarLogic.usedLeaveDays(list))}"
                    "연장근무" -> {
                        val totalHours = WorkCalendarLogic.totalOvertimeHours(list)
                        if (totalHours <= 0.0) "$label 0h" else "$label ${WorkCalendarLogic.formatHoursKorean(totalHours)}"
                    }
                    else -> "$label ${list.size}일"
                }
                val chip = TextView(this)
                chip.text = chipText
                chip.gravity = Gravity.CENTER
                chip.setTextColor(kc.text)
                chip.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                chip.background = bgRounded(kc.bg, 999f)
                chip.isSingleLine = false
                chip.maxLines = 2
                chip.includeFontPadding = false
                chip.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, TypedValue.COMPLEX_UNIT_SP)
                val marg = LinearLayout.LayoutParams(0, dp(36), 1f)
                marg.marginStart = if (colIndex == 0) 0 else dp(6)
                chip.layoutParams = marg
                chip.setOnClickListener { showDateListModal(kind) }
                row.addView(chip)
            }
            badgesContainer.addView(row)
        }
        badgesUpdated.text = String.format(Locale.US, "%02d:%02d 업데이트", dataUpdatedAt.hour, dataUpdatedAt.minute)
    }

    private fun renderLeaveSection() {
        val leave = repo.getLeave()
        val todayStr = today.toString()
        val viewedEnd = YearMonth.of(viewYear, viewMonth).atEndOfMonth().toString()
        val isCurOrFuture = viewYear * 12 + viewMonth >= today.year * 12 + today.monthValue
        val go = if (isCurOrFuture) viewedEnd else todayStr
        // v1.2.2: 1년 미만은 월차 1~11일, 1년 이상은 회사 규정(연 20일 · 매 2년마다 +1일 · 최대 25일)
        val autoEarned = WorkCalendarLogic.earnedLeave(leave.firstWorkDate, go)
        val earned = leave.manualAccrued ?: autoEarned
        var usedAnnualDays = 0.0
        var usedSick = 0
        for (ds in repo.allDates()) {
            if (ds > go) continue
            val d = repo.getDay(ds) ?: continue
            usedAnnualDays += WorkCalendarLogic.leaveDaysOf(d)
            if (d.type == "병가") usedSick++
        }
        val remainAnnual = earned - usedAnnualDays
        val remainSick = leave.sickAllowance - usedSick
        leaveAnnualPill.text = "연차 잔여 ${WorkCalendarLogic.formatLeaveBalance(remainAnnual)}"
        leaveSickPill.text = "병가 잔여 ${remainSick}일"
        leaveAnnualPill.setTextColor(if (remainAnnual < 0) WcColors.SUN else 0xFF15803D.toInt())
        leaveSickPill.setTextColor(if (remainSick < 0) WcColors.SUN else 0xFFBE123C.toInt())
    }

    private fun renderUpcoming() {
        upcomingCard.removeAllViews()
        val todayStr = today.toString()
        val upcoming = repo.allDates().asSequence()
            .filter { it >= todayStr }
            .mapNotNull { ds -> repo.getDay(ds)?.let { ds to it } }
            .filter { WorkCalendarLogic.isWork(it.second.type) }
            .take(5)
            .toList()
        if (upcoming.isEmpty()) {
            upcomingCard.visibility = View.GONE
            upcomingEmpty.visibility = View.VISIBLE
            return
        }
        upcomingCard.visibility = View.VISIBLE
        upcomingEmpty.visibility = View.GONE

        for ((index, item) in upcoming.withIndex()) {
            val ds = item.first
            val d = item.second
            val kc = WcColors.kind(d.type)

            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, dp(14), 0, dp(14))
            row.layoutParams = lpMatch()
            row.isClickable = true
            row.setOnClickListener { showDayDetail(ds) }

            val dateText = WorkCalendarLogic.dateTitle(ds)
            val left: TextView
            if (ds == todayStr) {
                val ssb = SpannableStringBuilder(dateText)
                val start = ssb.length
                ssb.append("  오늘")
                ssb.setSpan(ForegroundColorSpan(WcColors.NAVY), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                ssb.setSpan(StyleSpan(Typeface.BOLD), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                left = makeText(ssb, 15f, WcColors.TEXT, true)
            } else {
                left = makeText(dateText, 15f, WcColors.TEXT, true)
            }
            row.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val badgeText = if (WorkCalendarLogic.isWork(d.type)) {
                WorkCalendarLogic.shiftText(d.type, d.time)
            } else {
                WorkCalendarLogic.daySubText(d)
            }
            val badge = makeText(badgeText, 13.5f, kc.text, true)
            badge.gravity = Gravity.CENTER
            badge.setPadding(dp(11), dp(4), dp(11), dp(4))
            badge.background = bgRounded(kc.bg, 999f)
            badge.isSingleLine = true
            row.addView(badge, lpWrap())

            // v1.2.7: 다가오는 근무 카드에 메모가 있으면 아래에 1줄 요약을 붙입니다.
            val memoLine = MemoJson.oneLine(d.memo)
            if (memoLine != null) {
                val itemCol = LinearLayout(this)
                itemCol.orientation = LinearLayout.VERTICAL
                itemCol.layoutParams = lpMatch()
                itemCol.addView(row, lpMatch())
                val memoTv = makeText("📝 $memoLine", 12.5f, 0xFFB45309.toInt(), true)
                memoTv.maxLines = 1
                memoTv.ellipsize = android.text.TextUtils.TruncateAt.END
                memoTv.setPadding(dp(2), 0, 0, dp(12))
                itemCol.addView(memoTv, lpMatch().apply { topMargin = dp(4) })
                upcomingCard.addView(itemCol)
            } else {
                upcomingCard.addView(row)
            }
            if (index < upcoming.size - 1) {
                val divider = View(this)
                divider.setBackgroundColor(WcColors.BORDER)
                upcomingCard.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            }
        }
    }

    private fun renderRefreshStatus() {
        refreshStatus.text = repo.getRefreshStatusText()
    }

    private fun changeMonth(delta: Int) {
        var m = viewMonth + delta
        var y = viewYear
        while (m < 1) {
            m += 12
            y -= 1
        }
        while (m > 12) {
            m -= 12
            y += 1
        }
        viewYear = y
        viewMonth = m
        renderAll()
    }

    private fun goToToday() {
        today = LocalDate.now()
        viewYear = today.year
        viewMonth = today.monthValue
        renderAll()
        resetScrollToTop()
    }

    private fun onRefreshClicked() {
        refreshBtn.isEnabled = false
        refreshStatus.setTextColor(WcColors.NAVY)
        refreshStatus.text = "새로고침 중…"
        refreshStatus.postDelayed({
            val p = prefs()
            var seedAdded = 0
            if (!p.seedCleared) {
                seedAdded = repo.refreshFromSeed().addedDays
            }
            val syncNote = syncSelectedCalendars(p.overwriteEdited)
            today = LocalDate.now()
            dataUpdatedAt = LocalTime.now()
            refreshBtn.isEnabled = true
            renderAll()
            updateWidgets()
            refreshStatus.setTextColor(WcColors.DIM)
            refreshStatus.text = repo.getRefreshStatusText()
            when {
                syncNote != null -> toast("캘린더 동기화: $syncNote")
                seedAdded > 0 -> toast("${seedAdded}일을 새로 불러왔어요.")
                else -> toast(if (p.seedCleared) "새로고침했어요." else "변경 없음")
            }
        }, 400)
    }

    /**
     * 선택해 둔 구글 캘린더를 지금 기간(지난달 1일 ~ 3개월 뒤 말일)으로 읽어 schedule_user.json에 반영합니다.
     * 권한이 없거나 선택한 캘린더가 없으면 아무것도 하지 않고 null을 돌려줍니다.
     */
    private fun syncSelectedCalendars(overwrite: Boolean): String? {
        if (!CalendarStore.hasPermission(this)) return null
        val ids = prefs().calendarIds()
        if (ids.isEmpty()) return null
        val todayDate = LocalDate.now()
        val from = CalendarSyncRange.from(todayDate)
        val to = CalendarSyncRange.to(todayDate)
        val updates = try {
            CalendarStore.fetchShifts(this, ids, from, to)
        } catch (e: Exception) {
            return "캘린더를 읽지 못했어요: ${e.message ?: e.javaClass.simpleName}"
        }
        val result = repo.applyCalendarSync(updates, overwrite)
        val stamp = WorkDataRepository.nowStamp()
        val note = if (updates.isEmpty()) "가져온 근무 일정 없음" else result.summary()
        prefs().lastCalendarSync = stamp
        prefs().lastCalendarSyncNote = note
        repo.setRefreshStatus(stamp, note)
        return note
    }

    private fun updateWidgets() {
        WorkCalendarWidgetProvider.updateAllWidgets(this)
        // v1.2.8: 근무 데이터 · 설정이 바뀔 때마다 다음 출근 알람 1건을 재계산 · 재예약
        // v1.3.8: 별도 알람은 근무 데이터와 무관하지만, 예약 상태를 최신으로 맞춰 둡니다
        try {
            CommuteAlarmScheduler.rescheduleAll(this)
        } catch (_: Exception) {
        }
    }

    // ── 바텀시트 ──

    private fun newSheet(rememberAsCurrent: Boolean): Pair<BottomSheetDialog, LinearLayout> {
        if (rememberAsCurrent) currentSheet?.dismiss()
        val dialog = BottomSheetDialog(this)
        // v1.2.3: 일반 ScrollView 대신 NestedScrollView를 씁니다.
        // 안쪽 스크롤과 BottomSheetBehavior의 중첩 스크롤이 자연스럽게 이어지도록 하기 위해서입니다.
        // v1.3.7: 일별 상세 시트에서 좌우 스와이프(전날·다음날)를 감지하는 NestedScrollView.
        // onSwipe 는 일별 상세(showDayDetail)에서만 연결되고, 다른 시트는 일반 NestedScrollView처럼 동작합니다.
        val scroll = SwipeNestedScrollView(this)
        scroll.isFillViewport = false
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(14), dp(20), dp(28))
        root.setBackgroundColor(Color.WHITE)
        scroll.addView(
            root,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        dialog.setContentView(scroll)
        try {
            // v1.0.0: 시트(다이얼로그 창)가 떠 있을 때 옆면 볼륨 버튼은 알람 볼륨을 조절합니다.
            dialog.window?.setVolumeControlStream(AudioManager.STREAM_ALARM)
        } catch (_: Exception) {
        }
        try {
            // v1.2.3: 시트를 손가락으로 끌어 닫을 수 없게 고정합니다(isDraggable=false).
            // 내용을 스크롤 내렸다가 다시 올리려고 아래로 스와이프할 때 시트 닫기 드래그로 가로채여
            // 닫혀 버리던 버그를 원천 차단합니다. 닫기는 상단 ✕ 버튼 · 바깥 어두운 영역 탭 · 뒤로가기로 유지됩니다.
            val behavior = dialog.behavior
            behavior.isDraggable = false
            behavior.setSkipCollapsed(true)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        } catch (_: Exception) {
        }
        if (rememberAsCurrent) {
            currentSheet = dialog
            dialog.setOnDismissListener {
                if (currentSheet === dialog) currentSheet = null
                if (dayDetail?.dialog === dialog) dayDetail = null
            }
        }
        return Pair(dialog, root)
    }

    private fun createSheet(): Pair<BottomSheetDialog, LinearLayout> = newSheet(true)

    // ── 날짜 상세 ──

    /** v1.3.7: 일별 상세 시트 세션 상태 — 스와이프로 날짜를 넘길 때 현재 날짜·탭을 기억합니다. */
    private class DayDetailState(
        val dialog: BottomSheetDialog,
        val root: LinearLayout,
        val scroller: SwipeNestedScrollView?,
        var ds: String,
        var tab: String,
        var pendingKind: String?
    )

    /** v1.3.7: '구분·시간 수정' 탭의 저장 전 편집 초안 — 저장하지 않은 채 스와이프하면 이동을 막기 위해 비교합니다. */
    private data class DayEditDraft(
        val ds: String,
        val kind: String,
        val start: String,
        val end: String,
        val leaveHours: Double?,
        val leaveStart: String?,
        val leaveEnd: String?,
        val overtimeHours: Double?
    )

    private fun showDayDetail(ds: String, initialTab: String? = null, preselectedKind: String? = null) {
        val (dialog, root) = createSheet()
        val scroller = root.parent as? SwipeNestedScrollView
        val d = repo.getDay(ds)
        val tCount = d?.tasks?.size ?: 0
        val cCount = d?.coworkers?.size ?: 0
        val defaultTab = if (tCount == 0 && cCount > 0) "coworkers" else "tasks"
        val tab = DaySwipeLogic.keepTab(initialTab ?: if (preselectedKind != null) "edit" else defaultTab)
        val state = DayDetailState(dialog, root, scroller, ds, tab, preselectedKind)
        dayDetail = state
        // v1.3.7: 좌우 스와이프 — 왼쪽으로 밀면 다음날, 오른쪽으로 밀면 전날.
        scroller?.onSwipe = { dir -> onDayDetailSwipe(dir) }
        renderDayDetailContent(dialog, root, ds, tab, preselectedKind)
        dialog.show()
    }

    /** v1.3.7: 일별 상세 시트 좌우 스와이프 처리 — 활성 탭 유지 · 스크롤 맨 위 · 달력 월 동기화 · 슬라이드/페이드. */
    private fun onDayDetailSwipe(dir: Int) {
        val st = dayDetail ?: return
        if (isDayDetailDirty(st)) {
            toast("저장하지 않은 내용이 있어요. 저장하거나 지운 뒤 옆으로 넘겨 주세요.")
            return
        }
        val target = DaySwipeLogic.shiftDate(st.ds, dir) ?: return
        st.ds = target
        st.pendingKind = null
        st.tab = DaySwipeLogic.keepTab(st.tab)
        syncCalendarMonthTo(target)
        renderDayDetailContent(st.dialog, st.root, st.ds, st.tab, st.pendingKind)
        val scroller = st.scroller
        scroller?.scrollTo(0, 0)
        scroller?.post { scroller.scrollTo(0, 0) }
        animateDayDetailSlide(st.root, dir)
    }

    /** v1.3.7: 메모 입력란(저장 전) 또는 '구분·시간 수정' 탭(저장 전)에 저장하지 않은 내용이 있는지 확인합니다. */
    private fun isDayDetailDirty(st: DayDetailState): Boolean {
        if (st.tab == "memo" && dayMemoDirty) return true
        val draft = dayEditDraft
        if (st.tab == "edit" && draft != null && draft.ds == st.ds) {
            val saved = repo.getDay(st.ds)
            val savedKind = saved?.type?.takeIf { it.isNotBlank() } ?: "TPR근무"
            if (draft.kind != savedKind) return true
            if (WorkCalendarLogic.isWork(draft.kind)) {
                val savedRange = if (saved != null && WorkCalendarLogic.isWork(saved.type)) WorkCalendarLogic.rangeStartEnd(saved.time) else null
                val savedStart = savedRange?.start ?: "11:30"
                val savedEnd = savedRange?.end ?: "20:30"
                if (draft.start != savedStart || draft.end != savedEnd) return true
            }
            if (!sameHours(draft.leaveHours, saved?.leaveHours)) return true
            if ((draft.leaveStart ?: "") != (saved?.leaveStart ?: "")) return true
            if ((draft.leaveEnd ?: "") != (saved?.leaveEnd ?: "")) return true
            if (!sameHours(draft.overtimeHours, saved?.overtimeHours)) return true
        }
        return false
    }

    private fun sameHours(a: Double?, b: Double?): Boolean {
        if (a == null && b == null) return true
        if (a == null || b == null) return false
        return kotlin.math.abs(a - b) < 0.001
    }

    /** v1.3.7: 상세 시트에서 다른 달 날짜로 넘어가면 뒤쪽 달력의 표시 월도 함께 맞춥니다. */
    private fun syncCalendarMonthTo(ds: String) {
        val ym = DaySwipeLogic.monthOf(ds) ?: return
        if (ym.first != viewYear || ym.second != viewMonth) {
            viewYear = ym.first
            viewMonth = ym.second
            renderAll()
        }
    }

    /** v1.3.7: 시트를 닫지 않고 내용만 짧게 밀어 넣으며 바꿉니다(다음날 → 오른쪽에서, 전날 → 왼쪽에서). */
    private fun animateDayDetailSlide(root: View, dir: Int) {
        val offset = dpF(28f) * if (dir == DaySwipeLogic.NEXT_DAY) 1f else -1f
        root.animate().cancel()
        root.translationX = offset
        root.alpha = 0.35f
        root.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun renderDayDetailContent(
        dialog: BottomSheetDialog,
        root: LinearLayout,
        ds: String,
        tab: String,
        pendingKind: String?
    ) {
        root.removeAllViews()
        // v1.3.7: 스와이프 상태(현재 날짜·탭)를 최신으로 맞추고 미저장 입력 감지를 초기화합니다.
        dayDetail?.let { st ->
            if (st.dialog === dialog) {
                st.ds = ds
                st.tab = tab
                st.pendingKind = pendingKind
            }
        }
        dayMemoDirty = false
        dayEditDraft = null
        val day = repo.getDay(ds)
        val isToday = ds == today.toString()
        val holiday = repo.getHoliday(ds)
        val origText = WorkCalendarLogic.originalText(day)
        val currentText = WorkCalendarLogic.daySubText(day)

        // 헤더
        val headerRow = LinearLayout(this)
        headerRow.orientation = LinearLayout.HORIZONTAL
        headerRow.gravity = Gravity.TOP
        val leftCol = LinearLayout(this)
        leftCol.orientation = LinearLayout.VERTICAL
        headerRow.addView(leftCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val titleRow = LinearLayout(this)
        titleRow.orientation = LinearLayout.HORIZONTAL
        titleRow.gravity = Gravity.CENTER_VERTICAL
        titleRow.addView(makeText(WorkCalendarLogic.dateTitle(ds), 20f, WcColors.TEXT, true))
        if (isToday) {
            val pill = makeText("오늘", 11f, Color.WHITE, true)
            pill.setPadding(dp(8), dp(2), dp(8), dp(2))
            pill.background = bgRounded(WcColors.NAVY, 999f)
            val lp = lpWrap()
            lp.marginStart = dp(8)
            titleRow.addView(pill, lp)
        }
        leftCol.addView(titleRow)

        val sub = SpannableStringBuilder()
        if (!holiday.isNullOrBlank()) {
            val h = "$holiday "
            sub.append(h)
            sub.setSpan(ForegroundColorSpan(WcColors.SUN), 0, h.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sub.setSpan(StyleSpan(Typeface.BOLD), 0, h.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        sub.append(currentText)
        val subTv = makeText(sub, 14f, WcColors.DIM, true)
        leftCol.addView(subTv, lpMatch().apply { topMargin = dp(3) })

        val closeBtn = makeText("✕", 18f, WcColors.TEXT, true)
        closeBtn.gravity = Gravity.CENTER
        closeBtn.background = bgRounded(WcColors.PANEL, 999f)
        closeBtn.setOnClickListener { dialog.dismiss() }
        headerRow.addView(closeBtn, LinearLayout.LayoutParams(dp(40), dp(40)))
        root.addView(headerRow, lpMatch())

        // 빠른 버튼 2줄 배치 (v1.2.3):
        //  1줄 — 특근으로 바꾸기 · ↩ 되돌리기 버튼
        //  2줄 — 원래 스케줄: TPR근무(11:30~20:30) 전체를 줄바꿈해서 잘리지 않게 표시
        val quickCol = LinearLayout(this)
        quickCol.orientation = LinearLayout.VERTICAL
        val quickRow = LinearLayout(this)
        quickRow.orientation = LinearLayout.HORIZONTAL
        quickRow.gravity = Gravity.CENTER_VERTICAL
        quickCol.addView(quickRow, lpMatch())

        val currentKind = day?.type ?: ""
        if (currentKind != "특근") {
            val spKc = WcColors.kind("특근")
            val specialBtn = makeText("${euroRo(WorkStyle.displayLabel("특근"))} 바꾸기", 13f, spKc.text, true)
            specialBtn.gravity = Gravity.CENTER
            specialBtn.setPadding(dp(14), dp(7), dp(14), dp(7))
            specialBtn.background = bgRounded(spKc.bg, 999f, spKc.solid, 1.5f)
            specialBtn.setOnClickListener {
                if (day != null && WorkCalendarLogic.isWork(day.type)) {
                    applySpecialDirect(ds, day, dialog)
                } else {
                    renderDayDetailContent(dialog, root, ds, "edit", "특근")
                }
            }
            quickRow.addView(specialBtn, lpWrap())
        }

        if (origText != null && day != null) {
            val label = if (day.type == "연차" || day.type == "병가") "↩ ${WorkStyle.displayLabel(day.type)} 취소·되돌리기" else "↩ 되돌리기"
            val revertBtn = makeText(label, 13f, Color.WHITE, true)
            revertBtn.gravity = Gravity.CENTER
            revertBtn.setPadding(dp(14), dp(7), dp(14), dp(7))
            revertBtn.background = bgRounded(WcColors.NAVY, 999f)
            revertBtn.setOnClickListener { revertDayFromDialog(ds, dialog) }
            val lp = lpWrap()
            lp.marginStart = if (quickRow.childCount > 0) dp(8) else 0
            quickRow.addView(revertBtn, lp)
        } else {
            val revertDisabled = makeText("↩ 되돌리기", 13f, WcColors.DIM, true)
            revertDisabled.gravity = Gravity.CENTER
            revertDisabled.setPadding(dp(14), dp(7), dp(14), dp(7))
            revertDisabled.background = bgRounded(WcColors.PANEL, 999f)
            revertDisabled.alpha = 0.7f
            val lp = lpWrap()
            lp.marginStart = if (quickRow.childCount > 0) dp(8) else 0
            quickRow.addView(revertDisabled, lp)
        }

        val origTv = makeText(
            if (origText != null) "원래 스케줄: $origText" else "스케줄이 있는 날만 되돌릴 수 있어요",
            12f, WcColors.DIM, true
        )
        origTv.setLineSpacing(0f, 1.2f)
        quickCol.addView(origTv, lpMatch().apply { topMargin = dp(8) })
        quickCol.layoutParams = lpMatch().apply { topMargin = dp(12) }
        root.addView(quickCol)

        // 3단 탭 + v1.2.7 메모 탭(4번째)
        val taskCount = day?.tasks?.size ?: 0
        val mateCount = day?.coworkers?.size ?: 0
        val hasMemo = !day?.memo.isNullOrBlank()
        val tabsContainer = LinearLayout(this)
        tabsContainer.orientation = LinearLayout.HORIZONTAL
        tabsContainer.background = bgRounded(WcColors.PANEL, 16f)
        tabsContainer.setPadding(dp(3), dp(3), dp(3), dp(3))
        tabsContainer.layoutParams = lpMatch().apply { topMargin = dp(14) }
        val tabDefs = listOf(
            "tasks" to ("시간대별 업무" + if (taskCount > 0) " $taskCount" else ""),
            "coworkers" to ("같이 근무" + if (mateCount > 0) " $mateCount" else ""),
            "edit" to "구분·시간 수정",
            "memo" to (if (hasMemo) "메모 ✓" else "메모")
        )
        for ((key, label) in tabDefs) {
            val active = key == tab
            val tb = makeText(label, 12f, if (active) Color.WHITE else WcColors.DIM, true)
            tb.gravity = Gravity.CENTER
            tb.isSingleLine = true
            tb.maxLines = 1
            tb.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, TypedValue.COMPLEX_UNIT_SP)
            tb.setPadding(dp(1), dp(10), dp(1), dp(10))
            if (active) tb.background = bgRounded(WcColors.NAVY, 12f)
            tb.setOnClickListener {
                if (key != tab) {
                    renderDayDetailContent(dialog, root, ds, key, if (key == "edit") pendingKind else null)
                }
            }
            tabsContainer.addView(tb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(tabsContainer)

        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        root.addView(body, lpMatch().apply { topMargin = dp(14) })

        when (tab) {
            "coworkers" -> buildCoworkersTab(body, ds, day)
            "edit" -> buildEditTab(body, dialog, root, ds, day, pendingKind)
            "memo" -> buildMemoTab(body, dialog, root, ds, day)
            else -> buildTasksTab(body, ds, day)
        }
    }

    // ── v1.2.7 탭 4: 날짜별 메모장 (당일 이슈 · 특이사항 · 인수인계) ──

    private fun buildMemoTab(body: LinearLayout, dialog: BottomSheetDialog, root: LinearLayout, ds: String, day: DayInfo?) {
        body.addView(
            makeText("날짜 메모", 15f, WcColors.TEXT, true)
        )
        body.addView(
            makeText(
                "당일 이슈 · 인수인계 · 특이사항을 적어 두세요. 메모가 있는 날은 달력 칸 왼쪽 아래 주황 점과 오늘·다가오는 근무 카드, 위젯에 1줄 요약으로 표시돼요.",
                12.5f, WcColors.DIM, false
            ).apply { setLineSpacing(0f, 1.3f) },
            lpMatch().apply { topMargin = dp(4) }
        )

        val input = EditText(this)
        input.hint = "예: 당일 이슈, 인수인계, 특이사항 입력…"
        input.setText(day?.memo.orEmpty())
        input.textSize = 15f
        input.minLines = 4
        input.maxLines = 8
        input.gravity = Gravity.TOP or Gravity.START
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        input.setTextColor(WcColors.TEXT)
        input.setHintTextColor(WcColors.DIM)
        input.background = bgRounded(WcColors.PANEL, 16f, WcColors.BORDER, 1f)
        input.setPadding(dp(12), dp(12), dp(12), dp(12))
        // v1.3.7: 저장하지 않은 메모가 있으면 스와이프로 날짜를 넘기지 않도록 변경 여부를 추적합니다.
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (dayDetail?.tab == "memo") {
                    dayMemoDirty = s?.toString().orEmpty().trim() != day?.memo.orEmpty().trim()
                }
            }
        })
        body.addView(input, lpMatch().apply { topMargin = dp(10) })

        val btnRow = LinearLayout(this)
        btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.gravity = Gravity.CENTER_VERTICAL
        btnRow.layoutParams = lpMatch().apply { topMargin = dp(12) }

        val saveBtn = makeActionButton("저장", Color.WHITE, WcColors.NAVY) {
            saveMemo(ds, input.text.toString())
            toast(if (input.text.toString().trim().isEmpty()) "메모를 지웠어요." else "메모를 저장했어요.")
            renderDayDetailContent(dialog, root, ds, "memo", null)
        }
        btnRow.addView(saveBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val clearBtn = makeActionButton("지우기", WcColors.SUN, WcColors.WHITE, WcColors.SUN) {
            input.setText("")
            saveMemo(ds, "")
            toast("메모를 지웠어요.")
            renderDayDetailContent(dialog, root, ds, "memo", null)
        }
        val clearLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        clearLp.marginStart = dp(8)
        btnRow.addView(clearBtn, clearLp)
        body.addView(btnRow)
    }

    /** v1.2.7: 날짜 메모를 저장(빈 값이면 삭제)하고 화면·위젯을 즉시 갱신합니다. */
    private fun saveMemo(ds: String, raw: String) {
        val text = raw.trim()
        val existing = repo.getDay(ds)
        if (existing == null) {
            if (text.isNotEmpty()) repo.upsertDay(ds, DayInfo(memo = text))
        } else {
            repo.upsertDay(ds, existing.copy(memo = text.ifEmpty { null }))
        }
        renderAll()
        updateWidgets()
    }

    private fun applySpecialDirect(ds: String, day: DayInfo, dialog: BottomSheetDialog) {
        val updated = day.copy(type = "특근", original = day.original, userEdited = true)
        repo.upsertDay(ds, updated)
        dialog.dismiss()
        renderAll()
        updateWidgets()
        toast("${WorkCalendarLogic.dateTitle(ds)} 일정을 ${WorkCalendarLogic.shiftText("특근", day.time)}로 저장했어요.")
    }

    private fun revertDayFromDialog(ds: String, dialog: BottomSheetDialog) {
        val day = repo.getDay(ds) ?: return
        val orig = day.original ?: return
        val restored = day.copy(
            type = orig.type, time = orig.time, userEdited = false,
            leaveHours = null, leaveStart = null, leaveEnd = null, overtimeHours = null
        )
        repo.upsertDay(ds, restored)
        dialog.dismiss()
        renderAll()
        updateWidgets()
        toast("${WorkCalendarLogic.dateTitle(ds)} 원래 스케줄(${WorkCalendarLogic.shiftText(orig.type, orig.time)})로 되돌렸어요.")
    }

    // ── 탭 1: 시간대별 업무 ──

    /**
     * v1.0.2: 그날 내 개인 직책(역할 · 시간 · 섹션) 카드.
     * 엑셀 하단 직책 표에서 읽은 내 직책이 있을 때만 표시합니다.
     */
    private fun addDutiesCard(body: LinearLayout, ds: String, day: DayInfo?) {
        val duties = day?.duties ?: return
        if (duties.isEmpty()) return
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(14), dp(12), dp(14), dp(12))
        card.background = bgRounded(WcColors.TPR.bg, 16f)
        card.addView(
            makeText(if (ds == today.toString()) "오늘 내 직책" else "이 날 내 직책", 13f, WcColors.TPR.text, true),
            lpMatch()
        )
        for (d in duties) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val rlp = lpMatch()
            if (card.childCount > 1) rlp.topMargin = dp(7)
            row.addView(makeText(d.role, 15f, WcColors.TEXT, true), lpWrap())
            val timeText = DutyMatcher.formatTime(d.time)
            if (timeText.isNotBlank()) {
                val t = makeText(timeText, 12f, Color.WHITE, true)
                t.setPadding(dp(7), dp(3), dp(7), dp(3))
                t.background = bgRounded(WcColors.TPR.solid, 999f)
                t.isSingleLine = true
                val tlp = lpWrap()
                tlp.marginStart = dp(7)
                row.addView(t, tlp)
            }
            val sub = listOf(d.section, d.group).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank()) {
                val sv = makeText(sub, 11.5f, WcColors.DIM, false)
                val slp = lpWrap()
                slp.marginStart = dp(7)
                row.addView(sv, slp)
            }
            card.addView(row, rlp)
        }
        body.addView(card, lpMatch().apply { bottomMargin = dp(12) })
    }

    private fun buildTasksTab(body: LinearLayout, ds: String, day: DayInfo?) {
        val tasks = day?.tasks ?: emptyList()
        val coworkers = day?.coworkers ?: emptyList()
        val coworkerTaskCount = coworkers.count { it.tasks.isNotEmpty() }
        val isToday = ds == today.toString()
        val nowHM = WorkCalendarLogic.nowHM()
        val status = if (isToday) WorkCalendarLogic.taskStatus(tasks, nowHM) else WorkCalendarLogic.DayTaskStatus()
        val cur = if (isToday) status.current else null
        val nxt = if (isToday) status.next else null
        val nnext = if (isToday) status.nextNext else null

        // v1.0.2: 당일 개인 직책(엑셀 하단 직책 표)을 시간대별 업무 목록 위에 크게 보여 줍니다.
        addDutiesCard(body, ds, day)

        if (isToday && (cur != null || nxt != null)) {
            val text = StringBuilder()
            if (cur != null) {
                text.append("지금 ${cur.name} ${cur.time}")
                if (nxt != null) text.append(" · 다음 ${nxt.name} ${nxt.time}")
                if (nnext != null) text.append(" · 그다음 ${nnext.name} ${nnext.time}")
            } else if (nxt != null) {
                text.append("다음 업무 ${nxt.name} ${nxt.time}")
                if (nnext != null) text.append(" · 그다음 ${nnext.name} ${nnext.time}")
            }
            val tv = makeText(text.toString(), 13.5f, WcColors.NAVY, true)
            tv.setPadding(dp(14), dp(12), dp(14), dp(12))
            tv.background = bgRounded(WcColors.TPR.bg, 16f)
            tv.setLineSpacing(0f, 1.25f)
            body.addView(tv, lpMatch().apply { bottomMargin = dp(12) })
        }

        if (tasks.isEmpty()) {
            val empty = makeText("이 날은 시간대별 업무가 없어요.", 14f, WcColors.DIM, false)
            empty.gravity = Gravity.CENTER
            empty.setPadding(dp(16), dp(18), dp(16), dp(18))
            empty.background = bgRounded(WcColors.PANEL, 16f)
            body.addView(empty, lpMatch())
            return
        }

        if (coworkerTaskCount == 0) {
            val note = makeText(
                "이 날은 동료 시간대 업무 정보가 없어요. 데일리태스크 엑셀을 첨부하면 시간대마다 같이 하는 동료를 보여줘요.",
                14f, WcColors.DIM, true
            )
            note.setPadding(dp(14), dp(12), dp(14), dp(12))
            note.background = bgRounded(WcColors.PANEL, 16f)
            body.addView(note, lpMatch().apply { bottomMargin = dp(12) })
        }

        for ((idx, task) in tasks.withIndex()) {
            val range = WorkCalendarLogic.rangeStartEnd(task.time)
            val isNow = isToday && range != null && range.start <= nowHM && nowHM < range.end
            val isNextTask = isToday && nxt != null && task.time == nxt.time && task.name == nxt.name
            val isNextNextTask = isToday && nnext != null && task.time == nnext.time && task.name == nnext.name
            val accent = WcColors.taskColor(task.name)

            val itemRow = LinearLayout(this)
            itemRow.orientation = LinearLayout.HORIZONTAL
            itemRow.gravity = Gravity.TOP
            itemRow.layoutParams = lpMatch().apply { bottomMargin = dp(8) }

            val dot = View(this)
            dot.background = bgRounded(accent, 999f)
            val dotLp = LinearLayout.LayoutParams(dp(10), dp(10))
            dotLp.topMargin = dp(18)
            itemRow.addView(dot, dotLp)

            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(12), dp(10), dp(12), dp(10))
            card.background = bgRounded(if (isNow) WcColors.TPR.bg else WcColors.PANEL, 16f)
            if (task.name == "휴게" && !isNow) card.alpha = 0.75f
            card.isClickable = true
            card.setOnClickListener { showTaskDetailDialog(ds, idx) }
            val cardLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            cardLp.marginStart = dp(8)
            itemRow.addView(card, cardLp)

            val topRow = LinearLayout(this)
            topRow.orientation = LinearLayout.HORIZONTAL
            topRow.gravity = Gravity.CENTER_VERTICAL
            topRow.addView(makeText(task.time, 12.5f, WcColors.TEXT, true))

            val nameTv = makeText(task.name, 15f, WcColors.TEXT, true)
            val nameLp = lpWrap()
            nameLp.marginStart = dp(6)
            topRow.addView(nameTv, nameLp)

            val category = WcColors.taskCategory(task.name)
            if (category != null) {
                val cat = makeText(category, 10.5f, WcColors.DIM, true)
                cat.setPadding(dp(6), dp(2), dp(6), dp(2))
                cat.background = bgRounded(WcColors.WHITE, 999f)
                cat.isSingleLine = true
                val catLp = lpWrap()
                catLp.marginStart = dp(6)
                topRow.addView(cat, catLp)
            }

            if (isNow) {
                topRow.addView(makePill("지금", Color.WHITE, WcColors.TPR.solid, dp(6)))
            } else if (isNextTask) {
                topRow.addView(makePill("다음", Color.WHITE, WcColors.NAVY, dp(6)))
            } else if (isNextNextTask) {
                val nn = makeText("그다음", 10.5f, WcColors.NAVY, true)
                nn.setPadding(dp(6), dp(2), dp(6), dp(2))
                nn.background = bgRounded(WcColors.WHITE, 999f, WcColors.BORDER, 1f)
                nn.isSingleLine = true
                val lp = lpWrap()
                lp.marginStart = dp(6)
                topRow.addView(nn, lp)
            }

            val spacer = View(this)
            topRow.addView(spacer, LinearLayout.LayoutParams(0, dp(1), 1f))

            val dur = WorkCalendarLogic.durationText(task.time)
            val durTv = makeText(if (dur.isNotEmpty()) "$dur ›" else "›", 12f, WcColors.DIM, true)
            val durLp = lpWrap()
            durLp.marginStart = dp(6)
            topRow.addView(durTv, durLp)
            card.addView(topRow, lpMatch())

            if (!WorkCalendarLogic.isMeeting(task.name) && coworkerTaskCount > 0) {
                val mates = WorkCalendarLogic.taskMates(task, coworkers, prefs().myName)
                val label = "같이 ${task.name}"
                val ssb = SpannableStringBuilder()
                ssb.append(label)
                ssb.setSpan(ForegroundColorSpan(accent), 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                ssb.setSpan(StyleSpan(Typeface.BOLD), 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                val tail = if (mates.isEmpty()) " 하는 동료 없음" else " · ${WorkCalendarLogic.taskMatesDisplay(mates)}"
                ssb.append(tail)
                ssb.setSpan(ForegroundColorSpan(WcColors.DIM), label.length, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                val matesTv = makeText(ssb, 12.5f, WcColors.DIM, true)
                matesTv.setLineSpacing(0f, 1.2f)
                matesTv.layoutParams = lpMatch().apply { topMargin = dp(5) }
                card.addView(matesTv)
            }

            body.addView(itemRow)
        }
    }

    private fun showTaskDetailDialog(ds: String, taskIdx: Int) {
        val day = repo.getDay(ds) ?: return
        val task = day.tasks.getOrNull(taskIdx) ?: return
        val isToday = ds == today.toString()
        val nowHM = WorkCalendarLogic.nowHM()
        val status = if (isToday) WorkCalendarLogic.taskStatus(day.tasks, nowHM) else WorkCalendarLogic.DayTaskStatus()
        val statusLabel: String? = when {
            isToday && status.current != null && status.current.time == task.time && status.current.name == task.name -> "지금"
            isToday && status.next != null && status.next.time == task.time && status.next.name == task.name -> "다음"
            isToday && status.nextNext != null && status.nextNext.time == task.time && status.nextNext.name == task.name -> "그다음"
            else -> null
        }
        val hasCoworkerTaskInfo = day.coworkers.any { it.tasks.isNotEmpty() }
        val meeting = WorkCalendarLogic.isMeeting(task.name)
        val mates: List<TaskMate>? =
            if (meeting) null
            else if (hasCoworkerTaskInfo) WorkCalendarLogic.taskMates(task, day.coworkers, prefs().myName)
            else null
        val accent = WcColors.taskColor(task.name)
        val category = WcColors.taskCategory(task.name)

        val (dialog, root) = newSheet(false)
        root.addView(makeText(WorkCalendarLogic.dateTitle(ds), 13f, WcColors.DIM, true))

        val headRow = LinearLayout(this)
        headRow.orientation = LinearLayout.HORIZONTAL
        headRow.gravity = Gravity.TOP
        headRow.layoutParams = lpMatch().apply { topMargin = dp(4) }
        val headLeft = LinearLayout(this)
        headLeft.orientation = LinearLayout.VERTICAL
        headRow.addView(headLeft, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val h3 = LinearLayout(this)
        h3.orientation = LinearLayout.HORIZONTAL
        h3.gravity = Gravity.CENTER_VERTICAL
        val dot = View(this)
        dot.background = bgRounded(accent, 999f)
        h3.addView(dot, LinearLayout.LayoutParams(dp(12), dp(12)))
        val titleTv = makeText(task.name, 22f, WcColors.TEXT, true)
        val titleLp = lpWrap()
        titleLp.marginStart = dp(6)
        h3.addView(titleTv, titleLp)
        if (category != null) {
            val catTv = makeText(category, 11.5f, WcColors.DIM, true)
            catTv.setPadding(dp(7), dp(2), dp(7), dp(2))
            catTv.background = bgRounded(WcColors.PANEL, 999f)
            catTv.isSingleLine = true
            val lp = lpWrap()
            lp.marginStart = dp(6)
            h3.addView(catTv, lp)
        }
        if (statusLabel != null) {
            val st = makeText(statusLabel, 11.5f, Color.WHITE, true)
            st.setPadding(dp(7), dp(2), dp(7), dp(2))
            st.background = bgRounded(WcColors.NAVY, 999f)
            st.isSingleLine = true
            val lp = lpWrap()
            lp.marginStart = dp(6)
            h3.addView(st, lp)
        }
        headLeft.addView(h3)

        val timeLine = LinearLayout(this)
        timeLine.orientation = LinearLayout.HORIZONTAL
        timeLine.gravity = Gravity.CENTER_VERTICAL
        timeLine.addView(makeText(task.time, 18f, WcColors.TEXT, true))
        val dur = WorkCalendarLogic.durationText(task.time)
        if (dur.isNotEmpty()) {
            val d = makeText(dur, 14f, WcColors.DIM, true)
            val lp = lpWrap()
            lp.marginStart = dp(8)
            timeLine.addView(d, lp)
        }
        headLeft.addView(timeLine, lpMatch().apply { topMargin = dp(3) })

        val close = makeText("✕", 18f, WcColors.TEXT, true)
        close.gravity = Gravity.CENTER
        close.background = bgRounded(WcColors.PANEL, 999f)
        close.setOnClickListener { dialog.dismiss() }
        headRow.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        root.addView(headRow)

        if (mates != null) {
            val matesHeading = LinearLayout(this)
            matesHeading.orientation = LinearLayout.HORIZONTAL
            matesHeading.gravity = Gravity.CENTER_VERTICAL
            matesHeading.layoutParams = lpMatch().apply { topMargin = dp(16) }
            matesHeading.addView(makeText("같이 ${task.name}", 16f, accent, true))
            val cnt = makeText("${mates.size}명", 13f, WcColors.DIM, true)
            val lp = lpWrap()
            lp.marginStart = dp(6)
            matesHeading.addView(cnt, lp)
            root.addView(matesHeading)

            if (mates.isEmpty()) {
                val empty = makeText("이 시간대에 같이 ${task.name} 하는 동료가 없어요.", 14f, WcColors.DIM, true)
                empty.setPadding(dp(16), dp(14), dp(16), dp(14))
                empty.background = bgRounded(WcColors.PANEL, 16f)
                root.addView(empty, lpMatch().apply { topMargin = dp(8) })
            } else {
                root.addView(
                    makeText("이름을 누르면 그 직원 상세 근무를 볼 수 있어요.", 12f, WcColors.DIM, true),
                    lpMatch().apply { topMargin = dp(4) }
                )
                for (mate in mates) {
                    val card = LinearLayout(this)
                    card.orientation = LinearLayout.VERTICAL
                    card.setPadding(dp(14), dp(11), dp(14), dp(11))
                    card.background = bgRounded(WcColors.PANEL, 16f)
                    card.isClickable = true
                    card.setOnClickListener { showCoworkerDetailDialog(ds, mate.name) }

                    val nameRow = LinearLayout(this)
                    nameRow.orientation = LinearLayout.HORIZONTAL
                    nameRow.gravity = Gravity.CENTER_VERTICAL
                    nameRow.addView(makeText(mate.name, 15f, WcColors.TEXT, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    nameRow.addView(makeText("›", 15f, WcColors.DIM, true))
                    card.addView(nameRow, lpMatch())

                    card.addView(
                        makeText("${task.name} ${mate.ranges.joinToString(", ")}", 13f, WcColors.TEXT, true),
                        lpMatch().apply { topMargin = dp(3) }
                    )

                    val overlaps = WorkCalendarLogic.overlapRanges(task, mate)
                    if (overlaps.isNotEmpty()) {
                        val overlapText = overlaps.joinToString(", ") { o ->
                            val mins = (WorkCalendarLogic.toMin(o.end) ?: 0) - (WorkCalendarLogic.toMin(o.start) ?: 0)
                            "${o.start}~${o.end} (${WorkCalendarLogic.minutesText(mins)})"
                        }
                        card.addView(
                            makeText("나와 겹치는 시간 $overlapText", 13f, WcColors.DIM, true),
                            lpMatch().apply { topMargin = dp(3) }
                        )
                    }
                    root.addView(card, lpMatch().apply { topMargin = dp(8) })
                }
            }
        } else if (!meeting && !hasCoworkerTaskInfo) {
            val note = makeText(
                "이 날은 동료 시간대 업무 정보가 없어요. 데일리태스크 엑셀을 첨부하면 같이 하는 동료를 보여줘요.",
                14f, WcColors.DIM, true
            )
            note.setPadding(dp(16), dp(14), dp(16), dp(14))
            note.background = bgRounded(WcColors.PANEL, 16f)
            root.addView(note, lpMatch().apply { topMargin = dp(16) })
        }

        val closeBtn = makeText("닫기", 16f, Color.WHITE, true)
        closeBtn.gravity = Gravity.CENTER
        closeBtn.setPadding(0, dp(13), 0, dp(13))
        closeBtn.background = bgRounded(WcColors.NAVY, 16f)
        closeBtn.setOnClickListener { dialog.dismiss() }
        root.addView(closeBtn, lpMatch().apply { topMargin = dp(18) })

        dialog.show()
    }

    // ── 탭 2: 같이 근무 ──

    private fun buildCoworkersTab(body: LinearLayout, ds: String, day: DayInfo?) {
        val coworkers = day?.coworkers ?: emptyList()
        if (coworkers.isEmpty()) {
            val empty = makeText("이 날은 같이 근무하는 사람 명단이 없어요.", 14f, WcColors.DIM, false)
            empty.gravity = Gravity.CENTER
            empty.setPadding(dp(16), dp(18), dp(16), dp(18))
            empty.background = bgRounded(WcColors.PANEL, 16f)
            body.addView(empty, lpMatch())
            return
        }
        body.addView(makeText("직원 이름을 누르면 그 직원 상세 근무를 볼 수 있어요.", 12f, WcColors.DIM, true))

        val order = ArrayList<String>()
        order.addAll(WorkCalendarLogic.GROUPS)
        for (c in coworkers) {
            if (!order.contains(c.group)) order.add(c.group)
        }

        for (group in order) {
            val members = coworkers.filter { it.group == group }
            if (members.isEmpty()) continue
            val label = WorkCalendarLogic.groupLabel(group)

            val block = LinearLayout(this)
            block.orientation = LinearLayout.VERTICAL
            block.layoutParams = lpMatch().apply { topMargin = dp(14) }

            val head = LinearLayout(this)
            head.orientation = LinearLayout.HORIZONTAL
            head.gravity = Gravity.CENTER_VERTICAL
            val badge = makeText(label, 13.5f, Color.WHITE, true)
            badge.setPadding(dp(8), dp(3), dp(8), dp(3))
            badge.background = bgRounded(WcColors.groupColor(group), 8f)
            badge.isSingleLine = true
            head.addView(badge)
            val cnt = makeText("${members.size}명", 13.5f, WcColors.DIM, true)
            val lp = lpWrap()
            lp.marginStart = dp(8)
            head.addView(cnt, lp)
            block.addView(head, lpMatch())

            val chipGroup = ChipGroup(this)
            chipGroup.setChipSpacingHorizontal(dp(6))
            chipGroup.setChipSpacingVertical(dp(6))
            chipGroup.layoutParams = lpMatch().apply { topMargin = dp(8) }

            for (c in members) {
                val me = WorkCalendarLogic.isMeName(c.name, prefs().myName)
                val chip = Chip(this)
                chip.isCheckable = false
                chip.setChipStrokeWidth(0f)
                chip.setChipBackgroundColor(ColorStateList.valueOf(if (me) WcColors.NAVY else WcColors.PANEL))
                chip.setChipStartPadding(dp(12).toFloat())
                chip.setChipEndPadding(dp(12).toFloat())
                chip.setTextStartPadding(0f)
                chip.setTextEndPadding(0f)
                chip.setChipMinHeight(dp(32).toFloat())

                val ssb = SpannableStringBuilder()
                val nameText = c.name + if (me) " (나)" else ""
                ssb.append(nameText)
                ssb.setSpan(StyleSpan(Typeface.BOLD), 0, nameText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                val infoStart = ssb.length
                ssb.append(" ${c.shift} ${c.time}")
                if (!me) ssb.append(" ›")
                ssb.setSpan(
                    ForegroundColorSpan(if (me) Color.WHITE else WcColors.TEXT),
                    0, nameText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                ssb.setSpan(
                    ForegroundColorSpan(if (me) Color.WHITE else WcColors.DIM),
                    infoStart, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                ssb.setSpan(RelativeSizeSpan(0.92f), infoStart, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                chip.text = ssb
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                chip.setTextColor(if (me) Color.WHITE else WcColors.TEXT)
                if (me) {
                    chip.isClickable = false
                    chip.isFocusable = false
                } else {
                    chip.setOnClickListener { showCoworkerDetailDialog(ds, c.name) }
                }
                chipGroup.addView(chip)
            }
            block.addView(chipGroup)
            body.addView(block)
        }
    }

    // ── 탭 3: 구분·시간 수정 ──

    private fun buildEditTab(
        body: LinearLayout,
        dialog: BottomSheetDialog,
        root: LinearLayout,
        ds: String,
        day: DayInfo?,
        pendingKind: String?
    ) {
        val dayKind = day?.type?.takeIf { it.isNotBlank() }
        val selectedKind = pendingKind ?: dayKind ?: "TPR근무"
        val dayRange = if (day != null && WorkCalendarLogic.isWork(day.type)) WorkCalendarLogic.rangeStartEnd(day.time) else null
        val startTime = dayRange?.start ?: "11:30"
        val endTime = dayRange?.end ?: "20:30"
        renderEditTabContent(
            body, dialog, root, ds, day, selectedKind, startTime, endTime,
            day?.leaveHours, day?.leaveStart, day?.leaveEnd, day?.overtimeHours
        )
    }

    private fun renderEditTabContent(
        body: LinearLayout,
        dialog: BottomSheetDialog,
        root: LinearLayout,
        ds: String,
        day: DayInfo?,
        selectedKind: String,
        startTime: String,
        endTime: String,
        leaveHours: Double?,
        leaveStart: String?,
        leaveEnd: String?,
        overtimeHours: Double?
    ) {
        body.removeAllViews()
        // v1.3.7: 저장 전 편집 초안을 기억해 두었다가, 저장하지 않은 채 스와이프하면 날짜 이동을 막습니다.
        dayEditDraft = DayEditDraft(ds, selectedKind, startTime, endTime, leaveHours, leaveStart, leaveEnd, overtimeHours)
        val isWorkKind = WorkCalendarLogic.isWork(selectedKind)
        val isLeaveKind = selectedKind == "연차"
        val isOvertimeKind = WorkCalendarLogic.isOvertime(selectedKind)

        // 8개 구분 칩 (4 × 2) — v1.2.6: 「근무」 자리를 「연장근무」로 교체
        WorkCalendarLogic.KINDS.chunked(4).forEachIndexed { rowIdx, rowKinds ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.layoutParams = lpMatch().apply { topMargin = if (rowIdx == 0) 0 else dp(6) }
            for ((colIdx, kind) in rowKinds.withIndex()) {
                val kc = WcColors.kind(kind)
                val selected = kind == selectedKind
                val chip = TextView(this)
                chip.text = WorkStyle.displayLabel(kind)
                chip.gravity = Gravity.CENTER
                chip.isSingleLine = false
                chip.maxLines = 2
                chip.includeFontPadding = false
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                chip.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                chip.setTextColor(if (selected) Color.WHITE else kc.text)
                chip.background = if (selected) bgRounded(kc.solid, 16f) else bgRounded(kc.bg, 16f)
                chip.setAutoSizeTextTypeUniformWithConfiguration(7, 13, 1, TypedValue.COMPLEX_UNIT_SP)
                val lp = LinearLayout.LayoutParams(0, dp(44), 1f)
                lp.marginStart = if (colIdx == 0) 0 else dp(6)
                chip.layoutParams = lp
                chip.setOnClickListener {
                    if (kind != selectedKind) {
                        var lh = leaveHours
                        var ls = leaveStart
                        var le = leaveEnd
                        var oh = overtimeHours
                        when {
                            kind == "OFF" || kind == "병가" -> {
                                lh = null; ls = null; le = null; oh = null
                            }
                            kind == "연차" -> {
                                // 근무일에 적어 둔 부분 연차(시간·시간대)는 연차로 바꿔도 그대로 살립니다.
                                oh = null
                            }
                            kind == "연장근무" -> {
                                lh = null; ls = null; le = null
                                oh = if (oh != null && oh > 0.0) oh else 1.0
                            }
                            else -> {
                                // 근무 구분으로 바꾸면 연차 기록은 부분 연차로 유지합니다.
                                if (lh != null && lh <= 0.0) lh = null
                            }
                        }
                        renderEditTabContent(
                            body, dialog, root, ds, day, kind,
                            if (WorkCalendarLogic.isWork(kind)) startTime else "11:30",
                            if (WorkCalendarLogic.isWork(kind)) endTime else "20:30",
                            lh, ls, le, oh
                        )
                    }
                }
                row.addView(chip)
            }
            body.addView(row)
        }

        if (selectedKind == "특근") {
            val spLabel = WorkStyle.displayLabel("특근")
            val spEuRo = euroRo(spLabel)
            val msg = if (day != null && WorkCalendarLogic.isWork(day.type)) {
                "${spEuRo} 바꿔도 근무 시간은 그대로예요. 구분만 ${spEuRo} 바뀌고, 저장하면 원래 스케줄로 되돌릴 수 있어요."
            } else {
                "${spLabel} 시간을 골라 저장해 주세요. 저장하면 원래 스케줄로 되돌릴 수 있어요."
            }
            body.addView(makePanelText(msg, dp(12)))
        }

        val origText = WorkCalendarLogic.originalText(day)
        if (origText != null && day != null) {
            val box = LinearLayout(this)
            box.orientation = LinearLayout.VERTICAL
            box.setPadding(dp(16), dp(12), dp(16), dp(12))
            box.background = bgRounded(WcColors.PANEL, 16f)
            box.layoutParams = lpMatch().apply { topMargin = dp(12) }
            box.addView(makeText("원래 스케줄: $origText", 14f, WcColors.TEXT, true))
            val revertLabel = if (day.type == "연차" || day.type == "병가") "↩ ${WorkStyle.displayLabel(day.type)} 취소·되돌리기" else "↩ 되돌리기"
            val revertBtn = makeText(revertLabel, 13f, Color.WHITE, true)
            revertBtn.gravity = Gravity.CENTER
            revertBtn.setPadding(dp(14), dp(7), dp(14), dp(7))
            revertBtn.background = bgRounded(WcColors.NAVY, 999f)
            revertBtn.setOnClickListener { revertDayFromDialog(ds, dialog) }
            box.addView(revertBtn, lpWrap().apply { topMargin = dp(8) })
            body.addView(box)
        }

        if (isLeaveKind && day?.type != "연차") {
            body.addView(
                makePanelText(
                    "연차를 쓰면 그날은 근무 대신 연차로 표시돼요. 사용 시간(1~8시간)과 시간대(선택)를 고르면 그만큼 연차에서 차감되고, 원래 스케줄은 저장해 두니 취소하면 그대로 되돌릴 수 있어요.",
                    dp(12)
                )
            )
        } else if (selectedKind == "병가" && day?.type != "병가") {
            body.addView(
                makePanelText(
                    "병가를 쓰면 그날은 OFF처럼 하루종일로 표시돼요. 원래 스케줄은 저장해 두니, 취소하면 그대로 되돌릴 수 있어요.",
                    dp(12)
                )
            )
        }

        // ── v1.2.6 연차 사용 시간 (1일 = 8시간) + 시간대 ──
        if (isLeaveKind) {
            val effectiveHours = (leaveHours ?: WorkCalendarLogic.LEAVE_HOURS_PER_DAY)
                .coerceIn(1.0, WorkCalendarLogic.LEAVE_HOURS_PER_DAY)
            body.addView(
                makeText("🕒 연차 사용 시간 (1일 = 8시간)", 14f, WcColors.TEXT, true),
                lpMatch().apply { topMargin = dp(16) }
            )
            addHourChipRows(
                body = body,
                options = WorkCalendarLogic.LEAVE_HOUR_OPTIONS,
                selected = effectiveHours,
                labelOf = { h -> leaveChipLabel(h) },
                onPick = { h ->
                    renderEditTabContent(body, dialog, root, ds, day, selectedKind, startTime, endTime, h, null, null, overtimeHours)
                }
            )
            body.addView(
                makeText(
                    "연차 사용 시간대 (선택) · 시작과 종료를 고르면 사용 시간이 자동으로 계산돼요. 예: 17:30~20:30 → 3시간",
                    12f, WcColors.DIM, true
                ),
                lpMatch().apply { topMargin = dp(10) }
            )
            addLeaveRangeFields(body, dialog, root, ds, day, selectedKind, startTime, endTime, leaveHours, leaveStart, leaveEnd, overtimeHours)
        }

        // ── v1.2.6 근무 시간 ──
        if (isWorkKind) {
            val quickRow = LinearLayout(this)
            quickRow.orientation = LinearLayout.HORIZONTAL
            quickRow.layoutParams = lpMatch().apply { topMargin = dp(16) }
            for ((idx, pair) in WorkCalendarLogic.QUICK_TIMES.withIndex()) {
                val qs = pair.first
                val qe = pair.second
                val selected = startTime == qs && endTime == qe
                val qb = makeText("$qs~$qe", 14f, if (selected) Color.WHITE else WcColors.TEXT, true)
                qb.gravity = Gravity.CENTER
                qb.setPadding(dp(14), dp(8), dp(14), dp(8))
                qb.background = if (selected) bgRounded(WcColors.NAVY, 999f) else bgRounded(WcColors.PANEL, 999f)
                qb.setOnClickListener {
                    renderEditTabContent(body, dialog, root, ds, day, selectedKind, qs, qe, leaveHours, leaveStart, leaveEnd, overtimeHours)
                }
                val lp = lpWrap()
                lp.marginStart = if (idx == 0) 0 else dp(8)
                quickRow.addView(qb, lp)
            }
            body.addView(quickRow)

            val timeRow = LinearLayout(this)
            timeRow.orientation = LinearLayout.HORIZONTAL
            timeRow.layoutParams = lpMatch().apply { topMargin = dp(14) }
            timeRow.addView(
                makeTimeField("시작 시간", startTime) { newValue ->
                    renderEditTabContent(body, dialog, root, ds, day, selectedKind, newValue, endTime, leaveHours, leaveStart, leaveEnd, overtimeHours)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            val endLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            endLp.marginStart = dp(12)
            timeRow.addView(
                makeTimeField("종료 시간", endTime) { newValue ->
                    renderEditTabContent(body, dialog, root, ds, day, selectedKind, startTime, newValue, leaveHours, leaveStart, leaveEnd, overtimeHours)
                },
                endLp
            )
            body.addView(timeRow)

            // 근무일 부분 연차 (선택) — 기존 근무는 그대로 두고 연차 시간만 덧붙입니다.
            body.addView(
                makeText("🌿 부분 연차 (선택 · 기존 근무는 그대로 유지)", 14f, WcColors.TEXT, true),
                lpMatch().apply { topMargin = dp(18) }
            )
            body.addView(
                makeText(
                    "근무일에 시간단위 연차를 함께 쓸 수 있어요. 시간만 고르거나, 아래에서 시간대를 골라 자동 계산할 수도 있어요.",
                    12f, WcColors.DIM, true
                ),
                lpMatch().apply { topMargin = dp(6) }
            )
            val partialOptions = listOf<Double?>(null) + WorkCalendarLogic.LEAVE_HOUR_OPTIONS.filter { it < WorkCalendarLogic.LEAVE_HOURS_PER_DAY }
            addNullableHourChipRows(
                body = body,
                options = partialOptions,
                selected = leaveHours,
                labelOf = { h -> if (h == null) "없음" else leaveChipLabel(h) },
                onPick = { h ->
                    renderEditTabContent(body, dialog, root, ds, day, selectedKind, startTime, endTime, h, null, null, overtimeHours)
                }
            )
            addLeaveRangeFields(body, dialog, root, ds, day, selectedKind, startTime, endTime, leaveHours, leaveStart, leaveEnd, overtimeHours)
        }

        // ── v1.2.6 연장근무 시간 ──
        if (isOvertimeKind) {
            val effectiveOt = (overtimeHours ?: 1.0).coerceAtLeast(0.5)
            body.addView(
                makeText("⏱ 연장근무 시간", 14f, WcColors.TEXT, true),
                lpMatch().apply { topMargin = dp(16) }
            )
            body.addView(
                makeText(
                    "추가로 일한 시간을 고르면 하단 「연장근무」 배지에 시간 합계로 쌓여요. 달력에는 +2h 처럼 표시돼요.",
                    12f, WcColors.DIM, true
                ),
                lpMatch().apply { topMargin = dp(6) }
            )
            addOvertimeChipRows(
                body = body,
                selected = effectiveOt,
                showNone = false,
                onPick = { h ->
                    renderEditTabContent(body, dialog, root, ds, day, selectedKind, startTime, endTime, null, null, null, h)
                },
                onDirect = {
                    promptOvertimeDirectInput(body, dialog, root, ds, day, selectedKind, startTime, endTime, null, null, null, overtimeHours)
                }
            )
        } else if (isWorkKind) {
            body.addView(
                makeText("⏱ 추가 근무 시간 (연장근무 · 선택)", 14f, WcColors.TEXT, true),
                lpMatch().apply { topMargin = dp(18) }
            )
            addOvertimeChipRows(
                body = body,
                selected = overtimeHours ?: 0.0,
                showNone = true,
                onPick = { h ->
                    renderEditTabContent(body, dialog, root, ds, day, selectedKind, startTime, endTime, leaveHours, leaveStart, leaveEnd, if (h <= 0.0) null else h)
                },
                onDirect = {
                    promptOvertimeDirectInput(body, dialog, root, ds, day, selectedKind, startTime, endTime, leaveHours, leaveStart, leaveEnd, overtimeHours)
                }
            )
        }

        val saveBtn = makeText("저장", 16f, Color.WHITE, true)
        saveBtn.gravity = Gravity.CENTER
        saveBtn.setPadding(0, dp(14), 0, dp(14))
        saveBtn.background = bgRounded(WcColors.NAVY, 16f)
        saveBtn.setOnClickListener {
            if (isWorkKind) {
                if (startTime.isBlank() || endTime.isBlank()) {
                    toast("시작 시간과 종료 시간을 입력해 주세요.")
                    return@setOnClickListener
                }
                if (endTime <= startTime) {
                    toast("종료 시간은 시작 시간보다 뒤여야 해요.")
                    return@setOnClickListener
                }
            }
            val hasLS = !leaveStart.isNullOrBlank()
            val hasLE = !leaveEnd.isNullOrBlank()
            if ((isLeaveKind || isWorkKind) && hasLS != hasLE) {
                toast("연차 시작 시간과 종료 시간을 모두 골라 주세요.")
                return@setOnClickListener
            }
            var outLeaveHours: Double? = null
            var outLeaveStart: String? = null
            var outLeaveEnd: String? = null
            var outOvertime: Double? = null
            val newTime: String
            when {
                isWorkKind -> {
                    newTime = "$startTime~$endTime"
                    val lh = leaveHours
                    if (lh != null && lh > 0.0) {
                        outLeaveHours = lh.coerceIn(0.5, WorkCalendarLogic.LEAVE_HOURS_PER_DAY)
                        if (hasLS && hasLE) {
                            outLeaveStart = leaveStart
                            outLeaveEnd = leaveEnd
                        }
                    }
                    val oh = overtimeHours
                    if (oh != null && oh > 0.0) outOvertime = oh
                }
                isLeaveKind -> {
                    newTime = "하루종일"
                    var h = leaveHours
                    if (hasLS && hasLE) {
                        h = WorkCalendarLogic.hoursBetween(leaveStart, leaveEnd) ?: h
                    }
                    outLeaveHours = (h ?: WorkCalendarLogic.LEAVE_HOURS_PER_DAY)
                        .coerceIn(1.0, WorkCalendarLogic.LEAVE_HOURS_PER_DAY)
                    if (hasLS && hasLE) {
                        outLeaveStart = leaveStart
                        outLeaveEnd = leaveEnd
                    }
                }
                isOvertimeKind -> {
                    newTime = "하루종일"
                    outOvertime = (overtimeHours ?: 1.0).coerceIn(0.5, WorkCalendarLogic.MAX_OVERTIME_HOURS)
                }
                else -> {
                    newTime = "하루종일"
                }
            }
            val prev = repo.getDay(ds)
            val original = prev?.original
            val updated = (prev ?: DayInfo()).copy(
                type = selectedKind,
                time = newTime,
                original = original,
                userEdited = true,
                leaveHours = outLeaveHours,
                leaveStart = outLeaveStart,
                leaveEnd = outLeaveEnd,
                overtimeHours = outOvertime
            )
            repo.upsertDay(ds, updated)
            dialog.dismiss()
            renderAll()
            updateWidgets()
            toast("${WorkCalendarLogic.dateTitle(ds)} 일정을 ${WorkCalendarLogic.daySubText(updated)}로 저장했어요.")
        }
        body.addView(saveBtn, lpMatch().apply { topMargin = dp(20) })

        if (day != null) {
            val deleteBtn = makeText("이 날짜 일정 지우기", 14f, WcColors.SUN, true)
            deleteBtn.gravity = Gravity.CENTER
            deleteBtn.setPadding(0, dp(12), 0, dp(12))
            deleteBtn.setOnClickListener {
                repo.deleteDay(ds)
                dialog.dismiss()
                renderAll()
                updateWidgets()
                toast("${WorkCalendarLogic.dateTitle(ds)} 일정을 지웠어요.")
            }
            body.addView(deleteBtn, lpMatch().apply { topMargin = dp(6) })
        }
    }

    private fun leaveChipLabel(hours: Double): String = when {
        kotlin.math.abs(hours - 4.0) < 0.001 -> "4시간 반차"
        kotlin.math.abs(hours - 8.0) < 0.001 -> "8시간 전일"
        else -> WorkCalendarLogic.formatHoursKorean(hours)
    }

    private fun addHourChipRows(
        body: LinearLayout,
        options: List<Double>,
        selected: Double?,
        labelOf: (Double) -> String,
        onPick: (Double) -> Unit
    ) {
        val kc = WcColors.kind("연차")
        options.chunked(4).forEachIndexed { rowIdx, rowOpts ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.layoutParams = lpMatch().apply { topMargin = if (rowIdx == 0) dp(8) else dp(6) }
            for ((idx, h) in rowOpts.withIndex()) {
                val isSel = selected != null && kotlin.math.abs(selected - h) < 0.001
                val chip = makeText(labelOf(h), 12.5f, if (isSel) Color.WHITE else kc.text, true)
                chip.gravity = Gravity.CENTER
                chip.isSingleLine = false
                chip.maxLines = 2
                chip.includeFontPadding = false
                chip.background = if (isSel) bgRounded(kc.solid, 14f) else bgRounded(kc.bg, 14f)
                chip.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, TypedValue.COMPLEX_UNIT_SP)
                val lp = LinearLayout.LayoutParams(0, dp(38), 1f)
                lp.marginStart = if (idx == 0) 0 else dp(6)
                chip.layoutParams = lp
                chip.setOnClickListener { onPick(h) }
                row.addView(chip)
            }
            for (idx in rowOpts.size until 4) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                    marginStart = if (idx == 0) 0 else dp(6)
                })
            }
            body.addView(row)
        }
    }

    private fun addNullableHourChipRows(
        body: LinearLayout,
        options: List<Double?>,
        selected: Double?,
        labelOf: (Double?) -> String,
        onPick: (Double?) -> Unit
    ) {
        val kc = WcColors.kind("연차")
        options.chunked(4).forEachIndexed { rowIdx, rowOpts ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.layoutParams = lpMatch().apply { topMargin = if (rowIdx == 0) dp(8) else dp(6) }
            for ((idx, h) in rowOpts.withIndex()) {
                val isSel = if (h == null) selected == null || selected <= 0.0 else selected != null && kotlin.math.abs(selected - h) < 0.001
                val chip = makeText(labelOf(h), 12.5f, if (isSel) Color.WHITE else kc.text, true)
                chip.gravity = Gravity.CENTER
                chip.isSingleLine = false
                chip.maxLines = 2
                chip.includeFontPadding = false
                chip.background = if (isSel) bgRounded(kc.solid, 14f) else bgRounded(kc.bg, 14f)
                chip.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, TypedValue.COMPLEX_UNIT_SP)
                val lp = LinearLayout.LayoutParams(0, dp(38), 1f)
                lp.marginStart = if (idx == 0) 0 else dp(6)
                chip.layoutParams = lp
                chip.setOnClickListener { onPick(h) }
                row.addView(chip)
            }
            for (idx in rowOpts.size until 4) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                    marginStart = if (idx == 0) 0 else dp(6)
                })
            }
            body.addView(row)
        }
    }

    private fun addOvertimeChipRows(
        body: LinearLayout,
        selected: Double,
        showNone: Boolean,
        onPick: (Double) -> Unit,
        onDirect: () -> Unit
    ) {
        val kc = WcColors.kind("연장근무")
        val labels = ArrayList<Pair<Double, String>>()
        if (showNone) labels.add(0.0 to "없음")
        for (h in WorkCalendarLogic.OVERTIME_HOUR_OPTIONS) {
            labels.add(h to "${if (h == Math.floor(h)) h.toInt().toString() else h.toString()}h")
        }
        val total = labels.size + 1
        val rows = (total + 3) / 4
        for (rowIdx in 0 until rows) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.layoutParams = lpMatch().apply { topMargin = if (rowIdx == 0) dp(8) else dp(6) }
            for (col in 0 until 4) {
                val pos = rowIdx * 4 + col
                val lp = LinearLayout.LayoutParams(0, dp(36), 1f)
                lp.marginStart = if (col == 0) 0 else dp(6)
                if (pos < labels.size) {
                    val (h, label) = labels[pos]
                    val isSel = if (h == 0.0) selected <= 0.0 else kotlin.math.abs(selected - h) < 0.001
                    val chip = makeText(label, 12.5f, if (isSel) Color.WHITE else kc.text, true)
                    chip.gravity = Gravity.CENTER
                    chip.includeFontPadding = false
                    chip.background = if (isSel) bgRounded(kc.solid, 14f) else bgRounded(kc.bg, 14f)
                    chip.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, TypedValue.COMPLEX_UNIT_SP)
                    chip.layoutParams = lp
                    chip.setOnClickListener { onPick(h) }
                    row.addView(chip)
                } else if (pos == labels.size) {
                    val direct = makeText("직접 입력", 12f, kc.text, true)
                    direct.gravity = Gravity.CENTER
                    direct.includeFontPadding = false
                    direct.background = bgRounded(WcColors.WHITE, 14f, kc.solid, 1.2f)
                    direct.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, TypedValue.COMPLEX_UNIT_SP)
                    direct.layoutParams = lp
                    direct.setOnClickListener { onDirect() }
                    row.addView(direct)
                } else {
                    row.addView(View(this), lp)
                }
            }
            body.addView(row)
        }
    }

    private fun addLeaveRangeFields(
        body: LinearLayout,
        dialog: BottomSheetDialog,
        root: LinearLayout,
        ds: String,
        day: DayInfo?,
        selectedKind: String,
        startTime: String,
        endTime: String,
        leaveHours: Double?,
        leaveStart: String?,
        leaveEnd: String?,
        overtimeHours: Double?
    ) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.layoutParams = lpMatch().apply { topMargin = dp(10) }
        row.addView(
            makeOptionalTimeField("연차 시작", leaveStart, 17 * 60) { v ->
                applyLeaveRange(body, dialog, root, ds, day, selectedKind, startTime, endTime, leaveHours, v, leaveEnd, overtimeHours)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val endLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        endLp.marginStart = dp(12)
        row.addView(
            makeOptionalTimeField("연차 종료", leaveEnd, 20 * 60 + 30) { v ->
                applyLeaveRange(body, dialog, root, ds, day, selectedKind, startTime, endTime, leaveHours, leaveStart, v, overtimeHours)
            },
            endLp
        )
        body.addView(row)
        val hasRange = !leaveStart.isNullOrBlank() && !leaveEnd.isNullOrBlank()
        if (hasRange) {
            val h = WorkCalendarLogic.hoursBetween(leaveStart, leaveEnd) ?: leaveHours ?: 0.0
            val clear = makeText("연차 시간대 지우기 (${leaveStart}~${leaveEnd} · ${WorkCalendarLogic.formatHoursKorean(h)})", 12f, WcColors.NAVY, true)
            clear.gravity = Gravity.CENTER
            clear.setPadding(dp(10), dp(7), dp(10), dp(7))
            clear.background = bgRounded(WcColors.PANEL, 12f)
            clear.setOnClickListener {
                applyLeaveRange(body, dialog, root, ds, day, selectedKind, startTime, endTime, leaveHours, null, null, overtimeHours)
            }
            body.addView(clear, lpMatch().apply { topMargin = dp(8) })
        } else if (!leaveStart.isNullOrBlank() || !leaveEnd.isNullOrBlank()) {
            body.addView(
                makeText("나머지 시간도 골라 주세요. 시작·종료를 모두 고르면 사용 시간이 자동 계산돼요.", 12f, WcColors.DIM, true),
                lpMatch().apply { topMargin = dp(6) }
            )
        }
    }

    private fun makeOptionalTimeField(
        label: String,
        value: String?,
        defaultMinutes: Int,
        onChange: (String) -> Unit
    ): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(makeText(label, 14f, WcColors.DIM, true))
        val hasValue = !value.isNullOrBlank()
        val field = makeText(if (hasValue) value!! else "선택", 18f, if (hasValue) WcColors.TEXT else WcColors.DIM, true)
        field.gravity = Gravity.CENTER_VERTICAL
        field.setPadding(dp(12), dp(12), dp(12), dp(12))
        field.background = bgRounded(WcColors.PANEL, 16f, WcColors.BORDER, 1f)
        field.isClickable = true
        field.setOnClickListener {
            val cur = WorkCalendarLogic.toMin(value) ?: defaultMinutes
            TimePickerDialog(this, { _, hour, minute ->
                onChange(String.format(Locale.US, "%02d:%02d", hour, minute))
            }, cur / 60, cur % 60, true).show()
        }
        col.addView(field, lpMatch().apply { topMargin = dp(4) })
        return col
    }

    private fun applyLeaveRange(
        body: LinearLayout,
        dialog: BottomSheetDialog,
        root: LinearLayout,
        ds: String,
        day: DayInfo?,
        selectedKind: String,
        startTime: String,
        endTime: String,
        leaveHours: Double?,
        newStart: String?,
        newEnd: String?,
        overtimeHours: Double?
    ) {
        val s = newStart?.takeIf { it.isNotBlank() }
        val e = newEnd?.takeIf { it.isNotBlank() }
        if (s == null && e == null) {
            renderEditTabContent(body, dialog, root, ds, day, selectedKind, startTime, endTime, leaveHours, null, null, overtimeHours)
            return
        }
        if (s != null && e != null) {
            val h = WorkCalendarLogic.hoursBetween(s, e)
            if (h == null || h < 1.0 - 0.001 || h > WorkCalendarLogic.LEAVE_HOURS_PER_DAY + 0.001) {
                toast("연차 시간은 1시간~8시간 사이로 골라 주세요.")
                return
            }
            renderEditTabContent(body, dialog, root, ds, day, selectedKind, startTime, endTime, h, s, e, overtimeHours)
        } else {
            // 한쪽만 고른 상태 — 사용 시간 칩 선택은 유지한 채 시간대만 기록
            renderEditTabContent(body, dialog, root, ds, day, selectedKind, startTime, endTime, leaveHours, s, e, overtimeHours)
        }
    }

    private fun promptOvertimeDirectInput(
        body: LinearLayout,
        dialog: BottomSheetDialog,
        root: LinearLayout,
        ds: String,
        day: DayInfo?,
        selectedKind: String,
        startTime: String,
        endTime: String,
        leaveHours: Double?,
        leaveStart: String?,
        leaveEnd: String?,
        overtimeHours: Double?
    ) {
        val edit = EditText(this)
        edit.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        edit.hint = "예: 2 또는 2.5"
        edit.setText(overtimeHours?.let { if (it == Math.floor(it)) it.toInt().toString() else it.toString() } ?: "")
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        edit.setTextColor(WcColors.TEXT)
        edit.setHintTextColor(WcColors.DIM)
        edit.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        edit.setPadding(dp(14), dp(12), dp(14), dp(12))
        edit.background = bgRounded(WcColors.PANEL, 14f, WcColors.BORDER, 1f)
        val wrap = FrameLayout(this)
        wrap.setPadding(dp(20), dp(8), dp(20), 0)
        wrap.addView(edit, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        AlertDialog.Builder(this)
            .setTitle("연장근무 시간 직접 입력 (시간)")
            .setView(wrap)
            .setPositiveButton("확인") { _, _ ->
                val v = edit.text.toString().trim().replace(",", ".").toDoubleOrNull()
                if (v == null || v <= 0.0 || v > WorkCalendarLogic.MAX_OVERTIME_HOURS) {
                    toast("연장근무 시간은 0.5~12시간 사이로 입력해 주세요.")
                } else {
                    renderEditTabContent(body, dialog, root, ds, day, selectedKind, startTime, endTime, leaveHours, leaveStart, leaveEnd, v)
                }
            }
            .setNegativeButton("취소", null)
            .showTracked()
    }

    // ── 동료 상세 ──

    private fun showCoworkerDetailDialog(ds: String, name: String) {
        val day = repo.getDay(ds) ?: return
        val coworker = day.coworkers.firstOrNull { it.name == name }
            ?: day.coworkers.firstOrNull { stripParens(it.name) == stripParens(name) }
            ?: return
        val personTasks = coworker.tasks.sortedBy { t ->
            WorkCalendarLogic.toMin(WorkCalendarLogic.rangeParts(t.time).getOrNull(0)) ?: 9999
        }
        val myRange = if (WorkCalendarLogic.isWork(day.type)) WorkCalendarLogic.rangeStartEnd(day.time) else null
        val cowRange = WorkCalendarLogic.rangeStartEnd(coworker.time)
        val shiftOverlap = if (myRange != null && cowRange != null) WorkCalendarLogic.intersect(myRange, cowRange) else null
        val isToday = ds == today.toString()
        val nowHM = WorkCalendarLogic.nowHM()
        val statusLabel: String? = if (isToday && cowRange != null) {
            when {
                nowHM < cowRange.start -> "근무 전"
                nowHM < cowRange.end -> "지금 근무 중"
                else -> "근무 끝"
            }
        } else null

        // 내 업무와 겹치는 같은 이름 업무 (title별로 합치기)
        val shared = ArrayList<Pair<String, TimeRange>>()
        for (pt in personTasks) {
            if (WorkCalendarLogic.isMeeting(pt.name)) continue
            val pr = WorkCalendarLogic.rangeStartEnd(pt.time) ?: continue
            for (mt in day.tasks) {
                if (WorkCalendarLogic.isMeeting(mt.name)) continue
                if (pt.name.trim().uppercase(Locale.KOREA) != mt.name.trim().uppercase(Locale.KOREA)) continue
                val mr = WorkCalendarLogic.rangeStartEnd(mt.time) ?: continue
                val inter = WorkCalendarLogic.intersect(pr, mr) ?: continue
                shared.add(pt.name to inter)
            }
        }
        shared.sortWith(compareBy<Pair<String, TimeRange>> { it.second.start }.thenBy { it.first })
        val merged = ArrayList<Pair<String, TimeRange>>()
        for (item in shared) {
            val last = merged.lastOrNull()
            if (last != null && last.first == item.first && last.second.end >= item.second.start) {
                val newEnd = if (item.second.end > last.second.end) item.second.end else last.second.end
                merged[merged.size - 1] = last.first to TimeRange(last.second.start, newEnd)
            } else {
                merged.add(item)
            }
        }
        var totalSharedMin = 0
        for (pair in merged) {
            val r = pair.second
            totalSharedMin += (WorkCalendarLogic.toMin(r.end) ?: 0) - (WorkCalendarLogic.toMin(r.start) ?: 0)
        }

        val (dialog, root) = newSheet(false)
        root.addView(makeText(WorkCalendarLogic.dateTitle(ds), 13f, WcColors.DIM, true))

        val topRow = LinearLayout(this)
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.gravity = Gravity.TOP
        topRow.layoutParams = lpMatch().apply { topMargin = dp(4) }
        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        topRow.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val nameRow = LinearLayout(this)
        nameRow.orientation = LinearLayout.HORIZONTAL
        nameRow.gravity = Gravity.CENTER_VERTICAL
        nameRow.addView(makeText(coworker.name, 22f, WcColors.TEXT, true))
        val groupLabel = WorkCalendarLogic.groupLabel(coworker.group)
        if (groupLabel.isNotBlank()) {
            val gb = makeText(groupLabel, 12f, Color.WHITE, true)
            gb.setPadding(dp(7), dp(2), dp(7), dp(2))
            gb.background = bgRounded(WcColors.groupColor(coworker.group), 999f)
            gb.isSingleLine = true
            val lp = lpWrap()
            lp.marginStart = dp(6)
            nameRow.addView(gb, lp)
        }
        if (coworker.shift.isNotBlank()) {
            val sb = makeText(coworker.shift, 12f, WcColors.DIM, true)
            sb.setPadding(dp(7), dp(2), dp(7), dp(2))
            sb.background = bgRounded(WcColors.PANEL, 999f)
            sb.isSingleLine = true
            val lp = lpWrap()
            lp.marginStart = dp(6)
            nameRow.addView(sb, lp)
        }
        if (statusLabel != null) {
            val st = makeText(statusLabel, 12f, Color.WHITE, true)
            st.setPadding(dp(7), dp(2), dp(7), dp(2))
            st.background = bgRounded(WcColors.NAVY, 999f)
            st.isSingleLine = true
            val lp = lpWrap()
            lp.marginStart = dp(6)
            nameRow.addView(st, lp)
        }
        left.addView(nameRow)

        if (coworker.time.isNotBlank()) {
            val dur = WorkCalendarLogic.durationText(coworker.time)
            val timeText = if (dur.isNotEmpty()) "${coworker.time}  $dur" else coworker.time
            left.addView(makeText(timeText, 18f, WcColors.TEXT, true), lpMatch().apply { topMargin = dp(4) })
        } else {
            left.addView(
                makeText("이 날 근무 시간 정보가 없어요.", 14f, WcColors.DIM, true),
                lpMatch().apply { topMargin = dp(4) }
            )
        }

        val close = makeText("✕", 18f, WcColors.TEXT, true)
        close.gravity = Gravity.CENTER
        close.background = bgRounded(WcColors.PANEL, 999f)
        close.setOnClickListener { dialog.dismiss() }
        topRow.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        root.addView(topRow)

        // 나와 겹치는 시간
        val overlapBox = LinearLayout(this)
        overlapBox.orientation = LinearLayout.VERTICAL
        overlapBox.setPadding(dp(14), dp(12), dp(14), dp(12))
        overlapBox.background = bgRounded(WcColors.TPR.bg, 16f)
        overlapBox.layoutParams = lpMatch().apply { topMargin = dp(16) }
        overlapBox.addView(makeText("나와 겹치는 시간", 15f, WcColors.NAVY, true))

        if (shiftOverlap != null) {
            val mins = (WorkCalendarLogic.toMin(shiftOverlap.end) ?: 0) - (WorkCalendarLogic.toMin(shiftOverlap.start) ?: 0)
            overlapBox.addView(
                makeText(
                    "${shiftOverlap.start}~${shiftOverlap.end} (${WorkCalendarLogic.minutesText(mins)})",
                    15f, WcColors.NAVY, true
                ),
                lpMatch().apply { topMargin = dp(2) }
            )
        } else {
            val msg = if (myRange != null && cowRange != null) "이 날은 근무 시간이 겹치지 않아요." else "이 날은 내 근무가 없어요."
            overlapBox.addView(makeText(msg, 13.5f, WcColors.NAVY, true), lpMatch().apply { topMargin = dp(2) })
        }

        if (merged.isNotEmpty()) {
            overlapBox.addView(
                makeText("같이 하는 업무 · 총 ${WorkCalendarLogic.minutesText(totalSharedMin)}", 13.5f, WcColors.NAVY, true),
                lpMatch().apply { topMargin = dp(6) }
            )
            for (pair in merged) {
                val title = pair.first
                val range = pair.second
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.layoutParams = lpMatch().apply { topMargin = dp(3) }
                val dot = View(this)
                dot.background = bgRounded(WcColors.taskColor(title), 999f)
                row.addView(dot, LinearLayout.LayoutParams(dp(9), dp(9)))
                val mins = (WorkCalendarLogic.toMin(range.end) ?: 0) - (WorkCalendarLogic.toMin(range.start) ?: 0)
                val t = makeText(
                    "같이 $title  ${range.start}~${range.end} (${WorkCalendarLogic.minutesText(mins)})",
                    13.5f, WcColors.NAVY, true
                )
                val lp = lpWrap()
                lp.marginStart = dp(6)
                row.addView(t, lp)
                overlapBox.addView(row)
            }
        } else if (personTasks.isNotEmpty() && day.tasks.isNotEmpty()) {
            overlapBox.addView(
                makeText("같이 하는 업무는 없어요.", 13.5f, WcColors.NAVY, true),
                lpMatch().apply { topMargin = dp(6) }
            )
        }
        root.addView(overlapBox)

        // 시간대별 업무
        val taskHeading = LinearLayout(this)
        taskHeading.orientation = LinearLayout.HORIZONTAL
        taskHeading.gravity = Gravity.CENTER_VERTICAL
        taskHeading.layoutParams = lpMatch().apply { topMargin = dp(16) }
        taskHeading.addView(makeText("시간대별 업무", 15f, WcColors.TEXT, true))
        if (personTasks.isNotEmpty()) {
            val cnt = makeText("${personTasks.size}개", 13f, WcColors.DIM, true)
            val lp = lpWrap()
            lp.marginStart = dp(6)
            taskHeading.addView(cnt, lp)
        }
        root.addView(taskHeading)

        if (personTasks.isEmpty()) {
            val empty = makeText(
                "이 날은 이 직원의 시간대별 업무 정보가 없어요. 데일리태스크 엑셀을 첨부하면 볼 수 있어요.",
                14f, WcColors.DIM, true
            )
            empty.setPadding(dp(16), dp(14), dp(16), dp(14))
            empty.background = bgRounded(WcColors.PANEL, 16f)
            root.addView(empty, lpMatch().apply { topMargin = dp(8) })
        } else {
            for (pt in personTasks) {
                val pr = WorkCalendarLogic.rangeStartEnd(pt.time)
                val isNow = isToday && pr != null && pr.start <= nowHM && nowHM < pr.end
                val accent = WcColors.taskColor(pt.name)

                val overlapsMyTasks = ArrayList<TimeRange>()
                if (!WorkCalendarLogic.isMeeting(pt.name) && pr != null) {
                    for (mt in day.tasks) {
                        if (WorkCalendarLogic.isMeeting(mt.name)) continue
                        if (pt.name.trim().uppercase(Locale.KOREA) != mt.name.trim().uppercase(Locale.KOREA)) continue
                        val mr = WorkCalendarLogic.rangeStartEnd(mt.time) ?: continue
                        val inter = WorkCalendarLogic.intersect(pr, mr) ?: continue
                        overlapsMyTasks.add(inter)
                    }
                }

                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.TOP
                row.layoutParams = lpMatch().apply { topMargin = dp(6) }
                val dot = View(this)
                dot.background = bgRounded(accent, 999f)
                val dlp = LinearLayout.LayoutParams(dp(10), dp(10))
                dlp.topMargin = dp(16)
                row.addView(dot, dlp)

                val card = LinearLayout(this)
                card.orientation = LinearLayout.VERTICAL
                card.setPadding(dp(12), dp(10), dp(12), dp(10))
                card.background = bgRounded(if (isNow) WcColors.TPR.bg else WcColors.PANEL, 16f)
                val clp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                clp.marginStart = dp(8)
                row.addView(card, clp)

                val top = LinearLayout(this)
                top.orientation = LinearLayout.HORIZONTAL
                top.gravity = Gravity.CENTER_VERTICAL
                top.addView(makeText(pt.time, 12.5f, WcColors.TEXT, true))
                val titleTv = makeText(pt.name, 15f, WcColors.TEXT, true)
                val lp = lpWrap()
                lp.marginStart = dp(6)
                top.addView(titleTv, lp)
                val cat = WcColors.taskCategory(pt.name)
                if (cat != null) {
                    val catTv = makeText(cat, 10.5f, WcColors.DIM, true)
                    catTv.setPadding(dp(6), dp(2), dp(6), dp(2))
                    catTv.background = bgRounded(WcColors.WHITE, 999f)
                    val cl = lpWrap()
                    cl.marginStart = dp(6)
                    top.addView(catTv, cl)
                }
                if (isNow) {
                    top.addView(makePill("지금", Color.WHITE, WcColors.TPR.solid, dp(6)))
                }
                if (overlapsMyTasks.isNotEmpty()) {
                    top.addView(makePill("나와 같이", Color.WHITE, accent, dp(6)))
                }
                card.addView(top, lpMatch())

                if (overlapsMyTasks.isNotEmpty()) {
                    val ranges = overlapsMyTasks.joinToString(", ") { "${it.start}~${it.end}" }
                    card.addView(
                        makeText("같이 ${pt.name} · $ranges", 12.5f, accent, true),
                        lpMatch().apply { topMargin = dp(4) }
                    )
                }
                root.addView(row)
            }
        }

        val closeBtn = makeText("닫기", 16f, Color.WHITE, true)
        closeBtn.gravity = Gravity.CENTER
        closeBtn.setPadding(0, dp(13), 0, dp(13))
        closeBtn.background = bgRounded(WcColors.NAVY, 16f)
        closeBtn.setOnClickListener { dialog.dismiss() }
        root.addView(closeBtn, lpMatch().apply { topMargin = dp(18) })

        dialog.show()
    }

    private fun stripParens(value: String): String =
        value.replace(Regex("\\(.*?\\)"), "").trim()

    // ── 날짜 목록 모달 (배지 클릭) ──

    private fun showDateListModal(kind: String) {
        val (dialog, root) = createSheet()
        renderDateListModalContent(dialog, root, kind)
        dialog.show()
    }

    private fun renderDateListModalContent(dialog: BottomSheetDialog, root: LinearLayout, kind: String) {
        root.removeAllViews()
        val prefix = WorkCalendarLogic.monthPrefix(viewYear, viewMonth)
        val dates = repo.allDates().filter { ds ->
            if (!ds.startsWith(prefix)) return@filter false
            val d = repo.getDay(ds) ?: return@filter false
            when (kind) {
                "연차" -> WorkCalendarLogic.hasLeave(d)
                "연장근무" -> WorkCalendarLogic.hasOvertime(d) || WorkCalendarLogic.isOvertime(d.type)
                else -> d.type == kind
            }
        }
        val monthDays = dates.mapNotNull { repo.getDay(it) }
        val overtimeCount = monthDays.count { WorkCalendarLogic.hasOvertime(it) || WorkCalendarLogic.isOvertime(it.type) }
        val overtimeTotal = WorkCalendarLogic.totalOvertimeHours(monthDays)
        val kc = WcColors.kind(kind)
        val kindLabel = WorkStyle.displayLabel(kind)

        val headRow = LinearLayout(this)
        headRow.orientation = LinearLayout.HORIZONTAL
        headRow.gravity = Gravity.CENTER_VERTICAL
        headRow.addView(makeText("${viewYear}년 ${viewMonth}월", 20f, WcColors.TEXT, true))
        val pillText = when (kind) {
            "연차" -> "${kindLabel} ${WorkCalendarLogic.formatLeaveBalance(WorkCalendarLogic.usedLeaveDays(monthDays))}"
            "연장근무" -> "${kindLabel} ${overtimeCount}일"
            else -> "${kindLabel} ${dates.size}일"
        }
        val pill = makeText(pillText, 13f, kc.text, true)
        pill.setPadding(dp(10), dp(3), dp(10), dp(3))
        pill.background = bgRounded(kc.bg, 999f)
        pill.isSingleLine = true
        val plp = lpWrap()
        plp.marginStart = dp(8)
        headRow.addView(pill, plp)
        val spacer = View(this)
        headRow.addView(spacer, LinearLayout.LayoutParams(0, dp(1), 1f))
        val close = makeText("✕", 18f, WcColors.TEXT, true)
        close.gravity = Gravity.CENTER
        close.background = bgRounded(WcColors.PANEL, 999f)
        close.setOnClickListener { dialog.dismiss() }
        headRow.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        root.addView(headRow, lpMatch())

        val subText = when (kind) {
            "연차" -> "${kindLabel} 사용한 날 (시간단위 연차·부분 연차 포함)"
            "병가" -> "${kindLabel} 사용한 날"
            "연장근무" -> "${kindLabel} 기록한 날"
            "OFF" -> "쉰 날"
            else -> "${kindLabel}한 날"
        }
        root.addView(
            makeText("$subText" + "이에요. 날짜를 누르면 그날 상세가 떠요.", 14f, WcColors.DIM, true),
            lpMatch().apply { topMargin = dp(6) }
        )
        if (kind == "연장근무") {
            val totalText = if (overtimeTotal <= 0.0) "이번 달 총 연장근무 0h"
            else "이번 달 총 연장근무 ${WorkCalendarLogic.formatHoursKorean(overtimeTotal)} · ${overtimeCount}일"
            val sumTv = makeText(totalText, 13.5f, kc.text, true)
            sumTv.setPadding(dp(12), dp(8), dp(12), dp(8))
            sumTv.background = bgRounded(kc.bg, 12f)
            root.addView(sumTv, lpMatch().apply { topMargin = dp(8) })
        }

        // ── v1.2.3 🏷 표시 이름 변경 (내부 타입 키는 그대로 두고 화면에 보이는 이름만 바꿉니다) ──
        val labelBox = LinearLayout(this)
        labelBox.orientation = LinearLayout.VERTICAL
        labelBox.setPadding(dp(14), dp(12), dp(14), dp(12))
        labelBox.background = bgRounded(WcColors.PANEL, 18f)
        labelBox.addView(makeText("🏷 표시 이름", 14f, WcColors.TEXT, true))
        labelBox.addView(
            makeText(
                "달력·배지·위젯에 보이는 이름이에요. 바꿔도 저장된 일정은 그대로예요. (최대 ${UserPrefs.MAX_LABEL_LENGTH}자)",
                11.5f, WcColors.DIM, true
            ),
            lpMatch().apply { topMargin = dp(4) }
        )

        val hasCustomLabel = prefs().customKindLabel(kind) != null
        val labelRow = LinearLayout(this)
        labelRow.orientation = LinearLayout.HORIZONTAL
        labelRow.gravity = Gravity.CENTER_VERTICAL
        val labelEdit = EditText(this)
        labelEdit.setText(if (hasCustomLabel) kindLabel else kind)
        labelEdit.hint = kind
        labelEdit.isSingleLine = true
        labelEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        labelEdit.setTextColor(WcColors.TEXT)
        labelEdit.setHintTextColor(WcColors.DIM)
        labelEdit.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        labelEdit.filters = arrayOf(InputFilter.LengthFilter(UserPrefs.MAX_LABEL_LENGTH))
        labelEdit.background = bgRounded(WcColors.WHITE, 14f, WcColors.BORDER, 1f)
        labelEdit.setPadding(dp(12), dp(9), dp(12), dp(9))
        labelRow.addView(labelEdit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val saveLabelBtn = makeText("저장", 13f, Color.WHITE, true)
        saveLabelBtn.gravity = Gravity.CENTER
        saveLabelBtn.setPadding(dp(14), dp(9), dp(14), dp(9))
        saveLabelBtn.background = bgRounded(WcColors.NAVY, 14f)
        saveLabelBtn.setOnClickListener {
            val raw = labelEdit.text.toString().trim()
            val newLabel = if (raw.isEmpty() || raw == kind) null else raw
            WorkStyle.setLabel(prefs(), kind, newLabel)
            renderAll()
            updateWidgets()
            renderDateListModalContent(dialog, root, kind)
            if (newLabel == null) {
                toast("${kind} 표시 이름을 기본값으로 되돌렸어요.")
            } else {
                toast("${kind} 표시 이름을 ${euroRo(WorkStyle.displayLabel(kind))} 바꿨어요.")
            }
        }
        val resetLabelBtn = makeText("기본", 13f, if (hasCustomLabel) WcColors.NAVY else WcColors.DIM, true)
        resetLabelBtn.gravity = Gravity.CENTER
        resetLabelBtn.setPadding(dp(12), dp(9), dp(12), dp(9))
        resetLabelBtn.background = bgRounded(
            WcColors.WHITE, 14f,
            if (hasCustomLabel) WcColors.NAVY else WcColors.BORDER,
            if (hasCustomLabel) 1.5f else 1f
        )
        resetLabelBtn.setOnClickListener {
            if (prefs().customKindLabel(kind) != null) {
                WorkStyle.setLabel(prefs(), kind, null)
                renderAll()
                updateWidgets()
                renderDateListModalContent(dialog, root, kind)
                toast("${kind} 표시 이름을 기본값으로 되돌렸어요.")
            }
        }
        val saveLp = lpWrap()
        saveLp.marginStart = dp(8)
        labelRow.addView(saveLabelBtn, saveLp)
        val resetLp = lpWrap()
        resetLp.marginStart = dp(6)
        labelRow.addView(resetLabelBtn, resetLp)
        labelBox.addView(labelRow, lpMatch().apply { topMargin = dp(8) })
        root.addView(labelBox, lpMatch().apply { topMargin = dp(10) })

        // ── v1.2.3 🎨 색상 변경 (24종 파스텔 프리셋) ──
        val colorBox = LinearLayout(this)
        colorBox.orientation = LinearLayout.VERTICAL
        colorBox.setPadding(dp(14), dp(12), dp(14), dp(12))
        colorBox.background = bgRounded(WcColors.PANEL, 18f)

        val customColorId = prefs().customKindPreset(kind)
        val activePresetId = customColorId ?: WcColors.DEFAULT_PRESET_ID[kind]
        val activePreset = WcColors.preset(activePresetId)

        val colorHead = LinearLayout(this)
        colorHead.orientation = LinearLayout.HORIZONTAL
        colorHead.gravity = Gravity.CENTER_VERTICAL
        val colorTitleCol = LinearLayout(this)
        colorTitleCol.orientation = LinearLayout.VERTICAL
        colorTitleCol.addView(makeText("🎨 색상 변경", 14f, WcColors.TEXT, true))
        colorTitleCol.addView(
            makeText("지금 색: ${activePreset?.label ?: "기본색"} · 탭하면 바로 바뀌어요", 11.5f, WcColors.DIM, true),
            lpMatch().apply { topMargin = dp(3) }
        )
        colorHead.addView(colorTitleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val resetColorBtn = makeText("기본색", 12f, if (customColorId != null) WcColors.NAVY else WcColors.DIM, true)
        resetColorBtn.gravity = Gravity.CENTER
        resetColorBtn.setPadding(dp(12), dp(6), dp(12), dp(6))
        resetColorBtn.background = bgRounded(
            WcColors.WHITE, 999f,
            if (customColorId != null) WcColors.NAVY else WcColors.BORDER,
            if (customColorId != null) 1.5f else 1f
        )
        resetColorBtn.setOnClickListener {
            if (prefs().customKindPreset(kind) != null) {
                WorkStyle.selectColor(prefs(), kind, null)
                renderAll()
                updateWidgets()
                renderDateListModalContent(dialog, root, kind)
                toast("${kind} 색을 기본색으로 되돌렸어요.")
            }
        }
        colorHead.addView(resetColorBtn, lpWrap())
        colorBox.addView(colorHead, lpMatch())

        addColorPresetRows(
            colorBox,
            "파스텔 (${WcColors.COLOR_PRESETS.count { !it.vivid }})",
            WcColors.COLOR_PRESETS.filter { !it.vivid },
            activePresetId, kind, dialog, root
        )
        addColorPresetRows(
            colorBox,
            "비비드 · 진한 색 (${WcColors.COLOR_PRESETS.count { it.vivid }})",
            WcColors.COLOR_PRESETS.filter { it.vivid },
            activePresetId, kind, dialog, root
        )
        root.addView(colorBox, lpMatch().apply { topMargin = dp(10) })

        if (dates.isEmpty()) {
            val empty = makeText("${viewMonth}월에는 ${kindLabel} 기록이 없어요.", 14f, WcColors.DIM, true)
            empty.gravity = Gravity.CENTER
            empty.setPadding(0, dp(40), 0, dp(40))
            root.addView(empty, lpMatch().apply { topMargin = dp(8) })
        } else {
            val todayStr = today.toString()
            for ((idx, ds) in dates.withIndex()) {
                val d = repo.getDay(ds)
                val holiday = repo.getHoliday(ds)
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(0, dp(12), 0, dp(12))
                row.isClickable = true
                row.setOnClickListener {
                    dialog.dismiss()
                    showDayDetail(ds)
                }

                val ssb = SpannableStringBuilder(WorkCalendarLogic.dateTitle(ds))
                if (!holiday.isNullOrBlank()) {
                    val hStart = ssb.length
                    ssb.append(" $holiday")
                    ssb.setSpan(ForegroundColorSpan(WcColors.SUN), hStart, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    ssb.setSpan(StyleSpan(Typeface.BOLD), hStart, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                if (ds == todayStr) {
                    val tStart = ssb.length
                    ssb.append("  오늘")
                    ssb.setSpan(ForegroundColorSpan(WcColors.NAVY), tStart, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                row.addView(
                    makeText(ssb, 15f, WcColors.TEXT, true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )

                val timeText = when {
                    kind == "연차" -> WorkCalendarLogic.leaveUsageText(d)
                    kind == "연장근무" -> {
                        val ot = WorkCalendarLogic.overtimeHoursOf(d)
                        if (ot > 0.0) "추가 ${WorkCalendarLogic.formatHoursKorean(ot)}"
                        else {
                            val w = if (d != null && WorkCalendarLogic.isWork(d.type)) d.time else "하루종일"
                            w
                        }
                    }
                    d != null && WorkCalendarLogic.isWork(d.type) -> d.time
                    else -> "하루종일"
                }
                val timePill = makeText(timeText, 12.5f, kc.text, true)
                timePill.setPadding(dp(10), dp(4), dp(10), dp(4))
                timePill.background = bgRounded(kc.bg, 999f)
                timePill.isSingleLine = true
                row.addView(timePill, lpWrap())
                val chev = makeText("›", 15f, WcColors.DIM, true)
                val clp = lpWrap()
                clp.marginStart = dp(6)
                row.addView(chev, clp)

                root.addView(row, lpMatch())
                if (idx < dates.size - 1) {
                    val divider = View(this)
                    divider.setBackgroundColor(WcColors.BORDER)
                    root.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
                }
            }
        }
    }

    // ── v1.2.6 색상 팔레트 (파스텔 24 + 비비드·진한 색 16) ──

    private fun addColorPresetRows(
        colorBox: LinearLayout,
        title: String,
        presets: List<WcColors.KindPreset>,
        activePresetId: String?,
        kind: String,
        dialog: BottomSheetDialog,
        root: LinearLayout
    ) {
        colorBox.addView(
            makeText(title, 12.5f, WcColors.DIM, true),
            lpMatch().apply { topMargin = dp(12) }
        )
        val cols = 6
        presets.chunked(cols).forEachIndexed { _, chunk ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            val rowLp = lpMatch()
            rowLp.topMargin = dp(8)
            for ((cIdx, preset) in chunk.withIndex()) {
                val selected = preset.id == activePresetId
                val swatch = TextView(this)
                swatch.text = if (selected) "✓" else ""
                swatch.gravity = Gravity.CENTER
                swatch.includeFontPadding = false
                swatch.setTextColor(preset.colors.text)
                swatch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                swatch.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                swatch.background = bgRounded(
                    preset.colors.bg, 12f,
                    if (selected) preset.colors.solid else WcColors.BORDER,
                    if (selected) 2.5f else 1f
                )
                swatch.contentDescription = preset.label + if (selected) " 선택됨" else ""
                swatch.setOnClickListener {
                    if (!selected) {
                        WorkStyle.selectColor(prefs(), kind, preset.id)
                        renderAll()
                        updateWidgets()
                        renderDateListModalContent(dialog, root, kind)
                        toast("${kind} 색을 ${euroRo(preset.label)} 바꿨어요.")
                    }
                }
                val cellLp = LinearLayout.LayoutParams(0, dp(38), 1f)
                if (cIdx > 0) cellLp.marginStart = dp(6)
                row.addView(swatch, cellLp)
            }
            for (cIdx in chunk.size until cols) {
                val sp = View(this)
                val cellLp = LinearLayout.LayoutParams(0, dp(38), 1f)
                if (cIdx > 0) cellLp.marginStart = dp(6)
                row.addView(sp, cellLp)
            }
            colorBox.addView(row, rowLp)
        }
    }

    // ── 연차(월차)·병가 모달 ──

    private fun showLeaveModal() {
        val (dialog, root) = createSheet()
        renderLeaveModalContent(dialog, root)
        dialog.show()
    }

    private fun renderLeaveModalContent(dialog: BottomSheetDialog, root: LinearLayout) {
        root.removeAllViews()
        val leave = repo.getLeave()
        val accruals = WorkCalendarLogic.accruals(leave.firstWorkDate)
        val annualGrants = WorkCalendarLogic.annualGrants(leave.firstWorkDate)
        val todayStr = today.toString()
        val autoAccrued = WorkCalendarLogic.earnedLeave(leave.firstWorkDate, today)
        val usedList = ArrayList<Pair<String, DayInfo>>()
        val allDayInfos = ArrayList<DayInfo>()
        for (ds in repo.allDates()) {
            val d = repo.getDay(ds) ?: continue
            allDayInfos.add(d)
            // v1.2.6: 시간단위 연차와 근무일의 부분 연차도 사용 내역에 포함합니다.
            if (d.type == "연차" || d.type == "병가" || (WorkCalendarLogic.hasLeave(d) && d.type != "병가")) {
                usedList.add(ds to d)
            }
        }
        val usedAnnualDays = WorkCalendarLogic.usedLeaveDays(allDayInfos)
        val earnedAnnual = (leave.manualAccrued ?: autoAccrued).toDouble()
        val remainAnnualDays = earnedAnnual - usedAnnualDays
        val usedSickCount = allDayInfos.count { it.type == "병가" }
        val remainSickDays = leave.sickAllowance - usedSickCount

        val headRow = LinearLayout(this)
        headRow.orientation = LinearLayout.HORIZONTAL
        headRow.gravity = Gravity.CENTER_VERTICAL
        headRow.addView(
            makeText("연차(월차)·병가", 20f, WcColors.TEXT, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val close = makeText("✕", 18f, WcColors.TEXT, true)
        close.gravity = Gravity.CENTER
        close.background = bgRounded(WcColors.PANEL, 999f)
        close.setOnClickListener { dialog.dismiss() }
        headRow.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        root.addView(headRow, lpMatch())

        val intro = StringBuilder()
        intro.append("입사 첫 1년은 한 달 개근할 때마다 월차 1일씩 자동으로 발생해요(최대 11일).")
        if (accruals.size >= 2) {
            intro.append(" ${WorkCalendarLogic.fullDate(accruals[0])}에 1일, ${WorkCalendarLogic.fullDate(accruals[1])}에 또 1일(총 2일) 식이에요.")
        }
        intro.append(" 1년 이상이 되면 회사 규정대로 1년차 연 20일부터 시작해 매 2년마다 1일씩 늘어나요(최대 25일 · 3년차 21일 · 5년차 22일 · 7년차 23일 · 9년차 24일 · 11년차 25일).")
        intro.append(" 병가는 1년에 ${leave.sickAllowance}일 주어져요. 날짜를 눌러 구분을 연차·병가로 바꾸면 사용 내역에 바로 반영돼요.")
        val introTv = makeText(intro.toString(), 14f, WcColors.DIM, false)
        introTv.setLineSpacing(0f, 1.3f)
        root.addView(introTv, lpMatch().apply { topMargin = dp(10) })

        // v1.2.6: 시간단위 잔여·사용 요약 (1일 = 8시간)
        val summary = makeText(
            "연차 잔여 ${WorkCalendarLogic.formatLeaveBalance(remainAnnualDays)} · 사용 ${WorkCalendarLogic.formatLeaveBalance(usedAnnualDays)} (발생 ${WorkCalendarLogic.formatLeaveBalance(earnedAnnual)})\n" +
                "병가 잔여 ${remainSickDays}일 (사용 ${usedSickCount}일)",
            14f, WcColors.TEXT, true
        )
        summary.setPadding(dp(14), dp(12), dp(14), dp(12))
        summary.background = bgRounded(WcColors.LEAVE.bg, 16f)
        summary.setLineSpacing(0f, 1.25f)
        root.addView(summary, lpMatch().apply { topMargin = dp(10) })

        val boxText = StringBuilder()
        val fw = WorkCalendarLogic.parseDate(leave.firstWorkDate)
        boxText.append("첫 근무일 ${if (fw != null) WorkCalendarLogic.fullDate(fw) else leave.firstWorkDate} 기준, 한 달 개근할 때마다 월차 1일씩 자동으로 발생해요(최대 11일).")
        if (leave.manualAccrued != null) {
            boxText.append(" 발생일수는 수동 조정값으로 계산 중이에요.")
        } else {
            val nextTwo = accruals.filter { it.toString() > todayStr }.take(2)
            if (nextTwo.isNotEmpty()) {
                val parts = ArrayList<String>()
                for ((i, date) in nextTwo.withIndex()) {
                    val prefix = if (i == 0) "다음 발생" else "그다음"
                    val total = accruals.indexOf(date) + 1
                    parts.add("$prefix ${WorkCalendarLogic.fullDate(date)} +1일(총 ${total}일)")
                }
                boxText.append(" " + parts.joinToString(" · ") + ". 달을 넘겨 보면 그 달 말 기준 발생·사용·잔여로 바뀌어요.")
            } else {
                boxText.append(" 첫 1년 월차 11일이 모두 발생했어요.")
            }
        }
        if (annualGrants.isNotEmpty()) {
            val g = annualGrants.first()
            boxText.append(" 1년차 이후 예상 부여일: ${WorkCalendarLogic.fullDate(g.date)} · ${g.days}일(1년차) → 매 2년마다 +1일, 최대 25일.")
        }
        val box = makeText(boxText.toString(), 14f, WcColors.DIM, true)
        box.setPadding(dp(14), dp(11), dp(14), dp(11))
        box.background = bgRounded(WcColors.PANEL, 16f)
        box.setLineSpacing(0f, 1.3f)
        root.addView(box, lpMatch().apply { topMargin = dp(10) })

        root.addView(makeText("발생 기준일", 16f, WcColors.TEXT, true), lpMatch().apply { topMargin = dp(16) })
        for ((idx, date) in accruals.withIndex()) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, dp(4), 0, dp(4))
            val occurred = date.toString() <= todayStr
            row.addView(
                makeText("${idx + 1}일째 · ${WorkCalendarLogic.fullDate(date)}", 14f, WcColors.TEXT, true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            val state = makeText(if (occurred) "발생" else "예정", 12f, if (occurred) WcColors.LEAVE.text else WcColors.DIM, true)
            state.setPadding(dp(8), dp(2), dp(8), dp(2))
            state.background = bgRounded(if (occurred) WcColors.LEAVE.bg else WcColors.PANEL, 999f)
            row.addView(state, lpWrap())
            root.addView(row, lpMatch())
        }

        // v1.2.2: 1년차 이후 예상 부여일 (공식 연차 규정)
        if (annualGrants.isNotEmpty()) {
            root.addView(
                makeText("1년차 이후 예상 부여일 (매 2년마다 +1일 · 최대 25일)", 16f, WcColors.TEXT, true),
                lpMatch().apply { topMargin = dp(16) }
            )
            for (g in annualGrants) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(0, dp(4), 0, dp(4))
                val occurred = g.date.toString() <= todayStr
                row.addView(
                    makeText("${g.completedYears}년차 · ${WorkCalendarLogic.fullDate(g.date)}", 14f, WcColors.TEXT, true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                val state = makeText(
                    if (occurred) "발생 · ${g.days}일" else "예정 · ${g.days}일",
                    12f, if (occurred) WcColors.LEAVE.text else WcColors.DIM, true
                )
                state.setPadding(dp(8), dp(2), dp(8), dp(2))
                state.background = bgRounded(if (occurred) WcColors.LEAVE.bg else WcColors.PANEL, 999f)
                row.addView(state, lpWrap())
                root.addView(row, lpMatch())
            }
        }
        root.addView(
            makeText("오늘 기준 자동 계산 발생일수 ${autoAccrued}일", 14f, WcColors.DIM, true),
            lpMatch().apply { topMargin = dp(8) }
        )

        root.addView(makeText("사용 내역", 16f, WcColors.TEXT, true), lpMatch().apply { topMargin = dp(20) })
        if (usedList.isEmpty()) {
            val empty = makeText("아직 연차·병가 사용 내역이 없어요.", 14f, WcColors.DIM, false)
            empty.gravity = Gravity.CENTER
            empty.setPadding(dp(16), dp(14), dp(16), dp(14))
            empty.background = bgRounded(WcColors.PANEL, 16f)
            root.addView(empty, lpMatch().apply { topMargin = dp(8) })
        } else {
            for ((ds, d) in usedList) {
                val item = LinearLayout(this)
                item.orientation = LinearLayout.VERTICAL
                item.layoutParams = lpMatch().apply { topMargin = dp(8) }

                val row1 = LinearLayout(this)
                row1.orientation = LinearLayout.HORIZONTAL
                row1.gravity = Gravity.CENTER_VERTICAL
                row1.addView(
                    makeText(WorkCalendarLogic.dateTitle(ds), 14f, WcColors.TEXT, true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                val kc = WcColors.kind(d.type)
                val isPartialOnWork = d.type != "연차" && d.type != "병가" && WorkCalendarLogic.hasLeave(d)
                val pillText = when {
                    d.type == "연차" -> WorkCalendarLogic.leaveUsageText(d)
                    d.type == "병가" -> WorkCalendarLogic.shiftText(d.type, d.time, d.leaveHours, d.leaveStart, d.leaveEnd)
                    isPartialOnWork -> "연차 ${WorkCalendarLogic.leaveUsageText(d)}"
                    else -> WorkCalendarLogic.daySubText(d)
                }
                val pillKc = if (isPartialOnWork) WcColors.kind("연차") else kc
                val pill = makeText(pillText, 11.5f, pillKc.text, true)
                pill.setPadding(dp(10), dp(2), dp(10), dp(2))
                pill.background = bgRounded(pillKc.bg, 999f)
                pill.isSingleLine = true
                row1.addView(pill, lpWrap())
                item.addView(row1, lpMatch())

                if (isPartialOnWork) {
                    val row2 = LinearLayout(this)
                    row2.orientation = LinearLayout.HORIZONTAL
                    row2.gravity = Gravity.CENTER_VERTICAL
                    row2.layoutParams = lpMatch().apply { topMargin = dp(4) }
                    row2.addView(
                        makeText("근무: ${WorkCalendarLogic.shiftText(d.type, d.time)}", 12f, WcColors.DIM, true),
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    )
                    val cancel = makeText("부분 연차 취소", 12f, Color.WHITE, true)
                    cancel.gravity = Gravity.CENTER
                    cancel.setPadding(dp(12), dp(6), dp(12), dp(6))
                    cancel.background = bgRounded(WcColors.LEAVE.solid, 999f)
                    cancel.isSingleLine = true
                    cancel.setOnClickListener {
                        clearPartialLeave(ds, dialog, root)
                    }
                    row2.addView(cancel, lpWrap())
                    item.addView(row2)
                } else {
                    val orig = WorkCalendarLogic.originalText(d)
                    if (orig != null) {
                        val row2 = LinearLayout(this)
                        row2.orientation = LinearLayout.HORIZONTAL
                        row2.gravity = Gravity.CENTER_VERTICAL
                        row2.layoutParams = lpMatch().apply { topMargin = dp(4) }
                        row2.addView(
                            makeText("원래 스케줄: $orig", 12f, WcColors.DIM, true),
                            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        )
                        val cancel = makeText("${WorkStyle.displayLabel(d.type)} 취소·원래대로", 12f, Color.WHITE, true)
                        cancel.gravity = Gravity.CENTER
                        cancel.setPadding(dp(12), dp(6), dp(12), dp(6))
                        cancel.background = bgRounded(WcColors.LEAVE.solid, 999f)
                        cancel.isSingleLine = true
                        cancel.setOnClickListener {
                            revertFromLeaveModal(ds, dialog, root)
                        }
                        row2.addView(cancel, lpWrap())
                        item.addView(row2)
                    }
                }
                root.addView(item)
            }
        }

        root.addView(makeText("설정 조정", 16f, WcColors.TEXT, true), lpMatch().apply { topMargin = dp(20) })

        val dateField = makeText(leave.firstWorkDate, 16f, WcColors.TEXT, true)
        dateField.gravity = Gravity.CENTER_VERTICAL
        dateField.setPadding(dp(12), dp(12), dp(12), dp(12))
        dateField.background = bgRounded(WcColors.PANEL, 16f, WcColors.BORDER, 1f)
        dateField.isClickable = true
        val initDate = WorkCalendarLogic.parseDate(leave.firstWorkDate) ?: LocalDate.of(2026, 12, 1)
        dateField.setOnClickListener {
            DatePickerDialog(this, { _, y, m, d ->
                dateField.text = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
            }, initDate.year, initDate.monthValue - 1, initDate.dayOfMonth).show()
        }
        root.addView(makeLabeledField("첫 근무일", dateField), lpMatch().apply { topMargin = dp(12) })

        val numField = EditText(this)
        numField.setText(leave.manualAccrued?.toString() ?: "")
        numField.hint = "자동 ${autoAccrued}일"
        numField.inputType = InputType.TYPE_CLASS_NUMBER
        numField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        numField.setTextColor(WcColors.TEXT)
        numField.setHintTextColor(WcColors.DIM)
        numField.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        numField.setPadding(dp(12), dp(12), dp(12), dp(12))
        numField.background = bgRounded(WcColors.PANEL, 16f, WcColors.BORDER, 1f)
        root.addView(
            makeLabeledField("발생일수 수동 조정 (비우면 자동 계산)", numField),
            lpMatch().apply { topMargin = dp(12) }
        )

        val sickField = EditText(this)
        sickField.setText(leave.sickAllowance.toString())
        sickField.inputType = InputType.TYPE_CLASS_NUMBER
        sickField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        sickField.setTextColor(WcColors.TEXT)
        sickField.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        sickField.setPadding(dp(12), dp(12), dp(12), dp(12))
        sickField.background = bgRounded(WcColors.PANEL, 16f, WcColors.BORDER, 1f)
        root.addView(makeLabeledField("병가 연간 일수", sickField), lpMatch().apply { topMargin = dp(12) })

        val btnRow = LinearLayout(this)
        btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.layoutParams = lpMatch().apply { topMargin = dp(18) }

        val saveBtn = makeText("설정 저장", 16f, Color.WHITE, true)
        saveBtn.gravity = Gravity.CENTER
        saveBtn.setPadding(0, dp(14), 0, dp(14))
        saveBtn.background = bgRounded(WcColors.NAVY, 16f)
        saveBtn.setOnClickListener {
            val fd = dateField.text.toString().trim()
            val fwDate = WorkCalendarLogic.parseDate(fd)
            if (fwDate == null) {
                toast("첫 근무일을 입력해 주세요.")
                return@setOnClickListener
            }
            val manualText = numField.text.toString().trim()
            val manual: Int? = if (manualText.isEmpty()) {
                null
            } else {
                val v = manualText.toIntOrNull()
                if (v == null || v < 0 || v > 30) {
                    toast("발생일수 수동 조정은 0~30일 사이로 입력해 주세요.")
                    return@setOnClickListener
                }
                v
            }
            val sickVal = sickField.text.toString().trim().toIntOrNull()
            if (sickVal == null || sickVal < 0 || sickVal > 60) {
                toast("병가 연간 일수는 0~60일 사이로 입력해 주세요.")
                return@setOnClickListener
            }
            repo.updateLeave(fd, manual, sickVal)
            dialog.dismiss()
            renderAll()
            updateWidgets()
            toast("연차 설정을 저장했어요.")
        }
        btnRow.addView(saveBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val closeBtn = makeText("닫기", 16f, WcColors.TEXT, true)
        closeBtn.gravity = Gravity.CENTER
        closeBtn.setPadding(dp(20), dp(14), dp(20), dp(14))
        closeBtn.background = bgRounded(WcColors.PANEL, 16f)
        closeBtn.setOnClickListener { dialog.dismiss() }
        val closeLp = lpWrap()
        closeLp.marginStart = dp(8)
        btnRow.addView(closeBtn, closeLp)
        root.addView(btnRow)
    }

    private fun revertFromLeaveModal(ds: String, dialog: BottomSheetDialog, root: LinearLayout) {
        val day = repo.getDay(ds) ?: return
        val orig = day.original ?: return
        val restored = day.copy(
            type = orig.type, time = orig.time, userEdited = false,
            leaveHours = null, leaveStart = null, leaveEnd = null, overtimeHours = null
        )
        repo.upsertDay(ds, restored)
        renderAll()
        updateWidgets()
        toast("${WorkCalendarLogic.dateTitle(ds)} 원래 스케줄(${WorkCalendarLogic.shiftText(orig.type, orig.time)})로 되돌렸어요.")
        renderLeaveModalContent(dialog, root)
    }

    private fun clearPartialLeave(ds: String, dialog: BottomSheetDialog, root: LinearLayout) {
        val day = repo.getDay(ds) ?: return
        val updated = day.copy(leaveHours = null, leaveStart = null, leaveEnd = null, userEdited = true)
        repo.upsertDay(ds, updated)
        renderAll()
        updateWidgets()
        toast("${WorkCalendarLogic.dateTitle(ds)} 부분 연차를 지웠어요.")
        renderLeaveModalContent(dialog, root)
    }

    // ── 설정·연동 시트 (구글 캘린더 연동 + 데이터) ──

    private fun makeSectionTitle(text: String): TextView {
        val t = makeText(text, 16f, WcColors.TEXT, true)
        t.layoutParams = lpMatch().apply { topMargin = dp(20) }
        return t
    }

    private fun makeActionButton(
        text: String,
        textColor: Int,
        bgColor: Int,
        outline: Int? = null,
        onClick: () -> Unit
    ): TextView {
        val b = makeText(text, 14f, textColor, true)
        b.gravity = Gravity.CENTER
        b.setPadding(dp(14), dp(11), dp(14), dp(11))
        b.background = if (outline != null) bgRounded(bgColor, 14f, outline, 1.5f) else bgRounded(bgColor, 14f)
        b.setOnClickListener { onClick() }
        return b
    }

    private fun showSettingsSheet() {
        val (dialog, root) = createSheet()
        settingsDialogRef = dialog
        settingsRootRef = root
        dialog.setOnDismissListener {
            if (currentSheet === dialog) currentSheet = null
            if (settingsDialogRef === dialog) {
                stopCommutePreview()
                stopAlarmVolumeSyncTicker()
                alarmVolumeSeek = null
                alarmVolumeValue = null
                alarmVolumeHint = null
                alarmVolumeApplyFailed = false
                settingsDialogRef = null
                settingsRootRef = null
            }
        }
        // v1.0.0: 설정 시트가 떠 있는 동안 옆면 볼륨 버튼을 누르면 시스템 대신 알람 볼륨을 바로 조절합니다.
        dialog.setOnKeyListener { _, keyCode, event -> onSettingsSheetVolumeKey(keyCode, event) }
        renderSettingsContent(dialog, root)
        dialog.show()
    }

    private fun renderSettingsContent(dialog: BottomSheetDialog, root: LinearLayout) {
        root.removeAllViews()
        val p = prefs()

        // 헤더
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(
            makeText("설정 · 연동", 20f, WcColors.TEXT, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val close = makeText("✕", 18f, WcColors.TEXT, true)
        close.gravity = Gravity.CENTER
        close.background = bgRounded(WcColors.PANEL, 999f)
        close.setOnClickListener { dialog.dismiss() }
        head.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        root.addView(head, lpMatch())

        // ── 버전 · 업데이트 내역 (v1.2.4) ──
        root.addView(makeSectionTitle("📋 버전 · 업데이트 내역"))
        val verPanel = LinearLayout(this)
        verPanel.orientation = LinearLayout.VERTICAL
        verPanel.setPadding(dp(12), dp(10), dp(12), dp(10))
        verPanel.background = bgRounded(WcColors.PANEL, 14f)
        verPanel.addView(makeText("현재 버전  v${BuildConfig.VERSION_NAME}", 14.5f, WcColors.TEXT, true))
        verPanel.addView(
            makeText("업데이트 날짜  ${BuildConfig.BUILD_DATE}", 13.5f, WcColors.DIM, true),
            lpMatch().apply { topMargin = dp(4) }
        )
        verPanel.addView(
            makeText("개발자  ${AppChangelog.DEVELOPER}", 13.5f, WcColors.DIM, true),
            lpMatch().apply { topMargin = dp(4) }
        )
        verPanel.addView(
            makeText(AppChangelog.USAGE_NOTICE, 11.5f, WcColors.DIM, false),
            lpMatch().apply { topMargin = dp(6) }
        )
        root.addView(verPanel, lpMatch().apply { topMargin = dp(8) })
        root.addView(
            makeActionButton("🔄 앱 업데이트 확인", Color.WHITE, WcColors.NAVY) { checkForAppUpdate() },
            lpMatch().apply { topMargin = dp(8) }
        )
        root.addView(
            makeActionButton(
                if (settingsChangelogExpanded) "📋 업데이트 내역 접기" else "📋 업데이트 내역 보기",
                WcColors.NAVY, WcColors.WHITE, WcColors.NAVY
            ) {
                settingsChangelogExpanded = !settingsChangelogExpanded
                val d = settingsDialogRef
                val r = settingsRootRef
                if (d != null && r != null && d.isShowing) renderSettingsContent(d, r)
            },
            lpMatch().apply { topMargin = dp(8) }
        )
        if (settingsChangelogExpanded) {
            for (entry in AppChangelog.ENTRIES) {
                root.addView(buildChangelogCard(entry), lpMatch().apply { topMargin = dp(8) })
            }
        }
        // v1.2.7: 정보 · 업데이트 내역 안에서도 피드백 · 개선 건의를 보낼 수 있어요.
        root.addView(
            makeActionButton("💬 피드백 · 개선 건의", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) { showFeedbackSheet() },
            lpMatch().apply { topMargin = dp(8) }
        )

        // ── v1.2.7 달력 배경 ──
        addBackgroundSection(root)

        // ── v1.2.8 인앱 자동 출근 알람 ──
        addCommuteAlarmSection(root)

        // ── 구글 캘린더 연동 ──
        root.addView(makeSectionTitle("구글 캘린더 연동"))
        val granted = CalendarStore.hasPermission(this)
        if (!granted) {
            root.addView(
                makePanelText(
                    "이 폰에 로그인된 구글 캘린더의 근무 일정을 읽어오려면 캘린더 읽기 권한이 필요해요. 앱은 읽기만 하고 캘린더는 바꾸지 않아요.",
                    dp(8)
                )
            )
            root.addView(
                makeActionButton("캘린더 권한 허용", Color.WHITE, WcColors.NAVY) {
                    calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                },
                lpMatch().apply { topMargin = dp(8) }
            )
        } else {
            val cals = CalendarStore.listCalendars(this)
            val selectedNow = p.calendarIds().toMutableSet()
            if (cals.isEmpty()) {
                root.addView(
                    makePanelText(
                        "폰에 등록된 캘린더가 없어요. 설정 > 계정에서 구글 계정 동기화가 켜져 있는지 확인해 주세요.",
                        dp(8)
                    )
                )
            } else {
                root.addView(
                    makeText("동기화할 캘린더를 고르세요 (여러 개 선택 가능)", 13f, WcColors.DIM, true),
                    lpMatch().apply { topMargin = dp(8) }
                )
                val countTv = makeText("선택한 캘린더 ${selectedNow.size}개", 13f, WcColors.NAVY, true)
                val listBox = LinearLayout(this)
                listBox.orientation = LinearLayout.VERTICAL
                listBox.layoutParams = lpMatch().apply { topMargin = dp(6) }
                for (cal in cals) {
                    val row = LinearLayout(this)
                    row.orientation = LinearLayout.HORIZONTAL
                    row.gravity = Gravity.CENTER_VERTICAL
                    row.setPadding(dp(10), dp(4), dp(10), dp(4))
                    row.background = bgRounded(WcColors.PANEL, 12f)
                    row.layoutParams = lpMatch().apply { topMargin = dp(6) }
                    val dot = View(this)
                    val dotColor = if (cal.color != 0) (0xFF000000.toInt() or cal.color) else WcColors.NAVY
                    dot.background = bgRounded(dotColor, 999f)
                    val dotLp = LinearLayout.LayoutParams(dp(12), dp(12))
                    dotLp.marginEnd = dp(8)
                    row.addView(dot, dotLp)
                    val cb = CheckBox(this)
                    cb.text = if (cal.accountName.isBlank()) cal.displayName else "${cal.displayName}\n${cal.accountName}"
                    cb.textSize = 14f
                    cb.setTextColor(WcColors.TEXT)
                    cb.buttonTintList = ColorStateList.valueOf(WcColors.NAVY)
                    cb.isChecked = selectedNow.contains(cal.id)
                    cb.setOnCheckedChangeListener { _, checked ->
                        val cur = prefs().calendarIds().toMutableSet()
                        if (checked) cur.add(cal.id) else cur.remove(cal.id)
                        prefs().setCalendarIds(cur)
                        selectedNow.clear()
                        selectedNow.addAll(cur)
                        countTv.text = "선택한 캘린더 ${cur.size}개"
                    }
                    row.addView(cb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    listBox.addView(row)
                }
                root.addView(listBox)
                root.addView(countTv, lpMatch().apply { topMargin = dp(6) })
            }

            root.addView(
                makeActionButton("지금 캘린더 동기화", Color.WHITE, WcColors.NAVY) {
                    val note = syncSelectedCalendars(prefs().overwriteEdited)
                    if (note == null) {
                        toast("캘린더 권한과 동기화할 캘린더를 먼저 확인해 주세요.")
                    } else {
                        today = LocalDate.now()
                        dataUpdatedAt = LocalTime.now()
                        renderAll()
                        updateWidgets()
                        toast("캘린더 동기화: $note")
                    }
                    val d = settingsDialogRef
                    val r = settingsRootRef
                    if (d != null && r != null && d.isShowing) renderSettingsContent(d, r)
                },
                lpMatch().apply { topMargin = dp(10) }
            )

            val ow = CheckBox(this)
            ow.text = "앱에서 직접 수정한 날짜도 캘린더로 덮어쓰기"
            ow.textSize = 14f
            ow.setTextColor(WcColors.TEXT)
            ow.buttonTintList = ColorStateList.valueOf(WcColors.NAVY)
            ow.isChecked = p.overwriteEdited
            ow.setOnCheckedChangeListener { _, checked -> prefs().overwriteEdited = checked }
            root.addView(ow, lpMatch().apply { topMargin = dp(8) })

            root.addView(
                makePanelText(
                    "제목에 TPR · 1층 · 백룸 · 근무 · 특근 · OFF · 연차 · 휴가 · 병가 · 휴무 · 스케줄 · Co-worker 가 들어간 일정만 근무로 인식해요. 치과·생일·약속 같은 개인 일정은 건드리지 않아요.\n" +
                        "기간: 지난달 1일 ~ 3개월 뒤 말일. 결과는 '추가 N일 · 갱신 N일 · 건너뜀 N일'로 알려 줘요.\n" +
                        "앱에서 직접 바꾼 날(특근·연차·병가·시간 수정)과 세부 구분(TPR·1층·백룸)은 기본으로 보존해요.",
                    dp(8)
                )
            )
            val last = p.calendarSyncStatusText()
            if (last.isNotBlank()) {
                root.addView(
                    makeText(last, 12f, WcColors.DIM, true),
                    lpMatch().apply { topMargin = dp(6) }
                )
            }
        }

        // ── 데이터 ──
        root.addView(makeSectionTitle("데이터"))
        val seedDays = repo.seedDayCount()
        val dataDesc = if (seedDays > 0) {
            "이 앱에는 기본 일정 ${seedDays}일이 내장돼 있어요. 빈 달력으로 시작한 뒤 본인 캘린더를 골라 써도 돼요."
        } else {
            "공휴일만 기본으로 들어 있고 개인 일정은 내장돼 있지 않아요. 구글 캘린더를 연결하거나 엑셀(.xlsx)·JSON 파일을 가져와 근무 일정을 채우세요."
        }
        root.addView(makePanelText(dataDesc, dp(8)))
        root.addView(
            makeActionButton("빈 달력으로 시작 · 저장된 일정 모두 비우기", WcColors.SUN, WcColors.WHITE, WcColors.SUN) {
                AlertDialog.Builder(this)
                    .setTitle("빈 달력으로 시작할까요?")
                    .setMessage("이 폰에 저장된 날짜 일정이 모두 지워지고 되돌릴 수 없어요.\n공휴일과 연차 설정, 캘린더 선택은 그대로 남아요.")
                    .setNegativeButton("취소", null)
                    .setPositiveButton("비우기") { _, _ ->
                        val removed = repo.clearAllDays()
                        prefs().seedCleared = true
                        prefs().lastCalendarSync = ""
                        prefs().lastCalendarSyncNote = ""
                        today = LocalDate.now()
                        dataUpdatedAt = LocalTime.now()
                        renderAll()
                        updateWidgets()
                        toast("${removed}일을 비우고 빈 달력으로 시작했어요. 이제 캘린더를 연결해 주세요.")
                        val d = settingsDialogRef
                        val r = settingsRootRef
                        if (d != null && r != null && d.isShowing) renderSettingsContent(d, r)
                    }
                    .showTracked()
            },
            lpMatch().apply { topMargin = dp(8) }
        )
        if (p.seedCleared) {
            root.addView(
                makeActionButton("기본 공휴일 다시 불러오기", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) {
                    prefs().seedCleared = false
                    val r0 = repo.refreshFromSeed()
                    today = LocalDate.now()
                    dataUpdatedAt = LocalTime.now()
                    renderAll()
                    updateWidgets()
                    toast("기본 일정을 다시 불러왔어요. (일정 ${r0.addedDays}일 · 공휴일 ${r0.addedHolidays}개 추가)")
                    val d = settingsDialogRef
                    val r = settingsRootRef
                    if (d != null && r != null && d.isShowing) renderSettingsContent(d, r)
                },
                lpMatch().apply { topMargin = dp(8) }
            )
        }

        // ── 내 이름 (v1.0.2: 직접 입력 없이 마지막으로 가져온 엑셀 명단에서 선택 · 얼리 제외) ──
        root.addView(makeSectionTitle("내 이름"))
        root.addView(
            makeText("데일리태스크 엑셀(.xlsx)의 이름 명단에서 본인을 고르면 내 행 · 당일 직책 · 동료 목록의 '(나)' 표시가 맞춰져요. 얼리 근무자는 목록에서 빠져요.", 12.5f, WcColors.DIM, false),
            lpMatch().apply { topMargin = dp(4) }
        )
        val rosterNow = NameRoster.sanitize(p.knownNames, p.earlyNames)
        val nameCard = LinearLayout(this)
        nameCard.orientation = LinearLayout.HORIZONTAL
        nameCard.gravity = Gravity.CENTER_VERTICAL
        nameCard.setPadding(dp(12), dp(10), dp(12), dp(10))
        nameCard.background = bgRounded(WcColors.PANEL, 12f)
        val curName = p.myName
        val nameTv = makeText(
            if (curName.isBlank()) "내 이름: 아직 미설정" else "내 이름: $curName",
            14f,
            if (curName.isBlank()) WcColors.DIM else WcColors.TEXT,
            true
        )
        nameCard.addView(nameTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val pickNameBtn = makeActionButton("이름 선택", Color.WHITE, WcColors.NAVY) {
            val roster = NameRoster.sanitize(p.knownNames, p.earlyNames)
            if (roster.isEmpty()) {
                showInfoDialog(
                    "이름 선택",
                    "먼저 데일리태스크 엑셀(.xlsx)을 가져와 주세요.\n엑셀을 가져오면 이름 목록이 생기고, 여기서 본인 이름을 고를 수 있어요.\n(얼리 근무자는 목록에서 빠져요.)"
                )
            } else {
                showRosterPicker(
                    title = "내 이름 선택",
                    intro = "마지막으로 가져온 엑셀 명단에서 본인 이름을 고르세요. 얼리 근무자는 목록에서 빠졌어요.",
                    names = roster,
                    onPicked = { picked ->
                        p.myName = picked
                        toast("내 이름을 '$picked'(으)로 저장했어요. 엑셀을 다시 가져오면 시간대별 업무와 당일 직책에 반영돼요.")
                        rerenderSettings()
                        renderAll()
                        updateWidgets()
                    }
                )
            }
        }
        val pickNameLp = lpWrap()
        pickNameLp.marginStart = dp(8)
        nameCard.addView(pickNameBtn, pickNameLp)
        root.addView(nameCard, lpMatch().apply { topMargin = dp(8) })
        root.addView(
            makeText(
                if (rosterNow.isEmpty()) "아직 불러온 이름 명단이 없어요. 데일리태스크 엑셀(.xlsx)을 가져오면 명단이 만들어져요."
                else "선택 가능한 이름 ${rosterNow.size}명 (마지막으로 가져온 엑셀 기준)",
                11.5f, WcColors.DIM, false
            ),
            lpMatch().apply { topMargin = dp(6) }
        )

        // ── v1.2.7 피드백 · 개선 건의 ──
        root.addView(makeSectionTitle("💬 피드백 · 개선 건의"))
        root.addView(
            makePanelText(
                "불편한 점이나 추가됐으면 하는 기능을 자유롭게 보내 주세요. GitHub 계정이 있으면 GitHub Issues로, 없으면 카톡용 복사로 맥스님께 보낼 수 있어요.",
                dp(8)
            )
        )
        root.addView(
            makeActionButton("💬 피드백 · 개선 건의 보내기", Color.WHITE, WcColors.NAVY) { showFeedbackSheet() },
            lpMatch().apply { topMargin = dp(8) }
        )
    }

    // ── v1.2.7 달력 배경 (달력 워터마크 · 없음 · 내 사진 + 투명도 5~40%) ──

    private fun addBackgroundSection(root: LinearLayout) {
        root.addView(makeSectionTitle("🖼 달력 배경"))
        val p = prefs()
        val mode = p.bgMode
        val photoExists = CalendarBackgrounds.hasPhoto(this)

        val chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        chipRow.layoutParams = lpMatch().apply { topMargin = dp(8) }

        fun addChip(label: String, active: Boolean, onClick: () -> Unit) {
            val c = makeText(label, 12.5f, if (active) Color.WHITE else WcColors.TEXT, true)
            c.gravity = Gravity.CENTER
            c.isSingleLine = true
            c.maxLines = 1
            c.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, TypedValue.COMPLEX_UNIT_SP)
            c.setPadding(dp(2), dp(10), dp(2), dp(10))
            c.background = if (active) bgRounded(WcColors.NAVY, 12f) else bgRounded(WcColors.PANEL, 12f, WcColors.BORDER, 1f)
            c.setOnClickListener { onClick() }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (chipRow.childCount > 0) lp.marginStart = dp(6)
            chipRow.addView(c, lp)
        }
        addChip("달력 워터마크", mode == BackgroundSettings.MODE_PATTERN) {
            p.bgMode = BackgroundSettings.MODE_PATTERN
            applyCalendarBackground()
            updateWidgets()
            rerenderSettings()
            toast("달력 배경을 달력 워터마크로 바꿨어요.")
        }
        addChip("없음 (순백)", mode == BackgroundSettings.MODE_NONE) {
            p.bgMode = BackgroundSettings.MODE_NONE
            applyCalendarBackground()
            updateWidgets()
            rerenderSettings()
            toast("달력 배경을 순백으로 바꿨어요.")
        }
        addChip(if (photoExists) "내 사진 변경" else "내 사진 선택", mode == BackgroundSettings.MODE_PHOTO) {
            try {
                bgPhotoPicker.launch(arrayOf("image/*"))
            } catch (e: Exception) {
                toast("갤러리를 열 수 없어요.")
            }
        }
        root.addView(chipRow)

        if (photoExists) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.layoutParams = lpMatch().apply { topMargin = dp(8) }
            val st = makeText(
                if (mode == BackgroundSettings.MODE_PHOTO) "내 사진 사용 중" else "저장된 내 사진 있음",
                13f, WcColors.DIM, true
            )
            row.addView(st, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val del = makeText("사진 삭제", 12.5f, WcColors.SUN, true)
            del.gravity = Gravity.CENTER
            del.setPadding(dp(12), dp(6), dp(12), dp(6))
            del.background = bgRounded(WcColors.WHITE, 999f, WcColors.SUN, 1f)
            del.setOnClickListener {
                CalendarBackgrounds.deletePhoto(this)
                prefs().bgMode = BackgroundSettings.MODE_PATTERN
                prefs().bgOpacity = BackgroundSettings.DEFAULT_OPACITY
                applyCalendarBackground()
                updateWidgets()
                rerenderSettings()
                toast("내 사진을 삭제하고 달력 워터마크로 되돌렸어요.")
            }
            row.addView(del, lpWrap())
            root.addView(row)
        }

        val opRow = LinearLayout(this)
        opRow.orientation = LinearLayout.HORIZONTAL
        opRow.gravity = Gravity.CENTER_VERTICAL
        opRow.layoutParams = lpMatch().apply { topMargin = dp(10) }
        opRow.addView(
            makeText("투명도", 13.5f, WcColors.DIM, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val opVal = makeText("${p.bgOpacity}%", 13.5f, WcColors.NAVY, true)
        opRow.addView(opVal, lpWrap())
        root.addView(opRow)

        val seek = SeekBar(this)
        seek.max = BackgroundSettings.MAX_OPACITY - BackgroundSettings.MIN_OPACITY
        seek.progress = p.bgOpacity - BackgroundSettings.MIN_OPACITY
        seek.progressTintList = ColorStateList.valueOf(WcColors.NAVY)
        seek.thumbTintList = ColorStateList.valueOf(WcColors.NAVY)
        seek.layoutParams = lpMatch().apply { topMargin = dp(2) }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = BackgroundSettings.clampOpacity(progress + BackgroundSettings.MIN_OPACITY)
                opVal.text = "$v%"
                if (fromUser) {
                    prefs().bgOpacity = v
                    applyCalendarBackground()
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                updateWidgets()
            }
        })
        root.addView(seek)
        root.addView(
            makeText(
                "달력 배경 뒤에 비치는 무늬·사진의 진하기예요 (5% ~ 40%). 글자 가독성을 위해 40%를 넘지 않아요. 바꾸면 위젯 3종에도 바로 반영돼요.",
                11.5f, WcColors.DIM, false
            ).apply { setLineSpacing(0f, 1.3f) },
            lpMatch().apply { topMargin = dp(2) }
        )
    }

    // ── v1.2.8 인앱 자동 출근 알람 (여러 알람 개별 관리 · 알람음/음악 · 끄기/건너뛰기) ──

    private fun addCommuteAlarmSection(root: LinearLayout) {
        val settings = prefs().commuteAlarmSettings()
        val nowMillis = System.currentTimeMillis()
        root.addView(makeSectionTitle("⏰ 출근 알람"))

        // ① 전체 ON/OFF (마스터 스위치) — v1.3.0: 제목 아래 긴 회색 설명 박스 제거
        val masterRow = LinearLayout(this)
        masterRow.orientation = LinearLayout.HORIZONTAL
        masterRow.gravity = Gravity.CENTER_VERTICAL
        masterRow.layoutParams = lpMatch().apply { topMargin = dp(10) }
        masterRow.addView(
            makeText("출근 알람 켜기 (전체)", 14.5f, WcColors.TEXT, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val masterSw = SwitchCompat(this)
        masterSw.isChecked = settings.enabled
        applyClearSwitchColors(masterSw)
        masterSw.setOnCheckedChangeListener { _, checked ->
            stopCommutePreview()
            if (checked) {
                val cur = prefs().commuteAlarmSettings().copy(enabled = true)
                prefs().saveCommuteAlarmSettings(cur)
                CommuteAlarmScheduler.reschedule(this)
                toast("출근 알람을 켰어요. 근무표에 맞춰 다음 알람 1건을 예약했어요.")
            } else {
                CommuteAlarmScheduler.turnAllOff(this)
                toast("모든 출근 알람을 껐어요.")
            }
            rerenderSettings()
        }
        masterRow.addView(masterSw)
        root.addView(masterRow)

        // 다음 알람 상태
        val next = CommuteAlarmScheduler.computeNext(this)
        val exact = CommuteAlarmScheduler.canScheduleExact(this)
        val skipActive = CommuteAlarmLogic.isSkipActive(settings, nowMillis)
        val skipDateText = if (skipActive) CommuteAlarmLogic.formatSkipDate(settings.skipThroughMillis) else ""
        val statusTv = makeText(
            CommuteAlarmLogic.nextAlarmStatusText(next, settings.enabled, exact, skipDateText),
            13.5f,
            if (settings.enabled && next != null) WcColors.NAVY else WcColors.DIM,
            true
        )
        statusTv.setPadding(dp(12), dp(10), dp(12), dp(10))
        statusTv.background = bgRounded(WcColors.PANEL, 14f)
        statusTv.setLineSpacing(0f, 1.25f)
        root.addView(statusTv, lpMatch().apply { topMargin = dp(8) })

        // ② 끄기 제어: 모든 출근 알람 끄기 · 다음 알람 건너뛰기 / 건너뛰기 취소
        val offRow = LinearLayout(this)
        offRow.orientation = LinearLayout.HORIZONTAL
        offRow.layoutParams = lpMatch().apply { topMargin = dp(8) }
        val allOffBtn = makeActionButton("⏹ 모든 출근 알람 끄기", WcColors.SUN, WcColors.WHITE, WcColors.SUN) {
            stopCommutePreview()
            CommuteAlarmScheduler.turnAllOff(this)
            toast("모든 출근 알람을 껐어요. 울리는 중인 알람도 바로 멈췄어요.")
            rerenderSettings()
        }
        offRow.addView(allOffBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val skipBtnText = if (skipActive) "↩ 건너뛰기 취소" else "⏭ 다음 알람 건너뛰기"
        val skipBtn = makeActionButton(skipBtnText, WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) {
            stopCommutePreview()
            if (skipActive) {
                val cur = prefs().commuteAlarmSettings().copy(skipThroughMillis = 0L)
                prefs().saveCommuteAlarmSettings(cur)
                CommuteAlarmScheduler.reschedule(this)
                toast("건너뛰기를 취소했어요. 다음 알람을 다시 예약했어요.")
            } else {
                val n = CommuteAlarmScheduler.computeNext(this)
                if (n == null) {
                    toast("건너뛸 다음 출근 알람이 없어요.")
                } else {
                    val cur = prefs().commuteAlarmSettings()
                    val through = CommuteAlarmLogic.skipThroughForNextAlarm(n)
                    prefs().saveCommuteAlarmSettings(cur.copy(skipThroughMillis = through))
                    CommuteAlarmScheduler.reschedule(this)
                    val skippedDate = "${n.date}(${CommuteAlarmLogic.dowKR(n.date)})"
                    toast("$skippedDate 출근 알람을 건너뛰었어요. 그다음 출근일부터 다시 울려요.")
                }
            }
            rerenderSettings()
        }
        val skipLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        skipLp.marginStart = dp(8)
        offRow.addView(skipBtn, skipLp)
        root.addView(offRow)
        root.addView(
            makeText(
                "• 모든 출근 알람 끄기: 예약 취소 + 울리는 중인 알람 · 진동도 즉시 정지\n" +
                    "• 다음 알람 건너뛰기: 다음 알람이 있는 날 하루를 건너뛰고 그다음 출근일부터 자동 재개",
                11.5f, WcColors.DIM, false
            ).apply { setLineSpacing(0f, 1.3f) },
            lpMatch().apply { topMargin = dp(4) }
        )

        // 권한 안내 배너 (빠진 권한만)
        addCommutePermissionBanner(root)

        // ③ 11:30 / 12:30 알람 목록 (개별 ON/OFF · 삭제 · 시간 추가)
        addAlarmTimeGroup(root, "11:30 출근 알람 시간", CommuteAlarmLogic.SHIFT_1130, settings.times1130)
        addAlarmTimeGroup(root, "12:30 출근 알람 시간", CommuteAlarmLogic.SHIFT_1230, settings.times1230)

        root.addView(
            makeActionButton("기본값 복원", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) {
                stopCommutePreview()
                val cur = prefs().commuteAlarmSettings().copy(
                    times1130 = CommuteAlarmLogic.DEFAULT_ALARMS_1130,
                    times1230 = CommuteAlarmLogic.DEFAULT_ALARMS_1230
                )
                prefs().saveCommuteAlarmSettings(cur)
                CommuteAlarmScheduler.reschedule(this)
                toast("11:30 · 12:30 출근 알람 시간을 기본값으로 되돌렸어요.")
                rerenderSettings()
            },
            lpMatch().apply { topMargin = dp(10) }
        )

        // ④ 알람음 · 음악 선택
        addCommuteSoundUi(root, settings)

        // ⑤ 5초 뒤 테스트 알람
        root.addView(
            makeActionButton("🔔 5초 뒤 테스트 알람", Color.WHITE, WcColors.ACCENT_BLUE) {
                stopCommutePreview()
                val ok = CommuteAlarmScheduler.scheduleTest(this, CommuteAlarmScheduler.TEST_DELAY_MS)
                toast(
                    if (ok) "5초 뒤 테스트 알람이 울려요. 소리 · 진동 · 화면을 확인해 보세요."
                    else "테스트 알람을 예약하지 못했어요. 정확한 알람 권한을 확인해 주세요."
                )
            },
            lpMatch().apply { topMargin = dp(8) }
        )

        // ⑥ v1.3.8 별도 알람 (반복 · 1회성 — 출근 알람과 완전히 분리)
        addCustomAlarmSection(root)
    }

    // ── v1.3.8 별도 알람(반복 · 1회성) — 출근 알람 · 근무표와 무관하게 울리는 알람 ──

    private fun addCustomAlarmSection(root: LinearLayout) {
        val alarms = prefs().customAlarms
        val nowMillis = System.currentTimeMillis()
        root.addView(makeSectionTitle("⏰ 별도 알람"))
        root.addView(
            makeText(
                "출근 알람과 별개로 반복 · 1회성 알람을 따로 맞춰요. OFF · 연차 · 병가인 날에도 울려요.",
                11.5f, WcColors.DIM, false
            ).apply { setLineSpacing(0f, 1.3f) },
            lpMatch().apply { topMargin = dp(4) }
        )
        if (alarms.isEmpty()) {
            root.addView(
                makeText("별도 알람이 없어요. 아래 「+ 별도 알람 추가」로 만들어 보세요.", 12.5f, WcColors.DIM, true),
                lpMatch().apply { topMargin = dp(8) }
            )
        }
        for (alarm in alarms) {
            addCustomAlarmRow(root, alarm, nowMillis)
        }
        root.addView(
            makeActionButton("+ 별도 알람 추가", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) {
                stopCommutePreview()
                showCustomAlarmDialog(null)
            },
            lpMatch().apply { topMargin = dp(8) }
        )
    }

    /** 별도 알람 목록 행: 시각(크게) · 날짜/요일 요약 · 라벨 · 개별 ON/OFF 스위치 · 삭제(✕) — 행을 누르면 수정 */
    private fun addCustomAlarmRow(root: LinearLayout, alarm: CustomAlarm, nowMillis: Long) {
        val past = CustomAlarmLogic.isPastOneshot(alarm, nowMillis)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12), dp(6), dp(8), dp(6))
        row.background = bgRounded(WcColors.PANEL, 12f)
        row.layoutParams = lpMatch().apply { topMargin = dp(6) }
        row.isClickable = true
        row.setOnClickListener {
            stopCommutePreview()
            showCustomAlarmDialog(alarm)
        }

        val textCol = LinearLayout(this)
        textCol.orientation = LinearLayout.VERTICAL
        textCol.isClickable = false
        val activeLook = alarm.enabled && !past
        textCol.addView(
            makeText(CustomAlarmLogic.timeText(alarm), 18f, if (activeLook) WcColors.TEXT else WcColors.DIM, true)
        )
        val subText = CustomAlarmLogic.rowSubtitle(alarm) + if (past) " · 지난 시각(울리지 않음)" else ""
        val sub = makeText(subText, 12f, if (past) WcColors.SUN else WcColors.DIM, true)
        sub.setLineSpacing(0f, 1.2f)
        textCol.addView(sub, lpMatch().apply { topMargin = dp(3) })
        row.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val sw = SwitchCompat(this)
        sw.isChecked = activeLook
        applyClearSwitchColors(sw)
        sw.setOnCheckedChangeListener { _, checked ->
            if (checked && CustomAlarmLogic.isPastOneshot(alarm, System.currentTimeMillis())) {
                toast("이미 지난 시각이에요. 알람을 눌러 날짜를 바꿔 주세요.")
                rerenderSettings()
                return@setOnCheckedChangeListener
            }
            val updated = CustomAlarmLogic.toggleAlarm(prefs().customAlarms, alarm.id, checked)
            prefs().customAlarms = updated
            CommuteAlarmScheduler.rescheduleCustom(this)
            toast("${CustomAlarmLogic.timeText(alarm)} 별도 알람을 ${if (checked) "켰어요" else "껐어요"}.")
            rerenderSettings()
        }
        row.addView(sw)

        val del = makeText("✕", 15f, WcColors.SUN, true)
        del.gravity = Gravity.CENTER
        del.setPadding(dp(12), dp(8), dp(12), dp(8))
        del.setOnClickListener {
            val updated = CustomAlarmLogic.removeAlarm(prefs().customAlarms, alarm.id)
            prefs().customAlarms = updated
            CommuteAlarmScheduler.rescheduleCustom(this)
            toast("${CustomAlarmLogic.timeText(alarm)} 별도 알람을 삭제했어요.")
            rerenderSettings()
        }
        val delLp = lpWrap()
        delLp.marginStart = dp(6)
        row.addView(del, delLp)
        root.addView(row)
    }

    /** 별도 알람 추가 · 수정 다이얼로그 — 유형 · 시각 · 날짜/요일 · 라벨 */
    private fun showCustomAlarmDialog(existing: CustomAlarm?) {
        val isEdit = existing != null
        var mode = existing?.mode?.takeIf { it == CustomAlarmLogic.MODE_REPEAT } ?: CustomAlarmLogic.MODE_ONCE
        // 새 알람 기본 시각: 지금보다 뒤인 가장 가까운 30분 경계 (지난 시각이 되지 않도록)
        val nowTime = LocalTime.now()
        val nextSlot = ((nowTime.hour * 60 + nowTime.minute) / 30 + 1) * 30
        val defaultDay = LocalDate.now().plusDays(if (nextSlot >= 24 * 60) 1L else 0L)
        val defaultMinuteOfDay = nextSlot % (24 * 60)
        var hour = existing?.hour ?: (defaultMinuteOfDay / 60)
        var minute = existing?.minute ?: (defaultMinuteOfDay % 60)
        var date: LocalDate = CustomAlarmLogic.parseDateOrNull(existing?.dateIso) ?: defaultDay
        val days = LinkedHashSet<Int>(existing?.repeatDays?.filter { it in 1..7 } ?: emptyList())
        if (mode == CustomAlarmLogic.MODE_REPEAT && days.isEmpty()) days.addAll(CustomAlarmLogic.WEEKDAYS)

        val scroller = ScrollView(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(10), dp(20), dp(4))
        scroller.addView(box)

        val labelInput = EditText(this)
        labelInput.hint = "예: 오일 교환, 보험 만기"
        labelInput.setText(existing?.label.orEmpty())
        labelInput.textSize = 14.5f
        labelInput.isSingleLine = true
        labelInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        labelInput.setTextColor(WcColors.TEXT)
        labelInput.setHintTextColor(WcColors.DIM)
        labelInput.background = bgRounded(WcColors.PANEL, 12f, WcColors.BORDER, 1f)
        labelInput.setPadding(dp(12), dp(10), dp(12), dp(10))
        labelInput.filters = arrayOf(InputFilter.LengthFilter(CustomAlarmLogic.MAX_LABEL_LENGTH))

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (isEdit) "별도 알람 수정" else "별도 알람 추가")
            .setView(scroller)
            .setPositiveButton("저장", null)
            .setNegativeButton("취소", null)
            .create()

        fun toggleChipRow(labels: List<String>, activeOf: (Int) -> Boolean, marginTopDp: Int, onPick: (Int) -> Unit): LinearLayout {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.layoutParams = lpMatch().apply { topMargin = dp(marginTopDp) }
            for ((i, label) in labels.withIndex()) {
                val active = activeOf(i)
                val c = makeText(label, 13f, if (active) Color.WHITE else WcColors.TEXT, true)
                c.gravity = Gravity.CENTER
                c.isSingleLine = true
                c.setPadding(dp(2), dp(10), dp(2), dp(10))
                c.background = if (active) bgRounded(WcColors.NAVY, 12f) else bgRounded(WcColors.PANEL, 12f, WcColors.BORDER, 1f)
                c.setOnClickListener { onPick(i) }
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (i > 0) lp.marginStart = dp(5)
                row.addView(c, lp)
            }
            return row
        }

        fun renderDialog() {
            box.removeAllViews()
            box.addView(makeText("유형", 13f, WcColors.DIM, true))
            box.addView(
                toggleChipRow(listOf("1회성", "반복"), { i -> (i == 0) == (mode == CustomAlarmLogic.MODE_ONCE) }, 6) { i ->
                    val newMode = if (i == 0) CustomAlarmLogic.MODE_ONCE else CustomAlarmLogic.MODE_REPEAT
                    if (newMode != mode) {
                        mode = newMode
                        if (mode == CustomAlarmLogic.MODE_REPEAT && days.isEmpty()) days.addAll(CustomAlarmLogic.WEEKDAYS)
                        renderDialog()
                    }
                }
            )

            box.addView(makeText("시각", 13f, WcColors.DIM, true), lpMatch().apply { topMargin = dp(14) })
            val timeBtn = makeText(String.format(Locale.US, "🕘  %02d:%02d", hour, minute), 16f, WcColors.TEXT, true)
            timeBtn.gravity = Gravity.CENTER
            timeBtn.setPadding(dp(12), dp(12), dp(12), dp(12))
            timeBtn.background = bgRounded(WcColors.PANEL, 12f, WcColors.BORDER, 1f)
            timeBtn.setOnClickListener {
                TimePickerDialog(this, { _, h, m ->
                    hour = h
                    minute = m
                    renderDialog()
                }, hour, minute, true).show()
            }
            box.addView(timeBtn, lpMatch().apply { topMargin = dp(6) })

            if (mode == CustomAlarmLogic.MODE_ONCE) {
                box.addView(makeText("날짜", 13f, WcColors.DIM, true), lpMatch().apply { topMargin = dp(14) })
                val dateBtn = makeText("📅  ${CustomAlarmLogic.dateText(date)}", 16f, WcColors.TEXT, true)
                dateBtn.gravity = Gravity.CENTER
                dateBtn.setPadding(dp(12), dp(12), dp(12), dp(12))
                dateBtn.background = bgRounded(WcColors.PANEL, 12f, WcColors.BORDER, 1f)
                dateBtn.setOnClickListener {
                    DatePickerDialog(this, { _, y, mo, d ->
                        date = LocalDate.of(y, mo + 1, d)
                        renderDialog()
                    }, date.year, date.monthValue - 1, date.dayOfMonth).show()
                }
                box.addView(dateBtn, lpMatch().apply { topMargin = dp(6) })
            } else {
                box.addView(makeText("반복 요일", 13f, WcColors.DIM, true), lpMatch().apply { topMargin = dp(14) })
                val weekLabels = (1..7).map { CustomAlarmLogic.dayLabel(it) }
                box.addView(
                    toggleChipRow(weekLabels, { i -> (i + 1) in days }, 6) { i ->
                        val d = i + 1
                        if (d in days) days.remove(d) else days.add(d)
                        renderDialog()
                    }
                )
                box.addView(
                    toggleChipRow(
                        listOf("매일", "평일", "주말"),
                        { i ->
                            when (i) {
                                0 -> days.toSet() == CustomAlarmLogic.ALL_DAYS
                                1 -> days.toSet() == CustomAlarmLogic.WEEKDAYS
                                else -> days.toSet() == CustomAlarmLogic.WEEKEND
                            }
                        },
                        8
                    ) { i ->
                        days.clear()
                        days.addAll(
                            when (i) {
                                0 -> CustomAlarmLogic.ALL_DAYS
                                1 -> CustomAlarmLogic.WEEKDAYS
                                else -> CustomAlarmLogic.WEEKEND
                            }
                        )
                        renderDialog()
                    }
                )
                if (days.isNotEmpty()) {
                    box.addView(
                        makeText("→ ${CustomAlarmLogic.repeatSummary(days)}", 12f, WcColors.DIM, true),
                        lpMatch().apply { topMargin = dp(6) }
                    )
                }
            }

            box.addView(makeText("라벨 (선택)", 13f, WcColors.DIM, true), lpMatch().apply { topMargin = dp(14) })
            if (labelInput.parent != null) {
                (labelInput.parent as? ViewGroup)?.removeView(labelInput)
            }
            box.addView(labelInput, lpMatch().apply { topMargin = dp(6) })
        }

        renderDialog()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (mode == CustomAlarmLogic.MODE_REPEAT && days.isEmpty()) {
                    toast("반복할 요일을 하나 이상 선택해 주세요.")
                    return@setOnClickListener
                }
                val nowMillis = System.currentTimeMillis()
                val candidate = CustomAlarm(
                    id = existing?.id ?: 0,
                    enabled = true,
                    label = labelInput.text.toString().trim(),
                    hour = hour,
                    minute = minute,
                    mode = mode,
                    dateIso = if (mode == CustomAlarmLogic.MODE_ONCE) date.toString() else "",
                    repeatDays = if (mode == CustomAlarmLogic.MODE_REPEAT) days.toSet() else emptySet()
                )
                val past = mode == CustomAlarmLogic.MODE_ONCE && CustomAlarmLogic.isPastOneshot(candidate, nowMillis)
                val toSave = if (past) candidate.copy(enabled = false) else candidate
                val current = prefs().customAlarms
                val updated = if (isEdit) CustomAlarmLogic.updateAlarm(current, toSave) else CustomAlarmLogic.addAlarm(current, toSave)
                prefs().customAlarms = updated
                CommuteAlarmScheduler.rescheduleCustom(this)
                toast(
                    when {
                        past -> "이미 지난 시각이에요. 울리지 않도록 꺼 둔 상태로 저장했어요."
                        isEdit -> "별도 알람을 수정했어요."
                        else -> "별도 알람을 추가했어요."
                    }
                )
                dialog.dismiss()
                rerenderSettings()
            }
        }
        dialog.show()
    }

    /** 알람 시간 그룹(11:30 / 12:30) — 각 알람 행: 시간 · 개별 ON/OFF 스위치 · 삭제(✕) + 「+ 시간 추가」 */
    private fun addAlarmTimeGroup(root: LinearLayout, label: String, shiftKey: String, alarms: List<CommuteAlarmTime>) {
        root.addView(makeText(label, 13.5f, WcColors.DIM, true), lpMatch().apply { topMargin = dp(14) })
        if (alarms.isEmpty()) {
            root.addView(
                makeText("알람이 없어요. 아래 「+ 시간 추가」로 원하는 시각을 더해 보세요.", 12f, WcColors.DIM, false),
                lpMatch().apply { topMargin = dp(4) }
            )
        }
        for (alarm in alarms) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(12), dp(4), dp(8), dp(4))
            row.background = bgRounded(WcColors.PANEL, 12f)
            row.layoutParams = lpMatch().apply { topMargin = dp(6) }
            val timeTv = makeText(alarm.time, 17f, if (alarm.enabled) WcColors.TEXT else WcColors.DIM, true)
            row.addView(timeTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val sw = SwitchCompat(this)
            sw.isChecked = alarm.enabled
            applyClearSwitchColors(sw)
            sw.setOnCheckedChangeListener { _, checked ->
                val cur = prefs().commuteAlarmSettings()
                val baseList = if (shiftKey == CommuteAlarmLogic.SHIFT_1130) cur.times1130 else cur.times1230
                val updatedList = CommuteAlarmLogic.toggleAlarm(baseList, alarm.time, checked)
                val updated = if (shiftKey == CommuteAlarmLogic.SHIFT_1130) cur.copy(times1130 = updatedList) else cur.copy(times1230 = updatedList)
                prefs().saveCommuteAlarmSettings(updated)
                CommuteAlarmScheduler.reschedule(this)
                toast("${alarm.time} 알람을 ${if (checked) "켰어요" else "껐어요"}.")
                rerenderSettings()
            }
            row.addView(sw)

            val del = makeText("✕", 15f, WcColors.SUN, true)
            del.gravity = Gravity.CENTER
            del.setPadding(dp(12), dp(8), dp(12), dp(8))
            del.setOnClickListener {
                val cur = prefs().commuteAlarmSettings()
                val baseList = if (shiftKey == CommuteAlarmLogic.SHIFT_1130) cur.times1130 else cur.times1230
                val updatedList = CommuteAlarmLogic.removeAlarm(baseList, alarm.time)
                val updated = if (shiftKey == CommuteAlarmLogic.SHIFT_1130) cur.copy(times1130 = updatedList) else cur.copy(times1230 = updatedList)
                prefs().saveCommuteAlarmSettings(updated)
                CommuteAlarmScheduler.reschedule(this)
                toast("${alarm.time} 알람을 삭제했어요.")
                rerenderSettings()
            }
            val delLp = lpWrap()
            delLp.marginStart = dp(6)
            row.addView(del, delLp)
            root.addView(row)
        }
        val addBtn = makeActionButton("+ 시간 추가", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) {
            showAddAlarmTimeDialog(shiftKey, alarms)
        }
        root.addView(addBtn, lpMatch().apply { topMargin = dp(6) })
    }

    /** 「+ 시간 추가」 → TimePickerDialog 로 알람 시간을 직접 고릅니다. */
    private fun showAddAlarmTimeDialog(shiftKey: String, alarms: List<CommuteAlarmTime>) {
        val suggestion = CommuteAlarmLogic.suggestNextAlarmTime(alarms)
        val sm = WorkCalendarLogic.toMin(suggestion) ?: (9 * 60)
        TimePickerDialog(this, { _, hour, minute ->
            val t = String.format(Locale.US, "%02d:%02d", hour, minute)
            val cur = prefs().commuteAlarmSettings()
            val list = if (shiftKey == CommuteAlarmLogic.SHIFT_1130) cur.times1130 else cur.times1230
            val added = CommuteAlarmLogic.addAlarm(list, t, true)
            if (added == null) {
                toast("${t} 알람은 이미 있어요.")
            } else {
                val updated = if (shiftKey == CommuteAlarmLogic.SHIFT_1130) cur.copy(times1130 = added) else cur.copy(times1230 = added)
                prefs().saveCommuteAlarmSettings(updated)
                CommuteAlarmScheduler.reschedule(this)
                toast("${t} 알람을 추가했어요.")
                rerenderSettings()
            }
        }, sm / 60, sm % 60, true).show()
    }

    private fun addCommutePermissionBanner(root: LinearLayout) {
        val missing = ArrayList<Pair<String, () -> Unit>>()
        if (!CommuteAlarmScheduler.canPostNotifications(this)) {
            missing.add("🔔 알림 권한이 꺼져 있어요 — 잠금화면 알람 화면과 알림을 보려면 알림을 허용해 주세요." to {
                if (Build.VERSION.SDK_INT >= 33) {
                    commuteNotifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    openCommuteSystemSetting(CommuteAlarmScheduler.notificationSettingsIntent(this))
                }
            })
        }
        if (!CommuteAlarmScheduler.canScheduleExact(this)) {
            missing.add("⏰ 정확한 알람 권한이 꺼져 있어요 — 정시에 울리려면 '알람 및 리마인더'를 허용해 주세요." to {
                openCommuteSystemSetting(CommuteAlarmScheduler.exactAlarmSettingsIntent(this))
            })
        }
        if (!CommuteAlarmScheduler.canUseFullScreenIntent(this)) {
            missing.add("📱 전체 화면 알림이 꺼져 있어요 — 잠금화면에서 알람 화면이 바로 뜨도록 허용해 주세요." to {
                openCommuteSystemSetting(CommuteAlarmScheduler.fullScreenIntentSettingsIntent(this))
            })
        }
        if (!CommuteAlarmScheduler.isIgnoringBatteryOptimizations(this)) {
            missing.add("🔋 배터리 최적화에서 제외되지 않았어요 — 알람이 늦거나 건너뛰지 않도록 '제한 없음'으로 바꿔 주세요." to {
                openCommuteSystemSetting(CommuteAlarmScheduler.batteryOptimizationSettingsIntent(this))
            })
        }
        if (missing.isEmpty()) return
        root.addView(
            makeText("알람이 제대로 울리려면 아래 권한 · 설정을 허용해 주세요.", 13f, WcColors.SUN, true),
            lpMatch().apply { topMargin = dp(12) }
        )
        for ((msg, action) in missing) {
            val box = LinearLayout(this)
            box.orientation = LinearLayout.VERTICAL
            box.setPadding(dp(12), dp(10), dp(12), dp(10))
            box.background = bgRounded(WcColors.WHITE, 14f, WcColors.SUN, 1f)
            box.layoutParams = lpMatch().apply { topMargin = dp(6) }
            box.addView(makeText(msg, 12.5f, WcColors.TEXT, true).apply { setLineSpacing(0f, 1.25f) })
            box.addView(
                makeActionButton("설정 열기", Color.WHITE, WcColors.NAVY) { action() },
                lpMatch().apply { topMargin = dp(8) }
            )
            root.addView(box)
        }
    }

    private fun openCommuteSystemSetting(intent: Intent?) {
        if (intent == null) return
        pendingCommutePermissionReturn = true
        try {
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                toast("설정 화면을 열 수 없어요.")
            }
        }
    }

    private fun addCommuteSoundUi(root: LinearLayout, settings: CommuteAlarmSettings) {
        root.addView(makeText("🔔 알람음 · 음악", 13.5f, WcColors.DIM, true), lpMatch().apply { topMargin = dp(16) })
        val soundPanel = makeText("현재 알람음: ${CommuteAlarmSoundPolicy.displayTitle(settings)}", 13.5f, WcColors.TEXT, true)
        soundPanel.setPadding(dp(12), dp(10), dp(12), dp(10))
        soundPanel.background = bgRounded(WcColors.PANEL, 14f)
        soundPanel.layoutParams = lpMatch().apply { topMargin = dp(6) }
        root.addView(soundPanel)

        // ── v1.0.0: 🔊 알람 소리 크기 — 폰의 시스템 알람 볼륨(STREAM_ALARM)과 양방향 실시간 연동 ──
        val volRow = LinearLayout(this)
        volRow.orientation = LinearLayout.HORIZONTAL
        volRow.gravity = Gravity.CENTER_VERTICAL
        volRow.layoutParams = lpMatch().apply { topMargin = dp(12) }
        volRow.addView(
            makeText("🔊 알람 소리 크기", 13.5f, WcColors.DIM, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val volVal = makeText("", 19f, WcColors.NAVY, true)
        volRow.addView(volVal, lpWrap())
        root.addView(volRow)

        val volSeek = SeekBar(this)
        volSeek.layoutParams = lpMatch().apply { topMargin = dp(2) }
        volSeek.progressTintList = ColorStateList.valueOf(WcColors.NAVY)
        volSeek.thumbTintList = ColorStateList.valueOf(WcColors.NAVY)
        volSeek.contentDescription = "알람 소리 크기 조절"
        root.addView(volSeek)

        val volHint = makeText("", 11.5f, WcColors.SUN, true)
        volHint.setLineSpacing(0f, 1.3f)
        volHint.layoutParams = lpMatch().apply { topMargin = dp(2) }
        root.addView(volHint)
        root.addView(
            makeText(
                "이 슬라이더는 폰의 알람 볼륨을 직접 바꿔요. 옆면 볼륨 버튼으로 조절해도 여기에 바로 반영돼요.",
                11.5f, WcColors.DIM, false
            ).apply { setLineSpacing(0f, 1.3f) },
            lpMatch().apply { topMargin = dp(2) }
        )

        alarmVolumeSeek = volSeek
        alarmVolumeValue = volVal
        alarmVolumeHint = volHint
        alarmVolumeApplyFailed = false
        val volCtrl = alarmVolumeController
        volSeek.max = AlarmVolumeLogic.sanitizeMax(volCtrl.maxIndex())
        volSeek.progress = AlarmVolumeLogic.clampIndex(volCtrl.currentIndex(), volSeek.max)
        volSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val max = volSeek.max
                val idx = AlarmVolumeLogic.clampIndex(progress, max)
                if (fromUser) {
                    // 시스템 알람 볼륨에 즉시 반영 — 재생 중인 미리듣기(USAGE_ALARM)에도 바로 적용됩니다.
                    alarmVolumeApplyFailed = !volCtrl.setIndex(idx)
                }
                updateAlarmVolumeLabels(idx, max)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (alarmVolumeApplyFailed) {
                    alarmVolumeApplyFailed = false
                    toast("이 폰에서는 알람 볼륨을 바꿀 수 없어요. 방해금지 모드 · 소리 설정을 확인해 주세요.")
                }
                syncAlarmVolumeUi()
            }
        })
        syncAlarmVolumeUi()
        startAlarmVolumeSyncTicker()

        val previewRow = LinearLayout(this)
        previewRow.orientation = LinearLayout.HORIZONTAL
        previewRow.layoutParams = lpMatch().apply { topMargin = dp(8) }
        previewRow.addView(
            makeActionButton(if (commutePreviewing) "■ 미리듣기 중지" else "▶ 미리듣기", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) {
                toggleCommutePreview()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val restoreSound = makeActionButton("기본 알람음으로 복원", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) {
            stopCommutePreview()
            val cur = prefs().commuteAlarmSettings()
            val updated = CommuteAlarmSoundPolicy.withSound(cur, CommuteAlarmSoundPolicy.MODE_DEFAULT, "", CommuteAlarmSoundPolicy.DEFAULT_TITLE)
            prefs().saveCommuteAlarmSettings(updated)
            toast("알람음을 기본 알람음으로 되돌렸어요.")
            rerenderSettings()
        }
        val rsLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        rsLp.marginStart = dp(8)
        previewRow.addView(restoreSound, rsLp)
        root.addView(previewRow)

        val pickRow = LinearLayout(this)
        pickRow.orientation = LinearLayout.HORIZONTAL
        pickRow.layoutParams = lpMatch().apply { topMargin = dp(8) }
        pickRow.addView(
            makeActionButton("🎵 시스템 알람음·벨소리", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) { launchRingtonePicker() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val musicBtn = makeActionButton("📁 폰의 음악 파일", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) {
            stopCommutePreview()
            try {
                alarmMusicPicker.launch(arrayOf("audio/*"))
            } catch (e: Exception) {
                toast("음악 파일 선택 화면을 열 수 없어요.")
            }
        }
        val mLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        mLp.marginStart = dp(8)
        pickRow.addView(musicBtn, mLp)
        root.addView(pickRow)

        // v1.3.9: 시스템 선택창을 거치지 않고도 폰의 기본 벨소리(예: 負けないで 벨소리)를 바로 고를 수 있게 합니다.
        root.addView(
            makeActionButton("🎵 기본 벨소리로 설정", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) { selectDefaultRingtone() },
            lpMatch().apply { topMargin = dp(8) }
        )

        val silentActive = CommuteAlarmSoundPolicy.effectiveMode(settings) == CommuteAlarmSoundPolicy.MODE_SILENT
        val silentBtn = makeActionButton(
            if (silentActive) "🔇 무음 (진동만) ✓" else "🔇 무음 (진동만)",
            if (silentActive) Color.WHITE else WcColors.NAVY,
            if (silentActive) WcColors.NAVY else WcColors.WHITE,
            WcColors.NAVY
        ) {
            stopCommutePreview()
            val cur = prefs().commuteAlarmSettings()
            val updated = CommuteAlarmSoundPolicy.withSound(cur, CommuteAlarmSoundPolicy.MODE_SILENT, "", CommuteAlarmSoundPolicy.SILENT_TITLE)
            prefs().saveCommuteAlarmSettings(updated)
            toast("알람음을 무음(진동만)으로 설정했어요.")
            rerenderSettings()
        }
        root.addView(silentBtn, lpMatch().apply { topMargin = dp(8) })
        root.addView(
            makeText(
                "선택한 음악 파일은 폰 안에서만 읽어요(영구 읽기 권한). 파일이 삭제되거나 읽을 수 없으면 기본 알람음 → 기본 벨소리 → 앱 내장 알람음 순서로 자동으로 대신 재생해 알람을 놓치지 않아요.",
                11.5f, WcColors.DIM, false
            ).apply { setLineSpacing(0f, 1.3f) },
            lpMatch().apply { topMargin = dp(4) }
        )

        val vibRow = LinearLayout(this)
        vibRow.orientation = LinearLayout.HORIZONTAL
        vibRow.gravity = Gravity.CENTER_VERTICAL
        vibRow.layoutParams = lpMatch().apply { topMargin = dp(10) }
        vibRow.addView(
            makeText("진동도 함께 울리기", 14f, WcColors.TEXT, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val vibSw = SwitchCompat(this)
        vibSw.isChecked = settings.vibrate
        applyClearSwitchColors(vibSw)
        vibSw.setOnCheckedChangeListener { _, checked ->
            val cur = prefs().commuteAlarmSettings().copy(vibrate = checked)
            prefs().saveCommuteAlarmSettings(cur)
            toast(if (checked) "알람 진동을 켰어요." else "알람 진동을 껐어요.")
        }
        vibRow.addView(vibSw)
        root.addView(vibRow)
    }

    private fun launchRingtonePicker() {
        stopCommutePreview()
        try {
            val cur = prefs().commuteAlarmSettings()
            // v1.3.9: TYPE_ALARM|TYPE_RINGTONE 에서 선택창의 "기본" 항목은 "기본 벨소리"(기본 벨소리 URI)입니다.
            // - 기본 URI 는 화면 라벨과 같은 기본 벨소리 URI 를 보냅니다(예전에는 alarm_alert 를 보내 라벨/값이 어긋났습니다).
            // - 현재 고른 소리를 선택창이 알아볼 수 있는 URI 로 넘겨 해당 항목에 체크가 되게 합니다.
            val defaultUri = Uri.parse(CommuteAlarmSoundPolicy.DEFAULT_RINGTONE_URI)
            val existing = pickerExistingUri(cur)
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE)
                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "출근 알람음 선택")
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, defaultUri)
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing)
            }
            ringtonePickerLauncher.launch(intent)
        } catch (e: Exception) {
            toast("알람음 선택 화면을 열 수 없어요. 폰의 음악 파일 선택을 이용해 주세요.")
        }
    }

    /** 현재 설정을 시스템 선택창이 체크 표시할 수 있는 URI 로 돌려줍니다. */
    private fun pickerExistingUri(settings: CommuteAlarmSettings): Uri? {
        val defaultRingtone = try {
            Uri.parse(CommuteAlarmSoundPolicy.DEFAULT_RINGTONE_URI)
        } catch (e: Exception) {
            null
        }
        return when (CommuteAlarmSoundPolicy.effectiveMode(settings)) {
            CommuteAlarmSoundPolicy.MODE_SILENT -> null
            CommuteAlarmSoundPolicy.MODE_CUSTOM -> {
                val raw = settings.soundUri.trim()
                if (raw.isEmpty()) {
                    defaultRingtone
                } else {
                    val kind = CommuteAlarmSoundPolicy.defaultSoundKind(raw)
                    val value = when {
                        kind != null -> CommuteAlarmSoundPolicy.canonicalUri(raw)
                        else -> CommuteAlarmSoundPolicy.mediaUriFromDocumentUri(raw) ?: raw
                    }
                    try {
                        Uri.parse(value)
                    } catch (e: Exception) {
                        defaultRingtone
                    }
                }
            }
            else -> try {
                Uri.parse(CommuteAlarmSoundPolicy.DEFAULT_ALARM_URI)
            } catch (e: Exception) {
                defaultRingtone
            }
        }
    }

    private fun extractPickedRingtoneUri(data: Intent?): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        }
    }

    private fun onRingtonePicked(data: Intent?) {
        val picked = extractPickedRingtoneUri(data)
        val cur = prefs().commuteAlarmSettings()
        // v1.3.9: 기본 벨소리 · 기본 알림음 상징 URI, 기본 알람음 URI, 일반 URI, null 을 모두 구분해 저장합니다.
        val updated = CommuteAlarmSoundPolicy.applyPickedUri(
            settings = cur,
            pickedUri = picked?.toString(),
            actualTitleOf = { kind -> actualDefaultSoundTitle(kind) },
            trackTitleOf = { uriString -> ringtoneTitleOf(uriString) }
        )
        prefs().saveCommuteAlarmSettings(updated)
        stopCommutePreview()
        toast("알람음을 '${CommuteAlarmSoundPolicy.displayTitle(prefs().commuteAlarmSettings())}'(으)로 설정했어요.")
        rerenderSettings()
    }

    /** 시스템 기본 소리 종류의 실제 곡명(예: 기본 벨소리의 "負けないで 벨소리"). */
    private fun actualDefaultSoundTitle(kind: CommuteAlarmSoundPolicy.DefaultSoundKind): String? {
        return try {
            val actual = RingtoneManager.getActualDefaultRingtoneUri(this, defaultRingtoneType(kind)) ?: return null
            RingtoneManager.getRingtone(this, actual)?.getTitle(this)
        } catch (e: Exception) {
            null
        }
    }

    private fun ringtoneTitleOf(uriString: String): String? {
        return try {
            RingtoneManager.getRingtone(this, Uri.parse(uriString))?.getTitle(this)
        } catch (e: Exception) {
            null
        }
    }

    /** v1.3.9: 선택창 없이 폰의 기본 벨소리를 알람음으로 설정합니다. */
    private fun selectDefaultRingtone() {
        stopCommutePreview()
        val cur = prefs().commuteAlarmSettings()
        val kind = CommuteAlarmSoundPolicy.DefaultSoundKind.RINGTONE
        val title = CommuteAlarmSoundPolicy.defaultSoundTitle(kind, actualDefaultSoundTitle(kind))
        val updated = CommuteAlarmSoundPolicy.withSound(
            cur,
            CommuteAlarmSoundPolicy.MODE_CUSTOM,
            CommuteAlarmSoundPolicy.DEFAULT_RINGTONE_URI,
            title
        )
        prefs().saveCommuteAlarmSettings(updated)
        toast("알람음을 '${CommuteAlarmSoundPolicy.displayTitle(prefs().commuteAlarmSettings())}'(으)로 설정했어요.")
        rerenderSettings()
    }

    private fun onAlarmMusicPicked(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
            // 문서 제공자가 영구 권한을 주지 않아도 이번 세션 재생은 시도합니다.
        }
        val name = displayNameOf(uri) ?: CommuteAlarmSoundPolicy.titleFromUri(uri.toString())
        val cur = prefs().commuteAlarmSettings()
        val updated = CommuteAlarmSoundPolicy.withSound(cur, CommuteAlarmSoundPolicy.MODE_CUSTOM, uri.toString(), name)
        prefs().saveCommuteAlarmSettings(updated)
        stopCommutePreview()
        toast("알람음으로 '${CommuteAlarmSoundPolicy.displayTitle(prefs().commuteAlarmSettings())}'을(를) 선택했어요.")
        rerenderSettings()
    }

    private fun toggleCommutePreview() {
        if (commutePreviewing) {
            stopCommutePreview()
            rerenderSettings()
            return
        }
        val settings = prefs().commuteAlarmSettings()
        if (CommuteAlarmSoundPolicy.isSilent(settings)) {
            toast("무음(진동만) 모드라 미리 들을 소리가 없어요.")
            return
        }
        val player = CommuteAlarmSoundPlayer(this)
        val out = player.start(settings, vibrate = false)
        if (out.source == CommuteAlarmSoundPolicy.Source.SILENT) {
            player.stop()
            toast("소리를 재생하지 못했어요. 알람음 설정을 확인해 주세요.")
            return
        }
        commutePreviewPlayer = player
        commutePreviewing = true
        // v1.2.9: 실제로 대신 재생된 소리(기본 알람음 / 기본 벨소리 / 앱 내장 알람음)를 짧게 안내합니다.
        CommuteAlarmSoundPolicy.fallbackNotice(settings, out)?.let { toast(it) }
        rerenderSettings()
    }

    /**
     * v1.2.9: 알람 ON/OFF 스위치가 한눈에 구분되도록 상태별 색을 지정합니다.
     *  - 켜짐: 남색 트랙 + 흰 손잡이 / 꺼짐: 연회색 트랙 + 회청색 손잡이.
     */
    private fun applyClearSwitchColors(sw: SwitchCompat) {
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(states, intArrayOf(WcColors.WHITE, WcColors.DIM))
        sw.trackTintList = ColorStateList(states, intArrayOf(WcColors.NAVY, WcColors.BORDER))
    }

    private fun stopCommutePreview() {
        val player = commutePreviewPlayer
        commutePreviewPlayer = null
        commutePreviewing = false
        if (player != null) {
            try {
                player.stop()
            } catch (_: Exception) {
            }
        }
    }

    // ── v1.0.0: 인앱 알람 소리 크기 슬라이더 (시스템 STREAM_ALARM 볼륨 연동) ──

    /** 현재 시스템 알람 볼륨을 읽어 슬라이더 · % 표시 · 안내 문구를 맞춥니다. */
    private fun syncAlarmVolumeUi() {
        val seek = alarmVolumeSeek ?: return
        val max = AlarmVolumeLogic.sanitizeMax(alarmVolumeController.maxIndex())
        val index = AlarmVolumeLogic.clampIndex(alarmVolumeController.currentIndex(), max)
        if (seek.max != max) seek.max = max
        if (seek.progress != index) seek.progress = index
        updateAlarmVolumeLabels(index, max)
    }

    /** 슬라이더 오른쪽 % 표시와 아래 안내 문구를 갱신합니다. */
    private fun updateAlarmVolumeLabels(index: Int, maxIndex: Int) {
        val percent = AlarmVolumeLogic.percentOf(index, maxIndex)
        alarmVolumeValue?.let {
            it.text = AlarmVolumeLogic.percentLabel(percent)
            it.setTextColor(if (percent <= 0) WcColors.SUN else WcColors.NAVY)
        }
        val hintTv = alarmVolumeHint ?: return
        val silentMode = CommuteAlarmSoundPolicy.effectiveMode(prefs().commuteAlarmSettings()) == CommuteAlarmSoundPolicy.MODE_SILENT
        val hint = AlarmVolumeLogic.hintText(index, maxIndex, silentMode)
        hintTv.text = hint
        hintTv.visibility = if (hint.isBlank()) View.GONE else View.VISIBLE
    }

    /** 설정 시트가 열려 있는 동안 일정 간격으로 시스템 알람 볼륨을 다시 읽어 슬라이더를 맞춥니다. */
    private fun startAlarmVolumeSyncTicker() {
        alarmVolumeHandler.removeCallbacks(alarmVolumeSyncTicker)
        alarmVolumeHandler.postDelayed(alarmVolumeSyncTicker, ALARM_VOLUME_TICK_MS)
    }

    private fun stopAlarmVolumeSyncTicker() {
        alarmVolumeHandler.removeCallbacks(alarmVolumeSyncTicker)
        alarmVolumeHandler.removeCallbacks(alarmVolumeSyncOnce)
    }

    /** 볼륨 버튼이 처리된 직후(시스템 반영 뒤) 슬라이더를 한 번 맞춥니다. */
    private fun scheduleAlarmVolumeSync() {
        alarmVolumeHandler.removeCallbacks(alarmVolumeSyncOnce)
        alarmVolumeHandler.postDelayed(alarmVolumeSyncOnce, ALARM_VOLUME_SYNC_DELAY_MS)
    }

    /**
     * v1.0.0: 설정 시트(다이얼로그 창)에서 옆면 볼륨 버튼을 누르면 미디어가 아니라
     * 시스템 알람 볼륨을 한 단계 올리거나 내립니다. 다른 키는 그대로 통과시킵니다.
     */
    private fun onSettingsSheetVolumeKey(keyCode: Int, event: KeyEvent?): Boolean {
        val step = AlarmVolumeLogic.volumeKeyStep(keyCode)
        if (step == 0) return false
        if (event?.action == KeyEvent.ACTION_DOWN) {
            alarmVolumeController.adjustBy(step)
            scheduleAlarmVolumeSync()
        }
        return true
    }

    private fun rerenderSettings() {
        val d = settingsDialogRef
        val r = settingsRootRef
        if (d != null && r != null && d.isShowing) renderSettingsContent(d, r)
    }

    private fun onBackgroundPhotoPicked(uri: Uri) {
        if (CalendarBackgrounds.savePhotoFromUri(this, uri)) {
            prefs().bgMode = BackgroundSettings.MODE_PHOTO
            prefs().bgOpacity = BackgroundSettings.PHOTO_DEFAULT_OPACITY
            applyCalendarBackground()
            updateWidgets()
            toast("달력 배경 사진을 저장했어요. (투명도 ${BackgroundSettings.PHOTO_DEFAULT_OPACITY}%)")
        } else {
            toast("사진을 불러오지 못했어요. 다른 사진으로 다시 시도해 주세요.")
        }
        rerenderSettings()
    }

    // ── v1.2.7 피드백 · 개선 건의 (무료 · 무서버 · GitHub Issues + 카톡용 복사) ──

    private fun deviceInfoText(): String = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"

    private fun showFeedbackSheet() {
        val (dialog, root) = newSheet(false)
        renderFeedbackContent(dialog, root)
        dialog.show()
    }

    private fun renderFeedbackContent(dialog: BottomSheetDialog, root: LinearLayout) {
        root.removeAllViews()
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(
            makeText("💬 피드백 · 개선 건의", 20f, WcColors.TEXT, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val close = makeText("✕", 18f, WcColors.TEXT, true)
        close.gravity = Gravity.CENTER
        close.background = bgRounded(WcColors.PANEL, 999f)
        close.setOnClickListener { dialog.dismiss() }
        head.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        root.addView(head, lpMatch())

        root.addView(
            makePanelText(
                "불편한 점이나 추가됐으면 하는 기능을 자유롭게 적어 주세요!\nGitHub 계정이 있으면 「GitHub로 보내기」로 Issues를 바로 열 수 있고, 없으면 「카톡용 복사」로 맥스님께 붙여넣어 보내면 돼요.",
                dp(10)
            )
        )

        val chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        chipRow.layoutParams = lpMatch().apply { topMargin = dp(12) }
        for (cat in FeedbackHelper.CATEGORIES) {
            val active = cat == feedbackCategory
            val c = makeText(cat, 13f, if (active) Color.WHITE else WcColors.TEXT, true)
            c.gravity = Gravity.CENTER
            c.isSingleLine = true
            c.setPadding(dp(4), dp(10), dp(4), dp(10))
            c.background = if (active) bgRounded(WcColors.NAVY, 12f) else bgRounded(WcColors.PANEL, 12f, WcColors.BORDER, 1f)
            c.setOnClickListener {
                feedbackDraft = inputRef?.text?.toString().orEmpty()
                feedbackCategory = cat
                renderFeedbackContent(dialog, root)
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (chipRow.childCount > 0) lp.marginStart = dp(6)
            chipRow.addView(c, lp)
        }
        root.addView(chipRow)

        val input = EditText(this)
        inputRef = input
        input.hint = "불편한 점이나 추가됐으면 하는 기능을 자유롭게 적어 주세요!"
        input.setText(feedbackDraft)
        input.textSize = 15f
        input.minLines = 4
        input.maxLines = 8
        input.gravity = Gravity.TOP or Gravity.START
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        input.setTextColor(WcColors.TEXT)
        input.setHintTextColor(WcColors.DIM)
        input.background = bgRounded(WcColors.PANEL, 16f, WcColors.BORDER, 1f)
        input.setPadding(dp(12), dp(12), dp(12), dp(12))
        root.addView(input, lpMatch().apply { topMargin = dp(10) })

        root.addView(
            makeText(
                "앱 버전(v${BuildConfig.VERSION_NAME})과 기기/OS(${deviceInfoText()})만 자동으로 함께 적혀요. 개인 일정 · 동료 이름 · 메모 내용은 절대 첨부되지 않아요.",
                11.5f, WcColors.DIM, false
            ).apply { setLineSpacing(0f, 1.3f) },
            lpMatch().apply { topMargin = dp(8) }
        )

        root.addView(
            makeActionButton("GitHub로 보내기", Color.WHITE, WcColors.NAVY) {
                feedbackDraft = input.text.toString()
                val payload = FeedbackHelper.build(feedbackCategory, feedbackDraft, "v${BuildConfig.VERSION_NAME}", deviceInfoText())
                if (payload == null) {
                    toast("내용을 먼저 입력해 주세요.")
                } else {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(payload.gitHubUrl)))
                        dialog.dismiss()
                    } catch (e: Exception) {
                        copyToClipboard(payload.clipboardText)
                        toast("브라우저를 열 수 없어 카톡용 문구로 복사했어요.")
                    }
                }
            },
            lpMatch().apply { topMargin = dp(12) }
        )

        root.addView(
            makeActionButton("카톡용 복사", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) {
                feedbackDraft = input.text.toString()
                val payload = FeedbackHelper.build(feedbackCategory, feedbackDraft, "v${BuildConfig.VERSION_NAME}", deviceInfoText())
                if (payload == null) {
                    toast("내용을 먼저 입력해 주세요.")
                } else {
                    copyToClipboard(payload.clipboardText)
                    toast("복사했어요! 맥스님께 카톡으로 붙여넣어 보내 주세요.")
                    dialog.dismiss()
                }
            },
            lpMatch().apply { topMargin = dp(8) }
        )
    }

    private var inputRef: EditText? = null

    private fun copyToClipboard(text: String) {
        try {
            val cm = getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("근무 달력 피드백", text))
        } catch (e: Exception) {
            toast("복사하지 못했어요.")
        }
    }

    // ── v1.2.4 버전 · 업데이트 내역 / 인앱 자동 업데이트 ──

    private fun buildChangelogCard(entry: ChangelogEntry): LinearLayout {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(12), dp(10), dp(12), dp(10))
        val isCurrent = entry.version == BuildConfig.VERSION_NAME
        card.background = bgRounded(
            if (isCurrent) 0xFFEAF2FF.toInt() else WcColors.PANEL,
            14f,
            if (isCurrent) WcColors.NAVY else null,
            if (isCurrent) 1.5f else 0f
        )
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(makeText("v${entry.version}", 15f, WcColors.TEXT, true))
        val dateLp = lpWrap()
        dateLp.marginStart = dp(8)
        head.addView(makeText(entry.date, 12.5f, WcColors.DIM, true), dateLp)
        if (isCurrent) {
            val badge = makeText("현재 버전", 11f, Color.WHITE, true)
            badge.setPadding(dp(7), dp(2), dp(7), dp(2))
            badge.background = bgRounded(WcColors.NAVY, 8f)
            val badgeLp = lpWrap()
            badgeLp.marginStart = dp(8)
            head.addView(badge, badgeLp)
        }
        card.addView(head, lpMatch())
        card.addView(makeText(entry.title, 13.5f, WcColors.TEXT, true), lpMatch().apply { topMargin = dp(4) })
        for (item in entry.items) {
            card.addView(makeText("• $item", 12.5f, WcColors.DIM, false), lpMatch().apply { topMargin = dp(3) })
        }
        return card
    }

    private fun checkForAppUpdate() {
        if (updateCheckInProgress) return
        updateCheckInProgress = true
        toast("업데이트 확인 중…")
        Thread {
            try {
                val release = AppUpdater.fetchLatestRelease()
                runOnUiThread {
                    updateCheckInProgress = false
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (release == null) {
                        showSimpleAlert("업데이트 확인", "릴리즈 정보를 읽을 수 없어요.")
                    } else if (!AppUpdater.isNewerVersion(release.version, BuildConfig.VERSION_NAME)) {
                        showSimpleAlert("최신 버전이에요!", AppUpdater.buildUpToDateMessage())
                    } else {
                        showUpdateAvailableDialog(release)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    updateCheckInProgress = false
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    showSimpleAlert(
                        "업데이트 확인 실패",
                        "최신 버전 정보를 가져오지 못했어요. 인터넷 연결을 확인하고 잠시 후 다시 시도해 주세요.\n(${e.message ?: e.javaClass.simpleName})"
                    )
                }
            }
        }.start()
    }

    private fun showSimpleAlert(title: String, message: String) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("확인", null)
            .showTracked()
    }

    private fun showUpdateAvailableDialog(rel: AppUpdater.ReleaseInfo) {
        if (isFinishing || isDestroyed) return
        val builder = AlertDialog.Builder(this)
            .setTitle("새 버전 v${rel.version}")
            .setMessage(AppUpdater.buildUpdateMessage(rel))
            .setNegativeButton("나중에", null)
        if (rel.apkUrl != null) {
            builder.setPositiveButton("지금 업데이트") { _, _ -> startApkDownload(rel) }
        } else {
            builder.setPositiveButton("릴리즈 페이지 열기") { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdater.RELEASES_PAGE)))
                } catch (e: Exception) {
                    toast("브라우저를 열 수 없어요.")
                }
            }
        }
        builder.showTracked()
    }

    private fun startApkDownload(rel: AppUpdater.ReleaseInfo) {
        val url = rel.apkUrl ?: return
        if (isFinishing || isDestroyed) return
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(16), dp(22), dp(4))
        val label = makeText("새 버전 v${rel.version} 다운로드 중… 0%", 14f, WcColors.TEXT, true)
        box.addView(label, lpMatch())
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = 100
        bar.progress = 0
        bar.layoutParams = lpMatch().apply { topMargin = dp(12) }
        box.addView(bar)
        val dlg = AlertDialog.Builder(this)
            .setTitle("앱 업데이트")
            .setView(box)
            .setCancelable(false)
            .create()
        trackAlertDialog(dlg)
        dlg.show()
        Thread {
            try {
                val file = AppUpdater.downloadApk(this, url) { pct ->
                    runOnUiThread {
                        if (dlg.isShowing) {
                            bar.progress = pct
                            label.text = "새 버전 v${rel.version} 다운로드 중… $pct%"
                        }
                    }
                }
                runOnUiThread {
                    if (dlg.isShowing) dlg.dismiss()
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    installDownloadedApk(file)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (dlg.isShowing) dlg.dismiss()
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    showSimpleAlert(
                        "다운로드 실패",
                        "업데이트 파일을 내려받지 못했어요. 인터넷 연결을 확인하고 다시 시도해 주세요.\n(${e.message ?: e.javaClass.simpleName})"
                    )
                }
            }
        }.start()
    }

    private fun installDownloadedApk(file: File) {
        if (!file.exists() || file.length() <= 0L) {
            showSimpleAlert("설치할 파일이 없어요", "업데이트 파일을 다시 내려받아 주세요.")
            return
        }
        if (!AppUpdater.canInstallPackages(this)) {
            pendingInstallApk = file
            AlertDialog.Builder(this)
                .setTitle("'알 수 없는 앱 설치' 권한이 필요해요")
                .setMessage("이 앱이 내려받은 업데이트 APK를 설치하려면 설정에서 '알 수 없는 앱 설치'를 이 앱에 대해 허용해 주세요.\n허용한 뒤 이 화면으로 돌아오면 설치 창이 자동으로 열려요.")
                .setNegativeButton("취소", null)
                .setPositiveButton("설정 열기") { _, _ ->
                    AppUpdater.openInstallPermissionSettings(this)
                }
                .showTracked()
        } else {
            pendingInstallApk = null
            try {
                AppUpdater.installApk(this, file)
            } catch (e: Exception) {
                showSimpleAlert(
                    "설치 화면을 열 수 없어요",
                    "APK 파일은 내려받았지만 시스템 설치 화면을 열지 못했어요.\n(${e.message ?: e.javaClass.simpleName})"
                )
            }
        }
    }

    // ── 엑셀/JSON 가져오기 (파일 선택 · 링크 붙여넣기 · 공유 시트) ──

    /** 하단 ↑ 업로드 버튼 → [파일 선택] / [링크 붙여넣기] 선택 시트 */
    private fun showImportSheet() {
        val (dialog, root) = createSheet()
        root.addView(makeText("가져오기", 18f, WcColors.TEXT, true))
        root.addView(
            makePanelText(
                "엑셀 파일(.xlsx)이나 JSON 파일을 고르거나, 공유된 엑셀 링크(URL)를 붙여넣어 근무표를 반영할 수 있어요.\n" +
                    "파일에 들어 있는 날짜만 업데이트하고 다른 날짜·직접 수정한 날(특근·연차·병가)은 그대로 둬요.",
                dp(10)
            )
        )
        root.addView(
            makeActionButton("📁  파일 선택 (.xlsx / .json)", WcColors.WHITE, WcColors.NAVY, WcColors.NAVY) {
                dialog.dismiss()
                filePicker.launch(arrayOf("*/*"))
            },
            lpMatch().apply { topMargin = dp(12) }
        )
        root.addView(
            makeActionButton("🔗  링크 붙여넣기로 가져오기", WcColors.NAVY, WcColors.WHITE, WcColors.NAVY) {
                dialog.dismiss()
                showUrlImportDialog()
            },
            lpMatch().apply { topMargin = dp(8) }
        )
        val last = prefs().lastExcelUrl
        if (last.isNotBlank()) {
            root.addView(
                makeText("최근 사용한 링크: $last", 11.5f, WcColors.DIM, false),
                lpMatch().apply { topMargin = dp(10) }
            )
        }
        root.addView(
            makeText("엑셀·쉐어포인트·카카오톡·내 파일에서 파일을 공유할 때 목록에 뜨는 '근무 달력'으로 보내도 바로 반영돼요.", 12f, WcColors.DIM, false),
            lpMatch().apply { topMargin = dp(10) }
        )
        dialog.show()
    }

    /** 링크 붙여넣기 입력창 (최근 사용한 링크를 미리 채워 둔다) */
    private fun showUrlImportDialog() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(22), dp(8), dp(22), 0)
        root.addView(
            makeText(
                "공개된 엑셀(.xlsx)·JSON 링크를 붙여넣으면 내려받아 바로 반영해요.\n" +
                    "구글 시트 링크는 엑셀 내보내기 주소로 자동 변환해요.\n" +
                    "회사 로그인(쉐어포인트 등)이 필요한 링크는 직접 받을 수 없어요.",
                13f, WcColors.DIM, false
            )
        )
        val edit = EditText(this)
        edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        edit.hint = "https://... (.xlsx 링크)"
        edit.setText(prefs().lastExcelUrl)
        edit.setSelection(edit.text.length)
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        edit.setTextColor(WcColors.TEXT)
        root.addView(edit, lpMatch().apply { topMargin = dp(10) })
        AlertDialog.Builder(this)
            .setTitle("링크 붙여넣기로 가져오기")
            .setView(root)
            .setNegativeButton("취소", null)
            .setPositiveButton("가져오기") { _, _ ->
                val url = edit.text.toString().trim()
                if (url.isBlank()) toast("링크를 붙여넣어 주세요.")
                else importFromUrl(url)
            }
            .showTracked()
    }

    /** 백그라운드에서 링크 다운로드 → 엑셀/JSON 파싱 → 저장소 병합 → UI·위젯 갱신 */
    private fun importFromUrl(rawUrl: String) {
        val targetUrl = ImportLinkResolver.resolve(rawUrl)
        if (targetUrl == null) {
            showInfoDialog("링크 가져오기", "http:// 또는 https:// 로 시작하는 링크를 붙여넣어 주세요.")
            return
        }
        toast("링크에서 가져오는 중…")
        Thread {
            try {
                val payload = ImportDownloader.download(targetUrl)
                val ct = payload.contentType.lowercase(Locale.US)
                if (ImportDownloader.looksLikeZip(payload.bytes) || ct.contains("spreadsheetml")) {
                    // v1.3.4: WorkbookParse(내 행을 찾았는지 · 명단 후보 포함) 그대로 받기
                    val outcome = excelImporter.import(this, ByteArrayInputStream(payload.bytes))
                    if (outcome.days.isEmpty()) {
                        runOnUiThread {
                            showInfoDialog(
                                "링크 가져오기",
                                "링크에서 받은 엑셀에서 날짜 시트(YY-MM-DD)를 찾지 못했어요.\n데일리태스크 워크북인지 확인해 주세요."
                            )
                        }
                        return@Thread
                    }
                    prefs().lastExcelUrl = rawUrl.trim()
                    handleExcelOutcome(outcome, payload.bytes)
                } else if (ImportDownloader.looksLikeJson(payload.bytes)) {
                    val text = String(payload.bytes, Charsets.UTF_8)
                    val updates = ScheduleJsonImporter.parse(text)
                    if (updates.isEmpty()) {
                        runOnUiThread { showInfoDialog("링크 가져오기", "링크에서 받은 JSON에서 날짜 데이터를 찾지 못했어요.") }
                        return@Thread
                    }
                    prefs().lastExcelUrl = rawUrl.trim()
                    val result = repo.importDays(updates)
                    runOnUiThread { afterJsonImported(result) }
                } else {
                    runOnUiThread {
                        showInfoDialog(
                            "링크 가져오기",
                            "링크에서 엑셀(.xlsx)이나 JSON 파일을 찾지 못했어요.\n공개된 엑셀 파일 링크인지 확인해 주세요."
                        )
                    }
                }
            } catch (e: Exception) {
                val msg = e.message ?: "링크에서 파일을 가져오지 못했어요."
                runOnUiThread { showInfoDialog("링크 가져오기 실패", msg) }
            }
        }.start()
    }

    /** 공유 시트(ACTION_SEND) / 파일 열기(ACTION_VIEW)로 들어온 파일·링크 처리 */
    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                if (uri != null) {
                    val key = "uri:$uri"
                    if (key == shareHandledKey) return
                    shareHandledKey = key
                    handleSharedUri(uri)
                } else if (text.startsWith("http://", true) || text.startsWith("https://", true)) {
                    val key = "text:$text"
                    if (key == shareHandledKey) return
                    shareHandledKey = key
                    importFromUrl(text)
                }
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                val key = "view:$uri"
                if (key == shareHandledKey) return
                shareHandledKey = key
                handleSharedUri(uri)
            }
        }
    }

    private fun handleSharedUri(uri: Uri) {
        toast("공유된 파일을 반영하는 중…")
        Thread {
            try {
                val stream = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("공유된 파일을 열 수 없어요.")
                val bytes = stream.use { readLimitedBytes(it, MAX_IMPORT_BYTES) }
                if (bytes.isEmpty()) throw IllegalStateException("공유된 파일이 비어 있어요.")
                if (XlsxTaskParser.looksLikeZip(bytes)) {
                    // v1.3.4: WorkbookParse 그대로 받아 내 이름을 못 찾은 경우까지 처리
                    val outcome = excelImporter.import(this, ByteArrayInputStream(bytes))
                    if (outcome.days.isEmpty()) {
                        runOnUiThread {
                            showInfoDialog(
                                "공유 파일 가져오기",
                                "엑셀에서 날짜 시트(YY-MM-DD)를 찾지 못했어요.\n데일리태스크 워크북인지 확인해 주세요."
                            )
                        }
                        return@Thread
                    }
                    handleExcelOutcome(outcome, bytes)
                } else {
                    val text = String(bytes, Charsets.UTF_8)
                    val updates = ScheduleJsonImporter.parse(text)
                    if (updates.isEmpty()) {
                        runOnUiThread {
                            showInfoDialog(
                                "공유 파일 가져오기",
                                "공유된 파일에서 근무 달력 데이터를 찾지 못했어요.\n데일리태스크 엑셀(.xlsx)이나 JSON 파일을 공유해 주세요."
                            )
                        }
                        return@Thread
                    }
                    val result = repo.importDays(updates)
                    runOnUiThread { afterJsonImported(result) }
                }
            } catch (e: Exception) {
                val msg = e.message ?: "공유된 파일을 읽지 못했어요."
                runOnUiThread { showInfoDialog("공유 파일 가져오기 실패", msg) }
            }
        }.start()
    }

    private fun handlePickedFile(uri: Uri?) {
        if (uri == null) return
        val name = displayNameOf(uri) ?: "선택한 파일"
        val lower = name.lowercase(Locale.US)
        Thread {
            try {
                val stream = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("파일을 열 수 없어요.")
                val bytes = stream.use { readLimitedBytes(it, MAX_IMPORT_BYTES) }
                if (bytes.isEmpty()) {
                    runOnUiThread { showInfoDialog("가져오기 실패", "파일이 비어 있어요.") }
                    return@Thread
                }
                if (lower.endsWith(".xls") && !XlsxTaskParser.looksLikeZip(bytes)) {
                    runOnUiThread {
                        showInfoDialog(
                            "엑셀(.xlsx) 가져오기",
                            "구형 .xls 형식은 읽을 수 없어요.\n엑셀에서 .xlsx로 저장한 뒤 다시 골라 주세요."
                        )
                    }
                    return@Thread
                }
                if (XlsxTaskParser.looksLikeZip(bytes) || lower.endsWith(".xlsx")) {
                    // v1.3.4: WorkbookParse 그대로 받아 내 이름을 못 찾은 경우까지 처리
                    val outcome = excelImporter.import(this, ByteArrayInputStream(bytes))
                    if (outcome.days.isEmpty()) {
                        runOnUiThread {
                            showInfoDialog(
                                "엑셀(.xlsx) 가져오기",
                                "엑셀에서 날짜 시트(YY-MM-DD)를 찾지 못했어요.\n데일리태스크 워크북인지 확인해 주세요."
                            )
                        }
                        return@Thread
                    }
                    handleExcelOutcome(outcome, bytes)
                } else {
                    val text = String(bytes, Charsets.UTF_8)
                    val updates = ScheduleJsonImporter.parse(text)
                    if (updates.isEmpty()) {
                        runOnUiThread {
                            showInfoDialog(
                                "가져오기 실패",
                                "가져올 날짜 데이터를 찾지 못했어요.\n앱의 schedule.json 형식이나 Muse listShifts JSON인지 확인해 주세요."
                            )
                        }
                        return@Thread
                    }
                    val result = repo.importDays(updates)
                    runOnUiThread { afterJsonImported(result) }
                }
            } catch (e: Exception) {
                val msg = e.message ?: "파일을 읽지 못했어요."
                runOnUiThread {
                    AlertDialog.Builder(this)
                        .setTitle("가져오기 실패")
                        .setMessage(msg)
                        .setPositiveButton("확인", null)
                        .showTracked()
                }
            }
        }.start()
    }

    /**
     * v1.3.4: 엑셀 파싱 결과를 저장소에 병합합니다(백그라운드 스레드에서 호출).
     * 설정의 '내 이름'이 비어 있거나 엑셀 Name 칸에 그 이름이 없어 내 행을 못 찾은 경우,
     * 엑셀에 내 업무(type)가 하나도 안 들어와 그대로 병합하면 아무것도 바뀌지 않습니다(예전 '반영이 안 되네' 증상).
     * 그래서 명단에서 본인 이름을 고르는 다이얼로그를 띄워 설정에 저장한 뒤 바로 다시 반영합니다.
     */
    private fun handleExcelOutcome(outcome: XlsxTaskParser.WorkbookParse, bytes: ByteArray) {
        // v1.0.2: 엑셀을 가져올 때마다 얼리(E)를 뺀 이름 명단을 저장해 설정의 '내 이름' 선택 팝업에 씁니다.
        rememberRoster(outcome)
        if (outcome.matchedName == null) {
            runOnUiThread { showMyNamePicker(outcome, bytes) }
            return
        }
        val result = repo.importExcelDays(outcome.days)
        runOnUiThread { afterExcelImported(result) }
    }

    /** v1.0.2: 마지막으로 가져온 엑셀의 이름 명단(얼리 제외)과 얼리 이름 목록을 저장합니다. */
    private fun rememberRoster(outcome: XlsxTaskParser.WorkbookParse) {
        if (outcome.candidateNames.isEmpty() && outcome.earlyNames.isEmpty()) return
        val p = prefs()
        if (outcome.candidateNames.isNotEmpty()) {
            p.knownNames = NameRoster.sanitize(outcome.candidateNames, outcome.earlyNames)
        }
        p.earlyNames = NameRoster.sanitize(outcome.earlyNames)
    }

    /**
     * v1.0.2: 엑셀에서 내 이름을 못 찾았을 때 명단에서 고르는 팝업.
     * 직접 입력 칸 없이, 얼리(E) 근무자를 뺀 명단에서만 고릅니다.
     */
    private fun showMyNamePicker(outcome: XlsxTaskParser.WorkbookParse, bytes: ByteArray) {
        val current = outcome.requestedName
        val intro = if (current.isBlank()) {
            "엑셀에서 내 이름을 찾지 못했어요.\n명단에서 본인 이름을 고르면 설정에 저장하고 바로 반영합니다."
        } else {
            "'$current' 이름은 이 엑셀에 없어요.\n명단에서 본인 이름을 고르면 설정에 저장하고 바로 반영합니다."
        }
        val names = NameRoster.sanitize(outcome.candidateNames, outcome.earlyNames)
        if (names.isEmpty()) {
            showInfoDialog(
                "내 이름을 찾지 못했어요",
                "이 엑셀에서 고를 수 있는 이름을 찾지 못했어요.\n데일리태스크 엑셀(.xlsx)인지 확인해 주세요."
            )
            return
        }
        showRosterPicker(
            title = "내 이름을 찾지 못했어요",
            intro = intro + "\n얼리 근무자는 목록에서 빠졌어요.",
            names = names,
            onPicked = { picked -> savePickedNameAndReimport(picked, bytes) }
        )
    }

    /**
     * v1.0.2: 검색창 + 스크롤 명단만 있는 이름 선택 팝업 (직접 입력 없음).
     * 설정의 '내 이름'과 엑셀 가져오기 직후 이름 선택이 이 팝업을 함께 씁니다.
     */
    private fun showRosterPicker(title: String, intro: String, names: List<String>, onPicked: (String) -> Unit) {
        val pad = dp(20)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(6), pad, dp(4))
        }
        val introView = makeText(intro, 14f, WcColors.DIM)
        introView.setLineSpacing(dpF(3f), 1f)
        root.addView(introView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val search = EditText(this).apply {
            hint = "이름 검색 (예: 홍길동)"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            textSize = 15f
            setTextColor(WcColors.TEXT)
            setHintTextColor(WcColors.DIM)
        }
        root.addView(search, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
        val dm = resources.displayMetrics
        val screenDp = dm.heightPixels / dm.density
        val listHeightDp = minOf(320f, screenDp * 0.45f).toInt().coerceAtLeast(160)
        val listView = ListView(this).apply {
            dividerHeight = dp(1)
            setPadding(0, 0, 0, 0)
        }
        root.addView(listView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(listHeightDp)
        ).apply { topMargin = dp(4) })
        val emptyHint = makeText("검색 결과가 없어요. 다른 검색어로 찾아보세요.", 13f, WcColors.DIM)
        emptyHint.visibility = View.GONE
        root.addView(emptyHint, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        val dialog: AlertDialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(root)
            .setNegativeButton("취소", null)
            .showTracked()

        val filtered = ArrayList<String>(names)
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, filtered)
        listView.adapter = adapter
        listView.setOnItemClickListener { _, _, position, _ ->
            val picked = filtered.getOrNull(position) ?: return@setOnItemClickListener
            dialog.dismiss()
            onPicked(picked)
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val matches = NamePickerFilter.filter(names, s?.toString() ?: "")
                filtered.clear()
                filtered.addAll(matches)
                adapter.notifyDataSetChanged()
                emptyHint.visibility = if (matches.isEmpty()) View.VISIBLE else View.GONE
                listView.visibility = if (matches.isEmpty()) View.GONE else View.VISIBLE
            }
        })
    }

    /** v1.0.2: 고른 이름을 설정에 저장하고 엑셀을 곧바로 다시 파싱·병합합니다. */
    private fun savePickedNameAndReimport(picked: String, bytes: ByteArray) {
        prefs().myName = picked
        toast("내 이름을 '$picked'(으)로 저장했어요.")
        Thread {
            try {
                val again = excelImporter.import(this, ByteArrayInputStream(bytes))
                rememberRoster(again)
                if (again.matchedName == null) {
                    runOnUiThread {
                        toast("'$picked' 이름은 엑셀 명단에서 찾지 못했어요. 명단에 있는 이름 그대로 선택해 주세요.")
                        showMyNamePicker(again, bytes)
                    }
                    return@Thread
                }
                val result = repo.importExcelDays(again.days)
                runOnUiThread { afterExcelImported(result) }
            } catch (e: Exception) {
                val msg = e.message ?: "엑셀을 다시 읽지 못했어요."
                runOnUiThread { showInfoDialog("엑셀(.xlsx) 가져오기 실패", msg) }
            }
        }.start()
    }

    private fun afterExcelImported(result: WorkDataRepository.ExcelImportResult) {
        dataUpdatedAt = LocalTime.now()
        today = LocalDate.now()
        renderAll()
        updateWidgets()
        toast("엑셀 반영 완료 · ${result.days}일 (업무 ${result.taskCount}건 · 동료 ${result.coworkerCount}명)")
    }

    private fun afterJsonImported(result: WorkDataRepository.ImportResult) {
        dataUpdatedAt = LocalTime.now()
        today = LocalDate.now()
        renderAll()
        updateWidgets()
        toast("${result.updatedDays}일 일정을 불러왔어요. 파일에 없는 날짜는 그대로 둬요.")
    }

    private fun readLimitedBytes(input: InputStream, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw IllegalStateException("파일이 너무 커요 (최대 30MB).")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun displayNameOf(uri: Uri): String? {
        var name: String? = null
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = c.getString(idx)
                }
            }
        } catch (_: Exception) {
        }
        return name ?: uri.lastPathSegment
    }

    private fun showInfoDialog(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("확인", null)
            .showTracked()
    }

    companion object {
        private const val KEY_SHARE_KEY = "shareHandledKey"
        private const val MAX_IMPORT_BYTES = 30 * 1024 * 1024
        // v1.0.0: 알람 볼륨 슬라이더 동기화 주기 · 볼륨 버튼 반영 지연
        private const val ALARM_VOLUME_TICK_MS = 400L
        private const val ALARM_VOLUME_SYNC_DELAY_MS = 120L
    }
}

package com.taehyeon.workcalendar

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import android.widget.RemoteViews

/**
 * 홈 화면 위젯(5×5 목표, 4×4 기본에서 리사이즈 가능).
 * - WorkCalendarWidgetProvider가 Canvas로 그린 Bitmap을 ImageView에 넣어 표시합니다.
 * - 위젯 본체를 누르면 앱이 열리고, 오른쪽 위 ↻ 버튼을 누르면 새로고침합니다.
 * - 앱에서 일정을 수정하면 updateAllWidgets()로 즉시 갱신합니다.
 *
 * v1.2.5: 위젯을 늘리거나 줄일 때(onAppWidgetOptionsChanged 포함)마다
 *  - 각 위젯 id의 현재 옵션에서 실제 dp 크기를 읽어
 *  - 화면 방향(세로/가로)에 맞는 가로·세로 픽셀 비율 그대로 Bitmap을 다시 그립니다.
 *  - ImageView 는 fitCenter 라서 비율이 어긋나도 글자가 찌그러지지 않습니다.
 */
class WorkCalendarWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val appContext = context.applicationContext
        for (id in appWidgetIds) {
            updateWidget(appContext, appWidgetManager, id)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        // 방금 받은 새 옵션으로 즉시 그려 리사이즈 직후에도 딱 맞는 비율을 유지합니다.
        updateWidget(context.applicationContext, appWidgetManager, appWidgetId, newOptions)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_REFRESH) {
            performWidgetRefresh(context.applicationContext)
        }
    }

    companion object {
        private const val TAG = "WorkCalendarWidget"
        const val ACTION_WIDGET_REFRESH = "com.taehyeon.workcalendar.action.WIDGET_REFRESH"

        /** ↻ 버튼 공통 동작: 캘린더 동기화(또는 시드 보충) 후 위젯 3종을 모두 다시 그립니다. */
        fun performWidgetRefresh(appContext: Context) {
            try {
                val repo = WorkDataRepository.getInstance(appContext)
                repo.ensureLoaded()
                val prefs = UserPrefs.get(appContext)
                val ids = prefs.calendarIds()
                if (CalendarStore.hasPermission(appContext) && ids.isNotEmpty()) {
                    // 선택된 구글 캘린더 동기화 후 다시 그립니다.
                    val today = java.time.LocalDate.now()
                    val updates = CalendarStore.fetchShifts(
                        appContext,
                        ids,
                        CalendarSyncRange.from(today),
                        CalendarSyncRange.to(today)
                    )
                    val result = repo.applyCalendarSync(updates, prefs.overwriteEdited)
                    val stamp = WorkDataRepository.nowStamp()
                    val note = if (updates.isEmpty()) "가져온 근무 일정 없음" else result.summary()
                    prefs.lastCalendarSync = stamp
                    prefs.lastCalendarSyncNote = note
                    repo.setRefreshStatus(stamp, note)
                } else if (!prefs.seedCleared) {
                    repo.refreshFromSeed()
                }
            } catch (e: Exception) {
                Log.e(TAG, "위젯 새로고침 실패", e)
            }
            updateAllWidgets(appContext)
        }

        /** v1.2.7: 앱 데이터·메모·배경 변경 시 위젯 3종(월간 · 오늘 태스크 · 연차·병가)을 모두 갱신합니다. */
        fun updateAllWidgets(context: Context) {
            val appContext = context.applicationContext
            try {
                val mgr = AppWidgetManager.getInstance(appContext)
                val ids = mgr.getAppWidgetIds(
                    ComponentName(appContext, WorkCalendarWidgetProvider::class.java)
                )
                for (id in ids) updateWidget(appContext, mgr, id)
            } catch (e: Exception) {
                Log.e(TAG, "위젯 목록 조회 실패", e)
            }
            TodayTaskWidgetProvider.updateAll(appContext)
            LeaveWidgetProvider.updateAll(appContext)
        }

        fun updateWidget(
            context: Context,
            mgr: AppWidgetManager,
            appWidgetId: Int,
            newOptions: Bundle? = null
        ) {
            try {
                val repo = WorkDataRepository.getInstance(context)
                repo.ensureLoaded()

                val options = newOptions ?: mgr.getAppWidgetOptions(appWidgetId)
                val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
                val sizeDp = WidgetSizing.resolveDp(
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0),
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0),
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0),
                    portrait
                )
                val density = context.resources.displayMetrics.density
                val sizePx = WidgetSizing.toPixels(sizeDp.width, sizeDp.height, density)

                val bitmap = WidgetCalendarRenderer.render(context, repo, sizePx.width, sizePx.height)
                val views = RemoteViews(context.packageName, R.layout.widget_work_calendar)
                views.setImageViewBitmap(R.id.widget_calendar_image, bitmap)

                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

                // v1.3.1: 위젯을 누르면 열려 있던 시트를 닫고 오늘 월·오늘 포커스·스크롤 맨 위로 열립니다.
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    putExtra(CalendarEntryLogic.EXTRA_OPEN_TODAY_CALENDAR, true)
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                }
                views.setOnClickPendingIntent(
                    R.id.widget_calendar_image,
                    PendingIntent.getActivity(context, appWidgetId, openIntent, flags)
                )

                val refreshIntent = Intent(context, WorkCalendarWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_REFRESH
                    setPackage(context.packageName)
                }
                views.setOnClickPendingIntent(
                    R.id.widget_refresh_button,
                    PendingIntent.getBroadcast(context, appWidgetId + 10000, refreshIntent, flags)
                )

                mgr.updateAppWidget(appWidgetId, views)
            } catch (e: Exception) {
                // 위젯 갱신 중 예외가 런처 콜백으로 전파되지 않게 막습니다.
                Log.e(TAG, "위젯 갱신 실패", e)
            }
        }
    }
}

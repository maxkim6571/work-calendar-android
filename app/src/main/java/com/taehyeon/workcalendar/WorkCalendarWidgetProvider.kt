package com.taehyeon.workcalendar

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.RemoteViews

/**
 * 홈 화면 위젯(5×5 목표, 4×4 기본에서 리사이즈 가능).
 * - WorkCalendarWidgetProvider가 Canvas로 그린 Bitmap을 ImageView에 넣어 표시합니다.
 * - 위젯 본체를 누르면 앱이 열리고, 오른쪽 위 ↻ 버튼을 누르면 새로고침합니다.
 * - 앱에서 일정을 수정하면 updateAllWidgets()로 즉시 갱신합니다.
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
        updateWidget(context.applicationContext, appWidgetManager, appWidgetId)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_REFRESH) {
            val appContext = context.applicationContext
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
    }

    companion object {
        private const val TAG = "WorkCalendarWidget"
        const val ACTION_WIDGET_REFRESH = "com.taehyeon.workcalendar.action.WIDGET_REFRESH"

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
        }

        fun updateWidget(context: Context, mgr: AppWidgetManager, appWidgetId: Int) {
            try {
                val repo = WorkDataRepository.getInstance(context)
                repo.ensureLoaded()

                val options = mgr.getAppWidgetOptions(appWidgetId)
                val rawW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
                val rawH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
                val minW = if (rawW > 80) rawW else 250
                val minH = if (rawH > 80) rawH else 250
                val density = context.resources.displayMetrics.density
                val wPx = (minW * density).toInt().coerceIn(320, 1200)
                val hPx = (minH * density).toInt().coerceIn(320, 1200)

                val bitmap = WidgetCalendarRenderer.render(context, repo, wPx, hPx)
                val views = RemoteViews(context.packageName, R.layout.widget_work_calendar)
                views.setImageViewBitmap(R.id.widget_calendar_image, bitmap)

                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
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

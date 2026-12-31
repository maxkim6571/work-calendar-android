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
 * v1.2.7 홈 화면 위젯 「근무 달력 · 오늘 태스크」.
 * - 오늘 날짜·근무 배지 · 시간대별 업무 타임라인(현재 업무 하이라이트) · 당일 메모 1줄.
 * - WidgetSizing 으로 실제 위젯 픽셀 비율 그대로 Bitmap 을 그려 ImageView(fitCenter)에 넣습니다.
 * - 누르면 앱 열기, ↻ 버튼으로 새로고침.
 */
class TodayTaskWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val appContext = context.applicationContext
        for (id in appWidgetIds) updateWidget(appContext, appWidgetManager, id)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateWidget(context.applicationContext, appWidgetManager, appWidgetId, newOptions)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == WorkCalendarWidgetProvider.ACTION_WIDGET_REFRESH) {
            WorkCalendarWidgetProvider.performWidgetRefresh(context.applicationContext)
        }
    }

    companion object {
        private const val TAG = "TodayTaskWidget"

        fun updateAll(context: Context) {
            val appContext = context.applicationContext
            try {
                val mgr = AppWidgetManager.getInstance(appContext)
                val ids = mgr.getAppWidgetIds(ComponentName(appContext, TodayTaskWidgetProvider::class.java))
                for (id in ids) updateWidget(appContext, mgr, id)
            } catch (e: Exception) {
                Log.e(TAG, "위젯 목록 조회 실패", e)
            }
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

                val bitmap = TodayTaskWidgetRenderer.render(context, repo, sizePx.width, sizePx.height)
                val views = RemoteViews(context.packageName, R.layout.widget_today_task)
                views.setImageViewBitmap(R.id.widget_today_task_image, bitmap)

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
                    R.id.widget_today_task_image,
                    PendingIntent.getActivity(context, appWidgetId + 40000, openIntent, flags)
                )

                val refreshIntent = Intent(context, TodayTaskWidgetProvider::class.java).apply {
                    action = WorkCalendarWidgetProvider.ACTION_WIDGET_REFRESH
                    setPackage(context.packageName)
                }
                views.setOnClickPendingIntent(
                    R.id.widget_refresh_button,
                    PendingIntent.getBroadcast(context, appWidgetId + 20000, refreshIntent, flags)
                )

                mgr.updateAppWidget(appWidgetId, views)
            } catch (e: Exception) {
                Log.e(TAG, "위젯 갱신 실패", e)
            }
        }
    }
}

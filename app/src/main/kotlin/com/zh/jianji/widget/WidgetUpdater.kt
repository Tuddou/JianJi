package com.zh.jianji.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.zh.jianji.JianJiApplication
import com.zh.jianji.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.YearMonth

/**
 * 小部件刷新调度：所有实例共享一份快照，按各自宽度选择宽/窄布局后写回 RemoteViews。
 * 应用内连续变更（如批量设置预算）合并为一次重绘；异常只记日志，保留上一次渲染结果。
 */
object WidgetUpdater {
    private const val TAG = "WidgetUpdater"
    private const val DEBOUNCE_MS = 100L

    private val pending = Channel<Context>(Channel.CONFLATED)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        scope.launch {
            for (context in pending) {
                delay(DEBOUNCE_MS)
                runCatching { updateAll(context.applicationContext) }
                    .onFailure { Log.w(TAG, "widget refresh failed", it) }
            }
        }
    }

    /** 数据变化后调用：投递一次合并刷新请求，不阻塞调用方。 */
    fun requestUpdate(context: Context) {
        pending.trySend(context.applicationContext)
    }

    suspend fun updateAll(context: Context) {
        val appContext = context.applicationContext
        val app = appContext as? JianJiApplication ?: return
        val manager = AppWidgetManager.getInstance(appContext) ?: return
        val widgetIds = manager.getAppWidgetIds(
            ComponentName(appContext, MonthOverviewWidgetProvider::class.java)
        )
        if (widgetIds.isEmpty()) return
        val snapshot = MonthWidgetSnapshot.from(app.container.widgetRepository.loadMonth(YearMonth.now()))
        widgetIds.forEach { widgetId ->
            runCatching {
                val options = manager.getAppWidgetOptions(widgetId)
                val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)?.toFloat()
                val mode = WidgetLayoutMode.forWidth(minWidthDp)
                manager.updateAppWidget(widgetId, render(appContext, widgetId, snapshot, mode))
            }.onFailure { Log.w(TAG, "update widget $widgetId failed", it) }
        }
    }

    /**
     * 只做与主题/配置无关的操作（设文案、进度、显隐、点击、无障碍描述）。
     * 深色模式颜色由 values-night 资源在桌面重建 RemoteViews 时自动解析，这里不读取 uiMode、不动态设色。
     */
    internal fun render(
        context: Context,
        widgetId: Int,
        snapshot: MonthWidgetSnapshot,
        mode: WidgetLayoutMode
    ): RemoteViews {
        val layoutRes = if (mode == WidgetLayoutMode.WIDE) {
            R.layout.widget_month_wide
        } else {
            R.layout.widget_month_compact
        }
        val views = RemoteViews(context.packageName, layoutRes)
        views.setTextViewText(R.id.widget_month, snapshot.monthLabel)
        views.setTextViewText(R.id.widget_expense, snapshot.expenseText)
        views.setContentDescription(R.id.widget_root, snapshot.cardContentDescription)
        views.setOnClickPendingIntent(
            R.id.widget_root,
            WidgetNavigation.pendingIntent(context, widgetId, WidgetNavigation.DEST_STATS)
        )
        views.setOnClickPendingIntent(
            R.id.widget_add_button,
            WidgetNavigation.pendingIntent(context, widgetId, WidgetNavigation.DEST_HOME)
        )
        if (mode == WidgetLayoutMode.WIDE) {
            renderWide(views, context, widgetId, snapshot)
        } else {
            views.setTextViewText(R.id.widget_income_line, snapshot.compactIncomeText)
        }
        return views
    }

    private fun renderWide(
        views: RemoteViews,
        context: Context,
        widgetId: Int,
        snapshot: MonthWidgetSnapshot
    ) {
        views.setTextViewText(R.id.widget_income, snapshot.incomeText)
        views.setTextViewText(R.id.widget_budget_text, snapshot.budgetText)
        views.setTextViewText(R.id.widget_budget_over_text, snapshot.budgetText)
        when (snapshot.budgetState) {
            BudgetState.UNSET -> {
                views.setViewVisibility(R.id.widget_budget_text, View.VISIBLE)
                views.setViewVisibility(R.id.widget_budget_over_text, View.GONE)
                views.setViewVisibility(R.id.widget_budget_progress, View.GONE)
            }
            BudgetState.ON_TRACK -> {
                views.setViewVisibility(R.id.widget_budget_text, View.VISIBLE)
                views.setViewVisibility(R.id.widget_budget_over_text, View.GONE)
                views.setViewVisibility(R.id.widget_budget_progress, View.VISIBLE)
            }
            BudgetState.OVER -> {
                views.setViewVisibility(R.id.widget_budget_text, View.GONE)
                views.setViewVisibility(R.id.widget_budget_over_text, View.VISIBLE)
                views.setViewVisibility(R.id.widget_budget_progress, View.VISIBLE)
            }
        }
        views.setProgressBar(R.id.widget_budget_progress, 100, snapshot.budgetProgress, false)
        views.setContentDescription(R.id.widget_budget_area, snapshot.budgetContentDescription)
        views.setOnClickPendingIntent(
            R.id.widget_budget_area,
            WidgetNavigation.pendingIntent(context, widgetId, WidgetNavigation.DEST_BUDGET)
        )
    }
}

package com.zh.jianji.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.zh.jianji.MainActivity

/** 小部件点击 → MainActivity 的目标页协议。 */
object WidgetNavigation {
    const val EXTRA_DESTINATION = "com.zh.jianji.extra.WIDGET_DESTINATION"
    const val DEST_HOME = "home"
    const val DEST_STATS = "stats"
    const val DEST_BUDGET = "budget"

    private const val TARGET_HOME = 0
    private const val TARGET_STATS = 1
    private const val TARGET_BUDGET = 2

    private val validDestinations = setOf(DEST_HOME, DEST_STATS, DEST_BUDGET)

    /** 仅接受约定的三个目标值，其余（含 null/空串/大小写不符）返回 null。 */
    fun normalize(raw: String?): String? = raw?.takeIf { it in validDestinations }

    fun destinationFrom(intent: Intent?): String? = normalize(intent?.getStringExtra(EXTRA_DESTINATION))

    fun intentFor(context: Context, destination: String): Intent {
        val dest = normalize(destination) ?: DEST_HOME
        return Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_DESTINATION, dest)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
    }

    /** 同一小部件的不同点击区、不同小部件的 PendingIntent 互不覆盖（requestCode = widgetId * 4 + 区域编号）。 */
    fun pendingIntent(context: Context, widgetId: Int, destination: String): PendingIntent {
        val dest = normalize(destination) ?: DEST_HOME
        val targetIndex = when (dest) {
            DEST_STATS -> TARGET_STATS
            DEST_BUDGET -> TARGET_BUDGET
            else -> TARGET_HOME
        }
        return PendingIntent.getActivity(
            context,
            widgetId * 4 + targetIndex,
            intentFor(context, dest),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

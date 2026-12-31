package com.zh.jianji.widget

import com.zh.jianji.data.db.AppDatabase
import com.zh.jianji.data.db.BudgetScope
import com.zh.jianji.data.db.TxType
import com.zh.jianji.util.DateUtils
import com.zh.jianji.util.key
import java.time.YearMonth
import java.time.ZoneId

/** 小部件数据读取：口径与首页概览一致（未删除账单、转账不计、预算只取当月总预算）。 */
class WidgetRepository(private val database: AppDatabase) {
    suspend fun loadMonth(month: YearMonth, zoneId: ZoneId = ZoneId.systemDefault()): WidgetData {
        val (start, end) = DateUtils.monthRange(month, zoneId)
        val txDao = database.transactionDao()
        val expenseCents = txDao.sumByType(TxType.EXPENSE, start, end)
        val incomeCents = txDao.sumByType(TxType.INCOME, start, end)
        val totalBudgetCents = database.budgetDao().getActiveByMonth(month.key())
            .firstOrNull { it.scope == BudgetScope.TOTAL }
            ?.amountCents
        return WidgetData(
            month = month,
            expenseCents = expenseCents,
            incomeCents = incomeCents,
            totalBudgetCents = totalBudgetCents
        )
    }
}

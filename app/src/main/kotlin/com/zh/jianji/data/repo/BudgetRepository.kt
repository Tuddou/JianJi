package com.zh.jianji.data.repo

import com.zh.jianji.data.db.BudgetDao
import com.zh.jianji.data.db.BudgetEntity
import com.zh.jianji.data.db.BudgetScope
import com.zh.jianji.util.Ids
import com.zh.jianji.util.key
import kotlinx.coroutines.flow.Flow
import java.time.YearMonth

/** 预算仓储：按月份维护总预算与分类预算，支持一键沿用上月预算。 */
class BudgetRepository(
    private val budgetDao: BudgetDao,
    private val onDataChanged: () -> Unit = {}
) {
    fun observeMonth(month: String): Flow<List<BudgetEntity>> = budgetDao.observeMonth(month)

    suspend fun setBudget(
        month: String,
        scope: BudgetScope,
        categoryId: String?,
        amountCents: Long
    ): ActionResult {
        if (amountCents <= 0L) return ActionResult(false, "预算金额必须大于 0")
        if (scope == BudgetScope.CATEGORY && categoryId.isNullOrBlank()) {
            return ActionResult(false, "请选择分类")
        }
        val targetCategory = if (scope == BudgetScope.CATEGORY) categoryId else null
        val now = System.currentTimeMillis()
        val existing = budgetDao.getActiveByMonth(month)
            .firstOrNull { it.scope == scope && it.categoryId == targetCategory }
        if (existing != null) {
            budgetDao.update(existing.copy(amountCents = amountCents, updatedAt = now))
        } else {
            budgetDao.insert(
                BudgetEntity(
                    id = Ids.newId(),
                    month = month,
                    scope = scope,
                    categoryId = targetCategory,
                    amountCents = amountCents,
                    createdAt = now,
                    updatedAt = now,
                    deleted = false
                )
            )
        }
        onDataChanged()
        return ActionResult(true, "已保存预算")
    }

    suspend fun remove(id: String): ActionResult {
        budgetDao.softDelete(id, System.currentTimeMillis())
        onDataChanged()
        return ActionResult(true, "已删除预算")
    }

    /** 把上个月的有效预算复制到当前月（同范围已存在则覆盖金额），返回复制条数。 */
    suspend fun copyFromPreviousMonth(month: YearMonth): Int {
        val previous = budgetDao.getActiveByMonth(month.minusMonths(1).key())
        if (previous.isEmpty()) return 0
        previous.forEach { budget ->
            setBudget(month.key(), budget.scope, budget.categoryId, budget.amountCents)
        }
        return previous.size
    }
}

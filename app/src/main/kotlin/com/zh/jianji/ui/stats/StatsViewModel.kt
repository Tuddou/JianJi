package com.zh.jianji.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zh.jianji.data.db.BudgetScope
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.CategorySpendRow
import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import com.zh.jianji.data.repo.BudgetRepository
import com.zh.jianji.data.repo.CategoryRepository
import com.zh.jianji.data.repo.TransactionRepository
import com.zh.jianji.domain.BudgetMath
import com.zh.jianji.util.DateUtils
import com.zh.jianji.util.key
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth

/** 近 6 个月趋势图里单月的数据点。 */
data class MonthTotal(
    val month: YearMonth,
    val expenseCents: Long,
    val incomeCents: Long
)

/** 统计页预算执行卡片的一行。 */
data class BudgetProgressUi(
    val id: String,
    val title: String,
    val emoji: String,
    val colorHex: String,
    val budgetCents: Long,
    val spentCents: Long
) {
    val remainingCents: Long get() = BudgetMath.remainingCents(budgetCents, spentCents)
    val isOver: Boolean get() = BudgetMath.isOver(budgetCents, spentCents)
    val progress: Float get() = BudgetMath.progress(budgetCents, spentCents)
}

data class StatsUiState(
    val month: YearMonth = YearMonth.now(),
    val mode: TxType = TxType.EXPENSE,
    val totalCents: Long = 0L,
    val rows: List<CategorySpendRow> = emptyList(),
    val trend: List<MonthTotal> = emptyList(),
    val budgets: List<BudgetProgressUi> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModel(
    txRepo: TransactionRepository,
    budgetRepo: BudgetRepository,
    categoryRepo: CategoryRepository
) : ViewModel() {
    private val month = MutableStateFlow(YearMonth.now())
    private val mode = MutableStateFlow(TxType.EXPENSE)

    private val rowsFlow = combine(month, mode) { m, md -> m to md }.flatMapLatest { (m, md) ->
        val (start, end) = DateUtils.monthRange(m)
        txRepo.observeCategorySpends(md, start, end)
    }
    private val budgetsFlow = month.flatMapLatest { m -> budgetRepo.observeMonth(m.key()) }
    private val expenseCategories = MutableStateFlow<List<CategoryEntity>>(emptyList())

    init {
        viewModelScope.launch {
            categoryRepo.observeAll(TxType.EXPENSE).collect { expenseCategories.value = it }
        }
    }

    val ui: StateFlow<StatsUiState> = combine(
        month,
        mode,
        rowsFlow,
        txRepo.observeAllActive(),
        combine(budgetsFlow, expenseCategories) { budgets, cats -> budgets to cats }
    ) { m, md, rows, allTx, pair ->
        val (budgets, cats) = pair
        val categoryById = cats.associateBy { it.id }
        val trend = buildTrend(m, allTx)
        val totalExpense = trend.lastOrNull()?.expenseCents ?: 0L
        val spentByCategory = categorySpentMap(m, allTx)
        val budgetItems = budgets.map { budget ->
            if (budget.scope == BudgetScope.TOTAL) {
                BudgetProgressUi(
                    id = budget.id,
                    title = "总预算",
                    emoji = "🎯",
                    colorHex = "#2F7D6D",
                    budgetCents = budget.amountCents,
                    spentCents = totalExpense
                )
            } else {
                val cat = categoryById[budget.categoryId]
                BudgetProgressUi(
                    id = budget.id,
                    title = cat?.name ?: "已删除分类",
                    emoji = cat?.emoji ?: "📦",
                    colorHex = cat?.colorHex ?: "#8D8D8D",
                    budgetCents = budget.amountCents,
                    spentCents = budget.categoryId?.let { spentByCategory[it] } ?: 0L
                )
            }
        }
        StatsUiState(
            month = m,
            mode = md,
            totalCents = rows.sumOf { it.totalCents },
            rows = rows,
            trend = trend,
            budgets = budgetItems
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    private fun buildTrend(anchor: YearMonth, txs: List<TransactionEntity>): List<MonthTotal> {
        val months = (5 downTo 0).map { anchor.minusMonths(it.toLong()) }
        val expense = MutableList(months.size) { 0L }
        val income = MutableList(months.size) { 0L }
        val indexByMonth = months.withIndex().associate { (i, m) -> m to i }
        txs.forEach { tx ->
            if (tx.deleted) return@forEach
            val date = DateUtils.toLocalDate(tx.occurredAt)
            val idx = indexByMonth[YearMonth.of(date.year, date.monthValue)] ?: return@forEach
            when (tx.type) {
                TxType.EXPENSE -> expense[idx] += tx.amountCents
                TxType.INCOME -> income[idx] += tx.amountCents
                TxType.TRANSFER -> Unit
            }
        }
        return months.mapIndexed { i, m -> MonthTotal(m, expense[i], income[i]) }
    }

    private fun categorySpentMap(monthKey: YearMonth, txs: List<TransactionEntity>): Map<String, Long> {
        val result = mutableMapOf<String, Long>()
        txs.forEach { tx ->
            if (tx.deleted || tx.type != TxType.EXPENSE) return@forEach
            val date = DateUtils.toLocalDate(tx.occurredAt)
            if (YearMonth.of(date.year, date.monthValue) != monthKey) return@forEach
            val categoryId = tx.categoryId ?: return@forEach
            result.merge(categoryId, tx.amountCents, Long::plus)
        }
        return result
    }

    fun previousMonth() = month.update { it.minusMonths(1) }

    fun nextMonth() = month.update { if (it < YearMonth.now()) it.plusMonths(1) else it }

    fun goCurrentMonth() {
        month.value = YearMonth.now()
    }

    fun setMode(value: TxType) {
        if (value != TxType.TRANSFER) mode.value = value
    }
}

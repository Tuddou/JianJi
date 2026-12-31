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

/** 统计周期：按月看某月分类构成与近 6 个月趋势；按年看全年总览与 1~12 月账单。 */
enum class StatsRange { MONTH, YEAR }

/** 趋势图里单个自然月的数据点（按月视图是近 6 个月，按年视图是当年 12 个月）。 */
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

/** 全年有效支出与收入合计（转账不计入）。 */
data class YearTotals(
    val expenseCents: Long = 0L,
    val incomeCents: Long = 0L
) {
    val balanceCents: Long get() = incomeCents - expenseCents
}

data class StatsUiState(
    val range: StatsRange = StatsRange.MONTH,
    val month: YearMonth = YearMonth.now(),
    val year: Int = YearMonth.now().year,
    val mode: TxType = TxType.EXPENSE,
    val totalCents: Long = 0L,
    val rows: List<CategorySpendRow> = emptyList(),
    val trend: List<MonthTotal> = emptyList(),
    val yearMonths: List<MonthTotal> = emptyList(),
    val yearTotals: YearTotals = YearTotals(),
    val budgets: List<BudgetProgressUi> = emptyList()
)

/** 统计页当前查看的周期，作为分类汇总查询与界面状态的统一输入。 */
private data class StatsPeriod(
    val range: StatsRange,
    val month: YearMonth,
    val year: Int
)

/** 把某年的有效账单按本地时区汇总为 1~12 月的收支合计（忽略已删除账单与转账）。 */
internal fun buildYearMonths(year: Int, txs: List<TransactionEntity>): List<MonthTotal> {
    val expense = LongArray(12)
    val income = LongArray(12)
    txs.forEach { tx ->
        if (tx.deleted) return@forEach
        val date = DateUtils.toLocalDate(tx.occurredAt)
        if (date.year != year) return@forEach
        val idx = date.monthValue - 1
        when (tx.type) {
            TxType.EXPENSE -> expense[idx] += tx.amountCents
            TxType.INCOME -> income[idx] += tx.amountCents
            TxType.TRANSFER -> Unit
        }
    }
    return (1..12).map { m -> MonthTotal(YearMonth.of(year, m), expense[m - 1], income[m - 1]) }
}

/** 由 12 个月的合计得到全年收支与结余。 */
internal fun yearTotalsOf(months: List<MonthTotal>): YearTotals = YearTotals(
    expenseCents = months.sumOf { it.expenseCents },
    incomeCents = months.sumOf { it.incomeCents }
)

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModel(
    txRepo: TransactionRepository,
    budgetRepo: BudgetRepository,
    categoryRepo: CategoryRepository
) : ViewModel() {
    private val range = MutableStateFlow(StatsRange.MONTH)
    private val month = MutableStateFlow(YearMonth.now())
    private val year = MutableStateFlow(YearMonth.now().year)
    private val mode = MutableStateFlow(TxType.EXPENSE)

    private val periodFlow = combine(range, month, year) { r, m, y -> StatsPeriod(r, m, y) }

    private val rowsFlow = combine(periodFlow, mode) { p, md -> p to md }.flatMapLatest { (p, md) ->
        val (start, end) = when (p.range) {
            StatsRange.MONTH -> DateUtils.monthRange(p.month)
            StatsRange.YEAR -> DateUtils.yearRange(p.year)
        }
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
        periodFlow,
        mode,
        rowsFlow,
        txRepo.observeAllActive(),
        combine(budgetsFlow, expenseCategories) { budgets, cats -> budgets to cats }
    ) { period, md, rows, allTx, pair ->
        val (budgets, cats) = pair
        val categoryById = cats.associateBy { it.id }
        val trend = buildTrend(period.month, allTx)
        val yearMonths = buildYearMonths(period.year, allTx)
        val monthExpense = trend.lastOrNull()?.expenseCents ?: 0L
        val spentByCategory = categorySpentMap(period.month, allTx)
        val budgetItems = if (period.range == StatsRange.MONTH) {
            budgets.map { budget ->
                if (budget.scope == BudgetScope.TOTAL) {
                    BudgetProgressUi(
                        id = budget.id,
                        title = "总预算",
                        emoji = "🎯",
                        colorHex = "#2F7D6D",
                        budgetCents = budget.amountCents,
                        spentCents = monthExpense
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
        } else {
            emptyList()
        }
        StatsUiState(
            range = period.range,
            month = period.month,
            year = period.year,
            mode = md,
            totalCents = rows.sumOf { it.totalCents },
            rows = rows,
            trend = trend,
            yearMonths = yearMonths,
            yearTotals = yearTotalsOf(yearMonths),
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

    /** 切换按月/按年：两边的年份与月份互相同步，避免切过去看到毫不相干的时期。 */
    fun setRange(value: StatsRange) {
        if (value == range.value) return
        when (value) {
            StatsRange.YEAR -> year.value = month.value.year
            StatsRange.MONTH -> {
                val target = YearMonth.of(year.value, month.value.monthValue)
                month.value = if (target > YearMonth.now()) YearMonth.now() else target
            }
        }
        range.value = value
    }

    fun previousMonth() = month.update { it.minusMonths(1) }

    fun nextMonth() = month.update { if (it < YearMonth.now()) it.plusMonths(1) else it }

    fun goCurrentMonth() {
        month.value = YearMonth.now()
    }

    fun previousYear() = year.update { it - 1 }

    fun nextYear() = year.update { if (it < YearMonth.now().year) it + 1 else it }

    fun goCurrentYear() {
        year.value = YearMonth.now().year
    }

    fun setMode(value: TxType) {
        if (value != TxType.TRANSFER) mode.value = value
    }
}

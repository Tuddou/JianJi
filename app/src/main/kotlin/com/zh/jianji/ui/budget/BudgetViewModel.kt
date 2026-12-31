package com.zh.jianji.ui.budget

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zh.jianji.data.db.BudgetEntity
import com.zh.jianji.data.db.BudgetScope
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.TxType
import com.zh.jianji.data.repo.BudgetRepository
import com.zh.jianji.data.repo.CategoryRepository
import com.zh.jianji.data.repo.TransactionRepository
import com.zh.jianji.util.DateUtils
import com.zh.jianji.util.key
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth

data class BudgetUiState(
    val month: YearMonth = YearMonth.now(),
    val budgets: List<BudgetEntity> = emptyList(),
    val totalExpenseCents: Long = 0L,
    val categorySpent: Map<String, Long> = emptyMap(),
    val expenseCategories: List<CategoryEntity> = emptyList()
) {
    val totalBudget: BudgetEntity? get() = budgets.firstOrNull { it.scope == BudgetScope.TOTAL }
    val categoryBudgets: List<BudgetEntity> get() = budgets.filter { it.scope == BudgetScope.CATEGORY }
}

@OptIn(ExperimentalCoroutinesApi::class)
class BudgetViewModel(
    private val budgetRepo: BudgetRepository,
    txRepo: TransactionRepository,
    categoryRepo: CategoryRepository,
    initialMonth: YearMonth = YearMonth.now()
) : ViewModel() {
    private val month = MutableStateFlow(initialMonth)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val ui: StateFlow<BudgetUiState> = combine(
        month,
        month.flatMapLatest { m -> budgetRepo.observeMonth(m.key()) },
        txRepo.observeAllActive(),
        categoryRepo.observeAll(TxType.EXPENSE)
    ) { m, budgets, txs, cats ->
        var totalExpense = 0L
        val byCategory = mutableMapOf<String, Long>()
        txs.forEach { tx ->
            if (tx.deleted || tx.type != TxType.EXPENSE) return@forEach
            val date = DateUtils.toLocalDate(tx.occurredAt)
            if (YearMonth.of(date.year, date.monthValue) != m) return@forEach
            totalExpense += tx.amountCents
            val categoryId = tx.categoryId ?: return@forEach
            byCategory.merge(categoryId, tx.amountCents, Long::plus)
        }
        BudgetUiState(
            month = m,
            budgets = budgets,
            totalExpenseCents = totalExpense,
            categorySpent = byCategory,
            expenseCategories = cats
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BudgetUiState(month = initialMonth))

    fun previousMonth() = month.update { it.minusMonths(1) }

    fun nextMonth() = month.update { it.plusMonths(1) }

    fun goCurrentMonth() {
        month.value = YearMonth.now()
    }

    fun setTotalBudget(amountCents: Long) {
        viewModelScope.launch {
            val result = budgetRepo.setBudget(month.value.key(), BudgetScope.TOTAL, null, amountCents)
            emit(result.message)
        }
    }

    fun setCategoryBudget(categoryId: String, amountCents: Long) {
        viewModelScope.launch {
            val result = budgetRepo.setBudget(month.value.key(), BudgetScope.CATEGORY, categoryId, amountCents)
            emit(if (result.success) "已保存分类预算" else result.message)
        }
    }

    fun removeBudget(id: String) {
        viewModelScope.launch {
            val result = budgetRepo.remove(id)
            emit(result.message)
        }
    }

    fun copyFromPreviousMonth() {
        viewModelScope.launch {
            val count = budgetRepo.copyFromPreviousMonth(month.value)
            emit(if (count == 0) "上月没有设置预算，无法沿用" else "已沿用上月 $count 条预算")
        }
    }

    private fun emit(message: String) {
        _events.tryEmit(message)
    }
}

package com.zh.jianji.ui.bills

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zh.jianji.data.db.TransactionDetail
import com.zh.jianji.data.db.TxType
import com.zh.jianji.data.repo.TransactionRepository
import com.zh.jianji.util.DateUtils
import com.zh.jianji.util.Money
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.YearMonth

data class BillsUiState(
    val month: YearMonth = YearMonth.now(),
    val typeFilter: TxType? = null,
    val query: String = "",
    val items: List<TransactionDetail> = emptyList(),
    val expenseCents: Long = 0L,
    val incomeCents: Long = 0L,
    val loading: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class)
class BillsViewModel(private val txRepo: TransactionRepository) : ViewModel() {
    private val month = MutableStateFlow(YearMonth.now())
    private val query = MutableStateFlow("")
    private val typeFilter = MutableStateFlow<TxType?>(null)

    private val monthItems = month.flatMapLatest { m ->
        val (start, end) = DateUtils.monthRange(m)
        txRepo.observeRange(start, end)
    }
    private val monthSums = month.flatMapLatest { m ->
        val (start, end) = DateUtils.monthRange(m)
        combine(
            txRepo.observeSum(TxType.EXPENSE, start, end),
            txRepo.observeSum(TxType.INCOME, start, end)
        ) { expense, income -> expense to income }
    }

    val ui: StateFlow<BillsUiState> = combine(month, monthItems, monthSums, query, typeFilter) { m, items, sums, q, f ->
        val keyword = q.trim().lowercase()
        val filtered = items.filter { detail ->
            val typeOk = f == null || detail.tx.type == f
            val keywordOk = keyword.isEmpty() || matches(detail, keyword)
            typeOk && keywordOk
        }
        BillsUiState(
            month = m,
            typeFilter = f,
            query = q,
            items = filtered,
            expenseCents = sums.first,
            incomeCents = sums.second,
            loading = false
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BillsUiState())

    private fun matches(detail: TransactionDetail, keyword: String): Boolean {
        val tx = detail.tx
        return tx.note.lowercase().contains(keyword) ||
            detail.categoryName?.lowercase()?.contains(keyword) == true ||
            detail.accountName.lowercase().contains(keyword) ||
            detail.toAccountName?.lowercase()?.contains(keyword) == true ||
            Money.formatPlain(tx.amountCents).contains(keyword) ||
            tx.amountCents.toString().contains(keyword)
    }

    fun previousMonth() = month.update { it.minusMonths(1) }

    fun nextMonth() = month.update { if (it < YearMonth.now()) it.plusMonths(1) else it }

    fun goCurrentMonth() {
        month.value = YearMonth.now()
    }

    /** 切到指定月份（统计页按年视图跳转用）；超过本月时回退到本月。 */
    fun goToMonth(target: YearMonth) {
        val now = YearMonth.now()
        month.value = if (target > now) now else target
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun setFilter(type: TxType?) {
        typeFilter.value = type
    }
}

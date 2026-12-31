package com.zh.jianji.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zh.jianji.data.db.AccountEntity
import com.zh.jianji.data.db.BudgetScope
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import com.zh.jianji.data.repo.AccountRepository
import com.zh.jianji.data.repo.BudgetRepository
import com.zh.jianji.data.repo.CategoryRepository
import com.zh.jianji.data.repo.TransactionRepository
import com.zh.jianji.util.DateUtils
import com.zh.jianji.util.Ids
import com.zh.jianji.util.Money
import com.zh.jianji.util.key
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth

/** 首页记账状态。 */
data class HomeUiState(
    val type: TxType = TxType.EXPENSE,
    val amountInput: String = "0",
    val categories: List<CategoryEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val selectedCategoryId: String? = null,
    val selectedAccountId: String? = null,
    val selectedToAccountId: String? = null,
    val occurredAt: Long = System.currentTimeMillis(),
    val dateCustomized: Boolean = false,
    val note: String = "",
    val monthExpenseCents: Long = 0L,
    val monthIncomeCents: Long = 0L,
    val totalBudgetCents: Long? = null
)

/** 首页一次性事件：提示文案 + 可选的撤销账单 id。 */
data class HomeEvent(val message: String, val undoId: String? = null)

class HomeViewModel(
    private val txRepo: TransactionRepository,
    categoryRepo: CategoryRepository,
    accountRepo: AccountRepository,
    budgetRepo: BudgetRepository
) : ViewModel() {
    private val _ui = MutableStateFlow(HomeUiState())
    val ui: StateFlow<HomeUiState> = _ui.asStateFlow()

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    private var expenseCategories: List<CategoryEntity> = emptyList()
    private var incomeCategories: List<CategoryEntity> = emptyList()
    private var selectedExpenseCategoryId: String? = null
    private var selectedIncomeCategoryId: String? = null

    init {
        viewModelScope.launch {
            categoryRepo.observeActive(TxType.EXPENSE).collect { list ->
                expenseCategories = list
                selectedExpenseCategoryId = selectedExpenseCategoryId
                    ?.takeIf { id -> list.any { it.id == id } }
                    ?: list.firstOrNull()?.id
                _ui.update { s ->
                    if (s.type == TxType.EXPENSE) {
                        s.copy(categories = list, selectedCategoryId = selectedExpenseCategoryId)
                    } else {
                        s
                    }
                }
            }
        }
        viewModelScope.launch {
            categoryRepo.observeActive(TxType.INCOME).collect { list ->
                incomeCategories = list
                selectedIncomeCategoryId = selectedIncomeCategoryId
                    ?.takeIf { id -> list.any { it.id == id } }
                    ?: list.firstOrNull()?.id
                _ui.update { s ->
                    if (s.type == TxType.INCOME) {
                        s.copy(categories = list, selectedCategoryId = selectedIncomeCategoryId)
                    } else {
                        s
                    }
                }
            }
        }
        viewModelScope.launch {
            accountRepo.observeActive().collect { list ->
                _ui.update { s ->
                    val ids = list.map { it.id }.toSet()
                    val from = s.selectedAccountId?.takeIf { it in ids } ?: list.firstOrNull()?.id
                    val to = s.selectedToAccountId?.takeIf { it in ids && it != from }
                        ?: list.firstOrNull { it.id != from }?.id
                    s.copy(accounts = list, selectedAccountId = from, selectedToAccountId = to)
                }
            }
        }
        viewModelScope.launch {
            val month = YearMonth.now()
            val (start, end) = DateUtils.monthRange(month)
            combine(
                txRepo.observeSum(TxType.EXPENSE, start, end),
                txRepo.observeSum(TxType.INCOME, start, end),
                budgetRepo.observeMonth(month.key())
            ) { expense, income, budgets ->
                Triple(expense, income, budgets.firstOrNull { it.scope == BudgetScope.TOTAL }?.amountCents)
            }.collect { (expense, income, totalBudget) ->
                _ui.update {
                    it.copy(
                        monthExpenseCents = expense,
                        monthIncomeCents = income,
                        totalBudgetCents = totalBudget
                    )
                }
            }
        }
    }

    fun selectType(type: TxType) {
        _ui.update { s ->
            if (s.type == type) return@update s
            when (type) {
                TxType.EXPENSE -> s.copy(
                    type = type,
                    categories = expenseCategories,
                    selectedCategoryId = selectedExpenseCategoryId
                )
                TxType.INCOME -> s.copy(
                    type = type,
                    categories = incomeCategories,
                    selectedCategoryId = selectedIncomeCategoryId
                )
                TxType.TRANSFER -> s.copy(type = type, categories = emptyList(), selectedCategoryId = null)
            }
        }
    }

    fun selectCategory(category: CategoryEntity) {
        when (_ui.value.type) {
            TxType.EXPENSE -> selectedExpenseCategoryId = category.id
            TxType.INCOME -> selectedIncomeCategoryId = category.id
            TxType.TRANSFER -> return
        }
        _ui.update { it.copy(selectedCategoryId = category.id) }
    }

    fun selectAccount(account: AccountEntity) {
        _ui.update { s ->
            if (s.type == TxType.TRANSFER) {
                val to = if (s.selectedToAccountId == account.id) s.selectedAccountId else s.selectedToAccountId
                s.copy(selectedAccountId = account.id, selectedToAccountId = to)
            } else {
                s.copy(selectedAccountId = account.id)
            }
        }
    }

    fun selectToAccount(account: AccountEntity) {
        _ui.update { s ->
            if (s.type == TxType.TRANSFER && account.id == s.selectedAccountId) {
                s.copy(selectedAccountId = s.selectedToAccountId ?: account.id, selectedToAccountId = account.id)
            } else {
                s.copy(selectedToAccountId = account.id)
            }
        }
    }

    fun setDateFromPicker(pickerMillis: Long) {
        val updated = DateUtils.fromPickerMillis(pickerMillis)
        _ui.update { it.copy(occurredAt = updated, dateCustomized = true) }
    }

    fun setNote(note: String) = _ui.update { it.copy(note = note) }

    fun onKey(key: String) = _ui.update { it.copy(amountInput = Money.appendKey(it.amountInput, key)) }

    fun onBackspace() = _ui.update { it.copy(amountInput = Money.backspace(it.amountInput)) }

    fun save() {
        val s = _ui.value
        val cents = Money.parseKeypadInput(s.amountInput)
        if (cents <= 0L) {
            emit("请输入大于 0 的金额")
            return
        }
        val accountId = s.selectedAccountId
        if (accountId == null) {
            emit("请先到「我的 - 账户管理」添加账户")
            return
        }
        val categoryId: String?
        val toAccountId: String?
        when (s.type) {
            TxType.EXPENSE, TxType.INCOME -> {
                categoryId = s.selectedCategoryId
                toAccountId = null
                if (categoryId == null) {
                    emit("请选择分类")
                    return
                }
            }
            TxType.TRANSFER -> {
                categoryId = null
                toAccountId = s.selectedToAccountId
                if (toAccountId == null || toAccountId == accountId) {
                    emit("请选择两个不同的账户")
                    return
                }
            }
        }
        val now = System.currentTimeMillis()
        val occurredAt = if (s.dateCustomized) s.occurredAt else now
        val entity = TransactionEntity(
            id = Ids.newId(),
            type = s.type,
            amountCents = cents,
            categoryId = categoryId,
            accountId = accountId,
            toAccountId = toAccountId,
            note = s.note.trim(),
            occurredAt = occurredAt,
            createdAt = now,
            updatedAt = now,
            deleted = false
        )
        viewModelScope.launch {
            txRepo.add(entity)
            _ui.update { it.copy(amountInput = "0", note = "", occurredAt = now, dateCustomized = false) }
            _events.emit(HomeEvent("已记一笔", undoId = entity.id))
        }
    }

    /** 撤销刚才保存的某一笔（软删除），按 id 撤销避免快速连续记账时撤错。 */
    fun undoSave(id: String) {
        viewModelScope.launch {
            txRepo.softDelete(id)
            _events.emit(HomeEvent("已撤销刚才这笔"))
        }
    }

    private fun emit(message: String) {
        _events.tryEmit(HomeEvent(message))
    }
}

package com.zh.jianji.ui.edit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zh.jianji.data.db.AccountEntity
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import com.zh.jianji.data.repo.AccountRepository
import com.zh.jianji.data.repo.CategoryRepository
import com.zh.jianji.data.repo.TransactionRepository
import com.zh.jianji.util.DateUtils
import com.zh.jianji.util.Money
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

sealed interface EditEvent {
    /** 保存或删除完成，提示后返回上一页。 */
    data class Finished(val message: String) : EditEvent

    data class ShowMessage(val message: String) : EditEvent
}

data class EditUiState(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val type: TxType = TxType.EXPENSE,
    val amountInput: String = "0",
    val categories: List<CategoryEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val selectedCategoryId: String? = null,
    val selectedAccountId: String? = null,
    val selectedToAccountId: String? = null,
    val occurredAt: Long = System.currentTimeMillis(),
    val note: String = ""
)

class EditTransactionViewModel(
    private val txId: String,
    private val txRepo: TransactionRepository,
    categoryRepo: CategoryRepository,
    accountRepo: AccountRepository
) : ViewModel() {
    private val _ui = MutableStateFlow(EditUiState())
    val ui: StateFlow<EditUiState> = _ui.asStateFlow()

    private val _events = MutableSharedFlow<EditEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<EditEvent> = _events.asSharedFlow()

    private var original: TransactionEntity? = null

    init {
        viewModelScope.launch {
            val entity = txRepo.getById(txId)
            if (entity == null) {
                _ui.update { it.copy(loading = false, notFound = true) }
                return@launch
            }
            original = entity
            _ui.update {
                it.copy(
                    loading = false,
                    type = entity.type,
                    amountInput = Money.centsToInput(entity.amountCents),
                    selectedCategoryId = entity.categoryId,
                    selectedAccountId = entity.accountId,
                    selectedToAccountId = entity.toAccountId,
                    occurredAt = entity.occurredAt,
                    note = entity.note
                )
            }
            if (entity.type != TxType.TRANSFER) {
                launch {
                    categoryRepo.observeAll(entity.type).collect { all ->
                        _ui.update { s ->
                            val list = all.filter {
                                !it.archived || it.id == entity.categoryId || it.id == s.selectedCategoryId
                            }
                            val selected = s.selectedCategoryId?.takeIf { id -> list.any { it.id == id } }
                                ?: list.firstOrNull { !it.archived }?.id
                            s.copy(categories = list, selectedCategoryId = selected)
                        }
                    }
                }
            }
            launch {
                accountRepo.observeAll().collect { all ->
                    _ui.update { s ->
                        val keep = setOfNotNull(
                            entity.accountId,
                            entity.toAccountId,
                            s.selectedAccountId,
                            s.selectedToAccountId
                        )
                        s.copy(accounts = all.filter { !it.archived || it.id in keep })
                    }
                }
            }
        }
    }

    fun selectCategory(category: CategoryEntity) = _ui.update { it.copy(selectedCategoryId = category.id) }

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
        val current = _ui.value.occurredAt
        val time = Instant.ofEpochMilli(current).atZone(ZoneId.systemDefault()).toLocalTime()
        val updated = DateUtils.fromPickerMillis(pickerMillis, time = time)
        _ui.update { it.copy(occurredAt = updated) }
    }

    fun setNote(note: String) = _ui.update { it.copy(note = note) }

    fun onKey(key: String) = _ui.update { it.copy(amountInput = Money.appendKey(it.amountInput, key)) }

    fun onBackspace() = _ui.update { it.copy(amountInput = Money.backspace(it.amountInput)) }

    fun save() {
        val orig = original ?: return
        val s = _ui.value
        val cents = Money.parseKeypadInput(s.amountInput)
        if (cents <= 0L) {
            emit("请输入大于 0 的金额")
            return
        }
        val accountId = s.selectedAccountId
        if (accountId == null) {
            emit("请选择账户")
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
        val updated = orig.copy(
            amountCents = cents,
            categoryId = categoryId,
            accountId = accountId,
            toAccountId = toAccountId,
            note = s.note.trim(),
            occurredAt = s.occurredAt,
            updatedAt = System.currentTimeMillis()
        )
        viewModelScope.launch {
            txRepo.update(updated)
            _events.emit(EditEvent.Finished("已保存修改"))
        }
    }

    fun delete() {
        val orig = original ?: return
        viewModelScope.launch {
            txRepo.softDelete(orig.id)
            _events.emit(EditEvent.Finished("已删除账单"))
        }
    }

    private fun emit(message: String) {
        _events.tryEmit(EditEvent.ShowMessage(message))
    }
}

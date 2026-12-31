package com.zh.jianji.ui.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.TxType
import com.zh.jianji.data.repo.CategoryRepository
import com.zh.jianji.data.repo.TransactionRepository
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
import kotlinx.coroutines.launch

data class CategoriesUiState(
    val type: TxType = TxType.EXPENSE,
    val items: List<CategoryEntity> = emptyList(),
    val usage: Map<String, Int> = emptyMap()
)

@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesViewModel(
    private val repo: CategoryRepository,
    txRepo: TransactionRepository
) : ViewModel() {
    private val type = MutableStateFlow(TxType.EXPENSE)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val ui: StateFlow<CategoriesUiState> = combine(
        type,
        type.flatMapLatest { repo.observeAll(it) },
        txRepo.observeCategoryUsage()
    ) { t, list, usage ->
        CategoriesUiState(
            type = t,
            items = list,
            usage = usage.associate { it.categoryId to it.count }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesUiState())

    fun setType(value: TxType) {
        if (value != TxType.TRANSFER) type.value = value
    }

    fun add(name: String, emoji: String, colorHex: String) {
        viewModelScope.launch { emit(repo.add(type.value, name, emoji, colorHex).message) }
    }

    fun update(category: CategoryEntity, name: String, emoji: String, colorHex: String) {
        viewModelScope.launch { emit(repo.update(category, name, emoji, colorHex).message) }
    }

    fun setArchived(category: CategoryEntity, archived: Boolean) {
        viewModelScope.launch { emit(repo.setArchived(category.id, archived).message) }
    }

    fun delete(category: CategoryEntity) {
        viewModelScope.launch { emit(repo.delete(category).message) }
    }

    private fun emit(message: String) {
        _events.tryEmit(message)
    }
}

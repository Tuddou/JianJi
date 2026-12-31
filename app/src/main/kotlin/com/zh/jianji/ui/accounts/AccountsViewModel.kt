package com.zh.jianji.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zh.jianji.data.db.AccountEntity
import com.zh.jianji.data.db.AccountWithBalance
import com.zh.jianji.data.repo.AccountRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AccountsViewModel(private val repo: AccountRepository) : ViewModel() {
    val items: StateFlow<List<AccountWithBalance>> = repo.observeWithBalances()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun add(name: String, emoji: String, initialBalanceCents: Long) {
        viewModelScope.launch { emit(repo.add(name, emoji, initialBalanceCents).message) }
    }

    fun update(account: AccountEntity, name: String, emoji: String, initialBalanceCents: Long) {
        viewModelScope.launch { emit(repo.update(account, name, emoji, initialBalanceCents).message) }
    }

    fun setArchived(id: String, archived: Boolean) {
        viewModelScope.launch { emit(repo.setArchived(id, archived).message) }
    }

    private fun emit(message: String) {
        _events.tryEmit(message)
    }
}

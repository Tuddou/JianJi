package com.zh.jianji.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zh.jianji.data.backup.ImportResult
import com.zh.jianji.data.repo.BackupRepository
import com.zh.jianji.data.repo.SettingsRepository
import com.zh.jianji.data.repo.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileViewModel(
    private val backupRepo: BackupRepository,
    private val settingsRepo: SettingsRepository
) : ViewModel() {
    val themeMode: StateFlow<ThemeMode> = settingsRepo.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    suspend fun exportJson(): String = backupRepo.exportJson()

    suspend fun importJson(raw: String): ImportResult = backupRepo.importJson(raw)
}

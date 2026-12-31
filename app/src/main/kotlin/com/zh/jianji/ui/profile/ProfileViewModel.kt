package com.zh.jianji.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zh.jianji.data.backup.ImportResult
import com.zh.jianji.data.billimport.BillImportPreview
import com.zh.jianji.data.billimport.BillImportPrepareResult
import com.zh.jianji.data.billimport.BillImportRepository
import com.zh.jianji.data.billimport.BillImportSession
import com.zh.jianji.data.billimport.ImportOutcome
import com.zh.jianji.data.billimport.ImportScope
import com.zh.jianji.data.repo.BackupRepository
import com.zh.jianji.data.repo.SettingsRepository
import com.zh.jianji.data.repo.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileViewModel(
    private val backupRepo: BackupRepository,
    private val settingsRepo: SettingsRepository,
    private val billImportRepo: BillImportRepository
) : ViewModel() {
    val themeMode: StateFlow<ThemeMode> = settingsRepo.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    suspend fun exportJson(): String = backupRepo.exportJson()

    suspend fun importJson(raw: String): ImportResult = backupRepo.importJson(raw)

    /** 解析账单文件并生成默认范围预览。 */
    suspend fun prepareBillImport(bytes: ByteArray): BillImportPrepareResult = billImportRepo.prepare(bytes)

    /** 按所选范围重算预览（纯计算，不重新解析文件）。 */
    fun previewBillImport(session: BillImportSession, scope: ImportScope): BillImportPreview =
        billImportRepo.preview(session, scope)

    /** 确认导入。 */
    suspend fun commitBillImport(session: BillImportSession, scope: ImportScope): ImportOutcome =
        billImportRepo.commit(session, scope)
}

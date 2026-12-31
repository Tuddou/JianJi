package com.zh.jianji.di

import android.content.Context
import androidx.room.withTransaction
import com.zh.jianji.data.billimport.BillImportRepository
import com.zh.jianji.data.db.AppDatabase
import com.zh.jianji.data.db.DefaultData
import com.zh.jianji.data.repo.AccountRepository
import com.zh.jianji.data.repo.BackupRepository
import com.zh.jianji.data.repo.BudgetRepository
import com.zh.jianji.data.repo.CategoryRepository
import com.zh.jianji.data.repo.SettingsRepository
import com.zh.jianji.data.repo.TransactionRepository
import com.zh.jianji.widget.WidgetRepository
import com.zh.jianji.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 手写依赖容器：统一创建数据库、仓储和首次启动的默认数据。 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database: AppDatabase = AppDatabase.create(appContext)
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val onDataChanged: () -> Unit = { WidgetUpdater.requestUpdate(appContext) }

    val widgetRepository = WidgetRepository(database)
    val transactionRepository = TransactionRepository(database.transactionDao(), onDataChanged)
    val categoryRepository = CategoryRepository(database.categoryDao(), database.transactionDao())
    val accountRepository = AccountRepository(database.accountDao(), database.transactionDao())
    val budgetRepository = BudgetRepository(database.budgetDao(), onDataChanged)
    val backupRepository = BackupRepository(database, onDataChanged)
    val billImportRepository = BillImportRepository(database, onDataChanged)
    val settingsRepository = SettingsRepository(appContext)

    init {
        appScope.launch {
            seedIfNeeded()
        }
    }

    /** 首次建库写入默认分类与账户；已有数据时完全跳过，不覆盖用户数据。 */
    private suspend fun seedIfNeeded() {
        database.withTransaction {
            val now = System.currentTimeMillis()
            if (database.categoryDao().countAll() == 0) {
                database.categoryDao().insertAll(DefaultData.categories(now))
            }
            if (database.accountDao().countAll() == 0) {
                database.accountDao().insertAll(DefaultData.accounts(now))
            }
        }
    }
}

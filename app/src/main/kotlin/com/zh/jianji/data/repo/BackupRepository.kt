package com.zh.jianji.data.repo

import androidx.room.withTransaction
import com.zh.jianji.data.backup.BackupFile
import com.zh.jianji.data.backup.BackupValidator
import com.zh.jianji.data.backup.ImportResult
import com.zh.jianji.data.db.AppDatabase
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** 备份仓储：导出全部有效数据为 JSON；导入时校验通过后在一个事务内整体替换。 */
class BackupRepository(
    private val database: AppDatabase,
    private val onDataChanged: () -> Unit = {}
) {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    suspend fun exportJson(): String {
        val txDao = database.transactionDao()
        val categoryDao = database.categoryDao()
        val accountDao = database.accountDao()
        val budgetDao = database.budgetDao()
        val file = BackupFile(
            schemaVersion = 1,
            exportedAt = System.currentTimeMillis(),
            appVersion = "1.1.0",
            transactions = txDao.getActiveForBackup(),
            categories = categoryDao.getActiveForBackup(),
            accounts = accountDao.getActiveForBackup(),
            budgets = budgetDao.getActiveForBackup()
        )
        return json.encodeToString(BackupFile.serializer(), file)
    }

    suspend fun importJson(raw: String): ImportResult {
        if (raw.isBlank()) return ImportResult.Failure("备份文件内容为空")
        val file = try {
            json.decodeFromString(BackupFile.serializer(), raw)
        } catch (e: SerializationException) {
            return ImportResult.Failure("备份文件解析失败，请确认选择的是简记导出的 JSON 文件")
        } catch (e: IllegalArgumentException) {
            return ImportResult.Failure("备份文件解析失败，请确认选择的是简记导出的 JSON 文件")
        }
        val error = BackupValidator.validate(file)
        if (error != null) return ImportResult.Failure(error)

        database.withTransaction {
            val txDao = database.transactionDao()
            val categoryDao = database.categoryDao()
            val accountDao = database.accountDao()
            val budgetDao = database.budgetDao()
            txDao.clearAll()
            categoryDao.clearAll()
            accountDao.clearAll()
            budgetDao.clearAll()
            categoryDao.insertAll(file.categories)
            accountDao.insertAll(file.accounts)
            txDao.insertAll(file.transactions)
            budgetDao.insertAll(file.budgets)
        }
        val result = ImportResult.Success(
            transactions = file.transactions.size,
            categories = file.categories.size,
            accounts = file.accounts.size,
            budgets = file.budgets.size
        )
        onDataChanged()
        return result
    }
}

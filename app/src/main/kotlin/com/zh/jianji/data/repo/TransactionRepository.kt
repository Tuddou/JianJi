package com.zh.jianji.data.repo

import com.zh.jianji.data.db.TransactionDao
import com.zh.jianji.data.db.TransactionDetail
import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import kotlinx.coroutines.flow.Flow

/** 账单仓储：所有读写都经过这里，后续接入云同步时在这里加同步逻辑即可。 */
class TransactionRepository(
    private val txDao: TransactionDao,
    private val onDataChanged: () -> Unit = {}
) {
    fun observeRange(start: Long, end: Long): Flow<List<TransactionDetail>> = txDao.observeRange(start, end)

    fun observeSum(type: TxType, start: Long, end: Long): Flow<Long> = txDao.observeSumByType(type, start, end)

    fun observeCategorySpends(type: TxType, start: Long, end: Long) = txDao.observeCategorySpends(type, start, end)

    fun observeCategoryUsage() = txDao.observeCategoryUsage()

    /** 观察全部未删除账单（统计趋势与预算汇总使用）。 */
    fun observeAllActive(): Flow<List<TransactionEntity>> = txDao.observeAllActive()

    suspend fun getById(id: String): TransactionEntity? = txDao.getById(id)

    suspend fun add(tx: TransactionEntity) {
        txDao.insert(tx)
        onDataChanged()
    }

    suspend fun update(tx: TransactionEntity) {
        txDao.update(tx)
        onDataChanged()
    }

    suspend fun softDelete(id: String) {
        txDao.softDelete(id, System.currentTimeMillis())
        onDataChanged()
    }
}

/** 通用操作结果，ViewModel 根据 message 给用户提示。 */
data class ActionResult(val success: Boolean, val message: String)
